package com.larsons.game.tokens;

import java.time.LocalDate;
import java.util.Locale;
import java.util.random.RandomGenerator;

/**
 * The arcade's money, as one place says it: tokens (wagered on games, and
 * handed out each day), tickets (won, to unlock cosmetics with once there
 * are some) and prizes (won, to collect at the prize counter once it opens).
 */
public final class Tokens {

    private Tokens() {}

    /** The daily tokens: a number from {@link #DAILY_LEAST} to {@link #DAILY_MOST}, for the first sign-in of a day. */
    public static final int DAILY_LEAST = 50, DAILY_MOST = 200;

    /** The most one wager may be (far beyond any balance; it keeps the reward table's sums in range). */
    public static final long MAX_WAGER = 1_000_000_000L;

    /** Today's daily tokens: {@link #DAILY_LEAST} to {@link #DAILY_MOST}, each as likely. */
    public static int daily(RandomGenerator random) {
        return DAILY_LEAST + random.nextInt(DAILY_MOST - DAILY_LEAST + 1);
    }

    /** Whether an account last given its daily tokens on {@code last} (ISO date, or null) gets them on {@code today}. */
    public static boolean dailyDue(String last, LocalDate today) {
        if (last == null || last.isBlank()) return true;
        try {
            return LocalDate.parse(last).isBefore(today);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** "1 token", "1,250 tickets". */
    public static String count(long n, String noun) {
        return String.format(Locale.ROOT, "%,d", n) + " " + noun + (n == 1 ? "" : "s");
    }

    /** "100 tokens and 5 tickets", "1 token", "5 tickets" (what is none is left out; both none: ""). */
    public static String both(long tokens, long tickets) {
        String t = tokens == 0 ? "" : count(tokens, "token"), k = tickets == 0 ? "" : count(tickets, "ticket");
        return t.isEmpty() ? k : k.isEmpty() ? t : t + " and " + k;
    }

    /**
     * What the host gave {@code who} (a minus: took back), as the log and the
     * player's toast say it: "gave Ann 100 tokens and 5 tickets", "took back 50
     * tokens from Ann", "gave you 100 tokens and took back 5 tickets"; nothing
     * changed: "gave Ann nothing".
     */
    public static String gift(long tokens, long tickets, String who) {
        String gave = both(Math.max(0, tokens), Math.max(0, tickets));
        String took = both(-Math.min(0, tokens), -Math.min(0, tickets));
        if (gave.isEmpty() && took.isEmpty()) return "gave " + who + " nothing";
        if (took.isEmpty()) return "gave " + who + " " + gave;
        if (gave.isEmpty()) return "took back " + took + " from " + who;
        return "gave " + who + " " + gave + " and took back " + took;
    }

    /** "1st", "2nd", "3rd", "11th", "22nd". */
    public static String place(int n) {
        int t = n % 100;
        String s = t >= 11 && t <= 13 ? "th" : switch (n % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
        return n + s;
    }
}
