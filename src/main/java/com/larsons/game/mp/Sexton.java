package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.g3d.world.Bvh;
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
 * The Iron Sexton as one sees it (3D-Modeling, {@code looter_shooter/sexton.py}): a chapel of boiler plate that goes about on two legs, with a gravedigger long dead at its levers. No recording moves
 * it: its feet are put on the ground one after the other and stay there ({@link Steps}), its hull turns over them on its turntable, its rams follow whatever they push, and the one inside pulls a
 * lever for everything it does. Its bell tolls as it walks. Too much steam is what it dies of in the end.
 */
final class Sexton extends Bodied {

    static final class Kin extends Bodied.Kin {
        /** By side, left first: what its drill and its gun hang from, those two, and what turns in them; the plates over its shoulders, the halves of its furnace door, its levers, the caps of its chimneys. */
        final int[] arm, tool, turns, plate, door, lever, lid;
        final int bell, clapper;
        /** Its rams: of each the bone of the cylinder and the bone of the rod, which look at each other. */
        final int[][] rams = new int[6][];

        Kin(Model model) {
            super(model, 0, (kin, world) -> new Sexton((Kin) kin, world));
            Skeleton sk = model.skeleton;
            arm = pair(sk, "drill arm", "gun arm");
            tool = pair(sk, "drill box", "gun");
            turns = pair(sk, "drill", "barrels");
            plate = pair(sk, "left shoulder", "right shoulder");
            door = pair(sk, "left door", "right door");
            lever = pair(sk, "left lever", "right lever");
            lid = pair(sk, "lid left", "lid right");
            bell = sk.bone("bell");
            clapper = sk.bone("clapper");
            for (int i = 0; i < 6; i++) {
                String ram = RAMS[i / 2] + (i % 2 == LEFT ? " ram left " : " ram right ");
                rams[i] = pair(sk, ram + 1, ram + 2);
            }
        }

        private static final String[] RAMS = {"knee", "ankle", "arm"};

        private static int[] pair(Skeleton sk, String left, String right) {
            return new int[]{sk.bone(left), sk.bone(right)};
        }

        @Override
        String[] own() {
            List<String> all = new ArrayList<>(List.of("drill arm", "gun arm", "drill box", "gun", "left shoulder", "right shoulder", "left door", "right door", "left lever", "right lever", "bell"));
            for (String ram : RAMS) for (String side : new String[]{"left", "right"}) for (int end = 1; end <= 2; end++) all.add(ram + " ram " + side + " " + end);
            return all.toArray(String[]::new);
        }
    }

    /** Under which place its ankles are on the ground as it stands, to its side and ahead; and in a foot's own space (its ankle over (0, 0)): where its ankle, its ball and its heel are, up and ahead. */
    private static final double STANDS = 0.54, BACK = -0.04;
    private static final double[] ANKLE = {0.29, 0}, BALL = {0.08, 0.25}, HEEL = {0, -0.32};
    /** How far its toes point outward. */
    private static final double OUT = 0.10;
    /** The joint its hull turns on; how high that is. */
    private static final double TABLE = 1.58;
    /** Where its things are on its hull, as it stands: the glass of its lamp, its whistle, its furnace, the tops of its chimneys, and where steam comes out at its sides. */
    private static final double[] LAMP = {0, 3.165, 0.70}, WHISTLE = {0, 3.02, -0.50}, FIRE = {0, 2.05, -0.92};
    private static final double[][] CHIMNEYS = {{0.37, 3.72, -0.71}, {-0.36, 3.32, -0.69}}, LEAKS = {{0.74, 2.44, -0.02}, {-0.74, 2.44, -0.02}, {0.72, 1.98, 0.06}, {-0.72, 1.98, 0.06}, {0.62, 1.72, -0.30}, {-0.62, 1.72, -0.30}};
    /** How long what it does takes, in ticks, as the rules have it. */
    private static final int AIMS = 46, EACH = 5, STAMPS = 40, LIFTS = 46, LUNGES = 52;
    /** How deep in the ground it is before it comes up. */
    private static final double DEEP = 4.7;
    private static final double[] LIGHT = {1.0, 0.66, 0.32};
    private static final float[] EMBER = {0.24f, 0.075f, 0.012f};

    /**
     * What it does with its body, the numbers of a row: how much higher its hips are than as it stands, how far ahead and to its left of there; how far its hull leans ahead and over to its right,
     * and how far it is turned to its left; how far its gun is raised, and how far the arm of that swings back; the same of its drill; how far its left and its right lever are pushed (less than 0:
     * pulled); and how far the driver leans ahead.
     */
    private static final int UP = 0, AHEAD = 1, ASIDE = 2, PITCH = 3, ROLL = 4, TWIST = 5, GUN = 6, DRILL = 8, LEVERS = 10, NOD = 12, ALL = 13;

