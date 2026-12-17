package com.larsons.game.hockey;

import com.larsons.game.tokens.MatchGame;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * A game of air hockey, as the table's {@link com.larsons.game.tokens.Match} plays it: two players, one at
 * each end, first to {@link Rink#TO_WIN} goals. The match does the wagers, the ready, the countdown and the
 * rewards, as at the cabinets (the winner of two is paid by the standard table: as many tokens as they
 * wagered, and ten times that in tickets); this says who is playing, starts the {@link Rink}'s game and says
 * when it is over and who won. The host moves the rink itself every tick, in a game or not (between games the
 * puck is there to knock about).
 */
public final class AirHockey implements MatchGame {

    public static final String ID = "air_hockey";
    /** Seconds the winning goal is looked at before the results. */
    public static final double OVER_PAUSE = 1.6;

    private final Rink rink;
    /** Who is at each end (0: nobody), as the host has them; and at each end when the game began. */
    private final int[] at = new int[2], began = new int[2];
    private final Set<Integer> gone = new HashSet<>();
    private boolean on;

    public AirHockey(Rink rink) {
        this.rink = rink;
    }

    public Rink rink() {
        return rink;
    }

    /** Player {@code player} is at end {@code end} now (0: nobody is). */
    public void at(int end, int player) {
        at[end] = player;
    }

    /** Who is at end {@code end} (0: nobody). */
    public int at(int end) {
        return at[end];
    }

    /** The end {@code player} is at, or -1. */
    public int endOf(int player) {
        return player == 0 ? -1 : at[0] == player ? 0 : at[1] == player ? 1 : -1;
    }

    /** Whether a game is being played (begun and not yet over). */
    public boolean on() {
        return on;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String title() {
        return "Air Hockey";
    }

    @Override
    public String blurb() {
        return "First to " + Rink.TO_WIN + " goals wins. Your mallet follows the mouse (or the left stick): keep the"
                + " puck out of your goal and slam it into theirs.";
    }

    @Override
    public int fewest() {
        return 2;
    }

    @Override
    public int most() {
        return 2;
    }

    @Override
    public void begin(List<Integer> players, RandomGenerator random) {
        began[0] = at[0];
        began[1] = at[1];
        gone.clear();
        on = true;
        rink.newGame(random.nextInt(2));
    }

    @Override
    public boolean update(double dt) {
        if (!on) return true;
        if (rink.phase() == Rink.Phase.OVER && rink.overFor() >= OVER_PAUSE) on = false;
        return !on;
    }

    @Override
    public void left(int player) {
        gone.add(player);
        int end = began[0] == player ? 0 : began[1] == player ? 1 : -1;
        if (end >= 0) rink.forfeit(end);
    }

    @Override
    public Map<Integer, Integer> places() {
        Map<Integer, Integer> out = new LinkedHashMap<>();
        int w = rink.winner();
        if (w < 0) w = rink.score(0) >= rink.score(1) ? 0 : 1;
        if (began[w] != 0 && !gone.contains(began[w])) out.put(began[w], 1);
        if (began[1 - w] != 0 && !gone.contains(began[1 - w])) out.put(began[1 - w], out.isEmpty() ? 1 : 2);
        return out;
    }

    /** A player's goals in the game (what the match's state carries for each seat). */
    @Override
    public int shown(int player) {
        int end = began[0] == player ? 0 : began[1] == player ? 1 : -1;
        return end < 0 ? -1 : rink.score(end);
    }
}
