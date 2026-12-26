package com.larsons.game.net;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** The looter-shooter as a round at its cabinet: who is in it, and the places by points. */
class ArenaGameTest {

    /** Players and their points in turn, the most first, as a run tells them. */
    private static Map<Integer, Integer> points(int... of) {
        Map<Integer, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < of.length; i += 2) m.put(of[i], of[i + 1]);
        return m;
    }

    @Test
    void thePlacesGoByPointsAmongThoseWhoSetOut() {
        ArenaGame g = new ArenaGame();
        assertTrue(g.beginsItself());
        assertEquals(-1, g.shown(1));
        g.begin(List.of(1, 2, 3), new SplittableRandom(1));
        assertEquals(0, g.shown(1));
        assertFalse(g.update(1));
        // (number 9 has joined them on the way)
        g.told(points(2, 500, 9, 400, 1, 300, 3, 300), false);
        assertEquals(Map.of(2, 1, 1, 2, 3, 3), g.places(), "one place each, whoever is told first the better");
        assertEquals(500, g.shown(2));
        assertEquals(-1, g.shown(9));
        assertFalse(g.update(1));
        // whoever leaves is out of it, even if they come back and go on
        g.left(2);
        assertEquals(Map.of(1, 1, 3, 2), g.places());
        g.told(points(9, 40_000, 3, 900, 2, 800, 1, 300), true);
        assertTrue(g.update(1));
        assertEquals(Map.of(3, 1, 1, 2), g.places());
        assertEquals(-1, g.shown(2));
        // the next run begins at nothing
        g.begin(List.of(1, 9), new SplittableRandom(1));
        assertFalse(g.update(1));
        assertEquals(0, g.shown(9));
        assertEquals(-1, g.shown(3));
    }
}
