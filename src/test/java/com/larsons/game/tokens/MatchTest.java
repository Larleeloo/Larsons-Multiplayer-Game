package com.larsons.game.tokens;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.*;

/** A cabinet's rounds: wagers staked as a round begins, and paid by the table for each place. */
class MatchTest {

    /** Accounts as plain numbers: each player's tokens, and what each round paid them. */
    static final class Bank implements Match.Bank {
        final Map<Integer, Long> tokens = new HashMap<>();
        final Map<Integer, Long> tickets = new HashMap<>();
        final Map<Integer, Integer> places = new HashMap<>();
        final List<String> said = new ArrayList<>();

        @Override
        public long tokens(int player) {
            return tokens.getOrDefault(player, 0L);
        }

        @Override
        public void stake(int player, long amount, String why) {
            assertTrue(amount > 0 && amount <= tokens(player), "staked " + amount + " of " + tokens(player));
            tokens.merge(player, -amount, Long::sum);
            said.add(why);
        }

        @Override
        public void pay(int player, int place, long staked, Reward reward, String why) {
            tokens.merge(player, reward.tokens(), Long::sum);
            tickets.merge(player, reward.tickets(), Long::sum);
            places.put(player, place);
            said.add(why);
        }
    }

    /** A game a second long whose places go by the players' ids: the highest first. */
    static class HighestId implements MatchGame {
        List<Integer> began = List.of();
        final Set<Integer> gone = new HashSet<>();
        double time;

        @Override
        public String id() {
            return "highest_id";
        }

        @Override
        public String title() {
            return "Highest id";
        }

        @Override
        public String blurb() {
            return "";
        }

        @Override
        public void begin(List<Integer> players, RandomGenerator random) {
            began = List.copyOf(players);
            gone.clear();
            time = 0;
        }

        @Override
        public boolean update(double dt) {
            return (time += dt) >= 1;
        }

        @Override
        public void left(int player) {
            gone.add(player);
        }

        @Override
        public Map<Integer, Integer> places() {
            List<Integer> in = new ArrayList<>(began.stream().filter(p -> !gone.contains(p)).toList());
            in.sort(Comparator.reverseOrder());
            Map<Integer, Integer> out = new LinkedHashMap<>();
            for (int i = 0; i < in.size(); i++) out.put(in.get(i), i + 1);
            return out;
        }

        @Override
        public int shown(int player) {
            return -1;
        }
    }

    private final Bank bank = new Bank();
    private final HighestId game = new HighestId();
    private final Match match = new Match("cabinet_1", "Cabinet 1", game, new SplittableRandom(3));

    /** Players {@code ids} sit down with 100 tokens each and wager {@code wagers}. */
    private void sit(int[] ids, long[] wagers) {
        for (int i = 0; i < ids.length; i++) {
            bank.tokens.put(ids[i], 100L);
            assertNull(match.join(ids[i]));
            assertEquals(wagers[i], match.wager(ids[i], wagers[i], bank));
        }
    }

    private void run(double seconds) {
        for (double t = 0; t < seconds; t += 0.05) match.update(0.05, bank);
    }

    private void readyAll() {
        for (Match.Seat s : match.seats()) match.ready(s.player, true);
    }

