package com.larsons.game.shooter;

import java.util.List;
import java.util.Random;

/**
 * A monster of the looter-shooter, run by the host: where it is, how it gets about, and what is done to it. How it fights is a matter of
 * its kind ({@link Habits}, {@link Bosses}); each shows what it is about to do before it does it. Most come on foot by the shortest way there is ({@link Paths})
 * and climb what a player can climb; others float over everything. Some have an overshield, which has to be shot away first. A shove
 * throws them back, the heavy ones half as far and a boss not at all; a shot knocks them back a little, and the harder it hits the
 * more. What they are shot with can set them alight and slow them down, and a grenade can freeze them ({@link Ammo}, {@link Item}).
 *
 * <p>The numbers are those the simulation settled on ({@code tools/shooter/Balance.java}).
 */
public final class Monster {

    /** How far something throws one back: as far as it does, half as far, or not at all. */
    enum Weight { LIGHT, HEAVY, BOSS }

    /**
     * What there is, in the order they were made. The numbers: half as wide as it is, how tall, half as wide as its head and how high it floats, metres; metres a
     * second; its health, its overshield and what its strike does, all three in the first room for one player; ticks from one strike to the next, and
     * how far that reaches, metres; how much of a room's danger it is; and the first room it turns up in.
     */
    public enum Kind {
        ZOMBIE("Zombie", 0.32, 1.80, 0.16, 0, 2.4, 45, 0, 10, 96, 1.9, 1, 1, Weight.LIGHT, null),
        GHOST("Ghost", 0.36, 1.50, 0.20, 0.7, 3.0, 36, 0, 8, 144, 14, 1.1, 1, Weight.LIGHT, null),
        /** A straw man in the gatehouse: it stands there to be shot at, and gets up again. */
        DUMMY("Straw man", 0.30, 1.75, 0.17, 0, 0, 120, 0, 0, 0, 0, 0, 0, Weight.LIGHT, null),
        CRAWLER("Crawler", 0.36, 0.60, 0.17, 0, 4.2, 25, 0, 6, 66, 1.5, 0.7, 2, Weight.LIGHT, Shape.crawler()),
        SKELETON("Skeleton", 0.28, 1.78, 0.15, 0, 2.6, 48, 0, 6, 90, 22, 1.3, 3, Weight.LIGHT, null),
        MUMMY("Mummy", 0.36, 1.86, 0.16, 0, 1.9, 130, 0, 20, 120, 1.9, 2.2, 4, Weight.HEAVY, null),
        HOUND("Grave hound", 0.36, 0.95, 0.18, 0, 6.5, 38, 0, 8, 72, 1.8, 1.2, 5, Weight.LIGHT, Shape.hound()),
        BLOATED("Bloated corpse", 0.50, 1.75, 0.16, 0, 2.0, 90, 0, 35, 180, 2.5, 1.8, 5, Weight.HEAVY, null),
        SPECTRE("Spectre", 0.38, 1.95, 0.20, 0.5, 3.4, 50, 45, 11, 132, 18, 2.2, 6, Weight.LIGHT, null),
        GRAVEDIGGER("Gravedigger", 0.62, 2.60, 0.24, 0, 2.8, 330, 0, 28, 144, 2.6, 5, 7, Weight.HEAVY, Shape.gravedigger()),
        WRAITH("Wraith", 0.38, 1.70, 0.18, 0.5, 4.6, 70, 40, 9, 60, 7, 2.6, 8, Weight.LIGHT, null),
        BANSHEE("Banshee", 0.36, 1.70, 0.17, 0.5, 2.8, 85, 35, 18, 270, 12, 2.8, 9, Weight.LIGHT, null),
        GUARD("Risen guard", 0.42, 1.92, 0.17, 0, 2.4, 85, 70, 10, 72, 16, 3.4, 10, Weight.HEAVY, null),
        // the three that are met one at a time, every tenth room
        REAPER("Pale Reaper", 1.00, 4.90, 0.46, 0.3, 4.0, 1600, 600, 28, 192, 5, 40, 0, Weight.BOSS, Shape.reaper()),
        BEAST("Barrow Beast", 1.50, 2.80, 0.52, 0, 5.5, 2300, 0, 30, 204, 4, 40, 0, Weight.BOSS, Shape.beast()),
        SEXTON("Iron Sexton", 1.10, 3.40, 0.46, 0, 2.6, 1500, 800, 9, 60, 20, 40, 0, Weight.BOSS, Shape.sexton());

        public final String label;
        public final double wide, tall, head, floats, reach, danger;
        final double speed, health, shield, strike;
        final int every;
        /** The first room it turns up in; 0: it is not one of those that do. */
        public final int from;
        final Weight weight;
        /** What of it can be hit; null: it is an upright post with a head on it. */
        final Shape shape;

