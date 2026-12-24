package com.larsons.game.shooter;

import java.util.List;
import java.util.Random;

/**
 * A monster of the looter-shooter, run by the host. The zombie comes on foot by the shortest way there is ({@link Paths}),
 * climbs what a player can climb, and bites; where it cannot get to anybody it throws stones. The ghost floats, keeps its
 * distance and throws cold fire, slow enough to step aside; some of them have an overshield, which has to be shot away first.
 * Each shows what it is about to do before it does it. A shove throws them back, a shot knocks them back a little, and the
 * harder it hits the more. What they are shot with can set them alight and slow them down, and a grenade can freeze them
 * ({@link Ammo}, {@link Item}).
 *
 * <p>The numbers are those the simulation settled on ({@code tools/shooter/Balance.java}).
 */
public final class Monster {

    /** What there is. */
    public enum Kind {
        ZOMBIE("Zombie", 0.32, 1.80, 0.16, 0, 2.4, 45, 10, 96, 1),
        GHOST("Ghost", 0.36, 1.50, 0.20, 0.7, 3.0, 36, 8, 144, 1.1),
        /** A straw man in the gatehouse: it stands there to be shot at, and gets up again. */
        DUMMY("Straw man", 0.30, 1.75, 0.17, 0, 0, 120, 0, 0, 0);

        public final String label;
        /** Half as wide as it is, how tall, half as wide as its head, and how high it floats, metres. */
        public final double wide, tall, head, floats;
        /** Metres a second; its health and what its strike does, both in the first room for one player. */
        final double speed, health, strike;
        /** Ticks from one strike to the next. */
        final int every;
        /** How much of a room's danger it is: its points and its loot go by this too. */
        public final double danger;

        Kind(String label, double wide, double tall, double head, double floats, double speed, double health, double strike, int every, double danger) {
            this.label = label;
            this.wide = wide;
            this.tall = tall;
            this.head = head;
            this.floats = floats;
            this.speed = speed;
            this.health = health;
            this.strike = strike;
            this.every = every;
            this.danger = danger;
        }
    }

    /** What it is doing: on its way, about to throw, about to strike, flying back from a shove, hurt, out, coming up, climbing, getting out of its grave. */
    public static final int WALK = 0, THROW = 1, STRIKE = 2, FLOWN = 3, HURT = 4, DOWN = 5, RISE = 6, CLIMB = 7, GRAVE = 8;
    /** How long each lasts, ticks. */
    public static final int THROWS = 40, STRIKES = 28, FLIES = 27, HURTS = 8, FALLS = 60, RISES = 45, GRAVES = 132, STUNNED = 60;
    /** How deep down in its grave its feet are at first, and how far to the side of the middle of it gets out, metres. */
    public static final double BURIED = 1.95, BESIDE = 0.98;
    /** How far it reaches when it strikes, and from how far away it throws, metres. */
    static final double REACH = 1.9, THROW_FAR = 17;
    /** The overshield some ghosts have in the first room for one player, from which room on, how many of them; and how much of a danger that makes one. */
    static final double SHIELD = 45, SHIELDED = 0.33, SHIELDED_DANGER = 1.9;
    static final int SHIELDS_FROM = 6;
    /** The straw man's is whole again so long after the last hit, ticks. */
    private static final int SHIELD_AGAIN = 4 * Motion.RATE;
    /** So many at most strike, and so many throw, at one player at a time. */
    static final int AT_ONCE = 3;
    /** Each room's monsters have so much more health than the last one's, and strike so much harder; and more health for each player past the first. */
    private static final double TOUGHER = 1.10, HARDER = 0.08, COMPANY = 0.06;
    /** A shot throws one back so many metres for the whole of its health, the most of it at once, and so fast that is over, seconds. */
    private static final double KNOCK = 3, KNOCK_MOST = 1.6, KNOCK_FADES = 0.11;
    /** What it steps up or down in passing, metres; what is lower is an edge. */
    private static final double LOW = 0.5;
    /** A zombie near enough makes a dash for it: how much faster, for how many ticks, and how long until the next. */
    private static final double LUNGE = 1.75;
    private static final int LUNGES = 42, LUNGE_EVERY = 170;