    /** It settles on its legs while its barrels begin to turn; there it stays as long as it fires. */
    private static final Course AIM = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{12, -0.05, -0.04, 0, -0.06, 0, -0.06, 0.05, 0.18, -0.05, 0.05, 0.1, -0.8, -0.1},
            new double[]{32, -0.13, 0.02, 0, 0.05, 0, 0.07, 0, -0.14, -0.16, 0.18, 0.2, 0.7, 0.4},
            new double[]{AIMS, -0.13, 0.03, 0, 0.06, 0, 0.06, 0, -0.12, -0.18, 0.20, 0.2, 1.0, 0.5},
            new double[]{58, -0.10, 0.02, 0, 0.03, 0, 0.02, 0.10, -0.05, -0.12, 0.12, 0.1, -0.7, 0},
            new double[]{84, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** All its weight goes over on its left leg, up with the right one, and down. */
    private static final Course STAMP = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{9, -0.11, -0.02, 0.17, -0.03, -0.05, 0.05, 0.12, 0, 0.10, 0, 0, 0.6, 0},
            new double[]{24, -0.05, -0.09, 0.36, -0.15, -0.13, 0.13, 0.30, 0, 0.26, 0, 0.1, 1.0, -0.2},
            new double[]{34, -0.03, -0.13, 0.38, -0.20, -0.15, 0.15, 0.38, 0.05, 0.34, 0.05, 0.1, 1.1, -0.3},
            new double[]{STAMPS, -0.25, 0.16, 0.10, 0.22, 0.09, -0.06, -0.22, 0, -0.18, 0, 0, -1.0, 0.5},
            new double[]{47, -0.29, 0.18, 0.06, 0.19, 0.06, -0.04, -0.14, 0, -0.10, 0, 0, -0.9, 0.3},
            new double[]{66, -0.07, 0.05, 0, 0.03, 0, 0, 0.03, 0, 0.03, 0, 0, -0.2, 0},
            new double[]{82, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** It draws its drill back and turns its hull with it, its gun up and out of the way; then all of that goes ahead at once. */
    private static final Course BORE = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{14, -0.10, -0.07, 0, -0.05, 0, 0.22, 0.45, 0.10, 0.05, 0.45, -0.6, 0, 0},
            new double[]{33, -0.24, -0.22, 0, -0.09, 0.03, 0.46, 1.15, 0.25, 0.12, 0.90, -1.0, 0, -0.2},
            new double[]{44, -0.26, -0.26, 0, -0.10, 0.03, 0.50, 1.22, 0.25, 0.14, 0.95, -1.1, 0, -0.3},
            new double[]{51, -0.18, 0.22, 0, 0.25, 0, -0.30, 1.22, 0.30, -0.18, -0.48, 1.1, 0, 0.6},
            new double[]{LIFTS + LUNGES, -0.18, 0.22, 0, 0.25, 0, -0.30, 1.22, 0.30, -0.18, -0.48, 1.0, 0, 0.6},
            new double[]{112, -0.16, -0.10, 0, -0.14, 0, -0.05, 0.60, 0.10, 0, 0, -0.9, 0, -0.4},
            new double[]{138, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** Its drill is in the wall, and does not come out again: it pulls once, and again, and at the third time it is free. */
    private static final Course STUCK = new Course(
            new double[]{0, -0.18, 0.22, 0, 0.25, 0, -0.30, 1.22, 0.30, -0.18, -0.48, 1.0, 0, 0.6},
            new double[]{4, -0.27, 0.36, 0, 0.37, 0.03, -0.33, 0.95, 0.25, -0.20, -0.30, 1.0, 0.4, 1.2},
            new double[]{15, -0.18, 0.17, 0, 0.17, 0.02, -0.28, 0.50, 0.15, -0.20, -0.42, 0.4, 0.2, 0.4},
            new double[]{34, -0.17, 0.15, 0, 0.15, 0, -0.28, 0.20, 0.05, -0.20, -0.44, 0.1, 0, 0.1},
            new double[]{43, -0.29, -0.07, 0, -0.11, 0.05, -0.23, 0.15, 0, -0.12, -0.58, -1.0, -0.4, -0.5},
            new double[]{54, -0.17, 0.13, 0, 0.13, 0, -0.28, 0.10, 0, -0.20, -0.42, 0.2, 0, 0.2},
            new double[]{68, -0.31, -0.11, 0, -0.15, -0.06, -0.21, 0.10, 0, -0.10, -0.60, -1.1, -0.6, -0.6},
            new double[]{79, -0.17, 0.13, 0, 0.13, 0, -0.28, 0.10, 0, -0.20, -0.42, 0.3, 0, 0.2},
            new double[]{97, -0.34, -0.15, 0, -0.21, 0.04, -0.16, 0.10, 0, -0.06, -0.62, -1.1, -1.0, -0.8},
            new double[]{105, -0.20, -0.40, 0, -0.28, 0.02, 0.16, 0.35, 0.05, 0.32, 0.30, -1.1, -1.0, -1.0},
            new double[]{118, -0.18, -0.24, 0, 0.09, -0.03, 0.05, 0, 0, -0.10, 0.05, 0.4, 0.4, 0.4},
            new double[]{140, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    /** Too hot to go on: it sinks down on its haunches, and everything hangs. */
    private static final Course VENT = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{9, -0.05, 0, 0, -0.07, 0, 0, 0.06, 0, 0.06, 0, -0.7, -0.7, -0.2},
            new double[]{18, 0, -0.03, 0, -0.11, 0, 0, 0.10, 0, 0.10, 0, -1.1, -1.1, -0.6},
            new double[]{36, -0.48, -0.04, 0, 0.20, 0.02, 0, -0.46, 0.22, -0.42, 0.22, 0.5, 0.5, 1.3},
            new double[]{44, -0.43, -0.04, 0, 0.17, 0.02, 0, -0.40, 0.18, -0.36, 0.18, 0.4, 0.4, 1.4},
            new double[]{152, -0.46, -0.04, 0, 0.20, -0.02, 0, -0.46, 0.20, -0.42, 0.20, 0.4, 0.4, 1.5},
            new double[]{170, -0.24, -0.03, 0, 0.04, 0, 0, -0.10, 0.05, -0.10, 0.05, -0.9, -0.9, -0.3},
            new double[]{182, 0.02, 0, 0, -0.05, 0, 0, 0.08, 0, 0.08, 0, 0.4, 0.4, 0},
            new double[]{200, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
    private static final Course ROARS = new Course(
            new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            new double[]{16, -0.19, 0.04, 0, 0.13, 0, 0, -0.28, 0.12, -0.28, 0.12, 0.8, 0.8, 0.7},
            new double[]{30, -0.02, -0.06, 0, -0.15, 0, 0, 0.80, -0.20, 0.80, -0.20, -1.1, -1.1, -0.8},
            new double[]{76, -0.02, -0.06, 0, -0.17, 0, 0, 0.88, -0.22, 0.88, -0.22, -1.2, -1.2, -0.9},
            new double[]{104, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});

    private final Kin kin;
    private final Steps steps;
    private final Steps.Foot[] feet = {new Steps.Foot(STANDS, BACK, 0), new Steps.Foot(-STANDS, BACK, 0.5)};
    /** Which way each of its feet points in the room. */
    private final double[] faces = new double[2];
    private final double[][] restFoot = new double[2][], restToes = new double[2][], restTool = new double[2][], restHand = new double[2][], wrist = new double[2][];
    private final Rags rags;
    private final Bvh.Hit wall = new Bvh.Hit();
    private final float[] core = {1, 1, 1}, glass = {1, 1, 1}, red = {0, 0, 0};
    /** What it wears, with the skin of its barrels that glows and without that. */
    private List<Figure.Worn> cold = List.of(), glowing = List.of();

    /** What it does with its body: the course it is on, how far into that, what comes of that; and what it did when something new began, and how much is left of it. */
    private Course does;
    private double swung, mixes;
    private final double[] act = new double[ALL], had = new double[ALL], now = new double[ALL];
    private int lost, stamping = RIGHT;
    /** How fast it runs behind its drill, 0 to 1; how far it has its prey before its gun; which way that points then, to its left and up; how far it is thrown back by its shots. */
    private double runs, aims, toYaw, toPitch, kicks;
    /** How many rounds of this burst have left it; how hot its barrels are; how fast its drill and its barrels turn, radians a second, and how far they have. */
    private int shots;
    private double heat;
    private final double[] turning_ = new double[2], turned = new double[2], levers = new double[2];
    /** How far its steps shake it down on its legs, its bell and the clapper in that swing over to its right, its chimneys' caps are up and its doors open; and how fast each of these changes. */
    private double dips, dipping, bell, ringing, clapper, clapping, slow;
    private final double[] lids = new double[2], lidsV = new double[2], doors = new double[2], doorsV = new double[2];
    /** What has just happened, for {@link #shows}: a foot that came down, how hard; how hard its bell was struck, and a cap or a door has clapped shut; and what it did. */
    private final double[] treads = new double[2];
    private double rings, claps, slams;
    private boolean fires, stamped, crashed, free, opened;
    private double roared = 9, risen, smokes, steam, clods, sparks;
    private double wallX, wallY, wallZ, trembles;
    private final double[] muzzle = new double[3], port = new double[3], lamp = new double[3], furnace = new double[3], tip = new double[3], a = new double[3], b = new double[3];
    private final double[][] sees = new double[2][3];
    private Random any = new Random();

    private Sexton(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        size = 2.6;
        girth = 2.6;
        crown = new double[]{0, 0.12, 0.05};
        fastest = 16;
        shines = LIGHT;
        figure.ember = EMBER;
        rags = new Rags(sk, new String[]{"lantern 1", "scarf 1"}, new double[]{0.30, 0.16}, new double[]{3, 12});
        // (its lantern is of iron, and its hanger is stiff: it nods with each step, it does not fly about)
        rags.heavy = 20;
        rags.keeps = 0.05;
        rags.spared = 0.45;
        rags.wind = 0.6;
        steps = new Steps(world.rays, feet);
        steps.looks = 1.2;
        steps.slack = 0.17;
        steps.shuffles = 0.95;
        double[] o = new double[3], p = new double[3];
        for (int s = 0; s < 2; s++) {
            restFoot[s] = limbs.turn(limbs.foot[s], new double[4]);
            restToes[s] = limbs.turn(limbs.toes[s], new double[4]);
            restTool[s] = limbs.turn(kin.tool[s], new double[4]);
            // his hands lie on the levers: where, as those have it
            double[] l = limbs.turn(kin.lever[s], new double[4]), back = {-l[0], -l[1], -l[2], l[3]};
            limbs.at(kin.lever[s], o);
            limbs.at(limbs.hand[s], p);
            wrist[s] = Limbs.rotate(back, p[0] - o[0], p[1] - o[1], p[2] - o[2], new double[3]);
            restHand[s] = Limbs.then(limbs.turn(limbs.hand[s], new double[4]), back);
        }
        lies = 4.4;
        crumbles = 2.4;
    }

    @Override
    void dresses(Random n) {
        any = new Random(n.nextLong());
        cold = new ArrayList<>();
        glowing = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            Figure.Worn w = new Figure.Worn(p, switch (p.name) {
                case "Eyes" -> eyes;
                case "Fire" -> core;
                case "Lamp" -> glass;
                case "Heat" -> red;
                default -> ONE;
            }, null, null);
            glowing.add(w);
            if (!p.name.equals("Heat")) cold.add(w);
        }
        figure.worn = figure.seen = cold;
        figure.middle = 2.0f;
        figure.reach = 3.6f;
        steps.anew();
        steps.round = 0;
        rags.anew();
        does = null;
        lost = shots = 0;
        stamping = RIGHT;
        swung = mixes = runs = aims = toYaw = toPitch = kicks = heat = dips = dipping = bell = ringing = clapper = clapping = slow = rings = claps = slams = risen = smokes = steam = clods = sparks = trembles = 0;
        roared = 9;
        fires = stamped = crashed = free = opened = false;
        for (double[] d : new double[][]{act, had, now, turning_, turned, levers, lids, lidsV, doors, doorsV, treads, faces}) Arrays.fill(d, 0);
    }

    /** So many ticks to begin something, and fewer the angrier it is. */
    private double ready(int ticks) {
        return Math.round(ticks * (1 - 0.07 * lost));
    }

    /** Iron: what hits it hardly moves it. */
    @Override
    double flinches(double high) {
        return 0.07;
    }

    // ------------------------------------------------------------------------------------------------ what it does

    /** It does something new. What it did before goes on to its end, unless there is something to be done with its body now. */
    private void begins() {
        lost = health > 0.75 ? 0 : health > 0.5 ? 1 : health > 0.25 ? 2 : 3;
        Course c = switch (state) {
            case Monster.AIM -> AIM;
            case Monster.SLAM -> STAMP;
            case Monster.DRILL -> BORE;
            case Monster.DAZED -> STUCK;
            case Monster.VENT -> VENT;
            case Monster.ROAR -> ROARS;
            default -> null;
        };
        // (a foot comes down as what led up to it ends)
        if (was == Monster.SLAM) {
            stamped = placed;
            swung = Math.max(swung, STAMPS);
            Steps.Foot f = feet[stamping];
            double s = stamping == LEFT ? 1 : -1, sy = Math.sin(yaw), cy = Math.cos(yaw);
            f.x = x + s * 0.40 * cy + 0.58 * sy;
            f.z = z + 0.58 * cy - s * 0.40 * sy;
            f.y = y;
            f.up = -1;
            dipping -= 1.4;
        }
        if (was == Monster.AIM && state != Monster.FIRE || was == Monster.FIRE) swung = Math.max(swung, AIMS);
        if (was == Monster.DRILL) swung = Math.max(swung, LIFTS + LUNGES);
        if (state == Monster.FIRE) shots = 0;
        if (state == Monster.ROAR) roared = 0;
        if (state == Monster.SLAM) {
            // with the foot on whose side they are
            double side = prey == null ? any.nextDouble() - 0.5 : (prey[0] - x) * Math.cos(yaw) - (prey[2] - z) * Math.sin(yaw);
            stamping = side > 0 ? LEFT : RIGHT;
        }
        if (state == Monster.DAZED) {
            crashed = placed;
            boolean met = world.rays.hit((float) x, (float) (y + 1.6), (float) z, (float) Math.sin(yaw), 0, (float) Math.cos(yaw), 4.2f, wall);
            double far = met ? wall.t : 1.3;
            wallX = x + far * Math.sin(yaw) + 0.30 * Math.cos(yaw);
            wallY = y + 1.6;
            wallZ = z + far * Math.cos(yaw) - 0.30 * Math.sin(yaw);
        }
        if (was == Monster.RISE) {
            steps.anew();
            eases(0.15);
        }
        if (c == null) return;
        System.arraycopy(act, 0, had, 0, ALL);
        mixes = placed ? 1 : 0;
        does = c;
        swung = 0;
    }

    /** How far it is into that, and what comes of it for its body. */
    private void goes(double dt) {
        double before = swung, at = switch (state) {
            case Monster.AIM -> Math.min(AIMS, ticks * AIMS / ready(AIMS));
            case Monster.FIRE -> AIMS;
            case Monster.SLAM -> ticks * STAMPS / ready(STAMPS);
            case Monster.DRILL, Monster.DAZED, Monster.VENT, Monster.ROAR -> ticks;
            default -> swung + dt * 60;
        };
        swung = Math.max(swung, at);
        if (does != null) does.at(swung, act);
        else Arrays.fill(act, 0);
        free = does == STUCK && before < 98 && swung >= 98;
        opened = does == VENT && before < 20 && swung >= 20;
        if (does == STAMP && stamping == LEFT) {
            // (the course is of its right foot)
            for (int k : new int[]{ASIDE, ROLL, TWIST}) act[k] = -act[k];
            double l = act[LEVERS];
            act[LEVERS] = act[LEVERS + 1];
            act[LEVERS + 1] = l;
        }
        if (does != null && swung >= does.lasts) does = null;
        mixes = Math.max(0, mixes - dt / 0.22);
        double k = smooth(mixes);
        for (int i = 0; i < ALL; i++) now[i] = act[i] += (had[i] - act[i]) * k;
        if (state != Monster.FIRE) return;
        int n = (int) (ticks / EACH) + 1;
        if (n > shots) {
            shots = n;
            fires = true;
            kicks = 1;
            heat = Math.min(1, heat + 0.045);
        }
    }

    @Override
    void moves(double dt) {
        System.arraycopy(of.stands, 0, pose, 0, pose.length);
        limbs.take(pose);
        if (state != was) begins();
        goes(dt);
        roared += dt;
        kicks *= Math.exp(-dt * 20);
        runs += ((state == Monster.DRILL && ticks >= LIFTS - 2 ? 1 : 0) - runs) * (placed ? Math.min(1, dt * 9) : 1);
        aims += ((state == Monster.AIM || state == Monster.FIRE ? 1 : 0) - aims) * Math.min(1, dt * 6);
        turns(dt);
        springs(dt);
        if (state == Monster.RISE) rises(dt);
        else {
            sank = 0;
            stands(dt);
        }
        loose();
        lights(dt);
    }

    /** On its legs, however fast it goes. */
    private void stands(double dt) {
        double v = speed, goes = smooth(v / 0.8), r = runs, stride = (1.02 + 0.46 * v) * (1 - r) + 4.3 * r, stands = 0.58 * (1 - r) + 0.36 * r, high = (0.20 + 0.10 * goes) * (1 - r) + 0.44 * r;
        // (the foot it stamps with is not to go anywhere else)
        if (state != Monster.SLAM) steps.update(dt, x, y, z, yaw, vx, vz, turning, stride, stands, high);
        for (int i = 0; i < 2; i++) {
            double to = yaw + (i == LEFT ? OUT : -OUT);
            if (!placed) faces[i] = to;
            else if (feet[i].put) faces[i] = to;
            else if (feet[i].up >= 0) faces[i] += wrap(to - faces[i]) * Math.min(1, dt * 9);
            if (state == Monster.SLAM || !feet[i].put || !placed) continue;
            double hard = 0.30 + 0.45 * goes + 0.35 * r;
            treads[i] = hard;
            dipping -= 0.35 + 0.55 * goes;
            ringing += (i == LEFT ? 1 : -1) * (0.7 + 1.3 * goes);
            for (int k = 0; k < 2; k++) lidsV[k] += 7 + 6 * goes + 3 * any.nextDouble();
        }
        // how it goes over from one foot to the other: 1 over its left one, −1 over its right one
        double beat = 2 * Math.PI * (steps.round - stands / 2), side = Math.cos(beat) * goes, bob = 0.028 * goes * Math.cos(2 * beat);
        slow += (v - slow) * Math.min(1, dt * 2.2);
        double lean = clamp((v - slow) * 0.045, -0.12, 0.14) + 0.02 * goes, shakes = trembles * Math.sin(time * 67);
        double hips = wrap((faces[LEFT] - OUT + wrap(faces[RIGHT] + OUT - faces[LEFT] + OUT) / 2) - yaw), swings = -0.09 * goes * Math.cos(2 * Math.PI * steps.round);
        trunk(now[UP] - 0.04 - 0.12 * goes - 0.04 * r + bob + dips + 0.010 * shakes, now[AHEAD] - 0.03 * kicks, now[ASIDE] + 0.13 * side, now[PITCH] + lean - 0.022 * kicks + 0.05 * bowed + 0.008 * shakes,
                now[ROLL] - 0.055 * side + 0.05 * leant, now[TWIST] - 0.012 * kicks + 0.006 * Math.sin(time * 83) * clamp(Math.abs(turning), 0, 1), clamp(hips, -0.8, 0.8) + swings);
        arms();
        drives(dt, side);
        double c = Math.cos(yaw), s = Math.sin(yaw);
        for (int i = 0; i < 2; i++) {
            Steps.Foot f = feet[i];
            double dx = f.x - x, dz = f.z - z, t = steps.round - f.begins, h, toes, most = 0.40 + 0.25 * r;
            t -= Math.floor(t);
            if (f.up < 0) {
                double p = clamp(t / stands, 0, 1);
                h = goes * (most * smooth((p - 0.60) / 0.40) - 0.20 * (1 - smooth(p / 0.20)));
                toes = Math.min(0, h);
            } else {
                double q = f.up;
                h = goes * (most * (1 - smooth((q - 0.10) / 0.50)) - 0.20 * smooth((q - 0.55) / 0.40)) + (1 - goes) * 0.12 * Math.sin(Math.PI * q);
                toes = h * smooth(q / 0.25) + 0.20 * Math.sin(Math.PI * q);
            }
            double px = dx * c - dz * s, py = f.y - y, pz = dx * s + dz * c;
            if (state == Monster.SLAM && i == stamping) {
                // up beside the other one's knee, and down in front of it
                double lifts = smooth((swung - 6) / 17) * (1 - Math.pow(clamp((swung - 35) / (STAMPS - 35.0), 0, 1), 2)), out = smooth((swung - 8) / 22), sign = i == LEFT ? 1 : -1;
                px += (sign * 0.42 - px) * out;
                py += 0.74 * lifts - py * out;
                pz += (0.58 - pz) * out;
                h = 0.38 * smooth((swung - 5) / 10) * (1 - smooth((swung - 20) / 12)) - 0.16 * lifts * smooth((swung - 22) / 8);
                toes = h + 0.12 * lifts;
            }
            foot(i, px, py, pz, wrap(faces[i] - yaw), h, toes, f.way[0] * c - f.way[2] * s, f.way[1], f.way[0] * s + f.way[2] * c);
        }
        rams(6);
    }

    /**
     * Out of the ground: that trembles, the point of its drill breaks through and turns there; then all of it comes up after that, in two heaves, with earth running off its roof and its bell tolling.
     * At last it puts one foot out of the hole beside it, and then the other.
     */
    private void rises(double dt) {
        double t = ticks, up = -DEEP + 1.35 * smooth((t - 10) / 26) + 1.65 * smooth((t - 52) / 24) + 1.70 * smooth((t - 80) / 26);
        sank = up;
        double reach = 1 - smooth((t - 112) / 26), shakes = Math.sin(time * 61) * smooth(t / 12) * (1 - smooth((t - 104) / 20));
        trembles = shakes;
        trunk(0.02 * shakes + dips, 0, 0.012 * Math.sin(time * 53) * (1 - smooth((t - 100) / 12)), -0.10 * reach + 0.10 * smooth((t - 106) / 8) * (1 - smooth((t - 116) / 20)), 0.05 * Math.sin(t * 0.13) * reach, 0.10 * Math.sin(t * 0.09) * reach, 0);
        now[DRILL] = 1.42 * reach;
        now[DRILL + 1] = -0.62 * reach;
        now[GUN] = -0.75 * reach;
        now[GUN + 1] = 0.40 * reach;
        now[LEVERS] = -0.9 + 1.8 * smooth(Math.sin(t * 0.16) * 0.5 + 0.5) * reach;
        now[LEVERS + 1] = 0.9 - 1.8 * smooth(Math.sin(t * 0.16) * 0.5 + 0.5) * reach;
        now[NOD] = -0.4 * reach;
        arms();
        drives(dt, 0);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1, at = t - (i == LEFT ? 100 : 112), lifts = smooth(at / 7) * (1 - Math.pow(clamp((at - 8) / 6, 0, 1), 2)), out = smooth(at / 11);
            // (as long as it has nothing to stand on its legs hang)
            foot(i, side * (STANDS - 0.10 * (1 - out)), Math.min(0.9, (0.40 * lifts - up) * out), BACK - 0.05 * (1 - out) + 0.20 * lifts, side * OUT, 0.55 * (1 - out) + 0.2 * lifts, 0.75 * (1 - out) + 0.3 * lifts, 0, 1, 0);
            double before = at - dt * 60;
            if (before < 14 && at >= 14) {
                treads[i] = 1.2;
                dipping -= 1.0;
            }
        }
        rams(6);
        if (t > 60 && risen <= 60) ringing += 2.2;
        if (t > 84 && risen <= 84) ringing -= 3.4;
        if (t > 106 && risen <= 106) ringing += 3.0;
        risen = t;
    }

    // ------------------------------------------------------------------------------------------------ its body

    /**
     * Its hips so much higher than as it stands, ahead of there and to its left, turned {@code hips} to its left as its feet have it; and its hull on them, that leans ahead and over to its right and
     * is turned {@code twist} to its left of where it faces.
     */
    private void trunk(double up, double ahead, double aside, double pitch, double roll, double twist, double hips) {
        limbs.turn(limbs.hips, 0, 1, 0, hips);
        limbs.turn(limbs.hips, 0, 0, 1, roll * 0.45);
        limbs.move(limbs.hips, aside, up, ahead);
        limbs.turn(limbs.spine[0], 0, 1, 0, twist - hips);
        limbs.turn(limbs.spine[0], 1, 0, 0, pitch);
        limbs.turn(limbs.spine[0], 0, 0, 1, roll * 0.55);
        limbs.turn(limbs.spine[0], hull);
        Limbs.rotate(hull, 1, 0, 0, across);
    }

    /** How its hull is turned just now, and which way is to its left then. */
    private final double[] hull = new double[4], across = new double[3];

    /** Its arms swing about its shoulders; what they carry points where it is to, whatever its hull does. */
    private void arms() {
        for (int i = 0; i < 2; i++) {
            int k = i == LEFT ? DRILL : GUN;
            double back = now[k + 1] - 1.1 * dips + (i == RIGHT ? 0.05 * kicks : 0), up = now[k] - 0.09 + 0.9 * dips, aside = 0;
            limbs.turn(kin.arm[i], across[0], across[1], across[2], back);
            limbs.turn(kin.plate[i], across[0], across[1], across[2], 0.35 * back);
            if (i == RIGHT) {
                aim();
                up += (toPitch - up) * smooth(aims) + 0.010 * kicks * Math.sin(time * 97);
                aside = toYaw * smooth(aims);
            } else {
                // (its drill goes in before the middle of it)
                aside = -0.24 * smooth(runs + (does == STUCK && swung < 100 ? 1 : 0));
            }
            double lean = Math.atan2(across[1], Math.hypot(across[0], across[2]));
            limbs.set(kin.tool[i], Limbs.then(restTool[i], Limbs.then(Limbs.then(Limbs.about(0, 0, 1, lean * 0.7), Limbs.about(1, 0, 0, -up)), Limbs.about(0, 1, 0, aside))));
        }
    }

    /** Which way its gun has to point for its rounds to go where it looks: they cross the line ahead of it as far away as they are. */
    private void aim() {
        if (prey == null) return;
        double far = Math.max(3, Math.hypot(prey[0] - x, prey[2] - z)), px = limbs.x(kin.tool[RIGHT]), py = limbs.y(kin.tool[RIGHT]), pz = limbs.z(kin.tool[RIGHT]);
        toYaw = Math.atan2(-px, far - pz);
        toPitch = clamp(Math.atan2(prey[1] - 0.55 - y - sank - py, far - pz), -0.7, 0.7);
    }

    /** The one at its levers: he pulls them for whatever it does, and looks at whom he is after. */
    private void drives(double dt, double side) {
        double goes = smooth(speed / 0.8), slack = does == VENT && swung > 24 && swung < 158 ? 1 : 0;
        for (int i = 0; i < 2; i++) {
            double want = now[LEVERS + i] + 0.75 * (i == LEFT ? side : -side) + (state == Monster.FIRE && i == RIGHT ? 0.10 * Math.sin(time * 71) : 0) + 0.04 * Math.sin(time * 2.3 + i * 2 + own);
            levers[i] += (clamp(want, -1.2, 1.2) - levers[i]) * Math.min(1, dt * 15);
            limbs.turn(kin.lever[i], across[0], across[1], across[2], 0.33 * levers[i]);
        }
        double both = (levers[LEFT] + levers[RIGHT]) / 2, one = levers[LEFT] - levers[RIGHT];
        limbs.turn(limbs.spine[1], across[0], across[1], across[2], 0.10 * now[NOD] + 0.07 * both + 0.6 * dips);
        limbs.turn(limbs.spine[1], hull(0, 1, 0, a)[0], a[1], a[2], -0.08 * one);
        limbs.turn(limbs.spine[2], across[0], across[1], across[2], 0.07 * now[NOD] + 0.05 * both);
        limbs.turn(limbs.neck, across[0], across[1], across[2], 0.16 * now[NOD] + 1.2 * dips);
        looks(dt, 0.85 * (1 - slack), 0.85, -0.7, 0.55);
        if (slack > 0) limbs.turn(limbs.head, across[0], across[1], across[2], 0.35 + 0.05 * Math.sin(time * 1.9));
        if (roared > 0.45 && roared < 1.4) limbs.turn(limbs.head, across[0], across[1], across[2], -0.30 + 0.05 * Math.sin(time * 60));
        for (int i = 0; i < 2; i++) {
            double[] l = limbs.turn(kin.lever[i], new double[4]), w = Limbs.rotate(l, wrist[i][0], wrist[i][1], wrist[i][2], new double[3]), out = hull(i == LEFT ? 0.65 : -0.65, -0.60, -0.45, new double[3]);
            limbs.reach(i, limbs.x(kin.lever[i]) + w[0], limbs.y(kin.lever[i]) + w[1], limbs.z(kin.lever[i]) + w[2], out[0], out[1], out[2]);
            limbs.set(limbs.hand[i], Limbs.then(restHand[i], l));
        }
    }

    /** A way as its hull has it. */
    private double[] hull(double x, double y, double z, double[] out) {
        return Limbs.rotate(hull, x, y, z, out);
    }

    /**
     * A foot whose ankle, were it flat on the ground, would be over the place (px, py, pz) in its own space: turned {@code turned} to its left, its heel up by {@code h} radians (less than 0: its toes),
     * the toes themselves by {@code toes}; the ground faces the way (wx, wy, wz) there.
     */
    private void foot(int s, double px, double py, double pz, double turned, double h, double toes, double wx, double wy, double wz) {
        double[] about = h > 0 ? BALL : HEEL;
        double c = Math.cos(h), n = Math.sin(h), up = ANKLE[0] - about[0], on = ANKLE[1] - about[1], ay = about[0] + up * c - on * n, az = about[1] + up * n + on * c, ct = Math.cos(turned), st = Math.sin(turned);
        double tilt = clamp(Math.atan2(wx * st + wz * ct, Math.max(0.2, wy)), -0.5, 0.5), lean = clamp(Math.atan2(wx * ct - wz * st, Math.max(0.2, wy)), -0.5, 0.5);
        double mid = (turned + Math.atan2(-limbs.z(limbs.thigh[LEFT]) + limbs.z(limbs.thigh[RIGHT]), limbs.x(limbs.thigh[LEFT]) - limbs.x(limbs.thigh[RIGHT]))) / 2, side = s == LEFT ? 0.12 : -0.12;
        limbs.step(s, px + az * st, py + ay, pz + az * ct, side * Math.cos(mid) + Math.sin(mid), 0, Math.cos(mid) - side * Math.sin(mid));
        double[] over = Limbs.then(Limbs.about(0, 0, 1, -lean), Limbs.about(0, 1, 0, turned));
        limbs.set(limbs.foot[s], Limbs.then(restFoot[s], Limbs.then(Limbs.about(1, 0, 0, h + tilt), over)));
        limbs.set(limbs.toes[s], Limbs.then(restToes[s], Limbs.then(Limbs.about(1, 0, 0, toes + tilt), over)));
    }

    /** The two ends of each ram look at each other. */
    private void rams(int some) {
        for (int i = 0; i < some; i++) {
            int from = kin.rams[i][0], to = kin.rams[i][1];
            double dx = limbs.x(to) - limbs.x(from), dy = limbs.y(to) - limbs.y(from), dz = limbs.z(to) - limbs.z(from);
            for (int e = 0; e < 2; e++) {
                double[] turn = limbs.turn(kin.rams[i][e], new double[4]), y = Limbs.rotate(turn, 0, 1, 0, a);
                double sign = e == 0 ? 1 : -1;
                limbs.set(kin.rams[i][e], Limbs.then(turn, Limbs.onto(y[0], y[1], y[2], sign * dx, sign * dy, sign * dz)));
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ what turns, swings and flaps on it

    /** Its barrels and its drill. */
    private void turns(double dt) {
        double barrels = switch (state) {
            case Monster.AIM -> 25 * Math.pow(clamp(swung / AIMS, 0, 1), 1.4);
            case Monster.FIRE -> 25;
            case Monster.ROAR -> ticks > 20 && ticks < 80 ? 18 : 0;
            default -> 0;
        }, drill = switch (state) {
            case Monster.DRILL -> 5 + 17 * smooth(ticks / LIFTS);
            case Monster.ROAR -> ticks > 20 && ticks < 80 ? 14 : 0;
            case Monster.RISE -> 20 * (1 - smooth((ticks - 104) / 20));
            // (it still turns when it goes in, and again as it is to come out)
            case Monster.DAZED -> ticks < 8 ? 12 : ticks > 38 && ticks < 104 ? -5 * Math.max(0, Math.sin((ticks - 38) * 0.24)) : 0;
            default -> 0;
        };
        turning_[RIGHT] += (barrels - turning_[RIGHT]) * Math.min(1, dt * (barrels > turning_[RIGHT] ? 9 : 1.6));
        turning_[LEFT] += (drill - turning_[LEFT]) * Math.min(1, dt * (Math.abs(drill) > Math.abs(turning_[LEFT]) ? 8 : state == Monster.DAZED ? 12 : 2.2));
        for (int i = 0; i < 2; i++) turned[i] = (turned[i] + turning_[i] * dt) % (2 * Math.PI);
        heat = Math.max(0, heat - dt * (state == Monster.FIRE ? 0 : state == Monster.VENT ? 0.45 : 0.10));
    }

    /** What a step does to it, its bell, its chimneys' caps and its doors: each on its spring. */
    private void springs(double dt) {
        boolean vents = state == Monster.VENT && swung > 20 && swung < 166, blows = vents || state == Monster.ROAR && ticks > 24 && ticks < 84;
        double open = vents ? 1.95 : 0;
        if (state == Monster.ROAR && ticks > 20 && ticks < 84) ringing += dt * 46 * Math.signum(Math.sin(ticks * 0.105)) * (1 - Math.abs(bell) / 0.6);
        for (double left = dt; left > 0; left -= 1 / 120.0) {
            double t = Math.min(left, 1 / 120.0);
            dipping += (-260 * dips - 19 * dipping) * t;
            dips = clamp(dips + dipping * t, -0.16, 0.10);
            // (its bell has room for so much and no more; and its clapper in it)
            ringing += (-38 * bell - 0.9 * ringing) * t;
            bell += ringing * t;
            if (Math.abs(bell) > 0.52) {
                bell = Math.copySign(0.52, bell);
                ringing *= -0.2;
            }
            clapping += (-58 * clapper - 0.5 * clapping) * t;
            clapper += clapping * t;
            double off = clapper - bell;
            if (Math.abs(off) > 0.27) {
                double hard = (clapping - ringing) * Math.signum(off);
                if (hard > 0.6) rings = Math.max(rings, hard);
                clapper = bell + Math.copySign(0.27, off);
                if (hard > 0) clapping = ringing - (clapping - ringing) * 0.35;
            }
            for (int k = 0; k < 2; k++) {
                if (blows && any.nextDouble() < t * 16) lidsV[k] += 5 + 11 * any.nextDouble();
                lidsV[k] += (-95 * lids[k] - 22 - 3 * lidsV[k]) * t;
                lids[k] += lidsV[k] * t;
                if (lids[k] <= 0) {
                    if (lidsV[k] < -3) claps = Math.max(claps, -lidsV[k] * 0.06);
                    lids[k] = 0;
                    lidsV[k] = Math.max(0, -0.25 * lidsV[k]);
                } else if (lids[k] > 1.9) {
                    lids[k] = 1.9;
                    lidsV[k] = 0;
                }
                doorsV[k] += ((open - doors[k]) * (open > 0 ? 95 : 160) - doorsV[k] * (open > 0 ? 9 : 14)) * t;
                doors[k] += doorsV[k] * t;
                if (doors[k] < 0) {
                    if (doorsV[k] < -2) slams = Math.max(slams, -doorsV[k] * 0.12);
                    doors[k] = 0;
                    doorsV[k] *= -0.25;
                } else if (doors[k] > 2.25) {
                    doors[k] = 2.25;
                    doorsV[k] *= -0.4;
                }
            }
        }
    }

    /** ... as its bones have it. */
    private void loose() {
        for (int i = 0; i < 2; i++) {
            double rattles = does == VENT || state == Monster.ROAR ? 0.02 * Math.max(0, Math.sin(time * 71 + i * 2)) : 0;
            bend(pose, kin.turns[i], 0, 1, 0, turned[i]);
            bend(pose, kin.lid[i], 1, 0, 0, -lids[i]);
            bend(pose, kin.door[i], 0, 1, 0, (i == LEFT ? -1 : 1) * (doors[i] + rattles));
        }
        bend(pose, kin.bell, 0, 0, 1, bell);
        bend(pose, kin.clapper, 0, 0, 1, clapper - bell);
    }

    /** How far open the doors of its furnace are, 0 to 1. */
    private double open() {
        return clamp((doors[LEFT] + doors[RIGHT]) / 3.6, 0, 1);
    }

    private void lights(double dt) {
        double beat = 0.86 + 0.09 * Math.sin(time * 7.3 + own) + 0.07 * Math.sin(time * 17.9 + own * 3), hurt = since < 0.12 ? 0.75 : 1;
        double to = switch (state) {
            case Monster.VENT -> 1.6;
            case Monster.ROAR -> ticks > 20 && ticks < 84 ? 2.2 : 0.9;
            case Monster.AIM, Monster.FIRE -> 1.35;
            case Monster.DRILL -> 1.7;
            case Monster.DAZED -> 1.5;
            case Monster.RISE -> 0.5 + 0.6 * smooth((ticks - 60) / 50);
            default -> 0.9 + 0.12 * lost;
        };
        burning += (to - burning) * (1 - Math.exp(-dt * 5));
        Arrays.fill(core, (float) (burning * beat * hurt));
        // its lamp comes on once it is out of the ground, not at once
        double t = ticks, on = state != Monster.RISE ? 1 : t < 88 ? 0 : t < 91 ? 0.8 : t < 97 ? 0.1 : t < 100 ? 0.9 : t < 104 ? 0.25 : 1;
        shining = on * (1 + 0.6 * aims + (state == Monster.ROAR ? 0.4 : 0)) * (0.96 + 0.04 * Math.sin(time * 31));
        Arrays.fill(glass, (float) shining);
        Arrays.fill(eyes, (float) ((0.85 + 0.9 * aims + 0.5 * runs + (state == Monster.ROAR ? 0.8 : 0)) * hurt * (state == Monster.RISE ? smooth((t - 92) / 14) : does == VENT && swung > 24 && swung < 158 ? 0.35 : 1)));
        double k = Math.pow(heat, 1.5) * (0.92 + 0.08 * Math.sin(time * 11));
        glows(k);
    }

    /** Its barrels: dark red first, then orange. */
    private void glows(double k) {
        red[0] = (float) (0.80 * k);
        red[1] = (float) (0.80 * k * (0.45 + 0.35 * k));
        red[2] = (float) (0.80 * k * (0.30 + 0.30 * k));
        figure.worn = figure.seen = heat > 0.03 ? glowing : cold;
    }

    private double burning = 1, shining = 1;

    @Override
    void swings(double dt, double ground) {
        rags.update(dt, all, figure.bones, figure.matrix, state == Monster.RISE ? ground - 2 : ground);
        // where its rounds come out, where the empty cases do, and the point of its drill
        on(kin.tool[RIGHT], 0, 1.95, -0.10, muzzle);
        on(kin.tool[RIGHT], 0.10, 0.66, 0.18, port);
        on(kin.tool[LEFT], 0, 2.02, 0, tip);
        over(LAMP, lamp);
        over(FIRE, furnace);
        for (int i = 0; i < 2; i++) on(limbs.head, i == LEFT ? 0.036 : -0.036, 0.055, 0.115, sees[i]);
        // the light in it: that of its lamp, and of its furnace once that is open
        double k = smooth(open());
        on(limbs.spine[0], 0, 3.05 - TABLE, 1.15, a);
        on(limbs.spine[0], 0, 2.05 - TABLE, -1.45, b);
        for (int i = 0; i < 3; i++) heart[i] = a[i] + (b[i] - a[i]) * k;
        if (fall == null) watts = (15 * shining * (1 - k) + 44 * core[0] * k) * (state == Monster.RISE ? smooth((ticks - 86) / 14) : 1);
    }

    /** Where something is in the room that lies so far along a bone's own axes from its joint. */
    private double[] on(int bone, double ox, double oy, double oz, double[] out) {
        int o = bone * 16;
        return Rags.room(figure.matrix, all[o + 12] + ox * all[o] + oy * all[o + 4] + oz * all[o + 8], all[o + 13] + ox * all[o + 1] + oy * all[o + 5] + oz * all[o + 9], all[o + 14] + ox * all[o + 2] + oy * all[o + 6] + oz * all[o + 10], out);
    }

    /** ... of a place on its hull, as that is when it stands. */
    private double[] over(double[] at, double[] out) {
        return on(limbs.spine[0], at[0], at[1] - TABLE, at[2], out);
    }

    // ------------------------------------------------------------------------------------------------ its end

    /** When its boiler bursts, seconds. */
    private static final double BURSTS = 1.8;
    private boolean bursts;

    @Override
    Down downs(double[] where, double hx, double hy, double hz) {
        return new Down() {
            private final float[] first = last.clone();
            private Pieces pieces;
            private double hard;

            @Override
            void update(double dt) {
                age += dt;
                hard = 0;
                if (pieces == null) {
                    if (age < BURSTS) return;
                    limbs.take(last);
                    pieces = apart();
                    bursts = true;
                }
                pieces.update(dt);
                hard = pieces.lands();
            }

            @Override
            double lands() {
                return hard;
            }

            @Override
            void into() {
                if (pieces != null) {
                    pieces.into();
                    // (those of its arms have nothing left to push)
                    rams(4);
                    return;
                }
                System.arraycopy(of.stands, 0, pose, 0, pose.length);
                limbs.take(pose);
                boils(age);
                if (age >= 0.25) return;
                Skeleton.blend(first, pose, (float) smooth(age / 0.25), pose);
                limbs.take(pose);
            }

            @Override
            double[] middle(double[] out) {
                return pieces == null ? Rags.room(figure.matrix, 0, 2, 0, out) : pieces.middle(out);
            }

            @Override
            double low() {
                return pieces == null ? figure.matrix[13] : pieces.low();
            }
        };
    }

    /** There is more and more steam in it and nowhere for it to go: it turns to and fro on its legs, its arms strike about, whoever sits in it pulls one lever and then the other; at last it stands stiff and swells. */
    private void boils(double t) {
        double wild = smooth(t / 0.3) * (1 - smooth((t - 1.45) / 0.22)), stiff = smooth((t - 1.45) / 0.25), shakes = (0.3 + 1.2 * smooth(t / 1.5)) * Math.sin(t * 93);
        trembles = shakes;
        trunk(-0.10 - 0.10 * wild * Math.sin(t * 5.3) + 0.06 * stiff + 0.012 * shakes + dips, -0.06 * wild * Math.sin(t * 6.1), 0.12 * wild * Math.sin(t * 4.1), 0.02 + 0.13 * wild * Math.sin(t * 5.7 + 1) - 0.14 * stiff + 0.012 * shakes, 0.13 * wild * Math.sin(t * 4.1 + 0.5),
                0.42 * wild * Math.sin(t * 4.7) + 0.01 * shakes, 0);
        now[DRILL] = 0.25 * wild + 0.75 * wild * Math.sin(t * 6.3) + 0.55 * stiff;
        now[DRILL + 1] = 0.35 * wild * Math.cos(t * 5.1) - 0.2 * stiff;
        now[GUN] = 0.15 * wild + 0.70 * wild * Math.sin(t * 5.4 + 2) + 0.55 * stiff;
        now[GUN + 1] = 0.30 * wild * Math.cos(t * 6.6) - 0.2 * stiff;
        now[LEVERS] = 1.2 * wild * Math.signum(Math.sin(t * 17)) - 1.2 * stiff;
        now[LEVERS + 1] = -now[LEVERS] * wild - 1.2 * stiff;
        now[NOD] = 0.6 * wild * Math.sin(t * 9) - 1.2 * stiff;
        aims = runs = 0;
        arms();
        drives(1 / 60.0, 0);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1, u = (t - (i == LEFT ? 0.25 : 0.80)) / 0.45, lifts = u > 0 && u < 1 ? Math.sin(Math.PI * u) : 0;
            foot(i, side * (STANDS + 0.05), 0.22 * lifts, BACK + side * 0.10, side * OUT, 0.15 * lifts, 0.2 * lifts, 0, 1, 0);
        }
        rams(6);
    }

    /** It has burst: what is left of it, and where that flies. */
    private Pieces apart() {
        Pieces p = new Pieces(limbs, figure.matrix, world.rays);
        double s = Math.sin(yaw), c = Math.cos(yaw);
        int body = p.piece(limbs.spine[0], 6, 0.05, new double[]{0, 0.06, -0.85}, new double[]{0, 1.52, 0.10}, new double[]{0.82, 1.02, 0}, new double[]{-0.82, 1.02, 0}, new double[]{0, 0.10, 0.62}, new double[]{0, 2.55, 0, 0.03}, new double[]{0, 0.95, -1.12}, new double[]{0, 1.95, 0.66, 0.03}, new double[]{0.37, 2.08, -0.72});
        int hips = p.piece(limbs.hips, 2.2, 0.06, new double[]{0, -0.36, 0.05}, new double[]{0.62, 0.05, 0}, new double[]{-0.62, 0.05, 0}, new double[]{0, 0.05, 0.40}, new double[]{0, 0.05, -0.40});
        p.tie(body, 4, hips, 3, 0.35);
        int[] tools = new int[2], plates = new int[2], halves = new int[2];
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1;
            int upper = p.limb(kin.arm[i], kin.tool[i], 1.0, 0.13, 0.12);
            tools[i] = i == LEFT ? p.piece(kin.tool[i], 1.8, 0.10, new double[]{0, -0.14, 0}, new double[]{0, 2.0, 0, 0.03}, new double[]{0.16, 0.70, 0.10}, new double[]{-0.16, 0.70, 0.10}, new double[]{0, 0.70, -0.18})
                    : p.piece(kin.tool[i], 1.8, 0.07, new double[]{0, -0.10, 0}, new double[]{0, 1.90, 0}, new double[]{-0.36, 0.63, 0.05}, new double[]{0.10, 0.70, 0.14}, new double[]{0, 0.70, -0.20});
            p.tie(upper, 1, tools[i], 0, 0.10);
            plates[i] = p.piece(kin.plate[i], 0.7, 0.025, new double[]{side * 0.10, 0.52, 0}, new double[]{side * 0.35, 0.02, 0.45}, new double[]{side * 0.35, 0.02, -0.45}, new double[]{side * 0.55, -0.05, 0});
            halves[i] = p.piece(kin.door[i], 0.5, 0.025, new double[]{0, 0.40, 0}, new double[]{0, -0.40, 0}, new double[]{-side * 0.45, 0.02, 0.03});
            int thigh = p.limb(limbs.thigh[i], limbs.shin[i], 1.5, 0.15, 0.14), shin = p.limb(limbs.shin[i], limbs.foot[i], 1.4, 0.15, 0.14);
            int foot = p.piece(limbs.foot[i], 1.0, 0.05, new double[]{0, 0, 0.02}, new double[]{0, 0.52, 0.32, 0.02}, new double[]{0.20, 0.36, 0.16}, new double[]{-0.20, 0.36, 0.16}, new double[]{0, 0.02, -0.30, 0.02});
            p.tie(hips, i == LEFT ? 1 : 2, thigh, 0, 0.18);
            p.tie(thigh, 1, shin, 0, 0.03);
            p.tie(shin, 1, foot, 0, 0.03);
        }
        int rung = p.piece(kin.bell, 1.0, 0.02, new double[]{0, 0, 0}, new double[]{0.15, 0.25, 0}, new double[]{-0.09, 0.25, 0.12}, new double[]{-0.09, 0.25, -0.12});
        p.thrown(0, 0, 0, null, 0, 0, 0, 1.2, any);
        // its furnace was behind: that is where most of it goes, and the rest of it the other way
        p.flung(body, 2.6 * s, 4.2, 2.6 * c, 1.5 * c, 0.6, -1.5 * s);
        p.flung(hips, 0.6 * s, 1.4, 0.6 * c, 0.4, 0, 0.4);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1, ox = side * c, oz = -side * s;
            p.flung(tools[i], 3.6 * ox + 1.6 * s, 4.6, 3.6 * oz + 1.6 * c, 3 * oz, 2.4 * side, 3 * ox);
            p.flung(plates[i], 6.4 * ox, 7.4, 6.4 * oz, 6 * s, 3 * side, 6 * c);
            p.flung(halves[i], 3.0 * ox - 10.5 * s, 3.6 + side, 3.0 * oz - 10.5 * c, 7 * c, 5 * side, -7 * s);
        }
        p.flung(rung, -1.2 * s + 1.4 * c, 9.2, -1.2 * c - 1.4 * s, 5, 1, 4);
        figure.reach = 7;
        return p;
    }

    @Override
    void dies(double dt) {
        double t = fall.age, left = t - BURSTS;
        if (left < 0) {
            state = Monster.VENT;
            swung = 60;
            turning_[RIGHT] += (30 - turning_[RIGHT]) * Math.min(1, dt * 3);
            turning_[LEFT] += (-24 - turning_[LEFT]) * Math.min(1, dt * 3);
            for (int i = 0; i < 2; i++) turned[i] = (turned[i] + turning_[i] * dt) % (2 * Math.PI);
            ringing += dt * 60 * Math.signum(Math.sin(t * 8.2)) * (1 - Math.abs(bell) / 0.6);
            springs(dt);
            loose();
            state = Monster.DOWN;
            heat = Math.min(1, heat + dt * 0.6);
        } else {
            for (int i = 0; i < 2; i++) {
                turning_[i] *= Math.exp(-dt * 1.7);
                bend(pose, kin.turns[i], 0, 1, 0, turning_[i] * dt);
            }
            heat = Math.max(0, heat - dt * 0.35);
        }
        double hot = left < 0 ? 2 + 3.5 * Math.pow(t / BURSTS, 2) : 3.2 * Math.exp(-left * 1.1), beat = 0.85 + 0.15 * Math.sin(t * (17 + 14 * t)), k = Math.pow(heat, 1.5);
        Arrays.fill(core, (float) (hot * beat));
        Arrays.fill(glass, (float) (left < 0 ? (1 + 1.4 * t / BURSTS) * (Math.sin(t * 47) > -0.6 ? 1 : 0.2) : 0));
        Arrays.fill(eyes, (float) (left < 0 ? 1.8 : 1.8 * Math.max(0, 1 - left / 1.4)));
        glows(k);
        watts = left < 0 ? 80 + 120 * Math.pow(t / BURSTS, 2) : 90 * Math.exp(-left * 1.3);
        rags.wants = left < 0 ? 1 : 0.3;
    }

    // ------------------------------------------------------------------------------------------------ what it lets out into the room

    @Override
    void shows(ShooterCast cast, double dt) {
        double s = Math.sin(yaw), c = Math.cos(yaw);
        for (double[] e : sees) cast.scene.streaks.ball(e[0], e[1], e[2], 0.030 + 0.010 * eyes[0], 0.80 * eyes[0], 0.13 * eyes[0], 0.05 * eyes[0]);
        if (rings > 0) cast.hear("bell", x, y + 3.3, z, Math.min(1, rings * 0.10));
        if (claps > 0) cast.hear("lid", x, y + 3.6, z, Math.min(0.6, claps));
        if (slams > 0) cast.hear("iron_doors", furnace[0], furnace[1], furnace[2], Math.min(1, slams));
        rings = claps = slams = 0;
        if (fall != null) {
            ends(cast, dt, s, c);
            return;
        }
        runs(cast);
        for (int i = 0; i < 2; i++) if (treads[i] > 0) treads(cast, i, s, c);
        if (stamped) {
            double side = stamping == LEFT ? 0.40 : -0.40, px = x + 0.6 * s + side * c, pz = z + 0.6 * c - side * s;
            cast.slams("stamps", px, y + 0.2, pz, 2.3);
            cast.waves(x + 0.6 * s, y + 0.2, z + 0.6 * c, 2.8, 6.6, 12);
        }
        if (crashed) crashes(cast, s, c, 1);
        if (free) crashes(cast, s, c, 0.5);
        if (fires) shot(cast, s, c);
        if (opened) puffs(cast, 16, 3.2);
        stamped = crashed = free = fires = opened = false;
        smokes(cast, dt);
        steams(cast, dt, s, c);
        double wide = open();
        if (wide > 0.05) rays(cast, wide * Math.min(1.6, core[0] * 0.8), 1 + 0.3 * core[0]);
        if (aims > 0.05 && state != Monster.WALK) searches(cast);
        if (runs > 0.4) ploughs(cast, dt, s, c);
        if (state == Monster.DAZED) grinds(cast, dt, s, c);
        if (state == Monster.RISE) breaks(cast, dt);
        if (roared < 1.7) roars(cast, dt);
        else tolls = 0;
    }

    /** What goes on in it as long as it is there: the engine, faster the more it has to do, and the drill as long as it turns. */
    private void runs(ShooterCast cast) {
        cast.ears.keeps(this, "engine", x, y + 2, z, state == Monster.RISE ? smooth((ticks - 30) / 60) : 0.7 + 0.3 * smooth(speed / 2) + 0.4 * runs);
        double drills = Math.min(1, Math.abs(turning_[LEFT]) / 24);
        if (drills > 0.03) cast.ears.keeps(this, "drill", x + 1.1 * Math.cos(yaw), y + 1.6, z - 1.1 * Math.sin(yaw), Math.sqrt(drills));
    }

    /** A foot has come down: the ground feels it, and what it took to lift it goes out of the chimneys. */
    private void treads(ShooterCast cast, int i, double s, double c) {
        double hard = treads[i], px = feet[i].x + 0.15 * s, py = feet[i].y, pz = feet[i].z + 0.15 * c;
        if (state == Monster.RISE) {
            double side = i == LEFT ? STANDS : -STANDS;
            px = x + side * c + 0.15 * s;
            py = y;
            pz = z + 0.15 * c - side * s;
            cast.slams("iron_foot", px, py + 0.2, pz, 1.3);
        }
        treads[i] = 0;
        int many = (int) Math.round(3 + 6 * hard);
        for (int n = 0; n < many; n++) {
            double a = n * 6.283 / many + any.nextDouble(), out = (0.6 + 1.4 * any.nextDouble()) * hard;
            cast.dust.cloud(px + 0.24 * Math.sin(a), py + 0.06, pz + 0.24 * Math.cos(a), out * Math.sin(a), 0.2 + 0.6 * hard * any.nextDouble(), out * Math.cos(a), 0.14, 0.45 + 0.45 * hard, 0.18 + 0.22 * hard, ShooterDust.EARTH, 0.8 + 0.8 * hard);
        }
        if (state != Monster.RISE) cast.hear("iron_foot", px, py, pz, 0.40 + 0.60 * hard);
        cast.shakes(px, py, pz, 0.50 * hard);
        puffs(cast, 3, 1.6 + hard);
    }

    /** So many puffs of smoke at once out of each of its chimneys, so fast. */
    private void puffs(ShooterCast cast, int many, double fast) {
        for (double[] at : CHIMNEYS) {
            over(at, a);
            for (int n = 0; n < many; n++) {
                double v = fast * (0.6 + 0.8 * any.nextDouble());
                cast.dust.smoke(a[0], a[1], a[2], 0.35 * (any.nextDouble() - 0.5) * fast, v * 1.6, 0.35 * (any.nextDouble() - 0.5) * fast, 0.10, 0.45 + 0.30 * any.nextDouble(), 0.34, 1.4 + 1.2 * any.nextDouble());
            }
        }
    }

    /** What goes out of its chimneys all the time; and fire with it, when there is more in its furnace than there should be. */
    private void smokes(ShooterCast cast, double dt) {
        boolean blows = state == Monster.ROAR && ticks > 22 && ticks < 84;
        double many = blows ? 46 : state == Monster.VENT && swung > 20 && swung < 160 ? 26 : state == Monster.DRILL ? 24 : 8 + 3 * lost;
        for (smokes += dt * many; smokes >= 1; smokes--) {
            double[] at = CHIMNEYS[any.nextInt(2)];
            over(at, a);
            double v = blows ? 3.4 : state == Monster.DRILL ? 2.4 : 1.1;
            cast.dust.smoke(a[0], a[1], a[2], 0.3 * (any.nextDouble() - 0.5), v * (0.8 + 0.6 * any.nextDouble()), 0.3 * (any.nextDouble() - 0.5), 0.09, 0.40 + 0.35 * any.nextDouble(), 0.30, 1.5 + 1.4 * any.nextDouble());
            if (any.nextInt(lost > 1 || blows ? 3 : 9) > 0) continue;
            cast.dust.spark(a[0], a[1], a[2], 0.9 * (any.nextDouble() - 0.5), 1.4 + 2.2 * any.nextDouble(), 0.9 * (any.nextDouble() - 0.5), 0.003 + 0.002 * any.nextDouble(), ShooterDust.EMBERS, 24, y, 0.7 + 0.9 * any.nextDouble());
        }
        if (!blows) return;
        for (double[] at : CHIMNEYS) {
            over(at, a);
            cast.scene.streaks.flame(a[0], a[1] - 0.10, a[2], 0.75 + 0.25 * Math.sin(time * 19 + at[0] * 9), 0.17, 6.0, 2.0, 0.40, own + at[0]);
        }
    }

    /** Steam: a little wherever it leaks, more of it the more it has been beaten; and all that it has when it lets it off. */
    private void steams(ShooterCast cast, double dt, double s, double c) {
        double vents = state == Monster.VENT ? smooth((swung - 18) / 6) * (1 - smooth((swung - 130) / 34)) : 0, whistles = state == Monster.ROAR ? smooth((ticks - 24) / 5) * (1 - smooth((ticks - 74) / 10)) : 0;
        for (steam += dt * (1.5 + 5 * lost + 85 * vents); steam >= 1; steam--) {
            int i = any.nextInt(vents > 0.1 ? 6 : 2 * Math.max(1, lost));
            over(LEAKS[i], a);
            double side = LEAKS[i][0] > 0 ? 1 : -1, v = vents > 0.1 ? 3.6 + 2.4 * any.nextDouble() : 0.7 + 0.8 * any.nextDouble(), up = i > 3 ? -0.5 : 0.35, w = any.nextDouble() - 0.5;
            double ox = side * v, oz = v * (-0.35 + 0.5 * w);
            cast.dust.glowing(a[0], a[1], a[2], ox * c + oz * s, v * up + 0.3, oz * c - ox * s, 0.05, (vents > 0.1 ? 0.55 : 0.28) + 0.35 * any.nextDouble(), vents > 0.1 ? 0.24 : 0.16, ShooterBlasts.STEAM, 0.16, 0.7 + 0.8 * any.nextDouble());
        }
        if (whistles <= 0) return;
        over(WHISTLE, a);
        for (whistled += dt * 70; whistled >= 1; whistled--) {
            cast.dust.glowing(a[0], a[1], a[2], 0.6 * (any.nextDouble() - 0.5), 5 + 3 * any.nextDouble(), 0.6 * (any.nextDouble() - 0.5), 0.05, 0.50 + 0.4 * any.nextDouble(), 0.26 * whistles, ShooterBlasts.STEAM, 0.22, 0.6 + 0.6 * any.nextDouble());
        }
    }

    private double whistled;

    /** One round: fire at the mouth of the barrel that is on top, and what it was in falls out below. */
    private void shot(ShooterCast cast, double s, double c) {
        int g = kin.tool[RIGHT] * 16;
        double dx = all[g + 4] * c + all[g + 6] * s, dy = all[g + 5], dz = all[g + 6] * c - all[g + 4] * s;
        cast.shoots(muzzle, dx, dy, dz, Gun.Kind.LMG, 1.75, y);
        cast.hear("great_gun", muzzle[0], muzzle[1], muzzle[2], 1);
        cast.shakes(muzzle[0], muzzle[1], muzzle[2], 0.10);
        double out = 0.4 + 0.9 * any.nextDouble();
        cast.spends(port[0], port[1], port[2], out * c + 0.4 * (any.nextDouble() - 0.5), -0.6 - any.nextDouble(), -out * s + 0.4 * (any.nextDouble() - 0.5), yaw, Gun.Kind.LMG, 1.7);
    }

    /** Its lamp seeks whom it is about to shoot at, and finds them. */
    private void searches(ShooterCast cast) {
        cast.scene.streaks.ball(lamp[0], lamp[1], lamp[2], 0.34 + 0.12 * aims, 0.55 * aims, 0.42 * aims, 0.24 * aims);
        if (prey == null) return;
        double dx = prey[0] - lamp[0], dy = prey[1] - 0.4 - lamp[1], dz = prey[2] - lamp[2], l = Math.sqrt(dx * dx + dy * dy + dz * dz), far = Math.min(l - 2.2, 13), k = smooth(aims) * (state == Monster.FIRE ? 0.7 : 1);
        if (far < 1) return;
        for (int i = 0; i < 4; i++) {
            // (wider and fainter the farther it gets)
            double from = far * i / 4, to = far * (i + 1.4) / 4, dim = k * 0.050 * (1 - i / 4.6);
            cast.scene.streaks.line(lamp[0] + dx / l * from, lamp[1] + dy / l * from, lamp[2] + dz / l * from, lamp[0] + dx / l * to, lamp[1] + dy / l * to, lamp[2] + dz / l * to, 0.11 + 0.055 * i, dim, dim * 0.80, dim * 0.50);
        }
    }

    /** It runs behind its drill, and the ground flies up behind it. */
    private void ploughs(ShooterCast cast, double dt, double s, double c) {
        for (clods += dt * 80 * runs; clods >= 1; clods--) {
            double side = 1.1 * (any.nextDouble() - 0.5), back = 1.5 + 3.5 * any.nextDouble(), px = x + side * c - 0.3 * s, pz = z - side * s - 0.3 * c;
            if (any.nextInt(3) == 0) cast.dust.cloud(px, y + 0.10, pz, -back * 0.4 * s + side * c, 0.7, -back * 0.4 * c - side * s, 0.16, 1.0, 0.34, ShooterDust.EARTH, 1.3);
            else cast.dust.chip(px, y + 0.05, pz, -back * s + side * c, 1 + 2.4 * any.nextDouble(), -back * c - side * s, 0.02 + 0.05 * any.nextDouble(), ShooterDust.EARTH, y, 1.4);
        }
    }

    /** Its drill goes into a wall, or comes out of it again. */
    private void crashes(ShooterCast cast, double s, double c, double k) {
        if (k >= 1) {
            cast.slams("drill_bites", wallX - 0.7 * s, y + 0.3, wallZ - 0.7 * c, 1.6);
        } else cast.hear("thud", wallX, wallY, wallZ, 0.8);
        for (int n = 0; n < 40 * k; n++) {
            double a = any.nextDouble() * 6.283, r = 0.65 * Math.sqrt(any.nextDouble()), out = 1.5 + 5.0 * any.nextDouble(), px = wallX - 0.1 * s + r * Math.cos(a) * c, py = wallY + r * Math.sin(a), pz = wallZ - 0.1 * c - r * Math.cos(a) * s;
            double ux = -out * s + 2.8 * Math.cos(a) * c * any.nextDouble(), uy = 1.2 + 2.6 * Math.sin(a) * any.nextDouble(), uz = -out * c - 2.8 * Math.cos(a) * s * any.nextDouble();
            if (n % 3 == 0) cast.dust.cloud(px, py, pz, ux * 0.6, uy * 0.5, uz * 0.6, 0.25, 1.2, 0.36, ShooterDust.STONE, 1.6);
            else cast.dust.chip(px, py, pz, ux, uy, uz, 0.02 + 0.07 * any.nextDouble(), ShooterDust.STONE, y, 2.0);
        }
    }

    /** As long as its drill turns in the wall it throws sparks and stone. */
    private void grinds(ShooterCast cast, double dt, double s, double c) {
        double turns = Math.min(1, Math.abs(turning_[LEFT]) / 8);
        if (turns < 0.08 || swung > 100) return;
        for (sparks += dt * 90 * turns; sparks >= 1; sparks--) {
            double a = any.nextDouble() * 6.283, r = 0.22, out = 1.5 + 3 * any.nextDouble(), side = Math.cos(a), up = Math.sin(a), v = 2.5 * any.nextDouble();
            double px = wallX - 0.05 * s + r * side * c, py = wallY + r * up, pz = wallZ - 0.05 * c - r * side * s, ux = -out * s + (side * v - up * v) * c, uy = up * v + side * v + 0.6, uz = -out * c - (side * v - up * v) * s;
            if (any.nextInt(3) == 0) cast.dust.cloud(px, py, pz, ux * 0.4, uy * 0.4, uz * 0.4, 0.10, 0.6, 0.30, ShooterDust.STONE, 1.2);
            else cast.dust.spark(px, py, pz, ux, uy, uz, 0.003 + 0.003 * any.nextDouble(), ShooterDust.BRIGHT, 26, y, 0.25 + 0.5 * any.nextDouble());
        }
        cast.shakes(x, y, z, 0.20 * turns);
    }

    /** The light of its furnace breaks out behind it. */
    private void rays(ShooterCast cast, double much, double far) {
        for (int i = 0; i < 18; i++) {
            double turn = i * 2.399 + 0.25 * Math.sin(time * 0.9 + i), r = 0.36 * Math.sqrt((i + 0.5) / 18), lit = much * (0.55 + 0.45 * Math.sin(time * (4 + i % 3) + i * 2.4)), l = far * (1.0 + 0.8 * ((i * 0.618) % 1));
            double px = r * Math.cos(turn), py = r * Math.sin(turn);
            on(limbs.spine[0], px, FIRE[1] - TABLE + py, -0.95, a);
            on(limbs.spine[0], px * (1 + 1.6 * l), FIRE[1] - TABLE + py * (1 + 1.6 * l), -0.95 - l, b);
            cast.scene.streaks.line(a[0], a[1], a[2], b[0], b[1], b[2], 0.040 + 0.035 * ((i * 0.38) % 1), 0.62 * lit, 0.27 * lit, 0.075 * lit);
        }
        cast.scene.streaks.ball(furnace[0], furnace[1], furnace[2], 0.75, 0.30 * much, 0.12 * much, 0.03 * much);
        for (sparks += much * 0.35; sparks >= 1; sparks--) {
            on(limbs.spine[0], 0.6 * (any.nextDouble() - 0.5), FIRE[1] - TABLE + 0.6 * (any.nextDouble() - 0.5), -1.0, a);
            on(limbs.spine[0], 0.8 * (any.nextDouble() - 0.5), FIRE[1] - TABLE + 0.4, -3.0, b);
            double v = 0.6 + 0.9 * any.nextDouble();
            cast.dust.spark(a[0], a[1], a[2], (b[0] - a[0]) * v, 0.6 + 1.2 * any.nextDouble(), (b[2] - a[2]) * v, 0.003 + 0.003 * any.nextDouble(), ShooterDust.EMBERS, 22, y, 0.8 + 0.8 * any.nextDouble());
        }
    }

    /** It comes up out of the ground: the point of its drill first, and all the earth that lay on it runs off its roof. */
    private void breaks(ShooterCast cast, double dt) {
        double t = ticks, stirs = t < 24 ? 20 * smooth(t / 14) : t < 112 ? 130 : 24;
        for (clods += dt * stirs; clods >= 1; clods--) {
            double a = any.nextDouble() * 6.283, tall = Math.max(0, 3.5 + sank), wide = t < 52 ? 0.45 : 1.15, r = wide * Math.sqrt(any.nextDouble()), px = x + r * Math.sin(a), pz = z + r * Math.cos(a), fast = t < 24 ? 0.6 : 2.2;
            boolean roof = tall > 0.5 && any.nextBoolean();
            double from = roof ? tall * (0.5 + 0.5 * any.nextDouble()) : 0.05;
            if (any.nextInt(4) > 0) cast.dust.chip(px, y + from, pz, fast * (roof ? 0.4 : 1) * Math.sin(a) * any.nextDouble(), roof ? 0.2 : fast * (0.6 + 1.2 * any.nextDouble()), fast * (roof ? 0.4 : 1) * Math.cos(a) * any.nextDouble(), 0.015 + 0.06 * any.nextDouble(), ShooterDust.EARTH, y, 1.6);
            else cast.dust.cloud(px, y + from, pz, fast * 0.5 * Math.sin(a), 0.4 * fast, fast * 0.5 * Math.cos(a), 0.25, 1.2, 0.30, ShooterDust.EARTH, 1.7);
        }
        if (t > 12 && t - 60 * dt <= 12) cast.slams("drill_bites", x + 0.5 * Math.cos(yaw), y + 0.2, z - 0.5 * Math.sin(yaw), 1.4);
        if (t > 60 && t - 60 * dt <= 60) cast.slams("crashes", x, y + 0.2, z, 2.2);
        if (t < 112) cast.shakes(x, y, z, t < 24 ? 0.20 * smooth(t / 14) : 0.32);
    }

    /** How often its bell has tolled as it roars. */
    private int tolls;

    /** Its roar: its whistle, and its bell, which one sees go out through the air. */
    private void roars(ShooterCast cast, double dt) {
        double t = roared - 0.50;
        if (t < 0) return;
        for (int i = 0; i < 3; i++) {
            double u = t - i * 0.32, far = 9.5 * u;
            if (u <= 0) continue;
            if (tolls <= i) {
                tolls = i + 1;
                cast.hear("bell", x, y + 3.3, z, 1.3);
                cast.shakes(x, y, z, 0.5);
            }
            if (far > 7) continue;
            double k = Math.pow(1 - far / 7, 1.6) * 0.42;
            over(BELL, a);
            cast.scene.streaks.ring(a[0], a[1], a[2], 0, 1, 0, 0.3 + far, 0.16, 0.95 * k, 0.70 * k, 0.34 * k, own + i);
        }
    }

    private static final double[] BELL = {0, 3.25, 0};

    /** What it was full of comes out of it wherever it can; then all at once; and what is left of it burns away. */
    private void ends(ShooterCast cast, double dt, double s, double c) {
        double t = fall.age, floor = fall.low();
        if (bursts) {
            bursts = false;
            double[] m = fall.middle(new double[3]);
            cast.boils(m[0] - 0.4 * s, m[1], m[2] - 0.4 * c);
            cast.hear("iron_rain", m[0], m[1], m[2], 1);
        }
        if (t < BURSTS) {
            double k = t / BURSTS;
            for (steam += dt * (60 + 120 * k); steam >= 1; steam--) {
                int i = any.nextInt(6);
                over(LEAKS[i], a);
                double side = LEAKS[i][0] > 0 ? 1 : -1, v = 4 + 4 * k + 2 * any.nextDouble(), w = any.nextDouble() - 0.5, ox = side * v, oz = v * w;
                cast.dust.glowing(a[0], a[1], a[2], ox * c + oz * s, v * 0.5 * (any.nextDouble() - 0.3), oz * c - ox * s, 0.05, 0.5 + 0.35 * any.nextDouble(), 0.24, ShooterBlasts.STEAM, 0.22, 0.5 + 0.6 * any.nextDouble());
            }
            if (t < dt * 1.5) puffs(cast, 10, 3);
            for (smokes += dt * 40; smokes >= 1; smokes--) {
                over(CHIMNEYS[any.nextInt(2)], a);
                cast.dust.fire(a[0], a[1], a[2], 0.6 * (any.nextDouble() - 0.5), 3 + 3 * any.nextDouble(), 0.6 * (any.nextDouble() - 0.5), 0.10, 0.45, 0.8, ShooterDust.FLAMES, 5, 0.35, 0.7 + 0.6 * any.nextDouble());
            }
            for (double[] at : CHIMNEYS) {
                over(at, a);
                cast.scene.streaks.flame(a[0], a[1] - 0.10, a[2], (0.8 + 0.9 * k) * (0.9 + 0.2 * Math.sin(time * 21 + at[0] * 9)), 0.20, 7.0, 2.4, 0.5, own + at[0]);
            }
            rays(cast, open() * (1.2 + 1.6 * k), 1.3 + 1.2 * k);
            cast.shakes(x, y, z, 0.25 + 0.55 * k);
            return;
        }
        if (thud > 0.8) {
            double[] m = fall.middle(new double[3]);
            cast.shakes(m[0], floor, m[2], Math.min(0.7, thud * 0.10));
            if (thud > 3) cast.slams("crashes", m[0], floor + 0.2, m[2], Math.min(2, thud * 0.35));
        }
        // the coals still smoke, and then so does all of it
        double[] m = fall.middle(new double[3]);
        for (smokes += dt * (14 * Math.max(0, 1 - (t - BURSTS) / 4) + (figure.gone > 0 ? 40 * (1 - figure.gone) : 0)); smokes >= 1; smokes--) {
            double a = any.nextDouble() * 6.283, r = 1.1 * Math.sqrt(any.nextDouble());
            cast.dust.smoke(m[0] + r * Math.sin(a), floor + 0.3 + 0.6 * any.nextDouble(), m[2] + r * Math.cos(a), 0, 0.5 + 0.5 * any.nextDouble(), 0, 0.15, 0.7 + 0.5 * any.nextDouble(), 0.30, 1.8 + 1.2 * any.nextDouble());
            if (figure.gone > 0.02 && figure.gone < 0.9) cast.dust.spark(m[0] + r * Math.sin(a), floor + 0.3 + 0.5 * any.nextDouble(), m[2] + r * Math.cos(a), 0.4 * (any.nextDouble() - 0.5), 0.8 + 1.2 * any.nextDouble(), 0.4 * (any.nextDouble() - 0.5), 0.003, ShooterDust.EMBERS, 20, floor, 0.8 + 0.8 * any.nextDouble());
        }
    }
}
