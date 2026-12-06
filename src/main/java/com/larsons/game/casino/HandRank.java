package com.larsons.game.casino;

import java.util.Arrays;

/**
 * How good a poker hand is: the best five of a player's seven cards (their
 * two and the five on the table), as one number - the higher, the better, and
 * equal numbers split the pot. The kind of hand ({@link #HIGH_CARD} to {@link
 * #STRAIGHT_FLUSH}) is its top bits, then the ranks that decide between two
 * hands of the same kind, most telling first (four bits each).
 */
public final class HandRank {

    private HandRank() {}

    public static final int HIGH_CARD = 0, PAIR = 1, TWO_PAIR = 2, THREE = 3, STRAIGHT = 4, FLUSH = 5,
            FULL_HOUSE = 6, FOUR = 7, STRAIGHT_FLUSH = 8;

    /** A hand's value and the five cards that make it. */
    public record Best(int value, int[] five) {
        public int kind() {
            return HandRank.kind(value);
        }

        public String describe() {
            return HandRank.describe(value);
        }
    }

    /** The kind of hand {@code value} is. */
    public static int kind(int value) {
        return value >>> 20;
    }

    /** The {@code i}-th deciding rank of {@code value} (0: the most telling). */
    static int kicker(int value, int i) {
        return (value >>> (16 - 4 * i)) & 15;
    }

    /** The value of exactly five cards. */
    public static int five(int[] c) {
        if (c.length != 5) throw new IllegalArgumentException("five cards, not " + c.length);
        int[] r = new int[5];
        boolean flush = true;
        for (int i = 0; i < 5; i++) {
            r[i] = Cards.rank(c[i]);
            if (Cards.suit(c[i]) != Cards.suit(c[0])) flush = false;
        }
        Arrays.sort(r);
        // (highest first)
        for (int i = 0; i < 2; i++) {
            int t = r[i];
            r[i] = r[4 - i];
            r[4 - i] = t;
        }
        boolean distinct = r[0] != r[1] && r[1] != r[2] && r[2] != r[3] && r[3] != r[4];
        int straightTop = -1;
        if (distinct && r[0] - r[4] == 4) straightTop = r[0];
        else if (distinct && r[0] == Cards.ACE && r[1] == 3 && r[4] == 0) straightTop = 3;      // the wheel: A-2-3-4-5
        if (straightTop >= 0 && flush) return value(STRAIGHT_FLUSH, straightTop);
        // the ranks in groups: the biggest groups first, then the higher rank
        int[] count = new int[13];
        for (int v : r) count[v]++;
        int[] order = new int[5];
        int n = 0;
        for (int size = 4; size >= 1; size--) {
            for (int rank = 12; rank >= 0; rank--) if (count[rank] == size) order[n++] = rank * 8 + size;
        }
        int g0 = order[0] & 7, g1 = n > 1 ? order[1] & 7 : 0;
        int[] k = new int[n];
        for (int i = 0; i < n; i++) k[i] = order[i] >> 3;
        if (g0 == 4) return value(FOUR, k);
        if (g0 == 3 && g1 == 2) return value(FULL_HOUSE, k);
        if (flush) return value(FLUSH, r);
        if (straightTop >= 0) return value(STRAIGHT, straightTop);
        if (g0 == 3) return value(THREE, k);
        if (g0 == 2 && g1 == 2) return value(TWO_PAIR, k);
        if (g0 == 2) return value(PAIR, k);
        return value(HIGH_CARD, r);
    }

    private static int value(int kind, int... ranks) {
        int v = kind << 20;
        for (int i = 0; i < ranks.length && i < 5; i++) v |= ranks[i] << (16 - 4 * i);
        return v;
    }

    /** The best five of {@code cards} (five to seven of them). */
    public static Best best(int[] cards) {
        int n = cards.length;
        if (n < 5 || n > 7) throw new IllegalArgumentException("five to seven cards, not " + n);
        int bestValue = -1;
        int[] best = null, pick = new int[5];
        // every way of leaving out n - 5 of them
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                if (n == 7) {
                    take(cards, a, b, pick);
                    int v = five(pick);
                    if (v > bestValue) {
                        bestValue = v;
                        best = pick.clone();
                    }
                }
            }
            if (n == 6) {
                take(cards, a, -1, pick);
                int v = five(pick);
                if (v > bestValue) {
                    bestValue = v;
                    best = pick.clone();
                }
            }
        }
        if (n == 5) return new Best(five(cards), cards.clone());
        return new Best(bestValue, best);
    }

    private static void take(int[] cards, int skipA, int skipB, int[] into) {
        int j = 0;
        for (int i = 0; i < cards.length; i++) if (i != skipA && i != skipB) into[j++] = cards[i];
    }

    /** A player's two and the table's cards so far (three to five), as their best hand. */
    public static Best of(int[] hole, int[] board) {
        int[] all = new int[hole.length + board.length];
        System.arraycopy(hole, 0, all, 0, hole.length);
        System.arraycopy(board, 0, all, hole.length, board.length);
        return best(all);
    }

    /** "Full house, kings over nines": the hand {@code value} is, as the table says it. */
    public static String describe(int value) {
        int k0 = kicker(value, 0), k1 = kicker(value, 1);
        return switch (kind(value)) {
            case STRAIGHT_FLUSH -> k0 == Cards.ACE ? "Royal flush" : "Straight flush, " + Cards.rankName(k0) + " high";
            case FOUR -> "Four of a kind, " + Cards.rankPlural(k0);
            case FULL_HOUSE -> "Full house, " + Cards.rankPlural(k0) + " over " + Cards.rankPlural(k1);
            case FLUSH -> "Flush, " + Cards.rankName(k0) + " high";
            case STRAIGHT -> "Straight, " + Cards.rankName(k0) + " high";
            case THREE -> "Three of a kind, " + Cards.rankPlural(k0);
            case TWO_PAIR -> "Two pair, " + Cards.rankPlural(k0) + " and " + Cards.rankPlural(k1);
            case PAIR -> "Pair of " + Cards.rankPlural(k0);
            default -> "High card, " + Cards.rankName(k0);
        };
    }

    /** "two pair": the kind alone, in a sentence. */
    public static String kindName(int kind) {
        return switch (kind) {
            case STRAIGHT_FLUSH -> "a straight flush";
            case FOUR -> "four of a kind";
            case FULL_HOUSE -> "a full house";
            case FLUSH -> "a flush";
            case STRAIGHT -> "a straight";
            case THREE -> "three of a kind";
            case TWO_PAIR -> "two pair";
            case PAIR -> "a pair";
            default -> "high card";
        };
    }
}
