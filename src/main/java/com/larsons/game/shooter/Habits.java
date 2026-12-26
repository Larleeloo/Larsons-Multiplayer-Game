package com.larsons.game.shooter;

import java.util.Random;

/**
 * How a monster goes about it: when it strikes and with what, and where it wants to be meanwhile. {@link Monster} asks once a tick, and does the rest: getting
 * about, being hit, burning, freezing. There is one of these for each monster that comes up, so whatever one remembers is its own; the bosses' are in {@link Bosses}.
 *
 * <p>Whatever they do begins with something one can see, and there is a way out of all of it.
 */
abstract class Habits {

    final Monster m;

    /** From so far off they hurry, and the last few of them from so near, metres; how much faster they are then, and what none gets faster than by it, metres a second. */
    private static final double FAR_OFF = 16, NEAR_BY = 7, HURRY = 1.6, HURRY_MOST = 6.5;

    Habits(Monster m) {
        this.m = m;
    }

    static Habits of(Monster m) {
        return switch (m.kind) {
            case DUMMY -> null;
            case ZOMBIE -> new Walker(m, Monster.STRIKES, 0.55);
            case MUMMY -> new Walker(m, 45, 0.35);
            case CRAWLER -> new Crawler(m);
            case HOUND -> new Hound(m);
            case BLOATED -> new Bloated(m);
            case GRAVEDIGGER -> new Digger(m);
            case SKELETON -> new Rifleman(m);
            case GUARD -> new Guard(m);
            case GHOST -> new Ghost(m);
            case SPECTRE -> new Spectre(m);
            case WRAITH -> new Wraith(m);
            case BANSHEE -> new Banshee(m);
            case REAPER -> new Bosses.Reaper(m);
            case BEAST -> new Bosses.Beast(m);
            case SEXTON -> new Bosses.Sexton(m);
        };
    }

    /** It could strike now: it does, if it can from where it is ({@link Monster#begins}). {@code far}: how far whom it is after is. */
    abstract void attack(Arena w, double far, Random n);

    /** On its way to them: where it wants to go ({@link #to}). (dx, dz): the way to them. */
    abstract void moves(Arena w, double far, double dx, double dz, Random n);

    /** A tick of what it has begun. False: it has moved by itself, and has nowhere else to go. */
    boolean acts(Arena w, Random n) {
        m.state = Monster.WALK;
        return true;
    }

    /** Every tick, before anything else, for as long as it is up. */
    void each(Arena w) {}

    /** A tick of lying there. */
    void lies(Arena w) {}

    /** It was hit so hard that it has forgotten what it was about to do. */
    void hurt() {}

    /** What share of its health it can take, a little at a time, before it forgets what it has begun: nothing makes one that is heavy do that. */
    double steady() {
        return m.kind.weight == Monster.Weight.LIGHT ? 0.5 : 9;
    }

    /** So much of its health is left after a hit, a share of all. */
    void suffers(double left) {}

    /** Whether it is where it wants to be as long as it can see them, {@code way} metres off along the way there. */
    boolean content(float way) {
        return false;
    }

    /** Whether it throws stones at those it cannot get to. */
    boolean throwsStones() {
        return false;
    }

    // ---- what most of them do

    final void to(double dx, double dz, double speed) {
        m.wantX = dx * speed;
        m.wantZ = dz * speed;
    }

    /** How fast it goes: whoever is still far off from everybody is in more of a hurry, and so are the last few of them; one that has just been shoved is not. */
    final double speed(Arena w, double far) {
        double own = m.kind.speed, hurries = far > (w.few() ? NEAR_BY : FAR_OFF) ? Math.max(own, Math.min(HURRY * own, HURRY_MOST)) : own;
        return hurries * m.pace * (m.stunned > 0 ? 0.3 : 1);
    }

    /** On foot: right up to them when it can, as near as {@code near}, else along the way there. */
    final void walk(double far, double dx, double dz, double near, double speed) {
        double tx = dx, tz = dz;
        if (m.stays) {
            m.face(0.12);
            return;
        }
        if (!m.direct) {
            tx = m.goalX - m.x;
            tz = m.goalZ - m.z;
            double l = Math.sqrt(tx * tx + tz * tz);
            if (l < 0.08) {
                m.look = Math.min(m.look, 1);
                return;
            }
            tx /= l;
            tz /= l;
        } else if (far < near) {
            m.face(0.12);
            return;
        }
        m.turn(StrictMath.atan2(tx, tz), 0.14);
        to(tx, tz, speed);
    }

