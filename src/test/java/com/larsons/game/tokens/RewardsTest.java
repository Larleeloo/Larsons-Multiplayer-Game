package com.larsons.game.tokens;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Larson's reward table ("Tokens system.md"), line by line, and the daily tokens. */
class RewardsTest {

    private static Reward r(int place, int players, long wager) {
        return Rewards.STANDARD.reward(place, players, wager);
    }

    @Test
    void everyLineOfTheTable() {
        long tw = 10;
        for (int n = 2; n <= 3; n++) {
            assertEquals(new Reward(10, 100, 0), r(1, n, tw), "1st of " + n);
            assertEquals(Reward.NONE, r(2, n, tw), "2nd of " + n);
            assertEquals(Reward.NONE, r(3, n, tw), "3rd of " + n);
        }
        for (int n = 4; n <= 5; n++) {
            assertEquals(new Reward(13, 150, 1), r(1, n, tw), "1st of " + n);
            assertEquals(new Reward(10, 100, 0), r(2, n, tw), "2nd of " + n);
            assertEquals(new Reward(7, 50, 0), r(3, n, tw), "3rd of " + n);
            assertEquals(Reward.NONE, r(4, n, tw), "4th of " + n);
        }
        for (int n = 6; n <= 10; n++) {
            assertEquals(new Reward(25, 350, 2), r(1, n, tw), "1st of " + n);
            assertEquals(new Reward(13, 150, 1), r(2, n, tw), "2nd of " + n);
            assertEquals(new Reward(10, 100, 0), r(3, n, tw), "3rd of " + n);
            assertEquals(new Reward(7, 50, 0), r(4, n, tw), "4th of " + n);
            assertEquals(Reward.NONE, r(5, n, tw), "5th of " + n);
        }
        for (int n : new int[]{11, 12, 16, 40}) {
            assertEquals(new Reward(60 + 50, 2000 + 200, 4), r(1, n, tw), "1st of " + n);
            assertEquals(new Reward(30 + 25, 1000 + 100, 2), r(2, n, tw), "2nd of " + n);
            assertEquals(new Reward(15 + 12, 500 + 50, 1), r(3, n, tw), "3rd of " + n);
            assertEquals(new Reward(10 + 5, 100 + 10, 0), r(4, n, tw), "4th of " + n);
            assertEquals(new Reward(7, 50, 0), r(5, n, tw), "5th of " + n);
            assertEquals(new Reward(5, 20, 0), r(6, n, tw), "6th of " + n);
            assertEquals(Reward.NONE, r(7, n, tw), "7th of " + n);
            assertEquals(Reward.NONE, r(n, n, tw), "last of " + n);
        }
    }

    @Test
    void everyAmountIsRoundedUpAndNeverPastAWholeOne() {
        assertEquals(10, r(1, 4, 7).tokens());            // 1.3 x 7 = 9.1
        assertEquals(5, r(3, 4, 7).tokens());             // 0.7 x 7 = 4.9
        assertEquals(2, r(6, 11, 3).tokens());            // 0.5 x 3 = 1.5
        assertEquals(17, r(3, 11, 3).tokens());           // 1.5 x 3 + 12 = 16.5
        assertEquals(new Reward(1, 5, 0), r(4, 6, 1));    // 0.7 x 1 = 0.7
        // the table's multipliers against exact arithmetic, for every wager from 1 to 2,000 (none wins nothing)
        int[][] lines = {{1, 4, 13, 150}, {3, 4, 7, 50}, {1, 6, 25, 350}, {3, 11, 15, 500}, {6, 11, 5, 20}};
        for (long w = 1; w <= 2000; w++) {
            for (int[] l : lines) {
                Reward got = r(l[0], l[1], w);
                long bonus = l[1] >= 11 && l[0] == 3 ? 12 : 0, ticketBonus = l[1] >= 11 && l[0] == 3 ? 50 : 0;
                assertEquals(ceilTenths(l[2], w) + bonus, got.tokens(), "tokens, line " + l[0] + "/" + l[1] + ", " + w);
                assertEquals(ceilTenths(l[3], w) + ticketBonus, got.tickets(), "tickets, line " + l[0] + "/" + l[1]
                        + ", " + w);
            }
        }
    }

