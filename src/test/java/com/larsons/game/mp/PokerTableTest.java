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
            Protocol.TableSeat seat = new Protocol.TableSeat(3, 7, flags, bet, bet, tokens, deck[0], deck[1], 0, 0, 0, -1);
            Protocol.TableState st = new Protocol.TableState("poker_1", "Table", 1, big, Holdem.Phase.PLAYING.ordinal(),
                    Holdem.FLOP, 20, false, 1, 0, 3, currentBet, currentBet + Math.max(big, currentBet), 40 + currentBet,
                    board, List.of(seat), "", List.of());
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
                0, -1);
    }
}
