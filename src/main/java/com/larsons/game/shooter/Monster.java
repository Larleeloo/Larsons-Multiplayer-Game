package com.larsons.game.shooter;

import java.util.List;
import java.util.Random;

/**
 * A gray stand-in for a monster in the plain room, run by the host: it walks (or floats, or runs) up to the players,
 * throws a slow bolt now and then or strikes when it is near, is thrown back by a shove, and falls to a few shots, to come
 * back elsewhere. It is there to feel a crowd, to have something to hit, and to load the network as the game's own
 * monsters will; those come later, and will be cleverer.
 */
public final class Monster {

    /** What there is. */
    public enum Kind {
        /** On its feet, slow. */
        WALKER(0.32, 1.80, 0.16, 2.4, 5, 0),
        /** In the air, up walls and over gaps. */
        FLOATER(0.36, 1.50, 0.20, 3.0, 4, 0.7),
        /** Low and fast. */
        RUNNER(0.34, 0.95, 0.17, 5.5, 2, 0);

        /** Half as wide as it is, how tall, and half as wide as its head, metres. */
        public final double wide, tall, head;
        /** Metres a second; how many light shots it takes; how high it floats. */
        final double speed;
        final int health;
        public final double floats;

        Kind(double wide, double tall, double head, double speed, int health, double floats) {
            this.wide = wide;
            this.tall = tall;
            this.head = head;
            this.speed = speed;
            this.health = health;
            this.floats = floats;
        }
    }

    /** What it is doing: on its way, about to throw, about to strike, flying back from a shove, hurt, out, coming up. */
    public static final int WALK = 0, THROW = 1, STRIKE = 2, FLOWN = 3, HURT = 4, DOWN = 5, RISE = 6;
    /** How long each lasts, ticks. */
    public static final int THROWS = 36, STRIKES = 30, FLIES = 27, HURTS = 8, FALLS = 50, RISES = 40, GONE = 90, STUNNED = 60;
    /** How far away it strikes and throws from, metres. */
    static final double REACH = 1.9, THROW_FAR = 24;
    /** So many at most strike, and so many throw, at one player at a time. */
    static final int AT_ONCE = 3;

    private static final Kind[] KINDS = Kind.values();

    /** Out of what a snapshot says of it ({@link Trail.Spot#is}): which kind (null: there is none) ... */
    public static Kind kind(int is) {
        return (is & 3) == 0 ? null : KINDS[(is & 3) - 1];
    }

    /** ... what it is doing ... */
    public static int state(int is) {
        return is >> 3 & 7;
    }

    /** ... and whether it is another one than that before it in the same place. */
    public static boolean other(int is, int before) {
        return ((is ^ before) & 7) != 0;
    }

    final int slot;
    Kind kind;
    double x, y, z, vx, vy, vz, yaw;
    int state, left, health, stunned, wait;
    private boolean odd;
    private int look, blocked, turn;
    /** Whom it is after (null: nobody), and whether it can see them. */
    Arena.Seat after;
    private boolean sees;
    /** Where the shove throws it, and how fast. */
    private double backX, backZ;

    Monster(int slot) {
        this.slot = slot;
        left = 1 + slot % 60;
    }

    /** What a snapshot says of it, besides where it is ({@link #kind}, {@link #state}). */
    int is() {
        return kind == null ? 0 : kind.ordinal() + 1 | (odd ? 4 : 0) | state << 3;
    }

    boolean there() {
        return kind != null;
    }

