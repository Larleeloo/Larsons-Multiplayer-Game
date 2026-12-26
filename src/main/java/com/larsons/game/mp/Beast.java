package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.g3d.world.Bvh;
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
 * The Barrow Beast as one sees it (3D-Modeling, {@code looter_shooter/beast.py}): a burial mound that got up on six legs. No recording moves it: its hooves are put on the ground one after
 * another and stay there while all that weight goes on over them ({@link Steps}), three and three as it walks, two and two as it charges. Its heart is to be seen beating between its ribs, and
 * those open like doors when it has run itself dizzy: that is where to shoot. In the end it is a burial mound again.
 */
final class Beast extends Bodied {

    static final class Kin extends Bodied.Kin {
        /** By side: the four bones of its middle leg; its ribs, two by two from the front; the hoof of its foreleg. */
        final int[][] mid = new int[2][4], ribs = new int[2][3];
        final int[] hoof = new int[2];

        Kin(Model model) {
            super(model, 0, (kin, world) -> new Beast((Kin) kin, world));
            for (int s = 0; s < 2; s++) {
                String side = s == LEFT ? "left" : "right";
                hoof[s] = model.skeleton.bone("hoof " + side);
                for (int k = 0; k < 4; k++) mid[s][k] = model.skeleton.bone(side + " mid " + (k + 1));
                for (int k = 0; k < 3; k++) ribs[s][k] = model.skeleton.bone("ribs " + side + " " + (k + 1));
            }
        }

        @Override
        String[] own() {
            return new String[]{"hoof left", "left mid 1", "left mid 2", "left mid 3", "left mid 4", "hoof right", "right mid 1", "right mid 2", "right mid 3", "right mid 4"};
        }
    }

    /** Where the middles of its hooves are on the ground as it stands, those of its forelegs, of its middle legs and of its hind legs: how far to its side, and ahead. */
    private static final double[][] STANDS = {{0.79, 1.60}, {0.96, -0.03}, {0.79, -1.50}};
    /** From the middle of a hoof to its toe; and to the joint above it: up, and ahead. */
    private static final double TOE = 0.13, UP = 0.26, BACK = -0.11;
    /** From there to the joint above that one, of each pair of legs: out, up and ahead. */
    private static final double[][] CANNON = {{-0.02, 0.28, -0.09}, {0.02, 0.26, -0.16}, {-0.02, 0.40, -0.11}};
    /** From its hips to its shoulders; and how deep in the ground it lies before it gets up. */
    private static final double LONG = 2.95, DEEP = 2.35;
    /** When in a round each hoof is put down, left and right, front to back: as it walks, and as it charges. */
    private static final double[] WALKS = {0, 0.50, 0.54, 0.04, 0.08, 0.58}, CHARGES = {0.62, 0.72, 0.30, 0.40, 0, 0.10};
    /** How long what it does takes, in ticks, as the rules have it. */
    private static final int BITES = 40, STAMPS = 46, PAWS = 54, SHORT = 34, CROUCHES = 42;
    /** When each hoof breaks out of the ground as it gets up, ticks. */
    private static final double[] BREAKS = {40, 50, 62, 70, 82, 90};
    private static final double[] AMBER = {1.0, 0.50, 0.17};
    private static final float[] EMBER = {0.20f, 0.075f, 0.015f};

    /**
     * What it does with its body, the numbers of a row: how much higher than it stands its hips and its chest are; how far ahead of where it stands it is; how far its neck and its head are bent
     * down; how far its front turns to its left, and rolls over to its right; how far its jaws are open; how much it rears, and how much it kneels, 0 to 1.
     */
    private static final int HIPS = 0, CHEST = 1, AHEAD = 2, NECK = 3, HEAD = 4, TWIST = 5, ROLL = 6, GAPE = 7, REARS = 8, KNEELS = 9, ALL = 10;

