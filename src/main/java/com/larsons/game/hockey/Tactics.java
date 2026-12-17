package com.larsons.game.hockey;

import java.util.Random;

/**
 * How a player the program runs plays air hockey (a bot, and {@code --open=hockey+play}): where it has its
 * mallet go, from the table as it sees it ({@link Rink}). It gets in the way of a puck coming at its goal,
 * gets behind a puck that sits in its half and strikes it through at the other goal (now and then off a side
 * rail), and waits at home, in front of its goal, while the puck is away. It is a little slow to see what the
 * puck does and a little off where it puts its mallet - more so the less {@code skill} it has - so it can be
 * beaten, and scores sometimes.
 */
public final class Tactics {

    private enum Plan { HOME, GUARD, ROUND, BEHIND, STRIKE }

    private final Random random;
    /** How good it is, 0 (a beginner) to 1 (sharp): how quickly it sees things and how true it aims. */
    private final double skill;
    private double look, wantU, wantV;
    private Plan plan = Plan.HOME;
    /** The point it strikes toward this time (the far goal, or its mirror over a side rail), and a strike's follow-through. */
    private double targetV;
    private boolean bank;
    private double through;

    public Tactics(long seed, double skill) {
        this.random = new Random(seed);
        this.skill = Math.max(0, Math.min(1, skill));
        pick();
    }

    /** Where end {@code end}'s mallet should go now ({u, v}, in its half), {@code dt} seconds since it was last asked. */
    public double[] aim(Rink r, int end, double dt) {
        if ((look -= dt) <= 0) {
            look = 0.05 + (1 - skill) * 0.14 + random.nextDouble() * 0.05;
            think(r, end);
        }
        return new double[]{Rink.clampU(end, wantU), Rink.clampV(wantV)};
    }

    private void think(Rink r, int end) {
        int s = Rink.side(end);
        double homeU = s * Rink.HOME;
        if (r.phase() != Rink.Phase.PLAY) {
            home(homeU, 0);
            return;
        }
        double pu = r.puckU(), pv = r.puckV(), vu = r.puckSpeedU(), vv = r.puckSpeedV();
        double mu = r.malletU(end), mv = r.malletV(end);
        double err = (1 - skill) * 0.05 + 0.006;
        double offU = random.nextGaussian() * err, offV = random.nextGaussian() * err;
        // (how fast it goes away from this end: this end faces -s along u)
        double away = vu * -s;
        boolean mine = pu * s > 0;
        double speed = Math.hypot(vu, vv);
        if (away < -0.6) {
            // coming at it: in its way, a little out in front of the goal
            double guardU = s * (Rink.L - 0.22);
            double[] c = crossing(pu, pv, vu, vv, guardU, 1.5);
            if (c != null) {
                double cv = c[0];
                // (wide of the goal it can be let go by: it only stays toward the middle)
                if (Math.abs(cv) > Rink.GOAL + 0.12) cv *= 0.55;
                wantU = guardU + offU;
                wantV = cv + offV;
                plan = Plan.GUARD;
                return;
            }
        }
        if (mine && speed < 2.6) {
            strike(end, pu, pv, vu, vv, mu, mv, offU, offV);
            return;
        }
        // away, or past saving: home, a little across toward the puck
        home(homeU, pv * 0.35 + offV);
    }

    private void home(double u, double v) {
        if (plan != Plan.HOME) pick();
        plan = Plan.HOME;
        wantU = u;
        wantV = v;
    }

    /** The next strike's aim: the far goal (a little to one side), or off a side rail into it. */
    private void pick() {
        bank = random.nextDouble() < 0.25;
        targetV = (random.nextDouble() - 0.5) * Rink.GOAL * 0.9;
        through = 0.14 + 0.16 * skill + random.nextDouble() * 0.06;
    }

