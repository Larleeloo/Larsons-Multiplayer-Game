package com.larsons.game.shooter;

/** A gun that lies about until somebody takes it: where, and how many shots are in it. */
public record Loot(double x, double y, double z, Gun gun, int loaded) {

    /** From how far away it can be taken, metres; the host allows a little more, since it lies there a moment longer on a player's screen. */
    public static final double REACH = 2.4;

    /** How well {@code b} could mean this one, the lower the better; -1: it is out of their reach, or behind them. */
    double meant(Body b) {
        double dx = x - b.x, dy = y - b.y, dz = z - b.z, far = Math.sqrt(dx * dx + dz * dz);
        if (far > REACH || Math.abs(dy) > 1.6) return -1;
        double ahead = far < 0.6 ? 1 : (dx * Math.sin(b.yaw) + dz * Math.cos(b.yaw)) / far;
        return ahead < 0.25 ? -1 : far + 2.5 * (1 - ahead);
    }
}