        Kind(String label, double wide, double tall, double head, double floats, double speed, double health, double shield, double strike, int every, double reach, double danger, int from,
             Weight weight, Shape shape) {
            this.label = label;
            this.wide = wide;
            this.tall = tall;
            this.head = head;
            this.floats = floats;
            this.speed = speed;
            this.health = health;
            this.shield = shield;
            this.strike = strike;
            this.every = every;
            this.reach = reach;
            this.danger = danger;
            this.from = from;
            this.weight = weight;
            this.shape = shape;
        }

        public boolean boss() {
            return weight == Weight.BOSS;
        }

        /** Whether it can get out of a grave: it has hands to do that with, and fits into one. */
        boolean digs() {
            return switch (this) {
                case ZOMBIE, SKELETON, MUMMY, BLOATED, GUARD -> true;
                default -> false;
            };
        }

        /** Whether it is more than an upright post with a head on it. */
        public boolean shape() {
            return shape != null;
        }

        /** The rods it is made of then ({@link Shape.Rod}), for whoever has no better picture of it: both ends, how thick, and 1 for one that is a weak spot now and then. */
        public double[][] rods() {
            return java.util.Arrays.stream(shape.rods).filter(r -> r.there(WALK)).map(r -> new double[]{r.x0(), r.y0(), r.z0(), r.x1(), r.y1(), r.z1(), r.thick(), r.open() == Shape.NEVER ? 0 : 1}).toArray(double[][]::new);
        }

        /** Whether what it throws is a stone. */
        public boolean throwsStones() {
            return switch (this) {
                case ZOMBIE, MUMMY, BLOATED, GRAVEDIGGER -> true;
                default -> false;
            };
        }

        /** How wide it is among walls and trees, to each side: its shoulders go over most of what stands about. */
        double slim() {
            return boss() ? wide * 0.8 : Math.min(wide, 0.42);
        }

        /**
         * Where to aim at one that is where {@code at} says, for its weak spot, or at the middle of it if none is open: x, y, z into {@code out}. Whether one is.
         */
        public boolean weak(Trail.Spot at, double[] out) {
            if (shape == null) {
                out[0] = at.x;
                out[1] = at.y + tall - head;
                out[2] = at.z;
                return true;
            }
            int i = shape.weak(Monster.state(at.is));
            if (i < 0) body(at, out);
            else shape.middle(i, at, out);
            return i >= 0;
        }

        /** ... or for the thickest of it. */
        public void body(Trail.Spot at, double[] out) {
            if (shape != null) {
                shape.middle(shape.thick, at, out);
                return;
            }
            out[0] = at.x;
            out[1] = at.y + tall * 0.6;
            out[2] = at.z;
        }

        /** How large its weak spot is, half as wide. */
        public double weakWide(int state) {
            int i = shape == null ? -1 : shape.weak(state);
            return i < 0 ? head : shape.rods[i].thick();
        }
    }

    /** What it is doing: on its way, about to throw, about to strike, flying back from a shove, hurt, out, coming up, climbing, getting out of its grave. */
    public static final int WALK = 0, THROW = 1, STRIKE = 2, FLOWN = 3, HURT = 4, DOWN = 5, RISE = 6, CLIMB = 7, GRAVE = 8;
    /**
     * ... taking aim, firing, working its bolt; about to leap and leaping; drawing breath and screaming; draining somebody; swinging its shovel all round; about to
     * burst ...
     */
    public static final int AIM = 9, FIRE = 10, LOAD = 11, LEAP = 12, SCREAM = 13, DRAIN = 14, SPIN = 15, SWELL = 16;
    /**
     * ... and what only bosses do: running at somebody, dizzy, stamping on the ground, sinking into it, under it, coming up out of it, sweeping, reaping, drilling, letting off
     * steam, roaring, and pawing the ground.
     */
    public static final int CHARGE = 17, DAZED = 18, SLAM = 19, SINK = 20, UNDER = 21, EMERGE = 22, SWEEP = 23, REAP = 24, DRILL = 25, VENT = 26, ROAR = 27, PAW = 28;
    /** How long each lasts, ticks. */
    public static final int THROWS = 40, STRIKES = 28, FLIES = 27, HURTS = 8, FALLS = 60, RISES = 45, GRAVES = 132, STUNNED = 60;
    /** ... and how long a boss lies there, how long it takes to come up, and to roar. */
    public static final int BOSS_FALLS = 300, BOSS_RISES = 150, ROARS = 100;
    /** How deep down in its grave its feet are at first, and how far to the side of the middle of it gets out, metres. */
    public static final double BURIED = 1.95, BESIDE = 0.98;
    /** From how far away it throws, metres. */
    static final double THROW_FAR = 17;
    /** The overshield of the last straw man; and that is whole again so long after the last hit, ticks. */
    private static final double SHIELD = 45;
    private static final int SHIELD_AGAIN = 4 * Motion.RATE;
    /** So many at most strike, and so many throw, at one player at a time. */
    static final int AT_ONCE = 3;
    /** What of the above is done from close by, and what from afar. */
    static final long NEAR = Shape.states(STRIKE, LEAP, SPIN, SWELL), FAR = Shape.states(THROW, AIM, FIRE, SCREAM, DRAIN);
    /** Each room's monsters have so much more health than the last one's, and strike so much harder, a boss a little less so; and more health for each player past the first. */
    private static final double TOUGHER = 1.10, HARDER = 0.08, BOSS_HARDER = 0.06, COMPANY = 0.06;
    /** A shot throws one back so many metres for the whole of its health, the most of it at once, and so fast that is over, seconds. */
    private static final double KNOCK = 3, KNOCK_MOST = 1.6, KNOCK_FADES = 0.11;
    /** What it steps up or down in passing, metres; what is lower is an edge. */
    private static final double LOW = 0.5;
    /** How much faster than usual one goes that makes a dash for it. */
    static final double LUNGE = 1.75;

