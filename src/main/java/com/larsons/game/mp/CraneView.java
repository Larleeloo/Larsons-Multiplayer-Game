package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.crane.Crane;
import com.larsons.game.crane.Machine;
import com.larsons.game.crane.Plush;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.Predictor;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Session;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The claw machines as this player sees them this frame: where to draw each machine's claw and its plush, and
 * what has just happened there (a play begun, a plush won, one slipped from the claw), for the props ({@link
 * CraneProps}), the panel ({@link CranePanel}), the lobby's banner and the sounds.
 *
 * <ul>
 *   <li><b>Watching</b> (anyone not at the controls), the claw is drawn as the snapshots had it, between the two
 *       round the moment the other players are drawn at ({@code lobby/Interpolator}): the claw, the plush and the
 *       player's hands on the controls all move together, smoothly, a moment late.</li>
 *   <li><b>Playing</b> (at the controls, the host's play theirs), the claw is moved on from the host's newest
 *       word by the player's own inputs since ({@link Crane#replay}, the host's very numbers): it goes at once
 *       where the stick pushes it and drops at once at the button. What it closes round, and whether it keeps
 *       hold, is the host's to say: the plush are always drawn as the snapshots had them, the one in the claw
 *       hanging from the claw as drawn.</li>
 * </ul>
 */
final class CraneView {

    /** One machine as shown. */
    static final class Shown {
        final Machine machine;
        /** The host's newest word on it (the play, the counters); null before any. */
        Crane host;
        /** The machine as it is seen this frame: its claw played on from the host's word at the player's own machine. */
        final Crane seen = new Crane();
        /** The claw as it is drawn: the hub's foot (u, w over the floor, y up from it), how open, how fast it goes. */
        double cu = Crane.HOME_U, cw = Crane.HOME_W, cy = Crane.TOP, open, vu, vw;
        /** Whether the player plays it (at its controls, the host's play theirs). */
        boolean mine;
        /** Each place's plush as drawn (null: none there), what it is doing, and where: its middle (u, y, w) and turns. */
        final Plush.Kind[] kind = new Plush.Kind[Crane.SLOTS];
        final Plush.State[] state = new Plush.State[Crane.SLOTS];
        final double[][] at = new double[Crane.SLOTS][6];
        /** Seconds since a play began, the claw dropped, a plush was won or slipped from the claw (large: long ago). */
        double sincePlay = 99, sinceDrop = 99, sinceWin = 99, sinceSlip = 99, sinceMiss = 99;
        /** The last plush won here (as it went down the chute), and who won it (0: nobody's play). */
        Plush.Kind wonKind;
        int wonBy;
        /** What is left of a correction to each plush (u, y, w), and whether it hung from the claw last frame. */
        private final double[][] err = new double[Crane.SLOTS][3];
        private final boolean[] hung = new boolean[Crane.SLOTS];
        /** The last of each counter heard (each sound is played once). */
        private int playsHeard = -1, winsHeard = -1, slipsHeard = -1, missesHeard = -1;
        private Crane.Phase phaseHeard = Crane.Phase.IDLE;
        private double whirr, lastSecond = 99;
        /** What is left of a correction to the claw (u, w, y, open), smoothed away; the claw predicted for each input. */
        private final double[] clawErr = new double[4];
        private final double[][] past = new double[PAST][4];
        private final int[] pastSeq = new int[PAST];
        private int shownSeq = Integer.MIN_VALUE;

        Shown(Machine machine) {
            this.machine = machine;
            java.util.Arrays.fill(pastSeq, Integer.MIN_VALUE);
        }

        /** Who plays it (0: nobody), as the host has it. */
        int player() {
            return host == null ? 0 : host.player();
        }

        /** Whether a play is on (the claw out on its way), as it is seen. */
        boolean busy() {
            return seen.phase() != Crane.Phase.IDLE;
        }

        /** The room's point at (u, y, w) in the machine. */
        double x(double u, double w) {
            return machine.worldX(u, w);
        }

        double z(double u, double w) {
            return machine.worldZ(u, w);
        }
    }

    private static final int PAST = 256;
    /** A correction bigger than this (metres) is jumped, not smoothed. */
    private static final double JUMP = 0.25;
    /** How long a correction takes to fade, seconds (to a third of it). */
    private static final double SMOOTH = 0.08;
    /** The most inputs played again on the host's word (a second and a half's worth). */
    private static final int MOST_AHEAD = 90;

