package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Monster;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * The risen guard as one sees it (3D-Modeling, {@code looter_shooter/guard.py}): a suit of plate with a light behind the slit of its helmet and nobody in it, and a machine gun as heavy
 * as a man. It carries that low by its bow, heaves it up to its chest before it fires, and is shaken by every round. When it is beaten the light goes out, and there is only iron left.
 */
final class Guard extends Walker {

    static final class Kin extends Walker.Kin {
        final Clip flown;
        final int gun;

        Kin(Model model) {
            super(model, 0.3, (kin, world) -> new Guard((Kin) kin, world), new String[][]{{"walk a", "jog a", "run a"}}, SPEEDS);
            flown = clip("flown");
            gun = model.skeleton.bone("gun");
        }

        @Override
        String[] own() {
            return new String[]{"gun"};
        }
    }

    /** How fast it walks, hurries and runs as it was recorded, metres a second. */
    private static final double[][] SPEEDS = {{1.14, 1.60, 2.16}};
    /** From the bar its right hand holds to the gun's back and its muzzle; how far under that the barrel lies; and where the bow is that its left hand has: along it, and how high. */
    private static final double BACK = -0.13, MUZZLE = 0.90, BORE = -0.055, BOW = 0.30, HIGH = 0.108;
    /** Where its cases leave it: so far ahead of that bar, and to its right. */
    private static final double PORT = 0.12, ASIDE = 0.06;
    private static final float[][] PLATES = {{1, 1, 1}, {0.80f, 0.82f, 0.88f}, {1.10f, 0.98f, 0.86f}, {0.66f, 0.64f, 0.64f}};
    private static final float[][] CLOTHS = {{1, 1, 1}, {0.62f, 0.90f, 0.66f}, {0.60f, 0.72f, 0.98f}, {1.15f, 1.05f, 0.62f}};
    private static final float[] EMBER = {0.95f, 0.30f, 0.16f};
    private static final double[] GLOW = {1.0, 0.24, 0.12};
    private static final String[] HANGS = {"cloth front 1", "cloth back 1", "cloak left 1", "cloak middle 1", "cloak right 1", "keys 1"};

    /**
     * The gun, by ticks: how much of it is that rather than being carried; where the bar is that its right hand holds (to its left, up, ahead), and which way the barrel points; how much of
     * that is at whom it is after; how far it leans ahead, turns to its left, and rises.
     */
    private static final Course BURSTS = new Course(
            new double[]{0, 0, -0.27, 1.12, 0.05, 0.10, -0.10, 1, 0, 0, 0, 0},
            new double[]{14, 0.9, -0.25, 1.36, -0.04, 0.10, 0.16, 1, 0.4, -0.12, -0.34, -0.02},
            new double[]{26, 1, -0.24, 1.335, 0.00, 0.02, 0, 1, 1, 0.02, -0.40, -0.07},
            new double[]{36, 1, -0.24, 1.335, 0.00, 0, 0, 1, 1, 0.05, -0.40, -0.08},
            new double[]{76, 1, -0.24, 1.345, -0.02, 0, 0.02, 1, 1, 0.01, -0.42, -0.07},
            new double[]{84, 1, -0.24, 1.36, -0.03, 0, 0.06, 1, 0.6, -0.04, -0.36, -0.04},
            new double[]{108, 0, -0.27, 1.12, 0.05, 0.10, -0.10, 1, 0, 0, 0, 0});
    private static final int FIRES = 36, ENDS = 76, EACH = 5;
    /** ... on its back: where the bar is, which way the barrel points and which way the gun's top looks, as its chest has them. */
    private static final double[][] SLUNG = {{-0.14, -0.30, -0.36}, {0.46, 0.89, 0}, {0, 0, -1}};

    private final Kin kin;
    private final Held gun;
    private final double[] now = new double[BURSTS.wide()], muzzle = new double[3], port = new double[3], barrel = new double[3], chest = new double[4];
    private Course does;
    private double swung, toYaw, toPitch, kicks, hot, lets;
    private double rings, rattles, smokes;
    private boolean fires;
    private Random any = new Random();

