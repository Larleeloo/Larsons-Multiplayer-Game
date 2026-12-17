package com.larsons.game.hockey;

import com.larsons.game.lobby.World;

import java.util.ArrayList;
import java.util.List;

/**
 * An air hockey table in the room, as its marks place it: the {@code USE_} mark of kind {@code hockey} in
 * the middle of its playing surface (at the surface's height), and its two ends, {@code SEAT_<id>_0} and
 * {@code _1}, where a player stands to play, facing down the table. The {@link Rink}'s u runs from end 0's
 * end of the table to end 1's, and v across it, to the right of the player at end 0.
 *
 * @param number its place among the room's tables (as a snapshot numbers them)
 * @param ax     the way along the table (u), in the room's x and z
 * @param ends   where each end's player stands
 */
public record Table(int number, String id, String label, double x, double y, double z, double ax, double az,
                    World.Seat[] ends) {

    /** The kind of {@code USE_} mark an air hockey table has. */
    public static final String KIND = "hockey";

    /** The room's air hockey tables, in order: those with a mark of kind {@link #KIND} and both ends marked. */
    public static List<Table> of(World w) {
        List<Table> out = new ArrayList<>();
        if (w == null) return out;
        for (World.Usable u : w.usables()) {
            if (!KIND.equals(u.kind())) continue;
            World.Seat[] ends = new World.Seat[2];
            for (World.Seat s : w.seats(u.id())) if (s.index() >= 0 && s.index() < 2) ends[s.index()] = s;
            if (ends[0] == null || ends[1] == null) continue;
            double dx = ends[1].x() - ends[0].x(), dz = ends[1].z() - ends[0].z(), d = Math.hypot(dx, dz);
            if (d < 0.5) continue;
            out.add(new Table(out.size(), u.id(), u.label(), u.x(), u.y(), u.z(), dx / d, dz / d, ends));
        }
        return out;
    }

    /** Table {@code id} of the room's, or null. */
    public static Table find(List<Table> tables, String id) {
        for (Table t : tables) if (t.id.equals(id)) return t;
        return null;
    }

    /** The room's x of the point (u, v) on the table. */
    public double worldX(double u, double v) {
        return x + ax * u - az * v;
    }

    /** The room's z of the point (u, v) on the table. */
    public double worldZ(double u, double v) {
        return z + az * u + ax * v;
    }

    /** How far along the table (u) the room's point (wx, wz) is. */
    public double u(double wx, double wz) {
        return (wx - x) * ax + (wz - z) * az;
    }

    /** How far across the table (v) the room's point (wx, wz) is. */
    public double v(double wx, double wz) {
        return -(wx - x) * az + (wz - z) * ax;
    }

    /** The yaw (radians) a player at end {@code end} faces: down the table toward the other end. */
    public double yaw(int end) {
        double s = -Rink.side(end);
        return Math.atan2(ax * s, az * s);
    }

    /** Which end of the table the room's point (wx, wz) is nearer. */
    public int nearer(double wx, double wz) {
        return u(wx, wz) < 0 ? 0 : 1;
    }

    /** How far the room's point (wx, wz) is from the table's edge (0 or less: over it), metres. */
    public double fromEdge(double wx, double wz) {
        double du = Math.abs(u(wx, wz)) - (Rink.L + 0.06), dv = Math.abs(v(wx, wz)) - (Rink.W + 0.06);
        return du > 0 && dv > 0 ? Math.hypot(du, dv) : Math.max(du, dv);
    }
}
