package com.larsons.game.hockey;

import com.larsons.game.lobby.Move;
import com.larsons.game.net.Wire;

/**
 * The air hockey table as the host plays it: the puck gliding on its air, the
 * two mallets, the rails and the goals - and the rules of a game to seven.
 *
 * <p><b>Where things are.</b> Everything is on the table's own surface, in
 * metres from its middle: {@code u} along it, from end 0 ({@code -L}) to end
 * 1 ({@code +L}), and {@code v} across it ({@code -W} to {@code +W}). Each
 * player has an end - its goal a slot in the middle of that end's rail - and
 * the half of the table on their side of the centre line, which their mallet
 * cannot leave.
 *
 * <p><b>One tick at a time.</b> Each tick ({@link Move#TICK}) each mallet
 * goes toward where its player aims it ({@link #aim}), no faster than
 * {@link #MALLET_MAX}, and the puck moves on in {@link #SUBSTEPS} small steps,
 * off the rails, the goals' posts and the mallets (a mallet moving into the
 * puck hits it as hard as it moves). Nothing here is random and nothing reads
 * a clock, and {@link #quantize} rounds the state to what a snapshot carries
 * after every tick, so a player's game, starting from a snapshot and playing
 * its own aims from there, gets the host's numbers exactly (prediction: {@code
 * mp/HockeyView}).
 *
 * <p><b>The rules.</b> A goal is the puck all but through a goal's slot. The
 * puck then lies in it a moment ({@link #GOAL_PAUSE}) and comes back on the
 * side of whoever let it in, at rest in the middle of their half. In a game
 * ({@link #newGame}) each goal counts and the first to {@link #TO_WIN} wins;
 * otherwise (before a game, between games, with one player alone) the puck is
 * played for fun and nothing counts. A puck kept in one half for
 * {@link #STALL} seconds goes over to the other side (a few seconds, when
 * nobody is at that end to hit it back). With nobody at the table the puck
 * lies still in the middle.
 */
public final class Rink {

    /** Half the playing surface's length (along u) and width (across, v), inside the rails, metres. */
    public static final double L = 1.04, W = 0.56;
    /** Half the width of a goal's mouth. */
    public static final double GOAL = 0.15;
    public static final double PUCK_R = 0.034, MALLET_R = 0.05;
    /** The fastest the puck goes, and the fastest a mallet follows its player's hand (m/s). */
    public static final double PUCK_MAX = 7.0, MALLET_MAX = 5.5;
    /** How much of the puck's speed into a rail, a mallet or a goal's post it keeps coming off. */
    public static final double WALL_BOUNCE = 0.86, MALLET_BOUNCE = 0.88, POST_BOUNCE = 0.6;
    /** The share of the puck's speed lost each second on the air. */
    public static final double GLIDE = 0.12;
    public static final int SUBSTEPS = 4;
    public static final int TO_WIN = 7;
    /** Seconds the puck lies in a goal before it comes back out. */
    public static final double GOAL_PAUSE = 1.5;
    /** Seconds in one half before the puck goes over (and with nobody at that end to hit it). */
    public static final double STALL = 7, STALL_EMPTY = 3;
    /** Where a mallet waits, and where the puck comes back out (u, from the middle, on that end's side). */
    public static final double HOME = L - 0.2, SERVE = L * 0.5;
    /** Where a mallet with nobody at its end lies (to one side of its goal, out of play). */
    public static final double PARK_U = L - 0.1, PARK_V = W - 0.12;

    /** How far past its end's rail the puck is a goal (its middle, metres). */
    static final double IN = PUCK_R * 0.6;
    private static final double H = Move.TICK / SUBSTEPS;
    /** What is left of the puck's speed after one small step on the air. */
    private static final double GLIDE_STEP = 1 - GLIDE * H;

    /**
     * Nobody at the table (the puck lies in the middle); the puck in play; the puck in a goal, a moment; a
     * game won (the last goal's puck still in the slot, until the game is done with: {@link #endGame}).
     */
    public enum Phase { IDLE, PLAY, GOAL, OVER }