    @Test
    void fourPlayersArePaidByTheTableForTheirPlaces() {
        sit(new int[]{1, 2, 3, 4}, new long[]{10, 0, 20, 7});
        match.update(0.05, bank);
        assertEquals(Match.Phase.GATHERING, match.phase(), "nobody is ready yet");
        readyAll();
        match.update(0.05, bank);
        assertEquals(Match.Phase.COUNTDOWN, match.phase());
        run(Match.COUNTDOWN + 0.1);
        assertEquals(Match.Phase.PLAYING, match.phase());
        // the wagers are staked as the round begins
        assertEquals(90, bank.tokens(1));
        assertEquals(100, bank.tokens(2));
        assertEquals(80, bank.tokens(3));
        assertEquals(93, bank.tokens(4));
        assertEquals(4, match.players());
        assertEquals(1, match.round());
        run(1.1);
        assertEquals(Match.Phase.RESULTS, match.phase());
        // places: 4, 3, 2, 1; four players are paid by the 4-5 lines
        assertEquals(Map.of(4, 1, 3, 2, 2, 3, 1, 4), bank.places);
        assertEquals(93 + 10, bank.tokens(4), "1st: 1.3 x 7 = 9.1, rounded up");
        assertEquals(105, bank.tickets.get(4));
        assertEquals(new Reward(10, 105, 1), match.seat(4).reward);
        assertEquals(80 + 20, bank.tokens(3), "2nd: 1 x 20 (the 20 staked are spent)");
        assertEquals(200, bank.tickets.get(3));
        assertEquals(100, bank.tokens(2), "3rd with no wager: nothing");
        assertEquals(Reward.NONE, match.seat(2).reward);
        assertEquals(90, bank.tokens(1), "4th: the wager lost");
        assertEquals(Reward.NONE, match.seat(1).reward);
        assertTrue(bank.said.stream().anyMatch(s -> s.startsWith("1st of 4 at Cabinet 1: 10 tokens, 105 tickets and a"
                + " prize")), bank.said.toString());

        // then gathering again, everyone to say they are ready once more
        run(Match.RESULTS + 0.1);
        assertEquals(Match.Phase.GATHERING, match.phase());
        assertEquals(4, match.seats().size());
        for (Match.Seat s : match.seats()) {
            assertFalse(s.ready, "ready again only when they say so");
            assertFalse(s.playing);
            assertEquals(0, s.staked);
        }
        run(Match.COUNTDOWN + 1);
        assertEquals(Match.Phase.GATHERING, match.phase(), "no round by itself");
    }

    @Test
    void leavingDuringTheRoundLosesTheStake() {
        sit(new int[]{1, 2, 3, 4}, new long[]{10, 10, 10, 10});
        readyAll();
        run(Match.COUNTDOWN + 0.2);
        assertEquals(Match.Phase.PLAYING, match.phase());
        match.leave(4);
        assertTrue(match.seat(4).forfeited);
        run(1.1);
        assertEquals(Match.Phase.RESULTS, match.phase());
        assertEquals(90, bank.tokens(4), "the stake is gone");
        assertFalse(bank.places.containsKey(4), "and nothing is paid");
        // the rest are placed among themselves, paid as a game of the four who began
        assertEquals(Map.of(3, 1, 2, 2, 1, 3), bank.places);
        assertEquals(90 + 13, bank.tokens(3));
        assertEquals(90 + 10, bank.tokens(2));
        assertEquals(90 + 7, bank.tokens(1));
        run(Match.RESULTS + 0.1);
        assertNull(match.seat(4), "gone once the results are over");
        assertEquals(3, match.seats().size());
    }

    @Test
    void noWagerWinsNothingWhateverTheGamesTable() {
        // a game whose own table would give everyone a prize, wager or not
        HighestId generous = new HighestId() {
            @Override
            public RewardTable rewards() {
                return (place, players, wager) -> new Reward(wager, 0, 1);
            }
        };
        Match m = new Match("cabinet_2", "Cabinet 2", generous, new SplittableRandom(5));
        for (int id = 1; id <= 4; id++) {
            bank.tokens.put(id, 100L);
            assertNull(m.join(id));
            m.wager(id, id == 4 ? 0 : 10, bank);
            m.ready(id, true);
        }
        for (double t = 0; t < Match.COUNTDOWN + 1.3; t += 0.05) m.update(0.05, bank);
        assertEquals(Match.Phase.RESULTS, m.phase());
        assertEquals(1, m.seat(4).place, "first, with no wager");
        assertEquals(Reward.NONE, m.seat(4).reward, "no wager, no reward");
        assertEquals(100, bank.tokens(4));
        assertTrue(bank.said.contains("1st of 4 at Cabinet 2: no wager, no reward"), bank.said.toString());
        assertEquals(new Reward(10, 0, 1), m.seat(3).reward, "the others are paid by the game's table");
    }

    @Test
    void aloneNothingIsStakedOrPaid() {
        sit(new int[]{1}, new long[]{50});
        readyAll();
        run(Match.COUNTDOWN + 0.2);
        assertEquals(Match.Phase.PLAYING, match.phase());
        assertEquals(100, bank.tokens(1));
        run(1.1);
        assertEquals(Match.Phase.RESULTS, match.phase());
        assertEquals(100, bank.tokens(1));
        assertTrue(bank.places.isEmpty(), "no payment at all");
        assertEquals(1, match.seat(1).place);
        assertEquals(Reward.NONE, match.seat(1).reward);
    }

