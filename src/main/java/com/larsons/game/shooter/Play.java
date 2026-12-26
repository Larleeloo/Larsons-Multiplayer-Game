package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * One player's side of a room of the looter-shooter, without the drawing: whoever shows it to them - or plays it for them,
 * a bot - calls {@link #update} once a frame with what they ask for, and then looks at {@link #drawn}, {@link #player},
 * {@link #monster}, {@link #bolts}, {@link #charges}, {@link #loot}, {@link #stat} and {@link #event}. The next room is another one of these
 * ({@link Trip}).
 *
 * <p>The player's own body is played here at once, tick by tick, ahead of the host ({@link Motion}); each packet of the
 * host's says where the same input left them there, and where that differs the host's word is taken, the inputs it has not
 * seen yet are played again on top of it, and what that moves them fades in over a moment. The others are shown as they
 * were a moment ago ({@link Clock}, {@link Trail}), and each input tells the host which moment that was.
 */
public final class Play {

    /** The way to the host. Called on the thread that calls {@link #update}, with a packet that is used again afterwards. */
    public interface Line {
        void send(Wire.Writer packet);
    }

    /** Something that has just happened, to be shown and heard. */
    public sealed interface Event permits Fired, Launched, Burst, Hit, Hurt, Shoved, Used, Gained, Took, Opened, Quarter {}

    /** The player in place {@code who} fired a gun of this kind, loaded with that, from their eyes at (x, y, z). (A rocket has no pellets: {@link Launched}.) */
    public record Fired(int who, Gun.Kind gun, Ammo loads, double x, double y, double z, List<Pellet> pellets) implements Event {}

    /**
     * ... along (dx, dy, dz): it went {@code went} metres and met monster {@code monster} or triangle {@code triangle} (-1: not).
     * What goes through a monster is in the list once for that, and once more for how it goes on.
     */
    public record Pellet(double dx, double dy, double dz, double went, int monster, boolean head, int triangle, double nx, double ny, double nz) {}

    /** A grenade or a rocket of somebody's is on its way ({@link #charges}) ... */
    public record Launched(Charge charge) implements Event {}

    /** ... and goes off, where it is now. */
    public record Burst(Charge charge) implements Event {}

    /**
     * The host's word that something of this player's hit monster {@code monster}: in the head, and for the last time? Did its
     * overshield take some of it ({@code shield}), and is that gone now ({@code broke})? {@code burn}: it was the fire still burning
     * on it. How much it did, and what share of its health is left.
     */
    public record Hit(int monster, boolean head, boolean down, boolean shield, boolean broke, boolean burn, int harm, double left) implements Event {}

    /** This player was hit, by what came from (x, z). */
    public record Hurt(double x, double z) implements Event {}

    /** The player in place {@code who} gave a shove. */
    public record Shoved(int who) implements Event {}

    /** The player in place {@code who} has used a powerup, and it works from now on. */
    public record Used(int who, Item item) implements Event {}

    /** A monster has fallen, and this is this player's share of what it had on it: so much ammo of that kind, and so many coins. */
    public record Gained(Ammo kind, int ammo, int coins) implements Event {}

    /** What lay there is theirs now: a gun ({@code item} is null) or an item, in hand {@code hand} or, where that is -1, in slot {@code slot} of the bag. */
    public record Took(int hand, int slot, Item item) implements Event {}

    /** The player in place {@code who} has opened a box of ammo, and this is what this player gets out of it. */
    public record Opened(int who, Ammo kind, int ammo) implements Event {}

    /** Monster {@code monster}, a boss, has lost {@code which} quarters of its health (1 to 3): that has done everybody good. */
    public record Quarter(int monster, int which) implements Event {}

    /** Inputs kept to be played again (four seconds of them); how many each packet says once more; how many ticks a frame may bring. */
    private static final int KEPT = 256, AGAIN = 3, AT_ONCE = 8;
    /** A correction farther than this is a jump; a nearer one fades to a third in this many seconds. */
    private static final double JUMP = 2.5, FADES = 0.1;

    /** Their place at the table; which room it is, by the host's count; and the room. */
    public final int number;
    public final Place place;
    public final Layout room;
    private final Ground ground;
    private final Ground.Feel feel = new Ground.Feel();
    private final Pack pack;
    private final Line line;
    private final Clock clock = new Clock();
    private final Trail[] players = new Trail[Arena.SEATS], monsters = new Trail[Arena.MONSTERS];
    private final Pack.Stat[] stats = new Pack.Stat[Arena.SEATS];
    private final Loot[] loot = new Loot[Arena.THINGS];
    private final int[] shotsOf = new int[Arena.SEATS], doingOf = new int[Arena.SEATS];
    private final Item[] usingOf = new Item[Arena.SEATS];
    private final Keys[] inputs = new Keys[KEPT];
    private final Body[] after = new Body[KEPT];
    private final Body now = new Body(), before = new Body(), again = new Body(), shown = new Body();
    private final List<Bolt> bolts = new ArrayList<>();
    /** What flies of their own; what flies of the others', or is about to; and where those will have gone off. */
    private final List<Charge> own = new ArrayList<>(), theirs = new ArrayList<>(), ends = new ArrayList<>(), shows = new ArrayList<>();
    private final ArrayDeque<Event> events = new ArrayDeque<>();
    private final Posts posts = new Posts();
    private final Shot shot = new Shot();
    private final Trail.Spot spot = new Trail.Spot();
    private final Wire.Writer packet = new Wire.Writer(256);

    private record Arrived(byte[] data, double at) {}

    private final ConcurrentLinkedQueue<Arrived> arrived = new ConcurrentLinkedQueue<>();

    /** Own ticks since it began, with what of the next one has gone by; the number of the next input. */
    private double time, part;
    private int next;
    private boolean started;
    /** The newest packet of the host's, and its newest piece of news. */
    private int got, heard;
    /** The moment shown at the last tick and at the one before it, sixteenths of a host tick. */
    private int seen, seenBefore;
    private double pace = 1;
    private double offX, offY, offZ;
    private int corrections, differed, packets, hits, downs, hurts;
    private double worst, last;
    private long bytes;
    /** Them with what they carry in hand and in the bag, as the host said last. */
    private final Body carried = new Body();
    /** How far the room is ({@link Arena#phase}), which wave it is, how many monsters are left. */
    private int phase, waves, left;
    /** Quarters of a second until a door takes them along (0: none does), which one, and who waits where, four bits a door. */
    private int going, goingTo = -1, waiting;
    private volatile List<Door> doors = List.of();

    public Play(Layout room, Place place, int number, Line line) {
        this.room = room;
        this.place = place;
        this.number = number;
        this.line = line;
        ground = room.ground();
        pack = new Pack(ground);
        phase = place.number() == 0 ? Arena.GATE : Arena.COMING;
        for (int i = 0; i < players.length; i++) players[i] = new Trail();
        for (int i = 0; i < stats.length; i++) stats[i] = new Pack.Stat();
        for (int i = 0; i < monsters.length; i++) monsters[i] = new Trail();
        for (int i = 0; i < KEPT; i++) after[i] = new Body();
    }

    /**
     * A packet of the host's has come, without the number of the room it is for; {@code at}: seconds by the clock {@link #update}
     * goes by. From any thread.
     */
    public void received(byte[] data, double at) {
        arrived.add(new Arrived(data, at));
    }

    /**
     * One frame: take in what came, play the ticks that are due with {@code want}, and tell the host. {@code clockNow}: seconds by
     * a clock that only goes forward; {@code dt}: since the last frame. Returns how many ticks were played: what was pressed
     * only for a moment is to be asked for until there was one.
     */
    public int update(double dt, double clockNow, Keys want) {
        boolean knew = started;
        for (Arrived a; (a = arrived.poll()) != null; ) {
            try {
                take(new Wire.Reader(a.data), a.at * Motion.RATE);
                packets++;
                bytes += a.data.length;
            } catch (Wire.Malformed ignored) {
                // a stray or broken packet: dropped
            }
        }
        if (!started) {
            // (the host sends to whoever has said something: until it has, say so)
            if ((part += dt * Motion.RATE) >= 6) {
                part = 0;
                send(0);
            }
            return 0;
        }
        // (whoever asks for something is first shown where they stand and which way they look)
        if (!knew) return 0;
        part += dt * Motion.RATE * pace;
        int n = 0;
        while (part >= 1 && n < AT_ONCE) {
            part--;
            tick(want, clockNow * Motion.RATE - part);
            n++;
        }
        if (part > AT_ONCE) part = 0;               // a long hitch: those ticks are let go
        if (n > 0) send(n);
        double k = Math.exp(-dt / FADES);
        offX *= k;
        offY *= k;
        offZ *= k;
        return n;
    }

    private void tick(Keys want, double at) {
        double moment = clock.tick(at);
        seenBefore = seen;
        seen = (int) Math.floor(moment * Trail.TICK);
        Keys in = new Keys(want);
        in.number = next++;
        in.seen = seen;
        in.round();
        before.set(now);
        int shots = now.shots;
        Motion.step(ground, feel, now, in, posts.round(monsters, seen, now));
        int k = Math.floorMod(in.number, KEPT);
        inputs[k] = in;
        after[k].set(now);
        // (in the order in which the host goes about it: {@link Arena})
        for (int i = 0; i < own.size(); i++) {
            Charge c = own.get(i);
            if (!c.step(ground, feel, monsters, seen, shot)) continue;
            own.remove(i--);
            event(new Burst(c));
        }
        if (now.shots != shots) {
            fired(number, now.held(), now.loads(), now.shots, now.x, now.eyes(), now.z, now.yaw, now.pitch, now.aim(), now.has(Item.AUTO_AIM), seen);
            if (now.held().kind.launches()) {
                double[] way = new double[3];
                shot.aim(ground, feel, monsters, seen, now.x, now.eyes(), now.z, now.yaw, now.pitch, now.has(Item.AUTO_AIM));
                shot.way(now.held(), now.shots, 0, now.aim(), way);
                launch(Charge.fired(number, now, way));
            }
        }
        if (now.threw != null) launch(Charge.thrown(number, now, now.threw));
        if (now.used != null) event(new Used(number, now.used));
        if (now.shove == Hands.SHOVE_EVERY) event(new Shoved(number));
        double from = seenBefore / (double) Trail.TICK, to = seen / (double) Trail.TICK;
        for (Bolt b : bolts) {
            if (!b.meets(before, now, from, to)) continue;
            b.over = true;
            event(new Hurt(b.x, b.z));
        }
        bolts.removeIf(b -> b.over || to > b.start + b.life + 2);
        others();
        flying(to);
    }

    private void launch(Charge c) {
        own.add(c);
        event(new Launched(c));
    }

    /** What the others have thrown and fired, up to tick {@code to} of the host's: it flies past the monsters here, and goes off where it did. */
    private void flying(double to) {
        for (Charge c : theirs) {
            if (!c.told && !c.over && to >= c.start) {
                c.told = true;
                event(new Launched(c));
            }
            while (!c.over && to >= c.start + c.age + 1) c.over = c.step(ground, feel, NOBODY, 0, shot);
        }
        for (int i = 0; i < ends.size(); i++) {
            Charge e = ends.get(i);
            if (to < e.start) continue;
            ends.remove(i--);
            theirs.removeIf(c -> c.who == e.who && c.number == e.number);
            event(new Burst(e));
        }
        // (one of which no more is heard: whoever it was of is gone)
        theirs.removeIf(c -> to > c.start + Charge.LONGEST + Motion.RATE);
    }

    private static final Trail[] NOBODY = {};

    /** What the others have done since the last tick: fire, shove, use something. */
    private void others() {
        for (int i = 0; i < players.length; i++) {
            if (i == number || players[i].empty() || !players[i].at(seen, spot) || !Pack.there(spot.is)) {
                shotsOf[i] = -1;
                usingOf[i] = null;
                continue;
            }
            Item using = Pack.using(spot.is);
            // (it works by the time they are done with it, all but)
            if (using == null && usingOf[i] != null && !usingOf[i].grenade()) event(new Used(i, usingOf[i]));
            usingOf[i] = using;
            int shots = Pack.shots(spot.is), doing = Pack.doing(spot.is);
            if (shotsOf[i] >= 0) {
                int n = Math.min(3, shots - shotsOf[i] & 0xFF);
                for (int s = n - 1; s >= 0; s--) {
                    double eye = (doing & Pack.SLIDING) != 0 ? Motion.SLIDE_EYE : (doing & Pack.CROUCHING) != 0 ? Motion.LOW_EYE : Motion.EYE;
                    Gun g = MIDDLING[Math.min(MIDDLING.length - 1, Pack.gun(spot.is))];
                    fired(i, stats[i].gun.kind == g.kind ? stats[i].gun : g, Pack.loads(spot.is), shots - s, spot.x, spot.y + eye, spot.z, spot.yaw, spot.pitch,
                            (doing & Pack.AIMING) != 0 ? 1 : 0, stats[i].has(Item.AUTO_AIM), seen);
                }
                if ((doing & Pack.SHOVING) != 0 && (doingOf[i] & Pack.SHOVING) == 0) event(new Shoved(i));
            }
            shotsOf[i] = shots;
            doingOf[i] = doing;
        }
    }

    /** For a gun of the others' of which no more is known yet than its kind. */
    private static final Gun[] MIDDLING = java.util.Arrays.stream(Gun.Kind.values()).map(k -> Gun.even(k, 0.5)).toArray(Gun[]::new);

    private void fired(int who, Gun g, Ammo loads, int number, double x, double y, double z, double yaw, double pitch, double aim, boolean finds, int seen) {
        List<Pellet> l = new ArrayList<>(g.kind.pellets);
        if (!g.kind.launches()) {
            shot.fire(ground, feel, monsters, seen, g, number, x, y, z, yaw, pitch, aim, finds,
                    (o, way) -> l.add(new Pellet(way[0], way[1], way[2], o.went, o.monster, o.head, o.triangle, o.nx, o.ny, o.nz)));
        }
        event(new Fired(who, g.kind, loads, x, y, z, l));
    }

    private void event(Event e) {
        if (events.size() < 256) events.addLast(e);
    }

    private void send(int fresh) {
        int n = Math.min(next, AGAIN + fresh);
        Wire.Writer w = packet.reset();
        w.i16(place.visit()).i32(next - 1).i32(got).i16(heard).u8(n);
        for (int i = n; i > 0; i--) inputs[Math.floorMod(next - i, KEPT)].write(w);
        line.send(w);
    }

    // ---- what the host says

    private void take(Wire.Reader r, double at) {
        int tick = r.i32(), played = r.i32(), flags = r.u8();
        int is = r.u8(), many = r.u16(), go = r.u8(), to = r.u8() - 1, wait = r.u16();
        Body mine = Body.read(r, carried);
        int n = r.u8(), first = r.u16();
        for (int i = 0; i < n; i++) news(r, (short) (first + i - heard) > 0 ? heard + (short) (first + i - heard) : -1, tick);
        clock.heard(tick, at);
        if (tick - got <= 0) return;                // (overtaken by a later one)
        carried.hands(mine);
        // (what is still in the air when a room is won does nobody any harm)
        if ((is & 15) != phase && (is & 15) == Arena.CLEAR) bolts.clear();
        phase = is & 15;
        waves = is >> 4;
        left = many;
        going = go;
        goingTo = to;
        waiting = wait;
        int time = tick * Trail.TICK;
        n = r.u8();
        Arrays.fill(said, 0);
        for (int i = 0; i < n; i++) {
            int slot = r.u8();
            if (slot >= Arena.SLOTS) throw new Wire.Malformed("place " + slot);
            said[slot >> 6] |= 1L << (slot & 63);
            long a = r.i64();
            if (slot >= Arena.LYING) {
                loot[slot - Arena.LYING] = pack.loot(a, r.i64());
            } else if (slot >= Arena.STATS) {
                Pack.stat(a, r.i64(), r.u16(), r.u8(), stats[slot - Arena.STATS]);
            } else if (slot >= Arena.SEATS) {
                Trail t = monsters[slot - Arena.SEATS];
                pack.monster(t, time, a, r.u16(), t.empty() || Monster.other((int) a, t.lastIs()));
            } else {
                int b = r.i32(), more = r.u8(), late = r.i8();
                Trail t = players[slot];
                boolean anew = t.empty() || Pack.other(b, t.lastIs()) || t.far(pack.fromX((int) (a >>> 48)), pack.fromZ((int) (a >>> 16))) > 5;
                pack.player(t, time + late * Trail.TICK / 8, a, b, more, anew);
            }
        }
        if ((flags & Arena.HELD) != 0) for (int i = 0; i < said.length; i++) said[i] |= r.i64();
        // whatever is not in it has not changed
        for (int i = 0; i < Arena.STATS; i++) {
            if ((said[i >> 6] >>> (i & 63) & 1) != 0) continue;
            (i < Arena.SEATS ? players[i] : monsters[i - Arena.SEATS]).rest(time);
        }
        got = tick;
        int spare = flags & 15;
        pace = spare <= 1 ? 0.98 : spare <= 3 ? 0.995 : 1;
        agree(played, mine);
    }

    private final long[] said = new long[(Arena.SLOTS + 63) / 64];

    /** One piece of news, number {@code k} (-1: known already). */
    private void news(Wire.Reader r, int k, int tick) {
        int what = r.u8();
        switch (what) {
            case Arena.BOLT -> {
                Bolt b = Bolt.read(r, ground, feel, tick);
                if (k >= 0) bolts.add(b);
            }
            case Arena.STRUCK -> {
                int bolt = r.u16();
                r.u8();
                if (k >= 0) for (Bolt b : bolts) if (b.number == bolt) b.over = true;
            }
            case Arena.HIT -> {
                int monster = r.u8(), how = r.u8(), harm = r.u16(), rest = r.u8();
                if (k >= 0) {
                    if ((how & Arena.BURNT) == 0) hits++;
                    if ((how & Monster.ENDED) != 0) downs++;
                    event(new Hit(monster, (how & Arena.HEAD) != 0, (how & Monster.ENDED) != 0, (how & Monster.SHIELD_HIT) != 0, (how & Monster.SHIELD_GONE) != 0,
                            (how & Arena.BURNT) != 0, harm, rest / 255.0));
                }
            }
            case Arena.HURT -> {
                int by = r.u8(), bolt = r.i16();
                r.u8();
                if (k >= 0) {
                    hurts++;
                    // (a bolt is shown to strike as it does; a blow is the host's to tell)
                    if (bolt == -1 && by < monsters.length && monsters[by].at(seen, spot)) event(new Hurt(spot.x, spot.z));
                    if (by == Arena.YOURSELF) event(new Hurt(now.x + StrictMath.sin(now.yaw), now.z + StrictMath.cos(now.yaw)));
                    for (Bolt b : bolts) {
                        if (bolt == -1 || b.number != (bolt & 0xFFFF)) continue;
                        b.over = true;
                        event(new Hurt(b.x, b.z));
                    }
                }
            }
            case Arena.GAIN -> {
                Ammo kind = Ammo.of(r.u8());
                int ammo = r.u16(), coins = r.u16();
                if (k >= 0) event(new Gained(kind, ammo, coins));
            }
            case Arena.TOOK -> {
                int to = r.u8(), item = r.u8();
                boolean bag = to >= Arena.INTO_BAG;
                if (k >= 0) event(new Took(bag ? -1 : to, bag ? to - Arena.INTO_BAG : -1, Item.of(item)));
            }
            case Arena.BOX -> {
                int who = r.u8();
                Ammo kind = Ammo.of(r.u8());
                int ammo = r.u16();
                if (k >= 0) event(new Opened(who, kind, ammo));
            }
            case Arena.QUARTER -> {
                int monster = r.u8(), which = r.u8();
                if (k >= 0) event(new Quarter(monster, which));
            }
            case Arena.LAUNCH -> {
                Charge c = Charge.readStart(r, tick);
                if (k >= 0 && c.who != number) theirs.add(c);
            }
            case Arena.BURST -> {
                Charge c = Charge.readEnd(r, tick);
                if (k >= 0 && c.who != number) ends.add(c);
            }
            default -> throw new Wire.Malformed("news of kind " + what);
        }
        if (k >= 0) heard = k;
    }

    /** The host had played up to input {@code played}, and that left the player at {@code mine}. */
    private void agree(int played, Body mine) {
        if (!started) {
            started = true;
            next = played + 1;
            part = 0;
            now.set(mine);
            before.set(mine);
            return;
        }
        if (played - next >= 0) return;
        int k = Math.floorMod(played, KEPT);
        if (played < 0 || inputs[k] == null || inputs[k].number != played) {
            // nothing of theirs was played yet, or longer ago than is kept: the host's word as it is
            if (played >= 0) put(mine, mine);
            return;
        }
        if (after[k].same(mine)) return;
        differed++;
        after[k].set(mine);
        again.set(mine);
        Body from = new Body(mine);
        for (int i = played + 1; i - next < 0; i++) {
            k = Math.floorMod(i, KEPT);
            from.set(again);
            Motion.step(ground, feel, again, inputs[k], posts.round(monsters, inputs[k].seen, again));
            after[k].set(again);
        }
        put(again, from);
    }

    private void put(Body to, Body from) {
        double dx = now.x - to.x, dy = now.y - to.y, dz = now.z - to.z;
        last = Math.sqrt(dx * dx + dy * dy + dz * dz);
        now.set(to);
        before.set(from);
        if (last > JUMP) {
            offX = offY = offZ = 0;
        } else {
            offX += dx;
            offY += dy;
            offZ += dz;
        }
        if (last > 1e-3) {
            corrections++;
            worst = Math.max(worst, last);
        }
    }

    // ---- to be shown

    /** Whether the host has said where the player is. */
    public boolean started() {
        return started;
    }

    /** The player as of the last tick. */
    public Body now() {
        return now;
    }

    /**
     * The player as they are to be shown now: between the last two ticks, and what is left of a correction. Its eyes ({@link
     * Body#eyes}) are where the camera goes. The same one each time.
     */
    public Body drawn() {
        double a = Math.max(0, Math.min(1, part));
        shown.set(now);
        shown.x = before.x + (now.x - before.x) * a + offX;
        shown.y = before.y + (now.y - before.y) * a + offY;
        shown.z = before.z + (now.z - before.z) * a + offZ;
        shown.high = before.high + (now.high - before.high) * a;
        shown.lift = before.lift + (now.lift - before.lift) * a;
        shown.raised = (int) Math.round(before.raised + (now.raised - before.raised) * a);
        return shown;
    }

    /** The moment of the host's world shown now, sixteenths of a tick. */
    public double moment() {
        return seenBefore + (seen - seenBefore) * Math.max(0, Math.min(1, part));
    }

    /** Another player as shown now. False: there is nobody in place {@code i}. */
    public boolean player(int i, Trail.Spot out) {
        return i != number && players[i].at(moment(), out) && Pack.there(out.is);
    }

    /** A monster as shown now. False: there is none in place {@code i}. */
    public boolean monster(int i, Trail.Spot out) {
        return monsters[i].at(moment(), out) && Monster.kind(out.is) != null;
    }

    /** How the player in place {@code i} is, this one too, by the host's last word. The same one each time. */
    public Pack.Stat stat(int i) {
        return stats[i];
    }

    /** What lies in place {@code i} of {@link Arena#THINGS}; null: nothing. */
    public Loot loot(int i) {
        return loot[i];
    }

    /** How far the room is: {@link Arena#COMING} and so on; which wave of monsters it is, and how many are still to be beaten. */
    public int phase() {
        return phase;
    }

    public int waves() {
        return waves;
    }

    public int left() {
        return left;
    }

    /** The doors there are, or will be ({@link Run#UNPLACED}). */
    public List<Door> doors() {
        return doors;
    }

    void doors(List<Door> doors) {
        this.doors = doors;
    }

    /** Where the shrine stands (null: there is none, or not yet): x, y, z and the way it faces. */
    public double[] shrine() {
        return shrine;
    }

    void shrine(double[] at) {
        shrine = at;
    }

    private volatile double[] shrine;

    /** The door that takes them along when nobody stops it (-1: none), in how many seconds, and how many wait at door {@code i}. */
    public int goingTo() {
        return going == 0 ? -1 : goingTo;
    }

    public double going() {
        return going / 4.0;
    }

    public int waiting(int i) {
        return i < 0 || i > 3 ? 0 : waiting >> 4 * i & 15;
    }

    /**
     * What {@link Keys#USE} would do just now, to be put into {@link Keys#on}: help up whom, or take what; 0: nothing. ({@link
     * Arena#FRIEND}, {@link Arena#LOOT}.)
     */
    public int meant() {
        if (!stands()) return 0;
        double least = Arena.HELP_REACH;
        int on = 0;
        for (int i = 0; i < players.length; i++) {
            if (i == number || stats[i].state != Arena.DOWN || !stats[i].there || !player(i, spot)) continue;
            double d = Math.sqrt((spot.x - now.x) * (spot.x - now.x) + (spot.y - now.y) * (spot.y - now.y) + (spot.z - now.z) * (spot.z - now.z));
            if (d >= least) continue;
            least = d;
            on = Arena.FRIEND + i;
        }
        if (on != 0) return on;
        least = 1e9;
        for (int i = 0; i < loot.length; i++) {
            double d = loot[i] == null ? -1 : loot[i].meant(now);
            if (d < 0 || d >= least) continue;
            least = d;
            on = Arena.LOOT + i;
        }
        return on;
    }

    /** Whether they are on their feet. */
    public boolean stands() {
        return started && !now.down && (!stats[number].there || stats[number].state == Arena.UP);
    }

    /** What is in the air; where each is: {@link Bolt#x} at {@link #moment} / {@link Trail#TICK}. */
    public List<Bolt> bolts() {
        return bolts;
    }

    /** What is in the air of what players have thrown and fired; where each is: {@link #place}. */
    public List<Charge> charges() {
        shows.clear();
        shows.addAll(own);
        for (Charge c : theirs) if (!c.over && moment() >= c.start * Trail.TICK) shows.add(c);
        return shows;
    }

    /** Where {@code c} is to be shown now, into {@code out}. */
    public void place(Charge c, double[] out) {
        double a = Math.max(0, Math.min(1, c.who == number ? part : moment() / Trail.TICK - c.start - c.age + 1));
        out[0] = c.wasX + (c.x - c.wasX) * a;
        out[1] = c.wasY + (c.y - c.wasY) * a;
        out[2] = c.wasZ + (c.z - c.wasZ) * a;
    }

    /** What has happened since this was asked last, oldest first; null: nothing more. */
    public Event event() {
        return events.pollFirst();
    }

    // ---- how it goes

    /** How often the host's word differed from what was shown, by how much at most, and the last time, metres. */
    public int corrections() {
        return corrections;
    }

    /** ... and how often it differed in anything at all: what is in their hands and pockets as well, whatever they have picked up. */
    int differed() {
        return differed;
    }

    public double worst() {
        return worst;
    }

    public double lastCorrection() {
        return last;
    }

    public int packets() {
        return packets;
    }

    public long bytes() {
        return bytes;
    }

    public int hits() {
        return hits;
    }

    public int downs() {
        return downs;
    }

    public int hurts() {
        return hurts;
    }

    public Clock clock() {
        return clock;
    }

    /** How long ago what is shown of the others was, by the newest packet, ticks. */
    public double behind() {
        return got - moment() / Trail.TICK;
    }

    /** The number of the last input, and where it left the player (null: longer ago than is kept). */
    int last() {
        return next - 1;
    }

    Body after(int input) {
        int k = Math.floorMod(input, KEPT);
        return inputs[k] == null || inputs[k].number != input ? null : after[k];
    }

    Trail[] monsters() {
        return monsters;
    }

    Trail[] players() {
        return players;
    }

    int seen() {
        return seen;
    }
}