    /** In the air or with a gun in hand: no farther from them than {@code most} and no nearer than {@code least}, to one side and the other. */
    final void keeps(double far, double dx, double dz, double least, double most, double back, double beside, double speed) {
        m.face(0.1);
        if (!m.sees) {
            double tx = m.goalX - m.x, tz = m.goalZ - m.z, l = Math.sqrt(tx * tx + tz * tz);
            if (l < 0.1) {
                m.look = Math.min(m.look, 1);
                return;
            }
            to(tx / l, tz / l, speed);
            return;
        }
        double in = far > most ? 1 : far < least ? -back : 0;
        to(dx * in - dz * m.side * beside, dz * in + dx * m.side * beside, speed);
    }

    /** Whether somebody stands about as high as it does. */
    final boolean level(double by) {
        return Math.abs(m.after.body.y - (m.y - m.kind.floats)) < by;
    }

    /** A last step into its own blow, as long as they are not right before it. */
    final void into(double share) {
        if (m.after == null || Math.hypot(m.after.body.x - m.x, m.after.body.z - m.z) <= 1.1) return;
        to(StrictMath.sin(m.yaw), StrictMath.cos(m.yaw), m.kind.speed * share);
    }

    /** Where they will be when something that fast gets there, or a part of the way to that: x, y (their middle) and z. */
    final double[] ahead(double speed, double share, double high) {
        Body b = m.after.body;
        double far = Math.sqrt((b.x - m.x) * (b.x - m.x) + (b.z - m.z) * (b.z - m.z)), t = far / speed * share;
        return new double[]{b.x + b.vx * t, b.y + b.tall() * high, b.z + b.vz * t};
    }

    /** It lets something fly at (x, y, z) of the room, from {@code out} metres before it and {@code up} metres over its feet, {@code strays} radians off at most. */
    final void flies(Arena w, Bolt.Sort sort, double[] at, double out, double up, double strays, double harm, Random n) {
        double x = m.x + StrictMath.sin(m.yaw) * out, y = m.y + up, z = m.z + StrictMath.cos(m.yaw) * out, dx = at[0] - x, dz = at[2] - z;
        double yaw = StrictMath.atan2(dx, dz), pitch = StrictMath.atan2(at[1] - y, Math.sqrt(dx * dx + dz * dz));
        if (strays > 0) {
            yaw += strays * (2 * n.nextDouble() - 1);
            pitch += strays * 0.6 * (2 * n.nextDouble() - 1);
        }
        w.bolt(m, sort, x, y, z, yaw, pitch, harm);
    }

    /** It throws what it has in its hand. */
    final boolean threw(Arena w, Bolt.Sort sort, double harm, int wait) {
        m.face(0.14);
        if (--m.left > 0) return false;
        if (m.after != null && m.after.stands()) flies(w, sort, ahead(sort.speed, 0, 0.6), m.kind.slim() + 0.1, m.kind.tall * 0.8, 0, harm, null);
        m.done(wait);
        return true;
    }

    // ---- on foot, with its hands

    /** The zombie, and what fights as it does: it walks up to them and strikes; where it cannot get to anybody it throws stones. */
    private static class Walker extends Habits {
        /** When it is near enough it makes a dash for it: for so many ticks, and not again for so many. */
        private static final int LUNGES = 42, LUNGE_EVERY = 170;
        /** Ticks from when it lifts its arms until the blow falls, and how far to the side that reaches. */
        final int ready;
        final double aside;

        Walker(Monster m, int ready, double aside) {
            super(m);
            this.ready = ready;
            this.aside = aside;
        }

        @Override
        boolean throwsStones() {
            return true;
        }

        @Override
        void attack(Arena w, double far, Random n) {
            if (!m.sees) return;
            if (far < m.kind.reach - 0.25 && level(1.6)) {
                if (w.busy(m.after, Monster.NEAR) < Monster.AT_ONCE) m.begins(Monster.STRIKE, ready);
            } else if (m.after.apart && far > 2.5 && far < Monster.THROW_FAR && w.busy(m.after, Monster.FAR) < Monster.AT_ONCE) {
                m.begins(Monster.THROW, Monster.THROWS);
            }
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            walk(far, dx, dz, m.kind.reach * 0.66, dashes(w, far));
        }

