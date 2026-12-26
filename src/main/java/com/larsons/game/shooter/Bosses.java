package com.larsons.game.shooter;

import java.util.Random;

/**
 * The three that are met one at a time, every tenth room: how each of them fights ({@link Habits}). A boss roars when it comes and whenever it has lost another quarter
 * of its health, and is quicker after each; everything it does takes it a second or so to begin, and each of them has a moment at which its weak spot is open.
 */
final class Bosses {

    private Bosses() {}

    /** One that runs gets on at less than this share of its speed: it has run into something, and does not only slide along it. */
    private static final double HOLDS = 0.5;

    /** What they have in common. */
    abstract static class Boss extends Habits {
        /** How many quarters of its health are gone, 0 to 3; how many of those the others have been told of; and whether it has yet to roar about it. */
        int lost;
        private int told;
        private boolean roars = true;
        private double haste = 1;

        Boss(Monster m) {
            super(m);
        }

        @Override
        void suffers(double left) {
            if (left <= 0) return;
            int gone = left > 0.75 ? 0 : left > 0.5 ? 1 : left > 0.25 ? 2 : 3;
            if (gone <= lost) return;
            lost = gone;
            roars = true;
        }

        @Override
        void each(Arena w) {
            haste = Math.max(0.5, 1 - 0.08 * (w.party() - 1));
            while (told < lost) w.quarter(m, ++told);
        }

        @Override
        final void attack(Arena w, double far, Random n) {
            if (roars) {
                roars = false;
                m.begins(Monster.ROAR, Monster.ROARS);
                return;
            }
            strikes(w, far, n, n.nextDouble());
        }

        /** It could begin something now; {@code luck}: 0 to 1, to choose by. */
        abstract void strikes(Arena w, double far, Random n, double luck);

        /** So many ticks to begin something, and fewer of them the angrier it is. */
        final int ready(int ticks) {
            return (int) Math.round(ticks * (1 - 0.07 * lost));
        }

        /** It is done with that, and gets its breath: the more there are round it, the less time it takes for that. */
        final void rests(int ticks, Random n) {
            m.done((int) (ticks * (1 - 0.15 * lost) * haste) + n.nextInt(24));
        }

        @Override
        boolean acts(Arena w, Random n) {
            switch (m.state) {
                case Monster.ROAR -> {
                    m.face(0.06);
                    if (--m.left <= 0) m.done(10);
                }
                case Monster.DAZED -> {
                    if (--m.left <= 0) rests(20, n);
                }
                default -> super.acts(w, n);
            }
            return true;
        }

        /** A stamp on the ground at (x, z): whoever is right there is hit, and a wave runs out from it that one can jump over. */
        final void stamps(Arena w, double x, double z, double near, double far, double speed, double harm) {
            Blow.Once once = new Blow.Once();
            double y = m.y - m.kind.floats;
            w.blow(new Blow(w.now(), m, x, y, z, m.yaw, harm).round(near).between(-9, 2.6).once(once));
            w.blow(new Blow(w.now(), m, x, y, z, m.yaw, harm * 0.7).round(far).wave(near, speed).between(-9, 0.42).once(once));
        }

        /** It goes the way it looks, and turns only so fast: something as large as that runs in arcs. */
        final void strides(double far, double dx, double dz, double near, double share, double speed) {
            double tx = dx, tz = dz;
            if (!m.direct) {
                tx = m.goalX - m.x;
                tz = m.goalZ - m.z;
                double l = Math.sqrt(tx * tx + tz * tz);
                if (l < 0.3) {
                    m.look = Math.min(m.look, 1);
                    return;
                }
                tx /= l;
                tz /= l;
            }
            double s = StrictMath.sin(m.yaw), c = StrictMath.cos(m.yaw), ahead = tx * s + tz * c;
            m.turn(StrictMath.atan2(tx, tz), share);
            if (m.direct && far < near) return;
            to(s, c, speed * Math.max(0.15, ahead));
        }
    }

    // ---- a spectre three times as tall as a man, with a scythe

    static final class Reaper extends Boss {
        static final int SWEEPS = 66, BACK = 44, REAPS = 62, STUCK = 66, SINKS = 40, COMES = 44, FANS = 54;
        private static final double UNDER_SPEED = 10;
        private int again, sunk;
        private Arena.Seat behind;

