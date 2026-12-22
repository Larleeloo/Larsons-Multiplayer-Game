package com.larsons.game.g3d.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL33C.*;

/**
 * How long the graphics card takes over each part of a frame. It is asked while it works and answers a few frames
 * later, so nothing waits for it.
 */
final class Timers implements AutoCloseable {

    private static final int LATE = 4;

    private static final class Part {
        final int[] query = new int[LATE];
        final boolean[] asked = new boolean[LATE];
        double ms = -1, sum;
        int counted;
    }

    private final Map<String, Part> parts = new LinkedHashMap<>();
    private int frame;
    private boolean open;

    /** The part that begins here; whatever was being timed ends. */
    void begin(String name) {
        end();
        Part p = parts.computeIfAbsent(name, k -> {
            Part a = new Part();
            glGenQueries(a.query);
            return a;
        });
        int i = frame % LATE;
        if (p.asked[i] && glGetQueryObjecti(p.query[i], GL_QUERY_RESULT_AVAILABLE) != 0) {
            double ms = glGetQueryObjecti64(p.query[i], GL_QUERY_RESULT) / 1e6;
            p.ms = p.ms < 0 ? ms : p.ms * 0.9 + ms * 0.1;
            p.sum += ms;
            p.counted++;
        }
        glBeginQuery(GL_TIME_ELAPSED, p.query[i]);
        p.asked[i] = true;
        open = true;
    }

    void end() {
        if (open) glEndQuery(GL_TIME_ELAPSED);
        open = false;
    }

    void next() {
        end();
        frame++;
    }

    /** Each part and its milliseconds, evened out over the last frames, in the order they are drawn. */
    List<Map.Entry<String, Double>> read() {
        List<Map.Entry<String, Double>> out = new ArrayList<>();
        parts.forEach((k, p) -> {
            if (p.ms >= 0) out.add(Map.entry(k, p.ms));
        });
        return out;
    }

    /** Forget what has been counted for {@link #means}. */
    void restart() {
        for (Part p : parts.values()) {
            p.sum = 0;
            p.counted = 0;
        }
    }

    /** Each part and the mean of its milliseconds since {@link #restart}. */
    List<Map.Entry<String, Double>> means() {
        List<Map.Entry<String, Double>> out = new ArrayList<>();
        parts.forEach((k, p) -> {
            if (p.counted > 0) out.add(Map.entry(k, p.sum / p.counted));
        });
        return out;
    }

    @Override
    public void close() {
        end();
        for (Part p : parts.values()) glDeleteQueries(p.query);
        parts.clear();
    }
}