        final double dashes(Arena w, double far) {
            double speed = speed(w, far);
            if (m.lunge > 0) {
                m.lunge--;
                speed *= Monster.LUNGE;
            } else if (m.direct && far < 4 && far > 1.7 && m.lunges == 0 && m.wait < 20 && m.stunned == 0) {
                m.lunge = LUNGES;
                m.lunges = LUNGE_EVERY;
            }
            return speed;
        }

        @Override
        boolean acts(Arena w, Random n) {
            switch (m.state) {
                case Monster.THROW -> threw(w, Bolt.Sort.STONE, m.strike * 0.6, m.kind.every - Monster.THROWS + n.nextInt(40) + 60);
                case Monster.STRIKE -> {
                    m.face(0.07);
                    if (m.left > ready / 2) into(0.8);
                    if (--m.left > 0) return true;
                    w.blow(new Blow(w.now(), m, m.strike).arc(m.kind.reach, aside));
                    m.done(m.kind.every - ready + n.nextInt(20));
                }
                default -> super.acts(w, n);
            }
            return true;
        }
    }

    /** Half a zombie: quick, never in a straight line, and it leaps up at those it cannot get to. */
    private static final class Crawler extends Walker {
        private static final int READY = 20;
        private int beat;
        private final Leap leap = new Leap(this, 18, 1.5);

        Crawler(Monster m) {
            super(m, READY, 0.5);
            beat = m.slot * 37;
        }

        @Override
        boolean throwsStones() {
            return false;
        }

        @Override
        void attack(Arena w, double far, Random n) {
            if (m.sees && m.after.apart && far < 4 && leap.can(3.0)) leap.begin(w);
            else super.attack(w, far, n);
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            super.moves(w, far, dx, dz, n);
            beat++;
            if (!m.direct || far < 2.5) return;
            double by = 0.55 * StrictMath.sin(beat * 0.11), x = m.wantX, z = m.wantZ;
            m.wantX = x - z * by;
            m.wantZ = z + x * by;
        }

        @Override
        boolean acts(Arena w, Random n) {
            return m.state == Monster.LEAP ? leap.goes(w, m.strike, m.kind.every) : super.acts(w, n);
        }
    }

    /** A leap at somebody: it crouches for so many ticks, is in the air for as long as that takes, and bites whom it meets. */
    static final class Leap {
        private final Habits of;
        private final Monster m;
        private final int ready;
        private final double bites;
        private boolean bit;
        /** For how many ticks it has been in the air. */
        private int air;

        Leap(Habits of, int ready, double bites) {
            this.of = of;
            m = of.m;
            this.ready = ready;
            this.bites = bites;
        }

        /** Whether they are not too high up for it. */
        boolean can(double high) {
            double up = m.after.body.y - m.y;
            return up < high && up > -4;
        }

        void begin(Arena w) {
            if (w.busy(m.after, Monster.NEAR) >= Monster.AT_ONCE) return;
            m.begins(Monster.LEAP, ready);
            bit = false;
            air = 0;
        }

        /** A tick of it, on the ground or off it. */
        boolean goes(Arena w, double harm, int every) {
            if (m.left > 0) {
                m.face(0.3);
                if (--m.left > 0) return true;
                if (m.after == null || !m.after.stands()) {
                    m.done(20);
                    return true;
                }
                Body b = m.after.body;
                double far = Math.hypot(b.x - m.x, b.z - m.z), t = Math.max(0.34, Math.min(0.75, far / 9.5)), up = b.y + 0.25 - m.y;
                // (a high one takes as long as it takes to get up there)
                t = Math.max(t, Math.sqrt(2 * Math.max(0, up) / Motion.GRAVITY) + 0.12);
                double x = b.x + b.vx * t * 0.5 - m.x, z = b.z + b.vz * t * 0.5 - m.z, over = Math.max(0.6, Math.hypot(x, z));
                double k = Math.min(1, (over + 0.4) / over * Math.min(1, 7.5 / over));
                m.jumps(x * k / t, up / t + Motion.GRAVITY * t / 2, z * k / t);
                m.yaw = StrictMath.atan2(x, z);
                return false;
            }
            air++;
            m.go(w);
            if (!bit && m.after != null && m.after.stands()) {
                Body b = m.after.body;
                double dx = b.x - m.x, dy = b.y - m.y, dz = b.z - m.z;
                if (dx * dx + dz * dz < 1.15 * 1.15 && Math.abs(dy) < 1.4) {
                    bit = true;
                    w.blow(new Blow(w.now(), m, harm).round(bites + 0.2).only(m.after));
                }
            }
            if (m.airborne && air < 90) return false;
            m.done(every - ready);
            m.look = 0;
            return false;
        }
    }

