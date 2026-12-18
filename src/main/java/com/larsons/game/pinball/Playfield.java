package com.larsons.game.pinball;

import java.util.ArrayList;
import java.util.List;

/**
 * The pinball tables' playfield: where every wall, post, bumper, target, lane and switch is, as the ball meets
 * them. The three tables in the arcade share it (each painted its own way: {@link Theme}).
 *
 * <p><b>Where things are.</b> In metres, on the playfield's own plane: {@code u} across it to the right of the
 * player at the front, {@code w} up it, away from them, from its foot (the drain, under the apron). The playfield
 * rises {@link #SLOPE} toward its back, which is what pulls the ball down it ({@link Pinball#G}). The main area runs
 * from {@link #LEFT} to {@link #RIGHT}; right of it, behind its own wall, is the shooter lane, where each ball is
 * served onto the plunger. Over it all the arch: a half circle from the left wall round to the shooter lane's
 * outer wall, which carries a launched ball round the top.
 *
 * <pre>
 *            .-~~~~~~~~~~~~~~~-.        the arch
 *          /    |  1 |  2 |  3 |  \     top lanes (the multiplier)
 *         |   (B1)       (B2)     |  |  pop bumpers
 *         |         (B3)          |  |
 *         |T                    S |  |  T: drop targets (lock, multiball)   S: standups
 *         |T              (o)   S |  |  (o): the saucer (lock, jackpot, extra ball)
 *         |T                      |  |
 *         | |  /\          /\  |  |  |  slingshots, inlanes and outlanes
 *         | | /  \        /  \ |  |  |
 *         |  \    ==    ==    /   |()|  the flippers; the plunger
 *         '-------  drain  -------'
 * </pre>
 *
 * 3D-Modeling's {@code pinball_layout.py} holds these same numbers, and {@code arcade_room.py} builds each table's
 * walls, posts and bodies from them; each table's {@code USE_pinball_<n>} mark carries a few of them (the slope, the
 * length, the walls, the flippers and the saucer) for {@code RoomLayoutTest} to hold the two together.
 */
public final class Playfield {

    private Playfield() {}

    // ------------------------------------------------------------------ the frame

    /** The ball's radius (a pinball is 27 mm across). */
    public static final double BALL = 0.0135;
    /** How steeply the playfield rises toward its back. */
    public static final double SLOPE = Math.toRadians(6.5);
    /** Its cosine and sine. */
    public static final double COS = Math.cos(SLOPE), SIN = Math.sin(SLOPE);
    /** The main area's side walls (their inside faces), and the shooter lane's outer wall. */
    public static final double LEFT = -0.235, RIGHT = 0.235, OUTER = 0.276;
    /** The shooter lane's wall: its middle and half its thickness (its inside face is {@link #RIGHT}). */
    public static final double LANE_WALL_U = 0.238, LANE_WALL_R = 0.003;
    /** The shooter lane's middle, where a served ball sits. */
    public static final double SHOOTER_U = (LANE_WALL_U + LANE_WALL_R + OUTER) / 2;
    /** Where the shooter lane's wall ends (its top); the gate across the lane's top, from its low end to its high. */
    public static final double LANE_TOP = 0.80;
    public static final double GATE_U0 = LANE_WALL_U + LANE_WALL_R, GATE_W0 = 0.800, GATE_U1 = OUTER, GATE_W1 = 0.836;
    /** The playfield's length; the arch's middle and radius (a half circle across the top). */
    public static final double LENGTH = 1.07;
    public static final double ARCH_U = (LEFT + OUTER) / 2, ARCH_R = (OUTER - LEFT) / 2, ARCH_W = LENGTH - ARCH_R;
    /** How far below the playfield's foot the walls go, and where a ball is gone down the drain. */
    public static final double FOOT = -0.06, DRAIN = -0.035;
    /** The plunger's tip at rest (a served ball sits on it), and how far a full pull draws it back. */
    public static final double PLUNGER_TIP = 0.020, PULL_DIST = 0.045;

    // ------------------------------------------------------------------ the flippers

