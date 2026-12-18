package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.pinball.PinballTable;
import com.larsons.game.pinball.Playfield;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import static com.larsons.game.pinball.Playfield.*;

/**
 * What moves and lights up on the pinball tables, drawn where {@link PinballView} has it this frame, from {@code
 * poker_props.glb} (3D-Modeling's {@code casino_props.py}, from its {@code pinball_props.py}): the balls ({@code
 * pinball_ball}), the flippers ({@code pinball_flipper}, swung about their pivots), the plunger drawn back ({@code
 * pinball_plunger}), the pop bumpers' caps, flashing as they are hit ({@code pinball_bumper_cap}), the drop targets
 * standing or knocked down and the standups ({@code pinball_target}, {@code pinball_standup}), the inserts lit in
 * the playfield ({@code pinball_insert}, {@code pinball_arrow}), and on the backbox the score and the ball in play
 * ({@code hockey_segment}, lit in the table's colour).
 *
 * <p>Each is placed on its table's playfield ({@link PinballTable}: u to the player's right, w up the playfield, h
 * out of it), the models made with x along u, y out of the playfield and z toward the player, down it; the score
 * on the backbox's upright face, facing the player.
 */
final class PinballProps {

    // ------------------------------------------------------------------ the cabinet (3D-Modeling's arcade_room.py: PINBALL_*)

    /** The cabinet's sides (outside, u) and its middle; its front (w). */
    static final double CAB_LEFT = -0.315, CAB_RIGHT = 0.356, CAB_MID = (CAB_LEFT + CAB_RIGHT) / 2, CAB_FRONT = -0.175;
    /**
     * The flipper buttons in the cabinet's sides: how far out of them, how far up the table (w) and below the
     * playfield (h) their middle is; how far a press pushes one in.
     */
    static final double BUTTON_OUT = 0.012, BUTTON_W = -0.10, BUTTON_H = -0.035, BUTTON_PRESS = 0.006;
    /**
     * The backbox's face: how far along the floor from the mark (toward the table's back); the score's digits
     * there - their middle's height over the mark, how tall and wide each is, how far apart - and the first's u,
     * the ball in play's digit's u.
     */
    static final double HEAD_ALONG = 1.05, SCORE_RISE = 0.31, DIGIT_H = 0.06, DIGIT_W = 0.034, DIGIT_STEP = 0.048,
            SCORE_U0 = CAB_MID - 0.235, BALL_DIGIT_U = CAB_MID + 0.215;
    /** Digits in the score. */
    static final int SCORE_DIGITS = 8;

    // ------------------------------------------------------------------ the inserts (3D-Modeling's arcade_art.py paints round them)

    /** The top lanes' inserts (u, w): lit with their lanes. */
    static final double[][] LANE_LIGHTS = {
            {(LANE_GUIDES[0] + LANE_GUIDES[1]) / 2, 0.885}, {(LANE_GUIDES[1] + LANE_GUIDES[2]) / 2, 0.885},
            {(LANE_GUIDES[2] + LANE_GUIDES[3]) / 2, 0.885}};
    /** The bonus multiplier's (2x to 5x), across the middle. */
    static final double[][] MULT_LIGHTS = {{-0.069, 0.405}, {-0.023, 0.405}, {0.023, 0.405}, {0.069, 0.405}};
    /** In front of each drop target, and each standup. */
    static final double[][] TARGET_LIGHTS = {
            {TARGET_U + 0.026, (TARGETS[0][0] + TARGETS[0][1]) / 2}, {TARGET_U + 0.026, (TARGETS[1][0] + TARGETS[1][1]) / 2},
            {TARGET_U + 0.026, (TARGETS[2][0] + TARGETS[2][1]) / 2}};
    static final double[][] STANDUP_LIGHTS = {
            {STANDUP_U - 0.026, (STANDUPS[0][0] + STANDUPS[0][1]) / 2},
            {STANDUP_U - 0.026, (STANDUPS[1][0] + STANDUPS[1][1]) / 2}};
    /** The saucer's: the lock (an arrow toward it), the jackpot, the extra ball. */
    static final double[] LOCK_LIGHT = {SAUCER_U - 0.032, SAUCER_W - 0.052}, JACKPOT_LIGHT = {SAUCER_U - 0.085, SAUCER_W - 0.105},
            EXTRA_LIGHT = {SAUCER_U + 0.012, SAUCER_W - 0.075};
    /** Between the flippers: shoot again (lit with an extra ball; blinking while the ball save is on). */
    static final double[] AGAIN_LIGHT = {0.0, 0.052};
    /** The in- and outlanes' (left to right). */
    static final double[][] LOW_LIGHTS = {{(LEFT + GUIDE_U) / 2, 0.232}, {(GUIDE_U + SLING_BU) / 2, 0.232},
            {-(GUIDE_U + SLING_BU) / 2, 0.232}, {-(LEFT + GUIDE_U) / 2, 0.232}};

