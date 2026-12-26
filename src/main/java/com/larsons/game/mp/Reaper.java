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
 * The Pale Reaper as one sees it (3D-Modeling, {@code looter_shooter/reaper.py}): a hood three times as high up as a man's head, a skull and a cold light deep in it, and a scythe whose blade
 * is longer than two men. The light in the hood flares up as long as the scythe is up: that is where to shoot. Whatever its body does, its head stays where the rules have it.
 */
final class Reaper extends Floater {

    static final class Kin extends Floater.Kin {
        final int scythe, skull, jaw;

        Kin(Model model) {
            super(model, 0.7, (kin, world) -> new Reaper((Kin) kin, world));
            scythe = model.skeleton.bone("scythe");
            skull = model.skeleton.bone("skull");
            jaw = model.skeleton.bone("jaw");
        }

        @Override
        String[] own() {
            return new String[]{"scythe", "skull", "jaw"};
        }
    }

    /** How large it is against a man, and its hands against his. */
    private static final double LARGE = 2.65, HANDS = 4.3;
    /** Along its scythe from the middle of the haft: the spike at its foot, and where the blade begins, metres; how thick the haft is, to its middle. */
    private static final double FOOT = -2.42, ROOT = 2.40, THICK = 0.035;
    /** For how long light hangs in the air where its blade went, seconds. */
    private static final double HANGS_THERE = 0.19;
    /** Points along the edge of the blade, from its root to its tip: how far up along the haft, and how far out. */
    private static final double[][] EDGE = {{1.99, 0.43}, {2.15, 1.20}, {2.00, 1.96}, {1.57, 2.70}, {1.18, 3.37}};
    /** Where the rules have the middle of its head: over its lowest point, and ahead; how far over the ground its lowest point is. */
    private static final double HIGH = 4.42, AHEAD = 0.42, FLOATS = 0.30;
    /** How long what it does takes, in ticks, as the rules have it. */
    private static final int SWEEPS = 66, BACK = 44, REAPS = 62, STUCK = 66, FANS = 54, SINKS = 40, COMES = 44;
    /** How long before its blow one hears the scythe, ticks: the sound is at its loudest just then. */
    private static final int COMES_BY = 30;
    /** What hangs from it: nine strands of its coat, two sleeves, the point of its hood, the hourglass at its belt. */
    private static final int SKIRTS = 9;
    private static final double HANGS = 1.7;
    private static final double[] COLD = {0.42, 0.72, 1.0};
    private static final float[] EMBER = {0.03f, 0.05f, 0.09f};

