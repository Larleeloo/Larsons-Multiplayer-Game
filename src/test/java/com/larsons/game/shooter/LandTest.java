package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The ground under the sky: whoever plans a room gets the ground they ask for, and one walks on what one sees. */
class LandTest {

    /** Sixty-four metres each way, of hills up to a metre high. */
    private static Land land() {
        return new Land(Grounds.ALL, 32, 1, 2, (x, z) -> 0.5 + 0.5 * Math.sin(x / 7) * Math.cos(z / 9));
    }

    @Test
    void whatStandsOnItStandsLevel() {
        Land l = land();
        l.level(-6, -4, 6, 4, 2, 5);
        l.terrace(10, 10, 14, 16, 3.5, true);
        l.hole(-1, -1, 1, 1, 2);
        l.settle();
        for (double x = -5.9; x < 6; x += 0.7) for (double z = -3.9; z < 4; z += 0.7) if (Math.max(Math.abs(x), Math.abs(z)) > 2) assertEquals(2, l.height(x, z), 1e-9);
        // round it the hills come up to it by and by, and farther off they are what they were
        for (double x = 6; x < 11; x += 0.25) assertTrue(Math.abs(l.height(x + 0.25, 0) - l.height(x, 0)) < 0.25, "a step at " + x);
        assertEquals(0.5 + 0.5 * Math.sin(-20 / 7.0) * Math.cos(20 / 9.0), l.height(-20, 20), 1e-9);
        // a terrace has sheer sides, and flagstones lie on this one
        assertEquals(3.5 + Land.PAVED, l.height(10.1, 10.1), 1e-9);
        assertTrue(l.height(9.9, 9.9) < 2 && l.built(12, 12) && !l.built(9, 9));
        assertTrue(l.gone(32, 32) && !l.gone(40, 32));
    }

    @Test
    void oneWalksOnWhatIsDrawn() {
        Land l = land();
        l.terrace(10, 10, 14, 16, 3.5, true);
        l.pool(-20, -20, -8, -8, 0.7, (x, z) -> 5 - Math.hypot(x + 14, z + 14));
        l.way(new double[]{-25, 5, 0, 5, 12, -20}, 2);
        l.settle();
        List<Ground.Part> parts = new ArrayList<>();
        l.parts(parts);
        Ground g = new Ground(parts);
        Ground.Feel f = new Ground.Feel();
        Random n = new Random(2);
        for (int i = 0; i < 4000; i++) {
            double x = (n.nextDouble() * 2 - 1) * 31, z = (n.nextDouble() * 2 - 1) * 31, y = l.height(x, z);
            g.near(f, x - 1, -5, z - 1, x + 1, 9, z + 1);
            assertTrue(g.under(f, x, z, 9, -5, 0.01), "no ground at " + x + ", " + z);
            // (at the edge of the terrace one stands on it with half a foot)
            if (Math.abs(x - 12) > 2.2 || Math.abs(z - 13) > 3.2 || l.built(x, z)) assertEquals(y, f.height, 0.02, x + ", " + z);
        }
        // turf, flagstones, and what is under water
        assertEquals(List.of("land", "paving", "mud"), parts.stream().map(Ground.Part::name).toList());
        assertTrue(l.trodden(-12.0, 5) > 0.9 && l.trodden(-12.0, 12) < 0.1, "a way is trodden, and beside it there is grass");
    }

    @Test
    void waterStandsWhereItIsLow() {
        Land l = land();
        l.pool(-20, -20, 20, 20, 0.5, (x, z) -> 1);
        l.settle();
        int wet = 0;
        for (int k = 0; k < l.n; k++) {
            for (int i = 0; i < l.n; i++) {
                double x = l.at(i) + 0.5, z = l.at(k) + 0.5;
                boolean in = Math.abs(x) < 20 && Math.abs(z) < 20;
                if (!Double.isNaN(l.water(i, k))) {
                    wet++;
                    assertTrue(in && l.height(x, z) < 0.75, "water up on a hill at " + x + ", " + z);
                } else if (in) {
                    assertTrue(l.height(x, z) > 0.4, "a dry hole at " + x + ", " + z);
                }
            }
        }
        assertTrue(wet > 300, wet + " squares of water");
    }
}
