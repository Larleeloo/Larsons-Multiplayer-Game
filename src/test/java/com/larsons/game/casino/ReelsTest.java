package com.larsons.game.casino;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.larsons.game.casino.Reels.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The slot machines' reels: what each theme returns, the lines across the window, what a line pays (its best pay
 * only, cherries from the left), which theme a machine has, and the look of a spin - landing exactly where the host
 * drew, never jumping while it can be seen.
 */
class ReelsTest {

    /** Stops that put {@code a}, {@code b}, {@code c} in the middle row of theme {@code t}'s three reels. */
    static int[] middle(Theme t, int a, int b, int c) {
        return new int[]{stopOf(t, a, 0), stopOf(t, b, 0), stopOf(t, c, 0)};
    }

    /** The {@code n}th stop (from 0) showing {@code symbol} on theme {@code t}'s strip. */
    static int stopOf(Theme t, int symbol, int n) {
        for (int s = 0; s < t.stops(); s++) if (t.symbol(s) == symbol && n-- == 0) return s;
        throw new AssertionError(name(symbol) + " is not on " + t.name() + "'s strip");
    }

    @Test
    void everyThemeReturnsAbout95() {
        // (worked out the same way while the themes were tuned)
        double[] expected = {0.95135, 0.95313, 0.95188, 0.94975, 0.94975};
        assertEquals(5, THEMES.size());
        for (int i = 0; i < THEMES.size(); i++) {
            Theme t = THEMES.get(i);
            double rtp = rtp(t);
            assertEquals(expected[i], rtp, 5e-5, t.name());
            assertTrue(rtp > 0.94 && rtp < 0.96, t.name() + " returns " + rtp);
        }
    }

    @Test
    void everyLineReturnsTheSame() {
        // every stop as likely as any other, so each line - straight or crooked - returns what the middle one does
        for (Theme t : THEMES) {
            int n = t.stops();
            for (int line = 0; line < LINES; line++) {
                long back = 0;
                for (int a = 0; a < n; a++) {
                    for (int b = 0; b < n; b++) {
                        for (int c = 0; c < n; c++) {
                            for (Win w : wins(t, new int[]{a, b, c}, LINES)) if (w.line() == line) back += w.times();
                        }
                    }
                }
                assertEquals(rtp(t), back / ((double) n * n * n), 1e-12, t.name() + " line " + (line + 1));
            }
        }
    }

    @Test
    void theLinesCrossTheWindowInOrder() {
        int[][] rows = {{1, 1, 1}, {0, 0, 0}, {2, 2, 2}, {0, 1, 2}, {2, 1, 0}};
        for (int l = 0; l < LINES; l++) for (int r = 0; r < REELS; r++) assertEquals(rows[l][r], row(l, r));
        // the middle row shows the stop itself, the top the one before, the bottom the one after
        Theme t = theme(2);
        int[] stops = {4, 0, t.stops() - 1};
        for (int r = 0; r < REELS; r++) {
            assertEquals(t.symbol(stops[r] - 1), shown(t, stops, r, 0));
            assertEquals(t.symbol(stops[r]), shown(t, stops, r, 1));
            assertEquals(t.symbol(stops[r] + 1), shown(t, stops, r, 2));
        }
        assertEquals(t.symbol(t.stops() - 1), shown(t, stops, 1, 0), "round the reel");
        assertEquals(t.symbol(0), shown(t, stops, 2, 2), "round the reel");
    }

    @Test
    void aLinePaysItsBestPayOnly() {
        Theme sevens = THEMES.get(0);
        assertEquals("777", sevens.name());
        assertEquals(List.of(new Win(0, 0, 1000)), wins(sevens, middle(sevens, SEVEN, SEVEN, SEVEN), 1));
        // three cherries: their 40 alone, not the two and the one as well
        int[] cherries = middle(sevens, CHERRY, CHERRY, CHERRY);
        assertEquals(40, wins(sevens, cherries, 1).get(0).times());
        assertEquals(40 * 3, paid(wins(sevens, cherries, 1), 3));
        // any three bars, mixed
        assertEquals(12, wins(sevens, middle(sevens, BAR, TRIPLE_BAR, DOUBLE_BAR), 1).get(0).times());
        assertEquals(30, wins(sevens, middle(sevens, BAR, BAR, BAR), 1).get(0).times());
        // cherries count from the left only
        assertEquals(6, wins(sevens, middle(sevens, CHERRY, CHERRY, BLANK), 1).get(0).times());
        assertEquals(3, wins(sevens, middle(sevens, CHERRY, BLANK, CHERRY), 1).get(0).times());
        assertTrue(wins(sevens, middle(sevens, BLANK, CHERRY, CHERRY), 1).isEmpty());
        assertTrue(wins(sevens, middle(sevens, SEVEN, SEVEN, BAR), 1).isEmpty());
    }

    @Test
    void onlyTheLinesPlayedPay() {
        Theme stars = THEMES.get(3);
        // three stars along the top row: the second line
        int[] top = {stopOf(stars, STAR, 0) + 1, stopOf(stars, STAR, 1) + 1, stopOf(stars, STAR, 0) + 1};
        for (int r = 0; r < REELS; r++) assertEquals(STAR, shown(stars, top, r, 0));
        assertTrue(wins(stars, top, 1).stream().noneMatch(w -> w.line() == 1), "one line: the middle row only");
        Win w = wins(stars, top, 2).stream().filter(x -> x.line() == 1).findFirst().orElseThrow();
        assertEquals(250, w.times());
        assertEquals("three stars", stars.pays().get(w.pay()).says());
    }

