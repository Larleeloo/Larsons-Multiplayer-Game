package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.function.IntFunction;

/**
 * A room on the host and its players in one program, with a pretend line between them: everything comes so late, so unevenly,
 * and now and then not at all. It has a clock of its own, so a minute of play takes a few seconds and always goes the same way.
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

    /** The number of the room among those of a run: what every packet begins with. */
    private static final int VISIT = 7;

    final Arena arena;
    /** Nobody loses any health, however often they are hit. */
    boolean whole = true;
    final Play[] plays;
    final Mind[] minds;
    private final Way[] up, down;
    private final double[] due, pace;
    private double time, hostDue;
    /** Called after each update of a player's, with their place. */
    java.util.function.IntConsumer then = i -> {};

    /** Somebody who is told nothing but the packets of the room they are in. */
    static Run.Guest guest(Arena.Line line) {
        return new Run.Guest() {
            @Override public void send(Wire.Writer packet) { line.send(packet); }
            @Override public void place(Place place) {}
            @Override public void doors(int visit, List<Door> doors, double[] shrine) {}
            @Override public void stash(Stash stash) {}
            @Override public void over(Over over) {}
        };
    }

    /**
     * Room {@code number} of a run (0: the gatehouse), made out of {@code site}; {@code late} seconds one way, up to about three
     * times {@code uneven} more, and {@code loses} of all packets lost.
     */
    Pretend(Site site, int number, int players, double late, double uneven, double loses, IntFunction<Mind> mind) {
        this(Layout.of(site), number, players, late, uneven, loses, mind);
    }

    Pretend(Layout room, int number, int players, double late, double uneven, double loses, IntFunction<Mind> mind) {
        arena = new Arena(VISIT, number, room, -1, false, 5);
        plays = new Play[players];
        minds = new Mind[players];
        up = new Way[players];
        down = new Way[players];
        due = new double[players];
        pace = new double[players];
        Place place = new Place(VISIT, number, room.site, false, room.ground().sum());
        Random n = new Random(3);
        for (int i = 0; i < players; i++) {
            Way u = up[i] = new Way(i * 2 + 1, late, uneven, loses), d = down[i] = new Way(i * 2 + 2, late, uneven, loses);
            plays[i] = new Play(room, place, i, w -> u.put(w.toBytes(), time));
            Hero h = new Hero(i, "Player " + i, new Stash(), guest(w -> d.put(w.toBytes(), time)));
            h.hands.guns[1] = Gun.even(Gun.Kind.SHOTGUN, 0.4);
            h.hands.loaded[1] = h.hands.guns[1].magazine;
            arena.join(h);
            minds[i] = mind.apply(i);
            due[i] = n.nextDouble() / 60;
            pace[i] = 1 + (n.nextDouble() - 0.5) * 2e-4;          // (no two clocks run alike)
        }
    }

    Hero hero(int i) {
        return arena.seat(i).hero;
    }

    /** Everyone gets three guns, no two of them the same three, some of each kind of ammo, and a bag full of things. */
    Pretend arm() {
        Random n = new Random(9);
        for (int i = 0; i < plays.length; i++) {
            Body b = arena.body(i);
            for (int k = 0; k < Hands.GUNS; k++) {
                Gun g = Gun.even(Gun.Kind.values()[(i * 3 + k) % Gun.Kind.values().length], 0.2 + 0.7 * n.nextDouble());
                b.hold(k, Slot.of(g, g.magazine, Ammo.of(n.nextInt(Ammo.KINDS))));
            }
            for (int k = 0; k < Ammo.KINDS; k++) b.ammo[k] = 150 + n.nextInt(300);
            for (int k = 0; k < Hands.SLOTS; k++) b.bag[k] = Slot.of(Item.of((i * 5 + k) % Item.KINDS), 1 + n.nextInt(3));
            arena.seat(i).gunsChanged = arena.now() + Arena.EVERY;
        }
        return this;
    }

    /** What came from player {@code i}'s computer, as a run hands it on. */
    void received(int i, byte[] data) {
        try {
            Wire.Reader r = new Wire.Reader(data);
            if (r.u16() == VISIT) arena.received(i, r);
        } catch (Wire.Malformed ignored) {
            // dropped
        }
    }

    /** A packet of the host's reaches player {@code i}, as {@link Trip} hands it on. */
    void told(int i, byte[] data, double at) {
        if (data.length >= 2 && ((data[0] & 255) << 8 | data[1] & 255) == VISIT) plays[i].received(Arrays.copyOfRange(data, 2, data.length), at);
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
                for (int i = 0; i < plays.length; i++) while (up[i].next() <= t) received(i, up[i].take());
                if (whole) for (int i = 0; i < plays.length; i++) if (arena.seat(i) != null) hero(i).health = Hero.FULL;
                arena.tick();
                hostDue += 1 / 60.0;
                continue;
            }
            Way d = down[who];
            while (d.next() <= t) {
                double at = d.next();
                told(who, d.take(), at);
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

    /**
     * Somebody who runs, jumps, dashes and slides about at random, and shoots at the monster nearest to them, and shoves; and {@link
     * #busy} is one who takes whatever lies there as well, and is at their pockets all the time.
     */
    static final class Wild implements Mind {
        private final Random random;
        private boolean busy;
        private final Keys keys = new Keys();
        private final Trail.Spot spot = new Trail.Spot();
        private double yaw;
        private int left, hold;

        Wild(long seed) {
            random = new Random(seed);
            yaw = random.nextDouble() * 6;
        }

        static Wild busy(long seed) {
            Wild w = new Wild(seed);
            w.busy = true;
            return w;
        }

        @Override
        public Keys want(Play p, double time) {
            if (busy) pockets(p);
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
            if (busy) {
                if (random.nextInt(200) == 0) keys.gun = random.nextInt(Hands.GUNS);
                if (random.nextInt(150) == 0) keys.buttons |= Keys.RELOAD;
                keys.on = p.meant();
                if (keys.on != 0 && random.nextInt(8) == 0) keys.buttons |= random.nextInt(3) == 0 ? Keys.STOW : Keys.USE;
            } else if (random.nextInt(300) == 0) {
                keys.gun = 1 - keys.gun;
            }
            return keys;
        }

        /** Something else is asked of them about once a second: mostly to use something, or for another kind of ammo. */
        private void pockets(Play p) {
            keys.ask = 0;
            if (random.nextInt(50) != 0) return;
            int slot = random.nextInt(Hands.SLOTS), gun = random.nextInt(Hands.GUNS);
            keys.ask = switch (random.nextInt(16)) {
                case 0 -> Keys.DROP_SLOT + slot;
                case 1 -> Keys.STOW_GUN + gun;
                case 2 -> Keys.DROP_GUN + gun;
                case 3, 4, 5, 6 -> Keys.LOAD + random.nextInt(Ammo.KINDS);
                default -> Keys.USE_SLOT + slot;
            };
        }
    }
}
