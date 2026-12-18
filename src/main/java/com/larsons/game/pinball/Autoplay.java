package com.larsons.game.pinball;

import java.util.Random;

import static com.larsons.game.pinball.Playfield.*;

/**
 * Playing a pinball table without hands: the plunger pulled back some way and let go; a flipper flipped as a ball
 * comes down onto it, timed for a shot - it plays the flip out on a copy of the table first, and flips when the
 * ball would go the way it aims (the drop targets, the saucer, the lanes), or at the last moment to save the ball -
 * now and then a moment late, or not at all, as a person's eye has it; a ball that comes to rest on a raised flipper
 * held there a moment and then shot. The bots' way, and {@code --open=pinball+play}'s.
 */
public final class Autoplay {

    private final Random random;
    /** How often it misses a ball it should flip at (0: never), and how far off its aim is (radians). */
    private final double miss, sloppy;
    /** Ticks each flipper is held for still; how long a cradled ball is held; the plunger's pull wanted. */
    private final int[] hold = new int[2], cradle = new int[2], rest = new int[2];
    private int pullFor = -1, pulled, served = -1;
    /** For each flipper: the ball on its way down it has decided to let go by (a miss), and where it aims. */
    private final int[] missed = {-1, -1};
    private final double[] aim = {Double.NaN, Double.NaN};
    private final Pinball scratch = new Pinball();

    /** Missing about {@code miss} of the balls it could save, aiming about {@code sloppy} radians off. */
    public Autoplay(long seed, double miss, double sloppy) {
        this.random = new Random(seed);
        this.miss = miss;
        this.sloppy = sloppy;
    }

    /** The buttons for this tick (the flippers, the plunger) as {@code p} stands; nothing while no game is on. */
    public int buttons(Pinball p) {
        if (p.phase() != Pinball.Phase.PLAY || p.tilted()) {
            hold[0] = hold[1] = 0;
            cradle[0] = cradle[1] = 0;
            pullFor = -1;
            return 0;
        }
        int buttons = 0;
        // the plunger: pulled back a way for the served ball, then let go
        if (p.waiting()) {
            if (pullFor < 0) {
                pullFor = 14 + random.nextInt(Pinball.PULL_MOST - 13);
                pulled = 0;
            }
            if (pulled < pullFor) {
                pulled++;
                buttons |= Pinball.PULL;
            } else {
                pullFor = -1;
            }
        } else {
            pullFor = -1;
            pulled = 0;
        }
        for (int f = 0; f < 2; f++) {
            if (hold[f] == 0) {
                int ball = near(p, f);
                if (ball < 0) {
                    missed[f] = -1;
                    aim[f] = Double.NaN;
                } else if (missed[f] != ball) {
                    if (Double.isNaN(aim[f])) {
                        if (random.nextDouble() < miss) {
                            missed[f] = ball;
                        } else {
                            aim[f] = aimFor(f) + random.nextGaussian() * sloppy;
                        }
                    }
                    if (!Double.isNaN(aim[f]) && flipNow(p, f, ball, aim[f])) {
                        hold[f] = 12;
                        aim[f] = Double.NaN;
                    }
                }
            }
            if (rest[f] > 0) rest[f]--;
            if (hold[f] > 0) {
                if (cradle[f] == 0 && rest[f] == 0 && resting(p, f)) cradle[f] = 25 + random.nextInt(60);
                if (cradle[f] > 0) {
                    // a ball held on the flipper: let go, it rolls down it, and is shot on its way
                    if (--cradle[f] == 0) {
                        hold[f] = 0;
                        rest[f] = 30;
                    }
                } else {
                    hold[f]--;
                }
                if (hold[f] > 0) buttons |= f == 0 ? Pinball.LEFT : Pinball.RIGHT;
            }
        }
        return buttons;
    }

    /**
     * Where to send the next shot off flipper {@code f} (the angle from straight up the playfield, + to the right):
     * the drop targets or the saucer across the table, the lanes and bumpers up the middle.
     */
    private double aimFor(int f) {
        double r = random.nextDouble();
        double across = f == 0 ? 0.42 : -0.5;
        if (r < 0.45) return across;
        if (r < 0.7) return -across * 0.4;
        return random.nextGaussian() * 0.15;
    }

    /**
     * Whether to flip flipper {@code f} now for ball {@code ball}: on a copy of the table, flipped now, the ball
     * goes near the way it aims; or not flipping now, it would be past the flipper by the next tick.
     */
    private boolean flipNow(Pinball p, int f, int ball, double aimAt) {
        double now = shot(p, f, ball, 0);
        if (!Double.isNaN(now) && Math.abs(now - aimAt) < 0.12) return true;
        // the last moment: a tick on unflipped, it would be gone past the flipper's tip, or down off its end
        double later = shot(p, f, ball, 1);
        return !Double.isNaN(now) && Double.isNaN(later);
    }

    /**
     * The way the ball goes (the angle from straight up, + to the right) if flipper {@code f} is flipped after
     * {@code wait} ticks, played out on a copy; NaN: it misses the ball (or it goes down).
     */
    private double shot(Pinball p, int f, int ball, int wait) {
        scratch.copyFrom(p);
        int button = f == 0 ? Pinball.LEFT : Pinball.RIGHT;
        for (int t = 0; t < wait; t++) scratch.step(0, 0, 0);
        for (int t = 0; t < 10; t++) {
            scratch.step(button, 0, 0);
            if (!scratch.ballOn(ball) || scratch.ballHeld(ball)) return Double.NaN;
            double vu = scratch.ballSpeedU(ball), vw = scratch.ballSpeedW(ball);
            if (vw > 1.2 && scratch.ballW(ball) > FLIPPER_W + 0.02) return Math.atan2(vu, vw);
        }
        return Double.NaN;
    }

    /** A ball near flipper {@code f} that it could hit (its index; -1: none): over it, low enough, not going up fast. */
    static int near(Pinball p, int f) {
        double k = side(f), pu = k * FLIPPER_U, pw = FLIPPER_W;
        for (int i = 0; i < Pinball.MOST_BALLS; i++) {
            if (!p.ballOn(i) || p.ballHeld(i) || p.ballU(i) > LANE_WALL_U) continue;
            double du = (p.ballU(i) - pu) * k, dw = p.ballW(i) - pw;
            if (du > -0.03 && du < FLIPPER_L + 0.04 && dw > -0.05 && dw < 0.12 && p.ballSpeedW(i) < 0.6) return i;
        }
        return -1;
    }

    /** Whether a ball lies still on raised flipper {@code f} (cradled). */
    static boolean resting(Pinball p, int f) {
        double k = side(f);
        for (int i = 0; i < Pinball.MOST_BALLS; i++) {
            if (!p.ballOn(i) || p.ballHeld(i)) continue;
            double du = p.ballU(i) - k * FLIPPER_U, dw = p.ballW(i) - FLIPPER_W;
            double sp = Math.abs(p.ballSpeedU(i)) + Math.abs(p.ballSpeedW(i));
            if (du * du + dw * dw < 0.06 * 0.06 && sp < 0.08) return true;
        }
        return false;
    }
}
