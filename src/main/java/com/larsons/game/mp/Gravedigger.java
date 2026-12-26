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
 * The gravedigger as one sees him (3D-Modeling, {@code looter_shooter/gravedigger.py}): half as large again as a man, bent under his own back, his shovel over his shoulder and a lantern
 * burning at his belt. He brings the shovel down on whoever stands before him, swings it right round when he is crowded, and flings a clod of earth at those who keep away.
 */
final class Gravedigger extends Walker {

    static final class Kin extends Walker.Kin {
        final Clip flown;
        final int shovel, lantern;

        Kin(Model model) {
            super(model, 0.9, (kin, world) -> new Gravedigger((Kin) kin, world), new String[][]{{"walk a", "jog a", "run a"}}, new double[][]{{1.38, 1.85, 2.66}});
            flown = clip("flown");
            shovel = model.skeleton.bone("shovel");
            lantern = model.skeleton.bone("lantern 1");
        }

        @Override
        String[] own() {
            return new String[]{"shovel"};
        }
    }

    /** From where his lower hand holds the shovel down to its edge, and up to its grip, metres. */
    private static final double EDGE = -0.98, GRIP = 1.08;
    /** The light of the candle in his lantern. */
    private static final double[] CANDLE = {1.0, 0.60, 0.22};
    private static final float[][] SKINS = {{1, 1, 1}, {0.88f, 0.92f, 0.88f}, {0.96f, 0.90f, 0.86f}};
    private static final float[][] GEARS = {{1, 1, 1}, {0.86f, 0.88f, 0.92f}, {1.08f, 0.96f, 0.84f}};

