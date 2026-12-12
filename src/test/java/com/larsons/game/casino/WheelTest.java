package com.larsons.game.casino;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The double-zero wheel and its layout: the numbers round the wheel, every bet, what each pays, where each lies. */
class WheelTest {

    @Test
    void thirtyEightPocketsEachOnceRoundTheWheel() {
        Set<Integer> seen = new HashSet<>();
        for (int place = 0; place < Wheel.POCKETS; place++) {
            int p = Wheel.pocketAt(place);
            assertTrue(Wheel.real(p));
            assertTrue(seen.add(p), "pocket " + p + " twice");
            assertEquals(place, Wheel.placeOf(p));
        }
        assertEquals(0, Wheel.pocketAt(0), "the 0 at the top");
        assertEquals(Wheel.DOUBLE_ZERO, Wheel.pocketAt(Wheel.POCKETS / 2), "00 straight across from it");
        assertFalse(Wheel.real(-1));
        assertFalse(Wheel.real(Wheel.POCKETS));
    }

    @Test
    void eighteenRedEighteenBlackTwoGreen() {
        int[] n = new int[3];
        for (int p = 0; p < Wheel.POCKETS; p++) n[Wheel.colour(p)]++;
        assertArrayEquals(new int[]{2, 18, 18}, n);
        assertEquals("17 black", Wheel.describe(17));
        assertEquals("32 red", Wheel.describe(32));
        assertEquals("00 green", Wheel.describe(Wheel.DOUBLE_ZERO));
        assertEquals("0 green", Wheel.describe(0));
        // round the wheel the numbers take turns, red and black (the zeros between)
        for (int place = 0; place < Wheel.POCKETS; place++) {
            int a = Wheel.pocketAt(place), b = Wheel.pocketAt(place + 1);
            if (Wheel.colour(a) != Wheel.GREEN && Wheel.colour(b) != Wheel.GREEN) {
                assertNotEquals(Wheel.colour(a), Wheel.colour(b), a + " beside " + b);
            }
        }
    }

    @Test
    void everyBetOnTheLayoutOnceAndWhatItPays() {
        assertEquals(160, Wheel.spots().size(), "38 numbers, 62 splits, 14 streets and trios, 22 corners, the top line, "
                + "11 six lines, 3 columns, 3 dozens, 6 even-money bets");
        Set<Long> covers = new HashSet<>();
        for (Wheel.Spot s : Wheel.spots()) {
            assertSame(s, Wheel.spot(s.id()));
            assertTrue(covers.add(s.covers()), "two bets on " + s.name());
            int n = s.pockets().length;
            int wanted = switch (s.kind()) {
                case STRAIGHT -> 1;
                case SPLIT -> 2;
                case STREET, TRIO -> 3;
                case CORNER -> 4;
                case TOP_LINE -> 5;
                case SIX_LINE -> 6;
                case COLUMN, DOZEN -> 12;
                case EVEN_MONEY -> 18;
            };
            assertEquals(wanted, n, s.name());
            // a winning bet gives back what it would if the wheel had 36 numbers: the zeros are the house's edge
            // (the top line a little more of it: 6 to 1 on five numbers)
            assertEquals(s.kind() == Wheel.Kind.TOP_LINE ? 35 : 36, s.returns(1) * n, s.name());
            assertEquals(Wheel.covering(s.pockets()), s.id(), s.name());
            for (int p = 0; p < Wheel.POCKETS; p++) {
                boolean in = false;
                for (int q : s.pockets()) in |= q == p;
                assertEquals(in, s.wins(p), s.name() + " on " + p);
            }
            assertFalse(s.wins(-1), "no spin yet: nothing wins");
        }
        for (int p = 0; p < Wheel.POCKETS; p++) assertEquals(p, Wheel.covering(p), "the straight bets' numbers are their pockets'");
    }

    @Test
    void theOutsideBets() {
        Wheel.Spot red = Wheel.spot(Wheel.FIRST_OUTSIDE + 8), black = Wheel.spot(Wheel.FIRST_OUTSIDE + 9);
        assertEquals("Red", red.name());
        assertEquals("Black", black.name());
        for (int p = 1; p <= 36; p++) {
            assertEquals(Wheel.colour(p) == Wheel.RED, red.wins(p));
            assertEquals(Wheel.colour(p) == Wheel.BLACK, black.wins(p));
        }
        for (int zero : new int[]{0, Wheel.DOUBLE_ZERO}) {
            for (int k = 0; k < 12; k++) assertFalse(Wheel.spot(Wheel.FIRST_OUTSIDE + k).wins(zero), "the zeros lose every outside bet");
        }
        assertEquals("1st column (1 to 34)", Wheel.spot(Wheel.FIRST_OUTSIDE).name());
        assertTrue(Wheel.spot(Wheel.FIRST_OUTSIDE).wins(34));
        assertEquals("3rd dozen (25 to 36)", Wheel.spot(Wheel.FIRST_OUTSIDE + 5).name());
        assertEquals("1 to 18", Wheel.spot(Wheel.FIRST_OUTSIDE + 6).name());
        assertEquals("19 to 36", Wheel.spot(Wheel.FIRST_OUTSIDE + 11).name());
        assertEquals("Split 14 · 17", Wheel.spot(Wheel.covering(14, 17)).name());
        assertEquals("0 · 00 · 1 · 2 · 3", Wheel.numbers(Wheel.spot(Wheel.covering(0, Wheel.DOUBLE_ZERO, 1, 2, 3))));
    }

    @Test
    void aChipPutDownWhereABetsChipsLieGoesOnThatBet() {
        for (Wheel.Spot s : Wheel.spots()) {
            assertEquals(s.id(), Wheel.spotAt(s.u(), s.v()), s.name() + " at " + s.u() + ", " + s.v());
        }
        // a number's box, a little off its middle; off the layout altogether
        double[] c = Wheel.cell(20);
        assertEquals(20, Wheel.spotAt((c[0] + c[2]) / 2 + 0.2 * Wheel.CW, (c[1] + c[3]) / 2 - 0.2 * Wheel.CH));
        assertEquals(-1, Wheel.spotAt(0.01, 0.01));
        assertEquals(-1, Wheel.spotAt(0.99, 0.95));
    }

    @Test
    void numbersAndOutsideBetsHaveBoxes() {
        for (int p = 0; p < Wheel.POCKETS; p++) {
            double[] c = Wheel.cell(p);
            Wheel.Spot s = Wheel.spot(p);
            assertTrue(c[0] < s.u() && s.u() < c[2] && c[1] < s.v() && s.v() < c[3], "number " + p + "'s chips in its box");
            assertNull(Wheel.box(s));
        }
        for (int k = 0; k < 12; k++) {
            Wheel.Spot s = Wheel.spot(Wheel.FIRST_OUTSIDE + k);
            double[] b = Wheel.box(s);
            assertNotNull(b, s.name());
            assertTrue(b[0] < s.u() && s.u() < b[2] && b[1] < s.v() && s.v() < b[3], s.name() + "'s chips in its box");
        }
    }
}
