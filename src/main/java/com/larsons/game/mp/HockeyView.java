package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.hockey.Rink;
import com.larsons.game.hockey.Table;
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
 * The air hockey tables as this player sees them this frame: where to draw each table's puck and mallets,
 * and what has just happened there (a goal, the puck sent over), for the props ({@link HockeyProps}), the
 * panel ({@link HockeyPanel}) and the sounds.
 *
 * <ul>
 *   <li><b>Watching</b> (standing round the table, or anywhere else), the table is drawn as the snapshots
 *       had it, between the two round the moment the other players are drawn at ({@code
 *       lobby/Interpolator}): puck, mallets and players' arms all move together, smoothly, a moment late.</li>
 *   <li><b>Playing</b> (at an end), the table is played on from the host's newest word with the player's
 *       own inputs since ({@link Rink}, the host's very numbers): the player's mallet goes at once where
 *       they move it and the puck comes off it at once, with the other player's mallet carried on toward
 *       where it was last aimed. When the host's word turns out otherwise (the other player did something
 *       else), the difference is smoothed away over a moment rather than jumped.</li>
 * </ul>
 */
final class HockeyView {

    /** One table as shown. */
    static final class Shown {
        final Table table;
        /** The host's newest word on it (who is where, the score, the phase); null before any. */
        Rink host;
        /** The table as it is seen this frame (played on from the host's word at the player's own table). */
        final Rink seen = new Rink();
        /** The table as it is drawn: the puck (and how far it has gone down into a goal), the mallets. */
        double pu, pv, sink;
        boolean puck;
        final double[] mu = new double[2], mv = new double[2];
        /** The end the player plays at here (-1: none, they watch). */
        int mine = -1;
        /** Seconds since the last goal (large: long ago), and the end that scored it. */
        double sinceGoal = 99;
        int goalBy = -1;
        /** Seconds since the puck was last sent over for staying too long in one half. */
        double sinceStall = 99;
        /** The last of each counter heard (the sounds are played once each). */
        private int hitsHeard, bangsHeard, goalsSeen = -1, stallsSeen = -1;
        /** What is left of a correction to the puck and the mallets (u, v each), smoothed away. */
        private final double[] err = new double[6];
        /** The positions predicted for each of the last inputs: the puck's and both mallets' (u, v each). */
        private final double[][] past = new double[PAST][6];
        private final int[] pastSeq = new int[PAST];
        private int shownSeq = Integer.MIN_VALUE;

        Shown(Table table) {
            this.table = table;
            java.util.Arrays.fill(pastSeq, Integer.MIN_VALUE);
        }

        /** Whether someone is at end {@code end} (as the host has it). */
        boolean here(int end) {
            return host != null && host.here(end);
        }
    }

    private static final int PAST = 256;
    /** A correction bigger than this (metres: the puck served, a goal the host did not give) is jumped, not smoothed. */
    private static final double JUMP = 0.25;
    /** How long a correction takes to fade, seconds (to a third of it). */
    private static final double SMOOTH = 0.07;
    /** The most inputs played again on the host's word (a second and a half's worth). */
    private static final int MOST_AHEAD = 90;

    private final Map<Integer, Shown> shown = new HashMap<>();
    private List<Table> tables = List.of();
    private World tablesOf;
    private final Rink pred = new Rink(), prev = new Rink(), a = new Rink(), b = new Rink();

    /** The room's tables (as the host's world has them). */
    List<Table> tables() {
        return tables;
    }

    /** Table {@code id} as shown, or null. */
    Shown shown(String id) {
        Table t = Table.find(tables, id);
        return t == null ? null : shown.get(t.number());
    }

    /** Every table as shown. */
    List<Shown> all() {
        List<Shown> out = new ArrayList<>();
        for (Table t : tables) {
            Shown s = shown.get(t.number());
            if (s != null) out.add(s);
        }
        return out;
    }

    /** The table and end the player plays at, or null. */
    Shown playing() {
        for (Shown s : shown.values()) if (s.mine >= 0) return s;
        return null;
    }

    /** Which end of {@code t} the player stands at to play (-1: neither). */
    static int endOf(Table t, PlayerState me) {
        if (me == null || !me.atTable) return -1;
        for (int e = 0; e < 2; e++) {
            World.Seat at = t.ends()[e];
            if (Math.hypot(me.x - at.x(), me.z - at.z()) < 0.3) return e;
        }
        return -1;
    }