    /**
     * The blows, by ticks: how much of it is that rather than the shovel over his shoulder; where the shovel is and which way it points, up along it; which way the hollow of its blade
     * looks; how far up it his right and his left hand hold it; how far he leans ahead, turns to his left, and rises. All of it before him as he has turned.
     */
    private static final Course STRIKES = new Course(
            new double[]{0, 0, -0.32, 2.20, 0.05, 0.07, -0.57, 0.82, 0, 1, 0, 0.77, 0.95, 0, 0, 0},
            new double[]{16, 0.92, -0.16, 2.58, 0.05, 0.10, -0.70, 0.70, 0, 0.7, 0.7, 0.55, 0.92, -0.06, -0.28, 0},
            new double[]{34, 1, 0, 2.70, -0.04, 0, -0.79, 0.61, 0, 0.6, 0.8, 0.42, 0.90, -0.30, -0.12, 0.02},
            new double[]{40, 1, 0, 2.70, 0.04, 0, -0.80, 0.60, 0, 0.6, 0.8, 0.42, 0.90, -0.24, -0.06, 0},
            new double[]{46, 1, 0, 0.57, 1.62, 0, 0.52, -0.85, 0, 0.85, 0.52, 0.42, 0.90, 0.64, 0, -0.24},
            new double[]{58, 1, 0, 0.55, 1.62, 0, 0.51, -0.86, 0, 0.86, 0.51, 0.42, 0.90, 0.60, 0, -0.24},
            new double[]{68, 0.95, -0.05, 0.98, 1.25, 0.05, 0.45, -0.88, 0, 0.9, 0.4, 0.50, 0.90, 0.35, -0.10, -0.10},
            new double[]{88, 0, -0.32, 2.20, 0.05, 0.07, -0.57, 0.82, 0, 1, 0, 0.77, 0.95, 0, 0, 0});
    private static final Course SWINGS = new Course(
            new double[]{0, 0, -0.32, 2.00, 0.15, 0.30, -0.50, 0.80, 0, 1, 0, 0.77, 0.95, 0, 0, 0},
            new double[]{18, 1, -0.52, 1.46, 0.24, 0.93, 0.02, 0.36, -0.36, 0, 0.93, 0.35, 0.90, 0.20, -0.75, -0.12},
            new double[]{36, 1, -0.60, 1.34, 0.14, 0.95, 0, 0.30, -0.30, 0, 0.95, 0.35, 0.90, 0.28, -1.28, -0.20},
            new double[]{42, 1, -0.60, 1.30, 0.16, 0.95, 0, 0.30, -0.30, 0, 0.95, 0.35, 0.90, 0.28, -1.20, -0.20},
            new double[]{58, 1, -0.58, 1.26, 0.28, 0.93, 0.02, 0.36, -0.36, 0, 0.93, 0.35, 0.90, 0.30, 5.40, -0.16},
            new double[]{70, 0.85, -0.50, 1.50, 0.28, 0.80, -0.20, 0.55, -0.30, 0.3, 0.9, 0.50, 0.92, 0.15, 6.2832, -0.06},
            new double[]{90, 0, -0.32, 2.00, 0.15, 0.30, -0.50, 0.80, 0, 1, 0, 0.77, 0.95, 0, 6.2832, 0});
    private static final Course FLINGS = new Course(
            new double[]{0, 0, -0.32, 2.20, 0.05, 0.07, -0.57, 0.82, 0, 1, 0, 0.77, 0.95, 0, 0, 0},
            new double[]{10, 0.8, -0.10, 1.60, 0.75, -0.02, 0.30, -0.60, 0, 0.7, 0.7, 0.35, 0.90, 0.20, -0.05, -0.08},
            new double[]{17, 1, 0.05, 0.70, 1.05, -0.05, 0.72, -0.69, 0, 0.69, 0.72, 0.15, 0.80, 0.55, 0, -0.22},
            new double[]{26, 1, 0.05, 0.60, 1.08, -0.05, 0.70, -0.71, 0, 0.71, 0.70, 0.12, 0.75, 0.62, 0, -0.28},
            new double[]{37, 1, 0, 0.95, 0.95, 0, 0.28, -0.96, 0, 0.96, 0.28, -0.05, 0.45, 0.44, -0.12, -0.12},
            new double[]{46, 1, 0, 1.06, 0.85, 0, 0.22, -0.97, 0, 0.97, 0.22, -0.05, 0.45, 0.32, -0.62, -0.10},
            new double[]{54, 1, 0, 1.76, 1.02, 0, -0.25, -0.97, 0, 0.97, -0.25, -0.05, 0.45, 0.08, 0.36, 0},
            new double[]{62, 1, 0, 1.96, 0.88, 0, -0.55, -0.83, 0, 0.83, -0.55, -0.02, 0.48, 0, 0.46, 0.02},
            new double[]{86, 0, -0.32, 2.20, 0.05, 0.07, -0.57, 0.82, 0, 1, 0, 0.77, 0.95, 0, 0, 0});
    private static final int BLOW = 46, DIGS = 17, FLUNG = 54;
    /** The shovel on his back, its blade up over his left shoulder: where it is, which way it points and which way the hollow of its blade looks, as his chest has them. */
    private static final double[][] SLUNG = {{0.02, 0.05, -0.50}, {-0.42, -0.90, 0.12}, {0, 0, -1}};
    /** How long before the shovel is at its fastest one begins to hear it come, ticks. */
    private static final int HEARD = 21;

    private final Kin kin;
    private final Held shovel;
    private final float[] candle = {1, 1, 1};
    private final double[] now = new double[STRIKES.wide()], tip = new double[3], chest = new double[4];
    /** What he does with it just now, and how far into that he is, ticks. */
    private Course does;
    private double swung, lets = 1;
    /** What there is to be seen and heard of it in this frame: the shovel comes through the air, strikes the ground, digs into it. */
    private boolean comes, strikes, digs;
    private double whirls;

    Gravedigger(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        size = 1.45;
        girth = 2.9;
        crown = new double[]{0, 0.17, 0.05};
        figure.reach = 2.6f;
        figure.ember = Risen.EMBER;
        shines = CANDLE;
        shovel = new Held(limbs, kin.shovel, EDGE, GRIP);
        String[] hangs = {"apron left 1", "apron middle 1", "apron right 1", "scarf 1", "lantern 1"};
        rags = new Rags(sk, hangs, new double[]{0.30, 0.30, 0.30, 0.15, 0.30}, new double[]{9, 9, 9, 24, 3});
        for (int s = 0; s < 2; s++) rags.off(limbs.thigh[s], limbs.shin[s], 0.185).off(limbs.shin[s], limbs.foot[s], 0.155);
        rags.off(limbs.hips, limbs.spine[1], 0.37);
        lies = 1.6;
        crumbles = 2.0;
    }