    @Test
    void whatThePaysSay() {
        Theme sevens = THEMES.get(0);
        assertEquals("three sevens", sevens.pays().get(0).says());
        assertEquals("any three bars", sevens.pays().get(5).says());
        assertEquals("two cherries", sevens.pays().get(6).says());
        assertEquals("a cherry", sevens.pays().get(7).says());
        for (Theme t : THEMES) {
            for (int i = 1; i < t.pays().size(); i++) {
                assertTrue(t.pays().get(i - 1).times() > t.pays().get(i).times(), t.name() + ": the most first");
            }
            assertEquals(t.pays().get(0).times(), t.top());
            // the rarest symbol is the top pay's, once on the strip
            assertEquals(t.pays().get(0).symbols()[0], t.symbols()[0], t.name());
        }
    }

    @Test
    void eachMachineHasTheThemeItsLabelNames() {
        assertEquals(3, themeOf("Slot machine 7 (Lucky Stars)", "slots_07"));
        assertEquals(0, themeOf("Slot machine 12 (777)", "slots_12"));
        assertEquals(4, themeOf("Slot machine 1 (gold rush)", "slots_01"));
        assertEquals(1, themeOf("Slot machine 2 (Jackpot)", "slots_02"));
        // a label that names none: by the machine's number
        assertEquals(0, themeOf("Slot machine 1", "slots_01"));
        assertEquals(2, themeOf("Slot machine 8 (Bananas)", "slots_08"));
    }

    @Test
    void theReelsLandWhereTheHostDrew() {
        for (boolean teased : new boolean[]{false, true}) {
            for (int reel = 0; reel < REELS; reel++) {
                Reel before = reel(reel, 7, 3, 0, teased);
                assertEquals(7, before.position(), 1e-12);
                assertEquals(0, before.blur());
                double lands = landsAt(reel, teased);
                Reel past = reel(reel, 7, 3, lands, teased);
                assertEquals(3 - OVER, past.position(), 1e-9, "just past its stop");
                for (double t : new double[]{lands + SETTLE, length(teased), length(teased) + 3}) {
                    Reel r = reel(reel, 7, 3, t, teased);
                    assertEquals(3, r.position(), 1e-9);
                    assertEquals(0, r.blur());
                }
                assertTrue(lands + SETTLE <= length(teased));
            }
        }
        // left to right, the third later when teased
        assertTrue(landsAt(0, false) < landsAt(1, false) && landsAt(1, false) < landsAt(2, false));
        assertEquals(landsAt(2, false) + TEASE, landsAt(2, true), 1e-12);
        assertEquals(landsAt(0, false), landsAt(0, true), 1e-12);
        assertTrue(length(false) > 2 && length(false) < 2.5, "a spin of " + length(false) + " s");
    }

    @Test
    void aReelNeverJumpsWhileItCanBeSeen() {
        double dt = 1 / 240.0;
        for (boolean teased : new boolean[]{false, true}) {
            for (int reel = 0; reel < REELS; reel++) {
                for (int[] fromTo : new int[][]{{0, 0}, {5, 6}, {6, 5}, {19, 0}, {0, 19}}) {
                    Reel was = reel(reel, fromTo[0], fromTo[1], 0, teased);
                    boolean blurred = false;
                    for (double t = dt; t < length(teased) + 0.1; t += dt) {
                        Reel r = reel(reel, fromTo[0], fromTo[1], t, teased);
                        assertTrue(r.blur() >= 0 && r.blur() <= 1);
                        double moved = r.position() - was.position();
                        if (r.blur() < 1 || was.blur() < 1) {
                            // seen: no faster than a reel turns, and only down the window but for the wind back and
                            // the settle
                            assertTrue(Math.abs(moved) <= SPEED * dt * 1.01 + 1e-9,
                                    "reel " + reel + " at " + t + " moved " + moved);
                        }
                        blurred |= r.blur() == 1;
                        was = r;
                    }
                    assertTrue(blurred, "all blur at full speed");
                }
            }
        }
    }

    @Test
    void theThirdReelTurnsLongerForABigWin() {
        Theme sevens = THEMES.get(0);
        assertTrue(teased(sevens, middle(sevens, SEVEN, SEVEN, BLANK), 1));
        assertTrue(teased(sevens, middle(sevens, TRIPLE_BAR, TRIPLE_BAR, CHERRY), 1));
        assertFalse(teased(sevens, middle(sevens, BAR, BAR, BLANK), 1), "bars pay 30: no wait");
        assertFalse(teased(sevens, middle(sevens, SEVEN, BAR, BLANK), 5));
        // a pair on the top row teases only with that line played
        int[] top = {stopOf(sevens, SEVEN, 0) + 1, stopOf(sevens, SEVEN, 0) + 1, stopOf(sevens, BLANK, 0)};
        boolean middleRow = shown(sevens, top, 0, 1) == shown(sevens, top, 1, 1)
                && shown(sevens, top, 0, 1) == SEVEN;
        assertFalse(middleRow);
        assertFalse(teased(sevens, top, 1));
        assertTrue(teased(sevens, top, 2));
        assertTrue(length(true) > length(false) + 1);
    }
}
