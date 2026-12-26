package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Monster;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * The mummy as one sees it (3D-Modeling, {@code looter_shooter/mummy.py}): upright, stiff in the knees, both its arms held out before it, the ends of its wrappings swinging from them. It
 * lifts both fists over its head, slowly, and brings them down together. Some still wear half of the gilded face they were buried with.
 */
final class Mummy extends Walker {

    static final class Kin extends Walker.Kin {
        final Clip flown;

        Kin(Model model) {
            super(model, 0.8, (kin, world) -> new Mummy((Kin) kin, world), new String[][]{{"walk a", "jog a", "run a"}, {"walk b", "jog b", "run b"}}, SPEEDS);
            flown = clip("flown");
        }
    }

    /** How fast each manner walks, hurries and runs as it was recorded, metres a second. */
    private static final double[][] SPEEDS = {{0.64, 1.29, 1.81}, {0.67, 1.25, 1.77}};
    private static final float[][] LINENS = {{1, 1, 1}, {0.78f, 0.82f, 0.80f}, {1.00f, 0.92f, 0.82f}, {0.66f, 0.62f, 0.58f}, {0.84f, 0.90f, 0.78f}};
    private static final float[] EMBER = {0.30f, 0.95f, 0.46f};
    private static final String[] HANGS = {"end wrist left", "end elbow left", "end arm left", "end wrist right", "end elbow right", "end arm right", "end hip left", "end hip right", "end seat", "end nape"};
    private static final double[] LONG = {0.40, 0.30, 0.34, 0.34, 0.42, 0.28, 0.56, 0.44, 0.62, 0.36};

    /**
     * What its arms do, by ticks: how much of it is that rather than arms held out; where its left hand is, against the middle between its shoulders (to its left, up, ahead); where its right
     * hand is; how far it leans ahead and turns to its left. As long as the arm is, not in metres.
     */
    private static final Course STRIKES = new Course(
            new double[]{0, 0, 0.30, 0, 0.90, -0.30, 0, 0.90, 0, 0},
            new double[]{16, 1, 0.42, 0.62, 0.50, -0.42, 0.62, 0.50, -0.08, 0},
            new double[]{30, 1, 0.28, 0.92, -0.12, -0.28, 0.92, -0.12, -0.26, 0},
            new double[]{38, 1, 0.24, 0.94, -0.18, -0.24, 0.94, -0.18, -0.30, 0},
            new double[]{45, 1, 0.16, -0.30, 0.94, -0.16, -0.30, 0.94, 0.46, 0},
            new double[]{55, 1, 0.16, -0.46, 0.86, -0.16, -0.46, 0.86, 0.50, 0},
            new double[]{80, 0, 0.30, 0, 0.90, -0.30, 0, 0.90, 0, 0});
    private static final Course HURLS = new Course(
            new double[]{0, 0, 0.30, 0, 0.90, -0.30, 0, 0.90, 0, 0},
            new double[]{18, 1, 0.24, 0.10, 0.92, -0.62, 0.20, -0.30, -0.10, -0.50},
            new double[]{33, 1, 0.20, 0.20, 0.92, -0.60, 0.45, -0.52, -0.16, -0.66},
            new double[]{40, 1, 0.45, -0.20, 0.50, -0.22, 0.42, 0.88, 0.26, 0.34},
            new double[]{50, 1, 0.50, -0.40, 0.20, 0.10, -0.40, 0.84, 0.34, 0.46},
            new double[]{74, 0, 0.30, 0, 0.90, -0.30, 0, 0.90, 0, 0});
    private static final int BLOW = 45;

    private final Kin kin;
    private final double[] now = new double[STRIKES.wide()];
    private final double arm;
    private Course does;
    private double swung, out, raised;
    private boolean strikes;
    /** How high it holds each of its arms, against the other's. */
    private final double[] held = new double[2];
    private boolean masked;

    Mummy(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        size = 1.05;
        girth = 1.0;
        figure.reach = 1.8f;
        figure.ember = EMBER;
        arm = limbs.length(limbs.arm[LEFT], limbs.fore[LEFT], limbs.hand[LEFT]);
        String[] firsts = new String[HANGS.length];
        double[] last = new double[HANGS.length], stiff = new double[HANGS.length];
        for (int i = 0; i < HANGS.length; i++) {
            firsts[i] = HANGS[i] + " 1";
            last[i] = LONG[i] * 0.38;
            stiff[i] = 5;
        }
        rags = new Rags(sk, firsts, last, stiff);
        for (int s = 0; s < 2; s++) rags.off(limbs.thigh[s], limbs.shin[s], 0.088).off(limbs.shin[s], limbs.foot[s], 0.072);
        rags.off(limbs.hips, limbs.spine[1], 0.125).off(limbs.spine[1], limbs.neck, 0.130);
        lies = 1.2;
        crumbles = 1.9;
    }