    private static final Kind[] KINDS = Kind.values();

    // what a snapshot says of it, 24 bits: 5 of its kind, 1 that turns over with each new one in its place, 5 of what it does, 1 burning, 2 cold, 4 of its overshield, 6 of
    // a boss's health or of whom any other is after
    private static final int KIND = 31, ODD = 32, BURNS = 1 << 11, MOST = 63;

    /** Out of what a snapshot says of it ({@link Trail.Spot#is}): which kind (null: there is none) ... */
    public static Kind kind(int is) {
        int k = (is & KIND) - 1;
        return k < 0 || k >= KINDS.length ? null : KINDS[k];
    }

    /** ... what it is doing ... */
    public static int state(int is) {
        return is >> 6 & 31;
    }

    /** ... whether it is another one than that before it in the same place ... */
    public static boolean other(int is, int before) {
        return ((is ^ before) & (KIND | ODD)) != 0;
    }

    /** ... whether it burns; how cold it is: 0 not at all, 1 slowed down, 2 more than that, 3 frozen ... */
    public static boolean burns(int is) {
        return (is & BURNS) != 0;
    }

    public static int cold(int is) {
        return is >> 12 & 3;
    }

    /** ... at what share of its own speed it goes about things, that cold ... */
    public static double pace(int cold) {
        return cold == 0 ? 1 : cold == 1 ? Ammo.SLOWED : cold == 2 ? Ammo.SLOWED_MORE : 0;
    }

    /** ... how much of its overshield is left, 0 (none) to 1 ... */
    public static double shield(int is) {
        return (is >> 14 & 15) / 15.0;
    }

    /** ... of a boss, how much of its health is left, 0 to 1 ... */
    public static double health(int is) {
        return (is >> 18 & MOST) / (double) MOST;
    }

    /** ... and of any other, whom it is after: their place, -1: nobody. */
    public static int prey(int is) {
        Kind k = kind(is);
        return k == null || k.boss() ? -1 : (is >> 18 & 31) - 1;
    }

    /** Whether it is out of reach for whatever is shot at it, while it does {@code state}. */
    static boolean gone(int state) {
        return state == DOWN || state == UNDER;
    }

    /** Whether it stands in nobody's way while it does that. */
    static boolean passes(int state) {
        return state == DOWN || state == FLOWN || state == RISE || state == GRAVE || state == UNDER || state == SINK || state == LEAP;
    }

    static double health(Kind k, int room, int players) {
        return k.health * grown(k, room, players);
    }

    /** How many times its health in the first room for one player: a boss is there for the whole party, and grows with it as the number of the others does. */
    private static double grown(Kind k, int room, int players) {
        return Math.pow(TOUGHER, Math.max(0, room - 1)) * (k.boss() ? Math.pow(players, Arena.PARTY) : 1 + COMPANY * (players - 1));
    }

    static double strike(Kind k, int room) {
        return k.strike * (1 + (k.boss() ? BOSS_HARDER : HARDER) * Math.max(0, room - 1));
    }

