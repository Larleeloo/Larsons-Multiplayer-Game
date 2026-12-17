package com.larsons.game.casino;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A blackjack table: sitting down, the betting clock, the deal, what each hand pays (even money, 3 to 2, a push),
 * busting, the dealer drawing to 16 and standing on every 17, doubling, splitting (aces too), insurance, the
 * dealer's blackjack, running out of time, getting up before and after the deal, the shoe.
 */
class BlackjackTest {

    /** Accounts as plain numbers, every round's outcome kept (what each player was given back less what they bet). */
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

    private static Blackjack table() {
        return new Blackjack("blackjack_1", "Blackjack table 1", 1, 100, new SplittableRandom(5));
    }

    private static void run(Blackjack t, Bank b, double seconds) {
        for (double s = 0; s < seconds; s += 0.05) t.update(0.05, b);
    }

    /** On till the table is in phase {@code p} (a minute and a half at most). */
    private static void until(Blackjack t, Bank b, Blackjack.Phase p) {
        for (int i = 0; i < 1800 && t.phase() != p; i++) t.update(0.05, b);
        assertEquals(p, t.phase());
    }

    /** {@code bets} sit down on stools 0, 1... and bet, all say Deal; on till the cards are out. */
    private static Blackjack dealt(Bank b, String cards, long... bets) {
        Blackjack t = table();
        t.rig(cards);
        for (int i = 0; i < bets.length; i++) {
            assertNull(t.sit(i + 1, i, b));
            assertNull(t.bet(i + 1, bets[i], 1, b));
        }
        for (int i = 0; i < bets.length; i++) t.done(i + 1, true, b);
        t.update(0.05, b);
        assertEquals(Blackjack.Phase.DEALING, t.phase());
        for (int i = 0; i < 1800 && t.phase() == Blackjack.Phase.DEALING; i++) t.update(0.05, b);
        return t;
    }

    private static Blackjack.Hand hand(Blackjack t, int seat, int i) {
        return t.seat(seat).hands.get(i);
    }

    /** A move on {@code player}'s turn, on the hand whose turn it is. */
    private static String move(Blackjack t, Bank b, int player, int action) {
        int seat = t.seatOf(player);
        assertEquals(seat, t.actor(), "P" + player + "'s turn");
        return t.move(player, action, t.actorHand(), hand(t, seat, t.actorHand()).cards.size(), b);
    }

    @Test
    void cardsCountAsTheySayAcesElevenOrOne() {
        assertEquals(21, Blackjack.total(Cards.parseAll("As Kd")));
        assertEquals(12, Blackjack.total(Cards.parseAll("As Ad")));
        assertEquals(13, Blackjack.total(Cards.parseAll("As 2d Kc")));
        assertEquals(21, Blackjack.total(Cards.parseAll("As Ad 9c")));
        assertTrue(Blackjack.soft(Cards.parseAll("As 6d")));
        assertFalse(Blackjack.soft(Cards.parseAll("As 6d Kc")));
        assertEquals("soft 17", Blackjack.describe(List.of(Cards.parse("As"), Cards.parse("6d"))));
        assertEquals("bust 24", Blackjack.describe(List.of(Cards.parse("Ks"), Cards.parse("4d"), Cards.parse("Qc"))));
        assertEquals(15, Blackjack.blackjackPays(6), "3 to 2: 6 back with 9");
        assertEquals(3, Blackjack.blackjackPays(1), "3 to 2 on a token, rounded up");
        assertEquals(1, Blackjack.insuranceFor(1));
        assertEquals(5, Blackjack.insuranceFor(11));
    }