    /** The flippers' pivots (the left one's; the right one's is its mirror). */
    public static final double FLIPPER_U = -0.088, FLIPPER_W = 0.115;
    /** A flipper's length (pivot to tip, middle to middle) and its radius at the pivot and at the tip. */
    public static final double FLIPPER_L = 0.072, FLIPPER_R0 = 0.0125, FLIPPER_R1 = 0.0065;
    /** Its angle down at rest and up when flipped (the left one's, from straight across toward the middle). */
    public static final double FLIPPER_REST = Math.toRadians(-28), FLIPPER_UP = Math.toRadians(31);

    // ------------------------------------------------------------------ the parts

    /** The inlane's floor on the left, from the lane guide down to the flipper (the right one's mirrors it). */
    public static final double INLANE_U0 = -0.198, INLANE_W0 = 0.210, INLANE_U1 = -0.100, INLANE_W1 = 0.138;
    /** The guide between the left outlane and inlane: its u, its foot and top, its half thickness. */
    public static final double GUIDE_U = -0.199, GUIDE_W0 = 0.210, GUIDE_W1 = 0.300, GUIDE_R = 0.004;
    /**
     * Over each outlane the side wall juts in (as far as {@code JUT_U} from its middle, from {@code JUT_W0} down to
     * {@code JUT_W1}), so a ball rolling down the wall comes onto the guide's top and goes in or out.
     */
    public static final double JUT_U = -0.212, JUT_W0 = 0.425, JUT_W1 = 0.352, JUT_FOOT = 0.322;
    /** The left slingshot's corners: its top, its foot on the inlane's side, its foot by the flipper. */
    public static final double SLING_AU = -0.160, SLING_AW = 0.330, SLING_BU = -0.160, SLING_BW = 0.227,
            SLING_CU = -0.1076, SLING_CW = 0.1885;
    /** The rubber posts at a slingshot's corners. */
    public static final double SLING_POST = 0.006;
    /** The three pop bumpers' middles and their radius (the ring the ball meets). */
    public static final double[][] BUMPERS = {{-0.105, 0.745}, {0.045, 0.765}, {-0.030, 0.648}};
    public static final double BUMPER_R = 0.032;
    /** The top lanes' guides (u), how far down and up they reach, their half thickness; where each lane's switch is. */
    public static final double[] LANE_GUIDES = {-0.105, -0.045, 0.015, 0.075};
    public static final double LANE_W0 = 0.905, LANE_W1 = 0.965, LANE_SWITCH_W = 0.935;
    /** The drop targets: the bank's face (u, facing the middle) and each target's foot and top (w). */
    public static final double TARGET_U = -0.214, BANK_U = -0.219;
    public static final double[][] TARGETS = {{0.452, 0.482}, {0.487, 0.517}, {0.522, 0.552}};
    /** The two standup targets on the right: their face (u, facing the middle), each one's foot and top. */
    public static final double STANDUP_U = 0.214;
    public static final double[][] STANDUPS = {{0.468, 0.500}, {0.508, 0.540}};
    /** The saucer: its middle, how near its middle a ball must come to drop in, and how fast at most. */
    public static final double SAUCER_U = 0.150, SAUCER_W = 0.590, SAUCER_CATCH = 0.013, SAUCER_SPEED = 2.0;
    /** Which way the saucer kicks a ball out (a unit vector), and how hard (metres a second). */
    public static final double KICK_U = -0.83, KICK_W = -0.557, KICK_SPEED = 1.45;
    /** The in- and outlanes' switches: the line across each lane (w), and each lane's sides (u, the left ones). */
    public static final double LANE_LOW_W = 0.255;

    /** Which side of the playfield (the left flipper's, or the right's). */
    public static double side(int flipper) {
        return flipper == 0 ? 1 : -1;
    }

    // ------------------------------------------------------------------ what the ball meets

    /** What a wall is, for how it plays: a plain wall, a rubber, a slingshot's kicking face, a bumper, a drop target, a standup. */
    public enum Kind { WALL, RUBBER, SLING, BUMPER, TARGET, STANDUP, GATE, PLUNGER }

