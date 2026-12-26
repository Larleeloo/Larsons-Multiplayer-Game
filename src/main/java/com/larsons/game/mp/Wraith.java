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
 * A wraith as one sees it (3D-Modeling, {@code looter_shooter/wraith.py}): a burned thing in black rags that comes in low with its arms swept back, and its cloak spreads from them like
 * wings. It drinks with its mouth wide open, its claws held out to whoever it drinks from, and what it takes runs through the air between them. Beaten, it is torn to smoke.
 */
final class Wraith extends Floater {

    static final class Kin extends Floater.Kin {
        Kin(Model model) {
            super(model, 0.55, Wraith::new);
        }
    }

    private static final int SKIRTS = 5;
    private static final double[] COLD = {0.36, 0.62, 1.0};
    private static final double[] SMOKE = {0.030, 0.030, 0.036};
    private static final float[] EMBER = {0.030f, 0.048f, 0.085f};
    private static final float[][] CLOTHS = {{1, 1, 1}, {1.35f, 1.10f, 0.95f}, {1.05f, 1.15f, 1.35f}};
    /** Until it takes hold, and from one draught to the next, ticks. */
    private static final int HOLDS = 30;
    /** What hangs where: the first bone of each strand, how long its last bone is, how stiff it is. */
    private static final String[] HANGS = {"cloak left 1", "cloak middle 1", "cloak right 1", "wing 1 left 1", "wing 2 left 1", "wing 3 left 1", "wing 1 right 1", "wing 2 right 1", "wing 3 right 1"};
    private static final double[] LAST = {0.28, 0.31, 0.28, 0.30, 0.20, 0.19, 0.30, 0.20, 0.19}, STIFF = {5, 5, 5, 4, 4, 4, 4, 4, 4};

    /** The light in its throat. */
    private final float[] throat = {0, 0, 0};
    private final double[] mouth = new double[3];
    private double drinks, swallows, sweeps, smokes, beat;
    private Random any = new Random();

    Wraith(Bodied.Kin kin, Ground world) {
        super((Kin) kin, world);
        size = 1.05;
        girth = 0.85;
        crown = new double[]{0, 0.17, 0.02};
        under = 0.10;
        stoops = 0.40;
        tips = 0.10;
        about = 0.80;
        bobs = 0.045;
        figure.reach = 2.2f;
        figure.ember = EMBER;
        shines = COLD;
        String[] first = Arrays.copyOf(HANGS, HANGS.length + SKIRTS);
        double[] last = Arrays.copyOf(LAST, first.length), stiff = Arrays.copyOf(STIFF, first.length);
        for (int i = 0; i < SKIRTS; i++) {
            first[HANGS.length + i] = "rag " + (i + 1) + " 1";
            last[HANGS.length + i] = 0.32;
            stiff[HANGS.length + i] = 4;
        }
        rags = new Rags(sk, first, last, stiff);
        rags.ring(HANGS.length, first.length - 1, sk);
        rags.heavy = 5.0;
        rags.keeps = 0.03;
        rags.wind = 3.4;
        rags.spared = 0.35;
        lies = 0.05;
        crumbles = 1.1;
    }

