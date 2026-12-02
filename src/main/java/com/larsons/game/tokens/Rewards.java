package com.larsons.game.tokens;

import java.util.List;

/**
 * The arcade's reward table for games of two or more players, as Larson set
 * it out ("Tokens system.md"). TW is the tokens the player wagered:
 *
 * <pre>
 *   Place  Players   Tokens        Tickets          Prizes
 *   1st    2-3       1 TW          10 TW            -
 *   1st    4-5       1.3 TW        15 TW            1
 *   2nd    4-5       1 TW          10 TW            -
 *   3rd    4-5       0.7 TW        5 TW             -
 *   1st    6-10      2.5 TW        35 TW            2
 *   2nd    6-10      1.3 TW        15 TW            1
 *   3rd    6-10      1 TW          10 TW            -
 *   4th    6-10      0.7 TW        5 TW             -
 *   1st    11+       6 TW + 50     200 TW + 200     4
 *   2nd    11+       3 TW + 25     100 TW + 100     2
 *   3rd    11+       1.5 TW + 12   50 TW + 50       1
 *   4th    11+       1 TW + 5      10 TW + 10       -
 *   5th    11+       0.7 TW        5 TW             -
 *   6th    11+       0.5 TW        2 TW             -
 * </pre>
 *
 * A place the table does not list wins nothing; every amount is rounded up.
 * The wager itself is staked when the game starts (taken from the player),
 * and what the table gives is what comes back: first of two or three gets
 * the wager back and ten times it in tickets, a lower place may get part of
 * it back, and the places not listed lose it. Rounding is done in whole
 * numbers (tenths), so 1.3 times 10 is 13, never 14 from a float's error.
 */
public final class Rewards {

    private Rewards() {}

    /** One line of the table: the players it covers, the place, and what it gives (multipliers in tenths). */
    record Line(int fewest, int most, int place, int tokenTenths, int tokenBonus, int ticketTenths, int ticketBonus,
                int prizes) {}

    static final List<Line> LINES = List.of(
            new Line(2, 3, 1, 10, 0, 100, 0, 0),
            new Line(4, 5, 1, 13, 0, 150, 0, 1),
            new Line(4, 5, 2, 10, 0, 100, 0, 0),
            new Line(4, 5, 3, 7, 0, 50, 0, 0),
            new Line(6, 10, 1, 25, 0, 350, 0, 2),
            new Line(6, 10, 2, 13, 0, 150, 0, 1),
            new Line(6, 10, 3, 10, 0, 100, 0, 0),
            new Line(6, 10, 4, 7, 0, 50, 0, 0),
            new Line(11, Integer.MAX_VALUE, 1, 60, 50, 2000, 200, 4),
            new Line(11, Integer.MAX_VALUE, 2, 30, 25, 1000, 100, 2),
            new Line(11, Integer.MAX_VALUE, 3, 15, 12, 500, 50, 1),
            new Line(11, Integer.MAX_VALUE, 4, 10, 5, 100, 10, 0),
            new Line(11, Integer.MAX_VALUE, 5, 7, 0, 50, 0, 0),
            new Line(11, Integer.MAX_VALUE, 6, 5, 0, 20, 0, 0));

    /** The table above. */
    public static final RewardTable STANDARD = Rewards::standard;

    static Reward standard(int place, int players, long wager) {
        long tw = Math.max(0, Math.min(Tokens.MAX_WAGER, wager));
        for (Line l : LINES) {
            if (l.place() == place && players >= l.fewest() && players <= l.most()) {
                return new Reward(tenths(l.tokenTenths(), tw) + l.tokenBonus(), tenths(l.ticketTenths(), tw) + l.ticketBonus(),
                        l.prizes());
            }
        }
        return Reward.NONE;
    }

    /** {@code tenths / 10} times {@code n}, rounded up, in whole numbers. */
    static long tenths(int tenths, long n) {
        return (tenths * n + 9) / 10;
    }

    /** The places that win something with {@code players} in the game (the rest lose their wager). */
    public static int placesPaid(int players) {
        int most = 0;
        for (Line l : LINES) if (players >= l.fewest() && players <= l.most()) most = Math.max(most, l.place());
        return most;
    }
}
