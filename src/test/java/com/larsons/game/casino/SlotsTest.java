package com.larsons.game.casino;

import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static com.larsons.game.casino.Reels.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A slot machine: one player at a time, the bet taken as the handle is pulled, the machine's limits, the lines that
 * pay paid once the reels have landed, getting up while they turn, running out, the host stopping mid-spin - and,
 * over many spins, about what the theme returns.
 */
class SlotsTest {

    private static Slots machine(int theme) {
        return new Slots("slots_07", "Slot machine 7", theme, 1, 10, new SplittableRandom(3));
    }

    private static void land(Slots m, RouletteTest.Bank b) {
        for (double s = 0; s < m.length() + 0.1; s += 0.05) m.update(0.05, b);
        assertEquals(Slots.Phase.IDLE, m.phase());
    }

    @Test
    void oneAtATimeWithALineToPlay() {
        RouletteTest.Bank b = new RouletteTest.Bank().with(1, 100).with(2, 100).with(3, 0);
        Slots m = machine(0);
        assertEquals("Slot machine 7 needs at least 1 token to play (one line at its smallest bet).", m.sit(3, b));
        assertNull(m.sit(1, b));
        assertNull(m.sit(1, b), "sitting down again: still there");
        assertEquals("Someone is playing Slot machine 7.", m.sit(2, b));
        assertTrue(m.playing(1));
        assertFalse(m.playing(2));
        m.leave(1, b);
        assertEquals(0, m.player());
        assertNull(m.sit(2, b));
        assertEquals("Sit down at Slot machine 7 first.", m.spin(1, 1, 1, 1, b));
    }

    @Test
    void theBetIsTakenAsTheHandleIsPulledAndPaidAsTheReelsLand() {
        RouletteTest.Bank b = new RouletteTest.Bank().with(1, 100);
        Slots m = machine(0);
        Theme t = m.theme();
        assertNull(m.sit(1, b));
        int[] sevens = ReelsTest.middle(t, SEVEN, SEVEN, SEVEN);
        m.rig(sevens);
        int[] was = m.stops();
        assertNull(m.spin(1, 2, 3, 41, b));
        assertEquals(94, b.tokens(1), "3 lines at 2");
        assertEquals(Slots.Phase.SPINNING, m.phase());
        assertArrayEquals(sevens, m.stops());
        assertArrayEquals(was, m.from(), "where the reels stood");
        assertEquals(41, m.heard());
        assertEquals(0, m.won(), "nothing paid before the reels land");
        assertTrue(teased(t, sevens, 3));
        assertEquals(length(true), m.length(), 1e-12);
        assertEquals("The reels are still turning.", m.spin(1, 2, 3, 42, b));
        assertEquals(94, b.tokens(1));
        m.update(length(true) - 0.1, b);
        assertEquals(Slots.Phase.SPINNING, m.phase());
        m.update(0.2, b);
        assertEquals(Slots.Phase.IDLE, m.phase());
        long expect = paid(wins(t, sevens, 3), 2);
        assertTrue(expect >= 2000, "three sevens on the middle line: 1,000 times 2");
        assertEquals(expect, m.won());
        assertEquals(94 + expect, b.tokens(1));
        assertEquals(expect - 6, b.net.get(1));
        assertEquals("", b.said.get(0), "the machine's own screen shows the spin");
        assertEquals("P1 wins " + Slots.tokens(expect) + " (three sevens)", m.news());
        assertEquals("P1 hits three sevens on Slot machine 7: " + Slots.tokens(expect) + "!", m.takeShout());
        assertNull(m.takeShout(), "once");
        assertEquals(1, m.spins());
        assertEquals(1, m.played());
    }