    private final Map<Integer, Shown> shown = new HashMap<>();
    private List<Machine> machines = List.of();
    private World machinesOf;
    private final Crane pred = new Crane(), prev = new Crane();

    /** The room's claw machines (as the host's world has them). */
    List<Machine> machines() {
        return machines;
    }

    /** Machine {@code id} as shown, or null. */
    Shown shown(String id) {
        Machine m = Machine.find(machines, id);
        return m == null ? null : shown.get(m.number());
    }

    /** Every machine as shown. */
    List<Shown> all() {
        List<Shown> out = new ArrayList<>();
        for (Machine m : machines) {
            Shown s = shown.get(m.number());
            if (s != null) out.add(s);
        }
        return out;
    }

    /** The machine whose controls {@code st} stands at, or null. */
    Machine standingAt(PlayerState st) {
        for (Machine m : machines) if (m.standing(st)) return m;
        return null;
    }

    // ------------------------------------------------------------------ the controls, and the hands on them

    /**
     * The controls on the desk in front of the glass (3D-Modeling's claw_machine.py must agree), in the machine's
     * measure: the joystick's pivot (at the player's left hand), how far up its shaft the ball's middle is, the
     * ball's radius and how far the stick tips; the drop button (at the right hand), how tall its dome is.
     */
    static final double STICK_U = -0.24, STICK_W = -0.70, DESK_Y = 0.03, STICK_L = 0.075, BALL_R = 0.022;
    static final double TILT = Math.toRadians(18), BUTTON_U = 0.22, BUTTON_W = -0.70, BUTTON_H = 0.02;

    /** The joystick's tip toward the claw's way, as it is drawn: its tilt across (u) and in (w), radians. */
    static double[] tilt(Shown sh) {
        boolean steering = sh.seen.phase() == Crane.Phase.AIM;
        double ku = steering ? sh.vu / Crane.MOVE : 0, kw = steering ? sh.vw / Crane.MOVE : 0;
        return new double[]{Math.max(-1, Math.min(1, ku)) * TILT, Math.max(-1, Math.min(1, kw)) * TILT};
    }

    /** How far the drop button is pressed in (0..1): just after the claw was dropped. */
    static double pressed(Shown sh) {
        return sh.sinceDrop < 0.25 ? 1 - sh.sinceDrop / 0.25 : 0;
    }

    /**
     * Where player {@code id} (standing as {@code st}) has their hands this frame: at a claw machine's controls,
     * the right on the drop button, the left on the joystick's ball, the body upright where it stands (seven
     * numbers: {@link Avatar#reach}); null: nowhere.
     */
    double[] hand(int id, PlayerState st) {
        if (st == null || !st.atTable) return null;
        for (Shown sh : shown.values()) {
            Machine m = sh.machine;
            if (!m.standing(st)) continue;
            double[] t = tilt(sh);
            // the ball's middle, the stick tipped over by the claw's way; the palm on top of it
            double ku = STICK_U + STICK_L * Math.sin(t[0]), kw = STICK_W + STICK_L * Math.sin(t[1]);
            double ky = DESK_Y + STICK_L * Math.cos(t[0]) * Math.cos(t[1]) + BALL_R * 0.9;
            double by = DESK_Y + BUTTON_H + 0.012 - 0.008 * pressed(sh);
            return new double[]{sh.x(BUTTON_U, BUTTON_W), m.worldY(by), sh.z(BUTTON_U, BUTTON_W),
                    sh.x(ku, kw), m.worldY(ky), sh.z(ku, kw), 2};
        }
        return null;
    }

    // ------------------------------------------------------------------ each frame

