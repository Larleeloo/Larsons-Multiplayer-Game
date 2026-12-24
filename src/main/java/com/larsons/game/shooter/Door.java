package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/** A door that rises once a room is cleared: at which of the room's gates, what is behind it, and what there is more of there. */
public record Door(int gate, Site to, int more) {

    /** What a room can have twice as much of as others. */
    public static final int GUNS = 0, AMMO = 1, COINS = 2, ITEMS = 3;
    private static final String[] MORE = {"More guns", "More ammo", "More coins", "More items"};

    /** One waits at a door this far to the side of its middle, and this far in from it, metres. */
    static final double WIDE = 2.1, DEEP = 3.4;

    public String says() {
        return MORE[Math.max(0, Math.min(MORE.length - 1, more))];
    }

    /** Whether somebody at (x, y, z) stands before {@code g}. */
    static boolean before(Layout.Gate g, double x, double y, double z) {
        double fx = StrictMath.sin(g.yaw()), fz = StrictMath.cos(g.yaw()), dx = x - g.x(), dz = z - g.z(), on = dx * fx + dz * fz;
        return on < DEEP && on > -1 && Math.abs(dz * fx - dx * fz) < WIDE && Math.abs(y - g.y()) < 1.8;
    }

    public void write(Wire.Writer w) {
        w.u8(gate);
        to.write(w);
        w.u8(more);
    }

    public static Door read(Wire.Reader r) {
        return new Door(r.u8(), Site.read(r), r.u8());
    }
}
