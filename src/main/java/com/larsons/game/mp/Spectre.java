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
 * A spectre as one sees it (3D-Modeling, {@code looter_shooter/spectre.py}): a king's robes with nobody in them. Three lights circle it; before it attacks they gather in front of its breast,
 * and its hands send them off one after another. When it is beaten the robes come down empty, and the crown rolls away.
 */
final class Spectre extends Floater {

    static final class Kin extends Floater.Kin {
        final int crown;

        Kin(Model model) {
            super(model, 0.75, (kin, world) -> new Spectre((Kin) kin, world));
            crown = model.skeleton.bone("crown");
        }

        @Override
        String[] own() {
            return new String[]{"crown"};
        }
    }

    private static final int SKIRTS = 8, ORBS = 3, EACH = 12;
    private static final double[] COLD = {0.34, 0.60, 1.0};
    private static final float[] EMBER = {0.40f, 0.62f, 1.05f};
    private static final float[][] CLOTHS = {{1, 1, 1}, {1.30f, 0.88f, 0.86f}, {0.78f, 1.06f, 0.92f}, {0.74f, 0.70f, 0.66f}};
    /** Where its lights leave it in the rules: so far ahead of its middle, so high over its lowest point. */
    private static final double AHEAD = 0.53, HIGH = 1.56;

    /** Its right hand, by ticks from when it begins to throw: out, up, ahead of its shoulder; which way its fingers point, which way its palm faces; how far they are bent. */
    private static final Course RIGHTS = new Course(
            new double[]{0, 0.16, -0.44, 0.10, 0.1, -0.85, 0.45, -0.5, -0.1, -0.6, 0.6},
            new double[]{16, 0.30, 0.10, 0.16, 0.35, 0.90, 0.20, -0.1, 0.1, 1.0, 0.4},
            new double[]{32, 0.16, 0.12, 0.06, 0.1, 0.95, -0.10, -0.1, 0.1, 1.0, 0.7},
            new double[]{39, -0.02, 0.02, 0.60, 0.0, 0.62, 0.80, 0.0, -0.4, 1.0, 0.0},
            new double[]{50, 0.10, -0.06, 0.30, 0.1, 0.80, 0.40, 0.0, -0.2, 1.0, 0.5},
            new double[]{57, 0.14, 0.08, 0.10, 0.1, 0.95, 0.00, -0.1, 0.1, 1.0, 0.7},
            new double[]{63, -0.02, 0.02, 0.62, 0.0, 0.62, 0.80, 0.0, -0.4, 1.0, 0.0},
            new double[]{78, 0.08, -0.16, 0.42, 0.1, 0.10, 0.90, -0.3, -0.9, 0.2, 0.4});
    /** ... and its left one. */
    private static final Course LEFTS = new Course(
            new double[]{0, -0.02, -0.20, 0.34, -0.3, 0.30, 0.90, 0.0, 1.0, -0.2, 0.5},
            new double[]{18, 0.30, 0.12, 0.18, 0.35, 0.90, 0.20, -0.1, 0.1, 1.0, 0.4},
            new double[]{38, 0.20, 0.06, 0.24, 0.2, 0.90, 0.30, 0.0, 0.0, 1.0, 0.5},
            new double[]{45, 0.16, 0.12, 0.06, 0.1, 0.95, -0.10, -0.1, 0.1, 1.0, 0.7},
            new double[]{51, -0.02, 0.02, 0.62, 0.0, 0.62, 0.80, 0.0, -0.4, 1.0, 0.0},
            new double[]{66, 0.04, -0.14, 0.44, -0.1, 0.20, 0.90, 0.0, 0.9, 0.2, 0.4});

    private final Kin kin;
    private final double[] now = new double[RIGHTS.wide()];
    /** Its lights: where each is in the room, how large it is just now (0: it has been thrown), and since when it has been back. */
    private final double[][] orbs = new double[ORBS][4];
    private double round, thrown = 9, throwing, rings;
    /** Whether its crown has come down. */
    private boolean rang;
    private Pieces falling;
    private Random any = new Random();

    Spectre(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        size = 1.1;
        girth = 0.9;
        crown = new double[]{0, 0.18, 0.01};
        figure.middle = 1.10f;
        figure.reach = 2.2f;
        figure.ember = EMBER;
        shines = COLD;
        String[] first = new String[SKIRTS + 2];
        double[] last = new double[first.length], stiff = new double[first.length];
        for (int i = 0; i < SKIRTS; i++) {
            first[i] = "skirt " + (i + 1) + " 1";
            last[i] = 0.30;
            stiff[i] = 6;
        }
        first[SKIRTS] = "left sleeve 1";
        first[SKIRTS + 1] = "right sleeve 1";
        for (int i = SKIRTS; i < first.length; i++) {
            last[i] = 0.20;
            stiff[i] = 3;
        }
        rags = new Rags(sk, first, last, stiff);
        rags.ring(0, SKIRTS - 1, sk);
        rags.heavy = 7;
        rags.keeps = 0.03;
        rags.wind = 2.2;
        rags.spared = 0.4;
        lies = 1.2;
        crumbles = 1.6;
    }

