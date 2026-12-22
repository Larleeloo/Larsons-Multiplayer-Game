package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * How a room's snapshots say things in few bytes. A place is three times 16 bits of the room's own size (8 mm steps in the
 * largest); a monster is one number of 64 bits, another player one and a half. The host compares these numbers from one
 * snapshot to the next, and sends what differs from what a player has.
 */
public final class Pack {

    /** Bytes of a monster and of another player in a snapshot, with the number of their place in it. */
    static final int MONSTER = 1 + 8, PLAYER = 1 + 8 + 4 + 1;

    private final double x0, y0, z0, sx, sy, sz;

    Pack(Ground g) {
        x0 = g.minX;
        y0 = g.lowest - 4;
        z0 = g.minZ;
        sx = (g.maxX - g.minX) / 65535;
        sy = (g.highest - g.lowest + 24) / 65535;
        sz = (g.maxZ - g.minZ) / 65535;
    }

    private static int pack(double v, double from, double step) {
        return (int) Math.max(0, Math.min(65535, Math.round((v - from) / step)));
    }

    int x(double v) {
        return pack(v, x0, sx);
    }

    int y(double v) {
        return pack(v, y0, sy);
    }

    int z(double v) {
        return pack(v, z0, sz);
    }

    double fromX(int p) {
        return x0 + (p & 0xFFFF) * sx;
    }

    double fromY(int p) {
        return y0 + (p & 0xFFFF) * sy;
    }

    double fromZ(int p) {
        return z0 + (p & 0xFFFF) * sz;
    }

    // ---- a monster: where, which way it faces, and what it is and does ({@link Monster#is})

    long monster(double x, double y, double z, double yaw, int is) {
        return (long) x(x) << 48 | (long) y(y) << 32 | (long) z(z) << 16 | (long) (Wire.packAngle(yaw) + 128 >> 8 & 0xFF) << 8 | is & 0xFF;
    }

    void monster(Trail into, int time, long m, boolean anew) {
        into.add(time, fromX((int) (m >>> 48)), fromY((int) (m >>> 32)), fromZ((int) (m >>> 16)), (m >>> 8 & 0xFF) / 256.0 * 2 * Math.PI, 0,
                (int) m & 0xFF, anew);
    }

    // ---- another player: where, where they look, what they are doing, how far their gun is raised, how often they have fired

    /** What another player is doing. */
    public static final int GROUND = 1, CROUCHING = 2, SPRINTING = 4, SLIDING = 8, DASHING = 16, CLIMBING = 32, SHOVING = 64, AIMING = 128;

    static int doing(Body b) {
        return (b.ground ? GROUND : 0) | (b.crouching ? CROUCHING : 0) | (b.sprinting ? SPRINTING : 0) | (b.slide > 0 ? SLIDING : 0)
                | (b.dash > 0 ? DASHING : 0) | (b.climb > 0 ? CLIMBING : 0) | (Hands.shoving(b) ? SHOVING : 0) | (b.raised > 127 ? AIMING : 0);
    }

    long player(Body b) {
        return (long) x(b.x) << 48 | (long) y(b.y) << 32 | (long) z(b.z) << 16 | Wire.packAngle(b.yaw);
    }

    /** Never 0: that is an empty place. {@code odd} turns over with each new player who takes the place. */
    static int hands(Body b, boolean odd) {
        return (Wire.packPitch(b.pitch) + 128 >> 8 & 0xFF) << 24 | (b.gun & 0xF) << 20 | THERE | (odd ? ODD : 0) | doing(b) << 8 | b.shots & 0xFF;
    }

    private static final int THERE = 1 << 19, ODD = 1 << 18;

    static boolean there(int is) {
        return (is & THERE) != 0;
    }

    /** Out of {@link Trail.Spot#is} of a player: whether it is somebody else than before ... */
    public static boolean other(int is, int before) {
        return ((is ^ before) & (THERE | ODD)) != 0;
    }

    void player(Trail into, int time, long a, int b, boolean anew) {
        into.add(time, fromX((int) (a >>> 48)), fromY((int) (a >>> 32)), fromZ((int) (a >>> 16)), Wire.unpackAngle((int) a), Wire.unpackPitch((short) (b >> 24 << 8)),
                b & 0xFFFFFF, anew);
    }

    /** ... the gun in their hands ... */
    public static int gun(int is) {
        return is >> 20 & 0xF;
    }

    /** ... what they are doing ... */
    public static int doing(int is) {
        return is >> 8 & 0xFF;
    }

    /** ... and how many shots they have fired, eight bits of it. */
    public static int shots(int is) {
        return is & 0xFF;
    }
}
