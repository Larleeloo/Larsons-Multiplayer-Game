package com.larsons.game.casino;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A roulette table: sitting down, the clock that starts with the first chip, the table's limits, what each bet
 * pays, last bets, more time, getting up before and during a spin, the same again and double, running out.
 */
class RouletteTest {

    static final int RED = Wheel.FIRST_OUTSIDE + 8, BLACK = Wheel.FIRST_OUTSIDE + 9, ODD = Wheel.FIRST_OUTSIDE + 10;

    /** Accounts as plain numbers, every spin's outcome kept (what each player was given back less what they bet). */
    static final class Bank implements Holdem.Bank {
        final Map<Integer, Long> tokens = new HashMap<>();
        final Map<Integer, Long> net = new HashMap<>();
        final List<String> said = new ArrayList<>();

        Bank with(int player, long n) {
            tokens.put(player, n);
            return this;
        }

        @Override
        public long tokens(int player) {
            return tokens.getOrDefault(player, 0L);
        }

        @Override
        public void take(int player, long amount) {
            assertTrue(amount > 0 && amount <= tokens(player), "took " + amount + " of " + tokens(player));
            tokens.merge(player, -amount, Long::sum);
        }

        @Override
        public void give(int player, long amount) {
            assertTrue(amount > 0);
            tokens.merge(player, amount, Long::sum);
        }

        @Override
        public void hand(int player, long put, long won, String why) {
            net.merge(player, won - put, Long::sum);
            said.add(why);
        }

        @Override
        public String name(int player) {
            return "P" + player;
        }
    }

    private static Roulette table() {
        return new Roulette("roulette_1", "Roulette table 1", 1, 100, new SplittableRandom(5));
    }

    private static void run(Roulette t, Bank b, double seconds) {
        for (double s = 0; s < seconds; s += 0.05) t.update(0.05, b);
    }

    /** Through the spin and the results, to the table open again. */
    private static void spinOut(Roulette t, Bank b) {
        run(t, b, Roulette.BET_TIME + 3 * Roulette.MORE_TIME * Roulette.SEATS);
        assertEquals(Roulette.Phase.OPEN, t.phase());
    }

    @Test
    void sittingDownNeedsTheSmallestBet() {
        Bank b = new Bank().with(1, 4).with(2, 50).with(3, 50);
        Roulette t = new Roulette("roulette_2", "Roulette table 2", 5, 500, new SplittableRandom(1));
        assertEquals("Roulette table 2 needs at least 5 tokens to play (its smallest bet).", t.sit(1, 0, b));
        assertNull(t.sit(2, 0, b));
        assertEquals("That seat is taken.", t.sit(3, 0, b));
        assertNotNull(t.sit(3, Roulette.SEATS, b));
        assertNull(t.sit(2, 3, b), "already sitting: nothing to do");
        assertEquals(0, t.seatOf(2));
        assertNull(t.sit(3, 4, b));
        assertEquals(4, t.seatOf(3));
        assertFalse(t.empty());
    }

    @Test
    void theClockStartsWithTheFirstChipAndStopsWhenTheyAreAllTakenBack() {
        Bank b = new Bank().with(1, 100);
        Roulette t = table();
        assertNull(t.sit(1, 2, b));
        run(t, b, 120);
        assertEquals(Roulette.Phase.OPEN, t.phase(), "no clock till a chip is down");
        assertNull(t.bet(1, RED, 5, 1, b));
        assertEquals(95, b.tokens(1), "taken as it goes down");
        assertEquals(Roulette.Phase.BETTING, t.phase());
        assertEquals(Roulette.BET_TIME, t.left(), 1e-9);
        assertEquals(Roulette.BET_TIME, t.length(), 1e-9);
        assertEquals("P1 bets 5 on red", t.news());
        assertEquals(1, t.seat(2).heard);
        run(t, b, 10);
        assertEquals(Roulette.BET_TIME - 10, t.left(), 0.1);
        assertNull(t.take(1, RED, 0, 2, b));
        assertEquals(100, b.tokens(1), "given back");
        assertEquals(Roulette.Phase.OPEN, t.phase());
        assertEquals(2, t.seat(2).heard);
    }