    /**
     * Something the ball bounces off: a segment from (au, aw) to (bu, bw) with a thickness {@code r} (0: a thin
     * line; a post is one whose ends are the same point), its bounce, what it is and which of its kind ({@code id}).
     */
    public record Wall(double au, double aw, double bu, double bw, double r, double bounce, Kind kind, int id) {}

    /** How springy each surface is: wood and metal; rubber; the flipper's rubber. */
    static final double WOOD = 0.42, RUBBER = 0.62, FLIPPER = 0.5;

    private static final List<Wall> WALLS = build();

    /** Every fixed wall, post and bumper of the playfield (the drop targets and standups among them), in order. */
    public static List<Wall> walls() {
        return WALLS;
    }

    private static List<Wall> build() {
        List<Wall> w = new ArrayList<>();
        // the sides, the shooter lane's wall
        w.add(new Wall(LEFT, FOOT, LEFT, ARCH_W, 0, WOOD, Kind.WALL, 0));
        w.add(new Wall(OUTER, FOOT, OUTER, ARCH_W, 0, WOOD, Kind.WALL, 0));
        w.add(new Wall(LANE_WALL_U, FOOT, LANE_WALL_U, LANE_TOP, LANE_WALL_R, WOOD, Kind.WALL, 0));
        // the gate over the shooter lane's top: one way, out of the lane (solid from above)
        w.add(new Wall(GATE_U0, GATE_W0, GATE_U1, GATE_W1, 0, 0.2, Kind.GATE, 0));
        // the top lanes' guides
        for (double u : LANE_GUIDES) w.add(new Wall(u, LANE_W0, u, LANE_W1, GUIDE_R, RUBBER, Kind.RUBBER, 0));
        // the pop bumpers
        for (int i = 0; i < BUMPERS.length; i++) {
            double[] b = BUMPERS[i];
            w.add(new Wall(b[0], b[1], b[0], b[1], BUMPER_R, 0.4, Kind.BUMPER, i));
        }
        // the drop targets (facing the middle, with a deflector over the bank, off the left wall), the standups
        w.add(new Wall(LEFT, 0.576, TARGET_U, TARGETS[2][1] + 0.004, 0, WOOD, Kind.WALL, 0));
        w.add(new Wall(TARGET_U, TARGETS[0][0] - 0.004, LEFT, 0.430, 0, WOOD, Kind.WALL, 0));
        for (int i = 0; i < TARGETS.length; i++) {
            w.add(new Wall(TARGET_U, TARGETS[i][0], TARGET_U, TARGETS[i][1], 0, 0.3, Kind.TARGET, i));
        }
        // (the bank's face, a little behind the targets: the floor they drop into, which no ball gets behind)
        w.add(new Wall(BANK_U, TARGETS[0][0] - 0.004, BANK_U, TARGETS[2][1] + 0.004, 0, WOOD, Kind.WALL, 0));
        w.add(new Wall(RIGHT, 0.552, STANDUP_U, STANDUPS[1][1] + 0.004, 0, WOOD, Kind.WALL, 0));
        w.add(new Wall(STANDUP_U, STANDUPS[0][0] - 0.004, RIGHT, 0.452, 0, WOOD, Kind.WALL, 0));
        for (int i = 0; i < STANDUPS.length; i++) {
            w.add(new Wall(STANDUP_U, STANDUPS[i][0], STANDUP_U, STANDUPS[i][1], 0, 0.35, Kind.STANDUP, i));
        }
        // over each outlane, the side wall jutting in
        for (int s = 0; s < 2; s++) {
            double k = s == 0 ? 1 : -1;
            w.add(new Wall(k * LEFT, JUT_W0, k * JUT_U, JUT_W1, 0, WOOD, Kind.WALL, 0));
            w.add(new Wall(k * JUT_U, JUT_W1, k * LEFT, JUT_FOOT, 0, WOOD, Kind.WALL, 0));
        }
        // each side's lower part: the inlane's floor down to the flipper, the guide between the in- and outlane,
        // the slingshot (its kicking face toward the middle, rubber round it) and its corner posts
        for (int s = 0; s < 2; s++) {
            double k = s == 0 ? 1 : -1;
            w.add(new Wall(k * INLANE_U0, INLANE_W0, k * INLANE_U1, INLANE_W1, 0.002, WOOD, Kind.WALL, 0));
            w.add(new Wall(k * GUIDE_U, GUIDE_W0, k * GUIDE_U, GUIDE_W1, GUIDE_R, RUBBER, Kind.RUBBER, 0));
            w.add(new Wall(k * SLING_AU, SLING_AW, k * SLING_CU, SLING_CW, 0.003, RUBBER, Kind.SLING, s));
            w.add(new Wall(k * SLING_AU, SLING_AW, k * SLING_BU, SLING_BW, 0.003, RUBBER, Kind.RUBBER, 0));
            w.add(new Wall(k * SLING_BU, SLING_BW, k * SLING_CU, SLING_CW, 0.003, WOOD, Kind.WALL, 0));
            for (double[] p : new double[][]{{SLING_AU, SLING_AW}, {SLING_BU, SLING_BW}, {SLING_CU, SLING_CW}}) {
                w.add(new Wall(k * p[0], p[1], k * p[0], p[1], SLING_POST, RUBBER, Kind.RUBBER, 0));
            }
        }
        return List.copyOf(w);
    }

