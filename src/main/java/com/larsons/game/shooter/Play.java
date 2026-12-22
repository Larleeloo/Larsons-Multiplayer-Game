package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * One player's side of the looter-shooter, without the drawing: whoever shows it to them - or plays it for them, a bot -
 * calls {@link #update} once a frame with what they ask for, and then looks at {@link #drawn}, {@link #player}, {@link
 * #monster}, {@link #bolts} and {@link #events}.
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
    public sealed interface Event permits Fired, Hit, Hurt, Shoved {}

    /**
     * The player in place {@code who} fired gun {@code gun} from their eyes at (x, y, z) along (dx, dy, dz): it went {@code
     * went} metres and met monster {@code monster} or triangle {@code triangle} (-1: not).
     */
    public record Fired(int who, int gun, double x, double y, double z, double dx, double dy, double dz, double went, int monster, boolean head,
                        int triangle, double nx, double ny, double nz) implements Event {}

    /** The host's word that a shot of this player's hit monster {@code monster}: in the head, and for the last time? */
    public record Hit(int monster, boolean head, boolean down) implements Event {}

    /** This player was hit, by what came from (x, z). */
    public record Hurt(double x, double z) implements Event {}

    /** The player in place {@code who} gave a shove. */
    public record Shoved(int who) implements Event {}

    /** Inputs kept to be played again (four seconds of them); how many each packet says once more; how many ticks a frame may bring. */
    private static final int KEPT = 256, AGAIN = 3, AT_ONCE = 8;
    /** A correction farther than this is a jump; a nearer one fades to a third in this many seconds. */
    private static final double JUMP = 2.5, FADES = 0.1;

    public final int number;
    public final PlainRoom room;
    private final Ground ground;
    private final Ground.Feel feel = new Ground.Feel();
    private final Pack pack;
    private final Line line;
    private final Clock clock = new Clock();
    private final Trail[] players = new Trail[Arena.SEATS], monsters = new Trail[Arena.MONSTERS];
    private final int[] shotsOf = new int[Arena.SEATS], doingOf = new int[Arena.SEATS];
    private final Keys[] inputs = new Keys[KEPT];
    private final Body[] after = new Body[KEPT];
    private final Body now = new Body(), before = new Body(), again = new Body(), shown = new Body();
    private final List<Bolt> bolts = new ArrayList<>();
    private final ArrayDeque<Event> events = new ArrayDeque<>();
    private final Posts posts = new Posts();
    private final Shot shot = new Shot();
    private final Trail.Spot spot = new Trail.Spot();
    private final double[] way = new double[3];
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
    private int corrections, packets, hits, downs, hurts;
    private double worst, last;
    private long bytes;

    public Play(PlainRoom room, int number, Line line) {
        this.room = room;
        this.number = number;
        this.line = line;
        ground = room.ground;
        pack = new Pack(ground);
        for (int i = 0; i < players.length; i++) players[i] = new Trail();
        for (int i = 0; i < monsters.length; i++) monsters[i] = new Trail();
        for (int i = 0; i < KEPT; i++) after[i] = new Body();
    }

    /** A packet of the host's has come, {@code at} seconds by the clock {@link #update} goes by. From any thread. */
    public void received(byte[] data, double at) {
        arrived.add(new Arrived(data, at));
    }

    /**
     * One frame: take in what came, play the ticks that are due with {@code want}, and tell the host. {@code clockNow}: seconds by
     * a clock that only goes forward; {@code dt}: since the last frame. Returns how many ticks were played: what was pressed
     * only for a moment is to be asked for until there was one.
     */
    public int update(double dt, double clockNow, Keys want) {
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
        if (now.shots != shots) fired(number, now.gun, now.x, now.eyes(), now.z, now, seen);
        if (now.shove == Hands.SHOVE_EVERY) event(new Shoved(number));
        double from = seenBefore / (double) Trail.TICK, to = seen / (double) Trail.TICK;
        for (Bolt b : bolts) {
            if (!b.meets(before, now, from, to)) continue;
            b.over = true;
            event(new Hurt(b.x, b.z));
        }
        bolts.removeIf(b -> b.over || to > b.start + b.life + 2);
        others();
    }

    private final Body theirs = new Body();

    /** What the others have done since the last tick: fire, shove. */
    private void others() {
        for (int i = 0; i < players.length; i++) {
            if (i == number || players[i].empty() || !players[i].at(seen, spot) || !Pack.there(spot.is)) {
                shotsOf[i] = -1;
                continue;
            }
            int shots = Pack.shots(spot.is), doing = Pack.doing(spot.is);
            if (shotsOf[i] >= 0) {
                int n = Math.min(3, shots - shotsOf[i] & 0xFF);
                for (int s = n - 1; s >= 0; s--) {
                    theirs.yaw = (float) spot.yaw;
                    theirs.pitch = (float) spot.pitch;
                    theirs.gun = Pack.gun(spot.is);
                    theirs.raised = (doing & Pack.AIMING) != 0 ? 255 : 0;
                    theirs.shots = shots - s;
                    double eye = (doing & Pack.SLIDING) != 0 ? Motion.SLIDE_EYE : (doing & Pack.CROUCHING) != 0 ? Motion.LOW_EYE : Motion.EYE;
                    fired(i, theirs.gun, spot.x, spot.y + eye, spot.z, theirs, seen);
                }
                if ((doing & Pack.SHOVING) != 0 && (doingOf[i] & Pack.SHOVING) == 0) event(new Shoved(i));
            }
            shotsOf[i] = shots;
            doingOf[i] = doing;
        }
    }

    private void fired(int who, int gun, double x, double y, double z, Body b, int seen) {
        Hands.way(b, way);
        shot.trace(ground, feel, monsters, seen, x, y, z, way);
        event(new Fired(who, gun, x, y, z, way[0], way[1], way[2], shot.went, shot.monster, shot.head, shot.triangle, shot.nx, shot.ny, shot.nz));
    }

    private void event(Event e) {
        if (events.size() < 256) events.addLast(e);
    }

    private void send(int fresh) {
        int n = Math.min(next, AGAIN + fresh);
        Wire.Writer w = packet.reset();
        w.i32(next - 1).i32(got).i16(heard).u8(n);
        for (int i = n; i > 0; i--) inputs[Math.floorMod(next - i, KEPT)].write(w);
        line.send(w);
    }

    // ---- what the host says

    private void take(Wire.Reader r, double at) {
        int tick = r.i32(), played = r.i32(), flags = r.u8();
        Body mine = Body.read(r);
        int n = r.u8(), first = r.u16();
        for (int i = 0; i < n; i++) news(r, (short) (first + i - heard) > 0 ? heard + (short) (first + i - heard) : -1, tick);
        clock.heard(tick, at);
        if (tick - got <= 0) return;                // (overtaken by a later one)
        int time = tick * Trail.TICK;
        n = r.u8();
        long low = 0;
        int high = 0;
        for (int i = 0; i < n; i++) {
            int slot = r.u8();
            if (slot >= Arena.SLOTS) throw new Wire.Malformed("place " + slot);
            if (slot < 64) low |= 1L << slot;
            else high |= 1 << slot - 64;
            long a = r.i64();
            if (slot >= Arena.SEATS) {
                Trail t = monsters[slot - Arena.SEATS];
                pack.monster(t, time, a, t.empty() || Monster.other((int) a, t.lastIs()));
                continue;
            }
            int b = r.i32(), late = r.i8();
            Trail t = players[slot];
            boolean anew = t.empty() || Pack.other(b, t.lastIs()) || t.far(pack.fromX((int) (a >>> 48)), pack.fromZ((int) (a >>> 16))) > 5;
            pack.player(t, time + late * Trail.TICK / 8, a, b, anew);
        }
        if ((flags & Arena.HELD) != 0) {
            low |= r.i64();
            high |= r.u16();
        }
        // whatever is not in it has not changed
        for (int i = 0; i < Arena.SLOTS; i++) {
            if ((i < 64 ? low >>> i & 1 : high >>> i - 64 & 1) != 0) continue;
            (i < Arena.SEATS ? players[i] : monsters[i - Arena.SEATS]).rest(time);
        }
        got = tick;
        int spare = flags & 15;
        pace = spare <= 1 ? 0.98 : spare <= 3 ? 0.995 : 1;
        agree(played, mine);
    }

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
                r.u16();
                int monster = r.u8(), how = r.u8();
                if (k >= 0) {
                    hits++;
                    if ((how & 2) != 0) downs++;
                    event(new Hit(monster, (how & 1) != 0, (how & 2) != 0));
                }
            }
            case Arena.HURT -> {
                int by = r.u8(), bolt = r.i16();
                if (k >= 0) {
                    hurts++;
                    // (a bolt is shown to strike as it does; a blow is the host's to tell)
                    if (bolt == -1 && by < monsters.length && monsters[by].at(seen, spot)) event(new Hurt(spot.x, spot.z));
                    for (Bolt b : bolts) {
                        if (bolt == -1 || b.number != (bolt & 0xFFFF)) continue;
                        b.over = true;
                        event(new Hurt(b.x, b.z));
                    }
                }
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

    /** What is in the air; where each is: {@link Bolt#x} at {@link #moment} / {@link Trail#TICK}. */
    public List<Bolt> bolts() {
        return bolts;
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