    @Test
    void aSpinWithinTheMachinesLimits() {
        RouletteTest.Bank b = new RouletteTest.Bank().with(1, 30);
        Slots m = new Slots("slots_20", "Slot machine 20", 2, 5, 50, new SplittableRandom(1));
        assertNull(m.sit(1, b));
        assertEquals("The smallest bet on a line at Slot machine 20 is 5 tokens.", m.spin(1, 4, 1, 1, b));
        assertEquals("The most on a line at Slot machine 20 is 50 tokens.", m.spin(1, 60, 1, 2, b));
        assertEquals("Play one to 5 lines.", m.spin(1, 5, 0, 3, b));
        assertEquals("Play one to 5 lines.", m.spin(1, 5, 6, 4, b));
        assertEquals("That spin takes 50 tokens: you have 30 tokens.", m.spin(1, 10, 5, 5, b));
        assertEquals(30, b.tokens(1), "nothing taken");
        assertEquals(Slots.Phase.IDLE, m.phase());
        assertEquals(5, m.heard(), "each ask heard all the same");
        assertNull(m.spin(1, 5, 5, 6, b));
        assertEquals(5, b.tokens(1));
    }

    @Test
    void gettingUpWhileTheReelsTurn() {
        RouletteTest.Bank b = new RouletteTest.Bank().with(1, 100).with(2, 100);
        Slots m = machine(3);
        Theme t = m.theme();
        assertNull(m.sit(1, b));
        int[] stars = ReelsTest.middle(t, STAR, STAR, STAR);
        m.rig(stars);
        assertNull(m.spin(1, 1, 1, 1, b));
        m.leave(1, b);
        assertTrue(m.gone());
        assertFalse(m.playing(1));
        assertEquals("Wait a moment: Slot machine 7's reels are still turning.", m.sit(2, b));
        assertEquals("Sit down at Slot machine 7 first.", m.spin(1, 1, 1, 2, b));
        land(m, b);
        assertEquals(99 + 250, b.tokens(1), "landed all the same, and paid");
        assertEquals("Won 249 tokens at Slot machine 7 (three stars)", b.said.get(0), "told: they got up");
        assertEquals(0, m.player(), "the stool free once it has");
        assertNull(m.sit(2, b));
    }

    @Test
    void outOfTokensAfterASpin() {
        RouletteTest.Bank b = new RouletteTest.Bank().with(1, 3);
        Slots m = machine(0);
        Theme t = m.theme();
        assertNull(m.sit(1, b));
        m.rig(ReelsTest.middle(t, BLANK, BLANK, BLANK));
        assertNull(m.spin(1, 3, 1, 1, b));
        land(m, b);
        assertEquals(0, b.tokens(1));
        assertEquals(java.util.List.of(1), m.takeStood());
        assertEquals(0, m.player());
        assertTrue(m.takeStood().isEmpty());
    }

    @Test
    void theHostStoppingMidSpinGivesTheBetBack() {
        RouletteTest.Bank b = new RouletteTest.Bank().with(1, 50);
        Slots m = machine(1);
        assertNull(m.sit(1, b));
        assertNull(m.spin(1, 4, 5, 1, b));
        assertEquals(30, b.tokens(1));
        m.refundAll(b);
        assertEquals(50, b.tokens(1));
        m.update(10, b);
        assertEquals(50, b.tokens(1), "and never paid after");
        // a spin that has landed is not given back
        assertNull(m.spin(1, 4, 5, 2, b));
        land(m, b);
        long after = b.tokens(1);
        m.refundAll(b);
        assertEquals(after, b.tokens(1));
    }

    @Test
    void overManySpinsAboutWhatTheThemeReturns() {
        for (int theme = 0; theme < THEMES.size(); theme++) {
            RouletteTest.Bank b = new RouletteTest.Bank().with(1, Long.MAX_VALUE / 4);
            Slots m = new Slots("slots_01", "Slot machine 1", theme, 1, 10, new SplittableRandom(theme * 31 + 7));
            assertNull(m.sit(1, b));
            long before = b.tokens(1), spins = 60_000;
            for (int i = 0; i < spins; i++) {
                assertNull(m.spin(1, 1, 5, i, b));
                m.update(m.length() + 0.01, b);
            }
            double back = (b.tokens(1) - before + 5.0 * spins) / (5.0 * spins);
            // (a few standard deviations of the jumpiest theme over this many spins)
            assertEquals(rtp(m.theme()), back, 0.12, m.theme().name());
        }
    }
}