    /** It never stands still: round them in a ring, and out of that at their throat; and on, and round again. */
    private static final class Hound extends Habits {
        private static final int BITES = 18;
        private final Leap leap = new Leap(this, 18, 1.2);
        private int turn;

        Hound(Monster m) {
            super(m);
            turn = m.slot % 2 == 0 ? 1 : -1;
        }

        @Override
        void attack(Arena w, double far, Random n) {
            if (!m.sees) return;
            if (far < 1.6 && level(1.4)) {
                if (w.busy(m.after, Monster.NEAR) < Monster.AT_ONCE) m.begins(Monster.STRIKE, BITES);
            } else if (far > 2.2 && far < 6.2 && leap.can(3.2) && m.before(m.after.body) > 0.7) {
                leap.begin(w);
            }
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            double speed = speed(w, far);
            if (!m.direct) {
                walk(far, dx, dz, 1.2, speed);
                return;
            }
            if (n.nextInt(240) == 0) turn = -turn;
            boolean rests = m.wait > 16;
            double in = rests ? Math.max(-1, Math.min(1, (far - 5.5) / 2)) : 1, round = rests ? turn : far > 7 ? turn * 0.45 : 0.1 * turn;
            double x = dx * in - dz * round, z = dz * in + dx * round, l = Math.max(1e-6, Math.sqrt(x * x + z * z));
            m.turn(StrictMath.atan2(x, z), 0.17);
            // (it runs the way it looks, so that it runs round corners)
            to(StrictMath.sin(m.yaw), StrictMath.cos(m.yaw), speed * (rests ? 0.8 : 1));
        }

        @Override
        boolean acts(Arena w, Random n) {
            if (m.state == Monster.LEAP) return leap.goes(w, m.strike, m.kind.every + 30 + n.nextInt(60));
            if (m.state != Monster.STRIKE) return super.acts(w, n);
            m.face(0.2);
            into(0.6);
            if (--m.left > 0) return true;
            w.blow(new Blow(w.now(), m, m.strike).arc(m.kind.reach, 0.5));
            m.done(m.kind.every + n.nextInt(50));
            return true;
        }
    }

    /** It walks up to them and bursts; and it does that too when it is shot down, unless it was frozen: then what is near it had better be another monster. */
    private static final class Bloated extends Walker {
        private static final int SWELLS = 50;
        /** From when it falls until it bursts, ticks. */
        static final int FUSE = 14;
        private boolean burst;

        Bloated(Monster m) {
            super(m, SWELLS, -1);
        }

        @Override
        void attack(Arena w, double far, Random n) {
            // (those it cannot get to it waits for right below)
            if (far < 1.9 && (level(1.6) || m.after.apart && level(3.2)) && w.busy(m.after, Monster.NEAR) < Monster.AT_ONCE) m.begins(Monster.SWELL, SWELLS);
            else if (m.sees && far > 3) super.attack(w, far, n);
        }

        @Override
        boolean acts(Arena w, Random n) {
            if (m.state != Monster.SWELL) return super.acts(w, n);
            m.face(0.05);
            if (m.after != null && m.left > 16) into(0.7);
            if (--m.left > 0) return true;
            burst = true;
            m.falls();
            w.bursts(m);
            w.fell(m, null, false);
            return false;
        }

        @Override
        void lies(Arena w) {
            if (burst || m.brittle || m.left > Monster.FALLS - FUSE) return;
            burst = true;
            w.bursts(m);
        }
    }

    /** A giant: what is before it it strikes with its shovel, and what is round it with a swing right round. */
    private static final class Digger extends Walker {
        private static final int LIFTS = 46, SWINGS = 50;
        private int blows;

