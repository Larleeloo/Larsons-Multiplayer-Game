package com.larsons.game.input;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The controller's shaking: how strong, how long, and which controller. */
class RumbleTest {

    /** Controllers that write down what they are told. */
    private static final class Told implements Rumble.Motors {
        final long[] moved = {-1, -1, -1, -1};
        final List<double[]> set = Collections.synchronizedList(new ArrayList<>());

        @Override
        public synchronized long moved(int slot) {
            return moved[slot];
        }

        @Override
        public void set(int slot, double heavy, double light) {
            set.add(new double[]{slot, heavy, light});
        }

        double[] last() {
            return set.get(set.size() - 1);
        }
    }

    private static void until(java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 300 && !done.getAsBoolean(); i++) Thread.sleep(10);
        assertTrue(done.getAsBoolean());
    }

    @Test
    void itShakesDiesAwayAndIsStill() throws InterruptedException {
        Told t = new Told();
        t.moved[0] = 5;
        try (Rumble r = new Rumble(t)) {
            assertTrue(r.there());
            r.strength(0.5);
            r.shake(0.8, 0.4, 0.08);
            until(() -> t.set.size() > 2 && t.last()[1] == 0);
            assertEquals(0.4, t.set.get(0)[1], 1e-9, "half as strong as asked for");
            assertEquals(0.2, t.set.get(0)[2], 1e-9);
            for (int i = 1; i < t.set.size(); i++) assertTrue(t.set.get(i)[1] <= t.set.get(i - 1)[1], "never stronger again");
            assertEquals(0, t.last()[2]);
            int n = t.set.size();
            Thread.sleep(60);
            assertEquals(n, t.set.size(), "and not a word more");
        }
    }

    @Test
    void turnedOffNothingShakesAndStillStopsItAtOnce() throws InterruptedException {
        Told t = new Told();
        t.moved[2] = 9;
        try (Rumble r = new Rumble(t)) {
            r.strength(0);
            r.shake(1, 1, 5);
            Thread.sleep(40);
            assertTrue(t.set.isEmpty());
            r.strength(1);
            r.shake(1, 1, 5);
            until(() -> !t.set.isEmpty());
            assertEquals(2, t.set.get(0)[0], "the one that is plugged in");
            r.still();
            until(() -> t.last()[1] == 0 && t.last()[2] == 0);
        }
    }

    @Test
    void closingLeavesNoControllerShaking() {
        Told t = new Told();
        t.moved[1] = 1;
        Rumble r = new Rumble(t);
        r.shake(1, 0.5, 60);
        for (int i = 0; i < 300 && t.set.isEmpty(); i++) Thread.onSpinWait();
        r.close();
        if (!t.set.isEmpty()) assertArrayEquals(new double[]{1, 0, 0}, t.last());
    }

    @Test
    void withoutAnyControllerNothingIsAsked() throws InterruptedException {
        Told t = new Told();
        try (Rumble r = new Rumble(t)) {
            r.shake(1, 1, 0.05);
            Thread.sleep(120);
            assertTrue(t.set.isEmpty());
        }
        try (Rumble none = new Rumble(null)) {
            assertFalse(none.there());
            none.shake(1, 1, 1);
            none.still();
        }
    }

    @Test
    void ofTwoTheOneInHandShakes() throws InterruptedException {
        Told t = new Told();
        t.moved[0] = 7;
        t.moved[1] = 7;
        try (Rumble r = new Rumble(t)) {
            r.shake(1, 1, 0.03);
            until(() -> !t.set.isEmpty() && t.last()[1] == 0);
            assertEquals(0, t.last()[0]);
            // (it looks again after two seconds of rest)
            synchronized (t) {
                t.moved[1] = 88;
            }
            Thread.sleep(2050);
            r.shake(1, 1, 0.03);
            int n = t.set.size();
            until(() -> t.set.size() > n && t.last()[1] == 0);
            assertEquals(1, t.last()[0]);
        }
    }
}