    // ------------------------------------------------------------------ the switches the ball rolls over

    /**
     * A switch the ball rolls over: the line across a lane at {@code w}, from u0 to u1 (rolling across it either
     * way trips it), and what it is ({@link Pinball}'s event).
     */
    public record Switch(double u0, double u1, double w, int event) {}

    private static final List<Switch> SWITCHES = buildSwitches();

    /** The playfield's rollover switches: the three top lanes, the inlanes and the outlanes. */
    public static List<Switch> switches() {
        return SWITCHES;
    }

    private static List<Switch> buildSwitches() {
        List<Switch> s = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            s.add(new Switch(LANE_GUIDES[i] + GUIDE_R, LANE_GUIDES[i + 1] - GUIDE_R, LANE_SWITCH_W, Pinball.EV_LANE + i));
        }
        s.add(new Switch(LEFT, GUIDE_U - GUIDE_R, LANE_LOW_W, Pinball.EV_OUTLANE));
        s.add(new Switch(GUIDE_U + GUIDE_R, SLING_BU, LANE_LOW_W, Pinball.EV_INLANE));
        s.add(new Switch(-SLING_BU, -GUIDE_U - GUIDE_R, LANE_LOW_W, Pinball.EV_INLANE + 1));
        s.add(new Switch(-GUIDE_U + GUIDE_R, RIGHT, LANE_LOW_W, Pinball.EV_OUTLANE + 1));
        return List.copyOf(s);
    }

    // ------------------------------------------------------------------ the themes

    /**
     * The three tables' looks and names: each its backbox's neon (the room's), its name on the backglass and the
     * panel, and the colours the game lights its inserts, bumper caps and flipper rubbers in.
     */
    public enum Theme {
        NEON("Neon Nights", new float[]{1.0f, 0.25f, 0.75f}, new float[]{0.55f, 0.25f, 1.0f}),
        SPACE("Star Voyager", new float[]{0.2f, 0.95f, 1.0f}, new float[]{0.35f, 0.5f, 1.0f}),
        FLAME("Hot Rod", new float[]{1.0f, 0.82f, 0.15f}, new float[]{1.0f, 0.35f, 0.08f});

        public final String title;
        /** Its main colour (the backbox's neon, the lights) and its second (the bumpers, the rubbers). */
        public final float[] main, second;

        Theme(String title, float[] main, float[] second) {
            this.title = title;
            this.main = main;
            this.second = second;
        }

        /** The theme of the table numbered {@code n} (0, 1, 2 ... round again). */
        public static Theme of(int n) {
            return values()[Math.floorMod(n, values().length)];
        }
    }
}