    @Override
    void dresses(Random n) {
        super.dresses(n);
        float[] linen = LINENS[n.nextInt(LINENS.length)];
        int what = n.nextInt(100);
        masked = what < 26;
        boolean ends = what < 88, skirts = n.nextInt(100) < 60 || !ends;
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            float[] tint = switch (p.name) {
                case "Body" -> linen;
                case "Ends" -> ends ? linen : null;
                case "Skirts" -> skirts ? linen : null;
                case "Mask" -> masked ? ONE : null;
                case "Eyes" -> eyes;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 0.98f;
        does = null;
        strikes = false;
        raised = out = 0;
        for (int s = 0; s < 2; s++) held[s] = 0.16 - 0.26 * n.nextDouble();
        // (one in five has one arm that will not go up any more)
        if (n.nextInt(5) == 0) held[n.nextInt(2)] = -0.62;
    }

    @Override
    void begins() {
        Course c = state == Monster.STRIKE ? STRIKES : state == Monster.THROW ? HURLS : null;
        if (c != null) {
            does = c;
            swung = 0;
        } else if (state != Monster.WALK && state != Monster.HURT) {
            does = null;
            eases(0.15);
        }
        if (state == Monster.FLOWN) acts(kin.flown, 0.05, 1);
    }

    @Override
    double paces() {
        return state == Monster.WALK || state == Monster.HURT || does != null ? speed : 0;
    }

    @Override
    void leans(double dt) {
        strikes = false;
        java.util.Arrays.fill(now, 0);
        if (does == null) return;
        double before = swung;
        swung = state == Monster.STRIKE || state == Monster.THROW ? Math.max(swung, ticks) : swung + dt * 60;
        does.at(swung, now);
        strikes = does == STRIKES && before < BLOW && swung >= BLOW;
        if (swung >= does.lasts) does = null;
        double lean = now[7], twist = now[8], c = Math.cos(twist), s = Math.sin(twist);
        if (lean > 0) shifts(0, -0.10 * lean * size, -0.08 * lean * size);
        limbs.turn(limbs.hips, 0, 1, 0, twist * 0.35);
        limbs.turn(limbs.hips, 1, 0, 0, lean * 0.35);
        for (int i = 0; i < 3; i++) {
            limbs.turn(limbs.spine[i], 0, 1, 0, twist * 0.22);
            limbs.turn(limbs.spine[i], c, 0, -s, lean * 0.24);
        }
        limbs.turn(limbs.neck, c, 0, -s, -lean * 0.5);
    }

    @Override
    void holds(double dt) {
        boolean free = state != Monster.FLOWN && act == null;
        out += ((free ? 1 : 0) - out) * Math.min(1, dt * 7);
        double near = prey == null ? 0 : smooth((14 - Math.hypot(prey[0] - x, prey[2] - z)) / 8);
        raised += (near - raised) * Math.min(1, dt * 1.6);
        if (out < 0.01) return;
        double w = now[0], ox = (limbs.x(limbs.arm[LEFT]) + limbs.x(limbs.arm[RIGHT])) / 2, oy = (limbs.y(limbs.arm[LEFT]) + limbs.y(limbs.arm[RIGHT])) / 2, oz = (limbs.z(limbs.arm[LEFT]) + limbs.z(limbs.arm[RIGHT])) / 2;
        double twist = now[8], c = Math.cos(twist), s = Math.sin(twist);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1, step = Math.sin(2 * Math.PI * gait.phase + (i == LEFT ? 0 : Math.PI)), slow = Math.sin(time * 0.9 + own + i * 2.1);
            // out before it, a little apart; lower while nobody is near
            double up = held[i] - 0.24 * (1 - raised) * (held[i] > -0.4 ? 1 : 0.3) + 0.035 * step + 0.03 * slow, far = Math.sqrt(Math.max(0.2, 0.955 * 0.955 - up * up));
            double px = side * (0.29 + 0.03 * slow), py = up, pz = far * (0.98 + 0.02 * step);
            int o = 1 + i * 3;
            double qx = now[o] * c + now[o + 2] * s, qy = now[o + 1], qz = now[o + 2] * c - now[o] * s;
            double hx = ox + (px + (qx - px) * w) * arm, hy = oy + (py + (qy - py) * w) * arm, hz = oz + (pz + (qz - pz) * w) * arm;
            double[] at = limbs.at(limbs.hand[i], new double[3]);
            limbs.reach(i, at[0] + (hx - at[0]) * out, at[1] + (hy - at[1]) * out, at[2] + (hz - at[2]) * out, side * 0.8, -0.75, -0.25);
            // its hands hang from their wrists; in a blow they are fists
            double[] e = limbs.at(limbs.fore[i], new double[3]), h = limbs.at(limbs.hand[i], new double[3]);
            double fx = h[0] - e[0], fy = h[1] - e[1], fz = h[2] - e[2], l = Math.sqrt(fx * fx + fy * fy + fz * fz), hang = (0.55 + 0.12 * slow) * (1 - w) - 0.10 * w;
            limbs.set(limbs.hand[i], flat(fx / l - side * 0.10, fy / l - hang, fz / l, side * -0.12, -1, 0.35 * (1 - w)), 0.85 * out);
            grips(i, 0.55 * w * (does == HURLS && i == LEFT ? 0 : 1) - 0.10 * (1 - w));
        }
    }

    @Override
    double flinches(double high) {
        return 0.6 * super.flinches(high);
    }

    /** Its jaw hangs as it dried; the gilded face keeps it shut. */
    @Override
    double gapes() {
        double wide = does == STRIKES && swung > 20 && swung < 62 || state == Monster.FLOWN ? 0.16 : -0.16 + 0.05 * Math.sin(time * 1.3 + own);
        return masked ? Math.min(wide, -0.16) : wide;
    }

    @Override
    void shows(ShooterCast cast, double dt) {
        if (!strikes) return;
        // dust of a thousand years
        for (int i = 0; i < 5; i++) cast.dust.cloud(palm[0], palm[1], palm[2], Math.sin(i * 2.4) * 0.7, 0.3 + 0.1 * i, Math.cos(i * 2.4) * 0.7, 0.10, 0.45, 0.25, ShooterDust.EARTH, 1.1);
        strikes = false;
    }
}