    @Override
    void dresses(Random n) {
        super.dresses(n);
        float[] skin = SKINS[n.nextInt(SKINS.length)], gear = GEARS[n.nextInt(GEARS.length)];
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            worn.add(new Figure.Worn(p, switch (p.name) {
                case "Body" -> skin;
                case "Apron", "Scarf" -> gear;
                case "Eyes" -> eyes;
                case "Glow" -> candle;
                default -> ONE;
            }, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 1.35f;
        does = null;
        shovel.anew();
        comes = strikes = digs = false;
        lets = 1;
        whirls = 0;
    }

    @Override
    void begins() {
        Course c = switch (state) {
            case Monster.STRIKE -> STRIKES;
            case Monster.SPIN -> SWINGS;
            case Monster.THROW -> FLINGS;
            default -> null;
        };
        if (c != null) {
            does = c;
            swung = 0;
        } else if (state != Monster.WALK && state != Monster.HURT) {
            does = null;
            eases(0.15);
        }
        if (state == Monster.FLOWN) acts(kin.flown, 0.05, 1);
    }

    /** Where he is in what he does with the shovel. */
    private void goes(double dt) {
        comes = strikes = digs = false;
        whirls = 0;
        java.util.Arrays.fill(now, 0);
        if (does == null) return;
        double before = swung;
        boolean on = state == Monster.STRIKE || state == Monster.SPIN || state == Monster.THROW;
        // (as the host has it until the blow falls; after that at its own pace)
        swung = on ? Math.max(swung, ticks) : swung + dt * 60;
        does.at(swung, now);
        int from = (does == STRIKES ? BLOW : does == SWINGS ? 50 : FLUNG) - HEARD;
        comes = before < from && swung >= from;
        strikes = does == STRIKES && before < BLOW && swung >= BLOW;
        digs = does == FLINGS && before < DIGS && swung >= DIGS;
        if (does == SWINGS && swung > 42 && swung < 60) whirls = 1;
        if (swung >= does.lasts) does = null;
    }

    @Override
    double paces() {
        return state == Monster.WALK || state == Monster.HURT || does != null ? speed : 0;
    }

    @Override
    void leans(double dt) {
        goes(dt);
        double lean = now[12], twist = now[13], sinks = now[14];
        if (Math.abs(lean) + Math.abs(twist) + Math.abs(sinks) < 1e-4) return;
        double c = Math.cos(twist), s = Math.sin(twist);
        limbs.turn(limbs.hips, 0, 1, 0, twist);
        shifts(0, sinks, -0.16 * Math.max(0, lean));
        limbs.turn(limbs.hips, c, 0, -s, lean * 0.30);
        for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], c, 0, -s, lean * (0.20 + 0.04 * i));
        limbs.turn(limbs.neck, c, 0, -s, -lean * 0.45);
    }