        Reaper(Monster m) {
            super(m);
        }

        @Override
        void strikes(Arena w, double far, Random n, double luck) {
            boolean close = far < 5.4 && level(3.5);
            if (close && luck < 0.62) {
                again = lost >= 3 ? 2 : lost >= 1 ? 1 : 0;
                m.begins(Monster.SWEEP, ready(SWEEPS));
            } else if (far < 7.6 && m.sees && luck < 0.84) {
                m.begins(Monster.REAP, ready(REAPS) + STUCK);
            } else if (w.now() - sunk > 9 * Motion.RATE && (luck < 0.45 || far > 18 || !m.sees)) {
                m.begins(Monster.SINK, SINKS);
            } else if (m.sees && far < 34) {
                m.begins(Monster.THROW, ready(FANS));
            } else {
                m.wait = 15;
            }
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            double speed = m.kind.speed * m.pace;
            m.face(0.055);
            if (!m.sees) {
                double tx = m.goalX - m.x, tz = m.goalZ - m.z, l = Math.max(0.3, Math.sqrt(tx * tx + tz * tz));
                to(tx / l, tz / l, speed);
                return;
            }
            double in = Math.max(-0.5, Math.min(1, (far - 4) / 1.5));
            to(dx * in - dz * m.side * 0.35, dz * in + dx * m.side * 0.35, speed);
        }

        @Override
        boolean acts(Arena w, Random n) {
            switch (m.state) {
                case Monster.SWEEP -> {
                    if (m.left > 16) m.face(0.07);
                    if (m.left > 20) into(0.35);
                    if (--m.left > 0) return true;
                    // (at the height of one's chest: whoever crouches or slides is under it)
                    w.blow(new Blow(w.now(), m, m.strike).arc(5.8, -0.35).between(1.26, 3.4));
                    if (again-- > 0) m.begins(Monster.SWEEP, BACK);
                    else rests(72, n);
                }
                case Monster.REAP -> {
                    if (m.left > STUCK + 11) m.face(0.10);
                    if (--m.left == STUCK) w.blow(new Blow(w.now(), m, m.strike * 1.15).strip(7.4, 1.15).between(-9, 3));
                    if (m.left <= 0) rests(50, n);
                }
                case Monster.THROW -> {
                    m.face(0.10);
                    if (--m.left > 0) return true;
                    fan(w, n);
                    rests(72, n);
                }
                case Monster.SINK -> {
                    if (--m.left > 0) return true;
                    sunk = w.now();
                    behind = w.anyone(n);
                    m.begins(Monster.UNDER, 60 + n.nextInt(50));
                }
                case Monster.UNDER -> {
                    under(w);
                    return false;
                }
                case Monster.EMERGE -> {
                    if (--m.left > 0) return true;
                    again = 0;
                    m.begins(Monster.SWEEP, BACK);
                }
                default -> super.acts(w, n);
            }
            return true;
        }

        /** Cold fire to where they are, and to both sides of that. */
        private void fan(Arena w, Random n) {
            if (m.after == null || !m.after.stands()) return;
            double[] at = ahead(Bolt.Sort.COLD.speed, 0.6, 0.6);
            int each = 2 + lost;
            double dx = at[0] - m.x, dz = at[2] - m.z;
            for (int i = -each; i <= each; i++) {
                double a = i * 0.15, c = StrictMath.cos(a), s = StrictMath.sin(a);
                flies(w, Bolt.Sort.COLD, new double[]{m.x + dx * c + dz * s, at[1], m.z + dz * c - dx * s}, 1.1, 2.6, 0, m.strike * 0.48, n);
            }
        }