    @Test
    void aWagerIsKeptToWhatThePlayerHas() {
        sit(new int[]{1, 2}, new long[]{0, 0});
        assertEquals(100, match.wager(1, 500, bank));
        assertEquals(0, match.wager(1, -5, bank));
        assertEquals(60, match.wager(1, 60, bank));
        assertEquals(-1, match.wager(9, 10, bank), "not sitting here");
        // what they have may drop before the round: the stake is what is left
        bank.tokens.put(1, 25L);
        readyAll();
        run(Match.COUNTDOWN + 0.2);
        assertEquals(Match.Phase.PLAYING, match.phase());
        assertEquals(25, match.seat(1).staked);
        assertEquals(0, bank.tokens(1));
        assertEquals(-1, match.wager(1, 10, bank), "no changing it during the round");
    }

    @Test
    void theCountdownWaitsForEveryone() {
        sit(new int[]{1, 2}, new long[]{5, 5});
        match.ready(1, true);
        run(Match.COUNTDOWN + 1);
        assertEquals(Match.Phase.GATHERING, match.phase());
        match.ready(2, true);
        run(1);
        assertEquals(Match.Phase.COUNTDOWN, match.phase());
        match.ready(2, false);
        run(0.1);
        assertEquals(Match.Phase.GATHERING, match.phase(), "a change of mind");
        match.ready(2, true);
        run(1);
        assertEquals(Match.Phase.COUNTDOWN, match.phase());
        bank.tokens.put(3, 100L);
        match.join(3);
        run(0.1);
        assertEquals(Match.Phase.GATHERING, match.phase(), "someone new sat down");
        assertEquals(100, bank.tokens(1), "nothing staked");
    }

    @Test
    void sittingDownDuringARoundWaitsForTheNext() {
        sit(new int[]{1, 2}, new long[]{10, 10});
        readyAll();
        run(Match.COUNTDOWN + 0.2);
        assertEquals(Match.Phase.PLAYING, match.phase());
        bank.tokens.put(5, 100L);
        assertNull(match.join(5));
        match.ready(5, true);
        assertFalse(match.seat(5).ready, "no readying during a round");
        run(1.1);
        assertEquals(Match.Phase.RESULTS, match.phase());
        assertFalse(match.seat(5).playing);
        assertFalse(bank.places.containsKey(5));
        assertEquals(100, bank.tokens(5));
        assertEquals(2, match.players(), "paid as a game of the two who began");
        assertEquals(90 + 10, bank.tokens(2), "1st of 2: 1 x 10");
        assertEquals(90, bank.tokens(1));
    }

    @Test
    void readyDuringTheResultsStartsTheNextRoundOnceTheyAreOver() {
        sit(new int[]{1, 2}, new long[]{0, 0});
        readyAll();
        run(Match.COUNTDOWN + 1.3);
        assertEquals(Match.Phase.RESULTS, match.phase());
        readyAll();
        run(Match.RESULTS + 0.1);
        assertEquals(Match.Phase.COUNTDOWN, match.phase());
        run(Match.COUNTDOWN + 0.1);
        assertEquals(2, match.round());
    }

    @Test
    void aGameThatBeginsItselfAsksNobodyWhetherTheyAreReady() {
        Match m = new Match("cabinet_3", "Cabinet 3", new HighestId() {
            @Override
            public boolean beginsItself() {
                return true;
            }
        }, new SplittableRandom(5));
        for (int id = 1; id <= 4; id++) {
            bank.tokens.put(id, 100L);
            assertNull(m.join(id));
            assertEquals(10, m.wager(id, 10, bank));
            m.ready(id, true);
        }
        for (int i = 0; i < 200; i++) m.update(0.05, bank);
        assertEquals(Match.Phase.GATHERING, m.phase(), "it began without the game's word");
        // the game says so, for three of them and somebody who is not here
        m.begin(List.of(1, 2, 4, 9), bank);
        assertEquals(Match.Phase.PLAYING, m.phase());
        assertEquals(3, m.players());
        assertEquals(10, m.seat(4).staked);
        assertEquals(List.of(0L, 10L), List.of(m.seat(4).wager, m.seat(3).wager), "a wager is good for one round where nobody says that they are ready");
        assertFalse(m.seat(3).playing);
        assertEquals(100, bank.tokens(3), "whoever stays behind stakes nothing");
        for (int i = 0; i < 25; i++) m.update(0.05, bank);
        assertEquals(Match.Phase.RESULTS, m.phase());
        assertEquals(Map.of(4, 1, 2, 2, 1, 3), bank.places);
        assertEquals(100, bank.tokens(4), "1st of 3: 1 x 10");
        // the next one may begin while the results are still shown
        m.wager(3, 30, bank);
        m.begin(List.of(3, 4), bank);
        assertEquals(Match.Phase.PLAYING, m.phase());
        assertEquals(2, m.players());
        assertEquals(70, bank.tokens(3));
        assertFalse(m.seat(1).playing);
        assertEquals(0, m.seat(1).place, "what the last one came to is over with");
        // with everybody gone from it, it is over, and whoever waited can begin the next
        m.leave(3);
        m.leave(4);
        m.begin(List.of(1, 2), bank);
        assertEquals(2, m.seats().size());
        assertEquals(List.of(3, 2), List.of(m.round(), m.players()));
        m.begin(List.of(9), bank);
        assertEquals(Match.Phase.GATHERING, m.phase(), "nobody to play it");
    }