    /** A drop target's size (the game's {@code Pinball} knocks it down): how tall it stands. */
    static final double TARGET_H = 0.03;

    private final Map<String, Predicate<Model.Part>> parts = new HashMap<>();
    private final float[] m = new float[16];
    private final double[] r = new double[9], t1 = new double[9], t2 = new double[9];
    private float[] tint;
    private final Function<String, float[]> tinted = name -> tint;
    /** The slope's turn (the playfield's frame in the upright one). */
    private static final double[] TILT = rotX(SLOPE, new double[9]);

    /** Draw every table's moving parts and lights into {@code rd}, as {@code view} has them, seen from {@code stage}. */
    void draw(Renderer rd, Model props, PinballView view, Stage stage, double time) {
        if (props == null || view == null) return;
        for (PinballView.Shown sh : view.all()) {
            PinballTable t = sh.table;
            double cx = t.worldX(CAB_MID, 0.45, 0), cy = t.worldY(0.45, 0.2), cz = t.worldZ(CAB_MID, 0.45, 0);
            double[] seen = stage.seen(cx, cy, cz);
            if (seen == null || !stage.camera.sees(seen[0], seen[1], seen[2], 1.2)) continue;
            double d = Math.hypot(seen[0] - stage.camera.x, seen[2] - stage.camera.z);
            stage.place(cx, cy, cz, 1.2, () -> table(rd, props, sh, time, d));
        }
    }

    private void table(Renderer rd, Model props, PinballView.Shown sh, double time, double far) {
        Pinball p = sh.seen;
        Theme th = Theme.of(sh.table.theme());
        boolean alive = p.phase() == Pinball.Phase.PLAY && !p.tilted();
        boolean blink = ((int) (time * 4)) % 2 == 0, fast = ((int) (time * 8)) % 2 == 0;
        // the balls
        for (int i = 0; i < 2; i++) {
            if (!sh.on[i]) continue;
            double h = sh.held[i] ? BALL * 0.45 : BALL;
            put(sh.table, sh.bu[i], sh.bw[i], h, TILT, 1, 1, 1);
            rd.draw(props, m, null, part("pinball_ball"), null, 1);
        }
        // the flippers, about their pivots
        tint = th.rubber;
        for (int f = 0; f < 2; f++) {
            double a = sh.flip[f];
            double turn = f == 0 ? a : Math.PI - a;
            mul(TILT, rotY(turn, t1), r);
            put(sh.table, FLIPPER_U * side(f), FLIPPER_W, 0, r, 1, 1, 1);
            rd.draw(props, m, null, part("pinball_flipper"), tinted, 1);
        }
        // the plunger, drawn back
        tint = th.main;
        put(sh.table, SHOOTER_U, PLUNGER_TIP - PULL_DIST * sh.pull, BALL, TILT, 1, 1, 1);
        rd.draw(props, m, null, part("pinball_plunger"), tinted, 1);
        if (far > 7) {
            score(rd, props, sh, th, time);
            return;
        }
        // the pop bumpers' caps: lit while just hit
        for (int i = 0; i < BUMPERS.length; i++) {
            boolean hit = p.lit(2 + i) > 0 || sh.since[Pinball.EV_BUMPER + i] < 0.12;
            tint = hit ? th.flash : th.cap;
            put(sh.table, BUMPERS[i][0], BUMPERS[i][1], 0, TILT, 1, 1, 1);
            rd.draw(props, m, null, part("pinball_bumper_cap"), tinted, 1);
        }
        // the drop targets: standing, or down (sinking out of sight just after a hit)
        for (int i = 0; i < 3; i++) {
            boolean down = (p.targets() & (1 << i)) != 0;
            double sink = down ? Math.min(1, sh.since[Pinball.EV_TARGET + i] / 0.08) : 0;
            if (down && sink >= 1) continue;
            tint = th.target;
            put(sh.table, TARGET_U, (TARGETS[i][0] + TARGETS[i][1]) / 2, -TARGET_H * sink, TILT, 1, 1, 1);
            rd.draw(props, m, null, part("pinball_target"), tinted, 1);
        }
        // the standups, facing the middle from the right: lit once hit
        for (int i = 0; i < 2; i++) {
            boolean on = (p.standups() & (1 << i)) != 0 || sh.since[Pinball.EV_STANDUP + i] < 0.15;
            tint = on ? th.flash : th.target;
            mul(TILT, rotY(Math.PI, t1), r);
            put(sh.table, STANDUP_U, (STANDUPS[i][0] + STANDUPS[i][1]) / 2, 0, r, 1, 1, 1);
            rd.draw(props, m, null, part("pinball_standup"), tinted, 1);
        }
        // the inserts
        int lanes = p.lanes(), skill = p.skillLane();
        for (int i = 0; i < 3; i++) {
            boolean on = (lanes & (1 << i)) != 0 || skill == i && fast || sh.since[Pinball.EV_LANE + i] < 0.3;
            insert(rd, props, sh, th, LANE_LIGHTS[i], on, "pinball_insert", 0, 1);
        }
        for (int i = 0; i < 4; i++) {
            boolean on = p.multiplier() >= i + 2 || i == 0 && sh.since[Pinball.EV_MULTIPLIER] < 1.5 && fast;
            insert(rd, props, sh, th, MULT_LIGHTS[i], on, "pinball_insert", 0, 1);
        }
        for (int i = 0; i < 3; i++) {
            insert(rd, props, sh, th, TARGET_LIGHTS[i], (p.targets() & (1 << i)) != 0, "pinball_insert", 0, 0.8);
        }
        for (int i = 0; i < 2; i++) {
            insert(rd, props, sh, th, STANDUP_LIGHTS[i], (p.standups() & (1 << i)) != 0, "pinball_insert", 0, 0.8);
        }
        // (the lock's arrow points up the table at the saucer)
        boolean lock = p.locked() || p.lockLit() && blink;
        insert(rd, props, sh, th, LOCK_LIGHT, lock, "pinball_arrow", Math.atan2(0.052, 0.032) - Math.PI / 2, 1);
        insert(rd, props, sh, th, JACKPOT_LIGHT, p.multiball() && fast || sh.since[Pinball.EV_JACKPOT] < 1.2 && blink,
                "pinball_insert", 0, 1.5);
        insert(rd, props, sh, th, EXTRA_LIGHT, p.extraLit() && blink, "pinball_insert", 0, 0.9);
        boolean again = alive && (p.extraBalls() > 0 || p.saveLeft() > 0 && (p.saveLeft() > 2 ? blink : fast));
        insert(rd, props, sh, th, AGAIN_LIGHT, again, "pinball_insert", 0, 1.1);
        for (int i = 0; i < 4; i++) {
            int ev = i == 0 ? Pinball.EV_OUTLANE : i == 1 ? Pinball.EV_INLANE : i == 2 ? Pinball.EV_INLANE + 1
                    : Pinball.EV_OUTLANE + 1;
            insert(rd, props, sh, th, LOW_LIGHTS[i], sh.since[ev] < 0.4, "pinball_arrow", 0, 0.8);
        }
        score(rd, props, sh, th, time);
    }

