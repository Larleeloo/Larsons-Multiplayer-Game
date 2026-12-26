package com.larsons.game.shooter;

import com.larsons.game.g3d.world.Bvh;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The rooms the program puts together: the same everywhere, whole, and with a way to all that matters in them. */
class LayoutTest {

    private static final Site.Size[] SIZES = {Site.Size.HOUSE, Site.Size.HALL, Site.Size.FIELD, Site.Size.STADIUM, Site.Size.FIVE};

    /** Made anew, whoever has asked for it before. */
    private static Layout make(Site s) {
        return s.size().roofed() ? new Indoors(s) : new Outdoors(s);
    }

    /** The first one from number {@code from} on that is of this kind. */
    static Site site(Site.Size size, Site.Style style, boolean foul, int from) {
        for (int n = from; ; n++) {
            Site s = new Site(size, n, foul);
            if (s.style() == style) return s;
        }
    }

    /** One of every size and kind there is, but for the largest: those take their time. */
    private static List<Site> kinds() {
        List<Site> all = new ArrayList<>();
        for (Site.Size size : SIZES) {
            for (Site.Style style : Site.Style.values()) {
                if (size.across > 100 && all.stream().filter(s -> s.size() == size).count() >= (size.across > 300 ? 1 : 2)) continue;
                if (size.roofed() != style.pieces.isEmpty()) all.add(site(size, style, style == Site.Style.SWAMP || style == Site.Style.CATACOMB, 100));
            }
        }
        return all;
    }

    @Test
    void theyAreTheSameEverywhere() {
        // (a host and its players run on different systems: these must come out alike on all of them. They change when the rooms do.)
        StringBuilder is = new StringBuilder("GATEHOUSE ").append(new Outdoors(Site.GATEHOUSE).ground().sum());
        for (Site s : kinds()) {
            int sum = make(s).ground().sum();
            if (s.size().across < 200) assertEquals(sum, make(s).ground().sum(), s + " does not come out the same twice");
            is.append(", ").append(s.size()).append(' ').append(s.style()).append(' ').append(sum);
        }
        assertEquals(SUMS, is.toString(), "the rooms have changed");
        assertNotEquals(make(new Site(Site.Size.HALL, 5, false)).ground().sum(), make(new Site(Site.Size.HALL, 6, false)).ground().sum());
    }

    private static final String SUMS = "GATEHOUSE -1826308523, HOUSE CRYPT -1863881941, HOUSE CATACOMB -806745273, HOUSE CHAPEL -726475856, "
            + "HOUSE CISTERN -1191310584, HALL CRYPT -2106671141, HALL CATACOMB -649459689, HALL CHAPEL -26087255, "
            + "HALL CISTERN 1529458412, FIELD GRAVEYARD -68084243, FIELD RUINS 844077976, FIELD SWAMP -1869706180, "
            + "STADIUM GRAVEYARD -1022244609, STADIUM RUINS 1631516743, FIVE GRAVEYARD 133509958";

    @Test
    void theyAreWholeAndOneGetsToTheirDoors() {
        Random n = new Random(8);
        List<Site> all = kinds();
        for (Site.Size size : SIZES) for (int i = 0; i < (size.roofed() ? 14 : size == Site.Size.FIELD ? 6 : 0); i++) all.add(new Site(size, n.nextInt(1 << 30), i % 3 == 0));
        for (Site s : all) {
            Layout l = Layout.of(s);
            Ground g = l.ground();
            Set<String> places = new HashSet<>();
            for (double[] p : l.starts) places.add(p[0] + " " + p[2]);
            assertEquals(16, places.size(), s + ": places to come in at");
            assertTrue(l.gates.size() >= 3, s + ": " + l.gates.size() + " gates");
            assertNotNull(l.entry);
            for (Ground.Part p : l.parts) {
                float[] w = p.ways();
                for (int k = 0; k < w.length; k += 3) assertEquals(1, Math.sqrt(w[k] * w[k] + w[k + 1] * w[k + 1] + w[k + 2] * w[k + 2]), 0.01, s + ", " + p.name() + ": a corner that faces no way");
            }
            // (under the sky there is a puddle here and there in a fair one too, and in a flooded one there is nothing but water)
            boolean mud = l.parts.stream().anyMatch(p -> p.kind() == Ground.Kind.MUD);
            if (s.foul()) assertTrue(mud, s + ": no mud");
            else if (s.size().roofed() && s.style() != Site.Style.CISTERN) assertFalse(mud, s + ": mud");
            assertTrue(Run.fit(l, Paths.of(l)), s + ": one does not get everywhere");
        }
    }