    final int slot;
    Kind kind;
    /** What it does and when: made anew with each that comes up. */
    Habits habits;
    double x, y, z, vx, vy, vz, yaw;
    /** What is left of its health, how much that was, and what its strike does; the same of its overshield (0: it has none). */
    double health, whole, strike, shield, shields;
    /** How much of the room's danger it is. */
    double danger;
    /** For so many ticks more it burns, does everything slower (and how cold that is), and can do nothing at all. */
    int burns, slowed, colder, frozen;
    /** What the fire will still do to it; what it has done since that was told last; and who lit it (null: they are gone). */
    private double fire, burnt;
    Arena.Seat lit;
    /** What of its next slow tick has gone by; how long ago it was hit; and how much it has taken since it began what it does. */
    private double beat;
    private int unhurt;
    private double taken;
    int state, left, stunned, wait;
    private boolean odd;
    boolean airborne;
    int look;
    /** How fast it is, for one of its kind; and where it wants to go just now, metres a second. */
    double pace, wantX, wantZ;
    /** Whom it is after (null: nobody), whether it can see them, and whether it can walk straight up to them. */
    Arena.Seat after;
    boolean sees, direct;
    /** Whose doing its end was (null: nobody's, or they are gone), and whether it was frozen then. */
    Arena.Seat slain;
    boolean brittle;
    /** Where in the room it is ({@link Paths}), where it walks to, and whether that is down over an edge. */
    int place = -1;
    double goalX, goalZ;
    private boolean down;
    /** Where the shove throws it; how fast a shot is still knocking it back. */
    private double backX, backZ, knockX, knockZ;
    int lunge, lunges, side;
    /** Pulling itself up: from where, to where, and for how many ticks. */
    private double fromX, fromY, fromZ, toX, toY, toZ;
    private int climbs;
    /** To somebody nobody can walk up to: the way to where they can be seen from, how far along it it is, and whether it is there. */
    private Paths.Way post;
    private int leg;
    boolean stays;
    /** The nearest it has come to anybody, along the way, and for how many ticks that has not got better. */
    private double best;
    int lost;

    Monster(int slot) {
        this.slot = slot;
    }

    /** What a snapshot says of it, besides where it is ({@link #kind}, {@link #state}). */
    int is() {
        if (kind == null) return 0;
        int cold = frozen > 0 ? 3 : slowed > 0 ? colder : 0, left = shield <= 0 ? 0 : (int) Math.max(1, Math.ceil(15 * shield / shields));
        int more = kind.boss() ? health <= 0 ? 0 : (int) Math.max(1, Math.ceil(MOST * health / whole)) : after == null ? 0 : after.number + 1;
        return kind.ordinal() + 1 | (odd ? ODD : 0) | state << 6 | (burns > 0 ? BURNS : 0) | cold << 12 | left << 14 | more << 18;
    }

    boolean there() {
        return kind != null;
    }

    /** Whether it still has to be beaten. */
    boolean fights() {
        return kind != null && kind != Kind.DUMMY && state != DOWN;
    }

    /** It comes up out of the ground at (x, y, z), in room {@code room} of a run of {@code players}. */
    void come(Kind k, double x, double y, double z, double yaw, int room, int players, Random n) {
        come(k, false, x, y, z, yaw, room, players, n);
    }

    /** ... {@code shielded}: with an overshield, though its kind has none. */
    void come(Kind k, boolean shielded, double x, double y, double z, double yaw, int room, int players, Random n) {
        kind = k;
        habits = Habits.of(this);
        odd = !odd;
        whole = health = health(k, room, players);
        shields = shield = (shielded ? SHIELD : k.shield) * grown(k, room, players);
        danger = k.danger;
        slain = null;
        brittle = false;
        cools();
        strike = strike(k, room);
        pace = (0.92 + 0.22 * n.nextDouble()) * Math.min(1.25, 1 + 0.012 * (room - 1));
        wait = 30 + n.nextInt(60);
        put(x, y, z, yaw);
        if (k == Kind.DUMMY) state = WALK;
    }

    /** Neither burning nor cold any more. */
    private void cools() {
        burns = slowed = colder = frozen = 0;
        fire = burnt = beat = 0;
        lit = null;
    }

    /** ... or comes up there again, as it is: it had lost its way. */
    void put(double x, double y, double z, double yaw) {
        this.x = x;
        this.y = y + kind.floats;
        this.z = z;
        this.yaw = yaw;
        vx = vy = vz = knockX = knockZ = 0;
        state = RISE;
        left = kind.boss() ? BOSS_RISES : RISES;
        stunned = lunge = look = lost = 0;
        lunges = 40;
        best = Double.MAX_VALUE;
        airborne = false;
        after = null;
        place = -1;
        post = null;
        stays = false;
    }

    /** It gets out of the grave at (x, y, z) instead, the way {@code yaw} leads, to where the ground is {@code high}. */
    void climbs(double x, double y, double z, double yaw, double high) {
        put(x, y, z, yaw);
        state = GRAVE;
        left = GRAVES;
        fromX = x;
        fromY = this.y = y - BURIED;
        fromZ = z;
        toX = x + BESIDE * StrictMath.sin(yaw);
        toY = high;
        toZ = z + BESIDE * StrictMath.cos(yaw);
    }

