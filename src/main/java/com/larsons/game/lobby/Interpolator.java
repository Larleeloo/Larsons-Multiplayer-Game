package com.larsons.game.lobby;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The other players, drawn a moment in the past so they move smoothly.
 *
 * <p>Snapshots arrive at uneven moments (the network's jitter) and now and
 * then not at all (UDP). So the others are drawn at a host tick a little
 * behind the newest snapshot, between the two snapshots around it. How far
 * behind is measured as it goes: one snapshot interval plus twice the
 * jitter seen, which is about 30 ms on a good line at 60 snapshots a second
 * - as close to now as can be shown without stutter. The clock that drawing
 * follows runs a few percent fast or slow to hold that distance, so it never
 * jumps unless the line was gone for a while.
 */
public final class Interpolator {

    private static final double TICK_NANOS = 1e9 / Move.TICK_RATE;
    /** Ticks past the newest snapshot a player is carried on at their speed before they are held. */
    static final double EXTRAPOLATE = 6;
    /** A player who moves farther than this between snapshots was put there (a respawn), not moved. */
    static final double TELEPORT = 3;

    private record Frame(int tick, Map<Integer, PlayerState> players) {}

    private final ArrayDeque<Frame> frames = new ArrayDeque<>();
    private final Map<Integer, PlayerState> out = new HashMap<>();
    private double renderTick = Double.NaN;
    private double rate = 1;
    private double interval = 1, jitter = 0.25, lagError;
    private long lastArrival;
    private int lastTick;

    /** A snapshot of the others at host tick {@code tick}, which arrived at {@code arrived} (nanoTime). */
    public void add(int tick, Map<Integer, PlayerState> players, long arrived) {
        Frame newest = frames.peekLast();
        if (newest != null && tick - newest.tick <= 0) return;     // older than what is here
        if (lastArrival != 0) {
            int dTick = tick - lastTick;
            if (dTick > 0 && dTick < 30) {
                interval = interval * 0.9 + Math.min(dTick, 6) * 0.1;
                double late = Math.abs((arrived - lastArrival) - dTick * TICK_NANOS) / TICK_NANOS;
                // jitter rises at once and settles slowly
                jitter = late > jitter ? jitter * 0.6 + late * 0.4 : jitter * 0.98 + late * 0.02;
                jitter = Math.min(jitter, 12);
            }
        }
        lastArrival = arrived;
        lastTick = tick;
        frames.addLast(new Frame(tick, players));

        double target = target();
        if (Double.isNaN(renderTick) || Math.abs(tick - renderTick - target) > 30) {
            renderTick = tick - target;
            lagError = 0;
        } else {
            lagError = lagError * 0.9 + (tick - renderTick - target) * 0.1;
        }
        // behind by more than aimed for: run a little fast to catch up (and slow when ahead)
        rate = 1 + Math.max(-0.08, Math.min(0.08, lagError * 0.04));
        while (frames.size() > 2 && frames.peekFirst().tick < renderTick - 30) frames.pollFirst();
        while (frames.size() > 120) frames.pollFirst();
    }

    /** Ticks behind the newest snapshot the others are drawn, as aimed for now. */
    public double target() {
        return interval + 2 * jitter + 0.75;
    }

    /** Move the drawing clock on by {@code dt} seconds. */
    public void advance(double dt) {
        if (!Double.isNaN(renderTick)) renderTick += dt * Move.TICK_RATE * rate;
    }

    /** The others as they are to be drawn now (the same map each time, refilled). */
    public Map<Integer, PlayerState> sample() {
        out.keySet().removeIf(id -> !present(id));
        if (frames.isEmpty() || Double.isNaN(renderTick)) return out;
        Frame a = null, b = null;
        for (Frame f : frames) {
            if (f.tick <= renderTick) a = f;
            else {
                b = f;
                break;
            }
        }
        if (a == null) {            // before everything kept: the oldest
            for (var e : b.players.entrySet()) out.computeIfAbsent(e.getKey(), k -> new PlayerState()).copyFrom(e.getValue());
            return out;
        }
        if (b == null) {            // past the newest: carry them on a little at their speed
            double ahead = Math.min(EXTRAPOLATE, renderTick - a.tick) * Move.TICK;
            for (var e : a.players.entrySet()) {
                PlayerState s = out.computeIfAbsent(e.getKey(), k -> new PlayerState()).copyFrom(e.getValue());
                s.x += s.vx * ahead;
                s.z += s.vz * ahead;
                if (!s.onGround) s.y = Math.max(0, s.y + s.vy * ahead - 0.5 * Move.GRAVITY * ahead * ahead);
            }
            return out;
        }
        double t = (renderTick - a.tick) / (b.tick - a.tick);
        for (var e : b.players.entrySet()) {
            PlayerState to = e.getValue(), from = a.players.get(e.getKey());
            PlayerState s = out.computeIfAbsent(e.getKey(), k -> new PlayerState());
            if (from == null || from.distance(to) > TELEPORT) {
                s.copyFrom(from == null || t >= 0.5 ? to : from);
            } else {
                lerp(from, to, t, s);
            }
        }
        for (var e : a.players.entrySet()) {
            if (!b.players.containsKey(e.getKey())) {
                out.computeIfAbsent(e.getKey(), k -> new PlayerState()).copyFrom(e.getValue());
            }
        }
        return out;
    }

    private boolean present(int id) {
        for (Iterator<Frame> it = frames.descendingIterator(); it.hasNext(); ) {
            if (it.next().players.containsKey(id)) return true;
        }
        return false;
    }

    /** {@code a} to {@code b} by {@code t}: positions and speeds straight, the look the short way round. */
    static void lerp(PlayerState a, PlayerState b, double t, PlayerState into) {
        into.copyFrom(t < 0.5 ? a : b);
        into.x = a.x + (b.x - a.x) * t;
        into.y = a.y + (b.y - a.y) * t;
        into.z = a.z + (b.z - a.z) * t;
        into.vx = a.vx + (b.vx - a.vx) * t;
        into.vy = a.vy + (b.vy - a.vy) * t;
        into.vz = a.vz + (b.vz - a.vz) * t;
        double dy = Math.IEEEremainder(b.yaw - a.yaw, 2 * Math.PI);
        into.yaw = (float) (a.yaw + dy * t);
        into.pitch = (float) (a.pitch + (b.pitch - a.pitch) * t);
        into.emoteLeft = a.emoteLeft + (b.emoteLeft - a.emoteLeft) * t;
    }

    /** Forget player {@code id} (they left). */
    public void forget(int id) {
        for (Frame f : frames) f.players.remove(id);
        out.remove(id);
    }

    /** The host tick the others are drawn at. */
    public double renderTick() {
        return renderTick;
    }

    /** How far behind the newest snapshot that is, in milliseconds. */
    public double delayMs() {
        Frame newest = frames.peekLast();
        return newest == null || Double.isNaN(renderTick) ? 0 : (newest.tick - renderTick) * 1000.0 / Move.TICK_RATE;
    }

    /** The jitter seen in when snapshots arrive, milliseconds. */
    public double jitterMs() {
        return jitter * 1000.0 / Move.TICK_RATE;
    }
}
