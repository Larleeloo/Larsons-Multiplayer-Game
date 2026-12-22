package com.larsons.game.shooter;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One player's way through the rooms of the looter-shooter, without the drawing: which one they are in, a {@link Play} for
 * each, what is behind its doors, what waits for them at home, and how a run ended. A room is made here as soon as the host
 * says that it could come next, while the last one is still being played, so that a door opens at once.
 */
public final class Trip {

    /** Makes rooms, one after another, in nobody's way. */
    private static final ExecutorService MAKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "rooms");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** Their place at the table. */
    public final int number;
    private final Play.Line line;
    /** Where they are to be, once it is made. */
    private Place place;
    private CompletableFuture<Layout> making;
    private volatile Play play;
    private int doorsOf = -1;
    private List<Door> doors = List.of();
    private double[] shrine;
    private Stash stash = new Stash();
    private Over over;
    private String trouble;

    public Trip(int number, Play.Line line) {
        this.number = number;
        this.line = line;
    }

    // ---- what the host says

    /** They are somewhere else now. */
    public void place(Place p) {
        place = p;
        making = CompletableFuture.supplyAsync(() -> Layout.of(p.site()), MAKER);
        // (how the last run ended is read until the next one begins)
        if (p.number() > 0) over = null;
    }

    /** What is behind the doors of the room {@code visit}, and where they are; and where a shrine has risen (null: nowhere). */
    public void doors(int visit, List<Door> l, double[] shrine) {
        doorsOf = visit;
        doors = List.copyOf(l);
        this.shrine = shrine;
        Play p = play;
        if (p != null && p.place.visit() == visit) {
            p.doors(doors);
            p.shrine(shrine);
        }
        for (Door d : l) MAKER.execute(() -> Layout.of(d.to()));
    }

    public void stash(Stash s) {
        stash = s;
    }

    public void over(Over o) {
        over = o;
    }

    /** A packet of the host's has come, {@code at} seconds by the clock {@link Play#update} goes by. From any thread. */
    public void received(byte[] data, double at) {
        Play p = play;
        if (p == null || data.length < 2 || ((data[0] & 0xFF) << 8 | data[1] & 0xFF) != p.place.visit()) return;
        p.received(java.util.Arrays.copyOfRange(data, 2, data.length), at);
    }

    /** Once a frame: go into the next room as soon as it is made. True: they are in another one now. */
    public boolean update() {
        if (making == null || !making.isDone()) return false;
        CompletableFuture<Layout> m = making;
        making = null;
        Layout room = m.isCompletedExceptionally() ? null : m.join();
        if (room == null || room.ground().sum() != place.sum()) {
            // whoever walks on other ground than the host falls through its floors
            trouble = "This computer's copy of the room is not the host's.";
            System.err.println("[shooter] room " + place + " came out as " + (room == null ? "nothing" : room.ground().sum()));
            return false;
        }
        Play p = new Play(room, place, number, line);
        if (doorsOf == place.visit()) {
            p.doors(doors);
            p.shrine(shrine);
        }
        play = p;
        return true;
    }

    // ---- to be shown

    /** The room they are in; null: none is made yet. While the next one is being made it is still the last one. */
    public Play play() {
        return play;
    }

    /** Whether they are on their way to another room, and it is not made yet. */
    public boolean waits() {
        return making != null;
    }

    /** What waits for them at home. */
    public Stash stash() {
        return stash;
    }

    /** How the last run ended; null: they are in the middle of one, or have not been in any. */
    public Over over() {
        return over;
    }

    /** What went wrong (null: nothing, or it has been asked for). */
    public String trouble() {
        String t = trouble;
        trouble = null;
        return t;
    }
}
