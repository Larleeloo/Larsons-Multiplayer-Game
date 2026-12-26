package com.larsons.game.net;

import com.larsons.game.tokens.MatchGame;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * The looter-shooter as the {@link com.larsons.game.tokens.Match} at its cabinet knows it: a run is a round. It begins as
 * the party sets out from the gatehouse, it is over once everyone is down, and the places go by points. The run itself goes
 * on elsewhere ({@link ArenaHost}); what it comes to is told here, on the lobby's thread.
 */
final class ArenaGame implements MatchGame {

    static final String ID = "looter_shooter", TITLE = "Stay Buried";

    /** Who is in the round, whoever has the most points first, and how many those are. */
    private final Map<Integer, Integer> points = new LinkedHashMap<>();
    private boolean over;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String title() {
        return TITLE;
    }

    @Override
    public String blurb() {
        return "Room after room of the dead, until everyone is down. The wagers are staked as you set out, and whoever has"
                + " the most points at the end is first.";
    }

    @Override
    public boolean beginsItself() {
        return true;
    }

    @Override
    public void begin(List<Integer> players, RandomGenerator random) {
        points.clear();
        for (int p : players) points.put(p, 0);
        over = false;
    }

    /**
     * What each of those in the run has by now, the most first. Whoever has joined it on the way is no part of the round, and
     * plays for fun. {@code over}: everyone is down.
     */
    void told(Map<Integer, Integer> now, boolean over) {
        Map<Integer, Integer> had = new LinkedHashMap<>(points);
        points.clear();
        for (var e : now.entrySet()) if (had.containsKey(e.getKey())) points.put(e.getKey(), e.getValue());
        had.forEach(points::putIfAbsent);
        this.over |= over;
    }

    @Override
    public boolean update(double dt) {
        return over;
    }

    @Override
    public void left(int player) {
        points.remove(player);
    }

    @Override
    public Map<Integer, Integer> places() {
        Map<Integer, Integer> places = new LinkedHashMap<>();
        for (int p : points.keySet()) places.put(p, places.size() + 1);
        return places;
    }

    @Override
    public int shown(int player) {
        return points.getOrDefault(player, -1);
    }
}