    @Test
    void betsKeepToTheTablesLimits() {
        Bank b = new Bank().with(1, 1000).with(2, 20);
        Roulette t = new Roulette("roulette_2", "Roulette table 2", 5, 500, new SplittableRandom(1));
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        assertEquals("The smallest bet at Roulette table 2 is 5 tokens.", t.bet(1, RED, 3, 1, b));
        assertNull(t.bet(1, RED, 600, 2, b));
        assertEquals(500, t.seat(0).bets.get(RED), "kept to the most on one spot");
        assertEquals(500, b.tokens(1));
        assertEquals("The most on one bet at Roulette table 2 is 500 tokens.", t.bet(1, RED, 5, 3, b));
        assertEquals("You have only 20 tokens.", t.bet(2, 17, 50, 1, b));
        assertEquals("That isn't a place to bet.", t.bet(2, 999, 5, 2, b));
        assertNull(t.bet(2, 17, 10, 3, b));
        // what is left on a spot must still be a bet the table takes: taking 7 of 10 takes all 10
        assertNull(t.take(2, 17, 7, 4, b));
        assertTrue(t.seat(1).bets.isEmpty());
        assertEquals(20, b.tokens(2));
        assertNull(t.bet(2, 17, 10, 5, b));
        assertNull(t.take(2, 17, 5, 6, b));
        assertEquals(5, t.seat(1).bets.get(17));
        assertEquals(15, b.tokens(2));
    }