    // the puck, the mallets and where each is aimed, which ends have a player
    double pu, pv, pvu, pvv;
    final double[] mu = new double[2], mv = new double[2];
    final double[] au = new double[2], av = new double[2];
    final boolean[] here = new boolean[2];
    // the rules
    final int[] score = new int[2];
    Phase phase = Phase.IDLE;
    /** Seconds left of a goal's pause; seconds since a game was won. */
    double wait;
    /** The end the puck comes back out on next, the end that scored last, the winner of the game (-1: none). */
    int serveTo, lastGoal = -1, winner = -1;
    /** Whether a game is on (goals count). */
    boolean scoring;
    /** The half the puck is in (0, 1), and how long it has been there. */
    int half;
    double halfTime;
    /** Counters (wrapping): goals, the puck hit by a mallet, off a rail or a post, sent over for staying too long. */
    int goals, hits, bangs, stalls;
    /** How hard the last hit was (m/s into the mallet) and the last bang (into the rail). */
    double hitSpeed, bangSpeed;

    public Rink() {
        park(0);
        park(1);
        middle();
    }

    // ------------------------------------------------------------------ what the host does

    /** Whether someone is at end {@code end}: the first to come serves themselves the puck; with nobody, it rests. */
    public void here(int end, boolean there) {
        if (here[end] == there) return;
        here[end] = there;
        if (there) {
            mu[end] = side(end) * HOME;
            mv[end] = 0;
            au[end] = mu[end];
            av[end] = 0;
            if (phase == Phase.IDLE) serve(end);
        } else {
            park(end);
            if (!here[0] && !here[1]) {
                phase = Phase.IDLE;
                scoring = false;
                middle();
            }
        }
    }

    /** Where end {@code end}'s player has their mallet go (kept to their half). */
    public void aim(int end, double u, double v) {
        au[end] = clampU(end, u);
        av[end] = clampV(v);
    }

    /** A game starts: nothing to nothing, the puck to end {@code first}. */
    public void newGame(int first) {
        scoring = true;
        score[0] = score[1] = 0;
        winner = -1;
        lastGoal = -1;
        serve(first);
    }

    /** End {@code end}'s player left the game: the other end wins it, as it stands. */
    public void forfeit(int end) {
        if (!scoring || phase == Phase.OVER) return;
        winner = 1 - end;
        phase = Phase.OVER;
        wait = 0;
    }

    /** The game is done with (its results shown): the puck back in play, to the end that lost. */
    public void endGame() {
        boolean was = scoring;
        scoring = false;
        if (was && phase == Phase.OVER) {
            int to = winner < 0 ? 0 : 1 - winner;
            if (!here[to]) to = 1 - to;
            if (here[to]) serve(to);
            else idle();
        }
    }

    /** One tick. */
    public void step() {
        switch (phase) {
            case IDLE -> {
                return;
            }
            case GOAL -> {
                malletsOnly();
                if ((wait -= Move.TICK) <= 0) {
                    int to = here[serveTo] || !here[1 - serveTo] ? serveTo : 1 - serveTo;
                    serve(to);
                }
                return;
            }
            case OVER -> {
                malletsOnly();
                wait += Move.TICK;
                return;
            }
            case PLAY -> play();
        }
    }

    /** Round everything to what a snapshot carries (as it was sent, so the players start from the same numbers). */
    public void quantize() {
        pu = (float) pu;
        pv = (float) pv;
        pvu = (float) pvu;
        pvv = (float) pvv;
        for (int e = 0; e < 2; e++) {
            mu[e] = (float) mu[e];
            mv[e] = (float) mv[e];
            au[e] = mm(au[e]);
            av[e] = mm(av[e]);
        }
        wait = (float) wait;
        halfTime = (float) halfTime;
        hitSpeed = (float) hitSpeed;
        bangSpeed = (float) bangSpeed;
    }

    /** A length as a whole number of millimetres (what an aim travels as), and back. */
    public static int toMm(double metres) {
        return (int) Math.round(Math.max(-30, Math.min(30, metres)) * 1000);
    }

    public static double mm(double metres) {
        return toMm(metres) / 1000.0;
    }

    // ------------------------------------------------------------------ play