    /** How high over the surface a player's palm is on the mallet (on top of its knob), metres. */
    static final double GRIP = 0.105;

    /**
     * Where player {@code id} (standing as {@code st}) has their hands this frame: the right on their mallet, then
     * the left resting on the end rail at their left (where their body, following the mallet, has it); null:
     * nowhere.
     */
    double[] hand(int id, PlayerState st) {
        if (st == null || !st.atTable) return null;
        for (Shown sh : shown.values()) {
            int e = endOf(sh.table, st);
            if (e < 0 || !sh.here(e)) continue;
            Table t = sh.table;
            if (id == eyesOf && eyes != null) return seenHand(t, e, st, sh);
            // (the player's right is +v at end 0 and -v at end 1; their body follows the mallet across)
            double right = -Rink.side(e), body = Math.max(-0.42, Math.min(0.42, sh.mv[e] - right * 0.18));
            double rv = body - right * 0.24;
            if (Math.abs(rv) < Rink.GOAL + 0.03) rv = Math.copySign(Rink.GOAL + 0.03, rv == 0 ? -right : rv);
            rv = Math.max(-(Rink.W + 0.02), Math.min(Rink.W + 0.02, rv));
            double ru = Rink.side(e) * (Rink.L + 0.03);
            return new double[]{t.worldX(sh.mu[e], sh.mv[e]), t.y() + GRIP, t.worldZ(sh.mu[e], sh.mv[e]),
                    t.worldX(ru, rv), t.y() + RAIL_REST, t.worldZ(ru, rv)};
        }
        return null;
    }

    /** How high over the surface the free hand's palm rests on the end rail (its top, and the palm), metres. */
    static final double RAIL_REST = 0.08;

    /** The player seeing the table through their own eyes this frame (0: nobody), and where those are. */
    private int eyesOf;
    private double[] eyes;

    /** Player {@code id} sees the table from (x, y, z), their own eyes (0: nobody does now). */
    void eyes(int id, double x, double y, double z) {
        eyesOf = id;
        eyes = id == 0 ? null : new double[]{x, y, z};
    }

    /**
     * The hand of a player seeing the table through their own eyes: their body stands upright (bowed over the
     * table it would fill the view), so the hand is put where the arm reaches along the line from the eyes to
     * the mallet's knob - on the knob, as those eyes see it. Four numbers: the hand, then 1 (the body upright).
     */
    private double[] seenHand(Table t, int e, PlayerState st, Shown sh) {
        double kx = t.worldX(sh.mu[e], sh.mv[e]), ky = t.y() + GRIP, kz = t.worldZ(sh.mu[e], sh.mv[e]);
        double yaw = t.yaw(e), rx = -Math.cos(yaw), rz = Math.sin(yaw), fx = Math.sin(yaw), fz = Math.cos(yaw);
        // the right shoulder: the body across with the mallet and a little back (as Avatar draws it), the
        // shoulder right of its middle
        double across = (kx - st.x) * rx + (kz - st.z) * rz;
        double side = Math.max(-0.42, Math.min(0.42, across - 0.18)) + 0.18;
        double sx = st.x + rx * side - fx * Avatar.SEEN_BACK, sy = st.y + SHOULDER;
        double sz = st.z + rz * side - fz * Avatar.SEEN_BACK;
        double ux = kx - eyes[0], uy = ky - eyes[1], uz = kz - eyes[2], ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (ul < 1e-6) return new double[]{kx, ky, kz, 1};
        ux /= ul;
        uy /= ul;
        uz /= ul;
        // the far point of the line from the eyes the arm reaches: |eyes + d u - shoulder| = ARM
        double ox = eyes[0] - sx, oy = eyes[1] - sy, oz = eyes[2] - sz;
        double b = ox * ux + oy * uy + oz * uz, c = ox * ox + oy * oy + oz * oz - ARM * ARM, disc = b * b - c;
        double d = disc <= 0 ? -b : -b + Math.sqrt(disc);
        d = Math.max(0.2, Math.min(ul, d));
        return new double[]{eyes[0] + ux * d, eyes[1] + uy * d, eyes[2] + uz * d, 1};
    }