    /** ... {@link #GRAVE}: its head and arms first, then up on the edge, then over it. */
    private void out() {
        left--;
        double u = 1 - Math.max(0, left) / (double) GRAVES, up = smooth((u - 0.14) / 0.62), over = smooth((u - 0.66) / 0.30);
        x = fromX + (toX - fromX) * over;
        y = fromY + (toY - fromY) * (0.70 * up + 0.30 * over);
        z = fromZ + (toZ - fromZ) * over;
        if (left > 0) return;
        state = WALK;
        vx = vz = look = 0;
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /** One tick. */
    void tick(Arena w, Random n, List<Monster> all) {
        if (kind == null) return;
        if (burns > 0 && burn(w)) return;
        if (kind == Kind.DUMMY && shields > 0 && shield < shields && ++unhurt > SHIELD_AGAIN) shield = shields;
        if (habits != null && state != DOWN) habits.each(w);
        double k = Math.exp(-Motion.TICK / KNOCK_FADES);
        knockX *= k;
        knockZ *= k;
        // (what is cold has fewer ticks than the others: none, or some of them)
        double pace = pace(is() >> 12 & 3);
        if (frozen > 0) frozen--;
        else if (slowed > 0) slowed--;
        if (state == FLOWN || state == DOWN) pace = 1;
        beat += pace;
        if (beat < 1) {
            if (state == CLIMB || state == GRAVE || state == RISE) return;
            chill(pace);
            go(w);
            return;
        }
        beat -= 1;
        if (wait > 0) wait--;
        if (stunned > 0) stunned--;
        if (lunges > 0) lunges--;
        wantX = wantZ = 0;
        switch (state) {
            case DOWN -> {
                if (habits != null) habits.lies(w);
                if (--left > 0) return;
                if (kind == Kind.DUMMY) {
                    health = whole;
                    shield = shields;
                    odd = !odd;
                    state = WALK;
                } else {
                    kind = null;
                    after = slain = null;
                }
                return;
            }
            case RISE, HURT -> {
                if (--left <= 0) state = WALK;
                if (state == RISE) return;
            }
            case FLOWN -> {
                // fast at first, slower and slower: SHOVE_BACK metres in all, or as many times that as (backX, backZ) is long
                double v = 2 * Hands.SHOVE_BACK / (FLIES * Motion.TICK) * (left - 0.5) / FLIES;
                int goes = v * v * (backX * backX + backZ * backZ) > 400 ? 2 : 1;
                for (int i = 0; i < goes; i++) {
                    // (in two goes when it is that fast: nothing is so thin that it gets through it)
                    vx = backX * v / goes;
                    vz = backZ * v / goes;
                    go(w);
                }
                if (--left <= 0) state = WALK;
                return;
            }
            case CLIMB -> {
                climb();
                return;
            }
            case GRAVE -> {
                out();
                return;
            }
            case WALK -> {
                if (kind == Kind.DUMMY) {
                    go(w);
                    return;
                }
                if (--look <= 0) {
                    look = 8 + n.nextInt(8);
                    see(w, n);
                }
                if (after != null && !after.stands()) after = null;
                double far = Double.MAX_VALUE, dx = 0, dz = 0;
                if (after != null) {
                    dx = after.body.x - x;
                    dz = after.body.z - z;
                    far = Math.sqrt(dx * dx + dz * dz);
                    dx /= Math.max(far, 1e-6);
                    dz /= Math.max(far, 1e-6);
                    if (wait == 0 && stunned == 0 && !airborne) habits.attack(w, far, n);
                }
                if (state == WALK && after != null) {
                    habits.moves(w, far, dx, dz, n);
                    if (state == CLIMB) return;
                }
                // not all in one place
                for (Monster m : all) {
                    if (m == this || !m.there() || gone(m.state)) continue;
                    double ox = x - m.x, oz = z - m.z, d = ox * ox + oz * oz, room = kind.wide + m.kind.wide + 0.3;
                    if (d > room * room || Math.abs(m.y - y) > 2) continue;
                    d = Math.sqrt(d) + 1e-6;
                    wantX += ox / d * (room - d) * 5;
                    wantZ += oz / d * (room - d) * 5;
                }
            }
            default -> {
                // (it has gone where it goes by itself already)
                if (!habits.acts(w, n)) return;
            }
        }
        wantX *= pace;
        wantZ *= pace;
        double most = 16 * Motion.TICK, ax = wantX - vx, az = wantZ - vz, a = Math.sqrt(ax * ax + az * az);
        vx += a <= most ? ax : ax / a * most;
        vz += a <= most ? az : az / a * most;
        go(w);
    }

    /** It begins to do {@code state}, for so many ticks. */
    void begins(int state, int ticks) {
        this.state = state;
        left = ticks;
        taken = 0;
    }

    /** It is done with what it did, and does nothing of the kind again for so many ticks. */
    void done(int wait) {
        state = WALK;
        this.wait = Math.max(0, wait);
    }

    /** Too cold to go on as it did: whatever speed it has above that share of its own is lost. */
    private void chill(double pace) {
        double v = Math.sqrt(vx * vx + vz * vz), most = kind.speed * LUNGE * pace;
        if (v <= most) return;
        double k = Math.max(most / v, 0.8);
        vx *= k;
        vz *= k;
    }

    /** A tick of fire: what it does in all is settled when it takes hold, and it does as much of it each tick. Whether that was the end of it. */
    private boolean burn(Arena w) {
        double does = fire / burns;
        burns--;
        fire -= does;
        if (state == DOWN) return false;
        burnt += does;
        health -= does;
        unhurt = 0;
        boolean end = health <= 0;
        if (kind.boss()) habits.suffers(health / whole);
        if (!end && burns % 30 != 0) return false;
        Arena.Seat by = lit;
        double told = burnt;
        burnt = 0;
        if (end) falls();
        w.burnt(this, by, told, end);
        return end;
    }

    void falls() {
        health = 0;
        brittle = frozen > 0;
        state = DOWN;
        left = kind == Kind.DUMMY ? 150 : kind.boss() ? BOSS_FALLS : FALLS;
        vx = vz = 0;
        cools();
    }

    /** Every few ticks: where it is, whom it is after, and which way to go. */
    void see(Arena w, Random n) {
        double feet = y - kind.floats;
        place = w.paths.at(x, feet, z);
        // (on an edge with its foot still up there it counts as down already)
        down = place >= 0 && w.paths.y(place) < feet - LOW;
        after = w.after(this, place);
        sees = after != null && w.clear(this, after.body);
        direct = sees && place >= 0 && after.place >= 0 && Math.abs(after.body.y - feet) < 1.2 && w.paths.straight(place, after.place);
        Paths.Flow flow = w.flow(this);
        float way = place < 0 ? Float.MAX_VALUE : flow.far(place);
        if (way < best - 0.5 || sees && (habits.content(way) || way < 6)) {
            best = Math.min(way, best);
            lost = 0;
        } else {
            lost += look;
        }
        if (n.nextInt(6) == 0) side = n.nextInt(3) - 1;
        goalX = x;
        goalZ = z;
        if (direct || way == Float.MAX_VALUE) return;
        stays = false;
        if (habits.throwsStones() && after != null && after.apart && way < 16) {
            post(w, n);
            return;
        }
        post = null;
        // as far along the way as one can walk to in a straight line
        int q = place;
        for (int i = 0; i < 9 && flow.how(q) == Paths.WALK; i++) {
            int on = flow.next(q);
            if (on == q || !w.paths.straight(place, on)) break;
            q = on;
        }
        goalX = w.paths.x(q);
        goalZ = w.paths.z(q);
        if (q == place && flow.how(place) != Paths.WALK) leap(w.paths, flow.next(place), flow.how(place));
    }

    /** From right here down over an edge to {@code on}, or up to it. */
    private void leap(Paths at, int on, int how) {
        if (how == Paths.DROP) {
            goalX = at.x(on);
            goalZ = at.z(on);
            down = true;
        } else if ((x - goalX) * (x - goalX) + (z - goalZ) * (z - goalZ) < 0.45 * 0.45 && !airborne && stunned == 0) {
            // (a ghost glides up)
            fromX = x;
            fromY = y;
            fromZ = z;
            toX = at.x(on);
            toY = at.y(on) + kind.floats;
            toZ = at.z(on);
            climbs = left = 24 + (int) (20 * (toY - fromY));
            yaw = StrictMath.atan2(toX - x, toZ - z);
            state = CLIMB;
        }
    }

    /** It cannot get to whom it is after: to where it has them in sight, and not right under them, and stay there. */
    private void post(Arena w, Random n) {
        double dx = after.body.x - x, dz = after.body.z - z, far = dx * dx + dz * dz;
        if (sees && far > 16 && far < 210) {
            stays = true;
            post = null;
            lost = 0;
            return;
        }
        Paths at = w.paths;
        for (int i = 0; i < 6 && post == null; i++) {
            double a = n.nextDouble() * 2 * Math.PI, r = 5 + 8 * n.nextDouble();
            int p = at.at(after.body.x + r * StrictMath.sin(a), at.y(after.place) + 0.3, after.body.z + r * StrictMath.cos(a));
            if (p < 0 || !w.sees(at.x(p), at.y(p) + kind.tall * 0.85, at.z(p), after.body)) continue;
            post = at.route(place, p, 5000);
            leg = 0;
        }
        if (post == null) return;
        int[] by = post.places();
        int on = -1;
        for (int i = leg; i < Math.min(by.length, leg + 10); i++) if (at.straight(place, by[i])) on = i;
        if (on < 0 || on == by.length - 1 && place == by[on]) {
            // off the way, or there and it is no good
            post = null;
            return;
        }
        leg = on;
        goalX = at.x(by[on]);
        goalZ = at.z(by[on]);
        if (place == by[on]) leap(at, by[on + 1], post.how()[on + 1]);
    }

    /** It turns toward whom it is after, by such a share of what is missing. */
    void face(double share) {
        if (after != null) turn(StrictMath.atan2(after.body.x - x, after.body.z - z), share);
    }

    void turn(double to, double share) {
        yaw += Math.IEEEremainder(to - yaw, 2 * Math.PI) * share;
    }

    /** How far somebody is to the side of the way it faces, as a cosine: 1 is right before it. */
    double before(Body b) {
        double dx = b.x - x, dz = b.z - z, l = Math.max(1e-6, Math.sqrt(dx * dx + dz * dz));
        return (dx * StrictMath.sin(yaw) + dz * StrictMath.cos(yaw)) / l;
    }

    /** Off the ground, with this speed: until it comes down again. */
    void jumps(double vx, double vy, double vz) {
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        airborne = true;
    }

    /** Along with its speed, over the ground; what stands in its way it goes along. */
    void go(Arena w) {
        Ground g = w.ground;
        Ground.Feel f = w.feel;
        double nx = x + (vx + knockX) * Motion.TICK, nz = z + (vz + knockZ) * Motion.TICK, up = kind.floats > 0 ? 1.4 : LOW, low = kind.floats > 0 ? 3 : LOW;
        nx = Math.max(g.minX + 0.6, Math.min(g.maxX - 0.6, nx));
        nz = Math.max(g.minZ + 0.6, Math.min(g.maxZ - 0.6, nz));
        double feet = y - kind.floats;
        double by = kind.slim() + 0.48;
        g.near(f, Math.min(x, nx) - by, feet - low - 0.6, Math.min(z, nz) - by, Math.max(x, nx) + by, feet + up + kind.tall + 0.6, Math.max(z, nz) + by);
        if (g.aside(f, nx, nz, feet + up, feet + Math.max(up + 0.1, kind.tall), kind.slim())) {
            nx = f.x;
            nz = f.z;
        } else {
            nx = x;
            nz = z;
        }
        boolean held = g.under(f, nx, nz, feet + up, airborne ? feet + vy * Motion.TICK : feet - low, 0.2);
        if (!held && !airborne && !down && kind.floats == 0 && state != FLOWN && knockX * knockX + knockZ * knockZ < 1) {
            // an edge it does not mean to go over: along it, or no farther
            double dx = nx - x, dz = nz - z;
            for (int i = 2; i < 10 && !held; i++) {
                double a = (i >> 1) * ((i & 1) == 0 ? 0.35 : -0.35), c = Math.cos(a), s = Math.sin(a);
                nx = x + (dx * c + dz * s) * c;
                nz = z + (dz * c - dx * s) * c;
                held = g.under(f, nx, nz, feet + up, feet - low, 0.2) && !f.steep;
            }
            if (!held) {
                vx = vz = 0;
                return;
            }
        }
        double h = f.height;
        if (held && f.steep && h > feet && kind.floats == 0 && !airborne && !over(g, f, nx, nz, feet, up)) {
            // too steep to go up: it stays where it is
            vx *= 0.5;
            vz *= 0.5;
            return;
        }
        x = nx;
        z = nz;
        if (kind.floats > 0) {
            if (held) y += (h + kind.floats - y) * 0.08;
            else y = Math.max(g.lowest, y - 0.03);
        } else if (held) {
            y = h > y || airborne ? h : Math.max(h, y - 0.1);
            vy = 0;
            airborne = false;
        } else {
            airborne = true;
            vy = Math.max(-Motion.MOST_FALL, vy - Motion.GRAVITY * Motion.TICK);
            double to = y + vy * Motion.TICK;
            g.near(f, x - 0.5, to - 1, z - 0.5, x + 0.5, y + 1, z + 0.5);
            if (g.under(f, x, z, y + 0.3, to, 0.2)) {
                to = f.height;
                vy = 0;
                airborne = false;
            }
            y = Math.max(g.lowest - 1, to);
        }
    }

    /** Whether what is so steep at (nx, nz) is only the side of something low, a stone say, with good footing just behind it. */
    private boolean over(Ground g, Ground.Feel f, double nx, double nz, double feet, double up) {
        double dx = nx - x, dz = nz - z, l = Math.sqrt(dx * dx + dz * dz);
        if (l < 1e-6) return false;
        for (int i = 1; i <= 3; i++) {
            double on = 0.16 * i / l;
            if (g.under(f, nx + dx * on, nz + dz * on, feet + up, feet - 0.3, 0.1) && !f.steep) return true;
        }
        return false;
    }

    private void climb() {
        left--;
        double a = 1 - Math.max(0, left) / (double) climbs, up = Math.min(1, a / 0.75), over = Math.max(0, (a - 0.5) / 0.5);
        over = over * over * (3 - 2 * over);
        x = fromX + (toX - fromX) * over;
        y = fromY + (toY - fromY) * up;
        z = fromZ + (toZ - fromZ) * over;
        if (left > 0) return;
        state = WALK;
        vx = vz = look = 0;
    }

    // ---- what is done to it

    /** What came of a hit, as bits: that was the end of it; its overshield took some of it, or all; and is gone now. */
    static final int ENDED = 2, SHIELD_HIT = 4, SHIELD_GONE = 8;

    /** Thrown back along (dx, dz) by a shove, as far as that is long, and hurt by it. What came of it. */
    int shoved(double dx, double dz, double harm) {
        if (kind == null || gone(state)) return 0;
        if (state == GRAVE) {
            // (down again with it)
            left = Math.min(GRAVES * 3 / 4, left + 40);
        } else if (kind != Kind.DUMMY && !kind.boss()) {
            double goes = kind.weight == Weight.HEAVY ? 0.5 : 1;
            backX = dx * goes;
            backZ = dz * goes;
            airborne = false;
            state = FLOWN;
            left = FLIES;
            stunned = STUNNED;
            lunge = 0;
            yaw = StrictMath.atan2(-dx, -dz);
        }
        return hit(harm, Ammo.KINETIC, false, false, 0, 0, null);
    }

    /**
     * Hit for so much by {@code ammo} that came along (dx, dz). Its overshield takes that first, and what is left over goes on to its
     * health. {@code holds}: the element takes hold of it; {@code more}: and harder than it would by itself ({@link Item#ELEMENT});
     * {@code by}: whose doing that is, for what still burns when they have long turned to another one. What came of it.
     */
    int hit(double much, Ammo ammo, boolean holds, boolean more, double dx, double dz, Arena.Seat by) {
        if (kind == null || gone(state)) return 0;
        int said = 0;
        double all = much;
        unhurt = 0;
        if (shield > 0) {
            double times = ammo != Ammo.ELECTRIC ? 1 : Ammo.STRIPS * (more ? Ammo.STRIPS_MORE : 1), takes = Math.min(shield, much * times);
            shield -= takes;
            much -= takes / times;
            said = SHIELD_HIT;
            if (shield < 0.01) {
                shield = 0;
                said |= SHIELD_GONE;
            }
        }
        health -= much;
        taken += all;
        if (kind != Kind.DUMMY && !kind.boss() && state != GRAVE && state != LEAP) {
            double push = Math.min(KNOCK_MOST, KNOCK * all / (whole + shields)) / KNOCK_FADES * (ammo == Ammo.KINETIC ? 1 : Ammo.SOFT);
            knockX += dx * push;
            knockZ += dz * push;
        }
        if (health <= 0) {
            falls();
            return said | ENDED;
        }
        if (holds && ammo == Ammo.FIRE && shield <= 0) burns(much * (more ? Ammo.FIERCER : 1), by);
        if (holds && ammo == Ammo.ICE) slows(Ammo.SLOWS_FOR, more);
        if (frozen == 0 && kind != Kind.DUMMY && !kind.boss() && (state != LEAP || !airborne)) {
            // (what it is about to do only a hard hit makes it forget, or enough light ones; and what is heavy hardly minds a light one)
            boolean busy = ((NEAR | FAR | 1L << LOAD) >>> state & 1) != 0;
            if (state == WALK && (kind.weight == Weight.LIGHT || much > whole * 0.12) || busy && state != SWELL && (much > whole * 0.4 || taken > habits.steady() * (whole + shields))) {
                habits.hurt();
                state = HURT;
                left = HURTS;
            }
        }
        if (kind.boss()) habits.suffers(health / whole);
        return said;
    }

    /** It catches fire, or burns fiercer: {@code much} more in all, from now on. */
    void burns(double much, Arena.Seat by) {
        if (kind == null || gone(state) || much <= 0) return;
        fire += much;
        burns = Ammo.BURNS_FOR;
        lit = by;
    }

    /** It does everything slower for so many ticks, {@code more}: a lot slower. */
    void slows(int ticks, boolean more) {
        if (kind == null || gone(state)) return;
        colder = slowed > 0 && colder == 2 || more ? 2 : 1;
        slowed = Math.max(slowed, ticks);
    }

    /** It can do nothing at all for so many ticks, and is slow for a while after that. */
    void freezes(int ticks) {
        if (kind == null || gone(state)) return;
        // (a boss is too large for that: it grows as cold as anything can that still moves)
        if (kind.boss()) {
            slows(ticks, true);
            return;
        }
        frozen = Math.max(frozen, ticks);
        slows(Ammo.SLOWS_FOR, false);
    }

    /** Its overshield is gone at once, or a good part of it: what came of that. */
    int strips() {
        unhurt = 0;
        if (kind == null || gone(state) || shield <= 0) return 0;
        // (a boss's is worth more than one grenade)
        shield = kind.boss() ? Math.max(0, shield - shields * 0.35) : 0;
        return shield > 0 ? SHIELD_HIT : SHIELD_HIT | SHIELD_GONE;
    }

    /** What it has drained from somebody is its own now. */
    void feeds(double much) {
        if (kind != null && !gone(state) && shields > 0) shield = Math.min(shields, shield + much);
    }
}