        Digger(Monster m) {
            super(m, LIFTS, 0.80);
        }

        @Override
        void attack(Arena w, double far, Random n) {
            if (!m.sees) return;
            // (its shovel is long: whoever stands up somewhere is not out of it)
            boolean high = m.after.body.y - m.y < 2.6 && m.after.body.y - m.y > -1.6;
            if (far < m.kind.reach + 0.3 && high) {
                if (w.busy(m.after, Monster.NEAR) >= Monster.AT_ONCE) return;
                boolean round = w.within(m.x, m.y, m.z, m.kind.reach + 0.3) > 1 || m.before(m.after.body) < 0.5 || blows++ % 3 == 2;
                m.begins(round ? Monster.SPIN : Monster.STRIKE, round ? SWINGS : LIFTS);
            } else if (far > 6 && far < Monster.THROW_FAR && (m.after.apart || n.nextInt(3) == 0) && w.busy(m.after, Monster.FAR) < Monster.AT_ONCE) {
                m.begins(Monster.THROW, Monster.THROWS + 14);
            } else {
                m.wait = 20;
            }
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            walk(far, dx, dz, m.kind.reach * 0.7, speed(w, far));
        }

        @Override
        boolean acts(Arena w, Random n) {
            switch (m.state) {
                case Monster.THROW -> threw(w, Bolt.Sort.STONE, m.strike * 0.5, m.kind.every + n.nextInt(80));
                case Monster.STRIKE -> {
                    m.face(m.left > 12 ? 0.06 : 0);
                    if (m.left > LIFTS / 2) into(0.7);
                    if (--m.left > 0) return true;
                    w.blow(new Blow(w.now(), m, m.strike).arc(3.1, aside).between(-9, 2.8));
                    m.done(m.kind.every - LIFTS + n.nextInt(30));
                }
                case Monster.SPIN -> {
                    if (--m.left > 0) return true;
                    w.blow(new Blow(w.now(), m, m.strike).round(m.kind.reach + 0.3).between(-9, 2.0));
                    m.done(m.kind.every - SWINGS + n.nextInt(30));
                }
                default -> super.acts(w, n);
            }
            return true;
        }
    }

    // ---- with a gun

    /** It stands off, takes aim, and gives up when it has nobody in sight for too long. */
    private abstract static class Gunner extends Habits {
        final double least, most;
        final int aims;
        private int waits;

        Gunner(Monster m, double least, double most, int aims) {
            super(m);
            this.least = least;
            this.most = most;
            this.aims = aims;
        }

        @Override
        boolean content(float way) {
            return way < m.kind.reach;
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            double speed = speed(w, far);
            if (!m.sees || far > most && !m.direct) walk(far, dx, dz, least, speed);
            else keeps(far, dx, dz, least, most, 0.75, 0.42, speed);
        }

        @Override
        void attack(Arena w, double far, Random n) {
            if (!m.sees || far > m.kind.reach || w.busy(m.after, Monster.FAR) >= Monster.AT_ONCE) return;
            m.begins(Monster.AIM, aims);
            waits = 0;
        }

        /** Its gun is up. */
        abstract void fires();

        /** A tick of taking aim. */
        final void aims(Arena w) {
            if (m.after == null || !m.after.stands()) {
                m.done(30);
                return;
            }
            // (what it aims at in the last moment is where they were)
            if (m.left > 10) m.face(0.20);
            if (--m.left > 0) return;
            if (w.clear(m, m.after.body)) fires();
            else if (++waits < 4) m.left = 20;
            else m.done(40);
        }
    }

    /** A skeleton: one ball from far off, then it works the bolt; with somebody right before it it uses the bayonet. */
    private static final class Rifleman extends Gunner {
        private static final int THRUSTS = 26, LOADS = 40;
        private boolean loud;

        Rifleman(Monster m) {
            super(m, 7.5, 18, 45);
        }

        @Override
        void attack(Arena w, double far, Random n) {
            if (m.sees && far < 2.2 && level(1.5)) {
                if (w.busy(m.after, Monster.NEAR) < Monster.AT_ONCE) m.begins(Monster.STRIKE, THRUSTS);
                return;
            }
            super.attack(w, far, n);
        }