    @Override
    void dresses(Random n) {
        any = new Random(n.nextLong());
        float[] cloth = CLOTHS[n.nextInt(CLOTHS.length)];
        boolean cowl = n.nextInt(100) < 72, shawl = !cowl || n.nextInt(100) < 70, bands = n.nextInt(100) < 60;
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : of.model.parts) {
            float[] tint = switch (p.name) {
                case "Eyes" -> eyes;
                case "Throat" -> throat;
                case "Cowl" -> cowl ? cloth : null;
                case "Shawl" -> shawl ? cloth : null;
                case "Bands" -> bands ? ONE : null;
                case "Cloak", "Shroud" -> cloth;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 1.0f;
        rags.anew();
        Arrays.fill(throat, 0);
        drinks = swallows = sweeps = smokes = beat = 0;
    }

    @Override
    boolean burns() {
        return true;
    }

    @Override
    double shows(double u) {
        return smooth(u * 1.4);
    }

    @Override
    void begins() {
        if (state == Monster.DRAIN) beat = 0;
    }

    @Override
    void bows(double dt) {
        boolean drains = state == Monster.DRAIN;
        double to = drains ? smooth(ticks / (double) HOLDS) : 0;
        drinks += (to - drinks) * Math.min(1, dt * (drains ? 12 : 6));
        sweeps += (smooth(chases) * smooth((speed - 1.2) / 2.2) * (1 - drinks) - sweeps) * Math.min(1, dt * 5);
        // a pull through its whole body each time it takes a draught
        int each = (int) ticks / HOLDS;
        if (drains && ticks >= HOLDS && each != (int) beat) {
            beat = each;
            swallows = 1;
        }
        swallows *= Math.exp(-dt * 5);
        quick = drains ? 11 : state == Monster.FLOWN ? 14 : 5.5;
        // its back is round, its head is held out before it; to drink it leans in
        limbs.turn(limbs.hips, 1, 0, 0, 0.20 * drinks + 0.06 * swallows);
        double round = 0.17 + 0.05 * Math.sin(time * 1.3 + own) - 0.10 * drinks + 0.09 * swallows - 0.08 * sweeps;
        for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], 1, 0, 0, round);
        limbs.turn(limbs.neck, 1, 0, 0, -0.15 - 0.10 * drinks);
    }

    @Override
    void holds(double dt) {
        double w = time * 1.3 + own, flap = Math.sin(w);
        for (int s = 0; s < 2; s++) {
            double lag = Math.sin(w - 0.5 + s * 0.3);
            // held away from it, its claws hanging down
            towards(goes[s], 0.30 + 0.03 * lag, -0.36 + 0.06 * flap, 0.20 + 0.03 * lag, 1);
            turns(s, 0.20, -0.75, 0.62, -0.65, -0.45, -0.30, 1);
            bends[s] = 0.55 + 0.10 * lag;
            // swept back and out as it flies
            towards(goes[s], 0.58, -0.10 + 0.13 * flap, -0.26 - 0.04 * lag, sweeps);
            turns(s, 0.75, -0.15, -0.55, 0.0, -1.0, 0.1, sweeps);
            // held out to whom it drinks from
            double shakes = 0.012 * Math.sin(time * 31 + s * 2);
            towards(goes[s], 0.17 + shakes, 0.13 + 0.03 * lag + shakes, 0.66 - 0.10 * swallows, drinks);
            turns(s, -0.05, 0.42, 0.90, -0.55, -0.75, 0.35, drinks);
            bends[s] += (0.30 + 0.5 * swallows - bends[s]) * drinks;
            if (state == Monster.FLOWN) {
                double by = 1 - smooth(ticks / Monster.FLIES * 1.1 - 0.1);
                towards(goes[s], 0.16, 0.14, 0.62, by);
                turns(s, 0.1, 0.5, 0.8, -0.2, -0.8, 0.4, by);
            } else if (state == Monster.RISE) {
                // it comes up wrapped in itself, and opens
                double u = ticks / (double) Monster.RISES, shut = 1 - smooth((u - 0.45) / 0.3), open = smooth((u - 0.45) / 0.3) * (1 - smooth((u - 0.85) / 0.15));
                towards(goes[s], -0.22, -0.02, 0.24, shut);
                turns(s, -0.5, 0.85, 0.1, -0.2, 0.0, -1.0, shut);
                towards(goes[s], 0.68, 0.24, 0.02, open);
                turns(s, 0.8, 0.5, 0.2, 0.0, 0.1, 1.0, open);
            }
        }
        looks(dt, 0.95, 1.0, -0.6, 0.6);
        double beats = 0.88 + 0.12 * Math.sin(time * 4.3 + own), hurt = since < 0.35 ? 0.4 + 0.6 * smooth(since / 0.35) : 1;
        Arrays.fill(eyes, (float) (beats * hurt * (1 + 0.7 * drinks)));
        Arrays.fill(throat, (float) ((0.75 + 0.6 * swallows) * drinks * hurt));
        watts = (4.5 + 14 * drinks + 8 * swallows) * beats * hurt;
    }

    @Override
    double gapes() {
        // (it is sculpted with its mouth open as wide as it goes)
        return state == Monster.DRAIN ? 0.06 : fall != null ? 0.10 : -0.42 + 0.10 * Math.sin(time * 1.7 + own) + 0.35 * sweeps;
    }

    @Override
    void swings(double dt, double ground) {
        super.swings(dt, ground);
        int h = limbs.head * 16;
        Rags.room(figure.matrix, all[h + 12] + all[h + 4] * 0.10 + all[h + 8] * 0.07, all[h + 13] + all[h + 5] * 0.10 + all[h + 9] * 0.07, all[h + 14] + all[h + 6] * 0.10 + all[h + 10] * 0.07, mouth);
        if (drinks > 0.1) for (int k = 0; k < 3; k++) heart[k] += (mouth[k] - heart[k]) * drinks;
    }

    @Override
    Down downs(double[] where, double hx, double hy, double hz) {
        return new Torn(hx * 0.5 + vx * 0.4, 0.5 + hy * 0.3, hz * 0.5 + vz * 0.4);
    }

    /** It is not a body that falls: what is left hangs there, thrown back, its arms flung out, and goes to smoke. */
    private final class Torn extends Down {
        private final double[] at = {figure.matrix[12], figure.matrix[13], figure.matrix[14]}, goes;
        private final float[] first = last.clone();
        private double low = y;

        Torn(double vx, double vy, double vz) {
            goes = new double[]{vx, vy, vz};
        }

        @Override
        void update(double dt) {
            age += dt;
            for (int k = 0; k < 3; k++) {
                at[k] += goes[k] * dt;
                goes[k] *= Math.exp(-dt * 2.2);
                figure.matrix[12 + k] = (float) at[k];
            }
        }

        @Override
        double lands() {
            return 0;
        }

        @Override
        void into() {
            System.arraycopy(first, 0, pose, 0, pose.length);
            limbs.take(pose);
            double k = smooth(age / 0.30);
            for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], 1, 0, 0, -0.32 * k);
            limbs.turn(limbs.neck, 1, 0, 0, -0.45 * k);
            for (int s = 0; s < 2; s++) {
                double side = s == LEFT ? 1 : -1;
                int a = limbs.arm[s];
                double[] now = limbs.at(limbs.hand[s], new double[3]);
                double tx = limbs.x(a) + side * 0.62, ty = limbs.y(a) + 0.34, tz = limbs.z(a) - 0.12;
                limbs.reach(s, now[0] + (tx - now[0]) * k, now[1] + (ty - now[1]) * k, now[2] + (tz - now[2]) * k, side * 0.6, -0.7, -0.4);
            }
        }

        @Override
        double[] middle(double[] out) {
            out[0] = at[0];
            out[1] = at[1] + 1.15;
            out[2] = at[2];
            return out;
        }

        @Override
        double low() {
            return low - 3;
        }
    }

    @Override
    void dies(double dt) {
        float lit = (float) (1.6 * Math.exp(-fall.age * 4));
        Arrays.fill(throat, lit);
        Arrays.fill(eyes, lit);
        watts = 16 * lit;
    }

    @Override
    void shows(ShooterCast cast, double dt) {
        smokes += dt * (fall != null ? 60 * (1 - figure.gone) : 7 + 9 * sweeps);
        for (; smokes >= 1; smokes--) {
            // smoke comes off the ends of its rags, and out of all of it as it goes
            double up = fall != null ? 1.75 * any.nextDouble() : 0.25 * any.nextDouble(), a = any.nextDouble() * 2 * Math.PI, r = (fall != null ? 0.32 : 0.14) * any.nextDouble();
            double px = figure.matrix[12] + r * Math.sin(a), py = figure.matrix[13] + up, pz = figure.matrix[14] + r * Math.cos(a), out = fall != null ? 0.9 : 0.15;
            cast.dust.cloud(px, py, pz, vx * 0.3 + out * Math.sin(a), 0.25 + 0.3 * any.nextDouble(), vz * 0.3 + out * Math.cos(a), 0.10, fall != null ? 0.55 : 0.34, fall != null ? 0.55 : 0.28, SMOKE, 0.9 + 0.7 * any.nextDouble());
        }
        if (drinks > 0.05 && state == Monster.DRAIN && prey != null) streams(cast);
    }

    /** What it takes from them runs through the air to its mouth, in a rope that wavers, and lumps of light run along it. */
    private void streams(ShooterCast cast) {
        double k = smooth((ticks - HOLDS * 0.5) / (HOLDS * 0.5)) * drinks;
        if (k < 0.02) return;
        cast.ears.keeps(this, "drinks", mouth[0], mouth[1], mouth[2], k * (0.75 + 0.25 * swallows));
        double x0 = prey[0], y0 = prey[1] - 0.42, z0 = prey[2], x1 = mouth[0], y1 = mouth[1], z1 = mouth[2];
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, l = Math.max(0.3, Math.hypot(dx, dz)), sx = dz / l, sz = -dx / l;
        // (it begins a hand's breadth before their breast; whoever it drinks from sees that end of it only faintly)
        x0 += dx / l * 0.28;
        z0 += dz / l * 0.28;
        dx = x1 - x0;
        dz = z1 - z0;
        int n = 16;
        for (int rope = 0; rope < 2; rope++) {
            double px = x0, py = y0, pz = z0;
            for (int i = 1; i <= n; i++) {
                double t = (double) i / n, wide = Math.sin(Math.PI * t) * 0.13, a = t * 9 - time * 7 + rope * Math.PI, lump = Math.pow(0.5 + 0.5 * Math.sin(t * 14 - time * 13 + rope), 3);
                double side = wide * Math.sin(a), up = wide * Math.cos(a) * 0.8 - 0.10 * Math.sin(Math.PI * t);
                double qx = x0 + dx * t + sx * side, qy = y0 + dy * t + up, qz = z0 + dz * t + sz * side, lit = k * (0.35 + 1.1 * lump + 0.7 * swallows) * Math.clamp(cast.far(qx, qy, qz) / 2.5, 0.10, 1);
                cast.scene.streaks.line(px, py, pz, qx, qy, qz, 0.018 + 0.020 * lump, 0.42 * lit, 0.85 * lit, 1.55 * lit);
                px = qx;
                py = qy;
                pz = qz;
            }
        }
        double own = Math.clamp(cast.far(x0, y0, z0) / 2.5, 0.05, 1) * k;
        cast.scene.streaks.ball(x0, y0, z0, 0.16 * k, 0.12 * own, 0.24 * own, 0.45 * own);
        cast.scene.streaks.ball(x1, y1, z1, (0.14 + 0.10 * swallows) * k, 0.25 * k, 0.50 * k, 0.95 * k);
    }
}
