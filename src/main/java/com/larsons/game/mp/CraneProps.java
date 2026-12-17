package com.larsons.game.mp;

import com.larsons.game.crane.Crane;
import com.larsons.game.crane.Machine;
import com.larsons.game.crane.Plush;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What moves in the claw machines, drawn where {@link CraneView} has it this frame, from {@code poker_props.glb}
 * (3D-Modeling's {@code casino_props.py}, from its {@code claw_machine.py}): the bridge across the machine's top
 * ({@code crane_bridge}) and the carriage on it ({@code crane_carriage}) over the claw, the cable down to the hub
 * ({@code crane_cable}, {@code crane_hub}), the three fingers ({@code crane_prong}), opening and closing; the claw's
 * shadow on what lies under it while it is aimed ({@code crane_shadow}); every plush in the pit, in the claw, down
 * the chute and in the prize door ({@code plush_<kind>}); and on the desk the joystick, tipping as the claw goes
 * ({@code crane_stick}), and the drop button, lit while there is a claw to drop ({@code crane_button}); and the
 * seconds left to aim, on the marquee over the glass ({@code hockey_segment}, lit red).
 *
 * <p>Each is placed in its machine's own measure ({@link Machine}: u to the player's right, w into the machine, y
 * up from the pit's floor), the models made with x along u, y up and z toward the player.
 */
final class CraneProps {

    /** Over the pit's floor: the middle of the bridge across the machine's top, the carriage's foot (the cable's top). */
    static final double BRIDGE_Y = 0.965, CARRIAGE_Y = 0.94;
    /** How tall the claw's hub is (the cable meets its top). */
    static final double HUB_H = 0.1;
    /**
     * The seconds left to aim on the marquee's front: the digits' middle this high over the pit's floor, the face
     * this far toward the player from the pit's middle, each digit this far either side of the middle, this tall
     * and this wide.
     */
    static final double TIMER_Y = 1.1, TIMER_W = -0.507, TIMER_X = 0.036, DIGIT_H = 0.08, DIGIT_W = 0.045;
    /** The timer's lit segments, and those not lit; the drop button lit, and not. */
    private static final float[] LED = {1.0f, 0.2f, 0.08f}, DARK = {0.025f, 0.012f, 0.012f};
    private static final float[] BUTTON_LIT = {1.0f, 0.16f, 0.1f}, BUTTON_DIM = {0.32f, 0.05f, 0.04f};

    private final Map<String, Predicate<Model.Part>> parts = new HashMap<>();
    private final float[] m = new float[16];
    private final double[] r = new double[9], t1 = new double[9], t2 = new double[9], t3 = new double[9];
    private float[] tint;
    private final Function<String, float[]> tinted = name -> tint;

    /** Draw every machine's moving parts and plush into {@code r}, as {@code view} has them, seen from {@code stage}. */
    void draw(Renderer rd, Model props, CraneView view, Stage stage, double time) {
        if (props == null || view == null) return;
        for (CraneView.Shown sh : view.all()) {
            Machine mc = sh.machine;
            double[] seen = stage.seen(mc.x(), mc.y(), mc.z());
            if (seen == null || !stage.camera.sees(seen[0], seen[1] + 0.3, seen[2], 1.6)) continue;
            stage.place(mc.x(), mc.y(), mc.z(), 1.3, () -> machine(rd, props, sh, time));
        }
    }

    private void machine(Renderer rd, Model props, CraneView.Shown sh, double time) {
        Machine mc = sh.machine;
        Crane.Phase phase = sh.seen.phase();
        // the gantry: the bridge across at the claw's w, the carriage on it over the claw, the cable down to the hub
        put(mc, 0, BRIDGE_Y, sh.cw, identity(r), 1, 1, 1);
        rd.draw(props, m, null, part("crane_bridge"), null, 1);
        put(mc, sh.cu, CARRIAGE_Y, sh.cw, identity(r), 1, 1, 1);
        rd.draw(props, m, null, part("crane_carriage"), null, 1);
        double cable = CARRIAGE_Y - (sh.cy + HUB_H);
        if (cable > 0.002) {
            put(mc, sh.cu, CARRIAGE_Y, sh.cw, identity(r), 1, cable, 1);
            rd.draw(props, m, null, part("crane_cable"), null, 1);
        }
        put(mc, sh.cu, sh.cy, sh.cw, identity(r), 1, 1, 1);
        rd.draw(props, m, null, part("crane_hub"), null, 1);
        // the fingers, each turned out from straight down by how open the claw is (no further than the glass)
        double a = Crane.CLOSED + (Crane.OPEN - Crane.CLOSED) * Math.max(0, Math.min(1, sh.open));
        for (double th : Crane.FINGERS) {
            double pu = sh.cu + Crane.PIVOT_R * Math.cos(th), pw = sh.cw + Crane.PIVOT_R * Math.sin(th);
            mul(rotY(th, t1), rotZ(widest(sh.cu, sh.cw, th, a), t2), r);
            put(mc, pu, sh.cy, pw, r, 1, 1, 1);
            rd.draw(props, m, null, part("crane_prong"), null, 1);
        }
        // its shadow on what lies under it while it is aimed and on its way down (none over the chute's hole)
        if (phase == Crane.Phase.AIM || phase == Crane.Phase.OPEN || phase == Crane.Phase.DROP) {
            double under = sh.seen.surfaceAt(sh.cu, sh.cw);
            if (under >= 0) {
                double k = 1 + 0.5 * Math.max(0, sh.cy - under) / Crane.TOP;
                put(mc, sh.cu, under + 0.004, sh.cw, identity(r), k, 1, k);
                rd.draw(props, m, null, part("crane_shadow"), null, 1);
            }
        }
        // the plush
        for (int i = 0; i < Crane.SLOTS; i++) {
            Plush.Kind kind = sh.kind[i];
            if (kind == null) continue;
            double[] p = sh.at[i];
            // (round the upright, then tipped forward, then over to its side)
            mul(rotY(p[3], t1), rotX(p[4], t2), t3);
            mul(t3, rotZ(p[5], t1), r);
            put(mc, p[0], p[1], p[2], r, 1, 1, 1);
            rd.draw(props, m, null, part(kind.model()), null, 1);
        }
        // the joystick, tipped the claw's way, and the drop button
        double[] tilt = CraneView.tilt(sh);
        mul(rotZ(-tilt[0], t1), rotX(-tilt[1], t2), r);
        put(mc, CraneView.STICK_U, CraneView.DESK_Y, CraneView.STICK_W, r, 1, 1, 1);
        rd.draw(props, m, null, part("crane_stick"), null, 1);
        boolean aiming = phase == Crane.Phase.AIM;
        boolean hurry = aiming && sh.seen.secondsLeft() < 5 && ((int) (time * 6)) % 2 == 0;
        tint = aiming && !hurry ? BUTTON_LIT : BUTTON_DIM;
        put(mc, CraneView.BUTTON_U, CraneView.DESK_Y - 0.006 * CraneView.pressed(sh), CraneView.BUTTON_W, identity(r),
                1, 1, 1);
        rd.draw(props, m, null, part("crane_button"), tinted, 1);
        timer(rd, props, sh, aiming);
    }

    /** How near the glass a finger's tip comes at most. */
    private static final double GLASS_GAP = 0.012;

    /**
     * How far out the finger at {@code th} round a claw at (cu, cw) is turned, wanting {@code a}: as far, or as far
     * as it goes with its tip inside the glass (a claw dropped by the glass opens against it).
     */
    static double widest(double cu, double cw, double th, double a) {
        double cos = Math.cos(th), sin = Math.sin(th), room = Double.MAX_VALUE;
        if (Math.abs(cos) > 1e-6) room = Math.min(room, (Crane.PIT_U - Math.signum(cos) * cu - GLASS_GAP) / Math.abs(cos));
        if (Math.abs(sin) > 1e-6) room = Math.min(room, (Crane.PIT_W - Math.signum(sin) * cw - GLASS_GAP) / Math.abs(sin));
        double most = (room - Crane.PIVOT_R) / Crane.FINGER;
        if (most >= Math.sin(a)) return a;
        return Math.max(Crane.CLOSED, Math.asin(Math.max(-1, Math.min(1, most))));
    }

    /** The seconds left to aim, in two red digits on the marquee: lit while the claw is aimed, dashes else. */
    private void timer(Renderer rd, Model props, CraneView.Shown sh, boolean aiming) {
        int left = (int) Math.ceil(sh.seen.secondsLeft());
        for (int d = 0; d < 2; d++) {
            int n = !aiming ? -1 : d == 0 ? Math.min(9, left / 10) : left % 10;
            double u = d == 0 ? -TIMER_X : TIMER_X;
            digit(rd, props, sh.machine, u, n, aiming);
        }
    }

    /** Digit {@code n} (-1: a dash) at u on the marquee's face, lit or dark. */
    private void digit(Renderer rd, Model props, Machine mc, double u, int n, boolean lit) {
        int on = n < 0 ? 0b1000000 : HockeyProps.DIGITS[n];
        for (int i = 0; i < 7; i++) {
            double[] sg = HockeyProps.SEGMENTS[i];
            boolean up = sg[2] > 0;
            double len = (up ? DIGIT_H / 2 : DIGIT_W) - 0.012;
            double k = len / HockeyProps.SEGMENT;
            // (the segment's length along u, or up; its face toward the player)
            if (up) mul(rotZ(Math.PI / 2, t1), identity(t2), r);
            else identity(r);
            put(mc, u + sg[0] * DIGIT_W, TIMER_Y + sg[1] * DIGIT_H, TIMER_W, r, k, 0.7, 1);
            tint = (on & (1 << i)) != 0 ? (lit ? LED : dim(LED, 0.3f)) : DARK;
            rd.draw(props, m, null, part("hockey_segment"), tinted, 1);
        }
    }

    // ------------------------------------------------------------------ placing in a machine

    /**
     * The matrix ({@link #m}) placing a model at (u, y, w) in machine {@code mc}, turned by {@code rot} (row-major,
     * in the model's own x, y, z: x along u, z toward the player) and scaled by (sx, sy, sz) along its own axes.
     */
    private void put(Machine mc, double u, double y, double w, double[] rot, double sx, double sy, double sz) {
        double fx = mc.fx(), fz = mc.fz();
        // the model's axes in the room: x along u, y up, z toward the player (-w)
        double[][] basis = {{-fz, 0, fx}, {0, 1, 0}, {-fx, 0, -fz}};
        double[] s = {sx, sy, sz};
        for (int j = 0; j < 3; j++) {
            double vx = rot[j], vy = rot[3 + j], vz = rot[6 + j];
            for (int c = 0; c < 3; c++) {
                m[j * 4 + c] = (float) ((vx * basis[0][c] + vy * basis[1][c] + vz * basis[2][c]) * s[j]);
            }
            m[j * 4 + 3] = 0;
        }
        m[12] = (float) mc.worldX(u, w);
        m[13] = (float) mc.worldY(y);
        m[14] = (float) mc.worldZ(u, w);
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

    private static float[] dim(float[] c, float k) {
        return new float[]{c[0] * k, c[1] * k, c[2] * k};
    }

    private Predicate<Model.Part> part(String name) {
        return parts.computeIfAbsent(name, n -> p -> n.equals(p.name));
    }
}