    /** Every machine moved on to this frame ({@code dt} seconds since the last), with its sounds. */
    void update(Session s, double dt, Stage stage) {
        World w = s == null ? null : s.world();
        if (w != machinesOf) {
            machines = Machine.of(w);
            machinesOf = w;
            shown.clear();
        }
        if (s == null) return;
        PlayerState me = s.meNow();
        Predictor pr = s.predictor();
        double at = s.interpolator().renderTick();
        for (Machine m : machines) {
            ArrayDeque<Session.CraneFrame> frames = s.craneFrames(m.number());
            if (frames.isEmpty()) continue;
            Shown sh = shown.computeIfAbsent(m.number(), k -> new Shown(m));
            Session.CraneFrame newest = frames.peekLast();
            sh.host = newest.crane();
            boolean mine = pr != null && sh.host.player() == s.myId() && sh.host.here() && m.standing(me);
            if (mine != sh.mine) {
                java.util.Arrays.fill(sh.clawErr, 0);
                java.util.Arrays.fill(sh.pastSeq, Integer.MIN_VALUE);
                sh.shownSeq = Integer.MIN_VALUE;
            }
            sh.mine = mine;
            // the two snapshots round the moment the others are drawn at
            Session.CraneFrame fa = null, fb = null;
            if (!Double.isNaN(at)) {
                for (Session.CraneFrame f : frames) {
                    if (f.tick() <= at) fa = f;
                    else {
                        fb = f;
                        break;
                    }
                }
            }
            if (fa == null && fb == null) fa = newest;
            if (fa == null) fa = fb;
            if (fb == null) fb = fa;
            double t = fb.tick() == fa.tick() ? 0 : Math.max(0, Math.min(1, (at - fa.tick()) / (fb.tick() - fa.tick())));
            if (mine) predict(sh, newest, pr, s.tickFraction(), dt);
            else between(sh, fa.crane(), fb.crane(), t);
            plush(sh, fa.crane(), fb.crane(), t, dt);
            heard(sh, dt, stage, s.myId());
        }
    }

    /** The claw moved on from the host's newest word by the player's own inputs since; drawn between the last two. */
    private void predict(Shown sh, Session.CraneFrame newest, Predictor pr, double alpha, double dt) {
        pred.copyFrom(newest.crane());
        prev.copyFrom(pred);
        int next = pr.nextSeq(), from = newest.ack() + 1;
        if (next - from > MOST_AHEAD) from = next - MOST_AHEAD;
        double[] was = null;
        int seen = sh.shownSeq;
        if (seen != Integer.MIN_VALUE && sh.pastSeq[Math.floorMod(seen, PAST)] == seen) {
            was = sh.past[Math.floorMod(seen, PAST)].clone();
        }
        double[] now = null;
        for (int seq = from; seq - next < 0; seq++) {
            PlayerInput in = pr.input(seq);
            prev.copyFrom(pred);
            if (in != null) pred.replay(in.moveX, in.moveZ, in.has(Crane.DROP_BUTTON));
            int i = Math.floorMod(seq, PAST);
            sh.pastSeq[i] = seq;
            double[] p = sh.past[i];
            p[0] = pred.clawU();
            p[1] = pred.clawW();
            p[2] = pred.clawY();
            p[3] = pred.open();
            if (seq == seen) now = p.clone();
        }
        // what the host's new word changed about the moment shown last frame: smoothed away from there
        if (was != null && now != null) {
            for (int k = 0; k < 4; k++) sh.clawErr[k] += was[k] - now[k];
        }
        if (Math.hypot(sh.clawErr[0], sh.clawErr[1]) > JUMP || Math.abs(sh.clawErr[2]) > JUMP) {
            java.util.Arrays.fill(sh.clawErr, 0);
        }
        double fade = Math.exp(-dt / SMOOTH);
        for (int k = 0; k < 4; k++) sh.clawErr[k] *= fade;
        sh.shownSeq = next - 1;
        sh.cu = prev.clawU() + (pred.clawU() - prev.clawU()) * alpha + sh.clawErr[0];
        sh.cw = prev.clawW() + (pred.clawW() - prev.clawW()) * alpha + sh.clawErr[1];
        sh.cy = prev.clawY() + (pred.clawY() - prev.clawY()) * alpha + sh.clawErr[2];
        sh.open = Math.max(0, Math.min(1, prev.open() + (pred.open() - prev.open()) * alpha + sh.clawErr[3]));
        sh.vu = pred.clawSpeedU();
        sh.vw = pred.clawSpeedW();
        sh.seen.copyFrom(pred);
    }

    /** The claw as the snapshots had it at the moment drawn ({@code t} of the way from {@code a} to {@code b}). */
    private static void between(Shown sh, Crane a, Crane b, double t) {
        boolean smooth = Math.hypot(a.clawU() - b.clawU(), a.clawW() - b.clawW()) < JUMP
                && Math.abs(a.clawY() - b.clawY()) < JUMP;
        Crane near = t < 0.5 ? a : b;
        sh.cu = smooth ? lerp(a.clawU(), b.clawU(), t) : near.clawU();
        sh.cw = smooth ? lerp(a.clawW(), b.clawW(), t) : near.clawW();
        sh.cy = smooth ? lerp(a.clawY(), b.clawY(), t) : near.clawY();
        sh.open = smooth ? lerp(a.open(), b.open(), t) : near.open();
        sh.vu = lerp(a.clawSpeedU(), b.clawSpeedU(), t);
        sh.vw = lerp(a.clawSpeedW(), b.clawSpeedW(), t);
        sh.seen.copyFrom(near);
    }