    /** The puck in its half, slow: round it if need be, behind it, then through it at the other goal. */
    private void strike(int end, double pu, double pv, double vu, double vv, double mu, double mv,
                        double offU, double offV) {
        int s = Rink.side(end);
        double reach = Rink.PUCK_R + Rink.MALLET_R;
        // where the puck will be by the time the mallet is there
        double lead = Math.min(0.3, Math.hypot(mu - pu, mv - pv) / Rink.MALLET_MAX + 0.04);
        double qu = pu + vu * lead, qv = fold(pv + vv * lead);
        double tu = -s * (Rink.L + 0.05), tv = targetV;
        if (bank) {
            // its mirror over the side rail nearer the puck: struck at that, it goes off the rail and in
            double rail = (qv >= 0 ? 1 : -1) * (Rink.W - Rink.PUCK_R);
            tv = 2 * rail - targetV;
        }
        double du = tu - qu, dv = tv - qv, dl = Math.hypot(du, dv);
        if (dl < 1e-6) {
            home(s * Rink.HOME, 0);
            return;
        }
        du /= dl;
        dv /= dl;
        double bu0 = qu - du * (reach + 0.05), bv0 = qv - dv * (reach + 0.05);
        if (Math.abs(Rink.clampU(end, bu0) - bu0) > 0.01 || Math.abs(Rink.clampV(bv0) - bv0) > 0.01) {
            // (in a corner, or against a rail, there is no getting behind it that way: it is knocked out toward
            // the middle instead)
            double eu = -s, ev = qv > 0 ? -1.2 : 1.2;
            if (Math.abs(qv) < Rink.W - reach - 0.05) ev = 0;
            double el = Math.hypot(eu, ev);
            du = eu / el;
            dv = ev / el;
        }
        // the mallet on the far side of it (between it and where it is to go): round it first
        double ahead = (mu - qu) * du + (mv - qv) * dv;
        double across = -(mu - qu) * dv + (mv - qv) * du;
        if (ahead > -reach * 0.4 && plan != Plan.STRIKE) {
            double side = across >= 0 ? 1 : -1;
            wantU = qu - du * (reach + 0.06) - dv * side * (reach + 0.09);
            wantV = qv - dv * (reach + 0.06) + du * side * (reach + 0.09);
            // (behind its own end it cannot go: there it just pushes the puck along, out of the corner)
            plan = Plan.ROUND;
            return;
        }
        double bu = qu - du * (reach + 0.05), bv = qv - dv * (reach + 0.05);
        if (plan != Plan.STRIKE && Math.hypot(mu - bu, mv - bv) > 0.06) {
            wantU = bu;
            wantV = bv;
            plan = Plan.BEHIND;
            return;
        }
        // through it, hard
        wantU = qu + du * through + offU;
        wantV = qv + dv * through + offV;
        plan = Plan.STRIKE;
    }

    /**
     * Where a puck at (pu, pv) going (vu, vv) crosses u = {@code at} - {v there, seconds} - gliding as the
     * table has it and off the side rails; null when it does not within {@code within} seconds.
     */
    static double[] crossing(double pu, double pv, double vu, double vv, double at, double within) {
        if (Math.abs(vu) < 1e-6) return null;
        // the way it goes slows as it glides: (1 - e^-gt) / g of its speed
        double need = (at - pu) / vu;
        if (need < 0) return null;
        double k = 1 - need * Rink.GLIDE;
        if (k <= 1e-6) return null;
        double t = -Math.log(k) / Rink.GLIDE;
        if (t > within) return null;
        return new double[]{fold(pv + vv * need), t};
    }

    /** A puck's v folded back off the side rails (as if they bounced it without loss). */
    static double fold(double v) {
        double lo = -(Rink.W - Rink.PUCK_R), width = 2 * (Rink.W - Rink.PUCK_R);
        double m = (v - lo) % (2 * width);
        if (m < 0) m += 2 * width;
        if (m > width) m = 2 * width - m;
        return lo + m;
    }
}
