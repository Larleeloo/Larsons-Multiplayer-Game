package com.larsons.game.pinball;

import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;

import java.util.ArrayList;
import java.util.List;

/**
 * A pinball table in the room, as its marks place it: the {@code USE_} mark of kind {@value #KIND} on its playfield,
 * between the flippers at their foot ({@link Playfield}'s u = 0, w = 0, at the playfield's height there), and
 * {@code SEAT_<id>_0}, where its player stands at the front of the cabinet, facing up the table. The playfield
 * slopes up away from the player by {@link Playfield#SLOPE}: its u runs to the player's right, w up the playfield,
 * h straight out of it.
 *
 * @param number its place among the room's pinball tables (as a snapshot numbers them)
 * @param fx     the way up the table, in the room's x and z
 * @param stand  where its player stands
 */
public record PinballTable(int number, String id, String label, double x, double y, double z, double fx, double fz,
                           World.Seat stand) {

    /** The kind of {@code USE_} mark a pinball table has. */
    public static final String KIND = "pinball";

    /** The room's pinball tables, in order: those with a mark of kind {@link #KIND} and a place to stand marked. */
    public static List<PinballTable> of(World w) {
        List<PinballTable> out = new ArrayList<>();
        if (w == null) return out;
        for (World.Usable u : w.usables()) {
            if (!KIND.equals(u.kind())) continue;
            World.Seat stand = null;
            for (World.Seat s : w.seats(u.id())) if (s.index() == 0) stand = s;
            if (stand == null) continue;
            double dx = u.x() - stand.x(), dz = u.z() - stand.z(), d = Math.hypot(dx, dz);
            if (d < 0.1) continue;
            out.add(new PinballTable(out.size(), u.id(), u.label(), u.x(), u.y(), u.z(), dx / d, dz / d, stand));
        }
        return out;
    }

    /** Table {@code id} of the room's, or null. */
    public static PinballTable find(List<PinballTable> tables, String id) {
        for (PinballTable t : tables) if (t.id.equals(id)) return t;
        return null;
    }

    /** Its playfield's art and colours (each table its own). */
    public Playfield.Theme theme() {
        return Playfield.Theme.of(number);
    }

    /** How far along the room's floor (toward the back of the table) the playfield's point (w, h) is from the mark. */
    public static double along(double w, double h) {
        return w * Playfield.COS - h * Playfield.SIN;
    }

    /** How high over the mark the playfield's point (w, h) is. */
    public static double rise(double w, double h) {
        return w * Playfield.SIN + h * Playfield.COS;
    }

    /** The room's x of the playfield's point (u, w), {@code h} out of it. */
    public double worldX(double u, double w, double h) {
        return x - fz * u + fx * along(w, h);
    }

    /** The room's height of the playfield's point (w, h). */
    public double worldY(double w, double h) {
        return y + rise(w, h);
    }

    /** The room's z of the playfield's point (u, w), {@code h} out of it. */
    public double worldZ(double u, double w, double h) {
        return z + fx * u + fz * along(w, h);
    }

    /** How far to the right of the playfield's middle line (u) the room's point (wx, wz) is, as its player sees it. */
    public double u(double wx, double wz) {
        return -(wx - x) * fz + (wz - z) * fx;
    }

    /** How far along the floor toward the table's back the room's point (wx, wz) is from the mark. */
    public double ahead(double wx, double wz) {
        return (wx - x) * fx + (wz - z) * fz;
    }

    /** The yaw (radians) its player faces: up the table. */
    public double yaw() {
        return Math.atan2(fx, fz);
    }

    /** Whether {@code st} stands at the front of it (where the host stood them). */
    public boolean standing(PlayerState st) {
        return st != null && st.atTable && Math.hypot(st.x - stand.x(), st.z - stand.z()) < 0.3;
    }
}