    @Test
    void whoeverLeavesARoundAndComesBackWaitsForTheNext() {
        sit(new int[]{1, 2}, new long[]{10, 10});
        readyAll();
        run(Match.COUNTDOWN + 0.2);
        match.leave(1);
        assertTrue(match.seat(1).forfeited);
        assertNull(match.join(1));
        assertFalse(match.seat(1).forfeited || match.seat(1).playing);
        run(1.1);
        assertEquals(Match.Phase.RESULTS, match.phase());
        assertEquals(90, bank.tokens(1), "the stake is gone all the same");
        assertEquals(Map.of(2, 1), bank.places);
        run(Match.RESULTS + 0.1);
        assertEquals(Match.Phase.GATHERING, match.phase());
        assertNotNull(match.seat(1), "they sit here again");
    }

    @Test
    void thereAreNeverMoreSeatsThanThereCanBePlayers() {
        for (int id = 1; id <= Match.MAX_SEATS; id++) assertNull(match.join(id));
        readyAll();
        run(Match.COUNTDOWN + 0.2);
        assertEquals(Match.Phase.PLAYING, match.phase());
        for (int id = 1; id <= 3; id++) match.leave(id);
        for (int id = 21; id <= 23; id++) assertNull(match.join(id));
        assertNotNull(match.join(24));
        assertEquals(Match.MAX_SEATS, match.seats().size());
        for (int id = 21; id <= 23; id++) assertNotNull(match.seat(id));
    }

    @Test
    void aFullCabinetSaysSo() {
        for (int i = 1; i <= Match.MAX_SEATS; i++) assertNull(match.join(i));
        assertNotNull(match.join(Match.MAX_SEATS + 1));
        assertNull(match.join(1), "sitting where one sits already");
    }

    @Test
    void whatChangedIsToldOnce() {
        assertTrue(match.takeChanged());
        assertFalse(match.takeChanged());
        match.join(1);
        assertTrue(match.takeChanged());
        run(1);
        assertFalse(match.takeChanged(), "nothing moved on");
    }

    @Test
    void theLuckyDrawPlacesTheHighestNumberFirst() {
        LuckyDraw draw = new LuckyDraw();
        draw.begin(List.of(7, 3, 9, 1), new SplittableRandom(11));
        assertEquals(-1, draw.shown(7), "nothing shown at first");
        double t = 0;
        while (!draw.update(0.05)) t += 0.05;
        assertTrue(t > 2 && t < 4, "a round of four takes " + t + " s");
        Set<Integer> numbers = new HashSet<>();
        for (int p : List.of(7, 3, 9, 1)) {
            int n = draw.shown(p);
            assertTrue(n >= 1 && n <= 99, "drew " + n);
            numbers.add(n);
        }
        assertEquals(4, numbers.size(), "no two the same");
        Map<Integer, Integer> places = draw.places();
        assertEquals(4, places.size());
        int last = 100;
        for (int place = 1; place <= 4; place++) {
            final int want = place;
            int who = places.entrySet().stream().filter(e -> e.getValue() == want).findFirst().orElseThrow().getKey();
            assertTrue(draw.shown(who) < last, "place " + place);
            last = draw.shown(who);
        }
        draw.left(9);
        assertFalse(draw.places().containsKey(9), "those who left are not placed");
        assertEquals(3, draw.places().size());
    }
}
