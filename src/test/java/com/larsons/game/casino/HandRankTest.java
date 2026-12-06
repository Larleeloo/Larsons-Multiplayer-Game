package com.larsons.game.casino;

import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Poker hands ranked as the rules rank them: the kinds in order, the kickers, the wheel, ties. */
class HandRankTest {

    private static int v(String cards) {
        return HandRank.best(Cards.parseAll(cards)).value();
    }

    private static String say(String cards) {
        return HandRank.best(Cards.parseAll(cards)).describe();
    }

    @Test
    void cardsAreWrittenAndReadTheSameWay() {
        for (int c = 0; c < Cards.DECK; c++) assertEquals(c, Cards.parse(Cards.code(c)));
        assertEquals(Cards.of(Cards.TEN, 1), Cards.parse("10h"));
        assertEquals("As", Cards.code(Cards.of(Cards.ACE, 0)));
        assertEquals("the queen of diamonds", Cards.name(Cards.parse("Qd")));
        assertTrue(Cards.red(Cards.parse("Kh")) && Cards.red(Cards.parse("2d")) && !Cards.red(Cards.parse("Js")));
    }

    @Test
    void eachKindBeatsTheOneBelow() {
        String[] ladder = {
                "As Kd 9h 7c 4s 3d 2h",        // high card
                "As Ad 9h 7c 4s 3d 2h",        // pair
                "As Ad 9h 9c 4s 3d 2h",        // two pair
                "As Ad Ah 9c 4s 3d 2h",        // three of a kind
                "5s 6d 7h 8c 9s Kd 2h",        // straight
                "As Js 9s 7s 4s 3d 2h",        // flush
                "As Ad Ah 9c 9s 3d 2h",        // full house
                "As Ad Ah Ac 4s 3d 2h",        // four of a kind
                "5s 6s 7s 8s 9s Kd 2h",        // straight flush
        };
        for (int i = 0; i < ladder.length; i++) assertEquals(i, HandRank.kind(v(ladder[i])), ladder[i]);
        for (int i = 1; i < ladder.length; i++) assertTrue(v(ladder[i]) > v(ladder[i - 1]), ladder[i]);
    }

    @Test
    void kickersDecideBetweenTheSameKind() {
        assertTrue(v("Ks Kd Ah 7c 4s 3d 2h") > v("Ks Kd Qh 7c 4s 3d 2h"));     // pair of kings, ace kicker
        assertTrue(v("Ks Kd 9h 9c As 3d 2h") > v("Ks Kd 9h 9c Qs 3d 2h"));     // two pair, the fifth card
        assertTrue(v("Ks Kd 9h 9c 4s 4d 2h") == v("Ks Kd 9h 9c 4s 3d 2h"));    // the third pair does not play
        assertTrue(v("As Ad 3h 3c 8s 8d 2h") > v("As Ad 7h 7c 4s 3d 2h"));     // aces and eights over aces and sevens
        assertTrue(v("Ts Td Th 4c 4s 9d 9h") > v("Ts Td Th 8c 8s 3d 2h"));     // the better full house of two
        assertEquals(v("As Kd Qh Jc 9s 3d 2h"), v("Ah Kc Qd Js 9h 4c 2s"));    // the same five ranks: a tie
    }

    @Test
    void theWheelIsTheLowestStraight() {
        assertEquals(HandRank.STRAIGHT, HandRank.kind(v("As 2d 3h 4c 5s Kd Kh")));
        assertTrue(v("2s 3d 4h 5c 6s Kd Kh") > v("As 2d 3h 4c 5s Kd Kh"));
        assertEquals("Straight, five high", say("As 2d 3h 4c 5s Kd Kh"));
        assertEquals("Straight flush, five high", say("Ah 2h 3h 4h 5h Kd Kc"));
        assertEquals("Royal flush", say("Ah Kh Qh Jh Th 2d 2c"));
        // a straight and a flush in the same seven, not a straight flush
        assertEquals(HandRank.FLUSH, HandRank.kind(v("4h 5h 6h 7d 8h Kh 2c")));
    }

    @Test
    void theBestFiveArePicked() {
        HandRank.Best b = HandRank.of(Cards.parseAll("Ah Ad"), Cards.parseAll("As Kc Kd 2h 3c"));
        assertEquals(HandRank.FULL_HOUSE, b.kind());
        assertEquals("Full house, aces over kings", b.describe());
        assertEquals(5, b.five().length);
        assertEquals("Two pair, jacks and fours", say("Js Jd 4h 4c 9s 3d 2h"));
        assertEquals("Pair of sixes", say("6s 6d Ah 9c 4s 3d Th"));
        assertEquals("High card, king", say("Ks 6d 8h 9c 4s 3d Th"));
        assertEquals("Four of a kind, sevens", say("7s 7d 7h 7c 4s 3d Th"));
    }

    @Test
    void fiveAndSixCardsToo() {
        assertEquals(HandRank.FLUSH, HandRank.kind(v("2s 5s 9s Js Ks")));
        assertEquals(HandRank.THREE, HandRank.kind(v("2s 2d 2h Js Ks 4c")));
    }

    @Test
    void theRankingIsTheSameEitherWayRound() {
        // a few thousand random pairs of hands: a total order (no a > b > a)
        SplittableRandom r = new SplittableRandom(7);
        for (int t = 0; t < 3000; t++) {
            int[] deck = Cards.shuffled(r);
            int[] a = java.util.Arrays.copyOfRange(deck, 0, 7), b = java.util.Arrays.copyOfRange(deck, 7, 14);
            int va = HandRank.best(a).value(), vb = HandRank.best(b).value();
            assertEquals(Integer.signum(va - vb), -Integer.signum(vb - va));
            assertTrue(HandRank.kind(va) >= 0 && HandRank.kind(va) <= HandRank.STRAIGHT_FLUSH);
        }
    }
}
