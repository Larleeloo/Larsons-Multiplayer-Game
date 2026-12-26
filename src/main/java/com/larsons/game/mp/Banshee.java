package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Monster;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * A banshee as one sees her (3D-Modeling, {@code looter_shooter/banshee.py}): she drifts along with one hand at her throat and the other held out, her hair about her as if she had drowned.
 * When she draws her breath she bends back, her arms sink away from her and a light comes up in her mouth; then she throws herself forward and screams, and one sees the scream go out.
 * Beaten, that light leaves her, and what is left drops and goes to ash.
 */
final class Banshee extends Floater {

    static final class Kin extends Floater.Kin {
        Kin(Model model) {
            super(model, 0.5, Banshee::new);
        }
    }

    /** Until she screams and how long that goes on, ticks; how fast the scream goes and how far, metres. */
    private static final int BREATH = 60, SCREAMS = 45;
    private static final double FAST = 25, FAR = 12;
    private static final int SKIRTS = 7, LOCKS = 8;
    /** How long she still hangs in the air when she is beaten, seconds. */
    private static final double HANGS = 0.75;
    private static final double[] COLD = {0.40, 0.68, 1.0}, ASH = {0.30, 0.31, 0.29};
    private static final float[] EMBER = {0.050f, 0.056f, 0.054f};
    private static final float[][] CLOTHS = {{1, 1, 1}, {1.14f, 0.98f, 0.88f}, {0.80f, 0.88f, 1.00f}, {1.55f, 1.50f, 1.36f}}, HAIRS = {{1, 1, 1}, {0.34f, 0.32f, 0.33f}, {1.60f, 1.56f, 1.46f}, {0.72f, 0.50f, 0.40f}};

    private final float[] throat = {0, 0, 0};
    private final double[] mouth = new double[3], way = new double[3];
    private final Rags hair;
    private double breath, loud, screamed = -1, ashes;
    /** Which hand is at her throat. */
    private int holds;
    private boolean out;
    private Random any = new Random();

    Banshee(Bodied.Kin kin, Ground world) {
        super((Kin) kin, world);
        size = 0.95;
        girth = 0.75;
        crown = new double[]{0, 0.153, 0.004};
        under = 0.155;
        stoops = 0.06;
        tips = 0.085;
        about = 0.6;
        bobs = 0.06;
        figure.reach = 2.2f;
        figure.ember = EMBER;
        shines = COLD;
        String[] first = new String[SKIRTS + 2];
        double[] last = new double[first.length], stiff = new double[first.length];
        for (int i = 0; i < SKIRTS; i++) {
            first[i] = "gown " + (i + 1) + " 1";
            last[i] = 0.31;
            stiff[i] = 4;
        }
        first[SKIRTS] = "left sleeve 1";
        first[SKIRTS + 1] = "right sleeve 1";
        for (int i = SKIRTS; i < first.length; i++) {
            last[i] = 0.18;
            stiff[i] = 3;
        }
        rags = new Rags(sk, first, last, stiff);
        rags.ring(0, SKIRTS - 1, sk);
        rags.heavy = 4.5;
        rags.keeps = 0.03;
        rags.wind = 2.8;
        rags.spared = 0.4;
        String[] locks = new String[LOCKS];
        double[] ends = new double[LOCKS], keeps = new double[LOCKS];
        for (int i = 0; i < LOCKS; i++) {
            locks[i] = "lock " + (i + 1) + " 1";
            ends[i] = 0.14;
            keeps[i] = 9;
        }
        hair = new Rags(sk, locks, ends, keeps);
        hair.keeps = 0.02;
        lies = HANGS + 0.9;
        crumbles = 1.5;
    }

