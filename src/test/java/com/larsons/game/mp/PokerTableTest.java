package com.larsons.game.mp;

import com.larsons.game.casino.Cards;
import com.larsons.game.casino.Holdem;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What the game does at a poker table besides the rules (casino/HoldemTest) and the host (net/TablesTest): the
 * chips a bet is drawn as, what the panel says, how the bots play their turns, and the way round a table.
 */
class PokerTableTest {

    @Test
    void aBetIsDrawnInTheFewestChips() {
        // 137 = 100 + 25 + 5 + 5 + 1 + 1
        assertArrayEquals(new int[]{2, 2, 1, 1, 0, 0}, TableProps.breakDown(137));
        assertArrayEquals(new int[]{0, 0, 0, 0, 0, 0}, TableProps.breakDown(0));
        assertArrayEquals(new int[]{0, 0, 0, 0, 1, 2}, TableProps.breakDown(2500));
        // (a great heap of gold is drawn as three stacks of it)
        assertEquals(30, TableProps.breakDown(1_000_000)[5]);
        for (long a = 1; a < 3000; a += 7) {
            int[] n = TableProps.breakDown(a);
            long sum = 0;
            for (int k = 0; k < n.length; k++) sum += n[k] * TableProps.CHIP_VALUES[k];
            assertEquals(a, sum, "chips for " + a);
        }
    }

    @Test
    void thePanelSaysWhatTheHandIsSoFar() {
        assertEquals("Pair of aces", HoldemPanel.handSoFar(Cards.parseAll("As Ad"), new int[0]));
        assertEquals("Ace-king, suited", HoldemPanel.handSoFar(Cards.parseAll("Ah Kh"), new int[0]));
        assertEquals("Queen-two", HoldemPanel.handSoFar(Cards.parseAll("2c Qd"), new int[0]));
        assertEquals("Full house, kings over nines",
                HoldemPanel.handSoFar(Cards.parseAll("Kh Kd"), Cards.parseAll("Ks 9c 9d")));
        assertEquals("call 4", HoldemPanel.lastMove(seat(Holdem.CALL, 4)));
        assertEquals("raise to 12", HoldemPanel.lastMove(seat(Holdem.RAISE, 12)));
        assertEquals("big blind 2", HoldemPanel.lastMove(seat(Holdem.BIG_BLIND, 2)));
        assertEquals("", HoldemPanel.lastMove(seat(Holdem.NONE, 0)));
        // (on a badge, a word: the amount is in the chips under it)
        assertEquals("raise", HoldemPanel.moveWord(Holdem.RAISE));
        assertEquals("small blind", HoldemPanel.moveWord(Holdem.SMALL_BLIND));
        assertEquals("", HoldemPanel.moveWord(Holdem.NONE));
    }

    @Test
    void theTableSaysWhoTheNextHandWaitsFor() {
        assertEquals("Waiting for Neon to be dealt in", HoldemPanel.waitingFor(List.of("Neon"), 3, 4));
        assertEquals("Waiting for you and Joy to be dealt in", HoldemPanel.waitingFor(List.of("you", "Joy"), 2, 4));
        assertEquals("Waiting for everyone to be dealt in (1 of 4)",
                HoldemPanel.waitingFor(List.of("Neon", "Joy", "Turbo"), 1, 4));
        assertEquals("Dealing soon...", HoldemPanel.waitingFor(List.of(), 4, 4));
    }

    @Test
    void theQuickAmountsAreThePotsShareKeptToWhatCanBeBet() {
        // blinds 1/2 before the flop, the first to act: 2 to call, 3 in the pot, a raise to 4 at least, 100 behind
        List<Betting.Preset> p = Betting.presets(2, 3, 2, 4, 100);
        assertEquals(List.of("Min", "½ Pot", "¾ Pot", "Pot", "All in"), p.stream().map(Betting.Preset::label).toList());
        assertEquals(4, p.get(0).to());
        assertEquals(5, p.get(1).to(), "2 + (3 + 2) / 2, rounded");
        assertEquals(6, p.get(2).to(), "2 + 3.75");
        assertEquals(7, p.get(3).to(), "a pot-sized raise: the call, then the pot after it");
        assertEquals(100, p.get(4).to());
        // a short stack: every amount is kept to all in
        for (Betting.Preset q : Betting.presets(10, 60, 10, 20, 25)) assertTrue(q.to() >= 20 && q.to() <= 25, q.toString());
        // the first bet after the flop: nothing to call, a pot of 40
        assertEquals(20, Betting.presets(0, 40, 0, 2, 500).get(1).to());
        assertEquals(40, Betting.presets(0, 40, 0, 2, 500).get(3).to());
    }

