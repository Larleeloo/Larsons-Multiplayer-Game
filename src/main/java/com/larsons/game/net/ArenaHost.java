package com.larsons.game.net;

import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.PlainRoom;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;

/**
 * The looter-shooter on the host while its switch is on: its world ({@link Arena}) on a thread of its own, so that the
 * lobby and it do not hold each other up, and which of the lobby's players is in which of its places.
 */
final class ArenaHost {

    /** The monsters that keep the players company; the size of the room, metres; and the number it is made out of. */
    static final int MONSTERS = 60, SIZE = PlainRoom.LARGEST, SEED = 1;

    /** A player's place, and the secret their packets carry. */
    record Seat(int place, int token) {}

    final PlainRoom room;
    private final Arena arena;
    private final Thread thread;
    private final Map<Integer, Seat> seats = new ConcurrentHashMap<>();
    /** Whose each place is (0: nobody's). The lobby's thread alone changes it. */
    private final int[] in = new int[Arena.SEATS];
    private volatile boolean running = true;
    private volatile double tickMs, worstMs;

    ArenaHost(PlainRoom room) {
        this.room = room;
        arena = new Arena(room, MONSTERS, System.nanoTime());
        thread = new Thread(this::run, "arena");
        thread.setDaemon(true);
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }

    /** Player {@code id} comes in. False: it is full. */
    boolean join(int id, int token, Arena.Line line) {
        if (seats.containsKey(id)) return true;
        for (int i = 0; i < in.length; i++) {
            if (in[i] != 0) continue;
            in[i] = id;
            seats.put(id, new Seat(i, token));
            arena.join(i, line);
            return true;
        }
        return false;
    }

    void leave(int id) {
        Seat s = seats.remove(id);
        if (s == null) return;
        in[s.place] = 0;
        arena.leave(s.place);
    }

    boolean has(int id) {
        return seats.containsKey(id);
    }

    /** What player {@code id}'s computer sent; from any thread. {@code token}: the secret that came with it. */
    boolean received(int id, int token, byte[] data) {
        Seat s = seats.get(id);
        if (s == null || s.token != token) return false;
        arena.received(s.place, data);
        return true;
    }

    int[] in() {
        return in.clone();
    }

    int count() {
        return seats.size();
    }

    void close() {
        running = false;
        LockSupport.unpark(thread);
    }

    double tickMs() {
        return tickMs;
    }

    double worstMs() {
        return worstMs;
    }

    private void run() {
        long period = 1_000_000_000L / com.larsons.game.shooter.Motion.RATE, next = System.nanoTime();
        double nap = 1.2e6;
        while (running) {
            if (seats.isEmpty()) {
                // nobody in it: it waits as it is
                LockSupport.parkNanos(50_000_000L);
                next = System.nanoTime();
                arena.idle();
                continue;
            }
            long t0 = System.nanoTime();
            try {
                arena.tick();
            } catch (RuntimeException e) {
                // (one bad tick is not the end of it)
                System.err.println("[shooter] a tick went wrong: " + e);
                e.printStackTrace();
            }
            long t1 = System.nanoTime();
            double ms = (t1 - t0) / 1e6;
            tickMs = tickMs * 0.95 + ms * 0.05;
            worstMs = Math.max(worstMs * 0.999, ms);
            next += period;
            if (t1 - next > period * 4) next = t1;          // far behind (the computer slept): start over
            // sleep while a sleep surely ends in time, then wait awake for the tick
            for (long left; (left = next - System.nanoTime()) > 0; ) {
                if (left > nap * 1.5 + 300_000) {
                    long s0 = System.nanoTime();
                    LockSupport.parkNanos(1_000_000);
                    nap = nap * 0.9 + (System.nanoTime() - s0) * 0.1;
                } else {
                    Thread.onSpinWait();
                }
            }
        }
    }
}