    private void play() {
        // where each mallet goes this tick, and how fast (it hits the puck as hard as it moves)
        double[] u0 = {mu[0], mu[1]}, v0 = {mv[0], mv[1]}, u1 = new double[2], v1 = new double[2];
        double[] su = new double[2], sv = new double[2];
        for (int e = 0; e < 2; e++) {
            if (!here[e]) {
                u1[e] = u0[e];
                v1[e] = v0[e];
                continue;
            }
            double du = au[e] - u0[e], dv = av[e] - v0[e];
            double d = Math.sqrt(du * du + dv * dv), most = MALLET_MAX * Move.TICK;
            if (d > most) {
                du *= most / d;
                dv *= most / d;
            }
            // (a puck wedged against a rail is not pushed on into it: the mallet only slides round it)
            double[] n = wedged(e);
            if (n != null) {
                double into = du * n[0] + dv * n[1];
                if (into > 0) {
                    du -= into * n[0];
                    dv -= into * n[1];
                }
            }
            u1[e] = u0[e] + du;
            v1[e] = v0[e] + dv;
            su[e] = du / Move.TICK;
            sv[e] = dv / Move.TICK;
        }
        for (int k = 1; k <= SUBSTEPS; k++) {
            double f = k / (double) SUBSTEPS;
            for (int e = 0; e < 2; e++) {
                if (!here[e]) continue;
                mu[e] = u0[e] + (u1[e] - u0[e]) * f;
                mv[e] = v0[e] + (v1[e] - v0[e]) * f;
            }
            pu += pvu * H;
            pv += pvv * H;
            pvu *= GLIDE_STEP;
            pvv *= GLIDE_STEP;
            rails();
            for (int e = 0; e < 2; e++) if (here[e]) mallet(e, su[e], sv[e]);
            rails();
            // a puck caught between a mallet and a rail holds the mallet back
            for (int e = 0; e < 2; e++) if (here[e]) pinned(e, u0, v0, u1, v1);
            if (Math.abs(pu) > L + IN && Math.abs(pv) < GOAL) {
                goal(pu > 0 ? 1 : 0);
                return;
            }
        }
        stall();
    }

    /**
     * The way from mallet {@code e} to the puck (u, v, unit length), when the puck touches it and is held against
     * a rail (or a goal's post) that way - pushed on, it would only be squeezed; null when it is not.
     */
    private double[] wedged(int e) {
        double reach = PUCK_R + MALLET_R, du = pu - mu[e], dv = pv - mv[e];
        double d = Math.sqrt(du * du + dv * dv);
        if (d > reach + 0.003 || d < 1e-9) return null;
        double nu = du / d, nv = dv / d, near = PUCK_R + 0.003;
        boolean held = nv < -0.2 && pv < -W + near || nv > 0.2 && pv > W - near
                || Math.abs(pv) >= GOAL && (nu < -0.2 && pu < -L + near || nu > 0.2 && pu > L - near);
        if (!held && Math.abs(pv) < GOAL + PUCK_R && Math.abs(pu) > L - near) {
            // (on a goal's post: held when the mallet pushes it onto the post)
            double cu = Math.signum(pu) * L, cv = Math.signum(pv) * GOAL;
            double pu2 = cu - pu, pv2 = cv - pv, pd = Math.sqrt(pu2 * pu2 + pv2 * pv2);
            held = pd < PUCK_R + 0.003 && pd > 1e-9 && (pu2 * nu + pv2 * nv) / pd > 0.3;
        }
        return held ? new double[]{nu, nv} : null;
    }

    /** The puck off the side rails, the end rails either side of the goals, and the goals' posts. */
    private void rails() {
        double r = PUCK_R;
        if (pv < -W + r) {
            pv = -W + r;
            if (pvv < 0) bang(-pvv, false);
        } else if (pv > W - r) {
            pv = W - r;
            if (pvv > 0) bang(pvv, false);
        }
        if (Math.abs(pv) >= GOAL) {
            if (pu < -L + r) {
                pu = -L + r;
                if (pvu < 0) bang(-pvu, true);
            } else if (pu > L - r) {
                pu = L - r;
                if (pvu > 0) bang(pvu, true);
            }
        } else {
            post(-L, -GOAL);
            post(-L, GOAL);
            post(L, -GOAL);
            post(L, GOAL);
        }
    }