    @Test
    void theSliderIsFinestWhereBetsAreMade() {
        assertEquals(0, Betting.place(4, 4, 100), 1e-9);
        assertEquals(1, Betting.place(100, 4, 100), 1e-9);
        assertEquals(4, Betting.amountAt(0, 4, 100, 2));
        assertEquals(100, Betting.amountAt(1, 4, 100, 2));
        // a quarter of the way along is a sixteenth of the way up: small bets are easy to pick
        long q = Betting.amountAt(0.25, 4, 1000, 2);
        assertTrue(q > 4 && q < 100, "" + q);
        assertEquals(0, (q - 4) % 2, "in big blinds from the least");
        // and the slider finds an amount where it put it
        for (long to = 4; to <= 1000; to += 38) {
            assertEquals(to, Betting.amountAt(Betting.place(to, 4, 1000), 4, 1000, 1), 1.0, "at " + to);
        }
        assertEquals(1, Betting.place(5, 5, 5), 1e-9, "nothing to choose between: all in");
    }

    @Test
    void aMoveChosenInAdvanceIsMadeOnlyWhileItStillStands() {
        assertEquals(List.of(Betting.Ahead.CHECK_FOLD, Betting.Ahead.CHECK, Betting.Ahead.CALL_ANY),
                Betting.aheadChoices(0));
        assertEquals(List.of(Betting.Ahead.FOLD, Betting.Ahead.CALL, Betting.Ahead.CALL_ANY), Betting.aheadChoices(6));
        // check or fold: checks for free, folds to a bet
        assertEquals(Holdem.CHECK, Betting.resolve(Betting.Ahead.CHECK_FOLD, 0, 0));
        assertEquals(Holdem.FOLD, Betting.resolve(Betting.Ahead.CHECK_FOLD, 0, 8));
        // check: gone once someone bets
        assertEquals(Holdem.CHECK, Betting.resolve(Betting.Ahead.CHECK, 0, 0));
        assertFalse(Betting.stillGood(Betting.Ahead.CHECK, 0, 4));
        assertEquals(-1, Betting.resolve(Betting.Ahead.CHECK, 0, 4));
        // call 6: still calls 6 (or less), not a raise over it
        assertEquals(Holdem.CALL, Betting.resolve(Betting.Ahead.CALL, 6, 6));
        assertFalse(Betting.stillGood(Betting.Ahead.CALL, 6, 20));
        // call any: whatever it costs; and never a fold when a check is free
        assertEquals(Holdem.CALL, Betting.resolve(Betting.Ahead.CALL_ANY, 0, 500));
        assertEquals(Holdem.CHECK, Betting.resolve(Betting.Ahead.CALL_ANY, 0, 0));
        assertEquals(Holdem.CHECK, Betting.resolve(Betting.Ahead.FOLD, 6, 0));
        assertEquals("Call all in 5", Betting.aheadLabel(Betting.Ahead.CALL, 8, 5));
        assertEquals("Call 8", Betting.aheadLabel(Betting.Ahead.CALL, 8, 50));
    }

    @Test
    void theWinnerIsSaidOnTwoLines() {
        assertArrayEquals(new String[]{"Neon wins 175 tokens", "Full house, threes over eights"},
                HoldemPanel.winnerLines("Neon wins 175 tokens with full house, threes over eights"));
        assertArrayEquals(new String[]{"Joy and Pixel split 40 tokens", "Each with two pair, kings and nines"},
                HoldemPanel.winnerLines("Joy and Pixel split 40 tokens, each with two pair, kings and nines"));
        assertArrayEquals(new String[]{"Turbo wins 3 tokens", ""}, HoldemPanel.winnerLines("Turbo wins 3 tokens"));
    }