        @Override
        void fires() {
            loud = true;
            m.begins(Monster.FIRE, 5);
        }

        @Override
        boolean acts(Arena w, Random n) {
            switch (m.state) {
                case Monster.AIM -> aims(w);
                case Monster.FIRE -> {
                    if (loud && m.after != null) flies(w, Bolt.Sort.BALL, ahead(Bolt.Sort.BALL.speed, 0.8 * n.nextDouble() - 0.3, 0.62), 0.95, 1.40, 0.028, m.strike, n);
                    loud = false;
                    if (--m.left <= 0) m.begins(Monster.LOAD, LOADS);
                }
                case Monster.LOAD -> {
                    m.face(0.06);
                    if (--m.left <= 0) m.done(35 + n.nextInt(75));
                }
                case Monster.STRIKE -> {
                    m.face(0.10);
                    into(0.6);
                    if (--m.left > 0) return true;
                    w.blow(new Blow(w.now(), m, m.strike * 1.4).arc(2.4, 0.80));
                    m.done(m.kind.every - THRUSTS + n.nextInt(30));
                }
                default -> super.acts(w, n);
            }
            return true;
        }
    }

    /** A risen guard: it comes on slowly, and fires one burst after another. */
    private static final class Guard extends Gunner {
        /** Rounds in a burst, ticks from one to the next, and what of its strike each of them does. */
        private static final int ROUNDS = 8, EACH = 5;
        private static final double SHARE = 0.25;

        Guard(Monster m) {
            super(m, 4, 11, 36);
        }

        @Override
        void fires() {
            m.begins(Monster.FIRE, ROUNDS * EACH);
        }

        @Override
        boolean acts(Arena w, Random n) {
            if (m.state == Monster.AIM) {
                aims(w);
                return true;
            }
            if (m.state != Monster.FIRE) return super.acts(w, n);
            if (m.after != null && m.after.stands()) {
                m.face(0.09);
                if (m.left % EACH == 0) flies(w, Bolt.Sort.ROUND, ahead(Bolt.Sort.ROUND.speed, 0.4, 0.60), 0.90, 1.28, 0.030, m.strike * SHARE, n);
            }
            if (--m.left <= 0) m.done(m.kind.every - 20 + n.nextInt(50));
            return true;
        }
    }

    // ---- in the air

    private static class Ghost extends Habits {
        Ghost(Monster m) {
            super(m);
        }

        @Override
        boolean content(float way) {
            return true;
        }

        @Override
        void attack(Arena w, double far, Random n) {
            if (m.sees && far < Monster.THROW_FAR && w.busy(m.after, Monster.FAR) < Monster.AT_ONCE) m.begins(Monster.THROW, Monster.THROWS);
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            keeps(far, dx, dz, 6.5, 11, 0.8, 0.55, m.kind.speed * m.pace * (m.stunned > 0 ? 0.3 : 1));
        }

        @Override
        boolean acts(Arena w, Random n) {
            if (m.state == Monster.THROW) threw(w, Bolt.Sort.FIRE, m.strike, m.kind.every - Monster.THROWS + n.nextInt(40));
            else super.acts(w, n);
            return true;
        }
    }

    /** It has three orbs, and throws one after another, each at where they are by then. It does not like anybody near. */
    private static final class Spectre extends Ghost {
        private static final int ORBS = 3, EACH = 12;
        private static final double SHARE = 0.45;

        Spectre(Monster m) {
            super(m);
        }

        @Override
        void attack(Arena w, double far, Random n) {
            if (m.sees && far < m.kind.reach + 3 && w.busy(m.after, Monster.FAR) < Monster.AT_ONCE) m.begins(Monster.THROW, Monster.THROWS + (ORBS - 1) * EACH);
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            keeps(far, dx, dz, 8.5, 14.5, 1, 0.70, speed(w, far));
        }

        @Override
        boolean acts(Arena w, Random n) {
            if (m.state != Monster.THROW) return super.acts(w, n);
            m.face(0.14);
            if (m.left <= (ORBS - 1) * EACH + 1 && (m.left - 1) % EACH == 0 && m.after != null && m.after.stands()) {
                flies(w, Bolt.Sort.ORB, ahead(Bolt.Sort.ORB.speed, 0.35, 0.6), m.kind.wide + 0.15, m.kind.tall * 0.8, 0, m.strike * SHARE, n);
            }
            if (--m.left <= 0) m.done(m.kind.every - Monster.THROWS + n.nextInt(40));
            return true;
        }
    }