    /** Off a rail: the speed into it turned round, less what the rail takes; {@code end}: an end rail (u). */
    private void bang(double into, boolean end) {
        if (end) pvu = -pvu * WALL_BOUNCE;
        else pvv = -pvv * WALL_BOUNCE;
        if (into > 0.25) {
            bangs++;
            bangSpeed = into;
        }
    }

    /** Off the corner of a goal's mouth at (cu, cv). */
    private void post(double cu, double cv) {
        double du = pu - cu, dv = pv - cv;
        double d2 = du * du + dv * dv;
        if (d2 >= PUCK_R * PUCK_R || d2 < 1e-12) return;
        double d = Math.sqrt(d2), nu = du / d, nv = dv / d;
        pu = cu + nu * PUCK_R;
        pv = cv + nv * PUCK_R;
        double into = pvu * nu + pvv * nv;
        if (into < 0) {
            pvu -= (1 + POST_BOUNCE) * into * nu;
            pvv -= (1 + POST_BOUNCE) * into * nv;
            if (-into > 0.25) {
                bangs++;
                bangSpeed = -into;
            }
        }
    }

    /** Mallet {@code e}, moving at (su, sv), against the puck. */
    private void mallet(int e, double su, double sv) {
        double reach = PUCK_R + MALLET_R;
        double du = pu - mu[e], dv = pv - mv[e];
        double d2 = du * du + dv * dv;
        if (d2 >= reach * reach) return;
        double nu, nv;
        if (d2 < 1e-12) {
            nu = side(1 - e);
            nv = 0;
        } else {
            double d = Math.sqrt(d2);
            nu = du / d;
            nv = dv / d;
        }
        pu = mu[e] + nu * reach;
        pv = mv[e] + nv * reach;
        double into = (pvu - su) * nu + (pvv - sv) * nv;
        if (into < 0) {
            pvu -= (1 + MALLET_BOUNCE) * into * nu;
            pvv -= (1 + MALLET_BOUNCE) * into * nv;
            double s = Math.sqrt(pvu * pvu + pvv * pvv);
            if (s > PUCK_MAX) {
                pvu *= PUCK_MAX / s;
                pvv *= PUCK_MAX / s;
            }
            if (-into > 0.15) {
                hits++;
                hitSpeed = -into;
            }
        }
    }

    /** The puck still in mallet {@code e} after the rails had it back: the mallet held off it, where it got to. */
    private void pinned(int e, double[] u0, double[] v0, double[] u1, double[] v1) {
        double reach = PUCK_R + MALLET_R;
        double du = mu[e] - pu, dv = mv[e] - pv;
        double d2 = du * du + dv * dv;
        if (d2 >= reach * reach * 0.999) return;
        double d = Math.sqrt(Math.max(d2, 1e-12));
        double nu = d2 < 1e-12 ? side(e) : du / d, nv = d2 < 1e-12 ? 0 : dv / d;
        mu[e] = clampU(e, pu + nu * reach);
        mv[e] = clampV(pv + nv * reach);
        // (squeezed between the two, it does not rattle: what it had toward either is gone)
        double toward = pvu * nu + pvv * nv;
        pvu -= toward * nu;
        pvv -= toward * nv;
        // (and it goes on from there: the rest of the tick's way starts where it was held)
        u0[e] = mu[e];
        v0[e] = mv[e];
        u1[e] = mu[e];
        v1[e] = mv[e];
    }

    /** Only the mallets move (the puck is in a goal, or the game is won). */
    private void malletsOnly() {
        for (int e = 0; e < 2; e++) {
            if (!here[e]) continue;
            double du = au[e] - mu[e], dv = av[e] - mv[e];
            double d = Math.sqrt(du * du + dv * dv), most = MALLET_MAX * Move.TICK;
            if (d > most) {
                du *= most / d;
                dv *= most / d;
            }
            mu[e] += du;
            mv[e] += dv;
        }
    }

    /** End {@code into}'s goal let the puck in. */
    private void goal(int into) {
        int by = 1 - into;
        goals++;
        lastGoal = by;
        serveTo = into;
        // (it lies in the slot: behind the rail, out of play)
        pu = side(into) * (L + PUCK_R + 0.02);
        pv = Math.max(-GOAL + PUCK_R, Math.min(GOAL - PUCK_R, pv));
        pvu = pvv = 0;
        if (scoring) {
            score[by]++;
            if (score[by] >= TO_WIN) {
                winner = by;
                phase = Phase.OVER;
                wait = 0;
                return;
            }
        }
        phase = Phase.GOAL;
        wait = GOAL_PAUSE;
    }