    private static long ceilTenths(int tenths, long n) {
        return BigDecimal.valueOf(tenths).multiply(BigDecimal.valueOf(n)).divide(BigDecimal.TEN, 0, RoundingMode.CEILING)
                .longValueExact();
    }

    @Test
    void noWagerWinsNothingNotEvenThePrizesOrTheBonuses() {
        for (int n = 2; n <= 16; n++) {
            for (int place = 1; place <= n; place++) assertEquals(Reward.NONE, r(place, n, 0), place + " of " + n);
        }
        // a single token is a wager: the prizes and the 11+ bonuses come with it
        assertEquals(new Reward(2, 15, 1), r(1, 4, 1));          // 1.3 x 1, rounded up
        assertEquals(new Reward(6 + 50, 200 + 200, 4), r(1, 11, 1));
        assertEquals(new Reward(1 + 5, 10 + 10, 0), r(4, 11, 1));
    }

    @Test
    void aloneOrNoPlaceWinsNothing() {
        assertEquals(Reward.NONE, r(1, 1, 100));
        assertEquals(Reward.NONE, r(1, 0, 100));
        assertEquals(Reward.NONE, r(0, 5, 100));
        assertEquals(Reward.NONE, r(-1, 5, 100));
        assertEquals(Reward.NONE, r(1, 2, -50));
    }

    @Test
    void placesPaidGoWithTheNumberOfPlayers() {
        int[] paid = {0, 0, 1, 1, 3, 3, 4, 4, 4, 4, 4, 6, 6, 6, 6, 6, 6};
        for (int n = 0; n < paid.length; n++) assertEquals(paid[n], Rewards.placesPaid(n), n + " players");
        for (int n = 2; n <= 16; n++) {
            assertTrue(r(Rewards.placesPaid(n), n, 10).any(), "the last paid place of " + n + " is paid");
            assertFalse(r(Rewards.placesPaid(n) + 1, n, 10).any(), "the place after it is not");
        }
    }

    @Test
    void theBiggestWagerStaysInRange() {
        Reward top = r(1, 11, Long.MAX_VALUE);
        assertEquals(6 * Tokens.MAX_WAGER + 50, top.tokens());
        assertEquals(200 * Tokens.MAX_WAGER + 200, top.tickets());
    }

    @Test
    void rewardsInWords() {
        assertEquals("13 tokens, 150 tickets and a prize", new Reward(13, 150, 1).describe());
        assertEquals("10 tokens and 100 tickets", new Reward(10, 100, 0).describe());
        assertEquals("1 token and 2 prizes", new Reward(1, 0, 2).describe());
        assertEquals("nothing", Reward.NONE.describe());
        assertThrows(IllegalArgumentException.class, () -> new Reward(-1, 0, 0));
        assertEquals("1,250 tickets", Tokens.count(1250, "ticket"));
        assertEquals("1 token", Tokens.count(1, "token"));
        String[] places = {"1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "111th"};
        int[] n = {1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 111};
        for (int i = 0; i < n.length; i++) assertEquals(places[i], Tokens.place(n[i]));
    }

    @Test
    void dailyTokensAreFiftyToTwoHundred() {
        SplittableRandom random = new SplittableRandom(7);
        int least = Integer.MAX_VALUE, most = 0;
        for (int i = 0; i < 20_000; i++) {
            int t = Tokens.daily(random);
            least = Math.min(least, t);
            most = Math.max(most, t);
        }
        assertEquals(50, least);
        assertEquals(200, most);
    }

    @Test
    void dailyTokensComeOnceADay() {
        LocalDate today = LocalDate.of(2026, 12, 2);
        assertTrue(Tokens.dailyDue(null, today), "never had them");
        assertTrue(Tokens.dailyDue("", today));
        assertTrue(Tokens.dailyDue("2026-12-01", today), "yesterday's");
        assertTrue(Tokens.dailyDue("2025-12-02", today), "a year ago");
        assertFalse(Tokens.dailyDue("2026-12-02", today), "today's already");
        assertFalse(Tokens.dailyDue("2026-12-03", today), "a clock put back gives none twice");
        assertTrue(Tokens.dailyDue("not a day", today));
    }
}