    @Test
    void underTheSkyThereIsGroundWhereverOneLooksDown() {
        Random n = new Random(3);
        Bvh.Hit h = new Bvh.Hit();
        for (Site s : new Site[]{Site.GATEHOUSE, site(Site.Size.FIELD, Site.Style.GRAVEYARD, false, 7), site(Site.Size.FIELD, Site.Style.RUINS, false, 7), site(Site.Size.FIELD, Site.Style.SWAMP, true, 7)}) {
            Outdoors l = (Outdoors) Layout.of(s);
            Ground g = l.ground();
            for (int k = 0; k < 3000; k++) {
                float x = (float) ((n.nextDouble() * 2 - 1) * (l.half - 0.5)), z = (float) ((n.nextDouble() * 2 - 1) * (l.half - 0.5));
                assertTrue(g.rays.hit(x, (float) g.highest + 5, z, 0, -1, 0, 400, h), s + ": a hole at " + x + ", " + z);
                assertFalse(h.back, s + ": inside out at " + x + ", " + z);
            }
        }
    }

    @Test
    void everyKindIsBuiltOfItsOwnPieces() {
        for (Site s : kinds()) {
            Layout l = Layout.of(s);
            if (s.size().roofed()) {
                long own = l.copies.stream().filter(c -> c.piece().startsWith(s.style().pieces + " ")).count();
                assertTrue(own > l.copies.size() / 3, s + ": " + own + " of " + l.copies.size());
                for (Site.Style o : Site.Style.values()) {
                    if (o == s.style() || o.pieces.isEmpty()) continue;
                    assertTrue(l.copies.stream().noneMatch(c -> c.piece().startsWith(o.pieces + " wall") || c.piece().startsWith(o.pieces + " vault")), s + " has walls of a " + o);
                }
            } else {
                boolean palisade = l.copies.stream().anyMatch(c -> c.piece().startsWith("palisade")), wall = l.copies.stream().anyMatch(c -> c.piece().startsWith("yard wall"));
                assertEquals(s.style() == Site.Style.SWAMP, palisade, s + ": a palisade");
                assertEquals(s.style() != Site.Style.SWAMP, wall, s + ": a wall");
                assertFalse(l.beyond.isEmpty(), s + ": nothing goes on beyond its wall");
                assertNotNull(l.land());
            }
        }
    }

    @Test
    void whatOneWalksOnIsMadeOfSomething() {
        Layout l = Layout.of(site(Site.Size.FIELD, Site.Style.SWAMP, true, 100));
        int[] n = new int[Ground.Kind.values().length];
        for (int t = 0; t < l.ground().triangles.length / 3; t++) n[l.ground().kind(t).ordinal()]++;
        for (Ground.Kind k : new Ground.Kind[]{Ground.Kind.EARTH, Ground.Kind.STONE, Ground.Kind.WOOD, Ground.Kind.MUD}) assertTrue(n[k.ordinal()] > 100, k + ": " + n[k.ordinal()]);
        // nobody asks twice for the same one
        Site s = new Site(Site.Size.HOUSE, 99, false);
        assertSame(Layout.of(s), Layout.of(s));
    }
}