    @Override
    void holds(double dt) {
        double[] v = now;
        double w = v[0], twist = v[13], c = Math.cos(twist), s = Math.sin(twist);
        limbs.turn(limbs.spine[2], chest);
        double[] at = Limbs.rotate(chest, -0.372, 0.374, -0.170, new double[3]), way = Limbs.rotate(chest, 0.07, -0.084, 0.995, new double[3]), face = Limbs.rotate(chest, 0, 1, 0, new double[3]);
        limbs.at(limbs.spine[2], tip);
        for (int k = 0; k < 3; k++) at[k] += tip[k];
        double[] to = {v[1] * c + v[3] * s, v[2], v[3] * c - v[1] * s}, points = {v[4] * c + v[6] * s, v[5], v[6] * c - v[4] * s}, looks = {v[7] * c + v[9] * s, v[8], v[9] * c - v[7] * s};
        for (int k = 0; k < 3; k++) {
            at[k] += (to[k] - at[k]) * w;
            way[k] += (points[k] - way[k]) * w;
            face[k] += (looks[k] - face[k]) * w;
        }
        double[] hands = slings(at, way, face, SLUNG);
        shovel.lies(at[0], at[1], at[2], way[0], way[1], way[2], face[0], face[1], face[2]);
        // thrown back he still has it in one hand
        double both = smooth(w * 1.6 - 0.4) * hands[1], right = 0.77 + (v[10] - 0.77) * w;
        shovel.grip(RIGHT, right, 1, 1.75, 0.026, -0.7 * c - 0.2 * s, -0.7, 0.7 * s - 0.2 * c, hands[0]);
        shovel.grip(LEFT, v[11], 1, 1.75, 0.026, 0.7 * c - 0.2 * s, -0.7, -0.7 * s - 0.2 * c, both);
        shovel.put();
        grips(RIGHT, 0.62 * hands[0]);
        if (both > 0) grips(LEFT, 0.62 * both);
        shovel.on(EDGE, tip);
        burns(dt);
    }

    @Override
    void carries(double dt) {
        java.util.Arrays.fill(now, 0);
        holds(dt);
    }

    /** The candle in his lantern flickers, and is blown about by what he does. */
    private void burns(double dt) {
        double flicker = 0.88 + 0.07 * Math.sin(time * 11 + own) * Math.sin(time * 4.3 + own * 2) + 0.05 * Math.sin(time * 23 + own * 3), hurt = since < 0.3 ? 0.55 + 0.45 * since / 0.3 : 1;
        float lit = (float) (flicker * hurt * lets);
        java.util.Arrays.fill(candle, lit);
        watts = 26 * lit;
    }

    @Override
    void swings(double dt, double ground) {
        super.swings(dt, ground);
        int b = kin.lantern * 16;
        Rags.room(figure.matrix, all[b + 12] + all[b + 4] * 0.21, all[b + 13] + all[b + 5] * 0.21, all[b + 14] + all[b + 6] * 0.21, heart);
        // what lies on the blade
        double[] p = shovel.on(EDGE + 0.23, new double[3]), up = Limbs.rotate(shovel.turn, 0, 0, 1, new double[3]);
        Rags.room(figure.matrix, p[0] + up[0] * 0.07, p[1] + up[1] * 0.07, p[2] + up[2] * 0.07, palm);
        double[] e = shovel.on(EDGE, new double[3]);
        Rags.room(figure.matrix, e[0], e[1], e[2], tip);
    }

    @Override
    boolean lifts() {
        return state == Monster.THROW && ticks > 22 && ticks < FLUNG;
    }

    @Override
    double gapes() {
        return does == STRIKES && swung > 24 && swung < 60 || does == SWINGS && swung > 30 && swung < 64 ? 0.40 : super.gapes();
    }

    /** He lets go of it, and the light goes out. */
    @Override
    void dies(double dt) {
        if (!shovel.dropped()) shovel.drop(figure.matrix, vx, 0.6, vz);
        double hard = shovel.falls(dt, world.rays, 0.03);
        if (hard > 1.2) rings = Math.min(1, hard / 5);
        lets = Math.max(0, lets - dt / 1.1);
        burns(dt);
    }

    private double rings;

    @Override
    void shows(ShooterCast cast, double dt) {
        if (comes) cast.hear("swings", tip[0], tip[1], tip[2], does == FLINGS ? 0.7 : 1);
        if (strikes) cast.slams("shovel", tip[0], tip[1], tip[2], 1);
        if (digs) cast.digs(tip[0], tip[1], tip[2]);
        if (whirls > 0) cast.dust.cloud(palm[0], palm[1], palm[2], 0, 0.2, 0, 0.10, 0.45, 0.20, ShooterDust.EARTH, 0.5);
        if (rings > 0) cast.hear("iron_falls", tip[0], tip[1], tip[2], rings);
        comes = strikes = digs = false;
        rings = 0;
    }
}
