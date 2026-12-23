package com.larsons.game.shooter;

/**
 * What lies about until somebody takes it, and where: a gun with so many shots in it, or a box of ammo ({@code gun} is null)
 * with so much for everybody.
 */
public record Loot(double x, double y, double z, Gun gun, int loaded) {

    /** From how far away a gun can be taken, metres; the host allows a little more, since it lies there a moment longer on a player's screen. */
    public static final double REACH = 2.4;
    /** A box of ammo opens for whoever comes this near, metres. */
    public static final double OPENS = 1.15;
    /** The most ammo in a box. */
    public static final int MOST = 250;

    /** A box with {@code ammo} for each player. */
    static Loot box(double x, double y, double z, int ammo) {
        return new Loot(x, y, z, null, Math.max(1, Math.min(MOST, ammo)));
    }

    /** Whether it is a box of ammo. */
    public boolean box() {
        return gun == null;
    }

    /** How well {@code b} could mean this gun, the lower the better; -1: it is out of their reach, or behind them, or no gun. */
    double meant(Body b) {
        double dx = x - b.x, dy = y - b.y, dz = z - b.z, far = Math.sqrt(dx * dx + dz * dz);
        if (box() || far > REACH || Math.abs(dy) > 1.6) return -1;
        double ahead = far < 0.6 ? 1 : (dx * Math.sin(b.yaw) + dz * Math.cos(b.yaw)) / far;
        return ahead < 0.25 ? -1 : far + 2.5 * (1 - ahead);
    }
}
