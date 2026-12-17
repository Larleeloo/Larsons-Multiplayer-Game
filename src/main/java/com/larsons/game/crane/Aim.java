package com.larsons.game.crane;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Playing the claw machine without hands: a plush that lies clear (the claw, come down over it, would close round
 * it and nothing else), the claw steered over it - a little off, as a person's eye has it ({@code err} metres, at
 * random) - and dropped. The bots' way, and {@code --open=crane+play}'s.
 */
public final class Aim {

    private final Random random;
    private final double err;
    /** The plush gone for (its place; -1: none yet) and where the claw is steered to. */
    private int target = -1;
    private double au, aw;
    private int playsSeen = -1;

    /** Aiming {@code err} metres off, about (0: dead on). */
    public Aim(long seed, double err) {
        this.random = new Random(seed);
        this.err = err;
    }

    /**
     * The stick (u, w: -1..1) and the drop button (1: pressed) for this tick, steering the claw as {@code c} has it
     * to the plush gone for; nothing while no play of its own is on.
     */
    public double[] steer(Crane c) {
        if (c.phase() != Crane.Phase.AIM) return new double[]{0, 0, 0};
        if (c.plays() != playsSeen || target < 0 || c.plush(target) == null || c.plush(target).state() != Plush.State.REST) {
            playsSeen = c.plays();
            target = choose(c, random);
            if (target < 0) return new double[]{0, 0, 1};
            Plush p = c.plush(target);
            au = Crane.clamp(p.u() + random.nextGaussian() * err, -Crane.REACH_U, Crane.REACH_U);
            aw = Crane.clamp(p.w() + random.nextGaussian() * err, -Crane.REACH_W, Crane.REACH_W);
        }
        double du = au - c.clawU(), dw = aw - c.clawW();
        double su = Crane.clamp(du / 0.06, -1, 1), sw = Crane.clamp(dw / 0.06, -1, 1);
        boolean there = Math.hypot(du, dw) < 0.006 && Math.hypot(c.clawSpeedU(), c.clawSpeedW()) < 0.03;
        return new double[]{su, sw, there || c.secondsLeft() < 1.5 ? 1 : 0};
    }

    /** Where it steers the claw to (u, w), or null before it has chosen. */
    public double[] aimingAt() {
        return target < 0 ? null : new double[]{au, aw};
    }

    /** A plush lying clear within the claw's reach, at random (none clear: any lying in the pit; none: -1). */
    public static int choose(Crane c, Random random) {
        List<Integer> ok = new ArrayList<>(), any = new ArrayList<>();
        for (int i = 0; i < Crane.SLOTS; i++) {
            Plush p = c.plush(i);
            if (p == null || p.state() != Plush.State.REST) continue;
            if (Math.abs(p.u()) > Crane.REACH_U || Math.abs(p.w()) > Crane.REACH_W) continue;
            any.add(i);
            if (clear(c, i)) ok.add(i);
        }
        List<Integer> from = ok.isEmpty() ? any : ok;
        return from.isEmpty() ? -1 : from.get(random.nextInt(from.size()));
    }

    /** Whether the claw, come down over plush {@code i} (or a little off it, any way), closes round it. */
    public static boolean clear(Crane c, int i) {
        Plush p = c.plush(i);
        if (p == null) return false;
        for (double[] o : new double[][]{{0, 0}, {0.008, 0}, {-0.008, 0}, {0, 0.008}, {0, -0.008}}) {
            if (c.under(p.u() + o[0], p.w() + o[1]) != i) return false;
        }
        return true;
    }
}