    @Test
    void sittingDownNeedsTheSmallestBet() {
        Bank b = new Bank().with(1, 4).with(2, 1000);
        Blackjack t = new Blackjack("blackjack_3", "Blackjack table 3", 5, 500, new SplittableRandom(1));
        assertEquals("Blackjack table 3 needs at least 5 tokens to play (its smallest bet).", t.sit(1, 0, b));
        assertNull(t.sit(2, 0, b));
        assertEquals("That seat is taken.", t.sit(1, 0, b));
        assertEquals("The smallest bet at Blackjack table 3 is 5 tokens.", t.bet(2, 3, 1, b));
        assertNull(t.bet(2, 900, 2, b), "kept to the most");
        assertEquals(500, t.seat(0).bet);
        assertEquals(500, b.tokens(2));
        b.with(3, 30);
        assertNull(t.sit(3, 1, b));
        assertNull(t.bet(3, 20, 1, b));
        assertEquals("That takes 20 tokens more: you have 10 tokens.", t.bet(3, 40, 2, b));
        assertEquals(20, t.seat(1).bet);
    }

    @Test
    void theClockStartsWithTheFirstBetAndTheCardsComeWhenEveryoneIsReady() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Blackjack t = table();
        t.rig("9h 6c Ts 7d");
        t.sit(1, 0, b);
        t.sit(2, 3, b);
        run(t, b, 60);
        assertEquals(Blackjack.Phase.OPEN, t.phase(), "no clock till a bet goes down");
        assertNull(t.bet(1, 10, 1, b));
        assertEquals(90, b.tokens(1), "the bet is taken as it goes down");
        assertEquals(Blackjack.Phase.BETTING, t.phase());
        assertEquals(Blackjack.BET_TIME, t.left(), 1e-9);
        // raising and lowering it takes the difference, or gives it back
        assertNull(t.bet(1, 25, 2, b));
        assertEquals(75, b.tokens(1));
        assertNull(t.bet(1, 15, 3, b));
        assertEquals(85, b.tokens(1));
        assertEquals(3, t.seat(0).heard);
        t.done(1, true, b);
        t.update(0.05, b);
        assertEquals(Blackjack.LAST_CALL, t.left(), 0.06, "the one who bet is ready: last bets for the rest");
        assertEquals("Last bets!", t.news());
        t.done(2, true, b);
        t.update(0.05, b);
        assertEquals(Blackjack.Phase.DEALING, t.phase(), "everyone ready: the cards come at once");
        assertEquals(1, t.round());
        until(t, b, Blackjack.Phase.PLAYING);
        assertEquals(2, hand(t, 0, 0).cards.size());
        assertTrue(t.seat(1).hands.isEmpty(), "who sat it out has no hand");
        assertEquals(2, t.dealerShown().length);
        assertEquals(Cards.HIDDEN, t.dealerShown()[1], "the dealer's second card is face down");
        assertEquals(15, t.seat(0).last);
    }

    @Test
    void whenTheClockRunsOutTheBetsDownAreTheBets() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Blackjack t = table();
        t.rig("5h 5d 6c 6s 7h 8d");
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        t.bet(1, 5, 1, b);
        t.bet(2, 5, 1, b);
        t.done(1, true, b);
        run(t, b, Blackjack.BET_TIME - 0.5);
        assertEquals(Blackjack.Phase.BETTING, t.phase(), "P2 has bet and is not ready: no last bets");
        run(t, b, 0.7);
        assertEquals(Blackjack.Phase.DEALING, t.phase());
        until(t, b, Blackjack.Phase.PLAYING);
        assertEquals(1, t.seat(0).hands.size());
        assertEquals(1, t.seat(1).hands.size(), "a bet down is dealt in, ready or not");
        assertEquals("The cards are out: bet on the next round.", t.bet(1, 10, 2, b));
    }

    @Test
    void moreTimeKeepsTheClockForWhoAskedAndIsLimited() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Blackjack t = table();
        t.sit(1, 0, b);
        t.sit(2, 1, b);
        assertEquals("The clock starts with the first bet: take your time.", t.moreTime(2, b));
        t.bet(1, 5, 1, b);
        t.done(1, true, b);
        assertNull(t.moreTime(2, b));
        t.update(0.05, b);
        assertTrue(t.left() > Blackjack.BET_TIME, "no last bets while the one who asked is still deciding");
        assertNull(t.moreTime(2, b));
        assertEquals("You've had all the extra time there is this round (2 times).", t.moreTime(2, b));
    }

    @Test
    void aWinPaysEvenMoneyAndTheDealerDrawsToSixteen() {
        Bank b = new Bank().with(1, 100);
        // P1 9 then 10 (19); the dealer 6 up, 7 down (13), draws a 9: bust 22
        Blackjack t = dealt(b, "9h 6c Ts 7d 9s", 10);
        assertEquals(Blackjack.Phase.PLAYING, t.phase());
        assertNull(move(t, b, 1, Blackjack.STAND));
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(22, Blackjack.total(t.dealerShown()));
        assertEquals(Blackjack.WON, hand(t, 0, 0).result);
        assertEquals(110, b.tokens(1));
        assertEquals(10, b.net.get(1));
        assertEquals("Won 10 tokens at Blackjack table 1 (the dealer busts)", b.said.get(0));
        assertEquals("The dealer busts with 22  ·  P1 wins 10 tokens", t.news());
    }

    @Test
    void theDealerStandsOnEverySeventeenSoftOnesToo() {
        Bank b = new Bank().with(1, 100);
        // the dealer ace up, six down: soft 17 (and offers insurance first)
        Blackjack t = dealt(b, "Th As 8s 6d", 10);
        assertEquals(Blackjack.Phase.INSURANCE, t.phase());
        assertNull(t.insure(1, false, b));
        t.update(0.05, b);
        assertEquals(Blackjack.Phase.PLAYING, t.phase(), "no blackjack: on to the players");
        assertEquals("No blackjack for the dealer", t.news());
        move(t, b, 1, Blackjack.STAND);
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(2, t.dealerShown().length, "the dealer stands on soft 17");
        assertEquals(Blackjack.WON, hand(t, 0, 0).result, "18 beats 17");
        assertEquals("Won 10 tokens at Blackjack table 1 (18 against 17)", b.said.get(0));
    }

    @Test
    void aPushGivesTheBetBack() {
        Bank b = new Bank().with(1, 100);
        Blackjack t = dealt(b, "Th 9c 9s Kd", 10);
        move(t, b, 1, Blackjack.STAND);
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(Blackjack.PUSH, hand(t, 0, 0).result);
        assertEquals(100, b.tokens(1));
        assertEquals("Even at Blackjack table 1", b.said.get(0));
    }

    @Test
    void aBlackjackPaysThreeToTwoRoundedUp() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        // P1 A, K: blackjack; P2 (bet 1) Q then A: blackjack; the dealer 9 up, 7 down, draws nothing (no hand left
        // to beat: both are blackjacks)
        Blackjack t = dealt(b, "As Qh 9c Kd Ac 7s", 5, 1);
        assertEquals(Blackjack.Phase.DEALER, t.phase(), "nobody has a move to make");
        assertTrue(t.news().contains("P1 and P2 have blackjack!"), t.news());
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(2, t.dealerShown().length);
        assertEquals(Blackjack.BLACKJACK, hand(t, 0, 0).result);
        assertEquals(100 - 5 + 5 + 8, b.tokens(1), "5 back with 7.5, rounded up to 8");
        assertEquals(100 - 1 + 3, b.tokens(2), "1 back with 1.5, rounded up to 2");
        assertEquals("Won 8 tokens at Blackjack table 1 (blackjack)", b.said.get(0));
    }

    @Test
    void bustLosesTheBetAndTheDealerDrawsNothingWhenEveryHandIsBust() {
        Bank b = new Bank().with(1, 100);
        Blackjack t = dealt(b, "Th 5c 6s Td Kh", 10);
        assertNull(move(t, b, 1, Blackjack.HIT));
        assertTrue(hand(t, 0, 0).done);
        assertEquals(Blackjack.BUST, hand(t, 0, 0).result);
        assertEquals("P1 busts with 26", t.news());
        assertEquals(Blackjack.Phase.DEALER, t.phase());
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(2, t.dealerShown().length, "every hand bust: the dealer just turns the card over");
        assertEquals(90, b.tokens(1));
        assertEquals("Lost 10 tokens at Blackjack table 1", b.said.get(0));
    }

    @Test
    void hittingToTwentyOneStandsByItselfAndAPressTwiceIsLetGo() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        // P1 5 and 6 (11), P2 9 and K (19), the dealer 6 up; P1 hits a 5 (16), then a 5 again (21)
        Blackjack t = dealt(b, "5h 9d 6c 6s Kh Ts 5d 5c 7c", 10, 10);
        assertEquals(11, hand(t, 0, 0).total());
        assertEquals("It isn't your turn.", t.move(2, Blackjack.HIT, 0, 2, b));
        assertNull(t.move(1, Blackjack.HIT, 0, 2, b));
        assertEquals(16, hand(t, 0, 0).total());
        assertNull(t.move(1, Blackjack.HIT, 0, 2, b), "the same press again: let go");
        assertEquals(3, hand(t, 0, 0).cards.size());
        assertNull(t.move(1, Blackjack.HIT, 0, 3, b));
        assertEquals(21, hand(t, 0, 0).total());
        assertTrue(hand(t, 0, 0).done, "21 stands by itself");
        assertEquals("P1 hits to 21", t.news());
        assertEquals(1, t.actor(), "P2's turn");
        assertNull(t.move(1, Blackjack.STAND, 0, 3, b), "a press after the hand moved on: let go");
        assertNull(t.move(2, Blackjack.HIT, 0, 2, b));
        assertEquals(26, hand(t, 1, 0).total(), "19 and a 7: bust");
        assertEquals(Blackjack.Phase.DEALER, t.phase());
    }

    @Test
    void doublingTakesASecondBetForOneCard() {
        Bank b = new Bank().with(1, 100);
        Blackjack t = dealt(b, "6h 9c 5s 7d Th Ts", 10);
        assertNull(move(t, b, 1, Blackjack.DOUBLE));
        Blackjack.Hand h = hand(t, 0, 0);
        assertTrue(h.doubled && h.done);
        assertEquals(20, h.bet);
        assertEquals(21, h.total());
        assertEquals(80, b.tokens(1));
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(26, Blackjack.total(t.dealerShown()), "16 draws a ten");
        assertEquals(120, b.tokens(1), "20 back with 20");
    }

    @Test
    void doublingNeedsTheTokensAndTheFirstTwoCards() {
        Bank b = new Bank().with(1, 15);
        Blackjack t = dealt(b, "6h 9c 5s 7d", 10);
        assertEquals("Doubling takes 10 tokens more: you have 5 tokens.", move(t, b, 1, Blackjack.DOUBLE));
        Bank r = new Bank().with(1, 100);
        Blackjack u = dealt(r, "2h 9c 3s 7d 4h", 10);
        move(u, r, 1, Blackjack.HIT);
        assertEquals("You can double only on a hand's first two cards.", move(u, r, 1, Blackjack.DOUBLE));
    }

    @Test
    void splittingMakesTwoHandsEachWithTheBetPlayedOneAtATime() {
        Bank b = new Bank().with(1, 100);
        // P1 8, 8 against a 6; split: the first 8 takes a 3 (11), doubles onto a 10 (21); the second takes a K (18)
        Blackjack t = dealt(b, "8h 6c 8s Td 3h Ts Kd 9c", 10);
        assertNull(move(t, b, 1, Blackjack.SPLIT));
        assertEquals("P1 splits eights", t.news());
        assertEquals(2, t.seat(0).hands.size());
        assertEquals(80, b.tokens(1));
        assertEquals(0, t.actorHand());
        assertEquals(11, hand(t, 0, 0).total());
        assertEquals(1, hand(t, 0, 1).cards.size(), "the second hand's second card comes with its turn");
        assertNull(move(t, b, 1, Blackjack.DOUBLE));
        assertEquals(70, b.tokens(1));
        assertEquals(1, t.actorHand(), "on to the second hand");
        assertEquals(18, hand(t, 0, 1).total());
        assertNull(move(t, b, 1, Blackjack.STAND));
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(25, Blackjack.total(t.dealerShown()), "16 draws a 9");
        assertEquals(Blackjack.WON, hand(t, 0, 0).result);
        assertEquals(Blackjack.WON, hand(t, 0, 1).result);
        assertEquals(70 + 40 + 20, b.tokens(1));
        assertEquals(30, b.net.get(1));
    }

    @Test
    void splitAcesTakeACardEachAndTwentyOneOnASplitIsNoBlackjack() {
        Bank b = new Bank().with(1, 100);
        Blackjack t = dealt(b, "Ah 9c As 8d Kd 5c", 10);
        assertNull(move(t, b, 1, Blackjack.SPLIT));
        assertEquals("P1 splits aces", t.news());
        assertTrue(hand(t, 0, 0).done && hand(t, 0, 1).done, "split aces: one card each and done");
        assertEquals(21, hand(t, 0, 0).total());
        assertFalse(hand(t, 0, 0).natural(), "21 on a split hand is no blackjack");
        assertEquals(Blackjack.Phase.DEALER, t.phase());
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(17, Blackjack.total(t.dealerShown()));
        assertEquals(Blackjack.WON, hand(t, 0, 0).result, "21 against 17, even money");
        assertEquals(Blackjack.LOST, hand(t, 0, 1).result, "16 against 17");
        assertEquals(100, b.tokens(1), "20 back of 20 down");
    }

    @Test
    void aPlayerSplitsIntoFourHandsAtMost() {
        Bank b = new Bank().with(1, 100);
        Blackjack t = dealt(b, "8h 6c 8s Td 8d 8c 8h 2s 2d 2c", 5);
        move(t, b, 1, Blackjack.SPLIT);       // 8 8 -> [8 8d] [8s]
        move(t, b, 1, Blackjack.SPLIT);       // [8 8c] [8d] [8s]
        move(t, b, 1, Blackjack.SPLIT);       // [8 8h] [8c] [8d] [8s]
        assertEquals(4, t.seat(0).hands.size());
        assertEquals("That's as many hands as one player can have (4).", move(t, b, 1, Blackjack.SPLIT));
        assertEquals(80, b.tokens(1));
        Bank r = new Bank().with(1, 100);
        Blackjack u = dealt(r, "9h 6c 8s Td", 10);
        assertEquals("You can split only two cards of the same value.", move(u, r, 1, Blackjack.SPLIT));
    }

    @Test
    void insurancePaysTwoToOneWhenTheDealerHasBlackjack() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        // the dealer ace up, king down: blackjack. P1 insures (5 on a bet of 10); P2 has blackjack too
        Blackjack t = dealt(b, "Th Ad As Kc Ks Kd", 10, 10);
        assertEquals(Blackjack.Phase.INSURANCE, t.phase());
        assertNull(t.insure(1, true, b));
        assertEquals(85, b.tokens(1));
        assertNull(t.insure(2, false, b));
        t.update(0.05, b);
        assertEquals(Blackjack.Phase.DEALER, t.phase(), "the dealer looks: blackjack ends the round");
        assertEquals(Cards.HIDDEN, t.dealerShown()[1]);
        until(t, b, Blackjack.Phase.RESULTS);
        assertTrue(t.dealerBlackjackShown());
        assertEquals(Blackjack.LOST, hand(t, 0, 0).result);
        assertEquals(100, b.tokens(1), "the bet lost, the insurance paid 2 to 1: even");
        assertEquals(Blackjack.PUSH, hand(t, 1, 0).result, "blackjack against blackjack is a push");
        assertEquals(100, b.tokens(2));
        assertTrue(t.news().startsWith("Dealer blackjack"), t.news());
    }

    @Test
    void insuranceIsLostWhenTheDealerHasNoBlackjack() {
        Bank b = new Bank().with(1, 100);
        Blackjack t = dealt(b, "Th Ad 9s 6c", 10);
        assertNull(t.insure(1, true, b));
        assertEquals(85, b.tokens(1), "insurance on 10 is 5");
        t.update(0.05, b);
        assertEquals(Blackjack.Phase.PLAYING, t.phase());
        assertEquals("No blackjack for the dealer: insurance loses", t.news());
        assertTrue(t.seat(0).insuranceLost);
        move(t, b, 1, Blackjack.STAND);
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(17, Blackjack.total(t.dealerShown()));
        assertEquals(105, b.tokens(1), "19 beats 17 (20 back), the insurance's 5 lost");
    }

    @Test
    void aTenShowingMakesTheDealerLookAndABlackjackEndsTheRound() {
        Bank b = new Bank().with(1, 100);
        Blackjack t = dealt(b, "9h Kc 9s Ad", 10);
        assertEquals(Blackjack.Phase.DEALER, t.phase(), "no insurance with a ten up: the dealer looks at once");
        until(t, b, Blackjack.Phase.RESULTS);
        assertEquals(Blackjack.LOST, hand(t, 0, 0).result);
        assertEquals(90, b.tokens(1));
    }

    @Test
    void runningOutOfTimeStandsEveryHandOfTheirs() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Blackjack t = dealt(b, "8h 4c 6c 8s 9d 5s Kd 2h 3h", 10, 10);
        move(t, b, 1, Blackjack.SPLIT);
        run(t, b, Blackjack.TURN_TIME + 0.1);
        assertEquals("P1 ran out of time and stands", t.news());
        assertTrue(hand(t, 0, 0).done && hand(t, 0, 1).done);
        assertEquals(2, hand(t, 0, 1).cards.size(), "a split hand stands on two cards");
        assertEquals(1, t.actor(), "P2's turn");
    }

    @Test
    void gettingUpBeforeTheDealGivesTheBetBackAfterItTheHandsRide() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Blackjack t = table();
        t.sit(1, 0, b);
        t.bet(1, 10, 1, b);
        t.leave(1, b);
        assertEquals(100, b.tokens(1));
        assertEquals(Blackjack.Phase.OPEN, t.phase(), "the only bet gone: the clock stops");
        // P2's hand rides after they get up: stands on 19, the dealer busts, and they are paid all the same
        Blackjack u = dealt(b, "9h 6c Ts 7d 9s", 10);
        assertEquals(0, u.actor());
        u.leave(1, b);
        assertTrue(u.seat(0).left);
        assertEquals(-1, u.seatOf(1));
        assertEquals(Blackjack.Phase.DEALER, u.phase(), "their hand stands where it is");
        until(u, b, Blackjack.Phase.RESULTS);
        assertEquals(110, b.tokens(1));
        until(u, b, Blackjack.Phase.OPEN);
        assertTrue(u.empty(), "their stool is free once the round is over");
    }

    @Test
    void aPlayerWithoutTheLeastLeftGetsUpAfterTheRound() {
        Bank b = new Bank().with(1, 10);
        Blackjack t = dealt(b, "Th 9c 6s Kd", 10);
        move(t, b, 1, Blackjack.STAND);
        until(t, b, Blackjack.Phase.OPEN);
        assertEquals(0, b.tokens(1));
        assertEquals(List.of(1), t.takeStood());
        assertTrue(t.empty());
    }

    @Test
    void theShoeHoldsSixDecksAndIsShuffledWhenItRunsLow() {
        Bank b = new Bank().with(1, 1_000_000);
        Blackjack t = table();
        t.sit(1, 0, b);
        int[] seen = new int[Cards.DECK];
        int rounds = 0, shuffles = 0;
        for (int r = 0; r < 120; r++) {
            t.bet(1, 1, r + 1, b);
            t.done(1, true, b);
            t.update(0.05, b);
            if (t.shuffling()) shuffles++;
            until(t, b, Blackjack.Phase.RESULTS);
            for (int c : t.seat(0).hands.get(0).cards) seen[c]++;
            for (int c : t.dealerShown()) if (Cards.real(c)) seen[c]++;
            until(t, b, Blackjack.Phase.OPEN);
            rounds++;
            assertTrue(t.cardsLeft() <= t.shoeSize());
        }
        assertEquals(312, t.shoeSize());
        assertTrue(shuffles >= 2, "shuffled " + shuffles + " times in " + rounds + " rounds");
        for (int c = 0; c < Cards.DECK; c++) assertTrue(seen[c] > 0, Cards.code(c) + " never came");
    }

    @Test
    void theHostStoppingGivesBackWhatIsDown() {
        Bank b = new Bank().with(1, 100).with(2, 100);
        Blackjack t = dealt(b, "8h 9c 6c 8s 9d 5s", 10, 20);
        move(t, b, 1, Blackjack.SPLIT);
        t.refundAll(b);
        assertEquals(100, b.tokens(1));
        assertEquals(100, b.tokens(2));
    }

    /** The book's move for {@code codes} against the dealer's {@code up}, doubling and splitting allowed. */
    @Test
    void theNewsNamesFourWinnersOrThreeAndHowManyMore() {
        // five players on 19 each against the dealer's 18 (a nine showing: no look at the card face down)
        Bank five = new Bank();
        for (int p = 1; p <= 5; p++) five.with(p, 100);
        Blackjack t = dealt(five, "Ts Ts Ts Ts Ts 9c 9h 9h 9h 9h 9h 9d", 5, 5, 5, 5, 5);
        for (int p = 1; p <= 5; p++) assertNull(move(t, five, p, Blackjack.STAND));
        until(t, five, Blackjack.Phase.RESULTS);
        assertEquals("The dealer has 18  ·  P1, P2, P3 and 2 more win", t.news());
        // and four of them
        Bank four = new Bank();
        for (int p = 1; p <= 4; p++) four.with(p, 100);
        Blackjack u = dealt(four, "Ts Ts Ts Ts 9c 9h 9h 9h 9h 9d", 5, 5, 5, 5);
        for (int p = 1; p <= 4; p++) assertNull(move(u, four, p, Blackjack.STAND));
        until(u, four, Blackjack.Phase.RESULTS);
        assertEquals("The dealer has 18  ·  P1, P2, P3 and P4 win", u.news());
    }

    private static int book(String codes, String up) {
        List<Integer> cards = new ArrayList<>();
        for (int c : Cards.parseAll(codes)) cards.add(c);
        boolean two = cards.size() == 2;
        return Blackjack.advice(cards, Cards.parse(up), two,
                two && Blackjack.value(cards.get(0)) == Blackjack.value(cards.get(1)));
    }

    @Test
    void theBotsPlayByTheBook() {
        // pairs: aces and eights always split, tens and fives never, nines not against a 7
        assertEquals(Blackjack.SPLIT, book("As Ad", "Th"));
        assertEquals(Blackjack.SPLIT, book("8s 8d", "Ah"));
        assertEquals(Blackjack.STAND, book("Ks Qd", "6h"));
        assertEquals(Blackjack.DOUBLE, book("5s 5d", "9h"));
        assertEquals(Blackjack.SPLIT, book("9s 9d", "8h"));
        assertEquals(Blackjack.STAND, book("9s 9d", "7h"));
        assertEquals(Blackjack.SPLIT, book("7s 7d", "7h"));
        assertEquals(Blackjack.HIT, book("7s 7d", "8h"));
        assertEquals(Blackjack.SPLIT, book("4s 4d", "5h"));
        assertEquals(Blackjack.HIT, book("4s 4d", "4h"));
        // hard hands: stand on 17, 13-16 against a small card, 12 against 4-6; double 11, 10 and 9 when it pays
        assertEquals(Blackjack.STAND, book("Ts 7d", "As"));
        assertEquals(Blackjack.STAND, book("Ts 6d", "6s"));
        assertEquals(Blackjack.HIT, book("Ts 6d", "7s"));
        assertEquals(Blackjack.HIT, book("Ts 2d", "3s"));
        assertEquals(Blackjack.STAND, book("Ts 2d", "4s"));
        assertEquals(Blackjack.DOUBLE, book("6s 5d", "Ts"));
        assertEquals(Blackjack.HIT, book("6s 5d", "As"));
        assertEquals(Blackjack.DOUBLE, book("6s 4d", "9s"));
        assertEquals(Blackjack.HIT, book("6s 4d", "Ts"));
        assertEquals(Blackjack.DOUBLE, book("6s 3d", "3s"));
        assertEquals(Blackjack.HIT, book("6s 3d", "2s"));
        assertEquals(Blackjack.HIT, book("5s 3d", "6s"));
        // soft hands: A-7 doubles against 3-6, stands against 2, 7, 8, hits a 9 and up; soft 19 stands
        assertEquals(Blackjack.DOUBLE, book("As 7d", "5s"));
        assertEquals(Blackjack.STAND, book("As 7d", "2s"));
        assertEquals(Blackjack.STAND, book("As 7d", "8s"));
        assertEquals(Blackjack.HIT, book("As 7d", "9s"));
        assertEquals(Blackjack.STAND, book("As 8d", "6s"));
        assertEquals(Blackjack.DOUBLE, book("As 6d", "3s"));
        assertEquals(Blackjack.HIT, book("As 6d", "2s"));
        assertEquals(Blackjack.DOUBLE, book("As 2d", "6s"));
        assertEquals(Blackjack.HIT, book("As 2d", "4s"));
        // past two cards there is no doubling: the hit instead (a soft 18 that would double stands)
        assertEquals(Blackjack.HIT, book("As 2d 3c", "5s"));
        assertEquals(Blackjack.STAND, book("As 2d 5c", "5s"));
        assertEquals(Blackjack.HIT, book("2s 3d 4c 2h", "9s"));
        assertEquals(Blackjack.STAND, book("2s 3d 4c 2h 6d", "9s"));
        assertEquals(Blackjack.STAND, book("As Kd", "As"));
        // two aces that cannot be split again: hit
        assertEquals(Blackjack.HIT, Blackjack.advice(List.of(Cards.parse("As"), Cards.parse("Ad")),
                Cards.parse("6s"), true, false));
    }

    @Test
    void playedByTheBookTheTableGivesBackAlmostAllThatIsBet() {
        // a long run of rounds, every hand played by the book: the house keeps a little (about half a token in a
        // hundred), never much more or less
        Bank b = new Bank().with(1, 1_000_000);
        Blackjack t = new Blackjack("blackjack_1", "Blackjack table 1", 1, 100, new SplittableRandom(11));
        t.sit(1, 0, b);
        long bet = 0;
        for (int r = 0; r < 4000; r++) {
            t.bet(1, 10, r + 1, b);
            bet += 10;
            t.done(1, true, b);
            for (int i = 0; i < 4000 && t.phase() != Blackjack.Phase.RESULTS; i++) {
                if (t.phase() == Blackjack.Phase.INSURANCE) t.insure(1, false, b);
                if (t.phase() == Blackjack.Phase.PLAYING && t.actor() == 0) {
                    Blackjack.Seat s = t.seat(0);
                    Blackjack.Hand h = s.hands.get(t.actorHand());
                    int move = Blackjack.advice(h.cards, t.dealerShown()[0], Blackjack.canDouble(h)
                            && b.tokens(1) >= h.bet, Blackjack.canSplit(s, h) && b.tokens(1) >= h.bet);
                    if (move == Blackjack.DOUBLE || move == Blackjack.SPLIT) bet += h.bet;
                    assertNull(t.move(1, move, t.actorHand(), h.cards.size(), b));
                }
                t.update(0.25, b);
            }
            until(t, b, Blackjack.Phase.OPEN);
        }
        double edge = (1_000_000 - b.tokens(1)) / (double) bet;
        assertTrue(edge > -0.04 && edge < 0.04, "the house keeps " + edge + " of what is bet");
    }
}
