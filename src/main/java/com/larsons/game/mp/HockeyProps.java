package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.hockey.Rink;
import com.larsons.game.hockey.Table;
import com.larsons.game.tokens.Match;
import com.larsons.game.net.Session;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What moves on the air hockey tables, drawn where {@link HockeyView} has it this frame, from {@code
 * poker_props.glb} (3D-Modeling's {@code casino_props.py}): the puck ({@code hockey_puck}), each end's mallet
 * ({@code hockey_mallet}, in its end's colour: red for end 0, blue for end 1) and the score on the board hung
 * over the table - each digit lit in its end's colour from seven segments ({@code hockey_segment}), as an
 * arcade's board has them, on each of its four faces (each face with the score nearer it on its left, the
 * ends' faces with that end's own).
 */
final class HockeyProps {

    /** Each end's colour: red, blue (the mallets, the score, the panel's names). */
    static final float[][] COLOUR = {{1.0f, 0.18f, 0.24f}, {0.15f, 0.5f, 1.0f}};
    /** A segment not lit: the board's dark glass. */
    private static final float[] DARK = {0.012f, 0.011f, 0.014f};
    /**
     * The score board over each table (3D-Modeling's arcade_room.py air_hockey, HOCKEY_BOARD_*): its middle this
     * high, each face this far out from it; on a face each digit this far to either side of its middle, this tall
     * and this wide; the segment as modelled, this long (along its x).
     */
    static final double BOARD_Y = 2.55, BOARD_FACE = 0.33, DIGIT_X = 0.15, DIGIT_H = 0.2, DIGIT_W = 0.11;
    static final double SEGMENT = 0.1;
    /** Which of a digit's seven segments are lit for 0 to 9: a (top), b, c (right, top to foot), d, e, f, g (middle). */
    private static final int[] DIGITS = {0b0111111, 0b0000110, 0b1011011, 0b1001111, 0b1100110, 0b1101101,
            0b1111101, 0b0000111, 0b1111111, 0b1101111};
    /** Each segment's middle (across, up: in digit widths and heights from the digit's middle) and whether it stands up. */
    private static final double[][] SEGMENTS = {{0, 0.5, 0}, {0.5, 0.25, 1}, {0.5, -0.25, 1}, {0, -0.5, 0},
            {-0.5, -0.25, 1}, {-0.5, 0.25, 1}, {0, 0, 0}};
    /** The puck's height above the surface it glides on (on its air), and how far down into a goal it drops. */
    private static final double LIFT = 0.0015, DROP = 0.045;

    private final Map<String, Predicate<Model.Part>> parts = new HashMap<>();
    private final float[] m = new float[16];
    private final float[][] lit = new float[2][];
    private final Function<String, float[]>[] endTint;
    private float[] segmentTint;
    private final Function<String, float[]> segment = name -> segmentTint;

    @SuppressWarnings("unchecked")
    HockeyProps() {
        endTint = new Function[2];
        for (int e = 0; e < 2; e++) {
            float[] c = COLOUR[e];
            endTint[e] = name -> c;
        }
    }

    /** Draw every table's puck, mallets and score into {@code r}, as {@code view} has them, seen from {@code stage}. */
    void draw(Renderer r, Model props, HockeyView view, Session s, Stage stage, double time) {
        if (props == null || view == null) return;
        for (HockeyView.Shown sh : view.all()) {
            Table t = sh.table;
            // (where it is seen from: through the doorway too)
            double[] seen = stage.seen(t.x(), t.y(), t.z());
            if (seen == null || !stage.camera.sees(seen[0], seen[1] + 0.9, seen[2], 2.2)) continue;
            stage.place(t.x(), t.y(), t.z(), 2.5, () -> table(r, props, sh, s, time));
        }
    }

    private void table(Renderer r, Model props, HockeyView.Shown sh, Session s, double time) {
        Table t = sh.table;
        double y = t.y();
        for (int e = 0; e < 2; e++) {
            at(m, t.worldX(sh.mu[e], sh.mv[e]), y, t.worldZ(sh.mu[e], sh.mv[e]), 1);
            r.draw(props, m, null, part("hockey_mallet"), endTint[e], 1);
        }
        if (sh.puck) {
            double drop = sh.sink * DROP;
            at(m, t.worldX(sh.pu, sh.pv), y + LIFT - drop, t.worldZ(sh.pu, sh.pv), 1);
            r.draw(props, m, null, part("hockey_puck"), null, 1);
        }
        board(r, props, sh, s, time);
    }

    /** The score on each face of the board over the table: lit in a game and its results, dark before one. */
    private void board(Renderer r, Model props, HockeyView.Shown sh, Session s, double time) {
        Rink host = sh.host;
        if (host == null) return;
        Table t = sh.table;
        Session.Cabinet c = s == null ? null : s.cabinet(t.id());
        int phase = c == null ? Match.Phase.GATHERING.ordinal() : c.state().phase();
        boolean on = host.scoring() || phase == Match.Phase.PLAYING.ordinal() || phase == Match.Phase.RESULTS.ordinal();
        for (int e = 0; e < 2; e++) {
            // (the end that just scored blinks)
            boolean blink = sh.sinceGoal < 1.6 && sh.goalBy == e && ((int) (time * 6)) % 2 == 0;
            lit[e] = on && !blink ? COLOUR[e] : on ? dim(COLOUR[e], 0.25f) : dim(COLOUR[e], 0.12f);
        }
        double cx = t.x(), cz = t.z();
        // the four faces: along the table (toward each end) and across it (toward each long side)
        double[][] faces = {{t.ax(), t.az()}, {-t.ax(), -t.az()}, {-t.az(), t.ax()}, {t.az(), -t.ax()}};
        for (int f = 0; f < 4; f++) {
            double nx = faces[f][0], nz = faces[f][1];
            double rx = nz, rz = -nx;           // the right of someone in front of the face
            double fx = cx + nx * (BOARD_FACE + 0.003), fz = cz + nz * (BOARD_FACE + 0.003);
            for (int side = -1; side <= 1; side += 2) {
                double dx = fx + rx * side * DIGIT_X, dz = fz + rz * side * DIGIT_X;
                int end;
                if (f < 2) {
                    // a face toward an end: that end's score on the left as its player sees it
                    int toward = f == 0 ? 1 : 0;
                    end = side < 0 ? toward : 1 - toward;
                } else {
                    end = t.nearer(dx, dz);
                }
                int score = Math.max(0, Math.min(9, host.score(end)));
                if (!on) score = 0;
                digit(r, props, dx, BOARD_Y, dz, rx, rz, nx, nz, score, lit[end]);
            }
        }
    }

    /** Digit {@code n} at (x, y, z) on a face whose right is (rx, rz) and whose front is (nx, nz), lit in {@code c}. */
    private void digit(Renderer r, Model props, double x, double y, double z, double rx, double rz, double nx,
                       double nz, int n, float[] c) {
        int on = DIGITS[n];
        for (int i = 0; i < 7; i++) {
            double[] sg = SEGMENTS[i];
            double sx = x + rx * sg[0] * DIGIT_W, sy = y + sg[1] * DIGIT_H, sz = z + rz * sg[0] * DIGIT_W;
            boolean up = sg[2] > 0;
            double len = (up ? DIGIT_H / 2 : DIGIT_W) - 0.018;
            float k = (float) (len / SEGMENT);
            if (up) {
                // its length up the face, its thickness across
                m[0] = 0;
                m[1] = k;
                m[2] = 0;
                m[4] = (float) -rx;
                m[5] = 0;
                m[6] = (float) -rz;
            } else {
                m[0] = (float) rx * k;
                m[1] = 0;
                m[2] = (float) rz * k;
                m[4] = 0;
                m[5] = 1;
                m[6] = 0;
            }
            m[3] = m[7] = m[11] = 0;
            m[8] = (float) nx;
            m[9] = 0;
            m[10] = (float) nz;
            m[12] = (float) sx;
            m[13] = (float) sy;
            m[14] = (float) sz;
            m[15] = 1;
            segmentTint = (on & (1 << i)) != 0 ? c : DARK;
            r.draw(props, m, null, part("hockey_segment"), segment, 1);
        }
    }

    private static float[] dim(float[] c, float k) {
        return new float[]{c[0] * k, c[1] * k, c[2] * k};
    }

    /** A matrix standing something upright at (x, y, z), {@code s} times its size. */
    static void at(float[] m, double x, double y, double z, double s) {
        java.util.Arrays.fill(m, 0);
        m[0] = m[5] = m[10] = (float) s;
        m[12] = (float) x;
        m[13] = (float) y;
        m[14] = (float) z;
        m[15] = 1;
    }

    private Predicate<Model.Part> part(String name) {
        return parts.computeIfAbsent(name, n -> p -> n.equals(p.name));
    }
}
