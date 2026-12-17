package com.larsons.game.hockey;

import com.larsons.game.lobby.Move;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Reward;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The air hockey table's games as its match plays them: two players and no more, the wagers staked as the game
 * begins, first to seven, the winner paid by the standard table - and a player who steps back mid-game losing it.
 */
class AirHockeyTest {

    /** Accounts as plain numbers: each player's tokens, and what the games paid them. */
    static final class Bank implements Match.Bank {
        final Map<Integer, Long> tokens = new HashMap<>(), tickets = new HashMap<>();
        final Map<Integer, Integer> places = new HashMap<>();

        @Override
        public long tokens(int player) {
            return tokens.getOrDefault(player, 0L);
        }

        @Override
        public void stake(int player, long amount, String why) {
            tokens.merge(player, -amount, Long::sum);
        }

        @Override
        public void pay(int player, int place, long staked, Reward reward, String why) {
            tokens.merge(player, reward.tokens(), Long::sum);
            tickets.merge(player, reward.tickets(), Long::sum);
            places.put(player, place);
        }
    }

    private final Bank bank = new Bank();
    private final Rink rink = new Rink();
    private final AirHockey game = new AirHockey(rink);
    private final Match match = new Match("air_hockey", "Air hockey", game, new SplittableRandom(11));
    /** Both ends played by the bots' tactics, as evenly matched as two players can be. */
    private final Tactics[] hands = {new Tactics(5, 0.7), new Tactics(6, 0.7)};

    /** Player {@code id} takes end {@code end} with 100 tokens and wagers {@code wager}, as the host has them do. */
    private void take(int end, int id, long wager) {
        bank.tokens.put(id, 100L);
        assertNull(match.join(id));
        game.at(end, id);
        rink.here(end, true);
        assertEquals(wager, match.wager(id, wager, bank));
    }

    /** One of the host's ticks: the mallets where their players aim them, the puck, the match. */
    private void tick() {
        double dt = 1.0 / Move.TICK_RATE;
        for (int e = 0; e < 2; e++) {
            if (game.at(e) == 0) continue;
            double[] aim = hands[e].aim(rink, e, dt);
            rink.aim(e, aim[0], aim[1]);
        }
        rink.step();
        rink.quantize();
        match.update(dt, bank);
        if (match.phase() != Match.Phase.PLAYING && rink.scoring()) rink.endGame();
    }

    private void run(double seconds) {
        for (int i = 0; i < seconds * Move.TICK_RATE; i++) tick();
    }

    private void ready() {
        for (Match.Seat s : match.seats()) match.ready(s.player, true);
    }

    @Test
    void aGameOfTwoIsPaidToItsWinner() {
        take(0, 1, 10);
        take(1, 2, 4);
        assertEquals("Air hockey has 2 players already.", match.join(3), "two ends, two players");
        ready();
        run(Match.COUNTDOWN + 0.1);
        assertEquals(Match.Phase.PLAYING, match.phase());
        assertTrue(rink.scoring(), "the goals count");
        assertEquals(0, rink.score(0) + rink.score(1), "nothing to nothing");
        assertEquals(90, bank.tokens(1), "the wagers staked as the game begins");
        assertEquals(96, bank.tokens(2));

        // first to seven (bot against bot: a few minutes)
        for (int i = 0; i < 12 * 60 * Move.TICK_RATE && match.phase() == Match.Phase.PLAYING; i++) tick();
        assertEquals(Match.Phase.RESULTS, match.phase(), "the game is over");
        int w = rink.winner();
        assertTrue(w == 0 || w == 1);
        assertEquals(Rink.TO_WIN, rink.score(w));
        assertTrue(rink.score(1 - w) < Rink.TO_WIN);
        int winner = game.at(w), loser = game.at(1 - w);
        assertEquals(Map.of(winner, 1, loser, 2), bank.places);
        // the standard table for two: the winner gets back as many tokens as staked, and ten times that in tickets
        long staked = winner == 1 ? 10 : 4;
        assertEquals(100, bank.tokens(winner));
        assertEquals(10 * staked, bank.tickets.get(winner));
        assertEquals(100 - (winner == 1 ? 4 : 10), bank.tokens(loser), "the loser's wager is spent");
        assertEquals(Reward.NONE, match.seat(loser).reward);
        assertEquals(Rink.TO_WIN, match.game().shown(winner), "the score each end got, for the results");

        // the results up: the puck back in play, for fun, and nothing counts
        run(1);
        assertFalse(rink.scoring());
        run(Match.RESULTS);
        assertEquals(Match.Phase.GATHERING, match.phase());
        assertFalse(game.on());
    }

    @Test
    void aLonePlayerKnocksThePuckAboutButAGameNeedsTwo() {
        take(0, 1, 5);
        ready();
        run(Match.COUNTDOWN + 1);
        assertEquals(Match.Phase.GATHERING, match.phase(), "nobody to play");
        assertFalse(rink.scoring());
        assertNotEquals(Rink.Phase.IDLE, rink.phase(), "the puck served to the one there");
        assertEquals(100, bank.tokens(1), "nothing staked");
        // someone takes the other end: a game once both are ready
        take(1, 2, 0);
        run(0.5);
        assertEquals(Match.Phase.GATHERING, match.phase());
        match.ready(2, true);
        run(Match.COUNTDOWN + 0.1);
        assertEquals(Match.Phase.PLAYING, match.phase());
        assertEquals(95, bank.tokens(1));
        assertEquals(100, bank.tokens(2), "no wager, nothing staked");
    }

    @Test
    void steppingBackMidGameLosesIt() {
        take(0, 1, 10);
        take(1, 2, 10);
        ready();
        run(Match.COUNTDOWN + 0.1);
        assertEquals(Match.Phase.PLAYING, match.phase());
        run(5);
        // end 1's player steps back, as the host has them: out of the match, the end free
        match.leave(2);
        game.at(1, 0);
        rink.here(1, false);
        assertTrue(match.seat(2).forfeited);
        assertEquals(Rink.Phase.OVER, rink.phase(), "the game is over at once");
        assertEquals(0, rink.winner(), "won by the end still there");
        run(AirHockey.OVER_PAUSE + 0.2);
        assertEquals(Match.Phase.RESULTS, match.phase());
        assertEquals(Map.of(1, 1), bank.places, "only the one who stayed is placed");
        assertEquals(100, bank.tokens(1));
        assertEquals(100, bank.tickets.get(1));
        assertEquals(90, bank.tokens(2), "the stake is gone");
        // and the end can be taken for the next game
        run(Match.RESULTS + 0.1);
        assertNull(match.seat(2));
        assertNull(match.join(3));
    }
}