    /** The puck too long in one half: over to the other end. */
    private void stall() {
        int now = pu < 0 ? 0 : 1;
        if (now != half) {
            half = now;
            halfTime = 0;
            return;
        }
        halfTime += Move.TICK;
        if (halfTime > (here[now] ? STALL : STALL_EMPTY)) {
            int to = here[1 - now] ? 1 - now : now;
            stalls++;
            serve(to);
        }
    }

    /** The puck at rest in the middle of end {@code end}'s half, in play. */
    private void serve(int end) {
        pu = side(end) * SERVE;
        pv = 0;
        pvu = pvv = 0;
        phase = Phase.PLAY;
        half = end;
        halfTime = 0;
        wait = 0;
    }

    /** Nobody to play: the puck still, in the middle. */
    private void idle() {
        phase = Phase.IDLE;
        middle();
    }

    private void middle() {
        pu = pv = pvu = pvv = 0;
        half = 0;
        halfTime = 0;
    }

    private void park(int end) {
        mu[end] = side(end) * PARK_U;
        mv[end] = PARK_V;
        au[end] = mu[end];
        av[end] = mv[end];
    }

    /** -1 for end 0, +1 for end 1: which way along u its half lies. */
    public static int side(int end) {
        return end == 0 ? -1 : 1;
    }

    /** Where end {@code end}'s mallet may be along u: its own half, off the rails and the centre line. */
    public static double clampU(int end, double u) {
        double lo = end == 0 ? -L + MALLET_R : MALLET_R, hi = end == 0 ? -MALLET_R : L - MALLET_R;
        return Math.max(lo, Math.min(hi, u));
    }

    /** Where a mallet may be across the table (v): off the side rails. */
    public static double clampV(double v) {
        return Math.max(-W + MALLET_R, Math.min(W - MALLET_R, v));
    }

    // ------------------------------------------------------------------ what is shown

    public Phase phase() {
        return phase;
    }

    public boolean scoring() {
        return scoring;
    }

    public int score(int end) {
        return score[end];
    }

    public int winner() {
        return winner;
    }

    public boolean here(int end) {
        return here[end];
    }

    /** Seconds since the game was won (in {@link Phase#OVER}). */
    public double overFor() {
        return phase == Phase.OVER ? wait : 0;
    }

    public double puckU() {
        return pu;
    }

    public double puckV() {
        return pv;
    }

    public double malletU(int end) {
        return mu[end];
    }

    public double malletV(int end) {
        return mv[end];
    }

    public int goals() {
        return goals;
    }

    public int lastGoal() {
        return lastGoal;
    }

    public int hits() {
        return hits;
    }

    public int bangs() {
        return bangs;
    }

    public int stalls() {
        return stalls;
    }

    // ------------------------------------------------------------------ on the wire

    /** Bytes {@link #write} takes. */
    public static final int BYTES = 1 + 2 + 1 + 2 + 4 + 2 * 4 + 4 * 4 + 4 * 4 + 4 * 2;

    /** As a snapshot carries it (after {@link #quantize}: exactly what the host has). */
    public void write(Wire.Writer w) {
        int flags = phase.ordinal() | (here[0] ? 4 : 0) | (here[1] ? 8 : 0) | (scoring ? 16 : 0) | (half == 1 ? 32 : 0);
        w.u8(flags);
        w.u8(score[0]).u8(score[1]);
        w.u8(serveTo | (lastGoal + 1) << 2 | (winner + 1) << 4);
        w.u8(goals & 0xFF).u8(stalls & 0xFF);
        w.u8(hits & 0xFF).u8(bangs & 0xFF).u8(speedByte(hitSpeed)).u8(speedByte(bangSpeed));
        w.f32((float) wait).f32((float) halfTime);
        w.f32((float) pu).f32((float) pv).f32((float) pvu).f32((float) pvv);
        w.f32((float) mu[0]).f32((float) mv[0]).f32((float) mu[1]).f32((float) mv[1]);
        w.i16(toMm(au[0])).i16(toMm(av[0])).i16(toMm(au[1])).i16(toMm(av[1]));
    }

