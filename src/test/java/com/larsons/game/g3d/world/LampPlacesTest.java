package com.larsons.game.g3d.world;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** There is room in the shadow map for a few dozen lamps: those near the player have it, however many there are. */
class LampPlacesTest {

    private static final int SIZE = 4096, TILE = 256;

    /** {@code n} lamps all over a square {@code wide} metres across: fires, lanterns, candles, a few windows, and some that throw no shadows. */
    private static List<Lamp> lamps(int n, double wide, Random r) {
        List<Lamp> all = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Lamp l = new Lamp().set((r.nextDouble() - 0.5) * wide, 1 + 3 * r.nextDouble(), (r.nextDouble() - 0.5) * wide, new float[]{1, 0.6f, 0.3f},
                    new double[]{3, 10, 24, 45, 120}[r.nextInt(5)]);
            if (r.nextInt(12) == 0) l.toward(0, 0, 0, Lamp.AHEAD);
            l.shadow = r.nextInt(10) != 0;
            all.add(l);
        }
        return all;
    }

    /** What the renderer does once a frame. */
    private static List<Lamp> frame(LampPlaces places, List<Lamp> lamps, double x, double z, int some, boolean[] done) {
        List<Lamp> ranked = new ArrayList<>(lamps), changed = new ArrayList<>();
        places.rank(ranked, x, 1.6, z);
        done[0] = places.share(ranked, TILE, some, changed);
        for (int i = 1; i < ranked.size(); i++) assertTrue(ranked.get(i - 1).counts >= ranked.get(i).counts);
        for (Lamp l : changed) assertTrue(l.tile >= 0 && l.shadow);
        return changed;
    }

    private static int have(List<Lamp> lamps) {
        return (int) lamps.stream().filter(l -> l.tile >= 0).count();
    }

    private static void apart(LampPlaces places, int size, List<Lamp> lamps) {
        List<float[]> all = new ArrayList<>();
        for (Lamp l : lamps) {
            if (l.tile < 0) continue;
            float[] b = places.box(l.tile, l.aimed());
            // (six tiles, three across and two down, or a single one)
            float w = b[3] < 0 ? b[2] : 3 * b[2], h = b[3] < 0 ? b[2] : 2 * b[2];
            assertTrue(b[0] >= 0 && b[1] >= 0 && b[0] + w < 1.0001 && b[1] + h < 1.0001);
            assertEquals(Math.abs(b[3]) / size, b[2], 1e-6);
            for (float[] o : all) assertTrue(b[0] + w <= o[0] + 1e-5 || o[0] + o[2] <= b[0] + 1e-5 || b[1] + h <= o[1] + 1e-5 || o[1] + o[3] <= b[1] + 1e-5, "two lamps in one place");
            all.add(new float[]{b[0], b[1], w, h});
        }
    }

    @Test
    void thoseNearThePlayerHaveThem() {
        Random r = new Random(3);
        List<Lamp> lamps = lamps(480, 500, r);
        LampPlaces places = new LampPlaces(SIZE);
        // (the moon's part of it, and that of what moves)
        assertNotNull(places.take(SIZE / 2, SIZE / 2));
        for (int i = 0; i < 4; i++) assertTrue(places.block(TILE, false, 0) >= 0);
        boolean[] done = new boolean[1];
        double x = -200, z = -180;
        frame(places, lamps, x, z, Integer.MAX_VALUE, done);
        assertTrue(done[0]);
        assertTrue(have(lamps) > 24, have(lamps) + " have a place");
        int changes = 0, most = 0, frames = 0;
        double worst = 0;
        // at a run right through it, sixty frames a second
        for (; x < 200; x += 0.12, z += 0.1) {
            int n = frame(places, lamps, x, z, 2, done).size();
            changes += n;
            most = Math.max(most, n);
            if (frames++ % 50 != 0) continue;
            apart(places, SIZE, lamps);
            float least = Float.MAX_VALUE, left = 0;
            for (Lamp l : lamps) {
                // (a window's single tile is of no use to any other)
                if (l.tile >= 0 && places.box(l.tile, false)[3] > 0) least = Math.min(least, l.counts);
                else if (l.shadow && l.tile < 0 && !l.aimed()) left = Math.max(left, l.counts);
            }
            worst = Math.max(worst, left / least);
        }
        assertTrue(most <= 3, most + " drawn in one frame");
        assertTrue(changes < frames / 2, changes + " drawn in " + frames + " frames");
        assertTrue(worst < 1.7, "one without a place counted " + worst + " times as much as one that had one");
    }

    @Test
    void theNearestHaveTheFinest() {
        Random r = new Random(8);
        List<Lamp> lamps = lamps(300, 200, r);
        LampPlaces places = new LampPlaces(SIZE);
        boolean[] done = new boolean[1];
        frame(places, lamps, 90, 90, Integer.MAX_VALUE, done);
        // somewhere else at once, and then they stand still
        int frames = 0;
        do assertTrue(frames++ < 400, "it never comes to rest"); while (!frame(places, lamps, -80, -70, 2, done).isEmpty() || !done[0]);
        apart(places, SIZE, lamps);
        List<Lamp> ranked = new ArrayList<>(lamps);
        places.rank(ranked, -80, 1.6, -70);
        int bright = 0;
        for (Lamp l : ranked) {
            if (!l.shadow || l.aimed() || l.watts < 20) continue;
            assertEquals(TILE, places.box(l.tile, false)[3], "the " + bright + ". bright lamp from there");
            if (++bright == 6) break;
        }
        assertTrue(frame(places, lamps, -80.2, -70.1, 2, done).isEmpty(), "a step to the side changes nothing");
    }

    @Test
    void whoGoesOutGivesItBack() {
        Random r = new Random(4);
        List<Lamp> lamps = lamps(200, 60, r);
        LampPlaces places = new LampPlaces(1024);
        boolean[] done = new boolean[1];
        frame(places, lamps, 0, 0, Integer.MAX_VALUE, done);
        int had = have(lamps);
        assertTrue(had > 3 && had < 100, had + " have a place");
        for (int round = 0; round < 300; round++) {
            Lamp out = null;
            for (Lamp l : lamps) if (l.tile >= 0) out = l;
            lamps.remove(out);
            frame(places, lamps, 0, 0, 2, done);
            assertEquals(-1, out.tile);
            Lamp in = lamps(1, 60, r).get(0);
            lamps.add(in);
            frame(places, lamps, 0, 0, 2, done);
        }
        apart(places, 1024, lamps);
        assertTrue(have(lamps) >= had * 0.7, have(lamps) + " have a place, and " + had + " had one at first");
    }

    @Test
    void inASmallRoomEveryLampHasOne() {
        Random r = new Random(6);
        List<Lamp> lamps = lamps(20, 14, r);
        LampPlaces places = new LampPlaces(SIZE);
        boolean[] done = new boolean[1];
        assertEquals(8, frame(places, lamps, 0, 0, 8, done).size());
        assertFalse(done[0], "there are more");
        while (!done[0]) frame(places, lamps, 0, 0, 8, done);
        for (Lamp l : lamps) assertEquals(l.shadow, l.tile >= 0);
        apart(places, SIZE, lamps);
    }

    /** A door may lead to a room like the one it is in: then what is seen through it is drawn with the same lamps, but into a map of its own. */
    @Test
    void twoMapsMayShareTheirLamps() {
        Random r = new Random(5);
        List<Lamp> lamps = lamps(160, 90, r);
        LampPlaces here = new LampPlaces(SIZE), there = new LampPlaces(1024);
        boolean[] done = new boolean[1];
        do frame(here, lamps, 10, 5, 8, done); while (!done[0]);
        int had = have(lamps);
        for (int round = 0; round < 60; round++) {
            // (the other one begins anew every now and then)
            if (round % 20 == 0) there.clear();
            frame(there, lamps, -30, 20 - round * 0.5, 2, done);
            apart(there, 1024, lamps);
            assertTrue(frame(here, lamps, 10, 5, 2, done).isEmpty(), "nothing has changed here");
            apart(here, SIZE, lamps);
            assertEquals(had, have(lamps));
        }
        lamps.subList(0, 80).clear();
        frame(there, lamps, -30, 20, 2, done);
        frame(here, lamps, 10, 5, 2, done);
        apart(here, SIZE, lamps);
    }
}
