package com.larsons.game.mp;

import com.larsons.game.g3d.world.Quality;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The looter-shooter's speed test, on paper: the same walk through both test rooms at every quality, the time each frame
 * took, and what comes of that in figures one can read out, send on, and hold against another computer's. It counts;
 * {@link TestRoomScreen} walks and draws.
 */
final class SpeedTest {

    /** One walk: through a room at a quality. */
    record Leg(TestRoomScreen.Place place, Quality quality) {}

    /**
     * What came of a walk: the picture's size, how many frames were drawn, how many a second on the whole and in the slowest
     * hundredth of them, how long the processor was busy with each (milliseconds), its triangles, and what the card did in it.
     */
    record Result(Leg leg, int width, int height, int frames, double average, double slowest, double busy, int triangles,
                  List<Map.Entry<String, Double>> card) {

        /** Whether it is as smooth as the game is meant to be: sixty a second, and never far from it. */
        boolean smooth() {
            return average >= 60 && slowest >= 50;
        }
    }

    /** Seconds stood at the start of a walk, until the picture and the card have settled, and seconds walked. */
    static final double SETTLE = 1.2, WALK = 7;

    /** High first: it is the one the rooms are made for, and whoever stops early has that. */
    static final List<Leg> LEGS = legs(Quality.HIGH, Quality.MEDIUM, Quality.LOW, Quality.ULTRA);

    private static List<Leg> legs(Quality... order) {
        List<Leg> out = new ArrayList<>();
        for (Quality q : order) for (TestRoomScreen.Place p : TestRoomScreen.Place.values()) out.add(new Leg(p, q));
        return List.copyOf(out);
    }

    final List<Result> results = new ArrayList<>();
    private double[] frames = new double[2048];
    private int counted;
    private double settling, walked, busy;

    /** The walk under way, or null when all are done. */
    Leg now() {
        return results.size() < LEGS.size() ? LEGS.get(results.size()) : null;
    }

    /** How far along its way the camera is, 0 to 1. */
    double along() {
        return Math.min(1, walked / WALK);
    }

    /** How far along the whole test is, 0 to 1. */
    double share() {
        return Math.min(1, (results.size() + Math.min(1, (settling + walked) / (SETTLE + WALK))) / LEGS.size());
    }

    /** Begin the walk (again). */
    void begin() {
        counted = 0;
        settling = walked = busy = 0;
    }

    /** Whether frames count yet: the first second or so of a walk stands still. */
    boolean counting() {
        return settling >= SETTLE;
    }

    /** A frame took {@code seconds}, of which the processor was busy drawing it for {@code drawing}. */
    void frame(double seconds, double drawing) {
        if (!counting()) {
            settling += seconds;
            return;
        }
        if (counted == frames.length) frames = Arrays.copyOf(frames, counted * 2);
        frames[counted++] = seconds;
        walked += seconds;
        busy += drawing;
    }

    /** Whether the walk is over: its time is up, and there is at least a frame to speak of. */
    boolean over() {
        return walked >= WALK && counted > 0;
    }

    /** Write down what came of the walk; the next one is up. */
    void end(int width, int height, int triangles, List<Map.Entry<String, Double>> card) {
        double[] f = Arrays.copyOf(frames, counted);
        results.add(new Result(now(), width, height, counted, counted / walked, slowest(f), busy / counted * 1000, triangles, List.copyOf(card)));
        begin();
    }

    /** Frames a second in the slowest hundredth of {@code seconds} (at least one frame of them). */
    static double slowest(double[] seconds) {
        double[] s = seconds.clone();
        Arrays.sort(s);
        int n = Math.max(1, s.length / 100);
        double sum = 0;
        for (int i = s.length - n; i < s.length; i++) sum += s[i];
        return n / sum;
    }

    Result of(TestRoomScreen.Place place, Quality quality) {
        for (Result r : results) if (r.leg.place() == place && r.leg.quality() == quality) return r;
        return null;
    }

    /** The best-looking quality that stayed smooth in every room, or null: none did (or none has been through them all). */
    Quality best() {
        Quality best = null;
        for (Quality q : Quality.values()) {
            boolean all = true;
            for (TestRoomScreen.Place p : TestRoomScreen.Place.values()) {
                Result r = of(p, q);
                all &= r != null && r.smooth();
            }
            if (all) best = q;
        }
        return best;
    }

    /** All of it in words and columns, {@code about} (the game, the card, the computer: a line each) first. */
    String report(List<String> about) {
        StringBuilder s = new StringBuilder();
        for (String a : about) s.append(a).append('\n');
        s.append('\n').append(String.format(Locale.ROOT, "%-10s%-15s%12s%16s%14s%12s%16s%n", "Quality", "Room", "Frames/s", "Slowest 1%", "Picture", "Processor", "Triangles"));
        for (Result r : results) {
            s.append(String.format(Locale.ROOT, "%-10s%-15s%12.1f%16.1f%14s%9.2f ms%,16d%n", r.leg.quality().label, r.leg.place().label, r.average, r.slowest,
                    r.width + " x " + r.height, r.busy, r.triangles));
        }
        s.append("\nWhat the graphics card did in a frame, milliseconds:\n");
        for (Result r : results) {
            StringBuilder c = new StringBuilder();
            double all = 0;
            for (Map.Entry<String, Double> e : r.card) {
                all += e.getValue();
                c.append(String.format(Locale.ROOT, ", %s %.2f", e.getKey(), e.getValue()));
            }
            s.append(String.format(Locale.ROOT, "%s, %s: %.2f in all%s%n", r.leg.quality().label, r.leg.place().label.toLowerCase(Locale.ROOT), all, c));
        }
        return s.toString().replace("\r\n", "\n");
    }
}