    /** About how high a body's shoulder is, and how far its arm reaches with the palm (metres). */
    static final double SHOULDER = 1.39, ARM = 0.47;

    /** The player at end {@code end} of {@code t}, as {@code s} has everyone this frame, or 0. */
    static int playerAt(Session s, Table t, int end) {
        PlayerState me = s.meNow();
        if (me != null && endOf(t, me) == end) return s.myId();
        for (Map.Entry<Integer, PlayerState> e : s.others().entrySet()) {
            if (endOf(t, e.getValue()) == end) return e.getKey();
        }
        return 0;
    }

    /** Every table moved on to this frame ({@code dt} seconds since the last), with its sounds. */
    void update(Session s, double dt, Stage stage) {
        World w = s == null ? null : s.world();
        if (w != tablesOf) {
            tables = Table.of(w);
            tablesOf = w;
            shown.clear();
        }
        if (s == null) return;
        PlayerState me = s.meNow();
        Predictor pr = s.predictor();
        for (Table t : tables) {
            ArrayDeque<Session.RinkFrame> frames = s.rinkFrames(t.number());
            if (frames.isEmpty()) continue;
            Shown sh = shown.computeIfAbsent(t.number(), k -> new Shown(t));
            Session.RinkFrame newest = frames.peekLast();
            sh.host = newest.rink();
            int end = endOf(t, me);
            if (end >= 0 && !newest.rink().here(end)) end = -1;
            if (end != sh.mine) {
                java.util.Arrays.fill(sh.err, 0);
                java.util.Arrays.fill(sh.pastSeq, Integer.MIN_VALUE);
                sh.shownSeq = Integer.MIN_VALUE;
            }
            sh.mine = end;
            Rink drawn;
            if (end >= 0 && pr != null) {
                drawn = predict(sh, newest, pr, end, s.tickFraction(), dt);
            } else {
                drawn = between(sh, frames, s.interpolator().renderTick());
            }
            sh.seen.copyFrom(drawn);
            heard(sh, drawn, newest.rink(), dt, stage);
        }
    }