        /** Below the ground it is nowhere to be hit, and goes to where somebody has their back. */
        private void under(Arena w) {
            m.left--;
            if (behind == null || !behind.stands()) behind = m.after;
            Body b = behind == null ? null : behind.body;
            if (b == null) {
                if (m.left <= 0) m.begins(Monster.EMERGE, COMES);
                return;
            }
            double[] to = back(w, b);
            double dx = to[0] - m.x, dz = to[2] - m.z, l = Math.sqrt(dx * dx + dz * dz), on = UNDER_SPEED * Motion.TICK;
            if (l > on) {
                m.x += dx / l * on;
                m.z += dz / l * on;
            } else {
                m.x = to[0];
                m.z = to[2];
            }
            int p = w.paths.at(m.x, to[1] + 0.3, m.z);
            if (p >= 0) m.y += (w.paths.y(p) + m.kind.floats - m.y) * 0.25;
            m.yaw = StrictMath.atan2(b.x - m.x, b.z - m.z);
            if (m.left > 0 || l > on * 2 && m.left > -120) return;
            m.y = to[1] + m.kind.floats;
            m.after = behind;
            m.begins(Monster.EMERGE, COMES);
        }

        /** A good place behind {@code b}, or beside them, where there is room for it. */
        private double[] back(Arena w, Body b) {
            for (double far : new double[]{3.9, 3.2, 5}) {
                for (int i = 0; i < 7; i++) {
                    double a = b.yaw + Math.PI + (i + 1) / 2 * (i % 2 == 0 ? 0.5 : -0.5);
                    int p = w.paths.at(b.x + far * StrictMath.sin(a), b.y, b.z + far * StrictMath.cos(a));
                    if (p >= 0 && Math.abs(w.paths.y(p) - b.y) < 1.5 && w.paths.open(p, 1.0)) return new double[]{w.paths.x(p), w.paths.y(p), w.paths.z(p)};
                }
            }
            int p = w.paths.at(b.x, b.y, b.z);
            return p < 0 ? new double[]{b.x, b.y, b.z} : new double[]{w.paths.x(p), w.paths.y(p), w.paths.z(p)};
        }

        @Override
        boolean content(float way) {
            return way < 12;
        }
    }

    // ---- six legs of bone and hide

    static final class Beast extends Boss {
        static final int BITES = 40, STAMPS = 46, PAWS = 54, RUNS = 112, CROUCHES = 42, DIZZY = 170;
        private static final double FAST = 14, HEAD = 1.9;
        private Blow.Once once = new Blow.Once();
        private int runs, air;
        private double wayX, wayZ;

        Beast(Monster m) {
            super(m);
        }

        @Override
        void strikes(Arena w, double far, Random n, double luck) {
            double before = m.before(m.after.body);
            if (far < 4.8 && before > 0.55 && level(2.6) && luck < 0.65) {
                m.begins(Monster.STRIKE, ready(BITES));
            } else if (w.within(m.x, m.y, m.z, 5.8) > 0 && luck < 0.80) {
                m.begins(Monster.SLAM, ready(STAMPS));
            } else if (m.sees && far > 8 && far < 18 && luck < 0.34) {
                m.begins(Monster.LEAP, ready(CROUCHES));
                air = 0;
            } else if (m.sees && far > 5 && far < 30) {
                runs = Math.min(2, lost);
                m.begins(Monster.PAW, ready(PAWS));
            } else {
                m.wait = 12;
            }
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            // (between one thing and the next it prowls)
            strides(far, dx, dz, 4.4, 0.055, m.kind.speed * m.pace * (m.wait > 20 ? 0.5 : far > 14 ? 1.3 : 1));
        }

        @Override
        boolean acts(Arena w, Random n) {
            double s = StrictMath.sin(m.yaw), c = StrictMath.cos(m.yaw);
            switch (m.state) {
                case Monster.STRIKE -> {
                    if (m.left > 9) m.face(0.10);
                    into(0.35);
                    if (--m.left > 0) return true;
                    w.blow(new Blow(w.now(), m, m.x + s * 1.1, m.y, m.z + c * 1.1, m.yaw, m.strike).arc(3.5, 0.42).between(-9, 2.6));
                    rests(70, n);
                }
                case Monster.SLAM -> {
                    if (--m.left > 0) return true;
                    stamps(w, m.x + s * 1.3, m.z + c * 1.3, 3.3, 8.2, 13, m.strike);
                    rests(90, n);
                }
                case Monster.PAW -> {
                    if (m.left > 9) m.face(0.13);
                    if (--m.left > 0) return true;
                    once = new Blow.Once();
                    m.begins(Monster.CHARGE, RUNS);
                }
                case Monster.CHARGE -> {
                    runs(w, n, s, c);
                    return false;
                }
                case Monster.LEAP -> {
                    return leaps(w, n);
                }
                default -> super.acts(w, n);
            }
            return true;
        }

