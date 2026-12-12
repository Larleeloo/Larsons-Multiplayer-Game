package com.larsons.game.casino;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** A hold'em table: ready-up, the blinds, the betting rules, side pots, ties, leaving and running out of time. */
class HoldemTest {

    /** Accounts as plain numbers. */
    static final class Bank implements Holdem.Bank {
        final Map<Integer, Long> tokens = new HashMap<>();
        final List<String> said = new ArrayList<>();
        final Map<Integer, Long> net = new HashMap<>();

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
            net.put(player, won - put);
            said.add(why);
        }

        @Override
        public String name(int player) {
            return "P" + player;
        }

        long total() {
            return tokens.values().stream().mapToLong(Long::longValue).sum();
        }
    }

    private static Holdem table() {
        return new Holdem("poker_1", "Table 1", 1, 2, new SplittableRandom(3));
    }

    private static void run(Holdem t, Bank b, double seconds) {
        for (double s = 0; s < seconds; s += 0.05) t.update(0.05, b);
    }

    /** Players 1..n in seats 0..n-1, all ready, the button set so that seat 0 gets it, and the hand dealt. */
    private static Holdem dealt(Bank b, int n, String deck) {
        Holdem t = table();
        for (int p = 1; p <= n; p++) {
            assertNull(t.sit(p, p - 1, b));
            assertNull(t.ready(p, true, b));
        }
        t.buttonBefore(n - 1);
        if (deck != null) t.stack(Cards.parseAll(deck));
        run(t, b, Holdem.COUNTDOWN + 0.2);
        assertEquals(Holdem.Phase.PLAYING, t.phase());
        return t;
    }

    private static int actorPlayer(Holdem t) {
        return t.actor() < 0 ? 0 : t.seat(t.actor()).player;
    }

    @Test
    void aHandBeginsOnlyOnceEveryoneSittingThereIsReady() {
        Bank b = new Bank().with(1, 100).with(2, 100).with(3, 100);
        Holdem t = table();
        assertNull(t.sit(1, 0, b));
        assertNull(t.ready(1, true, b));
        run(t, b, 5);
        assertEquals(Holdem.Phase.WAITING, t.phase(), "alone: no hand");
        assertNull(t.sit(2, 4, b));
        run(t, b, 5);
        assertEquals(Holdem.Phase.WAITING, t.phase(), "the second is not ready yet");
        assertNull(t.ready(2, true, b));
        run(t, b, 1);
        assertEquals(Holdem.Phase.COUNTDOWN, t.phase());
        assertNull(t.sit(3, 2, b));                  // someone new sits down: the countdown stops
        run(t, b, 0.2);
        assertEquals(Holdem.Phase.WAITING, t.phase());
        assertNull(t.ready(3, true, b));
        run(t, b, Holdem.COUNTDOWN + 0.5);
        assertEquals(Holdem.Phase.PLAYING, t.phase());
        assertEquals(1, t.hand());
        for (int i : new int[]{0, 2, 4}) {
            assertTrue(t.seat(i).inHand);
            assertTrue(Cards.real(t.seat(i).cards[0]) && Cards.real(t.seat(i).cards[1]));
            assertFalse(t.seat(i).ready, "ready again for the next hand, after this one");
        }
        assertEquals(3, b.total() == 300 - t.pot() ? 3 : -1);
        assertEquals(3, t.pot());                    // the blinds, 1 and 2
    }

    @Test
    void sittingDownTakesTheBigBlindAndAFreeSeat() {
        Bank b = new Bank().with(1, 1).with(2, 50).with(3, 50);
        Holdem t = table();
        assertNotNull(t.sit(1, 0, b), "1 token is less than the big blind");
        assertNull(t.sit(2, 0, b));
        assertNotNull(t.sit(3, 0, b), "taken");
        assertNotNull(t.sit(3, 9, b), "no such seat");
        assertNull(t.sit(3, 8, b));
        assertEquals(8, t.seatOf(3));
    }

    @Test
    void headsUpTheButtonIsTheSmallBlindAndActsFirst() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Holdem t = dealt(b, 2, null);
        assertEquals(0, t.button());
        assertEquals(1, t.seat(0).put, "the button posts the small blind");
        assertEquals(2, t.seat(1).put);
        assertEquals(1, actorPlayer(t), "and acts first before the flop");
        assertNull(t.act(1, Holdem.CALL, 0, b));
        assertEquals(2, actorPlayer(t), "the big blind may still raise");
        assertTrue(t.canRaise(1));
        assertNull(t.act(2, Holdem.CHECK, 0, b));
        run(t, b, Holdem.STREET_PAUSE + 0.1);
        assertEquals(Holdem.FLOP, t.street());
        assertEquals(3, t.board().length);
        assertEquals(2, actorPlayer(t), "after the flop, the big blind (not the button) acts first");
    }

    @Test
    void everyoneFoldingToABetGivesThePotAndTheBetBack() {
        Bank b = new Bank().with(1, 100).with(2, 100).with(3, 100);
        Holdem t = dealt(b, 3, null);
        // button seat 0 (P1), small blind P2, big blind P3: P1 first
        assertEquals(1, actorPlayer(t));
        assertNull(t.act(1, Holdem.RAISE, 10, b));
        assertNull(t.act(2, Holdem.FOLD, 0, b));
        assertNull(t.act(3, Holdem.FOLD, 0, b));
        assertEquals(Holdem.Phase.RESULTS, t.phase());
        assertEquals(103, b.tokens(1), "the blinds won, the raise back");
        assertEquals(99, b.tokens(2));
        assertEquals(98, b.tokens(3));
        assertEquals(300, b.total());
        assertTrue(t.seat(0).winner);
        assertFalse(t.seat(0).shown, "won without showing");
        assertEquals("P1 wins 5 tokens", t.news(), "the pot: the blinds and their own 2, the uncalled 8 back");
    }

    @Test
    void theBestHandWinsAtTheShowdown() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        // button P1 (seat 0); dealing starts with seat 1: P2 gets Kh Kd, P1 gets As Ad
        Holdem t = dealt(b, 2, "Kh As Kd Ad 2c 7s 8d 3h 2d Jc 2h 4s");
        assertNull(t.act(1, Holdem.RAISE, 6, b));
        assertNull(t.act(2, Holdem.CALL, 0, b));
        for (int street = 0; street < 3; street++) {
            run(t, b, Holdem.STREET_PAUSE + 0.1);
            assertNull(t.act(2, Holdem.CHECK, 0, b));
            assertNull(t.act(1, Holdem.CHECK, 0, b));
        }
        assertEquals(Holdem.Phase.RESULTS, t.phase());
        assertEquals(Holdem.SHOWDOWN, t.street());
        assertEquals(106, b.tokens(1));
        assertEquals(94, b.tokens(2));
        assertTrue(t.seat(0).shown && t.seat(1).shown);
        assertEquals(HandRank.PAIR, HandRank.kind(t.seat(0).hand));
        assertTrue(t.news().startsWith("P1 wins 12 tokens with pair of aces"), t.news());
        assertEquals(List.of("Won 6 tokens at Table 1 with a pair", "Lost 6 tokens at Table 1"), b.said);
    }

    @Test
    void anAllInForLessMakesASidePot() {
        Bank b = new Bank().with(1, 100).with(2, 100).with(3, 20);
        // button P1 (seat 0): dealt from seat 1. P3 (seat 2) gets the best hand, P2 (seat 1) the second best.
        //   seat1 c1, seat2 c1, seat0 c1, seat1 c2, seat2 c2, seat0 c2, burn, flop, burn, turn, burn, river
        Holdem t = dealt(b, 3, "Kh Ah 2c Kd Ad 7s 3c 9s 8d 4h 5c Jc 6c Qs");
        assertEquals(1, actorPlayer(t));
        assertNull(t.act(1, Holdem.CALL, 0, b));
        assertNull(t.act(2, Holdem.RAISE, 50, b));
        assertNull(t.act(3, Holdem.ALL_IN, 0, b));           // all in for 20: a call for less
        assertNull(t.act(1, Holdem.CALL, 0, b));
        // P2 and P1 bet on; P3 is all in
        for (int street = 0; street < 3; street++) {
            run(t, b, Holdem.STREET_PAUSE + 0.1);
            assertEquals(2, actorPlayer(t));
            assertNull(t.act(2, Holdem.CHECK, 0, b));
            assertNull(t.act(1, Holdem.CHECK, 0, b));
        }
        assertEquals(Holdem.Phase.RESULTS, t.phase());
        // main pot 3 x 20 = 60 to P3 (aces); side pot 2 x 30 = 60 to P2 (kings) over P1 (sevens-deuce)
        assertEquals(60, b.tokens(3));
        assertEquals(110, b.tokens(2));
        assertEquals(50, b.tokens(1));
        assertEquals(2, t.pots().size());
        assertEquals(60, t.pots().get(0).amount());
        assertEquals(List.of(2), t.pots().get(0).winners());
        assertEquals(List.of(1), t.pots().get(1).winners());
        assertEquals(220, b.total());
    }

    @Test
    void aTieSplitsThePotTheOddTokenToTheFirstLeftOfTheButton() {
        Bank b = new Bank().with(1, 100).with(2, 100).with(3, 100);
        // the board is a straight everyone plays
        Holdem t = dealt(b, 3, "2c 3d 2h 4c 3s 4d 8d 9s Ts Jh 7h Qc 6h Kd");
        assertNull(t.act(1, Holdem.CALL, 0, b));
        assertNull(t.act(2, Holdem.CALL, 0, b));
        assertNull(t.act(3, Holdem.CHECK, 0, b));
        run(t, b, Holdem.STREET_PAUSE + 0.1);
        assertNull(t.act(2, Holdem.RAISE, 3, b));            // P2 bets 3
        assertNull(t.act(3, Holdem.FOLD, 0, b));
        assertNull(t.act(1, Holdem.CALL, 0, b));
        for (int street = 0; street < 2; street++) {
            run(t, b, Holdem.STREET_PAUSE + 0.1);
            assertNull(t.act(2, Holdem.CHECK, 0, b));
            assertNull(t.act(1, Holdem.CHECK, 0, b));
        }
        assertEquals(Holdem.Phase.RESULTS, t.phase());
        // the pot: 2 + 2 + 2, and 3 + 3: 6 each
        assertEquals(1, t.pots().size());
        assertEquals(12, t.pots().get(0).amount());
        assertEquals(2, t.pots().get(0).winners().size());
        assertEquals(300, b.total());
        assertEquals(b.tokens(1), b.tokens(2));
        // now an odd pot: the small blind folds its 1, and the other two split 5
        Bank c = new Bank().with(1, 100).with(2, 100).with(3, 100);
        Holdem u = dealt(c, 3, "2c 3d 2h 4c 3s 4d 8d 9s Ts Jh 7h Qc 6h Kd");
        assertNull(u.act(1, Holdem.CALL, 0, c));
        assertNull(u.act(2, Holdem.FOLD, 0, c));
        assertNull(u.act(3, Holdem.CHECK, 0, c));
        for (int street = 0; street < 3; street++) {
            run(u, c, Holdem.STREET_PAUSE + 0.1);
            assertNull(u.act(3, Holdem.CHECK, 0, c));
            assertNull(u.act(1, Holdem.CHECK, 0, c));
        }
        assertEquals(Holdem.Phase.RESULTS, u.phase());
        assertEquals(300, c.total());
        assertEquals(5, u.pots().get(0).amount());
        assertEquals(List.of(2, 0), u.pots().get(0).winners(), "the board's straight: a tie, seat 2 first left of the button");
        assertEquals(101, c.tokens(3), "the odd token");
        assertEquals(100, c.tokens(1));
        assertEquals("P1 and P3 split 5 tokens, each with straight, king high", u.news());
    }

    @Test
    void aRaiseMustBeAtLeastTheLastRaise() {
        Bank b = new Bank().with(1, 100).with(2, 100).with(3, 100);
        Holdem t = dealt(b, 3, null);
        assertEquals(4, t.minRaiseTo(), "the big blind is 2: a raise goes to 4 at least");
        assertNull(t.act(1, Holdem.RAISE, 3, b));            // too little: made the least raise
        assertEquals(4, t.seat(0).bet);
        assertNull(t.act(2, Holdem.RAISE, 10, b));           // a raise of 6
        assertEquals(16, t.minRaiseTo());
        assertNull(t.act(3, Holdem.RAISE, 1000, b));          // more than they have: all in
        assertTrue(t.seat(2).allIn);
        assertEquals(100, t.seat(2).bet);
        assertEquals(0, b.tokens(3));
    }

    @Test
    void aShortAllInDoesNotOpenTheBettingAgain() {
        Bank b = new Bank().with(1, 100).with(2, 100).with(3, 13);
        Holdem t = dealt(b, 3, null);
        assertNull(t.act(1, Holdem.RAISE, 10, b));           // P1 raises to 10 (a raise of 8)
        assertNull(t.act(2, Holdem.CALL, 0, b));
        assertNull(t.act(3, Holdem.ALL_IN, 0, b));           // P3 all in to 13: a raise of 3, short of 8
        assertEquals(1, actorPlayer(t));
        assertFalse(t.canRaise(t.seatOf(1)), "P1 acted before the short raise: only call or fold");
        assertEquals("You can only call or fold now.", t.act(1, Holdem.RAISE, 40, b));
        assertNull(t.act(1, Holdem.CALL, 0, b));
        assertNull(t.act(2, Holdem.CALL, 0, b));
        run(t, b, Holdem.STREET_PAUSE + 0.1);
        assertEquals(Holdem.FLOP, t.street());
        assertTrue(t.canRaise(t.seatOf(2)), "a new round: open again");
    }

    @Test
    void outOfTimeChecksOrFolds() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Holdem t = dealt(b, 2, null);
        run(t, b, Holdem.TURN_TIME + 0.2);
        // P1 (the small blind) had 1 to call: folded
        assertEquals(Holdem.Phase.RESULTS, t.phase());
        assertTrue(t.seat(0).folded);
        assertTrue(t.news().startsWith("P2 wins"), t.news());
        assertEquals(101, b.tokens(2));
    }

    @Test
    void moreTimeAddsToTheClockTwiceAHand() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Holdem t = dealt(b, 2, null);
        assertEquals(Holdem.TURN_TIME, t.turnLength());
        assertNotNull(t.moreTime(2, b), "only on your own turn");
        run(t, b, Holdem.TURN_TIME - 5);
        assertEquals(1, actorPlayer(t), "still thinking");
        assertNull(t.moreTime(1, b));
        assertEquals(5 + Holdem.MORE_TIME, t.left(), 0.3);
        assertEquals(Holdem.TURN_TIME, t.turnLength(), "a clock that is not yet full again: its circle stays");
        assertTrue(t.news().contains("more time"), t.news());
        assertNull(t.moreTime(1, b));
        assertEquals(5 + 2 * Holdem.MORE_TIME, t.left(), 0.3);
        assertEquals(t.left(), t.turnLength(), 1e-9, "past a whole turn: the clock's circle is the time left");
        assertNotNull(t.moreTime(1, b), "twice a hand at most");
        assertEquals(Holdem.MORE_TIMES, t.seat(0).moreTime);
        // the time asked for is used up before the clock takes the turn
        run(t, b, 5 + 2 * Holdem.MORE_TIME - 1);
        assertEquals(1, actorPlayer(t));
        assertNull(t.act(1, Holdem.CALL, 0, b));
        assertEquals(Holdem.TURN_TIME, t.turnLength(), "the next turn: a plain clock again");
        assertEquals(Holdem.TURN_TIME, t.left(), 1e-9);
        // the next hand: asks again
        assertNull(t.act(2, Holdem.FOLD, 0, b));
        assertNull(t.ready(1, true, b));
        assertNull(t.ready(2, true, b));
        run(t, b, Holdem.RESULTS + Holdem.COUNTDOWN + 0.5);
        assertEquals(Holdem.Phase.PLAYING, t.phase());
        assertEquals(0, t.seat(0).moreTime);
        assertNull(t.moreTime(actorPlayer(t), b));
    }

    @Test
    void gettingUpMidHandFoldsAndForfeits() {
        Bank b = new Bank().with(1, 100).with(2, 100).with(3, 100);
        Holdem t = dealt(b, 3, null);
        assertNull(t.act(1, Holdem.RAISE, 20, b));
        t.leave(1, b);                                       // not their turn now: folded, the 20 stays
        assertEquals(-1, t.seatOf(1));
        assertTrue(t.seat(0).folded && t.seat(0).left);
        assertNull(t.act(2, Holdem.FOLD, 0, b));
        assertEquals(Holdem.Phase.RESULTS, t.phase(), "P3 alone is left");
        assertEquals(80, b.tokens(1));
        assertEquals(121, b.tokens(3));
        run(t, b, Holdem.SHOWDOWN_RESULTS + 0.2);
        assertEquals(Holdem.Phase.WAITING, t.phase());
        assertEquals(0, t.seat(0).player, "their seat is free once the hand is over");
        assertNull(t.sit(1, 5, b), "and they can sit down again");
    }

    @Test
    void theActorGettingUpPassesTheTurnOn() {
        Bank b = new Bank().with(1, 100).with(2, 100).with(3, 100);
        Holdem t = dealt(b, 3, null);
        assertEquals(1, actorPlayer(t));
        t.leave(1, b);
        assertEquals(2, actorPlayer(t));
    }

    @Test
    void aPlayerOutOfTokensForTheBlindsGetsUp() {
        Bank b = new Bank().with(1, 100).with(2, 2);
        Holdem t = dealt(b, 2, "Kh As Kd Ad 2c 7s 8d 3h 2d Jc 2h 4s");
        // P1 the small blind, P2 the big blind with all it has: all in at once
        assertTrue(t.seat(1).allIn);
        assertNull(t.act(1, Holdem.CALL, 0, b));
        run(t, b, 3 * Holdem.RUN_OUT_PAUSE + 0.5);
        assertEquals(Holdem.Phase.RESULTS, t.phase(), "the cards dealt out with nobody to bet");
        assertEquals(5, t.board().length);
        assertEquals(0, b.tokens(2));
        run(t, b, Holdem.SHOWDOWN_RESULTS + 0.2);
        assertEquals(List.of(2), t.takeStood());
        assertEquals(0, t.seat(1).player);
        assertNotNull(t.ready(2, true, b));
    }

    @Test
    void theHostStoppingMidHandGivesEverythingBack() {
        Bank b = new Bank().with(1, 100).with(2, 100).with(3, 100);
        Holdem t = dealt(b, 3, null);
        assertNull(t.act(1, Holdem.RAISE, 30, b));
        t.refundAll(b);
        assertEquals(100, b.tokens(1));
        assertEquals(100, b.tokens(2));
        assertEquals(100, b.tokens(3));
    }

    @Test
    void manyHandsOfRandomPlayKeepEveryToken() {
        SplittableRandom r = new SplittableRandom(11);
        for (int game = 0; game < 40; game++) {
            int n = 2 + r.nextInt(8);
            Bank b = new Bank();
            for (int p = 1; p <= n; p++) b.with(p, 2 + r.nextInt(300));
            long total = b.total();
            Holdem t = new Holdem("t", "T", 1, 2, new SplittableRandom(game));
            for (int p = 1; p <= n; p++) t.sit(p, (p * 4) % Holdem.SEATS == 0 ? p - 1 : p - 1, b);
            for (int step = 0; step < 4000; step++) {
                for (int p = 1; p <= n; p++) if (t.seatOf(p) >= 0) t.ready(p, true, b);
                if (t.phase() == Holdem.Phase.PLAYING && t.actor() >= 0 && !t.dealing()) {
                    int who = t.seat(t.actor()).player;
                    int a = new int[]{Holdem.FOLD, Holdem.CHECK, Holdem.CALL, Holdem.CALL, Holdem.RAISE,
                            Holdem.ALL_IN}[r.nextInt(6)];
                    String why = t.act(who, a, r.nextInt(60), b);
                    if (why != null) assertNull(t.act(who, Holdem.CALL, 0, b), why);
                }
                if (r.nextInt(400) == 0) t.leave(1 + r.nextInt(n), b);
                t.update(0.1, b);
                long inPot = t.phase() == Holdem.Phase.PLAYING ? t.pot() : 0;
                assertEquals(total, b.total() + inPot, "game " + game + " step " + step);
                for (long v : b.tokens.values()) assertTrue(v >= 0);
            }
        }
    }
}