    Guard(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        size = 1.09;
        girth = 1.5;
        crown = new double[]{0, 0.14, 0.01};
        figure.reach = 2.0f;
        figure.ember = EMBER;
        shines = GLOW;
        gun = new Held(limbs, kin.gun, BACK, MUZZLE);
        rags = new Rags(sk, HANGS, new double[]{0.26, 0.26, 0.26, 0.26, 0.26, 0.18}, new double[]{7, 7, 9, 9, 9, 4});
        for (int s = 0; s < 2; s++) rags.off(limbs.thigh[s], limbs.shin[s], 0.115).off(limbs.shin[s], limbs.foot[s], 0.090);
        rags.off(limbs.hips, limbs.spine[1], 0.190).off(limbs.spine[1], limbs.spine[2], 0.185);
        lies = 1.8;
        crumbles = 1.8;
    }

    @Override
    void dresses(Random n) {
        super.dresses(n);
        any = new Random(n.nextLong());
        float[] plate = PLATES[n.nextInt(PLATES.length)], cloth = CLOTHS[n.nextInt(CLOTHS.length)];
        boolean cloak = n.nextInt(100) < 66, spikes = n.nextInt(100) < 60, flange = !spikes || n.nextInt(100) < 55, keys = n.nextInt(100) < 45;
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            float[] tint = switch (p.name) {
                case "Body" -> plate;
                case "Spikes" -> spikes ? plate : null;
                case "Flange" -> flange ? plate : null;
                case "Keys" -> keys ? ONE : null;
                case "Cloth" -> cloth;
                case "Cloak" -> cloak ? cloth : null;
                case "Eyes" -> eyes;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 1.05f;
        does = null;
        gun.anew();
        toYaw = toPitch = kicks = hot = rings = rattles = smokes = 0;
        fires = false;
        lets = 1;
    }

    @Override
    void begins() {
        boolean shoots = state == Monster.AIM || state == Monster.FIRE;
        if (shoots && does == null) {
            does = BURSTS;
            swung = 0;
        } else if (!shoots && state != Monster.WALK && state != Monster.HURT) {
            does = null;
            eases(0.15);
        }
        if (state == Monster.FLOWN) acts(kin.flown, 0.05, 1);
    }

    /** Where it is in what it does with the gun. */
    private void goes(double dt) {
        Arrays.fill(now, 0);
        kicks *= Math.exp(-dt * 16);
        hot = Math.max(0, hot - dt / 2.5);
        if (does == null) return;
        double before = swung;
        swung = switch (state) {
            // (it may have to wait for a clear line)
            case Monster.AIM -> Math.min(ticks, FIRES - 1);
            case Monster.FIRE -> FIRES + Math.min(ticks, ENDS - FIRES);
            default -> Math.max(swung, ENDS) + dt * 60;
        };
        does.at(swung, now);
        if (state == Monster.FIRE && (int) ((before - FIRES) / EACH) != (int) ((swung - FIRES) / EACH) || state == Monster.FIRE && before < FIRES) {
            kicks = 1;
            fires = true;
            hot = Math.min(1, hot + 0.16);
        }
        if (was == Monster.FIRE && state != Monster.FIRE) smokes = 1;
        if (swung >= does.lasts) does = null;
    }

    @Override
    double paces() {
        return state == Monster.WALK || state == Monster.HURT || does != null ? speed : 0;
    }

    @Override
    void leans(double dt) {
        goes(dt);
        double k = Math.min(1, dt * 7), wantYaw = 0, wantPitch = 0;
        if (prey != null) {
            double dx = prey[0] - x, dz = prey[2] - z, far = Math.hypot(dx, dz);
            wantYaw = clamp(wrap(Math.atan2(dx, dz) - yaw), -0.6, 0.6);
            wantPitch = clamp(Math.atan2(prey[1] - 0.3 - y - 1.28, Math.max(0.6, far)), -0.6, 0.6);
        }
        toYaw += (wantYaw - toYaw) * k;
        toPitch += (wantPitch - toPitch) * k;
        double lean = now[8] - 0.05 * kicks, twist = now[9] - 0.04 * kicks, sinks = now[10];
        if (Math.abs(lean) + Math.abs(twist) + Math.abs(sinks) < 1e-4) return;
        limbs.turn(limbs.hips, 0, 1, 0, twist * 0.5);
        shifts(0, sinks, 0);
        for (int i = 0; i < 3; i++) {
            limbs.turn(limbs.spine[i], 0, 1, 0, twist * 0.17);
            limbs.turn(limbs.spine[i], 1, 0, 0, lean * 0.33);
        }
    }

    @Override
    void holds(double dt) {
        double[] v = now;
        double w = v[0];
        limbs.turn(limbs.spine[2], chest);
        // low before it, by its bow, swinging a little with its steps
        double step = Math.sin(2 * Math.PI * gait.phase) * smooth(speed / 1.2);
        double[] at = Limbs.rotate(chest, -0.265, -0.365 + 0.012 * step, 0.03, new double[3]), way = Limbs.rotate(chest, 0.26 + 0.05 * step, -0.20, 0.94, new double[3]), o = limbs.at(limbs.spine[2], new double[3]);
        for (int k = 0; k < 3; k++) at[k] += o[k];
        double aims = v[7], c = Math.cos(toYaw * aims), s = Math.sin(toYaw * aims), cp = Math.cos(toPitch * aims), sp = Math.sin(toPitch * aims);
        double[] to = points(v[1], v[2] - 1.30, v[3] - 0.035 * kicks, c, s, cp, sp), points = points(v[4], v[5] + 0.035 * kicks, v[6], c, s, cp, sp);
        to[1] += 1.30;
        for (int k = 0; k < 3; k++) {
            at[k] += (to[k] - at[k]) * w;
            way[k] += (points[k] - way[k]) * w;
        }
        double[] up = {0.10 * (1 - w), 1, 0}, hands = slings(at, way, up, SLUNG);
        double left = state == Monster.FLOWN ? 0 : hands[1];
        gun.lies(at[0], at[1], at[2], way[0], way[1], way[2], up[0], up[1], up[2]);
        gun.grip(RIGHT, 0, 1, 1.30, 0.020, -0.85, -0.25, -0.6, hands[0]);
        gun.grip(LEFT, BOW, HIGH, 0, 1, 1.30, 0.018, 0.9, -0.35, -0.1, left);
        gun.put();
        grips(RIGHT, 0.85 * hands[0]);
        grips(LEFT, 0.85 * left);
        gun.on(MUZZLE, muzzle);
        gun.on(PORT, port);
        Limbs.rotate(gun.turn, 0, 0, 1, up);
        Limbs.rotate(gun.turn, 0, 1, 0, barrel);
        // (its right: across its barrel and what of it is up)
        double[] right = Limbs.cross(barrel[0], barrel[1], barrel[2], up[0], up[1], up[2]);
        for (int k = 0; k < 3; k++) {
            muzzle[k] += up[k] * BORE;
            port[k] -= right[k] * ASIDE;
        }
        glows();
    }

    @Override
    void carries(double dt) {
        Arrays.fill(now, 0);
        holds(dt);
    }

    /** A way as whom it aims at would have it: up or down first, then round to the side. */
    private static double[] points(double x, double y, double z, double c, double s, double cp, double sp) {
        double up = y * cp + z * sp, ahead = z * cp - y * sp;
        return new double[]{x * c + ahead * s, up, ahead * c - x * s};
    }

    /** What burns in its helmet: low while it walks, bright when it has somebody before its gun. */
    private void glows() {
        double beat = 0.82 + 0.10 * Math.sin(time * 5.1 + own) + 0.08 * Math.sin(time * 12.7 + own * 3), hurt = since < 0.25 ? 0.35 + 0.65 * since / 0.25 : 1, lit = beat * hurt * lets * (0.75 + 0.9 * smooth(now[7]));
        Arrays.fill(eyes, (float) lit);
        watts = 3.2 * lit;
    }

    @Override
    void swings(double dt, double ground) {
        super.swings(dt, ground);
        double[] p = muzzle.clone();
        Rags.room(figure.matrix, p[0], p[1], p[2], muzzle);
        System.arraycopy(port, 0, p, 0, 3);
        Rags.room(figure.matrix, p[0], p[1], p[2], port);
        int h = limbs.head * 16;
        Rags.room(figure.matrix, all[h + 12] + all[h + 4] * 0.15 + all[h + 8] * 0.16, all[h + 13] + all[h + 5] * 0.15 + all[h + 9] * 0.16, all[h + 14] + all[h + 6] * 0.15 + all[h + 10] * 0.16, heart);
    }

    @Override
    double flinches(double high) {
        return 0.35 * super.flinches(high);
    }

    /** Nobody was in it: what is left is plate and mail, in a heap. */
    @Override
    Down downs(double[] where, double hx, double hy, double hz) {
        Pieces p = new Pieces(limbs, figure.matrix, world.rays);
        int hips = p.piece(limbs.hips, 1.6, 0.020, new double[]{0, 0.06, -0.16}, new double[]{0.19, 0.03, 0.02}, new double[]{-0.19, 0.03, 0.02}, new double[]{0, 0.03, 0.17}, new double[]{0, 0.12, 0, -1});
        int trunk = p.piece(limbs.spine[2], 2.6, 0.020, new double[]{0, -0.22, -0.13}, new double[]{0, 0.13, -0.09}, new double[]{0.19, -0.05, 0}, new double[]{-0.19, -0.05, 0}, new double[]{0, -0.10, 0.17}, new double[]{0, -0.25, 0, -1});
        p.tie(hips, 4, trunk, 5, 0.05);
        p.piece(limbs.head, 1.1, 0.014, new double[]{0, 0, 0.09}, new double[]{0, 0.30, 0.01}, new double[]{0, 0.13, 0.12}, new double[]{0, 0.13, -0.12}, new double[]{0.10, 0.13, 0}, new double[]{-0.10, 0.13, 0});
        for (int s = 0; s < 2; s++) {
            int upper = p.limb(limbs.arm[s], limbs.fore[s], 0.7, 0.060, 0.05), fore = p.limb(limbs.fore[s], limbs.hand[s], 0.6, 0.045, 0.04);
            int hand = p.piece(limbs.hand[s], 0.4, 0.022, new double[]{0, 0, 0}, new double[]{0, 0.20, 0.02}, new double[]{0.045, 0.10, 0}, new double[]{-0.045, 0.10, 0});
            p.tie(trunk, s == LEFT ? 2 : 3, upper, 0, 0.20);
            p.tie(upper, 1, fore, 0, 0.02);
            p.tie(fore, 1, hand, 0, 0.02);
            int thigh = p.limb(limbs.thigh[s], limbs.shin[s], 1.2, 0.075, 0.05), shin = p.limb(limbs.shin[s], limbs.foot[s], 0.9, 0.055, 0.05);
            int foot = p.piece(limbs.foot[s], 0.5, 0.035, new double[]{0, 0, 0}, new double[]{0, 0.16, 0}, new double[]{0.045, 0.07, 0}, new double[]{-0.045, 0.07, 0});
            p.tie(hips, s == LEFT ? 1 : 2, thigh, 0, 0.13);
            p.tie(thigh, 1, shin, 0, 0.02);
            p.tie(shin, 1, foot, 0, 0.01);
        }
        p.thrown(vx * 0.7, 0, vz * 0.7, where, hx * 0.7, hy * 0.7, hz * 0.7, 0.5, any);
        return p;
    }

    @Override
    void dies(double dt) {
        if (!gun.dropped()) gun.drop(figure.matrix, vx * 0.5, 0.2, vz * 0.5);
        double hard = gun.falls(dt, world.rays, 0.05);
        if (hard > 1.0) rings = Math.min(1, hard / 3.5);
        rattles = Math.max(rattles, thud > 0.8 ? Math.min(1, thud / 3) : 0);
        lets = Math.max(0, 1 - fall.age / 0.7) * (0.6 + 0.4 * Math.sin(fall.age * 40));
        glows();
    }

    @Override
    void shows(ShooterCast cast, double dt) {
        if (fires && fall == null) {
            double s = Math.sin(yaw), c = Math.cos(yaw), out = 1.1 + 0.9 * any.nextDouble();
            cast.shoots(muzzle, barrel[0] * c + barrel[2] * s, barrel[1], barrel[2] * c - barrel[0] * s, Gun.Kind.MACHINE_GUN, 1.15, y);
            cast.hear("machine_gun", muzzle[0], muzzle[1], muzzle[2], 0.9);
            cast.spends(port[0], port[1], port[2], -out * c + vx, 1.2 + 0.8 * any.nextDouble(), out * s + vz, yaw, Gun.Kind.MACHINE_GUN, 1.15);
        }
        fires = false;
        if (smokes > 0 && fall == null) {
            // what is left in the barrel
            smokes = Math.max(0, smokes - dt / 1.4);
            if (any.nextDouble() < dt * 22) cast.dust.cloud(muzzle[0], muzzle[1] + 0.02, muzzle[2], 0, 0.35, 0, 0.03, 0.16, 0.10 * smokes, ShooterDust.EARTH, 0.9);
        }
        if (rings > 0) cast.hear("iron_falls", muzzle[0], muzzle[1], muzzle[2], rings);
        if (rattles > 0 && fall != null) {
            double[] m = fall.middle(new double[3]);
            cast.hear("armor", m[0], m[1], m[2], 1.6 * rattles);
        }
        rings = rattles = 0;
    }
}
