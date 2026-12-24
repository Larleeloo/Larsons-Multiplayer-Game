package com.larsons.game.shooter;

/**
 * What lies about until somebody takes it, and where: a gun with so many shots of so much a kind in it; one item for the bag; or
 * a box with so much ammo of one kind for everybody.
 */
public record Loot(double x, double y, double z, Gun gun, Item item, int loaded, Ammo loads) {

    /** From how far away a gun can be taken, metres; the host allows a little more, since it lies there a moment longer on a player's screen. */
    public static final double REACH = 2.4;
    /** A box of ammo opens for whoever comes this near, and an item goes into their bag, metres. */
    public static final double OPENS = 1.15;
    /** The most ammo in a box. */
    public static final int MOST = 250;

    /** A gun nobody has had yet. */
    static Loot gun(double x, double y, double z, Gun g) {
        return new Loot(x, y, z, g, null, g.magazine, Ammo.KINETIC);
    }

    /** What was in somebody's hands or in their bag. */
    static Loot of(double x, double y, double z, Slot l) {
        return l.gun() == null ? item(x, y, z, l.item()) : new Loot(x, y, z, l.gun(), null, l.count(), l.loads());
    }

    static Loot item(double x, double y, double z, Item i) {
        return new Loot(x, y, z, null, i, 1, Ammo.KINETIC);
    }

    /** A box with {@code ammo} of {@code kind} for each player. */
    static Loot box(double x, double y, double z, int ammo, Ammo kind) {
        return new Loot(x, y, z, null, null, Math.max(1, Math.min(MOST, ammo)), kind);
    }

    /** Whether it is a box of ammo. */
    public boolean box() {
        return gun == null && item == null;
    }

    /** Its colour, 0xRRGGBB: what it shines in. */
    public int rgb() {
        return gun != null ? gun.rgb() : item != null ? item.rgb : loads.rgb;
    }

    /** How well {@code b} could mean this gun, the lower the better; -1: it is out of their reach, or behind them, or no gun. */
    double meant(Body b) {
        double dx = x - b.x, dy = y - b.y, dz = z - b.z, far = Math.sqrt(dx * dx + dz * dz);
        if (gun == null || far > REACH || Math.abs(dy) > 1.6) return -1;
        double ahead = far < 0.6 ? 1 : (dx * Math.sin(b.yaw) + dz * Math.cos(b.yaw)) / far;
        return ahead < 0.25 ? -1 : far + 2.5 * (1 - ahead);
    }

    /** Whether somebody at {@code b} is on top of it, so that they get it by walking. */
    boolean under(Body b) {
        return Math.hypot(x - b.x, z - b.z) <= OPENS && Math.abs(y - b.y) <= 1.5;
    }
}