    @Override
    void dresses(Random n) {
        any = new Random(n.nextLong());
        float[] cloth = CLOTHS[n.nextInt(CLOTHS.length)];
        boolean chain = n.nextInt(100) < 65;
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            if (p.name.equals("Chain") && !chain) continue;
            worn.add(new Figure.Worn(p, p.name.equals("Eyes") ? eyes : p.name.equals("Mantle") || p.name.equals("Collar") ? cloth : ONE, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 1.10f;
        rags.anew();
        falling = null;
        round = n.nextDouble() * 7;
        thrown = 9;
        throwing = rings = 0;
        rang = false;
        for (double[] o : orbs) Arrays.fill(o, 0);
    }

    @Override
    boolean lifts() {
        return false;
    }

    @Override
    double shows(double u) {
        return smooth(u * 1.3);
    }

    @Override
    void bows(double dt) {
        boolean sends = state == Monster.THROW;
        if (was == Monster.THROW && !sends && placed) thrown = 0;
        else thrown += dt;
        throwing = sends ? smooth(ticks / 14) : 1 - smooth(thrown / 0.5);
        // it holds itself like a king: back a little, and its head high
        double back = -0.05 - 0.10 * throwing;
        for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], 1, 0, 0, back * 0.5);
        if (state == Monster.FLOWN) quick = 14;
        else quick = sends ? 18 : 6;
    }

    @Override
    void holds(double dt) {
        double w = time * 0.9 + own;
        // one hand before its breast, open, as if something lay in it; the other low at its side
        towards(goes[LEFT], -0.03 + 0.02 * Math.sin(w), -0.23 + 0.03 * Math.sin(w * 1.3), 0.34 + 0.02 * Math.sin(w * 0.8), 1);
        turns(LEFT, -0.35, 0.28, 0.90, 0.0, 1.0, -0.25, 1);
        towards(goes[RIGHT], 0.17 + 0.02 * Math.sin(w * 1.1 + 1), -0.46 + 0.02 * Math.sin(w), 0.06 + 0.04 * Math.sin(w * 0.7), 1);
        turns(RIGHT, 0.10, -0.90, 0.35, -0.6, -0.1, -0.7, 1);
        bends[LEFT] = 0.45;
        bends[RIGHT] = 0.75;
        // after somebody: that one trails, and the open one goes ahead
        double k = smooth(chases);
        towards(goes[RIGHT], 0.26, -0.40, -0.14, 0.8 * k);
        towards(goes[LEFT], 0.02, -0.12, 0.42, 0.7 * k);
        if (state == Monster.THROW || thrown < 0.6) {
            double t = state == Monster.THROW ? ticks : Monster.THROWS + (ORBS - 1) * EACH + thrown * 60;
            for (int s = 0; s < 2; s++) {
                (s == LEFT ? LEFTS : RIGHTS).at(t, now);
                double by = state == Monster.THROW ? smooth(ticks / 8) : 1 - smooth(thrown / 0.6);
                towards(goes[s], now[0], now[1], now[2], by);
                turns(s, now[3], now[4], now[5], now[6], now[7], now[8], by);
                bends[s] += (now[9] - bends[s]) * by;
            }
        } else if (state == Monster.FLOWN) {
            double by = 1 - smooth(ticks / Monster.FLIES * 1.1 - 0.1);
            for (int s = 0; s < 2; s++) {
                towards(goes[s], 0.10, 0.12, 0.48, by);
                turns(s, 0.2, 0.5, 0.8, -0.3, -0.7, 0.4, by);
            }
        } else if (state == Monster.RISE) {
            // up it comes with its arms spread
            double by = 1 - smooth(ticks / Monster.RISES * 1.6 - 0.6);
            for (int s = 0; s < 2; s++) {
                towards(goes[s], 0.42, 0.06, 0.10, by);
                turns(s, 0.8, 0.5, 0.2, 0.0, 0.5, 0.8, by);
            }
        }
        looks(dt, 0.9, 0.9, -0.5, 0.55);
        limbs.turn(limbs.head, 1, 0, 0, -0.04);
        glows(dt);
        circles(dt);
    }

    /** What it sees with: brighter while it gathers its lights. */
    private void glows(double dt) {
        double hurt = since < 0.4 ? 0.45 + 0.55 * smooth(since / 0.4) : 1, beat = 0.90 + 0.10 * Math.sin(time * 3.3 + own);
        Arrays.fill(eyes, (float) (beat * hurt * (1 + 0.8 * throwing)));
    }

