package com.larsons.game.tokens;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * The cabinets' stand-in game, until each has its own: every player at the
 * cabinet draws a number from 1 to 99 (no two the same), the numbers are
 * shown one after another, and the highest comes first. Nothing to press, so
 * nothing to cheat and no line too slow: the host draws, everyone sees the
 * same. It is here so the wagers and rewards can be tried for real.
 */
public final class LuckyDraw implements MatchGame {

    public static final String ID = "lucky_draw";
    /** Seconds before the first number shows, and between one and the next. */
    static final double FIRST = 1.6, EACH = 0.45, LAST_LOOK = 0.8;

    private final List<Integer> order = new ArrayList<>();
    private final Map<Integer, Integer> drawn = new HashMap<>();
    private final List<Integer> gone = new ArrayList<>();
    private double time;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String title() {
        return "Lucky Draw";
    }

    @Override
    public String blurb() {
        return "Everyone draws a number from 1 to 99: the highest wins. (A stand-in until this cabinet gets its own game.)";
    }

    @Override
    public void begin(List<Integer> players, RandomGenerator random) {
        order.clear();
        drawn.clear();
        gone.clear();
        time = 0;
        List<Integer> numbers = new ArrayList<>(99);
        for (int i = 1; i <= 99; i++) numbers.add(i);
        // a shuffle from the host's own generator (Collections.shuffle wants a java.util.Random)
        for (int i = numbers.size() - 1; i > 0; i--) Collections.swap(numbers, i, random.nextInt(i + 1));
        for (int i = 0; i < players.size(); i++) {
            order.add(players.get(i));
            drawn.put(players.get(i), numbers.get(i));
        }
    }

    @Override
    public boolean update(double dt) {
        time += dt;
        return time >= FIRST + EACH * Math.max(0, order.size() - 1) + LAST_LOOK;
    }

    @Override
    public void left(int player) {
        if (!gone.contains(player)) gone.add(player);
    }

    @Override
    public Map<Integer, Integer> places() {
        List<Integer> in = new ArrayList<>();
        for (int p : order) if (!gone.contains(p)) in.add(p);
        in.sort((a, b) -> Integer.compare(drawn.get(b), drawn.get(a)));
        Map<Integer, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < in.size(); i++) out.put(in.get(i), i + 1);
        return out;
    }

    @Override
    public int shown(int player) {
        int i = order.indexOf(player);
        if (i < 0 || time < FIRST + EACH * i) return -1;
        return drawn.get(player);
    }
}