    /**
     * Each plush as the snapshots had it at the moment drawn: between the two round it while it goes on as it
     * was (in the pit, down the chute, in the door), the one in the claw hanging from the claw as drawn; when it
     * comes out of the claw (or goes into it), it moves on from where it was drawn rather than jumping.
     */
    private static void plush(Shown sh, Crane a, Crane b, double t, double dt) {
        double fade = Math.exp(-dt / SMOOTH);
        for (int i = 0; i < Crane.SLOTS; i++) {
            Plush pa = a.plush(i), pb = b.plush(i);
            Plush near = t < 0.5 ? (pa != null ? pa : pb) : (pb != null ? pb : pa);
            if (near == null || near.state() == Plush.State.GONE) {
                sh.kind[i] = null;
                continue;
            }
            boolean both = pa != null && pb != null && pa.kind() == pb.kind() && together(pa.state(), pb.state());
            boolean hung = near.state() == Plush.State.HELD;
            double u, y, w;
            if (hung) {
                // (as far off the hub's foot as the host had it, from the claw as drawn)
                Crane f = near == pa ? a : b;
                double ou = near.u() - f.clawU(), oy = near.y() - f.clawY(), ow = near.w() - f.clawW();
                if (both && pa.state() == Plush.State.HELD && pb.state() == Plush.State.HELD) {
                    ou = lerp(pa.u() - a.clawU(), pb.u() - b.clawU(), t);
                    oy = lerp(pa.y() - a.clawY(), pb.y() - b.clawY(), t);
                    ow = lerp(pa.w() - a.clawW(), pb.w() - b.clawW(), t);
                }
                u = sh.cu + ou;
                y = sh.cy + oy;
                w = sh.cw + ow;
            } else if (both) {
                u = lerp(pa.u(), pb.u(), t);
                y = lerp(pa.y(), pb.y(), t);
                w = lerp(pa.w(), pb.w(), t);
            } else {
                u = near.u();
                y = near.y();
                w = near.w();
            }
            double[] e = sh.err[i];
            double[] d = sh.at[i];
            if (sh.kind[i] != near.kind()) {
                e[0] = e[1] = e[2] = 0;
            } else if (hung != sh.hung[i]) {
                // into the claw or out of it: on from where it was drawn
                e[0] = d[0] - u;
                e[1] = d[1] - y;
                e[2] = d[2] - w;
                if (Math.sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2]) > JUMP) e[0] = e[1] = e[2] = 0;
            }
            for (int k = 0; k < 3; k++) e[k] *= fade;
            d[0] = u + e[0];
            d[1] = y + e[1];
            d[2] = w + e[2];
            d[3] = both ? turn(pa.yaw(), pb.yaw(), t) : near.yaw();
            d[4] = both ? turn(pa.pitch(), pb.pitch(), t) : near.pitch();
            d[5] = both ? turn(pa.roll(), pb.roll(), t) : near.roll();
            sh.kind[i] = near.kind();
            sh.state[i] = near.state();
            sh.hung[i] = hung;
        }
    }

    /** Whether a plush that was {@code a} and is {@code b} has gone on smoothly (not out of the chute into the door). */
    private static boolean together(Plush.State a, Plush.State b) {
        if (a == b) return true;
        boolean pitA = a == Plush.State.REST || a == Plush.State.HELD || a == Plush.State.FALL;
        boolean pitB = b == Plush.State.REST || b == Plush.State.HELD || b == Plush.State.FALL;
        if (pitA && pitB) return true;
        return a == Plush.State.FALL && b == Plush.State.CHUTE || a == Plush.State.CHUTE && b == Plush.State.FALL;
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** The angle {@code t} of the way from {@code a} to {@code b}, the short way round. */
    private static double turn(double a, double b, double t) {
        return a + Math.IEEEremainder(b - a, 2 * Math.PI) * t;
    }

    // ------------------------------------------------------------------ what is heard

    /** The machine's sounds and moments: a play begun, the claw going down, closing, going up, a plush won or slipped. */
    private void heard(Shown sh, double dt, Stage stage, int me) {
        sh.sincePlay += dt;
        sh.sinceDrop += dt;
        sh.sinceWin += dt;
        sh.sinceSlip += dt;
        sh.sinceMiss += dt;
        Crane host = sh.host;
        Machine m = sh.machine;
        double x = sh.x(sh.cu, sh.cw), y = m.worldY(sh.cy + 0.1), z = sh.z(sh.cu, sh.cw);
        boolean mine = sh.mine || host.player() == me;
        int plays = host.plays(), wins = host.wins(), slips = host.slips(), misses = host.misses();
        if (sh.playsHeard >= 0 && plays != sh.playsHeard) {
            sh.sincePlay = 0;
            sh.lastSecond = 99;
            play(stage, SoundKeys.clawMachine("start"), m.x(), m.worldY(0.1), m.z(), mine ? 0.9 : 0.6);
        }
        if (sh.winsHeard >= 0 && wins != sh.winsHeard) {
            sh.sinceWin = 0;
            sh.wonKind = host.lastWon();
            sh.wonBy = host.lastWinner();
            boolean big = sh.wonKind != null && sh.wonKind.tickets >= 500;
            play(stage, SoundKeys.clawMachine(big ? "golden" : "win"), m.x(), m.worldY(0.3), m.z(), 1);
        }
        if (sh.slipsHeard >= 0 && slips != sh.slipsHeard) {
            sh.sinceSlip = 0;
            play(stage, SoundKeys.clawMachine("slip"), x, y, z, 0.8);
        }
        if (sh.missesHeard >= 0 && misses != sh.missesHeard) sh.sinceMiss = 0;
        sh.playsHeard = plays;
        sh.winsHeard = wins;
        sh.slipsHeard = slips;
        sh.missesHeard = misses;
        // the claw's own: as it is seen (the player's own at once)
        Crane.Phase phase = sh.seen.phase();
        if (phase != sh.phaseHeard) {
            switch (phase) {
                case OPEN -> {
                    sh.sinceDrop = 0;
                    play(stage, SoundKeys.clawMachine("drop"), x, y, z, 0.8);
                }
                case GRAB -> play(stage, SoundKeys.clawMachine("grab"), x, y, z, 0.8);
                case LIFT -> play(stage, SoundKeys.clawMachine("lift"), x, y, z, 0.6);
                case RELEASE -> play(stage, SoundKeys.clawMachine("release"), x, y, z, 0.7);
                default -> { }
            }
            sh.phaseHeard = phase;
        }
        // the carriage's whirr as the stick moves it, and the last seconds ticking away
        if (phase == Crane.Phase.AIM) {
            double speed = Math.hypot(sh.vu, sh.vw) / Crane.MOVE;
            sh.whirr -= dt;
            if (speed > 0.15 && sh.whirr <= 0) {
                sh.whirr = 0.24;
                play(stage, SoundKeys.clawMachine("move"), x, y, z, 0.2 + 0.35 * Math.min(1, speed));
            }
            double left = sh.seen.secondsLeft();
            double second = Math.ceil(left);
            if (second <= 5 && second >= 1 && second < sh.lastSecond) {
                play(stage, SoundKeys.clawMachine("tick"), m.x(), m.worldY(0.6), m.z(), mine ? 0.8 : 0.4);
            }
            sh.lastSecond = second;
        } else {
            sh.whirr = 0;
            sh.lastSecond = 99;
        }
    }

    /** How far off a machine's sounds still carry (metres), as the crowd's footsteps do. */
    private static final double CARRY = 14;

    /** A sound at (x, y, z), heard from the camera: quieter farther off, and to its side. */
    private static void play(Stage stage, String key, double x, double y, double z, double volume) {
        if (stage == null) {
            Sounds.play(key, volume);
            return;
        }
        double[] at = stage.seen(x, y, z);
        if (at == null) return;
        double dx = at[0] - stage.camera.x, dy = at[1] - stage.camera.y, dz = at[2] - stage.camera.z;
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz), near = Math.max(0, 1 - d / CARRY);
        if (near < 0.02) return;
        double yaw = stage.camera.yaw;
        double pan = d < 0.5 ? 0 : Math.max(-1, Math.min(1, (dx * -Math.cos(yaw) + dz * Math.sin(yaw)) / d));
        Sounds.play(key, volume * near, pan);
    }
}