    /**
     * What it does with its scythe, by ticks: how much of it is that rather than carrying it; where the middle of the haft is; which way the haft points (from ahead to its left, and down), and
     * how the blade is rolled about it (0: it leads to its left, a quarter round: up, half round: to its right); how far up the haft its right and its left hand are; how far it leans ahead, and
     * turns to its left.
     */
    private static final double[][] FIRST = {
            {0, 0, -1.42, 2.62, 0.35, 0, -1.46, 0.42, 0.42, -0.80, 0, 0},
            {18, 0.7, -1.50, 2.90, 0.30, -0.70, -0.90, 0.35, 0.10, -1.20, -0.05, -0.35},
            {38, 1, -1.80, 2.50, -0.50, -1.75, -0.05, 0.05, -0.30, -1.60, 0.05, -0.95},
            {54, 1, -1.75, 2.45, -0.75, -2.05, 0.06, 0, -0.35, -1.60, 0.10, -1.12},
            {60, 1, -1.50, 2.40, 0.10, -1.65, 0.10, 0, -0.40, -1.65, 0.16, -0.75},
            {66, 1, -0.20, 2.35, 2.00, -0.25, 0.14, 0, -0.50, -1.70, 0.22, 0.25},
            {72, 1, 1.50, 2.40, 1.20, 1.15, 0.10, 0, -0.50, -1.70, 0.14, 0.95},
            {80, 1, 1.75, 2.55, 0.20, 1.85, 0, 0.05, -0.40, -1.60, 0.06, 1.15},
            {96, 0.95, 1.60, 2.70, 0.10, 1.90, -0.20, 0.20, -0.20, -1.40, 0.02, 0.95},
            {116, 0.5, 0.20, 3.00, 0.70, 0.90, -1.00, 0.40, 0.20, -1.10, 0, 0.35},
            {136, 0, -1.42, 2.62, 0.35, 0, -1.46, 0.42, 0.42, -0.80, 0, 0}};
    private static final double[][] OVER = {
            {24, 1, 1.75, 2.50, -0.20, 1.95, 0, 1.60, -0.40, -1.60, 0.06, 1.18},
            {33, 1, 1.70, 2.45, -0.40, 2.00, 0.06, Math.PI, -0.40, -1.60, 0.10, 1.20},
            {38, 1, 1.50, 2.40, 0.20, 1.60, 0.10, Math.PI, -0.45, -1.65, 0.16, 0.80},
            {44, 1, 0.20, 2.35, 2.00, 0.25, 0.14, Math.PI, -0.50, -1.70, 0.22, -0.20},
            {50, 1, -1.50, 2.40, 1.20, -1.15, 0.10, Math.PI, -0.50, -1.70, 0.14, -0.90},
            {58, 1, -1.75, 2.55, 0.20, -1.85, 0, Math.PI, -0.40, -1.60, 0.06, -1.10},
            {74, 0.9, -1.70, 2.70, 0.10, -1.60, -0.30, 2.20, -0.20, -1.40, 0.02, -0.80},
            {104, 0, -1.42, 2.62, 0.35, 0, -1.46, 0.42, 0.42, -0.80, 0, 0}};
    private static final double[][] AGAIN = {
            {24, 1, -1.80, 2.50, -0.40, -1.95, 0, 1.60, -0.35, -1.60, 0.06, -1.12},
            {33, 1, -1.75, 2.45, -0.70, -2.05, 0.06, 0, -0.35, -1.60, 0.10, -1.12}};
    private static final double[][] RISEN = {
            {0, 1, -1.80, 2.50, -0.50, -1.75, -0.05, 0.05, -0.30, -1.60, 0.05, -0.95},
            {28, 1, -1.75, 2.45, -0.75, -2.08, 0.06, 0, -0.35, -1.60, 0.10, -1.14}};
    /** Its three sweeps, one after the other, each beginning as the blow before it falls; and the one it comes up out of the ground with. */
    private static final Course[] SWEEP = {
            new Course(FIRST), new Course(joined(part(FIRST, 4, 8, -SWEEPS), OVER)),
            new Course(joined(joined(part(OVER, 2, 6, -BACK), AGAIN), part(FIRST, 4, 11, BACK - SWEEPS))),
            new Course(joined(RISEN, part(FIRST, 4, 11, BACK - SWEEPS)))};
    private static final Course REAP = new Course(
            new double[]{0, 0, -1.42, 2.62, 0.35, 0, -1.46, 0.42, 0.42, -0.80, 0, 0},
            new double[]{14, 0.8, -0.90, 3.30, 0.50, 0, -1.65, -0.60, 0, -1.30, -0.05, -0.10},
            new double[]{34, 1, -0.58, 5.30, 0.15, 0, -2.20, -1.5708, -0.90, -1.70, -0.16, -0.06},
            new double[]{52, 1, -0.56, 5.35, -0.10, 0, -2.50, -1.5708, -0.95, -1.75, -0.24, -0.04},
            new double[]{56, 1, -0.54, 5.25, 0.20, 0, -2.25, -1.5708, -1.05, -1.80, -0.14, 0},
            new double[]{62, 1, -0.25, 2.75, 2.90, 0, 0.08, -1.5708, -1.50, -2.10, 0.42, 0.12},
            new double[]{70, 1, -0.25, 2.70, 2.92, 0, 0.10, -1.5708, -1.50, -2.10, 0.40, 0.12},
            new double[]{84, 1, -0.25, 2.70, 2.92, 0, 0.10, -1.5708, -1.50, -2.10, 0.36, 0.10},
            new double[]{91, 1, -0.25, 2.78, 2.82, 0, 0.05, -1.5708, -1.50, -2.10, 0.20, 0.04},
            new double[]{98, 1, -0.25, 2.70, 2.92, 0, 0.10, -1.5708, -1.50, -2.10, 0.37, 0.12},
            new double[]{107, 1, -0.25, 2.82, 2.76, 0, 0.02, -1.5708, -1.50, -2.10, 0.14, 0},
            new double[]{114, 1, -0.25, 2.72, 2.90, 0, 0.09, -1.5708, -1.50, -2.10, 0.36, 0.12},
            new double[]{122, 1, -0.32, 3.20, 2.10, 0, -0.45, -1.5708, -1.20, -2.00, 0.08, 0},
            new double[]{140, 0.8, -0.80, 3.20, 1.00, 0, -1.20, -0.80, -0.20, -1.40, 0, 0},
            new double[]{166, 0, -1.42, 2.62, 0.35, 0, -1.46, 0.42, 0.42, -0.80, 0, 0});
    private static final Course ROARS = new Course(
            new double[]{0, 0, -1.42, 2.62, 0.35, 0, -1.46, 0.42, 0.42, -0.80, 0, 0},
            new double[]{16, 0.8, -1.20, 2.50, 0.50, 0, -1.50, 0.42, 0.42, -0.80, 0.28, -0.10},
            new double[]{34, 1, -1.95, 3.90, 0.10, -0.90, -1.15, 0.20, 0.10, -0.80, -0.30, -0.15},
            new double[]{78, 1, -2.00, 3.95, 0.05, -0.95, -1.10, 0.20, 0.10, -0.80, -0.34, -0.15},
            new double[]{104, 0, -1.42, 2.62, 0.35, 0, -1.46, 0.42, 0.42, -0.80, 0, 0});
    private static final Course DOWN = new Course(
            new double[]{0, 0, -1.42, 2.62, 0.35, 0, -1.46, 0.42, 0.42, -0.80, 0, 0},
            new double[]{16, 1, -0.50, 3.50, 0.95, 0, -1.55, 0, 0, -1.10, 0.02, 0},
            new double[]{40, 1, -0.45, 3.60, 0.95, 0, -1.57, 0, 0, -1.10, 0.10, 0});
    private static final Course UP = new Course(
            new double[]{0, 1, -0.45, 3.60, 0.95, 0, -1.57, 0, 0, -1.10, 0.16, 0},
            new double[]{100, 1, -0.45, 3.60, 0.95, 0, -1.57, 0, 0, -1.10, 0.14, 0},
            new double[]{150, 0, -1.42, 2.62, 0.35, 0, -1.46, 0.42, 0.42, -0.80, 0, 0});
    private static final Course COMING = new Course(
            new double[]{0, 1, -1.00, 3.40, 0.40, 0, -1.50, 0.10, 0.20, -1.20, 0.10, 0},
            new double[]{22, 1, -1.50, 2.90, 0.10, -0.90, -0.70, 0.10, -0.10, -1.40, 0.05, -0.50},
            new double[]{44, 1, -1.80, 2.50, -0.50, -1.75, -0.05, 0.05, -0.30, -1.60, 0.05, -0.95});
    /** Its left hand as it gathers cold fire and flings it: out, up and ahead of its shoulder; which way its fingers point, which way its palm faces; how far they are bent. */
    private static final Course FLINGS = new Course(
            new double[]{0, 0.30, -0.75, 0.95, 0, 0.30, 0.95, 0, 1, -0.2, 0.5},
            new double[]{16, 0.95, 0.15, 0.55, 0.5, 0.8, 0.3, -0.1, 0.4, 1, 0.35},
            new double[]{34, -0.55, -0.35, 0.95, -0.8, 0.3, 0.5, 0, 1, 0.1, 0.5},
            new double[]{46, -0.95, -0.75, 0.75, -0.9, 0.1, 0.4, 0, 1, 0, 0.5},
            new double[]{54, -0.70, -1.15, 1.00, -0.3, 0, 1, 0.5, 0.6, 0.5, 0.15},
            new double[]{61, 0.45, -0.65, 1.35, 0.4, 0.2, 0.9, 0.3, -0.4, 0.9, 0},
            new double[]{71, 1.35, -0.10, 0.50, 0.9, 0.3, 0.2, 0.1, -0.3, 0.95, 0.1},
            new double[]{98, 0.30, -0.75, 0.95, 0, 0.30, 0.95, 0, 1, -0.2, 0.5});

