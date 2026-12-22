package com.larsons.game.shooter;

import com.larsons.game.g3d.world.Bvh;

import java.util.Random;

/**
 * How somebody plays whom the program runs ({@code mp/Bot}), so that the looter-shooter can be tried without fifteen
 * friends. They go round the plain room's course and out over its hills, jump at what is in their way and across what is
 * not there, dash where a jump is not enough, slide, and shoot at the monsters they see, not all too well. They press the
 * keys anyone has, and know no more of the others than their own copy of the room shows.
 */
public final class Wits {

    /** A leg of the way is slid down (from where they are fast enough) rather than run. */
    private static final double RUN = 0, SLIDE = 1;

    /** Ways round the course ({@link PlainRoom}): places to pass, x and z, and how. */
    private static final double[][][] ROUNDS = {
            // up the stairs and over the three gaps, and back beside them
            {{0, 8, RUN}, {0, 16, RUN}, {0, 25, RUN}, {0, 36, RUN}, {0, 49, RUN}, {0, 55, RUN}, {7, 42, RUN}, {7, 10, RUN}},
            // over the ledges, to and fro, up to the highest that can be climbed
            {{11, -7.5, RUN}, {19.5, -7.5, RUN}, {19.5, -3.5, RUN}, {11, -3.5, RUN}, {11, 0.5, RUN}, {19.5, 0.5, RUN}, {19.5, 4.5, RUN}, {11, 4.5, RUN}, {11, 8.5, RUN}, {19.5, 8.5, RUN}},
            // up a slope, along the gallery, down the stairs at its end
            {{-14, -4.9, RUN}, {-30.5, -4.9, RUN}, {-31, 11, RUN}, {-31, 20, RUN}, {-18, 17, RUN}},
            // down the slide and under the beams
            {{0, -3, RUN}, {0, -12.5, RUN}, {0, -45, SLIDE}, {9, -48, RUN}, {9, -8, RUN}},
            // into the house, up its stairs, and out of a window
            {{21.4, 18, RUN}, {21.4, 25, RUN}, {25.9, 23.5, RUN}, {25.9, 30, RUN}, {23, 30, RUN}, {18.4, 25, RUN}, {18.4, 17, RUN}},
            // up the tower, one block after another
            {{-20, 24.5, RUN}, {-20, 28, RUN}, {-16.6, 28.5, RUN}, {-15.8, 32, RUN}, {-19.2, 32.6, RUN}, {-22.4, 31.2, RUN}, {-22.6, 27.4, RUN}, {-19.4, 27.6, RUN}, {-10, 20, RUN}}};

    /** How near a place counts as having passed it, metres. */
    private static final double NEAR = 0.75;
    /** From how far they take on a monster, with either gun. */
    private static final double SHORT = 26, LONG = 60;

    private final Random random;
    /** The gun of their own choice, and how far off they aim at worst, radians. */
    private final int gun;
    private final double poor;
    private final Keys keys = new Keys();
    private final Trail.Spot spot = new Trail.Spot();
    private final Bvh.Hit hit = new Bvh.Hit();

    private double[][] way = {};
    private int leg;
    private double yaw, pitch;
    private boolean begun;
    /** Buttons pressed since the last tick took them. */
    private int tap;
    /** The nearest they have come to the place they are after, and for how long that has not got better. */
    private double best, stuck;
    /** For how long something has held them up; until they jump at it again; which way they go round it, and for how long. */
    private double blocked, again, round, aside;
    private double low, slides;
    /** Whom they fight (a monster's place, -1: nobody), since when, until they look round again, and how long they leave it be. */
    private int foe = -1;
    private double fights, looks, rests;
    /** Seconds they go on firing, or do not; which way they step meanwhile; how far off they aim. */
    private double burst, steps, offYaw, offPitch;
    private int step = 1;

    public Wits(long seed) {
        random = new Random(seed * 7919 + 5);
        gun = random.nextInt(4) == 0 ? Hands.Gun.SCOPED.ordinal() : Hands.Gun.LIGHT.ordinal();
        poor = Math.toRadians(1.2 + random.nextDouble() * 1.8);
        rests = 2 + random.nextDouble() * 6;
        slides = 3 + random.nextDouble() * 8;
    }