    private static final Kind[] KINDS = Kind.values();

    // what a snapshot says of it, 18 bits: 5 of its kind, 1 that turns over with each new one in its place, 5 of what it does, 1 burning, 2 cold, 4 of its overshield
    private static final int KIND = 31, ODD = 32, BURNS = 1 << 11;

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

    /** ... and how much of its overshield is left, 0 (none) to 1. */
    public static double shield(int is) {
        return (is >> 14 & 15) / 15.0;
    }

    static double health(Kind k, int room, int players) {
        return k.health * Math.pow(TOUGHER, Math.max(0, room - 1)) * (1 + COMPANY * (players - 1));
    }

    static double strike(Kind k, int room) {
        return k.strike * (1 + HARDER * Math.max(0, room - 1));
    }

    final int slot;
    Kind kind;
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
    /** What of its next slow tick has gone by; and how long ago it was hit. */
    private double beat;
    private int unhurt;
    int state, left, stunned, wait;
    private boolean odd, airborne;
    private int look;
    /** How fast it is, for one of its kind. */
    private double pace;
    /** Whom it is after (null: nobody), whether it can see them, and whether it can walk straight up to them. */
    Arena.Seat after;
    private boolean sees, direct;
    /** Where in the room it is ({@link Paths}), where it walks to, and whether that is down over an edge. */
    private int place = -1;
    private double goalX, goalZ;
    private boolean down;
    /** Where the shove throws it; how fast a shot is still knocking it back. */
    private double backX, backZ, knockX, knockZ;
    private int lunge, lunges, side;
    /** Pulling itself up: from where, to where, and for how many ticks. */
    private double fromX, fromY, fromZ, toX, toY, toZ;
    private int climbs;
    /** To somebody nobody can walk up to: the way to where they can be seen from, how far along it it is, and whether it is there. */
    private Paths.Way post;
    private int leg;
    private boolean stays;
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
        return kind.ordinal() + 1 | (odd ? ODD : 0) | state << 6 | (burns > 0 ? BURNS : 0) | cold << 12 | left << 14;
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