    /** The table played on from the host's newest word with the player's own inputs since; drawn between the last two. */
    private Rink predict(Shown sh, Session.RinkFrame newest, Predictor pr, int end, double alpha, double dt) {
        pred.copyFrom(newest.rink());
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
            if (in != null && in.has(PlayerInput.AIM)) pred.aim(end, in.aimU / 1000.0, in.aimV / 1000.0);
            pred.step();
            pred.quantize();
            int i = Math.floorMod(seq, PAST);
            sh.pastSeq[i] = seq;
            double[] p = sh.past[i];
            p[0] = pred.puckU();
            p[1] = pred.puckV();
            p[2] = pred.malletU(0);
            p[3] = pred.malletV(0);
            p[4] = pred.malletU(1);
            p[5] = pred.malletV(1);
            if (seq == seen) now = p.clone();
        }
        // what the host's new word changed about the moment shown last frame: smoothed away from there
        if (was != null && now != null) {
            for (int k = 0; k < 6; k++) sh.err[k] += was[k] - now[k];
        }
        if (Math.hypot(sh.err[0], sh.err[1]) > JUMP) sh.err[0] = sh.err[1] = 0;
        for (int k = 2; k < 6; k += 2) if (Math.hypot(sh.err[k], sh.err[k + 1]) > JUMP) sh.err[k] = sh.err[k + 1] = 0;
        double fade = Math.exp(-dt / SMOOTH);
        for (int k = 0; k < 6; k++) sh.err[k] *= fade;
        sh.shownSeq = next - 1;
        boolean puck = pred.phase() == Rink.Phase.PLAY && prev.phase() == Rink.Phase.PLAY;
        double f = puck ? alpha : 1;
        sh.pu = prev.puckU() + (pred.puckU() - prev.puckU()) * f + sh.err[0];
        sh.pv = prev.puckV() + (pred.puckV() - prev.puckV()) * f + sh.err[1];
        for (int e = 0; e < 2; e++) {
            sh.mu[e] = prev.malletU(e) + (pred.malletU(e) - prev.malletU(e)) * alpha + sh.err[2 + 2 * e];
            sh.mv[e] = prev.malletV(e) + (pred.malletV(e) - prev.malletV(e)) * alpha + sh.err[3 + 2 * e];
        }
        sh.puck = pred.phase() != Rink.Phase.IDLE;
        sh.sink = pred.phase() == Rink.Phase.GOAL || pred.phase() == Rink.Phase.OVER ? 1 : 0;
        return pred;
    }

    /** The table as the snapshots had it at host tick {@code at} (between the two round it). */
    private Rink between(Shown sh, ArrayDeque<Session.RinkFrame> frames, double at) {
        Session.RinkFrame fa = null, fb = null;
        if (!Double.isNaN(at)) {
            for (Session.RinkFrame f : frames) {
                if (f.tick() <= at) fa = f;
                else {
                    fb = f;
                    break;
                }
            }
        }
        if (fa == null && fb == null) fa = frames.peekLast();
        if (fa == null) fa = fb;
        if (fb == null) fb = fa;
        a.copyFrom(fa.rink());
        b.copyFrom(fb.rink());
        double t = fb.tick() == fa.tick() ? 0 : Math.max(0, Math.min(1, (at - fa.tick()) / (fb.tick() - fa.tick())));
        boolean smooth = a.phase() == b.phase()
                && Math.hypot(a.puckU() - b.puckU(), a.puckV() - b.puckV()) < JUMP;
        sh.pu = smooth ? a.puckU() + (b.puckU() - a.puckU()) * t : (t < 0.5 ? a : b).puckU();
        sh.pv = smooth ? a.puckV() + (b.puckV() - a.puckV()) * t : (t < 0.5 ? a : b).puckV();
        for (int e = 0; e < 2; e++) {
            boolean still = a.here(e) == b.here(e);
            sh.mu[e] = still ? a.malletU(e) + (b.malletU(e) - a.malletU(e)) * t : b.malletU(e);
            sh.mv[e] = still ? a.malletV(e) + (b.malletV(e) - a.malletV(e)) * t : b.malletV(e);
        }
        Rink shownAs = t < 0.5 ? a : b;
        sh.puck = shownAs.phase() != Rink.Phase.IDLE;
        sh.sink = shownAs.phase() == Rink.Phase.GOAL || shownAs.phase() == Rink.Phase.OVER ? 1 : 0;
        return shownAs;
    }

    /** The table's sounds and moments: the puck hit and off the rails (as drawn), a goal (the host's word). */
    private void heard(Shown sh, Rink drawn, Rink host, double dt, Stage stage) {
        sh.sinceGoal += dt;
        sh.sinceStall += dt;
        Table t = sh.table;
        double x = t.worldX(sh.pu, sh.pv), z = t.worldZ(sh.pu, sh.pv), y = t.y();
        int hits = drawn.hits() & 0xFF, bangs = drawn.bangs() & 0xFF;
        int dh = (hits - sh.hitsHeard) & 0xFF, db = (bangs - sh.bangsHeard) & 0xFF;
        if (dh > 0 && dh < 100) {
            sh.hitsHeard = hits;
            play(stage, SoundKeys.airHockey("hit"), x, y, z, 0.35 + Math.min(0.65, drawn.hitSpeed() / 5));
        } else if (dh >= 100) {
            sh.hitsHeard = hits;        // (a mistaken hit the host never had: nothing to hear)
        }
        if (db > 0 && db < 100) {
            sh.bangsHeard = bangs;
            play(stage, SoundKeys.airHockey("rail"), x, y, z, 0.25 + Math.min(0.6, drawn.bangSpeed() / 6));
        } else if (db >= 100) {
            sh.bangsHeard = bangs;
        }
        int goals = host.goals() & 0xFF, stalls = host.stalls() & 0xFF;
        if (sh.goalsSeen >= 0 && goals != sh.goalsSeen) {
            sh.sinceGoal = 0;
            sh.goalBy = host.lastGoal();
            play(stage, SoundKeys.airHockey("goal"), t.x(), y + 1.2, t.z(), 0.9);
        }
        if (sh.stallsSeen >= 0 && stalls != sh.stallsSeen) sh.sinceStall = 0;
        sh.goalsSeen = goals;
        sh.stallsSeen = stalls;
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
