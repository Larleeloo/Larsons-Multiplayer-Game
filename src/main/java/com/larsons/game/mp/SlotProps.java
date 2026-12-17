package com.larsons.game.mp;

import com.larsons.game.casino.Reels;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Session;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What turns in the casino's slot machines: each machine's three reels,
 * drawn tile by tile from {@code poker_props.glb} (3D-Modeling's {@code
 * casino_props.py}: a {@code slot_symbol_<n>} for each symbol of {@code
 * casino/Reels}, and {@code slot_blur} for a reel turning too fast to see),
 * round each reel's axis behind the machine's bezel ({@code casino_room.py}'s
 * openings), turning as {@link ReelMotion} says - on every machine, played by
 * anyone, so a spin is seen from anywhere in the casino.
 */
final class SlotProps {

    /** The machine stands this far behind where it is used from (casino_room.py's use_at: 0.95 m in front of it). */
    static final double USED_FROM = 0.95;
    /**
     * Where its reels turn, in its own axes (x to the right as seen from its stool, z out of its front, from the floor
     * under its middle; casino_art.py's SLOT_REEL_X, SLOT_AXIS, SLOT_DRUM_R, SLOT_STEP): each reel's middle across,
     * the axis they turn on, how far out a symbol's face is from it, and how far round one symbol is from the next.
     */
    static final double[] REEL_X = {-0.161, 0.0, 0.161};
    static final double AXIS_Y = 1.35, AXIS_Z = -0.045, DRUM = 0.2, STEP = Math.toRadians(30);
    /** The openings onto the reels: each this wide, from this high to this high, in the bezel this far out. */
    static final double OPEN_W = 0.149, OPEN_Y0 = 1.205, OPEN_Y1 = 1.495, BEZEL_Z = 0.17;
    /**
     * The lines' number tabs on the bezel, either side of the openings (casino_art.py's SLOT_TABS): how far out
     * from the middle, each row's height, and each line's row and how far up or down from its middle (metres) at
     * the left and at the right.
     */
    static final double TAB_X = 0.28 - 0.0445 / 2;
    static final double[] ROW_Y = {1.45, 1.35, 1.25};
    private static final double[][] TABS = {{1, 0, 1, 0}, {0, -0.024, 0, -0.024}, {2, 0.024, 2, 0.024},
            {0, 0.024, 2, -0.024}, {2, -0.024, 0, 0.024}};
    /** A tile turned further than this (from facing straight out) is out of sight behind the bezel. */
    private static final double SEEN = Math.toRadians(62), ROWS_SEEN = Math.toRadians(47);
    /** Beyond this (metres), only the three rows in the window; beyond the second, no reels at all. */
    private static final double NEAR = 6, FAR = 32;

    private final Map<String, ReelMotion> motions = new HashMap<>();
    private final Map<String, Predicate<Model.Part>> parts = new HashMap<>();
    private final float[] m = new float[16];

    /** Every machine's reels moved on a frame ({@code dt} seconds): called once a frame, before drawing. */
    void update(Session s, double dt) {
        if (s == null) return;
        for (Session.Slot slot : s.slots().values()) {
            motions.computeIfAbsent(slot.state().id(), k -> new ReelMotion()).update(slot, dt);
        }
    }

    /** How machine {@code id}'s reels turn, as shown (null: not heard of). */
    ReelMotion motion(String id) {
        return motions.get(id);
    }

    /** Where a machine stands (under its middle) and which way its front faces, found from where it is used. */
    record Place(double x, double z, double yaw) {
        /** Its right as it is seen from its stool (the player's right), and its front's way, across the floor. */
        double rx() {
            return Math.cos(yaw);
        }

        double rz() {
            return -Math.sin(yaw);
        }

        double fx() {
            return Math.sin(yaw);
        }

        double fz() {
            return Math.cos(yaw);
        }

        /** Where (lx, ly, lz) in its own axes is. */
        double[] at(double lx, double ly, double lz) {
            return new double[]{x + rx() * lx + fx() * lz, ly, z + rz() * lx + fz() * lz};
        }
    }

    /** Where the machine used from {@code u} stands: {@link #USED_FROM} behind it, facing it. */
    static Place place(World.Usable u) {
        double yaw = u.facing() - Math.PI;
        return new Place(u.x() - Math.sin(yaw) * USED_FROM, u.z() - Math.cos(yaw) * USED_FROM, yaw);
    }

    /** Where the middle of reel {@code reel}'s row {@code row} (0: the top) is, on the face of the symbol there. */
    static double[] cell(World.Usable u, int reel, int row) {
        double a = (1 - row) * STEP;
        return place(u).at(REEL_X[reel], AXIS_Y + DRUM * Math.sin(a), AXIS_Z + DRUM * Math.cos(a));
    }

