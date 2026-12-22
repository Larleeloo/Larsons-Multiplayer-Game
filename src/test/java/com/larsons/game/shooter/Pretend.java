package com.larsons.game.shooter;

import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * The host and its players in one program, with a pretend line between them: everything comes so late, so unevenly, and
 * now and then not at all. It has a clock of its own, so a minute of play takes a few seconds and always goes the same way.
 */
final class Pretend {

    /** One way of a line. */
    private static final class Way {
        private final PriorityQueue<double[]> due = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        private final Map<Integer, byte[]> data = new HashMap<>();
        private final Random random;
        private final double late, uneven, loses;
        private int count;
        long bytes;

        Way(long seed, double late, double uneven, double loses) {
            random = new Random(seed);
            this.late = late;
            this.uneven = uneven;
            this.loses = loses;
        }

        void put(byte[] b, double now) {
            bytes += b.length;
            if (random.nextDouble() < loses) return;
            due.add(new double[]{now + late + Math.abs(random.nextGaussian()) * uneven, count});
            data.put(count++, b);
        }

        /** When the next thing comes out of it. */
        double next() {
            return due.isEmpty() ? Double.MAX_VALUE : due.peek()[0];
        }

        byte[] take() {
            return data.remove((int) due.poll()[1]);
        }
    }

    /** What a player asks for next. */
    interface Mind {
        Keys want(Play p, double time);
    }

    final Arena arena;
    final Play[] plays;
    final Mind[] minds;
    private final Way[] up, down;
    private final double[] due, pace;
    private double time, hostDue;
    /** Called after each update of a player's, with their place. */
    java.util.function.IntConsumer then = i -> {};

    /** {@code late} seconds one way, up to about three times {@code uneven} more, and {@code loses} of all packets lost. */
    Pretend(PlainRoom room, int players, int monsters, double late, double uneven, double loses, java.util.function.IntFunction<Mind> mind) {
        arena = new Arena(room, monsters, 5);
        plays = new Play[players];
        minds = new Mind[players];
        up = new Way[players];
        down = new Way[players];
        due = new double[players];
        pace = new double[players];
        Random n = new Random(3);
        for (int i = 0; i < players; i++) {
            Way u = up[i] = new Way(i * 2 + 1, late, uneven, loses), d = down[i] = new Way(i * 2 + 2, late, uneven, loses);
            plays[i] = new Play(room, i, w -> u.put(w.toBytes(), time));
            arena.join(i, w -> d.put(w.toBytes(), time));
            minds[i] = mind.apply(i);
            due[i] = n.nextDouble() / 60;
            pace[i] = 1 + (n.nextDouble() - 0.5) * 2e-4;          // (no two clocks run alike)
        }
    }

    /** So many seconds more. */
    Pretend run(double seconds) {
        double end = time + seconds;
        while (true) {
            double t = hostDue;
            int who = -1;
            for (int i = 0; i < plays.length; i++) {
                if (due[i] < t) {
                    t = due[i];
                    who = i;
                }
            }
            if (t >= end) break;
            time = t;
            if (who < 0) {
                for (int i = 0; i < plays.length; i++) while (up[i].next() <= t) arena.received(i, up[i].take());
                arena.tick();
                hostDue += 1 / 60.0;
                continue;
            }
            Way d = down[who];
            while (d.next() <= t) {
                double at = d.next();
                plays[who].received(d.take(), at);
            }
            double dt = 1 / 60.0 / pace[who];
            plays[who].update(dt * 1.0000001, t, minds[who].want(plays[who], t));
            due[who] += dt;
            then.accept(who);
        }
        time = end;
        return this;
    }

    double time() {
        return time;
    }

    /** Kilobits a second to one player, the lines' own headers (28 bytes a packet) with them. */
    double kilobits() {
        long sum = 0;
        for (Way d : down) sum += d.bytes;
        return (sum + arena.sent() * 28.0) * 8 / 1000 / time / plays.length;
    }

    /** Somebody who runs, jumps, dashes and slides about at random, and shoots at the monster nearest to them, and shoves. */
    static final class Wild implements Mind {
        private final Random random;
        private final Keys keys = new Keys();
        private final Trail.Spot spot = new Trail.Spot();
        private double yaw;
        private int left, hold;

        Wild(long seed) {
            random = new Random(seed);
            yaw = random.nextDouble() * 6;
        }

        @Override
        public Keys want(Play p, double time) {
            if (--left <= 0) {
                left = 10 + random.nextInt(80);
                keys.ahead = random.nextInt(5) == 0 ? -1 : random.nextInt(6) == 0 ? 0 : 1;
                keys.side = random.nextInt(3) - 1;
                hold = random.nextInt(2) == 0 ? Keys.SPRINT : 0;
                yaw += (random.nextDouble() - 0.5) * 2;
            }
            int buttons = hold;
            if (random.nextInt(40) == 0) buttons |= Keys.JUMP;
            if (random.nextInt(60) == 0 || keys.has(Keys.CROUCH) && random.nextInt(20) != 0) buttons |= Keys.CROUCH;
            if (random.nextInt(100) == 0) buttons |= Keys.SHOVE;
            Body b = p.now();
            double least = 30 * 30;
            keys.pitch = 0;
            boolean aims = false;
            for (int i = 0; i < Arena.MONSTERS; i++) {
                if (!p.monster(i, spot) || Monster.state(spot.is) == Monster.DOWN) continue;
                double dx = spot.x - b.x, dy = spot.y + Monster.kind(spot.is).tall * 0.6 - b.eyes(), dz = spot.z - b.z, d = dx * dx + dz * dz;
                if (d >= least) continue;
                least = d;
                aims = true;
                yaw = Math.atan2(dx, dz);
                keys.pitch = (float) Math.atan2(dy, Math.sqrt(d));
            }
            if (aims && random.nextInt(4) != 0) buttons = (buttons | Keys.FIRE | Keys.AIM) & ~Keys.SPRINT;
            keys.yaw = (float) yaw;
            keys.buttons = buttons;
            if (random.nextInt(600) == 0) keys.gun = 1 - keys.gun;
            return keys;
        }
    }
}