    /** An insert at (u, w): lit in the table's colour, or dim; turned {@code turn} (an arrow), scaled {@code k}. */
    private void insert(Renderer rd, Model props, PinballView.Shown sh, Theme th, double[] at, boolean on, String model,
                        double turn, double k) {
        tint = on ? th.lit : th.unlit;
        if (turn != 0) mul(TILT, rotY(turn, t1), r);
        put(sh.table, at[0], at[1], 0.0006, turn != 0 ? r : TILT, k, 1, k);
        rd.draw(props, m, null, part(model), tinted, 1);
    }

    // ------------------------------------------------------------------ the backbox

    /**
     * The score on the backbox, in lit segments: the game's score (or, between games, the last game's and the
     * best, in turn), and the ball in play.
     */
    private void score(Renderer rd, Model props, PinballView.Shown sh, Theme th, double time) {
        Pinball p = sh.seen;
        long shown;
        boolean idle = p.phase() == Pinball.Phase.IDLE || p.phase() == Pinball.Phase.OVER;
        if (!idle) {
            shown = p.score();
        } else {
            shown = p.lastScore();
        }
        String digits = shown <= 0 && idle ? "" : Long.toString(Math.max(0, shown));
        if (digits.length() > SCORE_DIGITS) digits = digits.substring(digits.length() - SCORE_DIGITS);
        boolean dim = idle && ((int) (time * 1.5)) % 2 == 1;
        for (int i = 0; i < SCORE_DIGITS; i++) {
            int k = i - (SCORE_DIGITS - digits.length());
            if (k < 0) continue;
            digit(rd, props, sh.table, SCORE_U0 + i * DIGIT_STEP, digits.charAt(k) - '0', dim ? th.unlit : th.score);
        }
        if (!idle) digit(rd, props, sh.table, BALL_DIGIT_U, Math.min(9, p.ball()), th.lit);
    }

