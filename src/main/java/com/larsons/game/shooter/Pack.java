package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * How a room's snapshots say things in few bytes. A place is three times 16 bits of the room's own size (8 mm steps in the
 * largest); a monster is a number of 64 bits and one of 16, another player much the same. The host compares these numbers from one
 * snapshot to the next, and sends what differs from what a player has.
 */
public final class Pack {

    /** Bytes of what is in place {@code slot} of a packet's list, with the number of the place. */
    static int bytes(int slot) {
        return slot < Arena.SEATS ? 1 + 8 + 4 + 1 + 1 : slot < Arena.STATS ? 1 + 8 + 2 : slot < Arena.LYING ? 1 + 8 + 8 + 2 + 1 : 1 + 8 + 8;
    }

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

    // ---- a monster: where, which way it faces, and what it is and does ({@link Monster#is}: the last 8 bits of that here, the rest beside it)

    long monster(double x, double y, double z, double yaw, int is) {
        return (long) x(x) << 48 | (long) y(y) << 32 | (long) z(z) << 16 | (long) (Wire.packAngle(yaw) + 128 >> 8 & 0xFF) << 8 | is & 0xFF;
    }

    void monster(Trail into, int time, long m, int more, boolean anew) {
        into.add(time, fromX((int) (m >>> 48)), fromY((int) (m >>> 32)), fromZ((int) (m >>> 16)), (m >>> 8 & 0xFF) / 256.0 * 2 * Math.PI, 0,
                (int) m & 0xFF | (more & 0xFFFF) << 8, anew);
    }

    // ---- another player: where, where they look, what they are doing, how far their gun is raised, how often they have fired, with what, and what they are using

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
        // (two guns of one kind are still two: whoever changes from one to the other is seen to)
        int gun = b.held().kind.ordinal() | (b.gun & 1) << 3;
        return (Wire.packPitch(b.pitch) + 128 >> 8 & 0xFF) << 24 | gun << 20 | THERE | (odd ? ODD : 0) | (b.down ? LIES : 0) | (b.reload > 0 ? LOADS : 0)
                | doing(b) << 8 | b.shots & 0xFF;
    }

    /** What they are using, one more than its number (0: nothing), and which ammo is in their gun. */
    static int more(Body b) {
        return (b.uses > 0 ? b.using().ordinal() + 1 : 0) | b.loads().ordinal() << 4;
    }

    private static final int THERE = 1 << 19, ODD = 1 << 18, LIES = 1 << 17, LOADS = 1 << 16;

    static boolean there(int is) {
        return (is & THERE) != 0;
    }

    /** Out of {@link Trail.Spot#is} of a player: whether it is somebody else than before ... */
    public static boolean other(int is, int before) {
        return ((is ^ before) & (THERE | ODD)) != 0;
    }

    void player(Trail into, int time, long a, int b, int more, boolean anew) {
        into.add(time, fromX((int) (a >>> 48)), fromY((int) (a >>> 32)), fromZ((int) (a >>> 16)), Wire.unpackAngle((int) a), Wire.unpackPitch((short) (b >> 24 << 8)),
                b & 0xFFFFFF | more << 24, anew);
    }

    /** ... the kind of gun in their hands ({@link Gun.Kind}) ... */
    public static int gun(int is) {
        return is >> 20 & 7;
    }

    /** ... which hand of theirs, so to say, it came out of: it differs after a change of guns, even to another of the same kind ... */
    public static int hand(int is) {
        return is >> 20 & 15;
    }

    /** ... whether they are down, and whether they are reloading ... */
    public static boolean down(int is) {
        return (is & LIES) != 0;
    }

    public static boolean reloads(int is) {
        return (is & LOADS) != 0;
    }

    /** ... what they are doing ... */
    public static int doing(int is) {
        return is >> 8 & 0xFF;
    }

    /** ... how many shots they have fired, eight bits of it ... */
    public static int shots(int is) {
        return is & 0xFF;
    }

    /** ... what they are using (null: nothing), and what is in their gun. */
    public static Item using(int is) {
        return Item.of((is >>> 24 & 15) - 1);
    }

    public static Ammo loads(int is) {
        return Ammo.of(is >>> 28 & 3);
    }

    // ---- how a player is: what everybody may know of everybody

    /** How a player is, as the host said last. */
    public static final class Stat {
        /** Whether there is somebody at all; their health, and what is over it; how they are ({@link Arena#UP} ...). */
        public boolean there;
        public int health, shield, state;
        /** Alone they would get up again by themselves; seconds until they are out, or up again; how far a friend is with helping them, 0 to 1. */
        public boolean second;
        public double left, helped;
        public int score, coins;
        /** The gun in their hands. */
        public Gun gun = Gun.BASIC;
        /** Which powerups work for them just now, a bit for each ({@link #has}). */
        private int boosts;

        public boolean has(Item boost) {
            return (boosts >> boost.ordinal() & 1) != 0;
        }
    }

    private static final int SAID = 1 << 11;

    static long stat(double health, int state, boolean second, int left, int helped, int[] boosts, int score) {
        int a = (int) Math.ceil(health) & 0xFF | (state & 3) << 8 | (second ? 1 << 10 : 0) | SAID | (state == Arena.DOWN ? Math.min(255, (left + 14) / 15) << 12 | Math.min(63, helped / 3) << 20 : 0);
        for (int i = 0; i < boosts.length; i++) if (boosts[i] > 0) a |= 1 << 26 + i;
        return (long) a << 32 | score & 0xFFFFFFFFL;
    }

    static void stat(long a, long gun, int coins, int shield, Stat into) {
        int is = (int) (a >>> 32);
        into.there = (is & SAID) != 0;
        into.health = is & 0xFF;
        into.shield = shield;
        into.state = is >> 8 & 3;
        into.second = (is >> 10 & 1) != 0;
        into.left = (is >> 12 & 0xFF) / 4.0;
        into.helped = (is >> 20 & 63) * 3.0 / Arena.HELPS_FOR;
        into.boosts = is >>> 26;
        into.score = (int) a;
        Gun g = Gun.of(gun);
        into.gun = g == null ? Gun.BASIC : g;
        into.coins = coins;
    }

    // ---- what lies about: where, how much is in it, and what it is

    /** What a box of ammo and an item are, among the guns' codes: none of these has nothing in its last three bits ({@link Gun#code}). Which one it is stands before them. */
    private static final int BOX = 1 << 3, ITEM = 2 << 3, WHICH = 6;

    static long what(Loot l) {
        return l == null ? 0 : l.gun() != null ? l.gun().code : l.item() != null ? ITEM | l.item().ordinal() << WHICH : BOX;
    }

    long loot(Loot l) {
        return (long) x(l.x()) << 48 | (long) y(l.y()) << 32 | (long) z(l.z()) << 16 | l.loads().ordinal() << 8 | l.loaded() & 0xFF;
    }

    /** Null: nothing lies there. */
    Loot loot(long a, long what) {
        Gun g = Gun.of(what);
        Item i = (what & 63) == ITEM ? Item.of((int) (what >>> WHICH)) : null;
        if (g == null && i == null && what != BOX) return null;
        return new Loot(fromX((int) (a >>> 48)), fromY((int) (a >>> 32)), fromZ((int) (a >>> 16)), g, i, (int) a & 0xFF, Ammo.of((int) a >> 8 & 3));
    }
}
