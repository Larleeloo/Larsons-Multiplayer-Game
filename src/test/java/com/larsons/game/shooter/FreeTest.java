package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** What is free of a floor, and whether one still gets by once something stands on it. */
class FreeTest {

    private static Layout.Copy barrel(double x, double z) {
        return new Layout.Copy("barrel", x, 0, z, 0, 1, false, 0.5);
    }

    @Test
    void whatStandsThereIsInTheWayOfWhatComesAfterIt() {
        Free f = new Free(-6, -6, 6, 6);
        assertFalse(f.fits(barrel(0, 0), 0), "there is no floor yet");
        f.open(-3, -3, 3, 3);
        assertTrue(f.fits(barrel(0, 0), 0) && f.free(0, 0, 0.5) && f.open(0, 0, 0.5));
        assertFalse(f.fits(barrel(2.9, 0), 0), "half of it stands off the floor");
        f.put(barrel(0, 0));
        assertFalse(f.fits(barrel(0.3, 0.2), 0));
        assertTrue(f.fits(barrel(1.8, 0), 0));
        assertTrue(f.fits(barrel(1.2, 0), 0));
        assertFalse(f.fits(barrel(1.2, 0), 0.9), "too little room between them");
        // one can stand where nothing is to be put
        f.keep(-2.5, -2, 2.5, -2, 0.5);
        assertFalse(f.fits(barrel(0, -2), 0));
        assertTrue(f.free(1.5, -2, 0.3));
        assertFalse(f.open(1.5, -2, 0.3));
    }

    @Test
    void aPassageIsNotShut() {
        // two chambers, and a passage 1.5 m wide between them
        Free f = new Free(-9, -6, 9, 6);
        f.open(-9, -4.5, -3, 4.5);
        f.open(3, -4.5, 9, 4.5);
        f.open(-3, -0.9, 3, 0.9);
        assertTrue(f.spares(barrel(-6, 0)), "one gets round a barrel in the midst of a chamber");
        assertTrue(f.fits(barrel(0, 0), 0));
        assertFalse(f.spares(barrel(0, 0)), "it stands in the passage");
        // (turned as it is, a table is in the way of nobody along the wall of a chamber)
        assertTrue(f.spares(new Layout.Copy("table", -6, 0, 3.4, Math.PI / 2, 1, false, 0.5)));
    }

    @Test
    void whatBelongsInWaterStandsInWater() {
        Free f = new Free(-6, -6, 6, 6);
        f.open(-6, -6, 6, 6);
        f.flood(0, -6, 6, 6, true);
        assertTrue(f.dry(-3, 0, 1) && !f.wet(-3, 0, 1) && f.wet(3, 0, 1) && !f.dry(3, 0, 1));
        assertTrue(f.fits(barrel(-3, 0), 0));
        assertFalse(f.fits(barrel(3, 0), 0), "it would stand under water");
        assertTrue(f.fits(new Layout.Copy("barrel", 3, -0.3, 0, 0, 1, false, 0.5), 0));
    }
}
