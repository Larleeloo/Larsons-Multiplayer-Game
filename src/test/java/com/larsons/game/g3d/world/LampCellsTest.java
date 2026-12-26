package com.larsons.game.g3d.world;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Whatever a lamp's light reaches finds the lamp in its own cell. */
class LampCellsTest {

    @Test
    void noLampIsLeftOut() {
        Random r = new Random(5);
        LampCells cells = new LampCells(Lamps.ENTRIES);
        float tanX = 1.0f, tanY = 0.5625f, far = 120;
        float[] k = Lamps.slices(far);
        int inside = 0, entries = 0;
        for (int round = 0; round < 40; round++) {
            int n = 1 + r.nextInt(200);
            float[][] lamp = new float[n][];
            cells.begin(tanX, tanY, far);
            for (int i = 0; i < n; i++) {
                // (x to the right, y up, and how far ahead; some behind)
                lamp[i] = new float[]{r.nextFloat() * 40 - 20, r.nextFloat() * 10 - 5, r.nextFloat() * 70 - 6, 1 + r.nextFloat() * 9};
                cells.add(i, lamp[i][0], lamp[i][1], lamp[i][2], lamp[i][3]);
            }
            cells.end();
            entries += cells.first(Lamps.CELLS);
            for (int q = 0; q < 4000; q++) {
                int i = r.nextInt(n);
                double a = r.nextDouble() * 2 * Math.PI, c = r.nextDouble() * 2 - 1, s = Math.sqrt(1 - c * c), d = lamp[i][3] * 0.999 * Math.cbrt(r.nextDouble());
                double x = lamp[i][0] + d * s * Math.cos(a), y = lamp[i][1] + d * s * Math.sin(a), z = lamp[i][2] + d * c;
                if (z < 0.05 || Math.abs(x) >= z * tanX || Math.abs(y) >= z * tanY) continue;
                inside++;
                // the cell as the shader finds it
                int slice = (int) Math.max(0, Math.min(Lamps.DEEP - 1, Math.floor(Math.log(z) * k[0] + k[1])));
                int across = (int) ((x / (z * tanX) * 0.5 + 0.5) * Lamps.ACROSS), down = (int) ((y / (z * tanY) * 0.5 + 0.5) * Lamps.DOWN);
                int cell = (slice * Lamps.DOWN + down) * Lamps.ACROSS + across;
                boolean found = false;
                for (int e = cells.first(cell); e < cells.first(cell) + cells.count(cell); e++) found |= cells.sorted[e] == i;
                assertTrue(found, String.format("lamp %d of %d, %.2f m from it, at %.2f %.2f %.2f", i, n, d, x, y, z));
            }
        }
        assertTrue(inside > 30_000, inside + " places looked at");
        assertTrue(entries < 40 * (1 << 16), "about " + entries / 40 + " entries a view");
    }

    @Test
    void whatIsBehindOrOutOfReachIsNowhere() {
        LampCells cells = new LampCells(Lamps.ENTRIES);
        cells.begin(1, 0.5625f, 120);
        cells.add(0, 0, 0, -5, 3);
        cells.add(1, 60, 0, 10, 4);
        cells.add(2, 0, -40, 10, 4);
        cells.end();
        assertEquals(0, cells.first(Lamps.CELLS));
        cells.begin(1, 0.5625f, 120);
        cells.add(7, 0, 0, 10, 1);
        cells.end();
        assertTrue(cells.first(Lamps.CELLS) > 0 && cells.first(Lamps.CELLS) < 60, "a small lamp ahead is in a few cells: " + cells.first(Lamps.CELLS));
        for (int i = 0; i < cells.first(Lamps.CELLS); i++) assertEquals(7, cells.sorted[i]);
    }
}