    /** A table as a snapshot carried it (into this one: {@link #copyFrom}). */
    public static Rink read(Wire.Reader r) {
        Rink k = new Rink();
        int flags = r.u8();
        int p = flags & 3;
        k.phase = Phase.values()[p];
        k.here[0] = (flags & 4) != 0;
        k.here[1] = (flags & 8) != 0;
        k.scoring = (flags & 16) != 0;
        k.half = (flags & 32) != 0 ? 1 : 0;
        k.score[0] = r.u8();
        k.score[1] = r.u8();
        int ends = r.u8();
        k.serveTo = ends & 3;
        if (k.serveTo > 1) throw new Wire.Malformed("no such end");
        k.lastGoal = ((ends >> 2) & 3) - 1;
        k.winner = ((ends >> 4) & 3) - 1;
        if (k.lastGoal > 1 || k.winner > 1) throw new Wire.Malformed("no such end");
        k.goals = r.u8();
        k.stalls = r.u8();
        k.hits = r.u8();
        k.bangs = r.u8();
        k.hitSpeed = r.u8() / 20.0;
        k.bangSpeed = r.u8() / 20.0;
        k.wait = r.f32();
        k.halfTime = r.f32();
        k.pu = r.f32();
        k.pv = r.f32();
        k.pvu = r.f32();
        k.pvv = r.f32();
        k.mu[0] = r.f32();
        k.mv[0] = r.f32();
        k.mu[1] = r.f32();
        k.mv[1] = r.f32();
        k.au[0] = r.i16() / 1000.0;
        k.av[0] = r.i16() / 1000.0;
        k.au[1] = r.i16() / 1000.0;
        k.av[1] = r.i16() / 1000.0;
        if (!finite(k.pu, k.pv, k.pvu, k.pvv, k.mu[0], k.mv[0], k.mu[1], k.mv[1], k.wait, k.halfTime)) {
            throw new Wire.Malformed("not a number");
        }
        return k;
    }

    private static boolean finite(double... vs) {
        for (double v : vs) if (!Double.isFinite(v) || Math.abs(v) > 1e4) return false;
        return true;
    }

    private static int speedByte(double s) {
        return (int) Math.max(0, Math.min(255, Math.round(s * 20)));
    }

    /** Everything as {@code o} has it. */
    public Rink copyFrom(Rink o) {
        pu = o.pu;
        pv = o.pv;
        pvu = o.pvu;
        pvv = o.pvv;
        for (int e = 0; e < 2; e++) {
            mu[e] = o.mu[e];
            mv[e] = o.mv[e];
            au[e] = o.au[e];
            av[e] = o.av[e];
            here[e] = o.here[e];
            score[e] = o.score[e];
        }
        phase = o.phase;
        wait = o.wait;
        serveTo = o.serveTo;
        lastGoal = o.lastGoal;
        winner = o.winner;
        scoring = o.scoring;
        half = o.half;
        halfTime = o.halfTime;
        goals = o.goals;
        hits = o.hits;
        bangs = o.bangs;
        stalls = o.stalls;
        hitSpeed = o.hitSpeed;
        bangSpeed = o.bangSpeed;
        return this;
    }

    /** The aim end {@code end} has (u, v). */
    public double aimU(int end) {
        return au[end];
    }

    public double aimV(int end) {
        return av[end];
    }

    /** The puck's speed (u, v). */
    public double puckSpeedU() {
        return pvu;
    }

    public double puckSpeedV() {
        return pvv;
    }

    /** How hard the last hit and the last bang were (m/s, as the wire has them: twentieths). */
    public double hitSpeed() {
        return hitSpeed;
    }

    public double bangSpeed() {
        return bangSpeed;
    }

    @Override
    public String toString() {
        return String.format("rink %s puck (%.3f, %.3f) v(%.2f, %.2f) mallets (%.3f, %.3f) (%.3f, %.3f) %d-%d%s",
                phase, pu, pv, pvu, pvv, mu[0], mv[0], mu[1], mv[1], score[0], score[1], scoring ? " game" : "");
    }
}