        /** Straight at where they were; it bends that only a little. Into a wall with it, or past everybody, and it is dizzy. */
        private void runs(Arena w, Random n, double s, double c) {
            double v = FAST * (1 + 0.05 * lost), x = m.x, z = m.z, past = 0;
            if (m.after != null) {
                double dx = m.after.body.x - m.x, dz = m.after.body.z - m.z, to = Math.IEEEremainder(StrictMath.atan2(dx, dz) - m.yaw, 2 * Math.PI);
                past = dx * s + dz * c;
                if (past > 2 && Math.abs(to) < 1) m.yaw += Math.max(-0.0065, Math.min(0.0065, to));
            }
            m.vx = s * v;
            m.vz = c * v;
            m.go(w);
            double went = (m.x - x) * s + (m.z - z) * c;
            w.blow(new Blow(w.now(), m, m.x + s * HEAD, m.y, m.z + c * HEAD, m.yaw, m.strike * 1.1).round(1.8).between(-9, 2.4).once(once));
            w.tramples(m, m.x + s * HEAD, m.z + c * HEAD, 1.9);
            boolean wall = went < HOLDS * v * Motion.TICK && RUNS - m.left > 6;
            if (--m.left > 0 && !wall && past > -5) return;
            m.vx = s * 3;
            m.vz = c * 3;
            if (once.struck > 0 && !wall) {
                rests(60, n);
            } else if (runs-- > 0 && !wall) {
                m.begins(Monster.PAW, 34);
            } else {
                m.begins(Monster.DAZED, wall ? DIZZY : DIZZY * 2 / 3);
            }
        }

        private boolean leaps(Arena w, Random n) {
            if (m.left > 0) {
                m.face(0.14);
                if (--m.left > 0) return true;
                Body b = m.after == null ? null : m.after.body;
                double dx = b == null ? 0 : b.x - m.x, dz = b == null ? 0 : b.z - m.z, l = Math.max(1, Math.sqrt(dx * dx + dz * dz)), far = Math.min(17, l), t = 0.9;
                double up = b == null ? 0 : Math.max(-3, Math.min(2.5, b.y - m.y));
                m.jumps(dx / l * far / t, up / t + Motion.GRAVITY * t / 2, dz / l * far / t);
                return false;
            }
            air++;
            m.go(w);
            if (m.airborne && air < 150) return false;
            m.vx = m.vz = 0;
            stamps(w, m.x, m.z, 3.4, 7.6, 13, m.strike * 1.1);
            rests(80, n);
            return false;
        }
    }

    // ---- a walking machine with something dead at the levers

    static final class Sexton extends Boss {
        static final int AIMS = 46, EACH = 5, ROUNDS = 22, LIFTS = 46, LUNGES = 52, STAMPS = 40, VENTS = 190, STUCK = 120;
        /** So often it fires before it has to let off steam. */
        private static final int HOT = 3;
        /** How much of the way that somebody goes until a round gets there it aims ahead of them. */
        private static final double LEADS = 0.6;
        /** Where its gun ends: to its right, up, and ahead. */
        private static final double GUN_X = -1.12, GUN_Y = 1.86, GUN_Z = 2.35;
        private Blow.Once once = new Blow.Once();
        private int heat;

        Sexton(Monster m) {
            super(m);
        }

        @Override
        void strikes(Arena w, double far, Random n, double luck) {
            if (heat >= HOT) {
                heat = 0;
                m.begins(Monster.VENT, VENTS);
            } else if (w.within(m.x, m.y, m.z, 3.8) > 0 && luck < 0.55) {
                m.begins(Monster.SLAM, ready(STAMPS));
            } else if (m.sees && far < 12 && luck < 0.70) {
                once = new Blow.Once();
                m.begins(Monster.DRILL, LIFTS + LUNGES);
            } else if (m.sees && far < 36) {
                m.begins(Monster.AIM, ready(AIMS));
            } else {
                m.wait = 12;
            }
        }

