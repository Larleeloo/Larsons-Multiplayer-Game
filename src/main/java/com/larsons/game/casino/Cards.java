package com.larsons.game.casino;

import java.util.random.RandomGenerator;

/**
 * Playing cards as numbers, the way the host deals them and the wire carries
 * them: {@code rank * 4 + suit}, ranks 0 (a two) to 12 (an ace), suits 0
 * spades, 1 hearts, 2 diamonds, 3 clubs. {@link #HIDDEN} is a card someone
 * holds that this player may not see; {@link #NONE} no card at all.
 *
 * <p>The card art ({@code assets/casino/poker_cards.png}, made by {@code
 * casino_art.py} in the 3D-Modeling repository) has them in the same order,
 * thirteen to a row, a row a suit, and the casino's red back last.
 */
public final class Cards {

    private Cards() {}

    public static final int DECK = 52;
    /** A card held face down (not this player's to see), and no card. */
    public static final int HIDDEN = 254, NONE = 255;
    /** The back's cell in the card art (after the 52 faces). */
    public static final int BACK = 52;
    public static final int TWO = 0, TEN = 8, JACK = 9, QUEEN = 10, KING = 11, ACE = 12;

    private static final String RANKS = "23456789TJQKA";
    private static final String SUITS = "shdc";
    private static final String[] RANK_NAMES = {"two", "three", "four", "five", "six", "seven", "eight", "nine",
            "ten", "jack", "queen", "king", "ace"};
    private static final String[] RANK_PLURALS = {"twos", "threes", "fours", "fives", "sixes", "sevens", "eights",
            "nines", "tens", "jacks", "queens", "kings", "aces"};
    private static final String[] SUIT_NAMES = {"spades", "hearts", "diamonds", "clubs"};

    public static int rank(int card) {
        return card >> 2;
    }

    public static int suit(int card) {
        return card & 3;
    }

    public static int of(int rank, int suit) {
        return rank * 4 + suit;
    }

    /** Whether {@code card} is a real card (not hidden, not none). */
    public static boolean real(int card) {
        return card >= 0 && card < DECK;
    }

    /** Whether the suit is a red one (hearts, diamonds). */
    public static boolean red(int card) {
        int s = suit(card);
        return s == 1 || s == 2;
    }

    /** "As", "Td", "2c": how the tests and the log write a card. */
    public static String code(int card) {
        if (!real(card)) return card == HIDDEN ? "??" : "--";
        return "" + RANKS.charAt(rank(card)) + SUITS.charAt(suit(card));
    }

    /** The card {@link #code} writes ("As", "10h" too), or -1. */
    public static int parse(String code) {
        String c = code.strip();
        if (c.startsWith("10")) c = "T" + c.substring(2);
        if (c.length() != 2) return -1;
        int r = RANKS.indexOf(Character.toUpperCase(c.charAt(0)));
        int s = SUITS.indexOf(Character.toLowerCase(c.charAt(1)));
        return r < 0 || s < 0 ? -1 : of(r, s);
    }

    /** Cards written as {@link #code}, with spaces between ("As Kd 7h"). */
    public static int[] parseAll(String codes) {
        String[] p = codes.strip().split("\\s+");
        int[] out = new int[p.length];
        for (int i = 0; i < p.length; i++) {
            out[i] = parse(p[i]);
            if (out[i] < 0) throw new IllegalArgumentException("not a card: " + p[i]);
        }
        return out;
    }

    /** What the corner of a card says: "A", "10", "7". */
    public static String corner(int card) {
        int r = rank(card);
        return r == TEN ? "10" : String.valueOf(RANKS.charAt(r));
    }

    /** "the ace of spades". */
    public static String name(int card) {
        return "the " + RANK_NAMES[rank(card)] + " of " + SUIT_NAMES[suit(card)];
    }

    /** "ace", "seven". */
    public static String rankName(int rank) {
        return RANK_NAMES[rank];
    }

    /** "aces", "sixes". */
    public static String rankPlural(int rank) {
        return RANK_PLURALS[rank];
    }

    /** A new deck, shuffled (Fisher-Yates, by {@code random}). */
    public static int[] shuffled(RandomGenerator random) {
        int[] deck = new int[DECK];
        for (int i = 0; i < DECK; i++) deck[i] = i;
        for (int i = DECK - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
        return deck;
    }
}
