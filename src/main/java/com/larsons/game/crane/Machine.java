package com.larsons.game.crane;

import com.larsons.game.lobby.World;

import java.util.ArrayList;
import java.util.List;

/**
 * A claw machine in the room, as its marks place it: the {@code USE_} mark of kind {@value #KIND} in the middle
 * of its pit's floor (at the floor's height), and {@code SEAT_<id>_0}, where its player stands at the controls,
 * facing the glass. The {@link Crane}'s u runs to that player's right, w away from them into the machine, and y up
 * from the pit's floor.
 *
 * @param number its place among the room's claw machines (as a snapshot numbers them)
 * @param fx     the way into the machine (w), in the room's x and z
 * @param stand  where its player stands
 */
public record Machine(int number, String id, String label, double x, double y, double z, double fx, double fz,
                      World.Seat stand) {

    /** The kind of {@code USE_} mark a claw machine has. */
    public static final String KIND = "crane";

    /** The room's claw machines, in order: those with a mark of kind {@link #KIND} and a place to stand marked. */
    public static List<Machine> of(World w) {
        List<Machine> out = new ArrayList<>();
        if (w == null) return out;
        for (World.Usable u : w.usables()) {
            if (!KIND.equals(u.kind())) continue;
            World.Seat stand = null;
            for (World.Seat s : w.seats(u.id())) if (s.index() == 0) stand = s;
            if (stand == null) continue;
            double dx = u.x() - stand.x(), dz = u.z() - stand.z(), d = Math.hypot(dx, dz);
            if (d < 0.2) continue;
            out.add(new Machine(out.size(), u.id(), u.label(), u.x(), u.y(), u.z(), dx / d, dz / d, stand));
        }
        return out;
    }

    /** Machine {@code id} of the room's, or null. */
    public static Machine find(List<Machine> machines, String id) {
        for (Machine m : machines) if (m.id.equals(id)) return m;
        return null;
    }

    /** The room's x of the point (u, w) in the machine. */
    public double worldX(double u, double w) {
        return x - fz * u + fx * w;
    }

    /** The room's z of the point (u, w) in the machine. */
    public double worldZ(double u, double w) {
        return z + fx * u + fz * w;
    }

    /** The room's height of a point {@code y} over the pit's floor. */
    public double worldY(double y) {
        return this.y + y;
    }

    /** How far to the right of the machine's middle (u) the room's point (wx, wz) is, as its player sees it. */
    public double u(double wx, double wz) {
        return -(wx - x) * fz + (wz - z) * fx;
    }

    /** How far into the machine (w) the room's point (wx, wz) is. */
    public double w(double wx, double wz) {
        return (wx - x) * fx + (wz - z) * fz;
    }

    /** The yaw (radians) its player faces: into the machine. */
    public double yaw() {
        return Math.atan2(fx, fz);
    }

    /** Whether {@code st} stands at its controls (where the host stood them). */
    public boolean standing(com.larsons.game.lobby.PlayerState st) {
        return st != null && st.atTable && Math.hypot(st.x - stand.x(), st.z - stand.z()) < 0.3;
    }
}