    /** Where line {@code line}'s number tab is on the bezel: at its left ({@code side} -1) or its right (1). */
    static double[] tab(World.Usable u, int line, int side) {
        double[] t = TABS[line];
        int i = side < 0 ? 0 : 2;
        return place(u).at(side * TAB_X, ROW_Y[(int) t[i]] + t[i + 1], BEZEL_Z);
    }

    /** Where a corner of reel {@code reel}'s opening is: {@code side} -1 left, 1 right; {@code top} or its foot. */
    static double[] opening(World.Usable u, int reel, int side, boolean top) {
        return place(u).at(REEL_X[reel] + side * OPEN_W / 2, top ? OPEN_Y1 : OPEN_Y0, BEZEL_Z);
    }

    /** Draw every machine's reels into {@code r} (the casino's room is being drawn), as seen from {@code stage}. */
    void draw(Renderer r, Model props, World w, Session s, Stage stage) {
        if (props == null || w == null || s == null) return;
        for (Session.Slot slot : s.slots().values()) {
            World.Usable u = w.usable(slot.state().id());
            ReelMotion motion = motions.get(slot.state().id());
            if (u == null || motion == null) continue;
            Place p = place(u);
            double[] mid = p.at(0, AXIS_Y, 0);
            // (where it is seen from: through the doorway too)
            double[] seen = stage.seen(mid[0], mid[1], mid[2]);
            if (seen == null || !stage.camera.sees(seen[0], seen[1], seen[2], 0.45)) continue;
            double d = Math.hypot(seen[0] - stage.camera.x, seen[2] - stage.camera.z);
            if (d > FAR) continue;
            // (and from behind it, nothing of its reels shows)
            if ((stage.camera.x - seen[0]) * p.fx() + (stage.camera.z - seen[2]) * p.fz() < 0) continue;
            machine(r, props, p, motion, d < NEAR);
        }
    }

    private void machine(Renderer r, Model props, Place p, ReelMotion motion, boolean near) {
        Reels.Theme theme = motion.theme();
        for (int reel = 0; reel < Reels.REELS; reel++) {
            Reels.Reel at = motion.reel(reel);
            boolean blur = at.blur() >= 0.5;
            double pos = at.position(), most = near ? SEEN : ROWS_SEEN;
            // strip stop i shows (pos - i) steps round from facing straight out (up, for more)
            int lo = (int) Math.ceil(pos - most / STEP), hi = (int) Math.floor(pos + most / STEP);
            for (int i = lo; i <= hi; i++) {
                double a = turned(pos, i);
                if (Math.abs(a) > most) continue;
                tile(m, p, reel, a);
                r.draw(props, m, null, part(blur ? "slot_blur" : "slot_symbol_" + theme.symbol(i)), null, 1);
            }
        }
    }

    /**
     * How far round from facing straight out (radians, up for more) stop {@code stop} of a reel's strip is, the
     * reel standing at {@code position} ({@code casino/Reels.Reel}'s: the stop in the window's middle row). The
     * symbols go down the window as the position falls; the stop above the middle is in the top row, as
     * {@code Reels.shown} reads it.
     */
    static double turned(double position, int stop) {
        return (position - stop) * STEP;
    }

    /**
     * A tile's matrix, into {@code m}: casino_props.py's tile (a strip of the drum facing out along its +z, round
     * its x axis) turned {@code a} radians up round reel {@code reel}'s axis in the machine at {@code p}, its x the
     * machine's right as it is seen from its stool, its front the machine's.
     */
    static void tile(float[] m, Place p, int reel, double a) {
        double rx = p.rx(), rz = p.rz(), fx = p.fx(), fz = p.fz();
        double ax = p.x() + rx * REEL_X[reel] + fx * AXIS_Z, az = p.z() + rz * REEL_X[reel] + fz * AXIS_Z;
        float c = (float) Math.cos(a), sn = (float) Math.sin(a);
        // its x: the machine's right; its y: up, tipped back by a; its z: out, tipped up by a
        m[0] = (float) rx;
        m[1] = 0;
        m[2] = (float) rz;
        m[3] = 0;
        m[4] = (float) -fx * sn;
        m[5] = c;
        m[6] = (float) -fz * sn;
        m[7] = 0;
        m[8] = (float) fx * c;
        m[9] = sn;
        m[10] = (float) fz * c;
        m[11] = 0;
        m[12] = (float) ax;
        m[13] = (float) AXIS_Y;
        m[14] = (float) az;
        m[15] = 1;
    }

    private Predicate<Model.Part> part(String name) {
        return parts.computeIfAbsent(name, n -> p -> n.equals(p.name));
    }
}
