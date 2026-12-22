package com.larsons.game.g3d.world;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The shadow map's places never overlap, and none is wasted that need not be. */
class TilesTest {

    @Test
    void placesDoNotOverlap() {
        Random r = new Random(3);
        for (int round = 0; round < 50; round++) {
            Tiles t = new Tiles(1024);
            List<int[]> given = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                int w = 32 * (1 + r.nextInt(8)), h = 32 * (1 + r.nextInt(8));
                int[] at = t.take(w, h);
                if (at == null) continue;
                assertTrue(at[0] >= 0 && at[1] >= 0 && at[0] + w <= 1024 && at[1] + h <= 1024);
                for (int[] g : given) assertFalse(at[0] < g[0] + g[2] && g[0] < at[0] + w && at[1] < g[1] + g[3] && g[1] < at[1] + h, "overlaps");
                given.add(new int[]{at[0], at[1], w, h});
            }
            long used = given.stream().mapToLong(g -> (long) g[2] * g[3]).sum();
            assertTrue(used > 0.8 * 1024 * 1024, "only " + used * 100 / (1024 * 1024) + "% was given out");
        }
    }

    @Test
    void aWholeMapOfEqualTilesFits() {
        Tiles t = new Tiles(2048);
        for (int i = 0; i < 64; i++) assertNotNull(t.take(256, 256), "tile " + i);
        assertNull(t.take(32, 32));
        t.clear();
        assertNotNull(t.take(2048, 2048));
    }
}
