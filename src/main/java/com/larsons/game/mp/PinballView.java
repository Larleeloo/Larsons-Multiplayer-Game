package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.Predictor;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Session;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.pinball.PinballTable;
import com.larsons.game.pinball.Playfield;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The pinball tables as this player sees them this frame: where to draw each table's balls, flippers and plunger,
 * what is lit, and what has just happened there (a bumper hit, a jackpot, a drain), for the props ({@link
 * PinballProps}), the panel ({@link PinballPanel}), the lobby's banner and the sounds.
 *
 * <ul>
 *   <li><b>Watching</b> (anyone not playing it), a table is drawn as the snapshots had it, between the two round
 *       the moment the other players are drawn at ({@code lobby/Interpolator}): the balls, the flippers and the
 *       player's hands on the buttons move together, smoothly, a moment late.</li>
 *   <li><b>Playing</b> (at the table, the game theirs), the table is moved on from the host's newest word by the
 *       player's own inputs since ({@link Pinball#replay}, the host's very numbers): a flipper swings the moment
 *       its button goes down, and the ball comes off it then, as the host will have it.</li>
 * </ul>
 */
final class PinballView {

    /** One table as shown. */
    static final class Shown {
        final PinballTable table;
        /** The host's newest word on it; null before any. */
        Pinball host;
        /** The table as it is seen this frame: played on from the host's word at the player's own table. */
        final Pinball seen = new Pinball();
        /** Whether the player plays it (at it, the game theirs). */
        boolean mine;
        /** Each ball as drawn: on the table, held in the saucer, where (u, w on the playfield). */
        final boolean[] on = new boolean[2], held = new boolean[2];
        final double[] bu = new double[2], bw = new double[2];
        /** Each flipper's angle as drawn (as the left one's), and the plunger drawn back (0..1). */
        final double[] flip = {Playfield.FLIPPER_REST, Playfield.FLIPPER_REST};
        double pull;
        /** Seconds since each of the table's events was last heard ({@link Pinball}'s EV_ codes; large: long ago). */
        final double[] since = new double[64];
        /** The last big moment (an EV_ code: a jackpot, multiball, the extra ball...) and the seconds since it. */
        int news;
        double sinceNews = 99;
        /** The score it came with, when it was a jackpot (shown with it). */
        int newsPoints;
        /** The last game over here: its score and who played it, and the seconds since (large: none heard). */
        int overScore, overBy;
        double sinceOver = 99;
        /** What is left of a correction to each ball (u, w) and each flipper, smoothed away; what was drawn per input. */
        private final double[] err = new double[6];
        private final double[][] past = new double[PAST][6];
        private final int[] pastSeq = new int[PAST];
        private int shownSeq = Integer.MIN_VALUE;
        /** The events last heard (each sound once); whether a ball was in the saucer, the bonus counted. */
        private int eventsHeard = -1;
        private double tick, bonusTick;
        private Pinball.Phase phaseHeard = Pinball.Phase.IDLE;

        Shown(PinballTable table) {
            this.table = table;
            Arrays.fill(pastSeq, Integer.MIN_VALUE);
            Arrays.fill(since, 99);
        }

        /** Who plays it (0: nobody), as the host has it. */
        int player() {
            return host == null ? 0 : host.player();
        }

        /** Whether a game is on, as it is seen. */
        boolean busy() {
            return seen.busy();
        }

        /** The room's point at (u, w) on the playfield, {@code h} out of it. */
        double x(double u, double w, double h) {
            return table.worldX(u, w, h);
        }

        double y(double w, double h) {
            return table.worldY(w, h);
        }

        double z(double u, double w, double h) {
            return table.worldZ(u, w, h);
        }
    }

    private static final int PAST = 256;
    /** A correction bigger than this (metres) is jumped, not smoothed. */
    private static final double JUMP = 0.06;
    /** How long a correction takes to fade, seconds (to a third of it). */
    private static final double SMOOTH = 0.05;
    /** The most inputs played again on the host's word (a second and a half's worth). */
    private static final int MOST_AHEAD = 90;
    /** The big moments (shown large, and in the banner): these events. */
    private static final int[] BIG = {Pinball.EV_JACKPOT, Pinball.EV_MULTIBALL, Pinball.EV_EXTRA, Pinball.EV_SKILL,
            Pinball.EV_TILT, Pinball.EV_LOCKED, Pinball.EV_SAVED, Pinball.EV_EXTRA_LIT, Pinball.EV_LOCK_LIT,
            Pinball.EV_WARNING, Pinball.EV_MULTIPLIER, Pinball.EV_SHOOT_AGAIN, Pinball.EV_BANK, Pinball.EV_STANDUPS};