    /** What they ask for in {@code p}, {@code dt} seconds after the last time. The same keys each time. */
    public Keys think(Play p, double dt) {
        Body b = p.now();
        if (!begun) {
            begun = true;
            yaw = b.yaw;
        }
        keys.buttons = 0;
        keys.gun = gun;
        Ground g = p.room.ground;
        if (leg >= way.length) choose(p, b);
        double tx = way[leg][0] - b.x, tz = way[leg][1] - b.z, d = Math.hypot(tx, tz);
        if (d < NEAR) {
            leg++;
            best = Double.MAX_VALUE;
            stuck = 0;
            if (leg >= way.length) choose(p, b);
            tx = way[leg][0] - b.x;
            tz = way[leg][1] - b.z;
            d = Math.hypot(tx, tz);
        }
        if (d < best - 0.3) {
            best = d;
            stuck = 0;
        } else if ((stuck += dt) > 5) {
            // no way there: somewhere else
            choose(p, b);
            return keys(b, 0, 0);
        }
        double mx = tx / Math.max(1e-6, d), mz = tz / Math.max(1e-6, d);
        look(p, b, dt);
        boolean fighting = foe >= 0;
        if (fighting) {
            fight(p, b, dt);
            // beside it rather than at it, and not too near
            double fx = spot.x - b.x, fz = spot.z - b.z, far = Math.max(0.01, Math.hypot(fx, fz));
            if ((steps -= dt) <= 0) {
                steps = 0.5 + random.nextDouble() * 1.3;
                step = random.nextInt(5) == 0 ? 0 : -step == 0 ? 1 : -step;
            }
            double to = far < 5 ? -1 : far > 14 && gun == 0 ? 0.7 : 0;
            double nx = fx / far * to - fz / far * step * 0.8, nz = fz / far * to + fx / far * step * 0.8;
            mx = mx * 0.25 + nx;
            mz = mz * 0.25 + nz;
            double l = Math.hypot(mx, mz);
            if (l > 1) {
                mx /= l;
                mz /= l;
            }
            if (far < 2.6 && b.shove == 0) press(Keys.SHOVE);
            else if (far < 2.2 && random.nextDouble() < dt * 1.5) press(Keys.JUMP);
        } else {
            turn(Math.atan2(mx, mz) + 0.25 * Math.sin(best * 0.7), -0.03, dt, 7);
            keys.buttons |= Keys.SPRINT;
        }
        // round what a jump does not help against
        if (aside > 0) {
            aside -= dt;
            double x = mx * 0.3 - mz * round, z = mz * 0.3 + mx * round;
            mx = x;
            mz = z;
        }
        feet(g, b, mx, mz, dt, fighting);
        return keys(b, mx, mz);
    }

    /** A tick has been played with what they asked for: what they had pressed for a moment is let go. */
    public void taken() {
        tap = 0;
    }

    private void press(int button) {
        tap |= button;
    }

    /** Push along (mx, mz), whichever way they look. */
    private Keys keys(Body b, double mx, double mz) {
        double s = Math.sin(yaw), c = Math.cos(yaw);
        keys.yaw = (float) yaw;
        keys.pitch = (float) pitch;
        keys.ahead = (float) (mx * s + mz * c);
        keys.side = (float) (mz * s - mx * c);
        // (a button that was down in the last tick has to come up before it can be pressed again)
        keys.buttons |= tap & ~b.buttons;
        return keys;
    }

    // ---- where to

    private void choose(Play p, Body b) {
        leg = 0;
        best = Double.MAX_VALUE;
        stuck = 0;
        boolean near = Math.hypot(b.x, b.z) < 60;
        if (random.nextInt(near ? 4 : 2) != 0) {
            way = ROUNDS[random.nextInt(ROUNDS.length)];
            return;
        }
        // out over the hills
        double half = p.room.size / 2.0 - 12, r = Math.min(half, 45 + random.nextDouble() * 90), a = random.nextDouble() * 2 * Math.PI;
        way = new double[][]{{Math.sin(a) * r, Math.cos(a) * r, RUN}};
    }

    // ---- the feet

    /** Whether there is something to stand on under (x, y, z), no deeper than {@code deep}. */
    private boolean floor(Ground g, double x, double y, double z, double deep) {
        return g.rays.hit((float) x, (float) y, (float) z, 0, -1, 0, (float) deep, hit);
    }