    /** It comes in fast, holds somebody at a few steps, and lives off them until they get away or it is hurt. */
    private static final class Wraith extends Habits {
        /** How long at most, from one draught to the next, and how far off that breaks. */
        private static final int DRAINS = 130, EACH = 30;
        private static final double BREAKS = 8.4, SHARE = 0.8;
        private int turn, torn;

        Wraith(Monster m) {
            super(m);
            turn = m.slot % 2 == 0 ? 1 : -1;
        }

        @Override
        boolean content(float way) {
            return way < 12;
        }

        @Override
        void attack(Arena w, double far, Random n) {
            if (!m.sees || far > 6.4 || w.busy(m.after, Monster.FAR) >= Monster.AT_ONCE) return;
            m.begins(Monster.DRAIN, DRAINS);
            torn = 0;
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            double speed = speed(w, far);
            if (n.nextInt(200) == 0) turn = -turn;
            if (m.sees && m.wait > 30) {
                // (away, and round them)
                m.face(0.12);
                double in = Math.max(-1, Math.min(1, (far - 10) / 2));
                to(dx * in - dz * turn * 0.8, dz * in + dx * turn * 0.8, speed * 0.85);
            } else {
                keeps(far, dx, dz, 3.5, 5, 0.6, 0.35, speed);
            }
        }

        @Override
        boolean acts(Arena w, Random n) {
            if (m.state != Monster.DRAIN) return super.acts(w, n);
            m.left--;
            Arena.Seat s = m.after;
            double far = s == null ? 99 : Math.hypot(s.body.x - m.x, s.body.z - m.z);
            m.face(0.16);
            if (s != null && far > 5) to((s.body.x - m.x) / far, (s.body.z - m.z) / far, m.kind.speed * 0.42);
            // (it takes a moment to take hold)
            if (m.left % EACH == 0 && m.left < DRAINS - EACH) {
                if (far < BREAKS && s.stands() && w.clear(m, s.body)) {
                    torn = 0;
                    w.blow(new Blow(w.now(), m, m.strike * SHARE * EACH / m.kind.every).round(BREAKS + 0.8).between(-9, 9).deep(9).sees(1.5).only(s).feeds());
                } else {
                    torn++;
                }
            }
            if (m.left <= 0 || torn > 0 || s == null || !s.stands()) m.done(170 + n.nextInt(90));
            return true;
        }

        @Override
        double steady() {
            return 0.18;
        }

        @Override
        void hurt() {
            m.wait = Math.max(m.wait, 130);
        }
    }

    /** She draws a long breath, and then everybody near her who does not stand behind something hears it. */
    private static final class Banshee extends Habits {
        /** Until she screams, and how long that goes on. */
        static final int BREATH = 60, SCREAMS = 45;
        static final double FAST = 25;

        Banshee(Monster m) {
            super(m);
        }

        @Override
        boolean content(float way) {
            return way < 14;
        }

        @Override
        void attack(Arena w, double far, Random n) {
            // (never many of them at once: what each of them does everybody near feels)
            if (m.sees && far < m.kind.reach - 2.5 && w.busy(null, 1L << Monster.SCREAM) <= w.party() / 9) m.begins(Monster.SCREAM, BREATH + SCREAMS);
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            keeps(far, dx, dz, 5, 8, 0.7, 0.5, speed(w, far));
        }

        @Override
        boolean acts(Arena w, Random n) {
            if (m.state != Monster.SCREAM) return super.acts(w, n);
            m.face(0.05);
            if (m.left == SCREAMS) w.blow(new Blow(w.now(), m, m.strike).round(m.kind.reach).wave(0.5, FAST).between(-9, 5).deep(5).fades(0.5).sees(1.9));
            if (--m.left <= 0) m.done(m.kind.every - BREATH + n.nextInt(90));
            return true;
        }

        /** Whoever hits her while she draws her breath takes it from her. */
        @Override
        double steady() {
            return m.left > SCREAMS ? 0.22 : 9;
        }

        @Override
        void hurt() {
            m.wait = Math.max(m.wait, 100);
        }
    }
}
