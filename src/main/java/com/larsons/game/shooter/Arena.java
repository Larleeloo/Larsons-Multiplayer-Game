package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The looter-shooter's world on the host: the players in it, the monsters, what flies, and what each player is told of it
 * all. It runs apart from the arcade's lobby, on a thread of its own ({@link #tick} sixty times a second), so that neither
 * holds up the other; everything else reaches it through {@link #join}, {@link #leave} and {@link #received}, from any
 * thread.
 *
 * <p>Each player's input is played as soon as it is here, and their computer has played it already ({@link Play}); the two
 * agree to the last bit, or the host's word goes. All else a player sees is this world a moment ago, and each input says
 * which moment ({@link Keys#seen}). By that everything is judged: what they shoot at is put back to where they saw it, and
 * what is thrown at them strikes when it reaches them on their own screen. So a slow line costs nobody a hit, and nobody
 * is hit by what they had stepped away from.
 *
 * <p>Thirty times a second each player gets one packet: themselves in full, and of the others what has changed since the
 * last such packet they are known to have; what stands still costs nothing. What must not be missed (a bolt thrown, a hit)
 * is numbered, and said again until they have it.
 */
public final class Arena {

    /** Places for players and for monsters; ticks from one packet to the next; and how long ago what a player saw may be, ticks. */
    public static final int SEATS = 16, MONSTERS = 64, EVERY = 2, REWIND = 40;
    static final int SLOTS = SEATS + MONSTERS;
    /** Inputs a player may have saved up beyond one a tick; inputs that wait at most; ticks without any before they are stood still. */
    static final int BUDGET = 6, WAITING = 24, IDLE = 30;
    /** The most bytes of a packet, and of the news in it. */
    static final int MOST = 1150, MOST_NEWS = 320;
    /** Bolts are told to whoever is no farther from them than this, metres. */
    private static final double TOLD = 140;

    /** What the news in a packet is of: a bolt thrown; one that struck somebody; a shot of yours that hit; you were hit. */
    static final int BOLT = 1, STRUCK = 2, HIT = 3, HURT = 4;

    /** The way to a player's computer. Called on the arena's thread, with a packet that is used again afterwards. */
    public interface Line {
        void send(Wire.Writer packet);
    }

    /** Something a player must hear of. */
    private record News(int number, byte[] says) {}

    /** A strike of a monster's at tick {@code at}. */
    private record Blow(int at, int from, double x, double y, double z, double yaw) {}

    /** A player in it. */
    static final class Seat {
        final int number;
        final Line line;
        final Body body = new Body(), before = new Body();
        final boolean odd;
        final ArrayDeque<Keys> waiting = new ArrayDeque<>();
        /** The newest input that came, and the last played. */
        int newest = -1, played = -1;
        int budget = BUDGET, idle;
        Keys last = new Keys();
        /** The moment of this world they saw last, sixteenths of a tick. */
        int seen;
        /** This world's tick less the number of their input played in it, on the whole. */
        double offset = Double.NaN;
        /** The newest packet they are known to have (0: none), and since when they lack what did not fit into one. */
        int got;
        final int[] owed = new int[SLOTS];
        /** In which packet each was last. */
        final int[] said = new int[SLOTS];
        final ArrayDeque<News> news = new ArrayDeque<>();
        int told;
        /** As the last packets said it, and in which packet that was new. */
        long a;
        int b, changed;
        int shots, hits, downs, hurts;

        Seat(int number, Line line, boolean odd) {
            this.number = number;
            this.line = line;
            this.odd = odd;
        }

        void tell(Wire.Writer w) {
            news.addLast(new News(++told, w.toBytes()));
            while (news.size() > 200) news.pollFirst();
        }
    }

    public final PlainRoom room;
    final Ground ground;
    final Ground.Feel feel = new Ground.Feel();
    private final Pack pack;
    private final Random random;
    private final Seat[] seats = new Seat[SEATS];
    /** When the player in a place, or its emptiness, last changed. */
    private final int[] seatChanged = new int[SEATS];
    private final boolean[] odd = new boolean[SEATS];
    private final List<Monster> monsters = new ArrayList<>();
    private final Trail[] trails = new Trail[MONSTERS];
    private final long[] now = new long[MONSTERS];
    private final int[] changed = new int[MONSTERS];
    private final List<Bolt> bolts = new ArrayList<>();
    private final List<Blow> blows = new ArrayList<>();
    private final ConcurrentLinkedQueue<Runnable> asked = new ConcurrentLinkedQueue<>();
    private final Posts posts = new Posts();
    private final Shot shot = new Shot();
    private final Trail.Spot spot = new Trail.Spot();
    private final double[] way = new double[3];
    private final Wire.Writer packet = new Wire.Writer(1400), words = new Wire.Writer(64);
    private final int[] order = new int[SLOTS];
    private final double[] rank = new double[SLOTS];
    private int tick, thrown, sent;
    private long sentBytes;

    public Arena(PlainRoom room, int monsters, long seed) {
        this.room = room;
        ground = room.ground;
        pack = new Pack(ground);
        random = new Random(seed);
        for (int i = 0; i < Math.min(MONSTERS, monsters); i++) {
            this.monsters.add(new Monster(i));
            trails[i] = new Trail();
        }
    }

    // ---- from any thread

    /** A player takes place {@code number}; what they are told goes along {@code line}. */
    public void join(int number, Line line) {
        asked.add(() -> {
            odd[number] = !odd[number];
            Seat s = new Seat(number, line, odd[number]);
            double[] at = room.starts.get(number % room.starts.size());
            s.body.stand(at[0], at[1], at[2], at[3]);
            s.before.set(s.body);
            s.seen = tick * Trail.TICK;
            seats[number] = s;
        });
    }

    /** The player in place {@code number} is gone. */
    public void leave(int number) {
        asked.add(() -> {
            Seat s = seats[number];
            if (s == null) return;
            seats[number] = null;
            seatChanged[number] = tick;
            for (Monster m : monsters) if (m.after == s) m.after = null;
        });
    }

    /** What the computer of the player in place {@code number} sent. */
    public void received(int number, byte[] data) {
        asked.add(() -> {
            Seat s = seats[number];
            if (s != null) take(s, new Wire.Reader(data));
        });
    }

    // ---- its own thread

    public int tick() {
        tick++;
        Runnable r;
        for (int i = 0; i < 5000 && (r = asked.poll()) != null; i++) {
            try {
                r.run();
            } catch (Wire.Malformed ignored) {
                // a stray or broken packet: dropped
            }
        }
        for (Seat s : seats) if (s != null) play(s);
        for (Monster m : monsters) m.tick(this, random, monsters);
        bolts.removeIf(b -> tick - b.start - b.life > REWIND + 2);
        blows.removeIf(b -> tick - b.at > REWIND + 2);
        if (tick % EVERY == 0) {
            remember();
            for (Seat s : seats) if (s != null) tell(s);
        }
        return tick;
    }

    /** With nobody in it: only who comes and goes. */
    public void idle() {
        for (Runnable r; (r = asked.poll()) != null; ) {
            try {
                r.run();
            } catch (Wire.Malformed ignored) {
                // for somebody who is gone
            }
        }
    }

    private void take(Seat s, Wire.Reader r) {
        int newest = r.i32(), got = r.i32(), heard = r.u16(), n = r.u8();
        if (got - s.got > 0 && got - tick <= 0) s.got = got;
        while (!s.news.isEmpty() && (short) (s.news.peekFirst().number - heard) <= 0) s.news.pollFirst();
        for (int i = n - 1; i >= 0; i--) {
            Keys k = Keys.read(r, newest - i, tick);
            if (k.number - s.newest <= 0) continue;         // had it already
            s.newest = k.number;
            s.waiting.addLast(k);
            while (s.waiting.size() > WAITING) s.waiting.pollFirst();
        }
    }

    private void play(Seat s) {
        s.budget = Math.min(BUDGET + 1, s.budget + 1);
        boolean moved = false;
        while (s.budget > 0 && !s.waiting.isEmpty()) {
            Keys in = s.waiting.pollFirst();
            step(s, in);
            s.played = in.number;
            s.last = in;
            s.budget--;
            moved = true;
        }
        if (moved) {
            s.idle = 0;
            double o = tick - s.played;
            s.offset = Double.isNaN(s.offset) || Math.abs(o - s.offset) > 12 ? o : s.offset + (o - s.offset) * 0.03;
        } else if (++s.idle > IDLE) {
            // nothing heard for a while (their computer is busy, or the line is gone): they stand still
            Keys still = new Keys(s.last);
            still.side = still.ahead = 0;
            still.buttons &= Keys.CROUCH;
            still.seen = tick * Trail.TICK;
            step(s, still);
        }
    }

    /** One tick of a player's, and what it does to the world as they saw it, and that to them. */
    private void step(Seat s, Keys in) {
        // the moment they saw: not before the last one, not to come, and no longer ago than is kept
        int seen = Math.min(tick * Trail.TICK, Math.max(in.seen, Math.max(s.seen, (tick - REWIND) * Trail.TICK)));
        Body b = s.body;
        s.before.set(b);
        int shots = b.shots;
        Motion.step(ground, feel, b, in, posts.round(trails, seen, b));
        double from = s.seen / (double) Trail.TICK, to = seen / (double) Trail.TICK;
        s.seen = seen;
        if (b.shots != shots) fire(s, seen);
        if (b.shove == Hands.SHOVE_EVERY) shove(s, seen);
        for (Bolt o : bolts) {
            // (one that has struck somebody is gone, for the others too: they are told)
            if (!o.meets(s.before, b, from, to)) continue;
            o.over = true;
            hurt(s, o.from, o.number);
            words.reset().u8(STRUCK).i16(o.number).u8(s.number);
            for (Seat e : seats) if (e != null && e != s) e.tell(words);
        }
        for (Blow o : blows) {
            if (o.at <= from || o.at > to || !reaches(o, b)) continue;
            hurt(s, o.from, -1);
        }
    }

    static boolean reaches(double x, double y, double z, double yaw, Body b) {
        double dx = b.x - x, dz = b.z - z, far = Math.sqrt(dx * dx + dz * dz);
        if (far > Monster.REACH || Math.abs(b.y - y) > 1.5) return false;
        return far < 0.4 || dx / far * StrictMath.sin(yaw) + dz / far * StrictMath.cos(yaw) > 0.55;
    }

    private static boolean reaches(Blow o, Body b) {
        return reaches(o.x, o.y, o.z, o.yaw, b);
    }

    private void hurt(Seat s, int by, int bolt) {
        s.hurts++;
        s.tell(words.reset().u8(HURT).u8(by).i16(bolt));
    }

    private void fire(Seat s, int seen) {
        Body b = s.body;
        s.shots++;
        Hands.way(b, way);
        shot.trace(ground, feel, trails, seen, b.x, b.eyes(), b.z, way);
        if (shot.monster < 0) return;
        Monster m = monsters.get(shot.monster);
        // (somebody was faster, and another has come up in its place meanwhile?)
        trails[shot.monster].at(seen, spot);
        if (Monster.other(spot.is, m.is())) return;
        boolean down = m.hurt(Hands.Gun.of(b.gun).harm * (shot.head ? 2 : 1));
        s.hits++;
        if (down) s.downs++;
        s.tell(words.reset().u8(HIT).i16(b.shots).u8(shot.monster).u8((shot.head ? 1 : 0) | (down ? 2 : 0)));
    }

    private void shove(Seat s, int seen) {
        Body b = s.body;
        double fx = StrictMath.sin(b.yaw), fz = StrictMath.cos(b.yaw);
        for (Monster m : monsters) {
            if (!m.there() || !trails[m.slot].at(seen, spot) || Monster.other(spot.is, m.is())) continue;
            double dx = spot.x - b.x, dz = spot.z - b.z, far = Math.sqrt(dx * dx + dz * dz);
            if (far > Hands.SHOVE_REACH + m.kind.wide || Math.abs(spot.y - b.y) > 2) continue;
            if (far < 0.3) {
                dx = fx;
                dz = fz;
            } else {
                dx /= far;
                dz /= far;
                if (dx * fx + dz * fz < 0.3) continue;
            }
            m.shoved(dx, dz);
        }
    }

    // ---- what the monsters ask

    /** The player nearest to {@code m}, or null. */
    Seat nearest(Monster m) {
        Seat best = null;
        double least = 180 * 180;
        for (Seat s : seats) {
            if (s == null) continue;
            double dx = s.body.x - m.x, dy = s.body.y - m.y, dz = s.body.z - m.z, d = dx * dx + dy * dy * 2 + dz * dz;
            if (d < least) {
                least = d;
                best = s;
            }
        }
        return best;
    }

    /** How far the nearest player is from (x, z). */
    double alone(double x, double z) {
        double least = 1e9;
        for (Seat s : seats) if (s != null) least = Math.min(least, Math.hypot(s.body.x - x, s.body.z - z));
        return least;
    }

    /** Whether nothing stands between {@code m}'s head and a player's. */
    boolean clear(Monster m, Body b) {
        double y = m.y + m.kind.tall * 0.85, dx = b.x - m.x, dy = b.y + b.tall() * 0.8 - y, dz = b.z - m.z, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return l < 0.5 || !ground.rays.blocked((float) m.x, (float) y, (float) m.z, (float) (dx / l), (float) (dy / l), (float) (dz / l), (float) (l - 0.3), feel.ray);
    }

    /** How many monsters do {@code what} to {@code s} just now. */
    int busy(Seat s, int what) {
        int n = 0;
        for (Monster m : monsters) if (m.after == s && m.state == what) n++;
        return n;
    }

    /** {@code m} throws a bolt at {@code b}. */
    void bolt(Monster m, Body b) {
        double x = m.x + StrictMath.sin(m.yaw) * (m.kind.wide + 0.1), y = m.y + m.kind.tall * 0.8, z = m.z + StrictMath.cos(m.yaw) * (m.kind.wide + 0.1);
        double dx = b.x - x, dy = b.y + b.tall() * 0.6 - y, dz = b.z - z;
        Bolt o = Bolt.thrown(ground, feel, ++thrown, m.slot, tick, x, y, z, StrictMath.atan2(dx, dz), StrictMath.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        bolts.add(o);
        words.reset().u8(BOLT);
        o.write(words);
        for (Seat s : seats) if (s != null && Math.hypot(s.body.x - x, s.body.z - z) < TOLD) s.tell(words);
    }

    /** {@code m} strikes at what is in front of it. */
    void blow(Monster m) {
        blows.add(new Blow(tick, m.slot, m.x, m.y, m.z, m.yaw));
    }

    // ---- what the players are told

    /** Every other tick: where everything is, as the packets will say it. */
    private void remember() {
        int time = tick * Trail.TICK;
        for (Monster m : monsters) {
            int i = m.slot, is = m.is();
            long p = is == 0 ? 0 : pack.monster(m.x, m.y, m.z, m.yaw, is);
            if (p == now[i]) {
                trails[i].rest(time);
                continue;
            }
            pack.monster(trails[i], time, p == 0 ? now[i] & ~0xFFL : p, Monster.other(is, (int) now[i]));
            now[i] = p;
            changed[i] = tick;
        }
        for (int i = 0; i < SEATS; i++) {
            Seat s = seats[i];
            if (s == null) continue;
            long a = pack.player(s.body);
            int b = Pack.hands(s.body, s.odd);
            // (one who is on the move but of whom nothing has come is not standing still)
            boolean moves = s.body.speed() > 0.01 || !s.body.ground;
            if (a != s.a || b != s.b || moves) s.changed = tick;
            s.a = a;
            s.b = b;
        }
    }

    private void tell(Seat s) {
        Wire.Writer w = packet.reset();
        w.i32(tick).i32(s.played);
        int flags = w.length();
        w.u8(Math.max(0, Math.min(15, s.budget - s.waiting.size())));
        s.body.write(w);
        // the news they lack, oldest first
        int at = w.length(), n = 0;
        w.u8(0).i16(s.news.isEmpty() ? 0 : s.news.peekFirst().number);
        for (News e : s.news) {
            if (w.length() - at + e.says.length > MOST_NEWS || n == 255) break;
            w.bytes(e.says, 0, e.says.length);
            n++;
        }
        w.array()[at] = (byte) n;
        // of the others, what has changed: the nearest first
        int count = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (i == s.number) continue;
            int since;
            double x, z;
            if (i < SEATS) {
                Seat o = seats[i];
                since = o == null ? seatChanged[i] : o.changed;
                x = o == null ? s.body.x : o.body.x;
                z = o == null ? s.body.z : o.body.z;
            } else {
                if (i - SEATS >= monsters.size()) break;
                Monster m = monsters.get(i - SEATS);
                since = changed[i - SEATS];
                x = m.x;
                z = m.z;
            }
            if (Math.max(since, s.owed[i]) <= s.got) continue;
            double d = (x - s.body.x) * (x - s.body.x) + (z - s.body.z) * (z - s.body.z);
            // (longer without word: sooner its turn)
            d /= 1 + (tick - s.said[i]) * 0.1;
            int k = count++;
            while (k > 0 && rank[k - 1] > d) {
                rank[k] = rank[k - 1];
                order[k] = order[k - 1];
                k--;
            }
            rank[k] = d;
            order[k] = i;
        }
        int put = 0, many = w.length();
        w.u8(0);
        for (int k = 0; k < count; k++) {
            int i = order[k];
            if (w.length() + (i < SEATS ? Pack.PLAYER : Pack.MONSTER) > MOST - 10) {
                s.owed[i] = tick;
                order[k] = ~i;
                continue;
            }
            put++;
            s.said[i] = tick;
            w.u8(i);
            if (i >= SEATS) {
                w.i64(now[i - SEATS]);
                continue;
            }
            Seat o = seats[i];
            w.i64(o == null ? 0 : o.a).i32(o == null ? 0 : o.b);
            w.u8(o == null || Double.isNaN(o.offset) ? 0 : (int) Math.max(-127, Math.min(127, Math.rint((o.played + o.offset - tick) * 8))));
        }
        w.array()[many] = (byte) put;
        if (put < count) {
            // what did not fit has not stood still: say so
            w.array()[flags] |= (byte) HELD;
            long low = 0;
            int high = 0;
            for (int k = 0; k < count; k++) {
                if (order[k] >= 0) continue;
                int i = ~order[k];
                if (i < 64) low |= 1L << i;
                else high |= 1 << i - 64;
            }
            w.i64(low).i16(high);
        }
        sent++;
        sentBytes += w.length();
        s.line.send(w);
    }

    /** In a packet's flags: some of what changed is not in it. */
    static final int HELD = 128;

    // ---- for whoever measures it

    /** The body of the player in place {@code number} (null: nobody): the host's word. */
    Body body(int number) {
        return seats[number] == null ? null : seats[number].body;
    }

    Seat seat(int number) {
        return seats[number];
    }

    List<Monster> monsters() {
        return monsters;
    }

    List<Bolt> bolts() {
        return bolts;
    }

    public int now() {
        return tick;
    }

    /** Bytes of the packets sent so far, without what carries them, and how many packets. */
    public long sentBytes() {
        return sentBytes;
    }

    public int sent() {
        return sent;
    }
}