    private static double[][] part(double[][] rows, int from, int to, double later) {
        double[][] out = new double[to - from][];
        for (int i = from; i < to; i++) {
            out[i - from] = rows[i].clone();
            out[i - from][0] += later;
        }
        return out;
    }

    private static double[][] joined(double[][] a, double[][] b) {
        double[][] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private final Kin kin;
    private final Held scythe;
    private final float[] halo = {0, 0, 0}, edge = {0, 0, 0}, sand = {1, 1, 1};
    /** What it does with its scythe, and how far into that it is, ticks; how many blows of a row are still to come after this one. */
    private Course does;
    private double swung;
    private int blow, more, lost;
    private boolean below;
    /** Where the scythe is and how it is held ({@link #FIRST}, without the share), how much of its left hand is on it; what that was as something new began, and how much of that is still there. */
    private final double[] now = new double[11], held = new double[11], had = new double[11], wants = new double[11], next = new double[10];
    private double mixes;
    /** How bright the light in its hood is, how bright the edge of the blade; whether one begins to hear the blade come just now, and for how long the ground has been open since it struck. */
    private double open, sharp, flung = 9, split = 9, roared = 9, mist, ashes;
    private boolean heard, comes;
    private final double[] tip = new double[3], face = new double[3], crack = new double[3], fist = new double[3];
    /** The edge of its blade over the last moments: when, and each of its points in the room. */
    private final double[][] swept = new double[28][1 + 3 * EDGE.length];
    private final double[] from = new double[3 * EDGE.length], to = new double[3 * EDGE.length];
    private int sweeps;
    private Pieces falling;
    private double rolls, rings;
    private Random any = new Random();

    Reaper(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        size = LARGE;
        girth = 2.4;
        crown = new double[]{0, 0.463, 0.043};
        figure.ember = EMBER;
        shines = COLD;
        scythe = new Held(limbs, kin.scythe, FOOT, ROOT);
        String[] first = new String[SKIRTS + 4];
        double[] last = new double[first.length], stiff = new double[first.length];
        for (int i = 0; i < SKIRTS; i++) {
            first[i] = "skirt " + (i + 1) + " 1";
            last[i] = 0.70;
            stiff[i] = 12;
        }
        System.arraycopy(new String[]{"left sleeve 1", "right sleeve 1", "cowl 1", "glass 1"}, 0, first, SKIRTS, 4);
        System.arraycopy(new double[]{0.60, 0.60, 0.45, 0.38}, 0, last, SKIRTS, 4);
        System.arraycopy(new double[]{1.5, 1.5, 18, 3}, 0, stiff, SKIRTS, 4);
        rags = new Rags(sk, first, last, stiff);
        rags.ring(0, SKIRTS - 1, sk);
        rags.keeps = 0.05;
        rags.wind = 2.4;
        rags.spared = 0.25;
        under = 0;
        bobs = 0.07;
        deep = 6.5;
        stoops = 0.10;
        tips = 0.045;
        about = 0;
        lies = HANGS + 1.5;
        crumbles = 1.8;
    }

    @Override
    void dresses(Random n) {
        any = new Random(n.nextLong());
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            worn.add(new Figure.Worn(p, switch (p.name) {
                case "Eyes" -> eyes;
                case "Halo" -> halo;
                case "Edge" -> edge;
                case "Sand" -> sand;
                default -> ONE;
            }, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 2.7f;
        figure.reach = 7.5f;
        rags.anew();
        rags.heavy = 8;
        rags.wants = 1;
        scythe.anew();
        does = null;
        falling = null;
        swung = open = sharp = mixes = mist = ashes = rolls = rings = 0;
        flung = split = roared = 9;
        heard = comes = below = false;
        sweeps = blow = more = lost = 0;
        Arrays.fill(now, 0);
    }

    // ------------------------------------------------------------------------------------------------ what it does

    /** So many ticks to begin something, and fewer the angrier it is. */
    private double ready(int ticks) {
        return Math.round(ticks * (1 - 0.07 * lost));
    }

    @Override
    void begins() {
        lost = health > 0.75 ? 0 : health > 0.5 ? 1 : health > 0.25 ? 2 : 3;
        Course c = switch (state) {
            case Monster.SWEEP -> SWEEP[was == Monster.EMERGE ? 3 : 0];
            case Monster.REAP -> REAP;
            case Monster.ROAR -> ROARS;
            case Monster.SINK -> DOWN;
            case Monster.RISE -> UP;
            case Monster.EMERGE -> COMING;
            default -> null;
        };
        if (state == Monster.ROAR) roared = 0;
        if (was == Monster.THROW) flung = 0;
        if (c == null) return;
        if (state == Monster.SWEEP) {
            below = was == Monster.EMERGE;
            more = below || lost == 0 ? 0 : lost == 3 ? 2 : 1;
        }
        // (from below it comes as it is to be)
        if (placed && state != Monster.EMERGE) {
            System.arraycopy(now, 0, had, 0, had.length);
            mixes = 1;
        }
        does = c;
        swung = blow = 0;
    }

    /** Where it is in what it does with its scythe. */
    private void goes(double dt) {
        double before = swung, first = below ? BACK : SWEEPS, all = state == Monster.REAP ? ready(REAPS) : below ? BACK : ready(SWEEPS);
        heard = false;
        if (does == null) return;
        if (state == Monster.SWEEP) {
            // one blow after the other: which of them it is, and how far into that
            double t = ticks;
            int n = 0;
            if (t < all) t *= first / all;
            else {
                for (t -= all; n < more; t -= BACK) {
                    n++;
                    if (t < BACK) break;
                }
                if (n == 0) t += first;
                else if (t >= BACK && n == more) t = Math.min(t, BACK + 20);
            }
            if (n > blow) {
                blow = n;
                does = SWEEP[n];
                before = 0;
            }
            swung = Math.max(t, before);
        } else if (state == Monster.REAP) {
            swung = Math.max(swung, ticks < all ? ticks * REAPS / all : REAPS + ticks - all);
            if (before < REAPS && swung >= REAPS) split = 0;
        } else if (state == Monster.ROAR || state == Monster.SINK || state == Monster.UNDER || state == Monster.EMERGE || state == Monster.RISE) {
            swung = Math.max(swung, ticks);
        } else {
            swung += dt * 60;
        }
        if (state == Monster.SWEEP || state == Monster.REAP) {
            // (one hears the blade come before it is there)
            double falls = does == REAP ? REAPS : blow > 0 ? BACK : first, from = falls - COMES_BY * (blow > 0 ? 1 : falls / all);
            heard = before < from && swung >= from;
        }
        if (swung >= does.lasts && state != Monster.UNDER && state != Monster.EMERGE && state != Monster.SINK) does = null;
    }

    @Override
    double up() {
        return switch (state) {
            case Monster.RISE -> smooth(ticks / 124);
            case Monster.SINK -> 1 - smooth(ticks / SINKS);
            case Monster.UNDER -> 0;
            case Monster.EMERGE -> smooth(ticks / (COMES - 5));
            default -> 1;
        };
    }

    @Override
    void bows(double dt) {
        goes(dt);
        flung += dt;
        split += dt;
        roared += dt;
        quick = state == Monster.THROW || flung < 0.5 ? 22 : 5;
        // how it carries its scythe: upright at its side, and let back as it goes
        double k = smooth(chases), sway = Math.sin(time * 0.9 + own);
        Arrays.fill(wants, 0);
        double[] own = {limbs.x(limbs.arm[RIGHT]) - 0.62 - 0.30 * throwing(), limbs.y(limbs.arm[RIGHT]) - 1.12 + 0.05 * sway, limbs.z(limbs.arm[RIGHT]) + 0.34 - 0.20 * k,
                0.05 * sway, -1.46 - 0.34 * k + 0.02 * sway, 0.42 + 0.06 * sway, 0.42, -0.80, 0, -0.10 * throwing()};
        double w = 0;
        if (does != null) {
            does.at(swung, held);
            w = held[0];
        }
        for (int i = 0; i < 10; i++) wants[i] = own[i] + (held[i + 1] - own[i]) * w;
        wants[10] = does == null || does == ROARS ? 0 : smooth(w * 1.6 - 0.4);
        mixes = Math.max(0, mixes - dt / 0.22);
        double had = smooth(mixes);
        for (int i = 0; i < 11; i++) now[i] = wants[i] + (this.had[i] - wants[i]) * had;
        // its body turns and leans with it
        double lean = now[8], twist = now[9], c = Math.cos(twist), s = Math.sin(twist);
        limbs.turn(limbs.hips, 0, 1, 0, twist * 0.34);
        for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], 0, 1, 0, twist * 0.22);
        limbs.turn(limbs.hips, c, 0, -s, lean * 0.40);
        for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], c, 0, -s, lean * 0.20);
        limbs.turn(limbs.neck, 0, 1, 0, -twist * 0.60);
        limbs.turn(limbs.head, 0, 1, 0, -twist * 0.40);
        limbs.turn(limbs.neck, 1, 0, 0, -lean * 0.8);
        lights(dt);
    }

    /** How much it is about to fling something, 0 to 1. */
    private double throwing() {
        return state == Monster.THROW ? smooth(ticks / 14) : 1 - smooth((flung - 0.35) / 0.4);
    }

    /** The light in its hood is up as long as its scythe is; the edge of the blade lights up toward the blow. */
    private void lights(double dt) {
        boolean swings = state == Monster.SWEEP || state == Monster.REAP;
        double to = switch (state) {
            case Monster.SWEEP, Monster.REAP -> 1;
            case Monster.ROAR -> ticks > 26 && ticks < 84 ? 1.25 : 0.4;
            case Monster.THROW -> 0.30;
            case Monster.RISE -> 0.16 * smooth((ticks - 96) / 20);
            case Monster.UNDER, Monster.DAZED -> state == Monster.DAZED ? 1 : 0;
            default -> 0.13;
        };
        open += (to - open) * (1 - Math.exp(-dt * (to > open ? 9 : 4)));
        double lit = !swings ? 0.05 : state == Monster.REAP && ticks > ready(REAPS) + 8 ? 0.35 : 0.30 + 0.9 * smooth(ticks / 50);
        sharp += (lit - sharp) * (1 - Math.exp(-dt * (lit > sharp ? 8 : 5)));
        double beat = 0.90 + 0.06 * Math.sin(time * 5.1 + own) + 0.04 * Math.sin(time * 13.7 + own * 2), hurt = since < 0.25 ? 0.62 + 0.38 * since / 0.25 : 1;
        Arrays.fill(halo, (float) (open * beat * hurt));
        Arrays.fill(eyes, (float) ((0.75 + 0.55 * open) * hurt * (state == Monster.RISE ? smooth((ticks - 84) / 24) : 1)));
        Arrays.fill(edge, (float) (sharp * (0.92 + 0.08 * Math.sin(time * 19))));
        Arrays.fill(sand, (float) (0.85 + 0.15 * Math.sin(time * 2.3 + own)));
        watts = (26 + 190 * open) * hurt * smooth(up() * 2 - 0.9);
    }

    @Override
    void holds(double dt) {
        double w = time * 0.8 + own, k = smooth(chases);
        // its free hand: half raised, open, as if it asked one to come; and stretched out toward whom it is after
        towards(goes[LEFT], 0.34 + 0.05 * Math.sin(w), -0.80 + 0.07 * Math.sin(w * 1.3), 0.95 + 0.05 * Math.sin(w * 0.7), 1);
        turns(LEFT, -0.10, 0.35 + 0.10 * Math.sin(w), 0.95, 0.10, 1, -0.30, 1);
        bends[LEFT] = 0.55 + 0.20 * Math.sin(w * 1.7);
        towards(goes[LEFT], 0.12, -0.42, 1.40, 0.8 * k);
        turns(LEFT, -0.05, 0.10, 1, 0, -1, 0.25, 0.8 * k);
        towards(goes[RIGHT], 0.55, -0.80, 0.35, 1);
        turns(RIGHT, 0, 0, 1, -1, 0, 0, 1);
        bends[RIGHT] = 0.5;
        if (state == Monster.THROW || flung < 0.75) {
            double all = ready(FANS), t = state == Monster.THROW ? Math.min(FANS, ticks * FANS / all) : FANS + flung * 60;
            FLINGS.at(t, next);
            double by = state == Monster.THROW ? smooth(ticks / 10) : 1 - smooth((flung - 0.25) / 0.5);
            towards(goes[LEFT], next[0], next[1], next[2], by);
            turns(LEFT, next[3], next[4], next[5], next[6], next[7], next[8], by);
            bends[LEFT] += (next[9] - bends[LEFT]) * by;
        } else if (state == Monster.ROAR) {
            double by = smooth((ticks - 14) / 20) * (1 - smooth((ticks - 78) / 22));
            towards(goes[LEFT], 1.30, 0.45 + 0.02 * Math.sin(time * 31), 0.35, by);
            turns(LEFT, 0.75, 0.65, 0.1, 0, 0.1, 1, by);
            bends[LEFT] += (0.35 - bends[LEFT]) * by;
        }
        double bowed = state == Monster.RISE ? 1 - smooth((ticks - 92) / 30) : 0, roars = state == Monster.ROAR ? smooth((ticks - 18) / 16) * (1 - smooth((ticks - 78) / 20)) : 0;
        looks(dt, 0.92 * (1 - bowed) * (1 - 0.7 * roars), 1.1, -0.72, 0.45);
        limbs.turn(limbs.neck, 1, 0, 0, 0.50 * bowed - 0.22 * roars);
        limbs.turn(limbs.head, 1, 0, 0, 0.28 * bowed - 0.22 * roars + 0.012 * roars * Math.sin(time * 43));
        // whatever it does, its head is where one has to shoot
        double[] m = Limbs.rotate(limbs.turn(limbs.head, new double[4]), crown[0], crown[1], crown[2], new double[3]);
        limbs.move(limbs.hips, 0.04 * Math.sin(w * 0.9) - m[0] - limbs.x(limbs.head), HIGH - m[1] - limbs.y(limbs.head), AHEAD - m[2] - limbs.z(limbs.head));
    }

    @Override
    void takes(double dt) {
        double cf = Math.cos(now[3]), sf = Math.sin(now[3]), cs = Math.cos(now[4]), ss = Math.sin(now[4]), cr = Math.cos(now[5]), sr = Math.sin(now[5]);
        double[] h = {sf * cs, -ss, cf * cs}, b = {cr * cf + sr * sf * ss, sr * cs, sr * cf * ss - cr * sf}, at = {now[0], now[1], now[2]};
        // no farther off than its arms are long
        for (int i = 0; i < 4; i++) {
            for (int s = 0; s < 2; s++) {
                double share = s == RIGHT ? 1 : now[10], along = now[s == RIGHT ? 6 : 7];
                int a = limbs.arm[s];
                double dx = at[0] + h[0] * along - limbs.x(a), dy = at[1] + h[1] * along - limbs.y(a), dz = at[2] + h[2] * along - limbs.z(a), d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                double most = 0.985 * limbs.length(a, limbs.fore[s], limbs.hand[s]) + 0.10, over = share * Math.max(0, d - most) / Math.max(1e-6, d);
                at[0] -= dx * over;
                at[1] -= dy * over;
                at[2] -= dz * over;
            }
        }
        scythe.lies(at[0], at[1], at[2], h[0], h[1], h[2], b[0], b[1], b[2]);
        double c = Math.cos(now[9]), s = Math.sin(now[9]);
        scythe.grip(RIGHT, now[6], 1, HANDS, THICK, -0.8 * c - 0.35 * s, -0.55, 0.8 * s - 0.35 * c, 1);
        scythe.grip(LEFT, now[7], 1, HANDS, THICK, 0.8 * c - 0.35 * s, -0.55, -0.8 * s - 0.35 * c, now[10]);
        scythe.put();
        grips(RIGHT, 1.05);
        if (now[10] > 0) grips(LEFT, 1.05 * now[10]);
    }

    @Override
    double gapes() {
        if (fall != null) return fall.age < HANGS ? 0.55 * smooth(fall.age / 0.6) : 0;
        if (state == Monster.ROAR) return 0.60 * smooth((ticks - 16) / 16) * (1 - smooth((ticks - 80) / 18)) + 0.03 * Math.sin(time * 37);
        return state == Monster.SWEEP || state == Monster.REAP ? 0.22 : 0.05 + 0.04 * Math.sin(time * 1.3 + own);
    }

    @Override
    void swings(double dt, double ground) {
        // its coat trails over the ground, but where it goes through that
        double floor = fall != null ? ground : up() >= 1 ? y - FLOATS : Math.min(y, y + sank) - 0.6;
        rags.update(dt, all, figure.bones, figure.matrix, floor);
        double[] m = Limbs.rotate(limbs.turn(limbs.head, new double[4]), 0, crown[1], 0.75, new double[3]);
        Rags.room(figure.matrix, limbs.x(limbs.head) + m[0], limbs.y(limbs.head) + m[1], limbs.z(limbs.head) + m[2], heart);
        Limbs.rotate(limbs.turn(limbs.head, new double[4]), 0, crown[1], crown[2] + 0.12, m);
        Rags.room(figure.matrix, limbs.x(limbs.head) + m[0], limbs.y(limbs.head) + m[1], limbs.z(limbs.head) + m[2], face);
        int h = limbs.hand[LEFT] * 16;
        Rags.room(figure.matrix, all[h + 12] + all[h + 4] * 0.30 + all[h + 8] * 0.22, all[h + 13] + all[h + 5] * 0.30 + all[h + 9] * 0.22, all[h + 14] + all[h + 6] * 0.30 + all[h + 10] * 0.22, fist);
        // where the edge of its blade has been
        double[] row = sweeps == 0 ? null : swept[(sweeps - 1) % swept.length];
        if (row != null && time - row[0] < 1 / 140.0) return;
        row = swept[sweeps++ % swept.length];
        row[0] = time;
        double[] p = new double[3], out = Limbs.rotate(scythe.turn, 0, 0, 1, new double[3]);
        for (int i = 0; i < EDGE.length; i++) {
            scythe.on(EDGE[i][0], p);
            Rags.room(figure.matrix, p[0] + out[0] * EDGE[i][1], p[1] + out[1] * EDGE[i][1], p[2] + out[2] * EDGE[i][1], tip);
            System.arraycopy(tip, 0, row, 1 + 3 * i, 3);
        }
    }

    @Override
    double flinches(double high) {
        return 0.16;
    }

    @Override
    boolean lifts() {
        return false;
    }

    // ------------------------------------------------------------------------------------------------ its end

    @Override
    Down downs(double[] where, double hx, double hy, double hz) {
        does = null;
        return new Lingers(this, HANGS, 0.20, vx * 0.3, vz * 0.3) {
            /** It clutches at its hood, and cannot keep the light in. */
            @Override
            void writhes() {
                double k = smooth(age / 0.5), shakes = smooth(age / HANGS) * Math.sin(age * 47) * 0.035, aside = 0.10 * Math.sin(age * 5.3) * k;
                limbs.turn(limbs.hips, 1, 0, 0, -0.10 * k);
                for (int i = 0; i < 3; i++) {
                    limbs.turn(limbs.spine[i], 1, 0, 0, -0.13 * k + shakes);
                    limbs.turn(limbs.spine[i], 0, 0, 1, aside);
                }
                limbs.turn(limbs.neck, 1, 0, 0, -0.30 * k);
                limbs.turn(limbs.head, 0, 1, 0, 0.35 * Math.sin(age * 6.1) * k);
                double[] m = Limbs.rotate(limbs.turn(limbs.head, new double[4]), 0, crown[1], 0.10, new double[3]);
                for (int s = 0; s < 2; s++) {
                    double side = s == LEFT ? 1 : -1;
                    double[] is = limbs.at(limbs.hand[s], new double[3]);
                    double tx = limbs.x(limbs.head) + m[0] + side * 0.62, ty = limbs.y(limbs.head) + m[1] - 0.45, tz = limbs.z(limbs.head) + m[2] + 0.38;
                    limbs.reach(s, is[0] + (tx - is[0]) * k, is[1] + (ty - is[1]) * k, is[2] + (tz - is[2]) * k, side * 0.9, -0.2, 0.3);
                    double[] was = limbs.turn(limbs.hand[s], new double[4]);
                    limbs.set(limbs.hand[s], Limbs.between(was, flat(-side * 0.35, 1, -0.1, -side, -0.1, -0.5), k, new double[4]));
                }
            }

            /** The light is out: its skull falls out of the hood. */
            @Override
            void drops() {
                falling = new Pieces(limbs, figure.matrix, world.rays);
                falling.piece(kin.skull, 1.6, 0.10, new double[]{0, 0.30, 0.20}, new double[]{0.16, 0.50, -0.02}, new double[]{-0.16, 0.50, -0.02}, new double[]{0, 0.62, 0.02}, new double[]{0, 0.44, -0.22}, new double[]{0, 0.20, 0.16});
                falling.piece(kin.jaw, 0.5, 0.05, new double[]{0, -0.24, 0.20}, new double[]{0.14, -0.08, 0}, new double[]{-0.14, -0.08, 0}, new double[]{0, -0.26, 0.12});
                falling.thrown(1.3 * Math.sin(yaw), 0.6, 1.3 * Math.cos(yaw), null, 0, 0, 0, 0.9, any);
                comes = true;
            }
        };
    }

    @Override
    void dies(double dt) {
        if (!scythe.dropped()) scythe.drop(figure.matrix, -1.1 * Math.cos(yaw) - 0.5 * Math.sin(yaw), 0.3, 1.1 * Math.sin(yaw) - 0.5 * Math.cos(yaw));
        double hard = scythe.falls(dt, world.rays, 0.07);
        if (hard > 1.2) rings = Math.min(1, hard / 6);
        if (falling != null) {
            falling.update(dt);
            falling.into();
            rolls = falling.lands() > 1 ? Math.min(1, falling.lands() / 5) : 0;
        }
        double k = fall.age / HANGS, lit = k < 1 ? 1 + 2.2 * k * k : 0, trembles = 0.85 + 0.15 * Math.sin(fall.age * 41);
        Arrays.fill(halo, (float) (lit * trembles));
        Arrays.fill(eyes, (float) (lit * trembles));
        Arrays.fill(edge, (float) (0.2 * Math.max(0, 1 - k)));
        Arrays.fill(sand, (float) Math.max(0, 1 - 0.6 * k));
        watts = 200 * lit * trembles;
        rags.heavy = k < 1 ? 5 : 9;
        rags.wind = k < 1 ? 5 : 0.8;
        rags.wants = k < 1 ? 0.6 : 0.1;
    }

    // ------------------------------------------------------------------------------------------------ what it lets out into the room

    @Override
    void shows(ShooterCast cast, double dt) {
        if (fall != null) {
            ends(cast, dt);
            return;
        }
        double floor = y - FLOATS, s = Math.sin(yaw), c = Math.cos(yaw), at = up();
        // cold mist comes out from under its coat; below the ground that is all there is to be seen of it
        mist += dt * (state == Monster.UNDER ? 46 : at < 1 ? 60 : 13);
        for (; mist >= 1; mist--) {
            double a = any.nextDouble() * 2 * Math.PI, r = (state == Monster.UNDER ? 0.7 : 1.0) * Math.sqrt(any.nextDouble()), out = at < 1 ? 1.5 : 0.5;
            cast.dust.vapour(x + r * Math.sin(a), floor + 0.10 + 0.25 * any.nextDouble(), z + r * Math.cos(a), out * Math.sin(a), at < 1 ? 0.8 : 0.15, out * Math.cos(a), 0.35, 1.15, 0.13, 1.5);
        }
        if (state == Monster.UNDER) cast.scene.streaks.ball(x, floor + 0.12, z, 1.1, 0.06, 0.13, 0.24);
        trails(cast);
        if (heard) cast.hear("scythe", tip[0], tip[1], tip[2], 1);
        if (split < 1.2) splits(cast, dt, floor, s, c);
        if (state == Monster.THROW) fan(cast, s, c);
        if (roared < 1.6) roars(cast, floor);
    }

    /** Light that hangs in the air for a moment where the edge of its blade went. */
    private void trails(ShooterCast cast) {
        if (sharp < 0.25) return;
        int n = Math.min(sweeps, swept.length);
        for (int j = 1; j < n; j++) {
            double[] a = row(j), b = row(j + 1), before = row(Math.max(1, j - 1)), after = row(Math.min(n, j + 2));
            double old = (time - a[0]) / HANGS_THERE, takes = Math.max(1e-4, a[0] - b[0]);
            if (old > 1) break;
            // (only what is fast draws it, and in as many parts as it takes for an arc to look like one)
            int o = 1 + 3 * (EDGE.length - 1), parts = (int) Math.min(6, Math.ceil(takes * 110));
            double much = sharp * clamp(Math.sqrt((a[o] - b[o]) * (a[o] - b[o]) + (a[o + 1] - b[o + 1]) * (a[o + 1] - b[o + 1]) + (a[o + 2] - b[o + 2]) * (a[o + 2] - b[o + 2])) / takes / 14 - 0.35, 0, 1);
            if (much < 0.01) continue;
            System.arraycopy(a, 1, from, 0, from.length);
            for (int p = 1; p <= parts; p++) {
                double u = (double) p / parts, is = clamp(1 - old - (u - 1.0 / parts) * takes / HANGS_THERE, 0, 1), was = clamp(1 - old - u * takes / HANGS_THERE, 0, 1);
                for (int c = 0; c < to.length; c++) to[c] = through(before[1 + c], a[1 + c], b[1 + c], after[1 + c], u);
                if (is > 0) cast.scene.streaks.sheet(from, 0, to, 0, 0.42 * much * is * is, 0.80 * much * is * is, 1.30 * much * is * is, was / is);
                System.arraycopy(to, 0, from, 0, to.length);
            }
        }
    }

    /** The {@code j}th last of the places where the edge has been, 1: the last. */
    private double[] row(int j) {
        return swept[(sweeps - j) % swept.length];
    }

    /** On a curve through four places, {@code u} of the way from the second to the third. */
    private static double through(double a, double b, double c, double d, double u) {
        return b + 0.5 * u * (c - a + u * (2 * a - 5 * b + 4 * c - d + u * (3 * (b - c) + d - a)));
    }

    /** Its blade is in the ground, and from there the ground splits open ahead of it as far as the blow reaches. */
    private void splits(ShooterCast cast, double dt, double floor, double s, double c) {
        double begins = 3.5, far = 7.4, runs = Math.min(far, begins + split * 34), before = Math.min(far, begins + (split - dt) * 34);
        if (split <= dt * 1.5) {
            crack[0] = x;
            crack[1] = floor;
            crack[2] = z;
            cast.slams("scythe_bites", x + 3.8 * s, floor, z + 3.8 * c, 1.5);
        }
        for (double d = begins; d <= far; d += 0.42) {
            double t = split - (d - begins) / 34, px = crack[0] + d * s + 0.16 * Math.sin(d * 5.1) * c, pz = crack[2] + d * c - 0.16 * Math.sin(d * 5.1) * s;
            if (t < 0) break;
            if (d > before && d <= runs) cast.dust.cloud(px, floor + 0.1, pz, 0.9 * Math.sin(d * 9), 1.6, 0.9 * Math.cos(d * 9), 0.18, 0.9, 0.34, ShooterDust.EARTH, 0.9);
            double k = Math.exp(-t * 3.4) * smooth(t / 0.05), high = (0.55 + 0.75 * (0.5 + 0.5 * Math.sin(d * 7.7))) * (0.5 + 0.5 * k);
            cast.scene.streaks.flame(px, floor - 0.05, pz, high, 0.26, 0.45 * k, 0.95 * k, 1.7 * k, d);
        }
    }

    /** What it is about to fling: small cold fires side by side before its breast, as many as there will be. */
    private void fan(ShooterCast cast, double s, double c) {
        int each = 2 + lost;
        double all = ready(FANS), t = ticks * FANS / all, k = smooth(t / 16);
        for (int i = -each; i <= each; i++) {
            double a = yaw + i * 0.15, u = smooth((t - 10 - 2.2 * (i + each)) / 22), far = 1.1;
            // they come out of its hand, each when its turn has come
            double px = fist[0] + (x + far * Math.sin(a) * 1.0 - fist[0]) * u, py = fist[1] + (y + 2.6 - fist[1]) * u, pz = fist[2] + (z + far * Math.cos(a) - fist[2]) * u, lit = k * (0.35 + 0.65 * u), size = 0.10 + 0.05 * u;
            if (u <= 0 && i > -each) continue;
            cast.scene.streaks.ball(px, py, pz, size * 2.4, 0.14 * lit, 0.34 * lit, 0.62 * lit);
            cast.scene.streaks.ball(px, py, pz, size * 0.9, 1.6 * lit, 2.9 * lit, 4.2 * lit);
        }
    }

    /** Its roar runs out over the ground. */
    private void roars(ShooterCast cast, double floor) {
        double t = roared - 0.52;
        if (t < 0) return;
        if (!comes) {
            comes = true;
            for (int i = 0; i < 26; i++) {
                double a = i * 2 * Math.PI / 26, fast = 7 + 4 * any.nextDouble();
                cast.dust.cloud(x + 1.4 * Math.sin(a), floor + 0.25, z + 1.4 * Math.cos(a), fast * Math.sin(a), 0.6, fast * Math.cos(a), 0.35, 1.8, 0.24, ShooterDust.EARTH, 1.4);
            }
        }
        for (int i = 0; i < 6; i++) {
            double u = t - i * 0.12, r = 15 * u;
            if (u <= 0 || r > 12) continue;
            double k = Math.pow(1 - r / 12, 1.4) * (i % 2 == 0 ? 0.6 : 0.3);
            cast.scene.streaks.ring(face[0], face[1] - 0.10 * r, face[2], 0.05 * Math.sin(i * 2.1), 1, 0.05 * Math.cos(i * 2.1), 0.4 + r, 0.16, 0.40 * k, 0.80 * k, 1.45 * k, own + i);
        }
        if (t > 0.9) comes = false;
    }

    /** The light breaks out of it, goes out, and what is left is a coat, a skull and a scythe, and then dust. */
    private void ends(ShooterCast cast, double dt) {
        double k = fall.age / HANGS;
        if (k < 1) {
            for (int i = 0; i < 13; i++) {
                double begins = 0.10 + 0.055 * i, u = smooth((k - begins) / 0.22);
                if (u <= 0) continue;
                double a = i * 2.39996 + own + 0.25 * Math.sin(fall.age * 3 + i), up = Math.sin(i * 1.7 + own) * 0.75 + 0.15, flat = Math.sqrt(1 - Math.min(0.9, up * up)), far = (1.6 + 2.6 * ((i * 0.618) % 1)) * u;
                double from = i % 3 == 0 ? 0 : 1.1 + 0.7 * ((i * 0.37) % 1), px = face[0], py = face[1] - from, pz = face[2], lit = u * (0.55 + 0.45 * Math.sin(fall.age * 31 + i * 2)) * (0.4 + 0.6 * k);
                cast.scene.streaks.line(px, py, pz, px + far * flat * Math.sin(a), py + far * up, pz + far * flat * Math.cos(a), 0.05 + 0.10 * k, 0.35 * lit, 0.70 * lit, 1.15 * lit);
            }
            cast.scene.streaks.ball(face[0], face[1], face[2], 0.7 + 1.1 * k * k, 0.30 * k, 0.60 * k, 1.0 * k);
        } else if (comes) {
            comes = false;
            cast.dust.ball(face[0], face[1], face[2], 1.2, 4.5, COLD, 5, 0.35);
            cast.dust.ring(face[0], face[1] - 1.6, face[2], 0, 1, 0, 0.6, 13, 0.25, COLD, 1.6, 0.7);
            for (int i = 0; i < 30; i++) {
                double a = i * 2 * Math.PI / 30, fast = 6 + 5 * any.nextDouble();
                cast.dust.cloud(face[0] + 0.8 * Math.sin(a), fall.low() + 0.4 + 2.2 * any.nextDouble(), face[2] + 0.8 * Math.cos(a), fast * Math.sin(a), 0.4, fast * Math.cos(a), 0.4, 2.0, 0.22, ShooterDust.EARTH, 1.7);
            }
        }
        double[] m = fall.middle(new double[3]);
        if (rings > 0) cast.hear("iron_falls", m[0], m[1], m[2], 1.3 * rings);
        if (rolls > 0) cast.hear("bones", m[0], m[1], m[2], 1.2 * rolls);
        rings = rolls = 0;
        ashes += figure.gone > 0.02 && figure.gone < 0.9 ? dt * 110 : 0;
        for (; ashes >= 1; ashes--) {
            double a = any.nextDouble() * 2 * Math.PI, r = 1.7 * Math.sqrt(any.nextDouble());
            cast.dust.cloud(m[0] + r * Math.sin(a), fall.low() + 0.10 + 0.35 * any.nextDouble(), m[2] + r * Math.cos(a), 0.2 * Math.sin(a), 0.25 + 0.35 * any.nextDouble(), 0.2 * Math.cos(a), 0.12, 0.70, 0.26, ShooterDust.EARTH, 1.6);
        }
    }
}