        @Override
        void moves(Arena w, double far, double dx, double dz, Random n) {
            strides(far, dx, dz, 7, 0.05, m.kind.speed * m.pace * (far > 20 ? 1.4 : 1));
        }

        @Override
        boolean acts(Arena w, Random n) {
            double s = StrictMath.sin(m.yaw), c = StrictMath.cos(m.yaw);
            switch (m.state) {
                case Monster.AIM -> {
                    if (m.after != null) swings(0.05, 0.08, ahead(Bolt.Sort.SLUG.speed, LEADS, 0.5));
                    if (--m.left <= 0) m.begins(Monster.FIRE, EACH * (ROUNDS + 5 * lost));
                }
                case Monster.FIRE -> {
                    // (it swings round to where they are going, but not as fast as somebody runs who is near it)
                    if (m.after != null) swings(0.012, 0.24, ahead(Bolt.Sort.SLUG.speed, LEADS, 0.5));
                    if (m.left % EACH == 0 && m.after != null) fires(w, n, s, c);
                    if (--m.left > 0) return true;
                    heat++;
                    rests(60, n);
                }
                case Monster.SLAM -> {
                    if (--m.left > 0) return true;
                    stamps(w, m.x + s * 0.6, m.z + c * 0.6, 2.8, 6.6, 12, m.strike * 2.4);
                    rests(80, n);
                }
                case Monster.DRILL -> {
                    if (m.left > LUNGES) {
                        if (m.left > LUNGES + 10) m.face(0.10);
                        m.left--;
                        return true;
                    }
                    drills(w, n, s, c);
                    return false;
                }
                case Monster.VENT -> {
                    if (--m.left <= 0) rests(30, n);
                }
                default -> super.acts(w, n);
            }
            return true;
        }

        /** It turns to {@code at}: a share of what is left each tick, and so much at most. */
        private void swings(double most, double share, double[] at) {
            double to = Math.IEEEremainder(StrictMath.atan2(at[0] - m.x, at[2] - m.z) - m.yaw, 2 * Math.PI);
            m.yaw += Math.max(-most, Math.min(most, to * share));
        }

        private void fires(Arena w, Random n, double s, double c) {
            Body b = m.after.body;
            double far = Math.max(3, Math.hypot(b.x - m.x, b.z - m.z)), x = m.x + GUN_X * c + GUN_Z * s, z = m.z + GUN_Z * c - GUN_X * s, y = m.y + GUN_Y;
            // (along the way it faces, and not at them)
            double dx = m.x + s * far - x, dz = m.z + c * far - z;
            double yaw = StrictMath.atan2(dx, dz) + 0.030 * (2 * n.nextDouble() - 1), pitch = StrictMath.atan2(b.y + b.tall() * 0.55 - y, Math.sqrt(dx * dx + dz * dz)) + 0.016 * (2 * n.nextDouble() - 1);
            w.bolt(m, Bolt.Sort.SLUG, x, y, z, yaw, pitch, m.strike * 0.40);
        }

        private void drills(Arena w, Random n, double s, double c) {
            double v = 11 * (1 + 0.06 * lost), x = m.x, z = m.z;
            if (m.after != null && (m.after.body.x - x) * s + (m.after.body.z - z) * c > 1.5) swings(0.014, 0.2, ahead(v, 0, 0));
            m.vx = s * v;
            m.vz = c * v;
            m.go(w);
            w.blow(new Blow(w.now(), m, m.x + s * 1.7, m.y, m.z + c * 1.7, m.yaw, m.strike * 2.8).round(1.6).between(-9, 2.8).once(once));
            w.tramples(m, m.x + s * 1.7, m.z + c * 1.7, 1.6);
            boolean wall = (m.x - x) * s + (m.z - z) * c < HOLDS * v * Motion.TICK && LUNGES - m.left > 4;
            if (--m.left > 0 && !wall) return;
            m.vx = m.vz = 0;
            // (its drill sticks in the wall)
            if (wall) m.begins(Monster.DAZED, STUCK);
            else rests(60, n);
        }
    }
}