    @Override
    void dresses(Random n) {
        any = new Random(n.nextLong());
        float[] cloth = CLOTHS[n.nextInt(CLOTHS.length)], over = CLOTHS[n.nextInt(CLOTHS.length)], locks = HAIRS[n.nextInt(HAIRS.length)];
        boolean wrapped = n.nextInt(100) < 72, girdle = n.nextInt(100) < 70;
        holds = n.nextInt(2);
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : of.model.parts) {
            float[] tint = switch (p.name) {
                case "Eyes" -> eyes;
                case "Throat" -> throat;
                case "Gown", "Sleeves" -> cloth;
                case "Over" -> wrapped ? over : null;
                case "Girdle" -> girdle ? ONE : null;
                case "Hair", "Locks" -> locks;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 1.0f;
        rags.anew();
        hair.anew();
        hair.wants = 1;
        Arrays.fill(throat, 0);
        breath = loud = ashes = 0;
        screamed = -1;
        out = false;
    }

    @Override
    boolean burns() {
        return false;
    }

    @Override
    double shows(double u) {
        return smooth(u * 1.4);
    }

    @Override
    void bows(double dt) {
        boolean screams = state == Monster.SCREAM;
        double to = screams && ticks < BREATH ? smooth(ticks / (BREATH - 6.0)) : 0, shout = screams && ticks >= BREATH ? 1 - smooth((ticks - BREATH - SCREAMS * 0.7) / (SCREAMS * 0.3)) : 0;
        breath += (to - breath) * Math.min(1, dt * (screams && ticks >= BREATH ? 26 : 10));
        loud += (shout - loud) * Math.min(1, dt * (shout > loud ? 30 : 9));
        if (!screams || ticks < BREATH) screamed = -1;
        else screamed = (ticks - BREATH) / 60.0;
        quick = loud > 0.2 ? 24 : screams ? 7 : state == Monster.FLOWN ? 14 : 5;
        // back as far as she goes while she breathes in, and then all of it forward
        double shakes = loud * 0.022 * Math.sin(time * 57 + own);
        limbs.turn(limbs.hips, 1, 0, 0, -0.20 * breath + 0.30 * loud);
        for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], 1, 0, 0, 0.03 - 0.15 * breath + 0.10 * loud + shakes);
        limbs.turn(limbs.neck, 1, 0, 0, -0.10 * breath - 0.14 * loud);
        sank += 0.17 * breath + 0.05 * loud;
    }

    @Override
    void holds(double dt) {
        double w = time * 0.8 + own;
        for (int s = 0; s < 2; s++) {
            double lag = Math.sin(w + s * 1.9);
            if (s == holds) {
                // at her throat
                towards(goes[s], -0.045 + 0.008 * lag, -0.060 + 0.012 * lag, 0.155, 1);
                turns(s, -0.80, 0.58, -0.05, 0.05, 0.10, -1.0, 1);
                bends[s] = 0.62 + 0.10 * lag;
            } else {
                // held out to whoever it is
                towards(goes[s], 0.02 + 0.03 * lag, -0.09 + 0.04 * Math.sin(w * 1.3), 0.34 + 0.06 * smooth(chases) + 0.02 * lag, 1);
                turns(s, 0.05, 0.12, 1.0, -0.55, 0.75, 0.0, 1);
                bends[s] = 0.32 + 0.12 * lag;
            }
            towards(goes[s], 0.26, -0.24, -0.22, breath);
            turns(s, 0.35, -0.90, -0.10, 0.10, 0.10, 1.0, breath);
            bends[s] += (0.05 - bends[s]) * breath;
            double shakes = 0.014 * Math.sin(time * 49 + s * 2.4);
            towards(goes[s], 0.33 + shakes, 0.02 + shakes, -0.24, loud);
            turns(s, 0.70, 0.10, -0.65, 0.15, -0.55, 0.80, loud);
            bends[s] += (0.95 - bends[s]) * loud;
            if (state == Monster.FLOWN) {
                double by = 1 - smooth(ticks / Monster.FLIES * 1.1 - 0.1);
                towards(goes[s], 0.10, 0.10, 0.36, by);
                turns(s, 0.1, 0.5, 0.8, -0.3, -0.7, 0.4, by);
            } else if (state == Monster.RISE) {
                // she comes up with her face in her hands
                double by = 1 - smooth((ticks / (double) Monster.RISES - 0.62) / 0.38);
                towards(goes[s], -0.085, 0.215, 0.175, by);
                turns(s, -0.12, 1.0, 0.10, -0.15, 0.05, -1.0, by);
                bends[s] += (0.35 - bends[s]) * by;
            }
        }
        looks(dt, 0.9, 0.9, -0.5, 0.5);
        limbs.turn(limbs.head, 0, 0, 1, (holds == LEFT ? -1 : 1) * 0.10 * (1 - breath) * (1 - loud));
        double beats = 0.90 + 0.10 * Math.sin(time * 2.9 + own), hurt = since < 0.35 ? 0.4 + 0.6 * smooth(since / 0.35) : 1, flickers = 0.85 + 0.15 * Math.sin(time * 41 + own);
        Arrays.fill(eyes, (float) (beats * hurt * (1 + 0.6 * breath + 1.2 * loud)));
        Arrays.fill(throat, (float) (hurt * (0.45 * breath * breath + 2.6 * loud * flickers)));
        watts = (4 + 7 * breath * breath + 34 * loud * flickers) * beats * hurt;
        // her hair goes up with her breath, and all of it back from the scream
        hair.heavy = 0.4 - 6.5 * breath - 2.0 * loud;
        hair.wind = 3.2 + 14 * loud;
        double c = Math.cos(yaw), s = Math.sin(yaw), back = 26 * loud + 10 * breath + (state == Monster.FLOWN ? -14 * (1 - smooth(ticks / Monster.FLIES)) : 0);
        blows(hair, -back * s, -back * c);
        blows(rags, -0.5 * back * s, -0.5 * back * c);
    }

    private static void blows(Rags rags, double x, double z) {
        rags.blows[0] = x;
        rags.blows[2] = z;
    }

    @Override
    double gapes() {
        // (she is sculpted with her mouth wide open)
        return fall != null ? 0.14 : -0.46 + 0.07 * Math.sin(time * 1.1 + own) + 0.28 * breath + 0.58 * loud;
    }

    @Override
    void swings(double dt, double ground) {
        super.swings(dt, ground);
        double floor = fall != null ? ground : Math.min(y, y + sank) - 0.6;
        hair.update(dt, all, figure.bones, figure.matrix, floor);
        int h = limbs.head * 16;
        // (where her lips are, and which way she shouts)
        Rags.room(figure.matrix, all[h + 12] + all[h + 4] * 0.07 + all[h + 8] * 0.08, all[h + 13] + all[h + 5] * 0.07 + all[h + 9] * 0.08, all[h + 14] + all[h + 6] * 0.07 + all[h + 10] * 0.08, mouth);
        Rags.room(figure.matrix, all[h + 12] + all[h + 4] * 0.02 + all[h + 8] * 0.18, all[h + 13] + all[h + 5] * 0.02 + all[h + 9] * 0.18, all[h + 14] + all[h + 6] * 0.02 + all[h + 10] * 0.18, way);
        double l = 0, by = Math.max(breath, loud);
        for (int k = 0; k < 3; k++) l += (way[k] -= mouth[k]) * way[k];
        for (int k = 0; k < 3; k++) {
            way[k] /= Math.max(1e-6, Math.sqrt(l));
            heart[k] += (mouth[k] + way[k] * 0.10 - heart[k]) * by;
        }
    }

    @Override
    Down downs(double[] where, double hx, double hy, double hz) {
        return new Lingers(this, HANGS, 0.22, hx * 0.35 + vx * 0.3, hz * 0.35 + vz * 0.3) {
            /** Bent back, her arms sinking, while her light goes out of her. */
            @Override
            void writhes() {
                double k = smooth(age / 0.45);
                limbs.turn(limbs.hips, 1, 0, 0, -0.16 * k);
                for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], 1, 0, 0, -0.17 * k);
                limbs.turn(limbs.neck, 1, 0, 0, -0.55 * k);
                for (int s = 0; s < 2; s++) {
                    double side = s == LEFT ? 1 : -1;
                    int a = limbs.arm[s];
                    double[] now = limbs.at(limbs.hand[s], new double[3]);
                    double tx = limbs.x(a) + side * 0.20, ty = limbs.y(a) - 0.30, tz = limbs.z(a) - 0.12;
                    limbs.reach(s, now[0] + (tx - now[0]) * k, now[1] + (ty - now[1]) * k, now[2] + (tz - now[2]) * k, side * 0.7, -0.5, -0.5);
                }
            }
        };
    }

    @Override
    void dies(double dt) {
        double lit = fall.age < HANGS ? 1.6 * (1 - smooth(fall.age / HANGS)) : 0;
        Arrays.fill(throat, (float) lit);
        Arrays.fill(eyes, (float) (0.8 * lit));
        watts = 18 * lit;
        boolean falls = fall.age > HANGS;
        hair.heavy = falls ? 9.8 : -1.5;
        rags.heavy = falls ? 9.8 : 4.5;
        hair.wind = falls ? 0.6 : 3;
        hair.wants = rags.wants = falls ? 0.15 : 1;
        blows(hair, 0, 0);
        blows(rags, 0, 0);
    }

    @Override
    void shows(ShooterCast cast, double dt) {
        if (fall != null) {
            leaves(cast);
            // and then she is ash
            ashes += dt * 46 * (figure.gone > 0.02 && figure.gone < 0.9 ? 1 : 0);
            double[] m = fall.middle(new double[3]);
            for (; ashes >= 1; ashes--) {
                double a = any.nextDouble() * 2 * Math.PI, r = 0.55 * any.nextDouble();
                cast.dust.cloud(m[0] + r * Math.sin(a), m[1] + 0.25 * any.nextDouble(), m[2] + r * Math.cos(a), 0.12 * Math.sin(a), 0.10 + 0.15 * any.nextDouble(), 0.12 * Math.cos(a), 0.08, 0.40, 0.30, ASH, 1.0 + 0.8 * any.nextDouble());
            }
            return;
        }
        if (screamed < 0) {
            out = false;
            if (breath > 0.1) {
                // what she breathes in comes to her out of the air
                double k = breath * (1 - figure.gone);
                cast.scene.streaks.ball(mouth[0] + way[0] * 0.05, mouth[1] + way[1] * 0.05, mouth[2] + way[2] * 0.05, 0.22 * k, 0.10 * k, 0.20 * k, 0.36 * k);
                for (int i = 0; i < 9; i++) {
                    double t = (time * 0.9 + i * 0.37) % 1, a = i * 2.4 + own, far = 1.5 * (1 - t) * (1 - t) + 0.06, len = 0.05 + 0.26 * (1 - t);
                    double ax = Math.sin(a) * 0.8 + way[0] * 0.7, ay = Math.cos(a * 1.7) * 0.6 + way[1] * 0.7, az = Math.cos(a) * 0.8 + way[2] * 0.7, dim = k * Math.sin(Math.PI * t) * 0.7;
                    cast.scene.streaks.line(mouth[0] + ax * far, mouth[1] + ay * far, mouth[2] + az * far, mouth[0] + ax * (far + len), mouth[1] + ay * (far + len), mouth[2] + az * (far + len), 0.008, 0.30 * dim, 0.60 * dim, 1.1 * dim);
                }
            }
            return;
        }
        if (!out) {
            out = true;
            cast.hear("screams", mouth[0], mouth[1], mouth[2], 1);
            for (int i = 0; i < 18; i++) {
                double a = i * 2 * Math.PI / 18, fast = 5 + 3 * any.nextDouble();
                cast.dust.cloud(x + 1.1 * Math.sin(a), y - 0.35, z + 1.1 * Math.cos(a), fast * Math.sin(a), 0.5, fast * Math.cos(a), 0.25, 1.3, 0.22, ShooterDust.EARTH, 1.2);
            }
        }
        // the scream itself: the first ring is the one that hurts, the others come after it
        for (int i = 0; i < 5; i++) {
            double t = screamed - i * 0.13, r = FAST * t;
            if (t <= 0 || r > FAR) continue;
            double k = Math.pow(1 - r / FAR, 0.8) * (i == 0 ? 1 : 0.42), tilt = 0.10 * Math.sin(i * 2.4 + own), turn = i * 1.9 + own;
            cast.scene.streaks.ring(mouth[0], mouth[1] - 0.35 * r / FAR, mouth[2], Math.sin(turn) * tilt, 1, Math.cos(turn) * tilt, r, i == 0 ? 0.20 : 0.10, 0.45 * k, 0.95 * k, 1.75 * k, own + i);
        }
        // and what comes straight out of her mouth
        for (int i = 0; i < 4; i++) {
            double t = (screamed * 3.6 + i * 0.25) % 1, k = loud * Math.sin(Math.PI * t) * 0.8, far = 0.10 + 1.9 * t;
            cast.scene.streaks.ring(mouth[0] + way[0] * far, mouth[1] + way[1] * far, mouth[2] + way[2] * far, way[0], way[1], way[2], 0.05 + 0.62 * t, 0.30, 0.35 * k, 0.75 * k, 1.35 * k, own + i);
        }
        cast.scene.streaks.ball(mouth[0] + way[0] * 0.06, mouth[1] + way[1] * 0.06, mouth[2] + way[2] * 0.06, 0.34 * loud, 0.35 * loud, 0.70 * loud, 1.25 * loud);
    }

    /** Her light: up out of her mouth, slowly and then faster, with a tail; under the roof it goes out. */
    private void leaves(ShooterCast cast) {
        double t = fall.age / 1.35;
        if (t >= 1) return;
        double up = 0.35 * t + 2.4 * t * t, k = smooth(t * 5) * (1 - smooth((t - 0.6) / 0.4)), sway = 0.10 * Math.sin(t * 9 + own) * t;
        double px = mouth[0] + sway, py = mouth[1] + 0.05 + up, pz = mouth[2] + 0.10 * Math.cos(t * 8) * t;
        if (fall.age > HANGS) {
            // (her mouth has fallen away from under it)
            px = way[0];
            pz = way[2];
            py = way[1] + up;
        } else {
            way[0] = mouth[0];
            way[1] = mouth[1] + 0.05;
            way[2] = mouth[2];
        }
        cast.scene.streaks.ball(px, py, pz, 0.34 * k, 0.22 * k, 0.45 * k, 0.85 * k);
        cast.scene.streaks.ball(px, py, pz, 0.11 * k, 1.5 * k, 2.3 * k, 3.2 * k);
        for (int i = 0; i < 6; i++) {
            double a = i / 6.0, b = (i + 1) / 6.0, dim = k * (1 - a) * 0.8, h = Math.min(up, 0.95);
            cast.scene.streaks.line(px + 0.03 * Math.sin(time * 11 + a * 7), py - h * a, pz, px + 0.03 * Math.sin(time * 11 + b * 7), py - h * b, pz, 0.05 * (1 - a) + 0.01, 0.35 * dim, 0.70 * dim, 1.25 * dim);
        }
    }
}