    private void feet(Ground g, Body b, double mx, double mz, double dt, boolean fighting) {
        double speed = b.speed(), pushes = Math.hypot(mx, mz);
        again -= dt;
        if (b.climb > 0) {
            blocked = 0;
            return;
        }
        if (b.ground) {
            // held up: jump at it, and if that does not help go round it
            blocked = pushes > 0.5 && speed < 1.1 ? blocked + dt : 0;
            if (blocked > 0.10 && again <= 0) {
                press(Keys.JUMP);
                again = 0.55;
                if (random.nextInt(4) == 0) {
                    aside = 0.4 + random.nextDouble() * 0.8;
                    round = random.nextBoolean() ? 1 : -1;
                }
            }
            // over what is not there
            double ahead = 0.35 + speed * 0.06;
            if (speed > 2 && b.slide == 0 && !floor(g, b.x + mx * ahead, b.y + 0.4, b.z + mz * ahead, 1.4)) press(Keys.JUMP);
            // fast enough, and long enough since the last one: slide
            if (!fighting && speed > 6 && b.slide == 0) {
                if (way[leg][2] == SLIDE && low <= 0 && b.z < -14) low = 6;
                else if ((slides -= dt) <= 0) {
                    low = 0.95;
                    slides = 5 + random.nextDouble() * 9;
                }
            }
        } else if (b.dash == 0 && b.dashes > 0 && b.air > 8 && b.vy < 0.4) {
            // farther than a jump goes
            double ahead = 1.0;
            if (!floor(g, b.x + mx * ahead, b.y + 0.3, b.z + mz * ahead, 2.2) || fighting && random.nextDouble() < dt * 4) press(Keys.JUMP);
        }
        if (low > 0) {
            low = way[leg][2] == SLIDE || speed > 2.5 ? low - dt : 0;
            keys.buttons |= Keys.CROUCH;
        }
    }

    // ---- the hands

    private static double wrap(double a) {
        return Math.IEEEremainder(a, 2 * Math.PI);
    }

    /** Turn toward {@code to} and {@code up}, as fast as a hand would. */
    private void turn(double to, double up, double dt, double rate) {
        double k = Math.min(1, dt * rate), most = 6.5 * dt;
        yaw = wrap(yaw + Math.max(-most, Math.min(most, wrap(to - yaw) * k)));
        pitch += Math.max(-most, Math.min(most, (up - pitch) * k));
    }

    /** Whom to fight: the nearest monster they can see, looked for now and then. */
    private void look(Play p, Body b, double dt) {
        rests -= dt;
        if (foe >= 0) {
            fights += dt;
            boolean there = p.monster(foe, spot) && Monster.state(spot.is) != Monster.DOWN;
            if (there && fights < 7) return;
            // done with it, or it is time to go on
            if (!there && random.nextInt(3) != 0) looks = 0;
            else rests = 3 + random.nextDouble() * 5;
            foe = -1;
        }
        if ((looks -= dt) > 0) return;
        looks = 0.25;
        double least = rests > 0 ? 3.2 : gun == 0 ? SHORT : LONG;
        for (int i = 0; i < Arena.MONSTERS; i++) {
            if (!p.monster(i, spot) || Monster.state(spot.is) == Monster.DOWN || Monster.state(spot.is) == Monster.RISE) continue;
            double dx = spot.x - b.x, dy = spot.y + Monster.kind(spot.is).tall * 0.6 - b.eyes(), dz = spot.z - b.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > least || p.room.ground.rays.hit((float) b.x, (float) b.eyes(), (float) b.z, (float) (dx / d), (float) (dy / d), (float) (dz / d), (float) Math.max(0.1, d - 0.5), hit)) continue;
            least = d;
            foe = i;
        }
        if (foe < 0) return;
        fights = 0;
        burst = -0.2 - random.nextDouble() * 0.25;
        p.monster(foe, spot);
    }

    /** Aim at them, and fire in bursts once the gun is about on them. */
    private void fight(Play p, Body b, double dt) {
        // (how far off they are wanders about)
        offYaw += -offYaw * dt * 1.5 + random.nextGaussian() * poor * Math.sqrt(dt) * 1.6;
        offPitch += -offPitch * dt * 1.5 + random.nextGaussian() * poor * 0.6 * Math.sqrt(dt) * 1.6;
        double dx = spot.x - b.x, dy = spot.y + Monster.kind(spot.is).tall * 0.62 - b.eyes(), dz = spot.z - b.z, flat = Math.max(0.01, Math.hypot(dx, dz));
        double to = Math.atan2(dx, dz), up = Math.atan2(dy, flat);
        turn(to + offYaw, up + offPitch, dt, 10);
        boolean on = Math.abs(wrap(to - yaw)) < Math.max(0.05, 0.5 / flat) && Math.abs(up - pitch) < Math.max(0.05, 0.7 / flat);
        if (gun != 0 || flat > 12) keys.buttons |= Keys.AIM;
        burst += on || burst > 0 ? dt : 0;
        if (burst <= 0) return;
        if (gun != 0) {
            // one well aimed shot at a time
            if (on && b.raised > 240 && b.wait == 0) {
                press(Keys.FIRE);
                burst = -0.5 - random.nextDouble() * 0.7;
            }
        } else {
            keys.buttons |= Keys.FIRE;
            if (burst > 0.7) burst = -0.15 - random.nextDouble() * 0.4;
        }
    }
}