    private final Map<Integer, Shown> shown = new HashMap<>();
    private List<PinballTable> tables = List.of();
    private World tablesOf;
    private final Pinball pred = new Pinball(), prev = new Pinball();

    /** The room's pinball tables (as the host's world has them). */
    List<PinballTable> tables() {
        return tables;
    }

    /** Table {@code id} as shown, or null. */
    Shown shown(String id) {
        PinballTable t = PinballTable.find(tables, id);
        return t == null ? null : shown.get(t.number());
    }

    /** Every table as shown. */
    List<Shown> all() {
        List<Shown> out = new ArrayList<>();
        for (PinballTable t : tables) {
            Shown s = shown.get(t.number());
            if (s != null) out.add(s);
        }
        return out;
    }

    /** The table {@code st} stands at, or null. */
    PinballTable standingAt(PlayerState st) {
        for (PinballTable t : tables) if (t.standing(st)) return t;
        return null;
    }

    // ------------------------------------------------------------------ the buttons, and the hands on them

    /**
     * Where player {@code id} (standing as {@code st}) has their hands this frame: at a pinball table, on the
     * flipper buttons in its sides, the right on the right one (pressed in while its flipper is up), the body
     * upright where it stands (seven numbers: {@link Avatar#reach}); null: nowhere.
     */
    double[] hand(int id, PlayerState st) {
        if (st == null || !st.atTable) return null;
        for (Shown sh : shown.values()) {
            PinballTable t = sh.table;
            if (!t.standing(st)) continue;
            double[] r = button(sh, 1), l = button(sh, 0);
            return new double[]{r[0], r[1], r[2], l[0], l[1], l[2], 2};
        }
        return null;
    }

    /** Flipper {@code f}'s button as drawn (in the room): pressed in a little while its flipper is held up. */
    static double[] button(Shown sh, int f) {
        double in = sh.seen.flipperHeld(f) ? PinballProps.BUTTON_PRESS : 0;
        double u = f == 0 ? PinballProps.CAB_LEFT - PinballProps.BUTTON_OUT + in
                : PinballProps.CAB_RIGHT + PinballProps.BUTTON_OUT - in;
        return new double[]{sh.x(u, PinballProps.BUTTON_W, PinballProps.BUTTON_H),
                sh.y(PinballProps.BUTTON_W, PinballProps.BUTTON_H), sh.z(u, PinballProps.BUTTON_W, PinballProps.BUTTON_H)};
    }

    // ------------------------------------------------------------------ each frame