    @Test
    void oneNumberPaysThirtyFiveToOneAndRedOneToOne() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        t.rig(32);
        assertNull(t.bet(1, 32, 2, 1, b));
        assertNull(t.bet(1, BLACK, 10, 2, b));
        assertNull(t.bet(2, RED, 5, 1, b));
        assertNull(t.bet(2, Wheel.covering(14, 17), 3, 2, b));
        assertNull(t.done(1, true, b));
        assertNull(t.done(2, true, b));
        t.update(0.05, b);
        assertEquals(Roulette.Phase.SPINNING, t.phase(), "everyone done: no more bets at once");
        assertEquals(32, t.result());
        assertEquals(1, t.spins());
        assertEquals("No more bets: the ball is rolling.", t.bet(1, RED, 5, 3, b));
        assertEquals("No more bets: the ball is rolling.", t.take(1, BLACK, 0, 4, b));
        run(t, b, Roulette.SPIN_TIME + 0.1);
        assertEquals(Roulette.Phase.RESULTS, t.phase());
        // 2 on 32 gives back 72; 10 on black is lost
        assertEquals(100 - 12 + 72, b.tokens(1));
        assertEquals(72, t.seat(0).won);
        // 5 on red gives back 10; the split is lost
        assertEquals(100 - 8 + 10, b.tokens(2));
        assertEquals(60, b.net.get(1));
        assertEquals(2, b.net.get(2));
        assertTrue(b.said.contains("Won 60 tokens at Roulette table 1 (32 red)"), b.said.toString());
        assertTrue(b.said.contains("Won 2 tokens at Roulette table 1 (32 red)"), b.said.toString());
        assertEquals(List.of(32), t.history());
        assertTrue(t.news().startsWith("32 red"), t.news());
        assertTrue(t.news().contains("P1 and P2 win"), t.news());
        run(t, b, Roulette.RESULTS + 0.1);
        assertEquals(Roulette.Phase.OPEN, t.phase());
        assertTrue(t.seat(0).bets.isEmpty(), "the layout cleared for the next spin");
        assertEquals(0, t.seat(0).won);
    }

    @Test
    void theZerosLoseEveryOutsideBet() {
        Bank b = new Bank().with(1, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        t.rig(Wheel.DOUBLE_ZERO);
        t.bet(1, RED, 10, 1, b);
        t.bet(1, BLACK, 10, 2, b);
        t.bet(1, Wheel.FIRST_OUTSIDE, 10, 3, b);
        t.bet(1, Wheel.covering(0, Wheel.DOUBLE_ZERO), 1, 4, b);
        t.done(1, true, b);
        run(t, b, Roulette.SPIN_TIME + 0.2);
        assertEquals(100 - 31 + 18, b.tokens(1), "only the split 0/00 wins (17 to 1)");
        assertTrue(b.said.contains("Lost 13 tokens at Roulette table 1"), b.said.toString());
        assertTrue(t.news().startsWith("00 green"), t.news());
    }

    @Test
    void lastBetsOnceEveryoneWhoHasBetIsDone() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        t.bet(1, RED, 5, 1, b);
        t.done(1, true, b);
        t.update(0.05, b);
        assertEquals(Roulette.Phase.BETTING, t.phase(), "the other player may still want to bet");
        assertEquals(Roulette.LAST_CALL, t.left(), 0.06);
        assertEquals("Last bets!", t.news());
        // a chip from the other: their clock is the same last few seconds; then everyone is done, and it spins
        t.bet(2, ODD, 5, 1, b);
        assertTrue(t.left() <= Roulette.LAST_CALL);
        t.done(2, true, b);
        t.update(0.05, b);
        assertEquals(Roulette.Phase.SPINNING, t.phase());
    }

    @Test
    void moreTimeAskedIsNotCutShortByLastBets() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        t.bet(1, RED, 5, 1, b);
        t.done(1, true, b);
        t.update(0.05, b);
        assertEquals(Roulette.LAST_CALL, t.left(), 0.06, "last bets");
        // the other asks for more time: theirs, the last bets not called again over it
        assertNull(t.moreTime(2, b));
        run(t, b, 1);
        assertEquals(Roulette.LAST_CALL + Roulette.MORE_TIME - 1, t.left(), 0.2);
        // and asking before the others are done: last bets never cut it short
        Roulette u = table();
        u.sit(1, 0, b);
        u.sit(2, 1, b);
        u.bet(1, RED, 5, 1, b);
        assertNull(u.moreTime(2, b));
        u.done(1, true, b);
        run(u, b, 1);
        assertEquals(Roulette.BET_TIME + Roulette.MORE_TIME - 1, u.left(), 0.2);
        // until they are done too: then the ball is spun
        u.done(2, true, b);
        u.update(0.05, b);
        assertEquals(Roulette.Phase.SPINNING, u.phase());
    }

    @Test
    void theClockRunningOutSpinsTheBetsDown() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        t.bet(1, RED, 5, 1, b);
        run(t, b, Roulette.BET_TIME - 1);
        assertEquals(Roulette.Phase.BETTING, t.phase());
        run(t, b, 1.2);
        assertEquals(Roulette.Phase.SPINNING, t.phase());
    }

    @Test
    void moreTimeTwiceASpin() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        assertEquals("The clock starts with the first bet: take your time.", t.moreTime(2, b));
        t.bet(1, RED, 5, 1, b);
        run(t, b, 20);
        assertNull(t.moreTime(2, b));
        assertEquals(Roulette.BET_TIME - 20 + Roulette.MORE_TIME, t.left(), 0.1);
        assertEquals("P2 asks for more time", t.news());
        assertNull(t.moreTime(2, b));
        assertEquals(Roulette.BET_TIME - 20 + 2 * Roulette.MORE_TIME, t.left(), 0.1);
        assertEquals(t.left(), t.length(), 0.1, "the clock's circle as long as the time left");
        assertEquals("You've had all the extra time there is this spin (2 times).", t.moreTime(2, b));
        assertNull(t.moreTime(1, b), "each player has their own");
        // the next spin: two more
        t.done(1, true, b);
        t.done(2, true, b);
        t.update(0.05, b);
        spinOut(t, b);
        assertEquals(0, t.seat(1).more);
    }

    @Test
    void gettingUpBeforeTheSpinGivesTheBetsBackAndAfterTheyRide() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        t.bet(1, RED, 10, 1, b);
        t.bet(2, RED, 5, 1, b);
        t.leave(1, b);
        assertEquals(100, b.tokens(1), "up before the spin: the bets back");
        assertEquals(-1, t.seatOf(1));
        assertEquals(0, t.seat(0).player);
        t.rig(3);
        t.done(2, true, b);
        t.update(0.05, b);
        assertEquals(Roulette.Phase.SPINNING, t.phase());
        t.leave(2, b);
        assertEquals(-1, t.seatOf(2), "up from the table");
        assertTrue(t.seat(1).left);
        assertEquals(2, t.seat(1).player, "the stool theirs till the spin is over: their chips are on it");
        assertEquals("That seat is taken.", t.sit(1, 1, b));
        assertEquals(95, b.tokens(2));
        run(t, b, Roulette.SPIN_TIME + 0.1);
        assertEquals(105, b.tokens(2), "the bet rode, and won");
        run(t, b, Roulette.RESULTS + 0.1);
        assertEquals(0, t.seat(1).player, "the stool free again");
        assertTrue(t.empty());
    }

    @Test
    void theSameAgainAndDouble() {
        Bank b = new Bank().with(1, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        assertEquals("You haven't bet here yet.", t.sameAgain(1, 1, b));
        assertEquals("Put some chips down first.", t.doubleUp(1, 2, b));
        t.rig(2);
        t.bet(1, RED, 5, 3, b);
        t.bet(1, 17, 2, 4, b);
        t.done(1, true, b);
        t.update(0.05, b);
        spinOut(t, b);
        assertEquals(93, b.tokens(1), "2 is black: both lost");
        assertNull(t.sameAgain(1, 5, b));
        assertEquals(Map.of(RED, 5L, 17, 2L), t.seat(0).bets);
        assertEquals(86, b.tokens(1));
        assertEquals(Roulette.Phase.BETTING, t.phase());
        assertNull(t.doubleUp(1, 6, b));
        assertEquals(Map.of(RED, 10L, 17, 4L), t.seat(0).bets);
        assertEquals(79, b.tokens(1));
        // all of it, or none: not enough left to double again
        b.tokens.put(1, 5L);
        assertEquals("That takes 14 tokens: you have 5 tokens.", t.doubleUp(1, 7, b));
        assertEquals(Map.of(RED, 10L, 17, 4L), t.seat(0).bets);
        assertNull(t.clear(1, 8, b));
        assertEquals(19, b.tokens(1));
        assertEquals("P1 takes their bets back", t.news());
        assertEquals(Roulette.Phase.OPEN, t.phase());
    }

    @Test
    void outOfTokensForTheSmallestBetGetsUp() {
        Bank b = new Bank().with(1, 3).with(2, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        t.rig(1);
        t.bet(1, 17, 3, 1, b);
        t.bet(2, 1, 1, 1, b);
        t.done(1, true, b);
        t.done(2, true, b);
        t.update(0.05, b);
        spinOut(t, b);
        assertEquals(0, b.tokens(1));
        assertEquals(List.of(1), t.takeStood());
        assertEquals(List.of(), t.takeStood());
        assertEquals(-1, t.seatOf(1));
        assertEquals(1, t.seatOf(2));
        assertEquals(135, b.tokens(2));
    }

    @Test
    void asManyBetsAsOnePlayerMayHave() {
        Bank b = new Bank().with(1, 1000);
        Roulette t = table();
        t.sit(1, 0, b);
        for (int spot = 0; spot < Roulette.MOST_SPOTS; spot++) assertNull(t.bet(1, spot, 1, spot + 1, b));
        assertEquals("That's as many bets as one player can have at once.", t.bet(1, RED, 1, 99, b));
        assertNull(t.bet(1, 3, 1, 100, b), "more on a spot already bet is fine");
    }

    @Test
    void theHostStoppingGivesEveryBetBack() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Roulette t = table();
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        t.bet(1, RED, 10, 1, b);
        t.bet(2, BLACK, 20, 1, b);
        t.done(1, true, b);
        t.done(2, true, b);
        t.update(0.05, b);
        t.leave(2, b);              // (riding the spin)
        t.refundAll(b);
        assertEquals(100, b.tokens(1));
        assertEquals(100, b.tokens(2));
    }

    @Test
    void everyTokenAccountedFor() {
        // many spins of random bets: each player's tokens are what they had, with what each spin gave and took
        Bank b = new Bank();
        Roulette t = new Roulette("roulette_1", "Roulette table 1", 1, 100, new SplittableRandom(11));
        SplittableRandom r = new SplittableRandom(4);
        for (int p = 1; p <= Roulette.SEATS; p++) {
            b.with(p, 2000);
            assertNull(t.sit(p, p - 1, b));
        }
        int ask = 0;
        for (int spin = 0; spin < 60; spin++) {
            for (int p = 1; p <= Roulette.SEATS; p++) {
                for (int n = r.nextInt(4); n > 0; n--) t.bet(p, r.nextInt(Wheel.spots().size()), 1 + r.nextInt(20), ++ask, b);
                if (r.nextInt(4) == 0) t.take(p, r.nextInt(Wheel.spots().size()), 0, ++ask, b);
                t.done(p, true, b);
            }
            t.update(0.05, b);
            if (t.phase() == Roulette.Phase.SPINNING) spinOut(t, b);
        }
        assertTrue(t.spins() >= 50, "nearly every round someone's chips are down: " + t.spins());
        assertEquals(Roulette.HISTORY, t.history().size());
        for (int p = 1; p <= Roulette.SEATS; p++) assertEquals(2000 + b.net.getOrDefault(p, 0L), b.tokens(p));
    }
}