    /** ... {@code shielded}: with an overshield. */
    void come(Kind k, boolean shielded, double x, double y, double z, double yaw, int room, int players, Random n) {
        kind = k;
        odd = !odd;
        whole = health = health(k, room, players);
        shields = shield = shielded ? SHIELD * health / k.health : 0;
        danger = shielded && k != Kind.DUMMY ? SHIELDED_DANGER : k.danger;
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
        left = RISES;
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
        double wantX = 0, wantZ = 0;
        switch (state) {
            case DOWN -> {
                if (--left > 0) return;
                if (kind == Kind.DUMMY) {
                    health = whole;
                    shield = shields;
                    odd = !odd;
                    state = WALK;
                } else {
                    kind = null;
                    after = null;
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
            case THROW -> {
                face(0.14);
                if (--left <= 0) {
                    if (after != null && after.stands()) w.bolt(this, after.body);
                    state = WALK;
                    wait = kind.every - THROWS + n.nextInt(40) + (kind == Kind.ZOMBIE ? 60 : 0);
                }
            }
            case STRIKE -> {
                face(0.07);
                // (a last step, into it)
                if (left > STRIKES / 2 && after != null && Math.hypot(after.body.x - x, after.body.z - z) > 1.1) {
                    wantX = StrictMath.sin(yaw) * kind.speed * 0.8;
                    wantZ = StrictMath.cos(yaw) * kind.speed * 0.8;
                }
                if (--left <= 0) {
                    w.blow(this);
                    state = WALK;
                    wait = kind.every - STRIKES + n.nextInt(20);
                }
            }
            default -> {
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
                    if (wait == 0 && stunned == 0 && sees && !airborne) attack(w, far);
                }
                if (state == WALK && after != null) {
                    double[] v = kind == Kind.GHOST ? drift(far, dx, dz, n) : walk(w, far, dx, dz);
                    if (state == CLIMB) return;
                    wantX = v[0];
                    wantZ = v[1];
                }
                // not all in one place
                for (Monster m : all) {
                    if (m == this || !m.there() || m.state == DOWN) continue;
                    double ox = x - m.x, oz = z - m.z, d = ox * ox + oz * oz, room = kind.wide + m.kind.wide + 0.3;
                    if (d > room * room || Math.abs(m.y - y) > 2) continue;
                    d = Math.sqrt(d) + 1e-6;
                    wantX += ox / d * (room - d) * 5;
                    wantZ += oz / d * (room - d) * 5;
                }
            }
        }
        wantX *= pace;
        wantZ *= pace;
        double most = 16 * Motion.TICK, ax = wantX - vx, az = wantZ - vz, a = Math.sqrt(ax * ax + az * az);
        vx += a <= most ? ax : ax / a * most;
        vz += a <= most ? az : az / a * most;
        go(w);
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
        if (!end && burns % 30 != 0) return false;
        Arena.Seat by = lit;
        double told = burnt;
        burnt = 0;
        if (end) falls();
        w.burnt(this, by, told, end);
        return end;
    }

    private void falls() {
        health = 0;
        state = DOWN;
        left = kind == Kind.DUMMY ? 150 : FALLS;
        vx = vz = 0;
        cools();
    }

    /** Every few ticks: where it is, whom it is after, and which way to go. */
    private void see(Arena w, Random n) {
        double feet = y - kind.floats;
        place = w.paths.at(x, feet, z);
        // (on an edge with its foot still up there it counts as down already)
        down = place >= 0 && w.paths.y(place) < feet - LOW;
        after = w.after(this, place);
        sees = after != null && w.clear(this, after.body);
        direct = sees && place >= 0 && after.place >= 0 && Math.abs(after.body.y - feet) < 1.2 && w.paths.straight(place, after.place);
        float way = place < 0 ? Float.MAX_VALUE : w.flow.far(place);
        if (way < best - 0.5 || sees && (kind == Kind.GHOST || way < 6)) {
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
        if (kind == Kind.ZOMBIE && after != null && after.apart && way < 16) {
            post(w, n);
            return;
        }
        post = null;
        // as far along the way as one can walk to in a straight line
        int q = place;
        for (int i = 0; i < 9 && w.flow.how(q) == Paths.WALK; i++) {
            int on = w.flow.next(q);
            if (on == q || !w.paths.straight(place, on)) break;
            q = on;
        }
        goalX = w.paths.x(q);
        goalZ = w.paths.z(q);
        if (q == place && w.flow.how(place) != Paths.WALK) leap(w.paths, w.flow.next(place), w.flow.how(place));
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

    private void attack(Arena w, double far) {
        boolean level = Math.abs(after.body.y - (y - kind.floats)) < 1.6;
        if (kind == Kind.ZOMBIE && far < REACH - 0.25 && level && w.busy(after, STRIKE) < AT_ONCE) {
            state = STRIKE;
            left = STRIKES;
        } else if (far < THROW_FAR && (kind == Kind.GHOST || after.apart && far > 2.5) && w.busy(after, THROW) < AT_ONCE) {
            state = THROW;
            left = THROWS;
        }
    }

    private final double[] on = new double[2];

    private double[] to(double dx, double dz, double speed) {
        on[0] = dx * speed;
        on[1] = dz * speed;
        return on;
    }

    /** On foot: right up to whom it is after when it can, else along the way there. */
    private double[] walk(Arena w, double far, double dx, double dz) {
        double speed = kind.speed * pace * (w.few() && far > 7 ? 1.5 : 1);
        if (lunge > 0) {
            lunge--;
            speed *= LUNGE;
        } else if (direct && far < 4 && far > 1.7 && lunges == 0 && wait < 20 && stunned == 0) {
            lunge = LUNGES;
            lunges = LUNGE_EVERY;
        }
        double tx = dx, tz = dz;
        if (stays) {
            face(0.12);
            return to(0, 0, 0);
        }
        if (!direct) {
            tx = goalX - x;
            tz = goalZ - z;
            double l = Math.sqrt(tx * tx + tz * tz);
            if (l < 0.08) {
                look = Math.min(look, 1);
                return to(0, 0, 0);
            }
            tx /= l;
            tz /= l;
        } else if (far < 1.25) {
            face(0.12);
            return to(0, 0, 0);
        }
        turn(StrictMath.atan2(tx, tz), 0.14);
        return to(tx, tz, speed * (stunned > 0 ? 0.3 : 1));
    }

    /** In the air: about ten metres from whom it is after, to one side and the other. */
    private double[] drift(double far, double dx, double dz, Random n) {
        double speed = kind.speed * pace * (stunned > 0 ? 0.3 : 1);
        face(0.1);
        if (!sees) {
            double tx = goalX - x, tz = goalZ - z, l = Math.sqrt(tx * tx + tz * tz);
            if (l < 0.1) {
                look = Math.min(look, 1);
                return to(0, 0, 0);
            }
            return to(tx / l, tz / l, speed);
        }
        double in = far > 11 ? 1 : far < 6.5 ? -0.8 : 0, x = dx * in - dz * side * 0.55, z = dz * in + dx * side * 0.55;
        return to(x, z, speed);
    }

    private void face(double share) {
        if (after != null) turn(StrictMath.atan2(after.body.x - x, after.body.z - z), share);
    }

    private void turn(double to, double share) {
        yaw += Math.IEEEremainder(to - yaw, 2 * Math.PI) * share;
    }

    /** Along with its speed, over the ground; what stands in its way it goes along. */
    private void go(Arena w) {
        Ground g = w.ground;
        Ground.Feel f = w.feel;
        double nx = x + (vx + knockX) * Motion.TICK, nz = z + (vz + knockZ) * Motion.TICK, up = kind.floats > 0 ? 1.4 : LOW, low = kind.floats > 0 ? 3 : LOW;
        nx = Math.max(g.minX + 0.6, Math.min(g.maxX - 0.6, nx));
        nz = Math.max(g.minZ + 0.6, Math.min(g.maxZ - 0.6, nz));
        double feet = y - kind.floats;
        g.near(f, Math.min(x, nx) - 0.8, feet - low - 0.6, Math.min(z, nz) - 0.8, Math.max(x, nx) + 0.8, feet + up + kind.tall + 0.6, Math.max(z, nz) + 0.8);
        if (g.aside(f, nx, nz, feet + up, feet + Math.max(up + 0.1, kind.tall), kind.wide)) {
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
        if (kind == null || state == DOWN) return 0;
        if (state == GRAVE) {
            // (down again with it)
            left = Math.min(GRAVES * 3 / 4, left + 40);
        } else if (kind != Kind.DUMMY) {
            backX = dx;
            backZ = dz;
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
        if (kind == null || state == DOWN) return 0;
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
        if (kind != Kind.DUMMY && state != GRAVE) {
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
        if (frozen == 0 && (state == WALK && kind != Kind.DUMMY || (state == STRIKE || state == THROW) && much > whole * 0.4)) {
            state = HURT;
            left = HURTS;
        }
        return said;
    }

    /** It catches fire, or burns fiercer: {@code much} more in all, from now on. */
    void burns(double much, Arena.Seat by) {
        if (kind == null || state == DOWN || much <= 0) return;
        fire += much;
        burns = Ammo.BURNS_FOR;
        lit = by;
    }

    /** It does everything slower for so many ticks, {@code more}: a lot slower. */
    void slows(int ticks, boolean more) {
        if (kind == null || state == DOWN) return;
        colder = slowed > 0 && colder == 2 || more ? 2 : 1;
        slowed = Math.max(slowed, ticks);
    }

    /** It can do nothing at all for so many ticks, and is slow for a while after that. */
    void freezes(int ticks) {
        if (kind == null || state == DOWN) return;
        frozen = Math.max(frozen, ticks);
        slows(Ammo.SLOWS_FOR, false);
    }

    /** Its overshield is gone at once. Whether it had one. */
    boolean strips() {
        boolean had = kind != null && state != DOWN && shield > 0;
        if (had) shield = 0;
        unhurt = 0;
        return had;
    }
}
