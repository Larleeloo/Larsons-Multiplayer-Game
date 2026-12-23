package com.larsons.game.shooter;

import com.larsons.game.g3d.world.Bvh;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The rooms the program lays out by itself: the same everywhere, whole, and with a way to all that matters in them. */
class LayoutTest {

    private static final Site.Size[] SIZES = {Site.Size.HOUSE, Site.Size.HALL, Site.Size.FIELD, Site.Size.STADIUM, Site.Size.FIVE};

    private static Layout make(Site s) {
        return switch (s.size()) {
            case GATEHOUSE -> new Gatehouse(s);
            case HOUSE, HALL -> new Indoors(s);
            case TOMB, GRAVEYARD -> new Finished(s);
            default -> new Outdoors(s);
        };
    }

    @Test
    void theyAreTheSameEverywhere() {
        // (a host and its players run on different systems: these must come out alike on all of them. They change when the rooms do.)
        StringBuilder is = new StringBuilder(), was = new StringBuilder();
        int[] sums = {GATE, HOUSE, HALL, FIELD, STADIUM, FIVE};
        for (int i = 0; i < sums.length; i++) {
            Site s = i == 0 ? Site.GATEHOUSE : new Site(SIZES[i - 1], 5, i % 2 == 0);
            int a = make(s).ground().sum();
            assertEquals(a, make(s).ground().sum(), s + " does not come out the same twice");
            is.append(s.size()).append(' ').append(a).append(' ');
            was.append(s.size()).append(' ').append(sums[i]).append(' ');
        }
        assertEquals(was.toString(), is.toString(), "the rooms have changed");
        assertNotEquals(make(new Site(Site.Size.HALL, 5, false)).ground().sum(), make(new Site(Site.Size.HALL, 6, false)).ground().sum());
    }

    private static final int GATE = -1825931008, HOUSE = 571066187, HALL = -802752234, FIELD = -817183785, STADIUM = 894339211, FIVE = -1865791732;

    @Test
    void theyAreWholeAndOneGetsToTheirDoors() {
        Random n = new Random(8);
        for (Site.Size size : SIZES) {
            int fit = 0, all = size.across > 300 ? 2 : size.across > 150 ? 4 : 12;
            for (int i = 0; i < all; i++) {
                Site s = new Site(size, n.nextInt(1 << 30), i % 3 == 0);
                Layout l = make(s);
                Ground g = l.ground();
                assertEquals(16, l.starts.size());
                assertTrue(l.gates.size() >= 3, s + ": " + l.gates.size() + " gates");
                assertTrue(l.lamps.size() >= 2 && g.triangles.length / 3 < 200_000);
                for (Ground.Part p : l.parts) {
                    float[] w = p.ways();
                    for (int k = 0; k < w.length; k += 3) assertEquals(1, Math.sqrt(w[k] * w[k] + w[k + 1] * w[k + 1] + w[k + 2] * w[k + 2]), 0.01, s + ", " + p.name() + ": a corner that faces no way");
                }
                // (outdoors there is a puddle here and there in a fair one too)
                if (s.foul() || size.roofed()) assertEquals(s.foul(), l.parts.stream().anyMatch(p -> p.name().equals("mud")), s + ": mud");
                assertEquals(size.roofed(), l.parts.stream().anyMatch(p -> p.name().equals("roof") || p.name().equals("floor")), s + ": a floor and a roof");
                double half = size.across / 2.0;
                assertTrue(g.maxX - g.minX >= size.across && g.maxX - g.minX < size.across + 30, s + " is " + (g.maxX - g.minX) + " m wide");
                // there is ground wherever one looks down, and it is seen from above
                Bvh.Hit h = new Bvh.Hit();
                for (int k = 0; k < 400; k++) {
                    float x = (float) ((n.nextDouble() * 2 - 1) * (half - 0.5)), z = (float) ((n.nextDouble() * 2 - 1) * (half - 0.5));
                    assertTrue(g.rays.hit(x, (float) g.highest + 5, z, 0, -1, 0, 400, h), s + ": a hole at " + x + ", " + z);
                    assertFalse(h.back, s + ": inside out at " + x + ", " + z);
                }
                if (Run.fit(l, Paths.of(l))) fit++;
            }
            // (a run passes over the few that are not)
            assertTrue(fit >= all * 0.7, size + ": " + fit + " of " + all + " will do");
        }
    }

    @Test
    void everythingHasAKind() {
        Layout l = make(new Site(Site.Size.FIVE, 77, true));
        int[] n = new int[Ground.Kind.values().length];
        for (int t = 0; t < l.ground().triangles.length / 3; t++) n[l.ground().kind(t).ordinal()]++;
        for (Ground.Kind k : new Ground.Kind[]{Ground.Kind.EARTH, Ground.Kind.STONE, Ground.Kind.WOOD, Ground.Kind.MUD}) assertTrue(n[k.ordinal()] > 100, k + ": " + n[k.ordinal()]);
        // nobody asks twice for the same one
        Site s = new Site(Site.Size.HOUSE, 99, false);
        assertSame(Layout.of(s), Layout.of(s));
    }
}
