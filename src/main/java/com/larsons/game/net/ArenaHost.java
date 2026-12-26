package com.larsons.game.net;

import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Site;
import com.larsons.game.shooter.Stash;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.locks.LockSupport;

/**
 * The looter-shooter on the host: its party and their run ({@link Run}) on a thread of its own, so that the lobby and it do
 * not hold each other up, and which of the lobby's players is in which of its places.
 */
final class ArenaHost {

    /** A player's place, and the secret their packets carry. */
    record Seat(int place, int token) {}

    private final Run run;
    private final Thread thread;
    /** Builds the rooms behind the next doors while the party is busy in this one: all of it on two threads that wait for everything else. */
    private final ForkJoinPool maker = new ForkJoinPool(2, p -> {
        ForkJoinWorkerThread t = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(p);
        t.setName("arena-rooms");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    }, null, true);
    private final Map<Integer, Seat> seats = new ConcurrentHashMap<>();
    /** Whose each place is (0: nobody's). The lobby's thread alone changes it. */
    private final int[] in = new int[Arena.SEATS];
    private volatile boolean running = true;
    private volatile double tickMs, worstMs;

    /**
     * {@code gatehouse}: where the parties meet, built already. {@code only}: what every door leads to (null: as it comes).
     * {@code party}: hears of every run, on this one's thread.
     */
    ArenaHost(Layout gatehouse, Site.Size only, Run.Party party) {
        run = new Run(gatehouse, maker, System.nanoTime(), only);
        run.party(party);
        thread = new Thread(this::run, "arena");
        thread.setDaemon(true);
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }

    /** Player {@code id} comes in, with {@code stash} waiting for them at home. False: it is full. */
    boolean join(int id, int token, String name, Stash stash, Run.Guest guest) {
        if (seats.containsKey(id)) return true;
        for (int i = 0; i < in.length; i++) {
            if (in[i] != 0) continue;
            in[i] = id;
            seats.put(id, new Seat(i, token));
            run.join(i, name, stash, guest);
            return true;
        }
        return false;
    }

    void leave(int id) {
        Seat s = seats.remove(id);
        if (s == null) return;
        in[s.place] = 0;
        run.leave(s.place);
    }

    boolean has(int id) {
        return seats.containsKey(id);
    }

    /** What player {@code id}'s computer sent; from any thread. {@code token}: the secret that came with it. */
    boolean received(int id, int token, byte[] data) {
        Seat s = seats.get(id);
        if (s == null || s.token != token) return false;
        run.received(s.place, data);
        return true;
    }

    /** Player {@code id} asks something of their chest at home. */
    void ask(int id, int what, int which) {
        Seat s = seats.get(id);
        if (s != null) run.ask(s.place, what, which);
    }

    int[] in() {
        return in.clone();
    }

    int count() {
        return seats.size();
    }

    /** The room the party is in (0: none is on its way), and how many are in it. */
    int room() {
        return run.number();
    }

    int playing() {
        return run.playing();
    }

    /** Whether the runs that set out from now on are challenges ({@link Run#challenge(boolean)}). */
    void challenge(boolean on) {
        run.challenge(on);
    }

    /** It ends, and everybody in it goes home as if they had left: what comes home with them has been told by the time this returns. */
    void close() {
        running = false;
        LockSupport.unpark(thread);
        try {
            thread.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!thread.isAlive()) {
            for (Seat s : seats.values()) run.leave(s.place);
            run.idle();
        }
        seats.clear();
        maker.shutdownNow();
    }

    double tickMs() {
        return tickMs;
    }

    double worstMs() {
        return worstMs;
    }

    private void run() {
        long period = 1_000_000_000L / Motion.RATE, next = System.nanoTime();
        double nap = 1.2e6;
        while (running) {
            if (seats.isEmpty()) {
                // nobody in it: it waits as it is
                LockSupport.parkNanos(50_000_000L);
                next = System.nanoTime();
                run.idle();
                continue;
            }
            long t0 = System.nanoTime();
            try {
                run.tick();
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