    /** Every table moved on to this frame ({@code dt} seconds since the last), with its sounds. */
    void update(Session s, double dt, Stage stage) {
        World w = s == null ? null : s.world();
        if (w != tablesOf) {
            tables = PinballTable.of(w);
            tablesOf = w;
            shown.clear();
        }
        if (s == null) return;
        PlayerState me = s.meNow();
        Predictor pr = s.predictor();
        double at = s.interpolator().renderTick();
        for (PinballTable t : tables) {
            ArrayDeque<Session.PinballFrame> frames = s.pinballFrames(t.number());
            if (frames.isEmpty()) continue;
            Shown sh = shown.computeIfAbsent(t.number(), k -> new Shown(t));
            Session.PinballFrame newest = frames.peekLast();
            sh.host = newest.pinball();
            boolean mine = pr != null && sh.host.player() == s.myId() && sh.host.here() && t.standing(me);
            if (mine != sh.mine) {
                Arrays.fill(sh.err, 0);
                Arrays.fill(sh.pastSeq, Integer.MIN_VALUE);
                sh.shownSeq = Integer.MIN_VALUE;
            }
            sh.mine = mine;
            if (mine) {
                predict(sh, newest, pr, s.tickFraction(), dt);
            } else {
                // the two snapshots round the moment the others are drawn at
                Session.PinballFrame fa = null, fb = null;
                if (!Double.isNaN(at)) {
                    for (Session.PinballFrame f : frames) {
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
                double k = fb.tick() == fa.tick() ? 0
                        : Math.max(0, Math.min(1, (at - fa.tick()) / (double) (fb.tick() - fa.tick())));
                between(sh, fa.pinball(), fb.pinball(), k);
            }
            heard(sh, dt, stage, s.myId());
        }
    }

    /** The table moved on from the host's newest word by the player's own inputs since; drawn between the last two. */
    private void predict(Shown sh, Session.PinballFrame newest, Predictor pr, double alpha, double dt) {
        pred.copyFrom(newest.pinball());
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
            if (in != null) pred.replay(in.buttons, in.moveX, in.moveZ);
            int i = Math.floorMod(seq, PAST);
            sh.pastSeq[i] = seq;
            double[] p = sh.past[i];
            p[0] = pred.ballU(0);
            p[1] = pred.ballW(0);
            p[2] = pred.ballU(1);
            p[3] = pred.ballW(1);
            p[4] = pred.flipperAngle(0);
            p[5] = pred.flipperAngle(1);
            if (seq == seen) now = p.clone();
        }
        // what the host's new word changed about the moment shown last frame: smoothed away from there
        if (was != null && now != null) {
            for (int k = 0; k < 6; k++) sh.err[k] += was[k] - now[k];
        }
        for (int b = 0; b < 2; b++) {
            if (Math.hypot(sh.err[2 * b], sh.err[2 * b + 1]) > JUMP || !pred.ballOn(b)) {
                sh.err[2 * b] = sh.err[2 * b + 1] = 0;
            }
        }
        double fade = Math.exp(-dt / SMOOTH);
        for (int k = 0; k < 6; k++) sh.err[k] *= fade;
        sh.shownSeq = next - 1;
        for (int b = 0; b < 2; b++) {
            sh.on[b] = pred.ballOn(b);
            sh.held[b] = pred.ballHeld(b);
            boolean smooth = prev.ballOn(b) && prev.ballHeld(b) == pred.ballHeld(b)
                    && Math.hypot(prev.ballU(b) - pred.ballU(b), prev.ballW(b) - pred.ballW(b)) < JUMP;
            double u0 = smooth ? prev.ballU(b) : pred.ballU(b), w0 = smooth ? prev.ballW(b) : pred.ballW(b);
            sh.bu[b] = u0 + (pred.ballU(b) - u0) * alpha + sh.err[2 * b];
            sh.bw[b] = w0 + (pred.ballW(b) - w0) * alpha + sh.err[2 * b + 1];
        }
        for (int f = 0; f < 2; f++) {
            sh.flip[f] = prev.flipperAngle(f) + (pred.flipperAngle(f) - prev.flipperAngle(f)) * alpha + sh.err[4 + f];
        }
        sh.pull = prev.pulled() + (pred.pulled() - prev.pulled()) * alpha;
        sh.seen.copyFrom(pred);
    }

    /** The table as the snapshots had it at the moment drawn ({@code t} of the way from {@code a} to {@code b}). */
    private static void between(Shown sh, Pinball a, Pinball b, double t) {
        Pinball near = t < 0.5 ? a : b;
        for (int i = 0; i < 2; i++) {
            sh.on[i] = near.ballOn(i);
            sh.held[i] = near.ballHeld(i);
            boolean smooth = a.ballOn(i) && b.ballOn(i) && a.ballHeld(i) == b.ballHeld(i)
                    && Math.hypot(a.ballU(i) - b.ballU(i), a.ballW(i) - b.ballW(i)) < 0.3;
            sh.bu[i] = smooth ? lerp(a.ballU(i), b.ballU(i), t) : near.ballU(i);
            sh.bw[i] = smooth ? lerp(a.ballW(i), b.ballW(i), t) : near.ballW(i);
        }
        for (int f = 0; f < 2; f++) sh.flip[f] = lerp(a.flipperAngle(f), b.flipperAngle(f), t);
        sh.pull = lerp(a.pulled(), b.pulled(), t);
        sh.seen.copyFrom(near);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    // ------------------------------------------------------------------ what is heard

    /** The table's sounds and moments: each thing hit, lit and won as it happens (the player's own at once). */
    private void heard(Shown sh, double dt, Stage stage, int me) {
        for (int i = 0; i < sh.since.length; i++) sh.since[i] += dt;
        sh.sinceNews += dt;
        sh.sinceOver += dt;
        Pinball p = sh.seen;
        int events = p.events();
        if (sh.eventsHeard < 0) {
            sh.eventsHeard = events;
            sh.phaseHeard = p.phase();
            return;
        }
        int fresh = (events - sh.eventsHeard) & 0xFFFF;
        // (a correction that took back what was heard: nothing again; a long gap: the last few)
        if (fresh > 0x8000) fresh = 0;
        boolean mine = sh.mine || sh.player() == me && me > 0;
        double near = mine ? 1 : 0.75;
        for (int k = Math.min(fresh, 4) - 1; k >= 0; k--) {
            int ev = p.lastEvent(k);
            if (ev <= 0 || ev >= sh.since.length) continue;
            sh.since[ev] = 0;
            sound(sh, stage, ev, near);
            for (int big : BIG) {
                if (ev == big) {
                    sh.news = ev;
                    sh.sinceNews = 0;
                    sh.newsPoints = ev == Pinball.EV_JACKPOT ? Math.max(0, p.jackpot() - Pinball.JACKPOT_UP) : 0;
                }
            }
            if (ev == Pinball.EV_OVER) {
                sh.overScore = p.lastScore();
                sh.overBy = p.lastPlayer();
                sh.sinceOver = 0;
            }
        }
        sh.eventsHeard = events;
        // the bonus counted up at the end of a ball: a tick for each step of it
        if (p.phase() == Pinball.Phase.BONUS && p.counting() > 0) {
            sh.bonusTick -= dt;
            if (sh.bonusTick <= 0) {
                sh.bonusTick = 0.075;
                play(stage, SoundKeys.pinball("bonus"), sh.x(0, 0.3, 0), sh.y(0.3, 0), sh.z(0, 0.3, 0), 0.5 * near);
            }
        }
        sh.phaseHeard = p.phase();
    }

    /** What event {@code ev} sounds like, where on the table it happens. */
    private static void sound(Shown sh, Stage stage, int ev, double near) {
        String key = null;
        double u = 0, w = 0.5, v = 0.8;
        if (ev == Pinball.EV_FLIP || ev == Pinball.EV_FLIP + 1) {
            key = "flipper";
            u = Playfield.FLIPPER_U * Playfield.side(ev - Pinball.EV_FLIP);
            w = Playfield.FLIPPER_W;
            v = 0.7;
        } else if (ev >= Pinball.EV_SLING && ev < Pinball.EV_SLING + 2) {
            key = "sling";
            u = Playfield.SLING_AU * Playfield.side(ev - Pinball.EV_SLING);
            w = 0.27;
        } else if (ev >= Pinball.EV_BUMPER && ev < Pinball.EV_BUMPER + 3) {
            key = "bumper";
            u = Playfield.BUMPERS[ev - Pinball.EV_BUMPER][0];
            w = Playfield.BUMPERS[ev - Pinball.EV_BUMPER][1];
        } else if (ev >= Pinball.EV_TARGET && ev < Pinball.EV_TARGET + 3) {
            key = "target";
            u = Playfield.TARGET_U;
        } else if (ev >= Pinball.EV_STANDUP && ev < Pinball.EV_STANDUP + 2) {
            key = "standup";
            u = Playfield.STANDUP_U;
        } else if (ev >= Pinball.EV_LANE && ev < Pinball.EV_LANE + 3
                || ev >= Pinball.EV_INLANE && ev < Pinball.EV_OUTLANE + 2) {
            key = "lane";
            v = 0.55;
        } else {
            switch (ev) {
                case Pinball.EV_SAUCER -> key = "saucer";
                case Pinball.EV_KICK -> key = "kick";
                case Pinball.EV_DRAIN -> {
                    key = "drain";
                    w = 0;
                }
                case Pinball.EV_PLUNGE -> {
                    key = "launch";
                    u = Playfield.SHOOTER_U;
                    w = 0;
                }
                case Pinball.EV_BANK -> key = "bank";
                case Pinball.EV_LOCK_LIT, Pinball.EV_EXTRA_LIT, Pinball.EV_MULTIPLIER, Pinball.EV_LANES,
                     Pinball.EV_STANDUPS -> key = "lit";
                case Pinball.EV_LOCKED -> key = "lock";
                case Pinball.EV_MULTIBALL -> key = "multiball";
                case Pinball.EV_JACKPOT -> key = "jackpot";
                case Pinball.EV_EXTRA, Pinball.EV_SHOOT_AGAIN -> key = "extra_ball";
                case Pinball.EV_SAVED -> key = "saved";
                case Pinball.EV_SKILL -> key = "skill_shot";
                case Pinball.EV_WARNING -> key = "warning";
                case Pinball.EV_TILT -> key = "tilt";
                case Pinball.EV_NUDGE -> key = "nudge";
                case Pinball.EV_START -> key = "start";
                case Pinball.EV_OVER -> key = "game_over";
                case Pinball.EV_BALL_OVER -> key = "ball_over";
                default -> { }
            }
            if (ev == Pinball.EV_JACKPOT || ev == Pinball.EV_MULTIBALL || ev == Pinball.EV_START
                    || ev == Pinball.EV_OVER) {
                v = 1;
            }
        }
        if (key == null) return;
        play(stage, SoundKeys.pinball(key), sh.x(u, w, 0.02), sh.y(w, 0.02), sh.z(u, w, 0.02), v * near);
    }

    /** How far off a table's sounds still carry (metres), as the crowd's footsteps do. */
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
