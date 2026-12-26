package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The rooms under the sky: what each kind of them is made of, and how one goes about in it. */
class OutdoorsTest {

    private static Outdoors room(Site.Style style, int from) {
        return (Outdoors) Layout.of(LayoutTest.site(Site.Size.FIELD, style, style == Site.Style.SWAMP, from));
    }

    private static long count(Layout l, String... names) {
        return l.copies.stream().filter(c -> List.of(names).stream().anyMatch(n -> c.piece().startsWith(n))).count();
    }

    @Test
    void oneComesUponSomethingEverywhere() {
        // over a few rooms of a kind there is much more to see than in any one of them
        for (Site.Style style : new Site.Style[]{Site.Style.GRAVEYARD, Site.Style.RUINS, Site.Style.SWAMP}) {
            Set<String> seen = new HashSet<>();
            int most = 0;
            for (int i = 0; i < 6; i++) {
                Set<String> here = new HashSet<>();
                for (Layout.Copy c : room(style, 1000 * i).copies) here.add(c.piece());
                seen.addAll(here);
                most = Math.max(most, here.size());
                assertTrue(here.size() > 25, style + " " + i + ": " + here);
            }
            assertTrue(seen.size() > most * 1.2, style + ": " + seen.size() + " pieces in all, " + most + " in one");
        }
    }

    @Test
    void waysAreFreeOfWhatStandsAbout() {
        for (int i = 0; i < 4; i++) {
            Outdoors l = room(i % 2 == 0 ? Site.Style.GRAVEYARD : Site.Style.RUINS, 500 * i);
            Ground g = l.ground();
            Ground.Feel f = new Ground.Feel();
            int trodden = 0, high = 0;
            for (double x = -l.half + 3; x < l.half - 3; x += 0.9) {
                for (double z = -l.half + 3; z < l.half - 3; z += 0.9) {
                    if (l.land.trodden(x, z) < 0.999 || l.land.built(x, z)) continue;
                    trodden++;
                    g.near(f, x - 1, g.lowest, z - 1, x + 1, g.highest, z + 1);
                    if (g.under(f, x, z, l.height(x, z) + 1.7, g.lowest, Motion.FOOT) && f.height > l.height(x, z) + Motion.STEP) high++;
                }
            }
            assertTrue(trodden > 300 && high < trodden * 0.06, high + " of " + trodden + " places on the ways of " + l.site + " are built on");
        }
    }

    @Test
    void whoeverStaysOnTheWaysOfASwampKeepsTheirFeetDry() {
        for (int i = 0; i < 3; i++) {
            Outdoors l = room(Site.Style.SWAMP, 700 * i);
            assertTrue(count(l, "deck", "platform") > 4, l.site + ": planks over the water");
            Ground g = l.ground();
            Ground.Feel f = new Ground.Feel();
            // from one plank to the next one stands on wood, above the water
            for (Layout.Copy c : l.copies) {
                if (!c.piece().startsWith("deck") && !c.piece().startsWith("platform")) continue;
                g.near(f, c.x() - 1, g.lowest, c.z() - 1, c.x() + 1, g.highest, c.z() + 1);
                assertTrue(g.under(f, c.x(), c.z(), 2, g.lowest, Motion.FOOT) && f.height > 0.05, c + " lies under water");
            }
        }
    }

    @Test
    void whatIsBeyondTheWallIsBeyondTheWall() {
        for (Site s : new Site[]{Site.GATEHOUSE, room(Site.Style.GRAVEYARD, 3).site, room(Site.Style.SWAMP, 3).site}) {
            Outdoors l = (Outdoors) Layout.of(s);
            for (Layout.Copy c : l.beyond) assertTrue(Math.max(Math.abs(c.x()), Math.abs(c.z())) > l.half, c + " stands in the room");
            // and nobody gets there, but a shot does
            assertTrue(l.ground().minX > -l.half - 25 && l.beyond.size() > 50);
        }
    }
}