    /** It draws its head back with its jaws open, and all of it goes into the bite. */
    private static final Course BITE = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{13, -0.05, -0.03, -0.26, -0.32, -0.12, 0.10, 0.03, 0.34, 0, 0},
            new double[]{25, -0.11, -0.10, -0.42, -0.50, -0.08, 0.17, 0.06, 0.74, 0, 0},
            new double[]{33, -0.09, -0.14, -0.34, -0.44, -0.10, 0.13, 0.05, 0.84, 0, 0},
            new double[]{38, -0.04, -0.26, 0.42, 0.16, -0.40, -0.04, -0.03, 0.62, 0, 0},
            new double[]{40, -0.02, -0.28, 0.70, 0.30, -0.42, -0.09, -0.05, -0.14, 0, 0},
            new double[]{47, -0.02, -0.28, 0.76, 0.36, -0.24, -0.12, -0.10, -0.17, 0, 0},
            new double[]{58, -0.02, -0.16, 0.42, 0.18, 0, 0.05, 0.08, -0.17, 0, 0},
            new double[]{76, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** Up on its four hind legs, and down with both forehooves. */
    private static final Course STAMP = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{9, -0.08, -0.20, -0.06, 0.14, 0.10, 0, 0, -0.05, 0, 0},
            new double[]{26, -0.22, 0.98, -0.42, -0.10, 0.12, 0.05, 0.03, 0.40, 1, 0},
            new double[]{37, -0.27, 1.22, -0.52, -0.22, 0.16, 0.03, 0.02, 0.60, 1, 0},
            new double[]{42, -0.18, 0.86, -0.24, -0.04, 0.12, 0, 0, 0.50, 0.92, 0},
            new double[]{46, 0.05, -0.36, 0.12, 0.30, 0.08, 0, 0, 0.05, 0, 0},
            new double[]{52, 0.01, -0.28, 0.06, 0.36, 0.05, 0, 0.02, -0.12, 0, 0},
            new double[]{63, 0, 0.06, 0, 0.04, 0, 0, 0, 0.05, 0, 0},
            new double[]{80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** Head down, horns ahead; at last its weight goes back, to be thrown ahead. */
    private static final Course PAW = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{10, 0.04, -0.15, -0.08, 0.26, 0.22, 0.04, 0.02, -0.10, 0, 0},
            new double[]{40, 0.05, -0.22, -0.18, 0.32, 0.27, -0.04, -0.02, -0.12, 0, 0},
            new double[]{54, -0.02, -0.30, -0.40, 0.32, 0.27, 0, 0, -0.14, 0, 0},
            new double[]{66, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** Its horns went into somebody: up with them. */
    private static final Course TOSS = new Course(
            new double[]{0, 0, -0.10, 0.10, 0.16, 0.20, 0, 0, 0, 0, 0},
            new double[]{8, -0.03, 0.10, 0.18, -0.42, -0.34, 0.14, 0.14, 0.35, 0, 0},
            new double[]{18, -0.02, 0.05, 0.08, -0.30, -0.24, -0.08, -0.05, 0.45, 0, 0},
            new double[]{42, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** Its head flies back, its knees give way. */
    private static final Course KNEELS_ = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{5, 0.06, 0.12, -0.38, -0.58, -0.46, 0.10, 0.05, 0.55, 0, 0},
            new double[]{14, -0.04, -0.20, -0.32, -0.34, -0.32, 0.18, 0.08, 0.50, 0, 0.15},
            new double[]{26, -0.12, -0.80, 0.02, 0.06, -0.16, 0.06, -0.06, 0.20, 0, 1},
            new double[]{32, -0.08, -0.68, 0.02, 0.14, -0.10, 0, -0.04, 0.26, 0, 1},
            new double[]{42, -0.10, -0.72, 0.02, 0.10, -0.12, 0, 0, 0.28, 0, 1});
    private static final Course STANDS_UP = new Course(
            new double[]{0, -0.10, -0.72, 0.02, 0.10, -0.12, 0, 0, 0.28, 0, 1},
            new double[]{12, -0.20, -0.66, -0.14, 0.04, -0.04, 0.06, 0.05, 0.10, 0, 1},
            new double[]{30, -0.06, -0.06, -0.08, -0.22, -0.10, -0.08, -0.05, -0.05, 0, 0},
            new double[]{42, 0.02, 0.05, 0, 0.06, 0.05, 0.07, 0.06, 0, 0, 0},
            new double[]{58, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** Down on all six of them, and off. */
    private static final Course CROUCH = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{14, -0.42, -0.34, -0.18, 0.08, -0.02, 0, 0, -0.05, 0, 0},
            new double[]{33, -0.66, -0.52, -0.44, -0.10, -0.14, 0, 0, 0.15, 0, 0},
            new double[]{42, -0.20, -0.05, 0.35, -0.22, -0.22, 0, 0, 0.60, 0, 0});
    private static final Course LANDS = new Course(
            new double[]{0, -0.30, -0.42, 0, 0.30, 0.05, 0, 0, 0.20, 0, 0},
            new double[]{6, -0.56, -0.62, 0.06, 0.44, 0.08, 0, 0, -0.14, 0, 0},
            new double[]{24, -0.08, -0.05, 0, 0.05, 0, 0.03, 0.03, 0, 0, 0},
            new double[]{44, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    private static final Course ROARS = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{17, -0.04, -0.26, -0.18, 0.34, 0.24, 0, 0, -0.12, 0, 0},
            new double[]{33, -0.18, 0.24, -0.10, -0.62, -0.46, 0.06, 0, 0.88, 0, 0},
            new double[]{78, -0.20, 0.30, -0.12, -0.68, -0.50, -0.06, 0, 0.94, 0, 0},
            new double[]{102, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** How it holds itself as it runs at somebody. */
    private static final double[] CHARGE = {0, -0.12, 0.08, 0.16, 0.20, 0, 0, 0.05, 0, 0}, CALM = new double[ALL];

    private final Kin kin;
    private final Steps steps;
    /** Its hooves: the fore ones, left and right, then the middle ones, then the hind ones. */
    private final Steps.Foot[] hooves = new Steps.Foot[6];
    private final double[][] restCannon = new double[6][], restHoof = new double[6][];
    private final double[] restChest, restHips;
    private final Rags rags;
    private final Bvh.Hit wall = new Bvh.Hit();
    private final float[] core = {1, 1, 1};
    /** What it does with its body: the course it is on, how far into that, what comes of that; how it holds itself apart from that; and what it did when something new began, and how much is left of it. */
    private Course does;
    private double swung, mixes;
    private final double[] act = new double[ALL], held = new double[ALL], had = new double[ALL], now = new double[ALL];
    private int lost;
    /** How high over its own ground the ground is under its forelegs and under its hind legs. */
    private double fore, hind;
    private double gallops, arch, bends, beats, glows, anger;
    /** How far open its ribs are, by side, two by two from the front, radians, and how fast that changes; for how long it has been dizzy. */
    private final double[][] doors = new double[2][3], doorsV = new double[2][3];
    private double dizzy, claps;
    /** Where each hoof is: the joint two above it, in its own space, how far the bone between is bent over ahead, and how far the hoof is. */
    private final double[][] legs = new double[6][5];
    private final double[] at = new double[5], snout = new double[3];
    /** Before each of its eyes: there one sees them glow from ahead of it too. */
    private final double[][] sees = new double[2][3];
    /** What has just come down on the ground, for {@link #shows}: hooves by how hard, and what it did. */
    private final double[] treads = new double[6];
    private boolean stamped, landed, crashed, beat;
    private double roared = 9, falling, clods, breath;
    private double wallX, wallY, wallZ;
    private Random any = new Random();

    private Beast(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        size = 2.6;
        girth = 2.6;
        crown = new double[]{0, -0.34, 0.45};
        fastest = 20;
        shines = AMBER;
        figure.ember = EMBER;
        String[] first = new String[9];
        double[] last = new double[9], stiff = new double[9];
        for (int i = 0; i < 8; i++) {
            first[i] = "root " + (i < 4 ? "left " : "right ") + (i % 4 + 1) + " 1";
            last[i] = 0.21;
            stiff[i] = 2.5;
        }
        first[8] = "tail 1";
        last[8] = 0.32;
        stiff[8] = 14;
        rags = new Rags(sk, first, last, stiff);
        rags.keeps = 0.08;
        rags.spared = 0.5;
        for (int i = 0; i < 6; i++) hooves[i] = new Steps.Foot((i % 2 == 0 ? 1 : -1) * STANDS[i / 2][0], STANDS[i / 2][1], WALKS[i]);
        steps = new Steps(world.rays, hooves);
        steps.looks = 1.2;
        steps.slack = 0.24;
        steps.shuffles = 0.85;
        for (int s = 0; s < 2; s++) {
            int[][] ends = {{limbs.hand[s], kin.hoof[s]}, {kin.mid[s][2], kin.mid[s][3]}, {limbs.foot[s], limbs.toes[s]}};
            for (int row = 0; row < 3; row++) {
                restCannon[row * 2 + s] = limbs.turn(ends[row][0], new double[4]);
                restHoof[row * 2 + s] = limbs.turn(ends[row][1], new double[4]);
            }
        }
        restChest = limbs.turn(limbs.spine[2], new double[4]);
        restHips = limbs.turn(limbs.hips, new double[4]);
        lies = 3.9;
        crumbles = 2.4;
    }

    @Override
    void dresses(Random n) {
        any = new Random(n.nextLong());
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) worn.add(new Figure.Worn(p, p.name.equals("Eyes") ? eyes : p.name.equals("Core") ? core : ONE, null, null));
        figure.worn = figure.seen = worn;
        figure.middle = 1.6f;
        figure.reach = 4.0f;
        steps.anew();
        steps.round = 0;
        rags.anew();
        does = null;
        lost = 0;
        swung = mixes = fore = hind = gallops = arch = bends = beats = glows = anger = dizzy = claps = falling = clods = breath = 0;
        roared = 9;
        stamped = landed = crashed = beat = false;
        for (double[] d : doors) Arrays.fill(d, 0);
        for (double[] d : doorsV) Arrays.fill(d, 0);
        for (double[] d : new double[][]{act, held, had, now, treads}) Arrays.fill(d, 0);
    }

    /** So many ticks to begin something, and fewer the angrier it is. */
    private double ready(int ticks) {
        return Math.round(ticks * (1 - 0.07 * lost));
    }

    /** A little it is bent by what hits it, and no more. */
    @Override
    double flinches(double high) {
        return 0.12;
    }

    @Override
    double gapes() {
        return fall != null ? falling : now[GAPE] + 0.04 * Math.sin(time * 1.5 + own) + (roared > 0.45 && roared < 1.45 ? 0.05 * Math.sin(time * 71) : 0);
    }

    // ------------------------------------------------------------------------------------------------ what it does

    /** It does something new. What it did before goes on to its end, unless there is something to be done with its body now. */
    private void begins() {
        lost = health > 0.75 ? 0 : health > 0.5 ? 1 : health > 0.25 ? 2 : 3;
        boolean flew = was == Monster.LEAP && placed;
        Course c = switch (state) {
            case Monster.STRIKE -> BITE;
            case Monster.SLAM -> STAMP;
            case Monster.PAW -> PAW;
            case Monster.LEAP -> CROUCH;
            case Monster.DAZED -> KNEELS_;
            case Monster.ROAR -> ROARS;
            default -> flew ? LANDS : was == Monster.CHARGE && placed && state != Monster.RISE ? TOSS : was == Monster.DAZED && placed ? STANDS_UP : null;
        };
        // (a blow falls as what led up to it ends)
        if (was == Monster.STRIKE) swung = Math.max(swung, BITES);
        if (was == Monster.SLAM) stamped = placed;
        if (was == Monster.SLAM) swung = Math.max(swung, STAMPS);
        if (was == Monster.PAW) swung = Math.max(swung, PAWS);
        landed = flew;
        if (state == Monster.ROAR) roared = 0;
        if (state == Monster.DAZED) {
            dizzy = 0;
            crashed = placed && world.rays.hit((float) x, (float) (y + 1.5), (float) z, (float) Math.sin(yaw), 0, (float) Math.cos(yaw), 4.2f, wall);
            if (crashed) {
                wallX = x + wall.t * Math.sin(yaw);
                wallY = y + 1.5;
                wallZ = z + wall.t * Math.cos(yaw);
            }
        }
        if (was == Monster.RISE || flew) {
            steps.anew();
            eases(0.12);
        }
        if (c == null) return;
        System.arraycopy(act, 0, had, 0, ALL);
        mixes = placed ? 1 : 0;
        does = c;
        swung = 0;
    }

    /** How far it is into that, and what comes of it for its body. */
    private void goes(double dt) {
        double at = switch (state) {
            case Monster.STRIKE -> ticks * BITES / ready(BITES);
            case Monster.SLAM -> ticks * STAMPS / ready(STAMPS);
            case Monster.LEAP -> ticks * CROUCHES / ready(CROUCHES);
            case Monster.PAW -> pawed();
            case Monster.ROAR, Monster.DAZED -> ticks;
            default -> swung + dt * 60;
        };
        swung = Math.max(swung, at);
        if (does != null) does.at(swung, act);
        else Arrays.fill(act, 0);
        if (does != null && swung >= does.lasts && does != KNEELS_ && does != CROUCH) does = null;
        mixes = Math.max(0, mixes - dt / 0.18);
        double k = smooth(mixes), by = 1 - Math.exp(-dt * 7);
        double[] holds = state == Monster.CHARGE ? CHARGE : CALM;
        for (int i = 0; i < ALL; i++) {
            act[i] += (had[i] - act[i]) * k;
            held[i] += (holds[i] - held[i]) * by;
            now[i] = act[i] + held[i];
        }
    }

    /** How far it is into pawing the ground, as if that always took as long; between two charges in a row it begins in the middle of it. */
    private double pawed() {
        double all = ready(PAWS);
        return was == Monster.CHARGE || shortly ? PAWS - SHORT + Math.min(SHORT, ticks) : ticks * PAWS / all;
    }

    private boolean shortly;

    @Override
    void moves(double dt) {
        System.arraycopy(of.stands, 0, pose, 0, pose.length);
        limbs.take(pose);
        if (state != was) {
            if (state == Monster.PAW) shortly = was == Monster.CHARGE;
            begins();
        }
        goes(dt);
        dizzy += dt;
        roared += dt;
        boolean flies = state == Monster.LEAP && ticks >= ready(CROUCHES), rises = state == Monster.RISE;
        double k = placed ? Math.min(1, dt * 9) : 1;
        fore += ((rises || flies ? 0 : clamp(under(0, 1.5, 1.2), -0.6, 0.7)) - fore) * k;
        hind += ((rises || flies ? 0 : clamp(under(0, -1.5, 1.2), -0.6, 0.7)) - hind) * k;
        bends += (clamp(turning * 0.22, -0.30, 0.30) - bends) * Math.min(1, dt * 5);
        if (rises) rises(dt);
        else if (flies) flies();
        else stands(dt);
        ribs(dt);
        lights(dt);
    }

    /** On its legs, however fast, and whatever it does with the fore ones. */
    private void stands(double dt) {
        double v = speed, goes = smooth(v / 0.9);
        gallops += ((state == Monster.CHARGE ? 1 : 0) - gallops) * (placed ? Math.min(1, dt * 7) : 1);
        double g = gallops, stride = (1.35 + 0.34 * v) * (1 - g) + 5.7 * g, stands = (0.62 - 0.10 * smooth((v - 2.5) / 3)) * (1 - g) + 0.28 * g, high = (0.20 + 0.10 * goes) * (1 - g) + 0.42 * g;
        for (int i = 0; i < 6; i++) {
            hooves[i].begins = WALKS[i] + (CHARGES[i] - WALKS[i]) * g;
            hooves[i].left = (i % 2 == 0 ? 1 : -1) * (STANDS[i / 2][0] - 0.10 * g);
        }
        steps.update(dt, x, y, z, yaw, vx, vz, turning, stride, stands, high);
        double round = 2 * Math.PI * steps.round, two = 2 * round, w = goes * (1 - g);
        for (int i = 0; i < 6; i++) if (hooves[i].put) treads[i] = 0.22 + 0.33 * goes + 0.45 * g;
        // gathered, its hind hooves under it, just before they come down; stretched as they have pushed off
        arch = g * Math.cos(round - 2 * Math.PI * 0.94);
        double breath = 0.014 * Math.sin(time * 1.5 + own) * (1 - goes), bob = -0.040 * w * Math.cos(two - 2 * Math.PI * 0.18);
        double hips = hind + now[HIPS] - 0.05 * goes + bob - breath * 0.5 - 0.14 * g * Math.cos(round - 2 * Math.PI * 0.12);
        double chest = fore + now[CHEST] - 0.05 * goes + bob + breath + 0.02 * w * Math.cos(round) - 0.16 * g * Math.cos(round - 2 * Math.PI * 0.78);
        double sway = 0.035 * w * Math.cos(round), roll = 0.028 * w * Math.sin(round + 0.4);
        // dizzy: its head swings from one side to the other, and it with it
        double reels = state == Monster.DAZED ? smooth((dizzy - 0.5) / 0.5) : 0, reel = dizzy * 2.1 + own;
        trunk(hips + 0.03 * reels * Math.sin(reel * 1.7), chest + 0.03 * reels * Math.sin(reel * 1.3 + 1), now[AHEAD] + 0.04 * reels * Math.sin(reel), 0, now[TWIST] + sway + 0.12 * reels * Math.sin(reel), now[ROLL] + roll + 0.045 * reels * Math.sin(reel + 0.8));
        double by = state == Monster.DAZED ? 0 : state == Monster.CHARGE ? 0.4 : state == Monster.ROAR ? 0.35 : 0.8;
        looks(dt, by, 0.75, -0.75, 0.45);
        nods(now[NECK] + 0.045 * w * Math.cos(two + 0.6) + 0.10 * g * Math.cos(round - 2 * Math.PI * 0.80) + 0.05 * reels * Math.sin(reel * 0.9 + 2), now[HEAD] - 0.05 * g * Math.cos(round - 2 * Math.PI * 0.80), 0.30 * reels * Math.sin(reel - 0.5), 0.22 * reels * Math.sin(reel * 1.1 + 0.3));
        // what it has bitten it shakes
        double tears = does == BITE && swung > BITES ? (swung - BITES) / 60 : 9;
        if (tears < 0.45) nods(0, 0, 0.26 * Math.sin(tears * 34) * (1 - tears / 0.45), 0.20 * Math.cos(tears * 34) * (1 - tears / 0.45));
        double c = Math.cos(yaw), s = Math.sin(yaw);
        for (int i = 0; i < 6; i++) {
            Steps.Foot f = hooves[i];
            double dx = f.x - x, dz = f.z - z, t = steps.round - f.begins, h, roll_;
            t -= Math.floor(t);
            if (f.up < 0) {
                double p = clamp(t / stands, 0, 1);
                h = goes * (-0.24 * (1 - smooth(p / 0.4)) + (0.50 + 0.25 * g) * smooth((p - 0.5) / 0.5));
                roll_ = 1.2 * Math.max(0, h - 0.22);
            } else {
                double q = f.up, late = 0.50 + 0.25 * g, folds = 1.20 + 0.35 * g;
                h = goes * (late + (folds - late) * smooth(q / 0.38) - (folds + 0.24) * smooth((q - 0.45) / 0.5)) + (1 - goes) * 0.7 * Math.sin(Math.PI * q);
                double free = smooth(q / 0.25);
                roll_ = (1.2 + 0.2 * free) * Math.max(0, h - 0.22 * (1 - free));
            }
            double[] leg = over(i, dx * c - dz * s, f.y - y, dx * s + dz * c, h, roll_, legs[i]);
            if (i < 2) forelegs(i, leg);
            leg(i, leg, f.way[0] * c - f.way[2] * s, f.way[1], f.way[0] * s + f.way[2] * c);
        }
    }

    /** What it does with a foreleg besides standing on it: it rears, scrapes the ground, kneels. */
    private void forelegs(int i, double[] leg) {
        double side = i == LEFT ? 1 : -1, rears = smooth(now[REARS]);
        if (rears > 0) {
            double beats = 0.06 * Math.sin(time * 9 + i * 2);
            towards(leg, over(i, side * 0.60, 1.62 + beats + 0.10 * side, 1.52 + 0.08 * side, 0.95 + beats, 1.35, at), rears);
        }
        if (state == Monster.PAW && i == (lost + (shortly ? 1 : 0)) % 2) {
            // up and ahead, down on its toe, and back through the earth with it
            double from = shortly ? 24 : 7, t = (swung - from) / 19, u = t - Math.floor(t);
            if (t > 0 && t < (shortly ? 1 : 2)) {
                double lifts = smooth(u / 0.32) * (1 - smooth((u - 0.34) / 0.12)), out = smooth(u / 0.40), drags = smooth((u - 0.46) / 0.40), home = smooth((u - 0.86) / 0.14);
                double z = STANDS[0][1] + now[AHEAD] + 0.42 * out - 1.00 * drags + 0.58 * home;
                towards(leg, over(i, side * 0.76, fore + 0.42 * lifts, z, 0.85 * lifts + 0.75 * drags * (1 - home), 1.0 * lifts + 0.55 * drags * (1 - home), at), smooth(u / 0.12) * (1 - smooth((u - 0.90) / 0.10)));
                if (u > 0.46 && u < 0.84) scrapes = i;
            }
        }
        double kneels = smooth(now[KNEELS]);
        if (kneels > 0) {
            at[0] = side * 0.74;
            at[1] = fore + 0.13;
            at[2] = STANDS[0][1] + 0.06 * side;
            at[3] = 1.72;
            at[4] = 2.00;
            towards(leg, at, kneels);
        }
    }

    /** Which of its forehooves goes through the earth just now; -1: none. */
    private int scrapes = -1;

    private static void towards(double[] leg, double[] to, double by) {
        for (int k = 0; k < 5; k++) leg[k] += (to[k] - leg[k]) * by;
    }

    /** In the air: stretched out, its forelegs ahead of it; before it comes down they reach for the ground, and the hind ones come up under it. */
    private void flies() {
        double t = (ticks - ready(CROUCHES)) / 60, out = smooth(t / 0.20), in = smooth((t - 0.50) / 0.32);
        gallops = 0;
        arch = -0.8 * out + 0.9 * in;
        trunk(-0.10 + 0.22 * out - 0.24 * in, 0.05 + 0.26 * out - 0.44 * in, 0.25 * (1 - in), 0, 0, 0.05 * Math.sin(own + t * 4) * out);
        looks(1 / 60.0, 0.6, 0.6, -0.8, 0.4);
        nods(-0.20 + 0.42 * in, -0.22 + 0.10 * in, 0, 0);
        for (int i = 0; i < 6; i++) {
            double side = i % 2 == 0 ? 1 : -1, own_ = 0.05 * side;
            double[] leg = switch (i / 2) {
                case 0 -> over(i, side * 0.70, 0.05 + (0.80 + own_) * out - 0.62 * in, STANDS[0][1] + (0.80 + own_) * out - 0.25 * in, 0.70 * out - 0.95 * in, 0.95 * out - 1.05 * in, legs[i]);
                case 1 -> over(i, side * 0.92, 0.05 + (0.55 - own_) * out - 0.38 * in, STANDS[1][1] - 0.45 * out + 0.40 * in, 1.10 * out - 1.10 * in, 1.4 * out - 1.4 * in, legs[i]);
                default -> over(i, side * 0.74, 0.05 + (0.50 + own_) * out - 0.22 * in, STANDS[2][1] - (0.85 - own_) * out + 1.15 * in, 1.45 * out - 1.10 * in, 1.7 * out - 1.4 * in, legs[i]);
            };
            leg(i, leg, 0, 1, 0);
        }
    }

    /** Out of the ground: at first it is only a mound with its stones, that trembles. One hoof after another breaks through and takes hold, and then it heaves up all that lies on it. */
    private void rises(double dt) {
        double t = ticks, c = smooth((t - 48) / 62), h = smooth((t - 74) / 56), trembles = smooth(t / 14) * (1 - smooth((t - 96) / 30)), shakes = smooth((t - 112) / 8) * (1 - smooth((t - 120) / 28)) * Math.sin(time * 25);
        double hips = -DEEP * (1 - h) + 0.012 * trembles * Math.sin(time * 61), chest = -DEEP * (1 - c) + 0.10 * Math.sin(Math.PI * c) + 0.014 * trembles * Math.sin(time * 53 + 1);
        gallops = arch = 0;
        trunk(hips, chest, -0.18 * (1 - h) * smooth(c * 2), 0, 0.05 * shakes, 0.014 * trembles * Math.sin(time * 47) + 0.09 * shakes);
        looks(dt, 0.8 * c, 0.6, -0.6, 0.5);
        double roars = smooth((t - 96) / 14) * (1 - smooth((t - 126) / 20));
        nods(0.42 * (1 - c) - 0.36 * roars, 0.25 * (1 - c) - 0.26 * roars, 0.18 * shakes, -0.14 * shakes);
        now[GAPE] = 0.55 * roars;
        for (int i = 0; i < 6; i++) {
            double side = i % 2 == 0 ? 1 : -1, at = t - BREAKS[i], out = smooth(at / 9), down = smooth((at - 9) / 6), home = i < 2 ? smooth((t - 116 - 10 * i) / 13) : 1, far = i < 2 ? 0.44 * (1 - home) : 0;
            double py = -1.5 * (1 - out) + 0.52 * out * (1 - down) + (i < 2 ? 0.20 * Math.sin(Math.PI * home) : 0);
            leg(i, over(i, side * (STANDS[i / 2][0] + 0.30 * far), py, STANDS[i / 2][1] + far, 0.9 * (1 - down) - 0.10 * far + 0.5 * Math.sin(Math.PI * home) * (i < 2 ? 1 : 0), 1.1 * (1 - down), legs[i]), 0, 1, 0);
            double before = at - Math.max(0.5, dt * 60);
            if (before < 2 && at >= 2) treads[i] = -1;
            if (before < 14 && at >= 14) treads[i] = 0.9;
            if (i < 2 && t - 60 * dt < 128 + 10 * i && t >= 128 + 10 * i) treads[i] = 0.5;
        }
    }

    // ------------------------------------------------------------------------------------------------ its body

    /**
     * Its trunk: how much higher than when it stands its hips and its chest are, how far ahead of where it stands and to its left it is, how far its front turns to its left, and rolls over to its
     * right. Its back is arched by {@link #arch}, and bent by {@link #bends}.
     */
    private void trunk(double hips, double chest, double ahead, double aside, double twist, double roll) {
        double pitch = -Math.atan2(chest - hips, LONG) - bowed * 0.05, bend = 0.26 * arch;
        limbs.turn(limbs.hips, 1, 0, 0, pitch - bend);
        limbs.turn(limbs.hips, 0, 1, 0, -bends * 0.4);
        limbs.turn(limbs.hips, 0, 0, 1, -roll + leant * 0.05);
        limbs.move(limbs.hips, aside, hips + 0.14 * Math.max(0, arch), ahead + 0.10 * arch);
        for (int i = 0; i < 3; i++) {
            limbs.turn(limbs.spine[i], 1, 0, 0, bend * 0.66);
            limbs.turn(limbs.spine[i], 0, 1, 0, (bends * 1.1 + twist) / 3);
        }
        // its head stays where it was, whatever its chest does under it
        double at = pitch + bend;
        limbs.turn(limbs.neck, 1, 0, 0, -0.52 * at);
        limbs.turn(limbs.head, 1, 0, 0, -0.38 * at);
    }

    /** Its neck and its head go down by so much from where it looks, to its left, and roll over to its right. */
    private void nods(double neck, double head, double left, double over) {
        limbs.turn(limbs.neck, 0, 1, 0, left * 0.6);
        limbs.turn(limbs.head, 0, 1, 0, left * 0.4);
        double[] ways = Limbs.rotate(limbs.turn(limbs.head, new double[4]), 1, 0, 0, new double[3]);
        double l = Math.hypot(ways[0], ways[2]);
        limbs.turn(limbs.neck, ways[0] / l, 0, ways[2] / l, neck);
        limbs.turn(limbs.head, ways[0] / l, 0, ways[2] / l, head);
        limbs.turn(limbs.head, -ways[2] / l, 0, ways[0] / l, -over);
    }

    /**
     * A leg whose hoof has its middle over the place (px, py, pz) in its own space: the bone above the hoof bent over ahead by {@code h}, and the hoof itself by {@code roll}, about its toe. Into
     * {@code out}: where the joint above both is, and those two.
     */
    private static double[] over(int i, double px, double py, double pz, double h, double roll, double[] out) {
        double[] bone = CANNON[i / 2];
        double c = Math.cos(roll), s = Math.sin(roll), z = BACK - TOE, ch = Math.cos(h), sh = Math.sin(h);
        out[0] = px + (i % 2 == 0 ? 1 : -1) * bone[0];
        out[1] = py + UP * c - z * s + bone[1] * ch - bone[2] * sh;
        out[2] = pz + TOE + UP * s + z * c + bone[1] * sh + bone[2] * ch;
        out[3] = h;
        out[4] = roll;
        return out;
    }

    /** Put a leg where {@link #over} has worked out; the ground faces the way (wx, wy, wz) there. */
    private void leg(int i, double[] leg, double wx, double wy, double wz) {
        int s = i % 2;
        double side = s == LEFT ? 1 : -1, tilt = Math.atan2(wz, Math.max(0.2, wy)), lean = Math.atan2(wx, Math.max(0.2, wy));
        double[] bone = Limbs.then(Limbs.about(1, 0, 0, leg[3] + 0.4 * tilt), Limbs.about(0, 0, 1, -0.4 * lean)), hoof = Limbs.then(Limbs.about(1, 0, 0, leg[4] + tilt), Limbs.about(0, 0, 1, -lean));
        double[] way;
        switch (i / 2) {
            case 0 -> {
                // its shoulder goes with it
                limbs.turn(limbs.shoulder[s], 1, 0, 0, -clamp((leg[2] - STANDS[0][1] + 0.20) * 0.45, -0.32, 0.36));
                way = turned(limbs.spine[2], restChest, side * 0.23, 0, -1);
                limbs.reach(s, leg[0], leg[1], leg[2], way[0], way[1], way[2]);
                limbs.set(limbs.hand[s], Limbs.then(restCannon[i], bone));
                limbs.set(kin.hoof[s], Limbs.then(restHoof[i], hoof));
            }
            case 1 -> {
                int[] m = kin.mid[s];
                limbs.step(m[0], m[1], m[2], leg[0], leg[1], leg[2], side * 0.66, 0.50, 0.55);
                limbs.set(m[2], Limbs.then(restCannon[i], bone));
                limbs.set(m[3], Limbs.then(restHoof[i], hoof));
            }
            default -> {
                way = turned(limbs.hips, restHips, side * 0.22, 0, 1);
                limbs.step(s, leg[0], leg[1], leg[2], way[0], way[1], way[2]);
                limbs.set(limbs.foot[s], Limbs.then(restCannon[i], bone));
                limbs.set(limbs.toes[s], Limbs.then(restHoof[i], hoof));
            }
        }
    }

    /** A way as the body had it at rest, turned as {@code bone} has turned since. */
    private double[] turned(int bone, double[] rest, double x, double y, double z) {
        double[] back = Limbs.rotate(new double[]{-rest[0], -rest[1], -rest[2], rest[3]}, x, y, z, new double[3]);
        return Limbs.rotate(limbs.turn(bone, new double[4]), back[0], back[1], back[2], new double[3]);
    }

    /** Its ribs: they rise a little with its breath, rattle as it roars, and swing open one after the other when it is dizzy. */
    private void ribs(double dt) {
        boolean open = state == Monster.DAZED;
        double rattles = state == Monster.ROAR ? 0.07 * smooth((ticks - 22) / 10) * (1 - smooth((ticks - 80) / 14)) : state == Monster.CHARGE ? 0.03 : state == Monster.RISE ? 0.05 * smooth((ticks - 104) / 10) * (1 - smooth((ticks - 124) / 20)) : 0;
        for (int s = 0; s < 2; s++) {
            for (int k = 0; k < 3; k++) {
                double wide = 0.025 + 0.022 * Math.sin(time * 1.5 + own - k * 0.5) + rattles * (0.6 + 0.6 * Math.sin(time * 83 + k * 2.1 + s * 1.3));
                if (open && dizzy > 0.42 + 0.09 * k + 0.05 * s) wide = 0.98 - 0.10 * k + 0.03 * Math.sin(time * 3.1 + k + s * 2);
                swings(s, k, wide, open, dt);
            }
        }
    }

    /** The {@code k}-th two ribs of a side on their way to being {@code wide} open: they swing past it a little, and clap shut. */
    private void swings(int s, int k, double wide, boolean open, double dt) {
        for (double left = dt; left > 0; left -= 1 / 120.0) {
            double t = Math.min(left, 1 / 120.0);
            doorsV[s][k] += ((wide - doors[s][k]) * (open ? 60 : 210) - doorsV[s][k] * (open ? 6.5 : 13)) * t;
            doors[s][k] += doorsV[s][k] * t;
            if (doors[s][k] >= 0) continue;
            if (doorsV[s][k] < -1.5) claps = Math.max(claps, -doorsV[s][k]);
            doors[s][k] = 0;
            doorsV[s][k] *= -0.3;
        }
        bend(pose, kin.ribs[s][k], 0, 0, 1, s == LEFT ? -doors[s][k] : doors[s][k]);
    }

    /** How far open its ribs are, all of them together, 0 to 1. */
    private double opened() {
        double sum = 0;
        for (double[] side : doors) for (double d : side) sum += d;
        return clamp(sum / 6 / 0.88, 0, 1.2);
    }

    private static double peak(double u, double at, double wide) {
        return Math.exp(-(u - at) * (u - at) / (wide * wide));
    }

    /** Its heart beats faster the angrier it is. */
    private double beats(double dt, double rate) {
        double before = beats;
        beats += dt * rate;
        beat |= Math.floor(beats) > Math.floor(before);
        double u = beats - Math.floor(beats);
        return peak(u, 0.10, 0.07) + 0.55 * peak(u, 0.34, 0.09);
    }

    private void lights(double dt) {
        double to = switch (state) {
            case Monster.STRIKE -> 0.7;
            case Monster.SLAM -> 0.9;
            case Monster.PAW -> 0.7 + 1.0 * smooth(swung / PAWS);
            case Monster.CHARGE -> 1.8;
            case Monster.DAZED -> 2.4;
            case Monster.LEAP -> 1.3;
            case Monster.ROAR -> ticks > 24 && ticks < 84 ? 2.2 : 0.5;
            case Monster.RISE -> ticks < 78 ? 0 : 1.5 * smooth((ticks - 78) / 30);
            default -> 0.50;
        };
        glows += (to - glows) * (1 - Math.exp(-dt * (to > glows ? 7 : 3)));
        anger += ((state == Monster.PAW || state == Monster.CHARGE || state == Monster.ROAR ? 1 : 0) - anger) * (1 - Math.exp(-dt * 5));
        double beat = beats(dt, 0.95 + 0.25 * lost + 1.1 * anger + (state == Monster.DAZED ? 1.5 : 0)), hurt = since < 0.25 ? 0.65 + 0.35 * since / 0.25 : 1, lit = glows * (0.72 + 0.55 * beat);
        Arrays.fill(core, (float) (lit * hurt));
        Arrays.fill(eyes, (float) ((0.85 + 0.9 * anger) * hurt * (state == Monster.RISE ? smooth((ticks - 84) / 18) : state == Monster.DAZED ? 0.45 + 0.25 * Math.sin(time * 11) : 1)));
        watts = (10 + 26 * lit + 95 * opened() * lit) * hurt * (state == Monster.RISE ? smooth((ticks - 78) / 20) : 1);
    }

    @Override
    void swings(double dt, double ground) {
        rags.update(dt, all, figure.bones, figure.matrix, state == Monster.RISE ? ground - 2 : ground);
        // its heart, and where its breath comes out
        int m = limbs.spine[1] * 16, h = limbs.head * 16;
        Rags.room(figure.matrix, all[m + 12] + 0.30 * all[m + 4] + 0.66 * all[m + 8], all[m + 13] + 0.30 * all[m + 5] + 0.66 * all[m + 9], all[m + 14] + 0.30 * all[m + 6] + 0.66 * all[m + 10], heart);
        Rags.room(figure.matrix, all[h + 12] - 0.62 * all[h + 4] + 0.92 * all[h + 8], all[h + 13] - 0.62 * all[h + 5] + 0.92 * all[h + 9], all[h + 14] - 0.62 * all[h + 6] + 0.92 * all[h + 10], snout);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 0.27 : -0.27;
            Rags.room(figure.matrix, all[h + 12] + side * all[h] - 0.25 * all[h + 4] + 0.47 * all[h + 8], all[h + 13] + side * all[h + 1] - 0.25 * all[h + 5] + 0.47 * all[h + 9],
                    all[h + 14] + side * all[h + 2] - 0.25 * all[h + 6] + 0.47 * all[h + 10], sees[i]);
        }
    }

    // ------------------------------------------------------------------------------------------------ its end

    /** When its chest, its hips and its head come down on the ground, seconds. */
    private static final double[] CRASHES = {1.12, 1.78, 2.20};
    private static final double[] HARD = {2.6, 2.8, 1.1};
    private int crashes;

    @Override
    Down downs(double[] where, double hx, double hy, double hz) {
        crashes = 0;
        return new Down() {
            private final float[] first = last.clone();
            private double goesX = vx, goesZ = vz, hard;

            /** What it was going when it was beaten carries it on a little, as far as there is room. */
            @Override
            void update(double dt) {
                age += dt;
                hard = 0;
                double v = Math.hypot(goesX, goesZ);
                if (v > 0.2) {
                    if (world.rays.hit(figure.matrix[12], figure.matrix[13] + 1.2f, figure.matrix[14], (float) (goesX / v), 0, (float) (goesZ / v), 3.2f, wall)) goesX = goesZ = 0;
                    figure.matrix[12] += (float) (goesX * dt);
                    figure.matrix[14] += (float) (goesZ * dt);
                    goesX *= Math.exp(-dt * 2.6);
                    goesZ *= Math.exp(-dt * 2.6);
                }
                x = figure.matrix[12];
                z = figure.matrix[14];
                if (crashes < CRASHES.length && age >= CRASHES[crashes]) hard = HARD[crashes++];
            }

            @Override
            double lands() {
                return hard;
            }

            @Override
            void into() {
                System.arraycopy(of.stands, 0, pose, 0, pose.length);
                limbs.take(pose);
                buried(age);
                if (age < 0.22) {
                    Skeleton.blend(first, pose, (float) smooth(age / 0.22), pose);
                    limbs.take(pose);
                }
            }

            @Override
            double[] middle(double[] out) {
                return Rags.room(figure.matrix, 0, 0.9, 0, out);
            }

            @Override
            double low() {
                return figure.matrix[13];
            }
        };
    }

    /** It staggers with its ribs flung open, goes down on its knees and then on its belly, its head last; and there lies a mound again. */
    private void buried(double t) {
        double reels = smooth(t / 0.4) * (1 - smooth((t - 0.9) / 0.4)), knees = fell(t, 0.62, CRASHES[0]), belly = fell(t, 1.22, CRASHES[1]), head = fell(t, 1.62, CRASHES[2]), sinks = smooth((t - lies) / crumbles);
        double bounce = 0.09 * Math.exp(-(t - CRASHES[0]) * 7) * (t > CRASHES[0] ? 1 : 0) + 0.10 * Math.exp(-(t - CRASHES[1]) * 7) * (t > CRASHES[1] ? 1 : 0);
        arch = 0.25 * reels;
        gallops = 0;
        double hips = -1.20 * belly - 0.18 * reels + bounce * belly - 0.45 * sinks, chest = 0.22 * reels - 0.92 * knees - 0.34 * belly + bounce - 0.45 * sinks;
        trunk(hips, chest, -0.22 * reels + 0.10 * knees, 0.10 * reels * Math.sin(t * 7), 0.12 * reels * Math.sin(t * 6 + 1), 0.10 * reels * Math.sin(t * 8) + 0.07 * belly);
        nods(-0.66 * reels + 0.10 * knees - 0.02 * head, -0.52 * reels - 0.12 * knees - 0.20 * head, 0.34 * reels * Math.sin(t * 9) + 0.16 * head, 0.24 * reels * Math.sin(t * 11) + 0.20 * head);
        falling = 0.85 * reels + 0.30 * (1 - reels);
        for (int i = 0; i < 6; i++) {
            double side = i % 2 == 0 ? 1 : -1;
            double[] leg = over(i, side * STANDS[i / 2][0], 0, STANDS[i / 2][1], 0, 0, legs[i]);
            switch (i / 2) {
                case 0 -> {
                    at[0] = side * 0.80;
                    at[1] = 0.12;
                    at[2] = STANDS[0][1] + 0.10 + 0.16 * side;
                    at[3] = 1.66;
                    at[4] = 1.95;
                    towards(leg, at, knees);
                }
                // (its middle legs fold up beside it, their knees high)
                case 1 -> towards(leg, over(i, side * (1.36 + 0.08 * side), 0, STANDS[1][1] - 0.05 + 0.18 * side, -0.25, 0, at), belly);
                default -> towards(leg, over(i, side * (1.02 - 0.06 * side), 0, STANDS[2][1] + 0.34 + 0.10 * side, -1.18, 0, at), belly);
            }
            leg(i, leg, 0, 1, 0);
        }
    }

    /** From 0 to 1 between two moments, ever faster: something falls. */
    private static double fell(double t, double from, double to) {
        double u = clamp((t - from) / (to - from), 0, 1);
        return u * u;
    }

    @Override
    void dies(double dt) {
        double t = fall.age, bursts = 1 - smooth((t - 1.1) / 2.0), beat = beats(dt, 4.5 - 3.4 * smooth((t - 0.9) / 1.4));
        for (int s = 0; s < 2; s++) for (int k = 0; k < 3; k++) swings(s, k, t < 1.75 ? 1.30 - 0.12 * k : 1.05 - 0.10 * k + 0.20 * s, true, dt);
        double lit = t < 1.1 ? 2.0 + 2.4 * smooth(t / 0.5) : 4.4 * bursts;
        Arrays.fill(core, (float) (lit * (0.60 + 0.5 * beat)));
        Arrays.fill(eyes, (float) (1.6 * Math.max(0, 1 - t / 2.2) * (0.7 + 0.3 * Math.sin(t * 37))));
        watts = (60 + 70 * lit) * clamp(lit, 0, 1) * (0.7 + 0.4 * beat);
        rags.wants = 0.3;
    }

    // ------------------------------------------------------------------------------------------------ what it lets out into the room

    @Override
    void shows(ShooterCast cast, double dt) {
        for (double[] e : sees) cast.scene.streaks.ball(e[0], e[1], e[2], 0.08 + 0.03 * eyes[0], 0.60 * eyes[0], 0.29 * eyes[0], 0.07 * eyes[0]);
        if (fall != null) {
            ends(cast, dt);
            return;
        }
        double s = Math.sin(yaw), c = Math.cos(yaw);
        for (int i = 0; i < 6; i++) if (treads[i] != 0) treads(cast, i, s, c);
        if (stamped) {
            double px = x + 1.3 * s, pz = z + 1.3 * c;
            cast.slams("stamps", px, y + 0.2, pz, 2.4);
            cast.waves(px, y + 0.2, pz, 3.3, 8.2, 13);
        }
        if (landed) {
            cast.slams("stamps", x, y + 0.2, z, 2.7);
            cast.waves(x, y + 0.2, z, 3.4, 7.6, 13);
        }
        if (crashed) crashes(cast);
        if (claps > 0) cast.hear("ribs", heart[0], heart[1], heart[2], Math.min(1, claps * 0.12));
        if (beat && state == Monster.DAZED) cast.hear("great_heart", heart[0], heart[1], heart[2], 0.4 + 0.6 * opened());
        beat = false;
        stamped = landed = crashed = false;
        claps = 0;
        if (scrapes >= 0) earth(cast, dt, s, c);
        scrapes = -1;
        breathes(cast, dt, s, c);
        double open = opened();
        if (open > 0.15) rays(cast, open * Math.min(1, glows / 2), 0.9 + 0.3 * core[0] / 2.4);
        if (state == Monster.DAZED || state == Monster.CHARGE) embers(cast, dt * (state == Monster.DAZED ? 26 * open : 14));
        if (state == Monster.RISE) mound(cast, dt);
        if (roared < 1.7) roars(cast, dt);
    }

    /** A hoof has come down on the ground, or breaks up through it. */
    private void treads(ShooterCast cast, int i, double s, double c) {
        double hard = treads[i], px = x + legs[i][0] * c + (legs[i][2] + 0.18) * s, pz = z + (legs[i][2] + 0.18) * c - legs[i][0] * s, py = y + (i < 2 ? fore : i < 4 ? (fore + hind) / 2 : hind);
        treads[i] = 0;
        if (hard < 0) {
            // (up through it)
            cast.slams("hooves", px, py + 0.2, pz, 0.8);
            for (int n = 0; n < 16; n++) {
                double a = any.nextDouble() * 6.283, r = 0.35 * any.nextDouble(), fast = 1 + 2.4 * any.nextDouble();
                cast.dust.chip(px + r * Math.sin(a), py + 0.1, pz + r * Math.cos(a), fast * Math.sin(a), 2.5 + 2.5 * any.nextDouble(), fast * Math.cos(a), 0.03 + 0.06 * any.nextDouble(), ShooterDust.EARTH, py, 1.6);
            }
            return;
        }
        int many = (int) Math.round(2 + 5 * hard);
        for (int n = 0; n < many; n++) {
            double a = n * 6.283 / many + any.nextDouble(), out = (0.5 + 1.3 * any.nextDouble()) * hard;
            cast.dust.cloud(px + 0.12 * Math.sin(a), py + 0.06, pz + 0.12 * Math.cos(a), out * Math.sin(a) - 0.12 * vx, 0.2 + 0.7 * hard * any.nextDouble(), out * Math.cos(a) - 0.12 * vz, 0.12, 0.35 + 0.45 * hard, 0.16 + 0.26 * hard, ShooterDust.EARTH, 0.7 + 0.8 * hard);
        }
        if (gallops > 0.5) {
            for (int n = 0; n < 6; n++) cast.dust.chip(px, py + 0.05, pz, -0.28 * vx + 2.2 * (any.nextDouble() - 0.5), 1.5 + 2.6 * any.nextDouble(), -0.28 * vz + 2.2 * (any.nextDouble() - 0.5), 0.02 + 0.05 * any.nextDouble(), ShooterDust.EARTH, py, 1.1);
        }
        cast.hear("hooves", px, py, pz, 0.35 + 0.65 * hard);
        cast.shakes(px, py, pz, 0.42 * hard);
    }

    /** It has run into something that does not give way. */
    private void crashes(ShooterCast cast) {
        double s = Math.sin(yaw), c = Math.cos(yaw);
        cast.slams("crashes", wallX - 0.6 * s, y + 0.3, wallZ - 0.6 * c, 2.2);
        for (int n = 0; n < 34; n++) {
            double a = any.nextDouble() * 6.283, r = 1.1 * Math.sqrt(any.nextDouble()), out = 1.5 + 4.5 * any.nextDouble(), px = wallX - 0.1 * s + r * Math.cos(a) * c, py = wallY + r * Math.sin(a), pz = wallZ - 0.1 * c - r * Math.cos(a) * s;
            double ux = -out * s + 2.6 * Math.cos(a) * c * any.nextDouble(), uy = 1.2 + 2.6 * Math.sin(a) * any.nextDouble(), uz = -out * c - 2.6 * Math.cos(a) * s * any.nextDouble();
            if (n % 3 == 0) cast.dust.cloud(px, py, pz, ux * 0.6, uy * 0.5, uz * 0.6, 0.25, 1.2, 0.36, ShooterDust.STONE, 1.6);
            else cast.dust.chip(px, py, pz, ux, uy, uz, 0.02 + 0.07 * any.nextDouble(), ShooterDust.STONE, y, 2.0);
        }
    }

    /** Its hoof goes back through the earth, and that flies up behind it. */
    private void earth(ShooterCast cast, double dt, double s, double c) {
        double[] leg = legs[scrapes];
        double px = x + leg[0] * c + (leg[2] - 0.10) * s, pz = z + (leg[2] - 0.10) * c - leg[0] * s, py = y + fore;
        clods += dt * 95;
        for (; clods >= 1; clods--) {
            double back = 2.2 + 3.4 * any.nextDouble(), aside = 1.6 * (any.nextDouble() - 0.5), up = 0.9 + 2.3 * any.nextDouble();
            if (any.nextInt(3) == 0) cast.dust.cloud(px, py + 0.08, pz, -back * 0.55 * s + aside * c, 0.5 * up, -back * 0.55 * c - aside * s, 0.12, 0.75, 0.34, ShooterDust.EARTH, 1.1);
            else cast.dust.chip(px, py + 0.05, pz, -back * s + aside * c, up, -back * c - aside * s, 0.015 + 0.05 * any.nextDouble(), ShooterDust.EARTH, py, 1.3);
        }
    }

    /** Its breath is warm: one sees it, and most of it before it charges. */
    private void breathes(ShooterCast cast, double dt, double s, double c) {
        double hard = state == Monster.PAW ? 1 : state == Monster.DAZED ? 0.5 : state == Monster.RISE ? 0 : 0.22;
        // (out in one go, in again without anything to be seen)
        double u = (time * (state == Monster.PAW ? 1.7 : 0.55) + own) % 1;
        if (u > 0.45) return;
        breath += dt * 60 * hard;
        for (; breath >= 1; breath--) {
            double side = any.nextBoolean() ? 1 : -1, ahead = 1.2 + 1.6 * hard * any.nextDouble();
            cast.dust.glowing(snout[0] + 0.11 * side * c, snout[1], snout[2] - 0.11 * side * s, ahead * s * 0.8 + 0.6 * side * c, -0.5 * hard - 0.3, ahead * c * 0.8 - 0.6 * side * s, 0.07, 0.42 + 0.35 * hard, 0.10 + 0.10 * hard, ShooterDust.VAPOUR, 0.25, 0.7 + 0.5 * hard);
        }
    }

    /** Light breaks out between its open ribs. */
    private void rays(ShooterCast cast, double much, double far) {
        double c = Math.cos(yaw), s = Math.sin(yaw);
        for (int i = 0; i < 22; i++) {
            double side = i % 2 == 0 ? 1 : -1, along = -0.52 + 0.105 * (i / 2) + 0.05 * Math.sin(time * 1.3 + i), up = 0.10 + 0.34 * Math.sin(i * 1.9 + own) + 0.06 * Math.sin(time * 1.7 + i * 2), lit = much * (0.55 + 0.45 * Math.sin(time * (5 + i % 3) + i * 2.4));
            double ox = side * 0.42, oz = along * 0.7, l = far * (1.5 + 0.9 * ((i * 0.618) % 1)), tx = side * (0.42 + l), ty = up * l, tz = oz + along * l * 0.9;
            cast.scene.streaks.line(heart[0] + ox * c + oz * s, heart[1], heart[2] + oz * c - ox * s, heart[0] + tx * c + tz * s, heart[1] + ty, heart[2] + tz * c - tx * s, 0.04 + 0.03 * ((i * 0.38) % 1), 0.70 * lit, 0.32 * lit, 0.09 * lit);
        }
        for (double side = -1; side <= 1; side += 2) cast.scene.streaks.ball(heart[0] + 0.55 * side * c, heart[1], heart[2] - 0.55 * side * s, 0.75, 0.55 * much, 0.24 * much, 0.07 * much);
    }

    private double sparks;

    /** What burns in it throws sparks. */
    private void embers(ShooterCast cast, double many) {
        double c = Math.cos(yaw), s = Math.sin(yaw);
        for (sparks += many; sparks >= 1; sparks--) {
            double side = any.nextBoolean() ? 1 : -1, along = 1.1 * (any.nextDouble() - 0.5), out = 1.2 + 2.2 * any.nextDouble();
            cast.dust.spark(heart[0] + 0.6 * side * c + along * s, heart[1] + 0.5 * (any.nextDouble() - 0.5), heart[2] - 0.6 * side * s + along * c, out * side * c, 0.8 + 1.8 * any.nextDouble(), -out * side * s, 0.003 + 0.003 * any.nextDouble(), ShooterDust.EMBERS, 22, y, 0.8 + 0.8 * any.nextDouble());
        }
    }

    /** It comes up out of the ground: that breaks open round it, and runs off its back. */
    private void mound(ShooterCast cast, double dt) {
        double t = ticks, stirs = t < 44 ? 18 * smooth(t / 20) : t < 130 ? 130 : 40;
        for (clods += dt * stirs; clods >= 1; clods--) {
            double a = any.nextDouble() * 6.283, along = 1.9 * Math.cos(a), aside = 1.15 * Math.sin(a), c = Math.cos(yaw), s = Math.sin(yaw), px = x + aside * c + along * s, pz = z + along * c - aside * s, fast = t < 44 ? 0.5 : 1.8;
            double from = t < 60 ? 0.1 : any.nextDouble() * Math.max(0.1, 2.4 + (limbs.y(limbs.spine[1]) - 2.22));
            if (any.nextInt(3) > 0) cast.dust.chip(px, y + from + 0.1, pz, fast * (any.nextDouble() - 0.5), (0.3 + 1.6 * any.nextDouble()) * fast * (from > 0.5 ? 0.2 : 1), fast * (any.nextDouble() - 0.5), 0.015 + 0.06 * any.nextDouble() * Math.min(1, fast), ShooterDust.EARTH, y, 1.6);
            else cast.dust.cloud(px, y + from, pz, fast * 0.6 * Math.sin(a), 0.3 * fast, fast * 0.6 * Math.cos(a), 0.25, 1.1, 0.30, ShooterDust.EARTH, 1.7);
        }
        if (t < 130) cast.shakes(x, y, z, t < 44 ? 0.16 * smooth(t / 20) : 0.30);
    }

    private double rings;

    /** Its roar: what lies on its back jumps, and one sees it go through the air. */
    private void roars(ShooterCast cast, double dt) {
        double t = roared - 0.52;
        if (t < 0 || roared > 1.55) {
            rings = 0;
            return;
        }
        for (clods += dt * 70; clods >= 1; clods--) {
            double along = 2.4 * (any.nextDouble() - 0.5), side = any.nextBoolean() ? 1 : -1, c = Math.cos(yaw), s = Math.sin(yaw), aside = side * (0.5 + 0.4 * any.nextDouble());
            cast.dust.chip(x + aside * c + along * s, y + 2.5, z + along * c - aside * s, 1.4 * side * c, 0.6 + 1.2 * any.nextDouble(), -1.4 * side * s, 0.012 + 0.045 * any.nextDouble(), ShooterDust.EARTH, y, 1.6);
        }
        cast.shakes(x, y, z, 0.45 * (1 - t));
        double px = snout[0], py = snout[1], pz = snout[2], up = 0.42, flat = Math.sqrt(1 - up * up), nx = flat * Math.sin(yaw), nz = flat * Math.cos(yaw);
        for (int i = 0; i < 7; i++) {
            double u = t - i * 0.13, far = 13 * u;
            if (u <= 0 || far > 9) continue;
            double k = Math.pow(1 - far / 9, 1.5) * (i % 2 == 0 ? 0.36 : 0.18);
            cast.scene.streaks.ring(px + 0.8 * far * nx, py + 0.8 * far * up, pz + 0.8 * far * nz, nx, up, nz, 0.35 + 0.55 * far, 0.22, 1.15 * k, 0.62 * k, 0.24 * k, own + i);
        }
        if (rings == 0) {
            rings = 1;
            for (int i = 0; i < 30; i++) {
                double a = i * 2 * Math.PI / 30, fast = 6 + 4 * any.nextDouble();
                cast.dust.cloud(x + 1.6 * Math.sin(a), y + 0.2, z + 1.6 * Math.cos(a), fast * Math.sin(a), 0.5, fast * Math.cos(a), 0.35, 1.7, 0.24, ShooterDust.EARTH, 1.4);
            }
        }
    }

    /** What burns in it breaks out and goes out, it comes down piece by piece, and is earth again. */
    private void ends(ShooterCast cast, double dt) {
        double t = fall.age, c = Math.cos(yaw), s = Math.sin(yaw), floor = fall.low();
        if (t < 2.4) rays(cast, (t < 1.1 ? smooth(t / 0.3) * 1.5 : 1.5 * (1 - smooth((t - 1.1) / 1.3))) * (0.75 + 0.25 * Math.sin(t * 29)), 1 + 0.9 * smooth(t / 1.1));
        embers(cast, dt * (t < 1.1 ? 80 : 60 * Math.max(0, 1 - (t - 1.1) / 2.6)));
        if (fall.lands() > 0) {
            double[] where = {1.7, -1.4, 3.1};
            double along = where[Math.max(0, crashes - 1)], k = fall.lands();
            cast.slams(k > 2 ? "stamps" : "topples", x + along * s, floor + 0.2, z + along * c, k * 0.95);
            cast.shakes(x, floor, z, 0.3 * k);
            for (int i = 0; i < 12 * k; i++) {
                double a = i * 2.399, r = 1.2 + 0.9 * any.nextDouble(), fast = (1.6 + 3.2 * any.nextDouble()) * Math.min(1, k / 2.4);
                cast.dust.cloud(x + along * 0.6 * s + r * Math.sin(a), floor + 0.15, z + along * 0.6 * c + r * Math.cos(a), fast * Math.sin(a), 0.4, fast * Math.cos(a), 0.4, 1.9, 0.30, ShooterDust.EARTH, 2.0);
                cast.dust.chip(x + r * 0.7 * Math.sin(a), floor + 1.2, z + r * 0.7 * Math.cos(a), 1.6 * Math.sin(a), 1.8 * any.nextDouble(), 1.6 * Math.cos(a), 0.02 + 0.06 * any.nextDouble(), ShooterDust.EARTH, floor, 2.2);
            }
        }
        if (figure.gone <= 0.02 || figure.gone > 0.95) return;
        for (clods += dt * 120; clods >= 1; clods--) {
            double a = any.nextDouble() * 6.283, r = Math.sqrt(any.nextDouble()), along = 2.2 * r * Math.cos(a), aside = 1.2 * r * Math.sin(a), px = x + aside * c + along * s, pz = z + along * c - aside * s;
            cast.dust.cloud(px, floor + 0.15 + 1.1 * any.nextDouble() * (1 - figure.gone), pz, 0.5 * Math.sin(a), 0.15 + 0.3 * any.nextDouble(), 0.5 * Math.cos(a), 0.25, 1.1, 0.28, ShooterDust.EARTH, 1.8);
        }
    }
}