    @Test
    void botsKnowGoodCardsFromBad() {
        double aces = Bot.strength(Cards.parseAll("As Ah"), new int[0]);
        double junk = Bot.strength(Cards.parseAll("7c 2d"), new int[0]);
        double suited = Bot.strength(Cards.parseAll("Ks Qs"), new int[0]);
        assertTrue(aces > suited && suited > junk, aces + " " + suited + " " + junk);
        double flush = Bot.strength(Cards.parseAll("2h 9h"), Cards.parseAll("Kh 5h 3h"));
        double topPair = Bot.strength(Cards.parseAll("Kc 9d"), Cards.parseAll("Kh 5s 3c"));
        double boardPair = Bot.strength(Cards.parseAll("7c 2d"), Cards.parseAll("Kh Ks 3c"));
        assertTrue(flush > topPair && topPair > boardPair, flush + " " + topPair + " " + boardPair);
        assertEquals(0, Bot.strength(new int[]{Cards.HIDDEN, Cards.HIDDEN}, new int[0]));
    }

    @Test
    void aBotsMoveIsAlwaysOneTheRulesAllow() {
        Random random = new Random(5);
        for (int i = 0; i < 2000; i++) {
            int[] deck = Cards.shuffled(random);
            int boardCards = new int[]{0, 3, 4, 5}[random.nextInt(4)];
            int[] board = java.util.Arrays.copyOfRange(deck, 2, 2 + boardCards);
            long big = 2, currentBet = random.nextInt(4) * 10L, bet = Math.min(currentBet, random.nextInt(3) * 5L);
            long tokens = 1 + random.nextInt(300);
            boolean canRaise = random.nextBoolean();
            int flags = Protocol.SEAT_IN_HAND | (canRaise ? Protocol.SEAT_CAN_RAISE : 0);
            Protocol.TableSeat seat = new Protocol.TableSeat(3, 7, flags, bet, bet, tokens, deck[0], deck[1], 0, 0, 0, -1,
                    Holdem.MORE_TIMES);
            Protocol.TableState st = new Protocol.TableState("poker_1", "Table", 1, big, Holdem.Phase.PLAYING.ordinal(),
                    Holdem.FLOP, 20, Holdem.TURN_TIME, false, 1, 0, 3, currentBet, currentBet + Math.max(big, currentBet),
                    40 + currentBet, board, List.of(seat), "", List.of());
            long[] move = Bot.move(st, seat, random);
            long toCall = currentBet - bet;
            switch ((int) move[0]) {
                case Holdem.CHECK -> assertEquals(0, toCall, "checks only with nothing to call");
                case Holdem.CALL -> assertTrue(toCall > 0, "calls only something");
                case Holdem.FOLD -> assertTrue(toCall > 0, "never folds when it could check");
                case Holdem.RAISE -> {
                    assertTrue(canRaise && bet + tokens > currentBet, "raises only when it may");
                    assertTrue(move[1] >= st.minRaiseTo() && move[1] < bet + tokens, "raise to " + move[1]);
                }
                case Holdem.ALL_IN -> assertTrue(canRaise, "all in (a raise) only when it may raise");
                default -> fail("no such move: " + move[0]);
            }
        }
    }

    @Test
    void theWayGoesRoundATableInBetween() {
        // a table (with its chairs: one solid block) between two spots in the open
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        World.Box table = World.Box.of(0, 2, 4.0, 2.4, 0, 0.95);
        boxes.add(table);
        World w = new World(boxes, f.spawns(), f.usables(), f.rooms(), List.of());
        List<double[]> way = Paths.find(w, 0, -1.5, 0, 5.5);
        assertNotNull(way);
        assertTrue(way.size() >= 2, "round it, not through it: " + way.size() + " corners");
        double[] end = way.get(way.size() - 1);
        assertEquals(0, end[0], 1e-9);
        assertEquals(5.5, end[1], 1e-9);
        // every leg keeps clear of the table by a player's radius
        double px = 0, pz = -1.5;
        for (double[] c : way) {
            for (int k = 0; k <= 50; k++) {
                double x = px + (c[0] - px) * k / 50, z = pz + (c[1] - pz) * k / 50;
                boolean inside = x > table.minX() - Move.RADIUS && x < table.maxX() + Move.RADIUS
                        && z > table.minZ() - Move.RADIUS && z < table.maxZ() + Move.RADIUS;
                assertFalse(inside, "through the table at " + x + ", " + z);
            }
            px = c[0];
            pz = c[1];
        }
        // and with nothing in the way, straight there
        assertEquals(1, Paths.find(w, -5, 0, 5, 0).size());
    }

    private static Protocol.TableSeat seat(int last, long amount) {
        return new Protocol.TableSeat(0, 1, Protocol.SEAT_IN_HAND, 0, 0, 100, Cards.HIDDEN, Cards.HIDDEN, last, amount,
                0, -1, Holdem.MORE_TIMES);
    }
}