    /** One tick. */
    void tick(Arena w, Random n, List<Monster> all) {
        if (kind == null) {
            if (--left <= 0) come(w, n);
            return;
        }
        if (wait > 0) wait--;
        if (stunned > 0) stunned--;
        double wantX = 0, wantZ = 0;
        switch (state) {
            case DOWN -> {
                if (--left <= 0) {
                    kind = null;
                    after = null;
                    left = GONE;
                }
                return;
            }
            case RISE, HURT -> {
                if (--left <= 0) state = WALK;
            }
            case FLOWN -> {
                // fast at first, slower and slower: SHOVE_BACK metres in all
                double v = 2 * Hands.SHOVE_BACK / (FLIES * Motion.TICK) * (left - 0.5) / FLIES;
                vx = backX * v;
                vz = backZ * v;
                if (--left <= 0) state = WALK;
                go(w, true);
                return;
            }
            case THROW -> {
                face(0.12);
                if (--left <= 0) {
                    if (after != null) w.bolt(this, after.body);
                    state = WALK;
                    wait = 150 + n.nextInt(150);
                }
            }
            case STRIKE -> {
                face(0.1);
                if (--left <= 0) {
                    w.blow(this);
                    state = WALK;
                    wait = 50 + n.nextInt(40);
                }
            }
            default -> {
                if (--look <= 0) {
                    look = 15 + n.nextInt(15);
                    after = w.nearest(this);
                    sees = after != null && w.clear(this, after.body);
                }
                double far = Double.MAX_VALUE, dx = 0, dz = 0;
                if (after != null) {
                    dx = after.body.x - x;
                    dz = after.body.z - z;
                    far = Math.sqrt(dx * dx + dz * dz);
                    dx /= Math.max(far, 1e-6);
                    dz /= Math.max(far, 1e-6);
                    if (wait == 0 && stunned == 0 && sees) {
                        boolean level = Math.abs(after.body.y - y) < 1.6;
                        if (far < REACH - 0.3 && level && w.busy(after, STRIKE) < AT_ONCE) {
                            state = STRIKE;
                            left = STRIKES;
                        } else if (kind != Kind.RUNNER && far > 5 && far < THROW_FAR && w.busy(after, THROW) < AT_ONCE) {
                            state = THROW;
                            left = THROWS;
                        }
                    }
                }
                // floaters keep away, the others come close
                double near = kind == Kind.FLOATER ? 9 : 1.35;
                if (after == null) {
                    if (--turn <= 0) {
                        turn = 60 + n.nextInt(240);
                        yaw = n.nextDouble() * 2 * Math.PI;
                    }
                    wantX = StrictMath.sin(yaw) * kind.speed * 0.4;
                    wantZ = StrictMath.cos(yaw) * kind.speed * 0.4;
                } else if (far > near) {
                    // (round what is in the way: a while to one side)
                    double side = blocked > 0 ? (turn & 1) == 0 ? 1.2 : -1.2 : 0, c = StrictMath.cos(side), s = StrictMath.sin(side);
                    wantX = (dx * c - dz * s) * kind.speed;
                    wantZ = (dx * s + dz * c) * kind.speed;
                } else if (far < near * 0.7) {
                    wantX = -dx * kind.speed * 0.6;
                    wantZ = -dz * kind.speed * 0.6;
                }
                // not all in one place
                for (Monster m : all) {
                    if (m == this || !m.there() || m.state == DOWN) continue;
                    double ox = x - m.x, oz = z - m.z, d = ox * ox + oz * oz, room = kind.wide + m.kind.wide + 0.35;
                    if (d > room * room || Math.abs(m.y - y) > 2) continue;
                    d = Math.sqrt(d) + 1e-6;
                    wantX += ox / d * (room - d) * 5;
                    wantZ += oz / d * (room - d) * 5;
                }
                if (after != null) face(0.12);
                if (blocked > 0) blocked--;
            }
        }
        double most = 14 * Motion.TICK, ax = wantX - vx, az = wantZ - vz, a = Math.sqrt(ax * ax + az * az);
        vx += a <= most ? ax : ax / a * most;
        vz += a <= most ? az : az / a * most;
        double wx = x, wz = z, speed = Math.sqrt(vx * vx + vz * vz);
        go(w, false);
        double went = Math.sqrt((x - wx) * (x - wx) + (z - wz) * (z - wz)) * Motion.RATE;
        if (state == WALK && speed > 0.5 && went < speed * 0.35 && blocked == 0) {
            blocked = 40 + n.nextInt(50);
            turn = n.nextInt(1000);
            if (after == null) turn = 0;
        }
    }

    private void face(double share) {
        if (after == null) return;
        double to = StrictMath.atan2(after.body.x - x, after.body.z - z);
        yaw += Math.IEEEremainder(to - yaw, 2 * Math.PI) * share;
    }