    /** Its lights go round it; before it throws they come to where they leave from, one behind the other. */
    private void circles(double dt) {
        round += dt * (1.7 + 1.6 * throwing);
        double lit = 0, floor = y, c = Math.cos(yaw), s = Math.sin(yaw);
        for (int i = 0; i < ORBS; i++) {
            double[] o = orbs[i];
            double left = (Monster.THROWS + i * EACH) - ticks, a = round + i * 2 * Math.PI / ORBS;
            boolean gone = state == Monster.THROW && left <= 1;
            o[3] = gone ? 0 : Math.min(1, o[3] + dt * (state == Monster.THROW ? 0 : placed ? 0.8 : 3));
            double r = 0.66 + 0.05 * Math.sin(a * 2 + own), px = x + r * Math.sin(a), pz = z + r * Math.cos(a), py = floor + 1.00 + 0.16 * Math.sin(a * 1.5 + i * 2.1 + own) + (sank + under);
            if (state == Monster.THROW) {
                // (each has its own time to be there)
                double by = smooth(1 - (left - 2) / 26.0), wide = 0.26 * (1 - by);
                double tx = x + AHEAD * s + wide * c * (i - 1), tz = z + AHEAD * c - wide * s * (i - 1), ty = floor + HIGH + 0.10 * (1 - by);
                double near = smooth(ticks / 22.0);
                tx += (px - tx) * 0.25 * (1 - by);
                tz += (pz - tz) * 0.25 * (1 - by);
                px += (tx - px) * near;
                pz += (tz - pz) * near;
                py += (ty - py) * near;
            }
            double k = placed && o[3] > 0.02 ? 1 - Math.exp(-dt * 16) : 1;
            towards(o, px, py, pz, k);
            lit += o[3];
        }
        watts = (4 + 5 * lit) * (1 + 0.7 * throwing);
    }

    @Override
    Down downs(double[] where, double hx, double hy, double hz) {
        falling = new Pieces(limbs, figure.matrix, world.rays);
        falling.piece(kin.crown, 0.5, 0.012, new double[]{0, 0, 0.12}, new double[]{0.10, 0, -0.06}, new double[]{-0.10, 0, -0.06}, new double[]{0, 0.18, 0.12, 0.004}, new double[]{0.08, 0.14, -0.08, 0.004}, new double[]{-0.08, 0.14, -0.08, 0.004});
        falling.thrown(vx * 0.7 + hx * 0.4, 1.4, vz * 0.7 + hz * 0.4, where, hx * 0.5, hy * 0.5, hz * 0.5, 1.4, any);
        return super.downs(where, hx * 0.8, hy * 0.8, hz * 0.8);
    }

    @Override
    void dies(double dt) {
        falling.update(dt);
        falling.into();
        if (!rang && falling.lands() > 0.8) {
            rang = true;
            rings = Math.min(1, 0.4 + falling.lands() / 5);
        }
        // its lights fly apart and go out
        double lit = 0;
        for (double[] o : orbs) {
            double dx = o[0] - x, dz = o[2] - z, l = Math.max(0.1, Math.hypot(dx, dz));
            o[0] += dx / l * 2.2 * dt;
            o[1] += 0.7 * dt;
            o[2] += dz / l * 2.2 * dt;
            o[3] = Math.max(0, o[3] - dt * 2.2);
            lit += o[3];
        }
        watts = 9 * lit;
    }

    @Override
    void shows(ShooterCast cast, double dt) {
        for (int i = 0; i < ORBS; i++) {
            double[] o = orbs[i];
            if (o[3] < 0.02) continue;
            double k = o[3] * (1 - figure.gone) * (0.92 + 0.08 * Math.sin(time * 9 + i * 2)), wide = 0.10 + 0.03 * throwing;
            cast.scene.streaks.ball(o[0], o[1], o[2], wide * 2.6 * k, 0.16 * k, 0.32 * k, 0.70 * k);
            cast.scene.streaks.ball(o[0], o[1], o[2], wide * k, 1.7 * k, 2.4 * k, 3.4 * k);
            if (state == Monster.THROW || fall != null) continue;
            // and draw a tail behind them
            double r = Math.hypot(o[0] - x, o[2] - z), a = Math.atan2(o[0] - x, o[2] - z), px = o[0], pz = o[2];
            for (int j = 1; j <= 5; j++) {
                double b = a - 0.11 * j, qx = x + r * Math.sin(b), qz = z + r * Math.cos(b), dim = k * (1 - j / 6.0);
                cast.scene.streaks.line(px, o[1] - 0.012 * (j - 1), pz, qx, o[1] - 0.012 * j, qz, 0.045 * (1 - j / 7.0), 0.30 * dim, 0.55 * dim, 1.05 * dim);
                px = qx;
                pz = qz;
            }
        }
        if (rings > 0) {
            double[] m = falling.middle(new double[3]);
            cast.hear("crown", m[0], m[1], m[2], rings);
        }
        rings = 0;
    }
}