    /** Digit {@code n} on the backbox's face at u: its lit segments in {@code colour}. */
    private void digit(Renderer rd, Model props, PinballTable t, double u, int n, float[] colour) {
        if (n < 0 || n > 9) return;
        int on = HockeyProps.DIGITS[n];
        tint = colour;
        for (int i = 0; i < 7; i++) {
            if ((on & (1 << i)) == 0) continue;
            double[] sg = HockeyProps.SEGMENTS[i];
            boolean up = sg[2] > 0;
            double len = (up ? DIGIT_H / 2 : DIGIT_W) - 0.008;
            double k = len / HockeyProps.SEGMENT;
            if (up) rotZ(Math.PI / 2, r);
            else identity(r);
            upright(t, u + sg[0] * DIGIT_W, HEAD_ALONG - 0.003, SCORE_RISE + sg[1] * DIGIT_H, r, k, 0.55, 1);
            rd.draw(props, m, null, part("hockey_segment"), tinted, 1);
        }
    }

    // ------------------------------------------------------------------ the colours

    /** A table's colours: its rubbers, the plunger's knob, the bumper caps (and flashing), targets, inserts, the score. */
    private record Theme(float[] main, float[] rubber, float[] cap, float[] flash, float[] target, float[] lit,
                         float[] unlit, float[] score) {
        private static final Map<Playfield.Theme, Theme> ALL = new HashMap<>();

        static Theme of(Playfield.Theme t) {
            return ALL.computeIfAbsent(t, k -> new Theme(k.main, scale(k.second, 0.9f), scale(k.second, 0.55f),
                    new float[]{1.6f, 1.6f, 1.5f}, scale(k.main, 0.9f), scale(k.main, 1.4f), scale(k.main, 0.09f),
                    scale(k.main, 1.2f)));
        }
    }

    private static float[] scale(float[] c, float k) {
        return new float[]{c[0] * k, c[1] * k, c[2] * k};
    }

    // ------------------------------------------------------------------ placing on a table

    /**
     * The matrix ({@link #m}) placing a model at (u, w, h) on table {@code t}'s playfield, turned by {@code rot}
     * (row-major, in the upright frame: x along u, y up, z toward the player) and scaled by (sx, sy, sz) along its
     * own axes.
     */
    private void put(PinballTable t, double u, double w, double h, double[] rot, double sx, double sy, double sz) {
        place(t, t.worldX(u, w, h), t.worldY(w, h), t.worldZ(u, w, h), rot, sx, sy, sz);
    }

    /** The same at u on the upright plane {@code along} from the mark, {@code rise} over it (the backbox). */
    private void upright(PinballTable t, double u, double along, double rise, double[] rot, double sx, double sy,
                         double sz) {
        double x = t.x() - t.fz() * u + t.fx() * along, z = t.z() + t.fx() * u + t.fz() * along;
        place(t, x, t.y() + rise, z, rot, sx, sy, sz);
    }

    private void place(PinballTable t, double x, double y, double z, double[] rot, double sx, double sy, double sz) {
        double fx = t.fx(), fz = t.fz();
        // the model's axes in the room: x along u, y up, z toward the player (back down the table)
        double[][] basis = {{-fz, 0, fx}, {0, 1, 0}, {-fx, 0, -fz}};
        double[] s = {sx, sy, sz};
        for (int j = 0; j < 3; j++) {
            double vx = rot[j], vy = rot[3 + j], vz = rot[6 + j];
            for (int c = 0; c < 3; c++) {
                m[j * 4 + c] = (float) ((vx * basis[0][c] + vy * basis[1][c] + vz * basis[2][c]) * s[j]);
            }
            m[j * 4 + 3] = 0;
        }
        m[12] = (float) x;
        m[13] = (float) y;
        m[14] = (float) z;
        m[15] = 1;
    }

    private static double[] identity(double[] o) {
        java.util.Arrays.fill(o, 0);
        o[0] = o[4] = o[8] = 1;
        return o;
    }

    private static double[] rotX(double a, double[] o) {
        double c = Math.cos(a), s = Math.sin(a);
        o[0] = 1; o[1] = 0; o[2] = 0;
        o[3] = 0; o[4] = c; o[5] = -s;
        o[6] = 0; o[7] = s; o[8] = c;
        return o;
    }

    private static double[] rotY(double a, double[] o) {
        double c = Math.cos(a), s = Math.sin(a);
        o[0] = c; o[1] = 0; o[2] = s;
        o[3] = 0; o[4] = 1; o[5] = 0;
        o[6] = -s; o[7] = 0; o[8] = c;
        return o;
    }

    private static double[] rotZ(double a, double[] o) {
        double c = Math.cos(a), s = Math.sin(a);
        o[0] = c; o[1] = -s; o[2] = 0;
        o[3] = s; o[4] = c; o[5] = 0;
        o[6] = 0; o[7] = 0; o[8] = 1;
        return o;
    }

    /** {@code a} times {@code b} into {@code o} (3 x 3, row-major; o may be neither). */
    private static void mul(double[] a, double[] b, double[] o) {
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
            }
        }
    }

    private Predicate<Model.Part> part(String name) {
        return parts.computeIfAbsent(name, n -> p -> n.equals(p.name));
    }
}