    /** Along with its speed, over the ground. */
    private void go(Arena w, boolean thrown) {
        Ground g = w.ground;
        Ground.Feel f = w.feel;
        double nx = x + vx * Motion.TICK, nz = z + vz * Motion.TICK, up = kind.floats > 0 ? 1.4 : 0.55, down = kind.floats > 0 ? 3 : 0.6;
        nx = Math.max(g.minX + 1, Math.min(g.maxX - 1, nx));
        nz = Math.max(g.minZ + 1, Math.min(g.maxZ - 1, nz));
        double feet = y - kind.floats;
        g.near(f, Math.min(x, nx) - 0.8, feet - down - 1, Math.min(z, nz) - 0.8, Math.max(x, nx) + 0.8, feet + up + kind.tall + 1, Math.max(z, nz) + 0.8);
        if (g.aside(f, nx, nz, feet + up, feet + Math.max(up + 0.1, kind.tall), kind.wide)) {
            nx = f.x;
            nz = f.z;
        } else {
            nx = x;
            nz = z;
        }
        if (g.under(f, nx, nz, feet + up, feet - down, 0.2) && !(f.steep && f.height > feet && kind.floats == 0)) {
            x = nx;
            z = nz;
            double to = f.height + kind.floats;
            if (kind.floats > 0) y += (to - y) * 0.08;
            else y = to > y ? to : Math.max(to, y - 0.08);
            vy = 0;
        } else if (kind.floats > 0) {
            x = nx;
            z = nz;
            y = Math.max(g.lowest, y - 0.03);
        } else if (thrown || !g.under(f, x, z, feet + up, feet - down, 0.2)) {
            // over an edge: down it goes
            x = nx;
            z = nz;
            vy = Math.max(-Motion.MOST_FALL, vy - Motion.GRAVITY * Motion.TICK);
            double to = y + vy * Motion.TICK;
            g.near(f, x - 0.5, to - 1, z - 0.5, x + 0.5, y + 1, z + 0.5);
            if (g.under(f, x, z, y + 0.3, to, 0.2)) {
                to = f.height;
                vy = 0;
            }
            y = Math.max(g.lowest - 1, to);
        } else {
            vx = vz = 0;            // (not over that edge)
        }
    }

    /** Out of a lair, away from the players' eyes if there is one. */
    private void come(Arena w, Random n) {
        int pick = n.nextInt(10);
        double[] at = null;
        for (int i = 0; i < 12; i++) {
            double[] l = w.room.lairs.get(n.nextInt(w.room.lairs.size()));
            double far = w.alone(l[0], l[2]);
            if (at == null || far > 22 && far < 160) at = l;
            if (far > 22 && far < 110) break;
        }
        double a = n.nextDouble() * 2 * Math.PI, r = 3 * Math.sqrt(n.nextDouble());
        kind = pick < 5 ? Kind.WALKER : pick < 8 ? Kind.FLOATER : Kind.RUNNER;
        odd = !odd;
        x = at[0] + r * StrictMath.sin(a);
        z = at[2] + r * StrictMath.cos(a);
        Ground g = w.ground;
        g.near(w.feel, x - 0.5, g.lowest - 1, z - 0.5, x + 0.5, g.highest + 1, z + 0.5);
        y = (g.under(w.feel, x, z, g.highest + 1, g.lowest - 1, 0.2) ? w.feel.height : at[1]) + kind.floats;
        vx = vy = vz = 0;
        yaw = n.nextDouble() * 2 * Math.PI;
        health = kind.health;
        state = RISE;
        left = RISES;
        wait = 60 + n.nextInt(120);
        stunned = blocked = look = 0;
        after = null;
    }

    /** Thrown back along (dx, dz) by a shove. */
    void shoved(double dx, double dz) {
        if (kind == null || state == DOWN) return;
        backX = dx;
        backZ = dz;
        state = FLOWN;
        left = FLIES;
        stunned = STUNNED;
        yaw = StrictMath.atan2(-dx, -dz);
    }

    /** Hit for so many light shots' worth. Whether that was the end of it. */
    boolean hurt(int by) {
        if (kind == null || state == DOWN) return false;
        health -= by;
        if (health <= 0) {
            state = DOWN;
            left = FALLS;
            vx = vz = 0;
            return true;
        }
        if (state == WALK || state == RISE) {
            state = HURT;
            left = HURTS;
        }
        return false;
    }
}
