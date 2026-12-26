package com.larsons.game.mp;

import com.larsons.game.g3d.world.Puffs;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Streaks;

import java.util.Random;

/**
 * What is stirred up in a room of the looter-shooter: the dust out of a grave, splinters where a shot goes in, smoke at a muzzle,
 * what is left of the dead when they fall apart; and what fire, frost and lightning are made of ({@link ShooterBlasts}). It drifts, falls and is
 * gone; nothing of it matters to anybody, so each player's own game makes its own. Once a frame ({@link #update}) it is all handed to
 * what draws it: {@link Puffs}, and {@link Streaks} for all that is light.
 */
final class ShooterDust {

    /** The colour of what is stirred up, as light: old stone, earth, bone, rags, wood, iron; smoke; and what a ghost is made of. */
    static final double[] STONE = {0.30, 0.275, 0.24}, EARTH = {0.115, 0.082, 0.055}, BONE = {0.50, 0.44, 0.34}, RAGS = {0.085, 0.070, 0.055}, WOOD = {0.24, 0.15, 0.08},
            IRON = {0.16, 0.16, 0.17}, SMOKE = {0.30, 0.31, 0.34}, SPIRIT = {0.30, 0.62, 1.0}, EMBERS = {1.0, 0.42, 0.08};
    /** The light of fire, of ice and of lightning; ice itself, and the vapour that comes off it. */
    static final double[] FLAMES = {1.0, 0.34, 0.065}, COLD = {0.34, 0.74, 1.0}, BRIGHT = {1.0, 0.61, 0.15}, ICE = {0.45, 0.62, 0.78}, VAPOUR = {0.42, 0.52, 0.62};

    private static final int MOST = 1800, CLOUD = 0, CHIP = 1, SPARK = 2, FIRE = 3, ARC = 4, RING = 5, BALL = 6, BURST = 7, FLAME = 8;

    /** One of them on its way. */
    private static final class Bit {
        int kind;
        double x, y, z, vx, vy, vz, wide, grows, turn, spins, thick, r, g, b, glow, own, age, lasts, falls, drag, floor;
        /** Where lightning ends, or the way a ring faces; how wide it was at first. */
        double tx, ty, tz, from;
    }

    private final Bit[] all = new Bit[MOST];
    private int count;
    private final Random random = new Random();
    /** What is stirred up now begins so many seconds later. Whoever sets it sets it back to 0. */
    double later;

    double any(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    private Bit add() {
        if (count == MOST) return null;
        Bit b = all[count];
        if (b == null) b = all[count] = new Bit();
        count++;
        b.glow = b.falls = b.vx = b.vy = b.vz = b.spins = b.grows = 0;
        b.age = -later;
        b.drag = 1;
        b.floor = -1e9;
        b.own = random.nextDouble();
        b.turn = random.nextDouble() * 6.283;
        return b;
    }

    /** A cloud at (x, y, z) that goes the way (vx, vy, vz) and slows, {@code wide} at first and {@code to} in the end. */
    void cloud(double x, double y, double z, double vx, double vy, double vz, double wide, double to, double thick, double[] of, double lasts) {
        Bit b = add();
        if (b == null) return;
        b.kind = CLOUD;
        b.x = x;
        b.y = y;
        b.z = z;
        b.vx = vx;
        b.vy = vy;
        b.vz = vz;
        b.wide = wide;
        b.lasts = lasts;
        b.grows = (to - wide) / lasts;
        b.thick = thick;
        b.spins = any(-0.5, 0.5);
        b.drag = 1.6;
        b.falls = 0.06;
        colour(b, of, any(0.85, 1.15));
    }

    /** A cloud of smoke: it is stopped sooner than dust, and rises; and it is hot at first, so that one sees it in the dark. */
    void smoke(double x, double y, double z, double vx, double vy, double vz, double wide, double to, double thick, double lasts) {
        int before = count;
        cloud(x, y, z, vx, vy, vz, wide, to, thick, SMOKE, lasts);
        if (count == before) return;
        all[count - 1].drag = 4.2;
        all[count - 1].falls = -0.9;
        all[count - 1].glow = 0.55;
    }

    /** The vapour that comes off ice: it sinks, and shines a little. */
    void vapour(double x, double y, double z, double vx, double vy, double vz, double wide, double to, double thick, double lasts) {
        int before = count;
        cloud(x, y, z, vx, vy, vz, wide, to, thick, VAPOUR, lasts);
        if (count == before) return;
        all[count - 1].drag = 3.6;
        all[count - 1].falls = 0.55;
        all[count - 1].glow = 0.10;
    }

    /** ... that gives off light besides, so much of its own colour. */
    void glowing(double x, double y, double z, double vx, double vy, double vz, double wide, double to, double thick, double[] of, double glow, double lasts) {
        int before = count;
        cloud(x, y, z, vx, vy, vz, wide, to, thick, of, lasts);
        if (count == before) return;
        all[count - 1].glow = glow;
        all[count - 1].falls = -0.25;
    }

    /** A splinter from (x, y, z) that falls to {@code floor} and lies there until it is gone. */
    void chip(double x, double y, double z, double vx, double vy, double vz, double wide, double[] of, double floor, double lasts) {
        Bit b = add();
        if (b == null) return;
        b.kind = CHIP;
        b.x = x;
        b.y = y;
        b.z = z;
        b.vx = vx;
        b.vy = vy;
        b.vz = vz;
        b.wide = wide;
        b.lasts = lasts;
        b.spins = any(-14, 14);
        b.falls = 9.8;
        b.drag = 0.4;
        b.floor = floor;
        colour(b, of, any(0.7, 1.3));
    }

    /** ... that shines besides, so much of its own colour: ice, glass. */
    void shard(double x, double y, double z, double vx, double vy, double vz, double wide, double[] of, double glow, double floor, double lasts) {
        int before = count;
        chip(x, y, z, vx, vy, vz, wide, of, floor, lasts);
        if (count != before) all[count - 1].glow = glow;
    }

    /** A spark from (x, y, z), {@code wide} metres to each side and drawn out along its way, so many times as bright as {@code of}; it bounces on {@code floor}. */
    void spark(double x, double y, double z, double vx, double vy, double vz, double wide, double[] of, double bright, double floor, double lasts) {
        int before = count;
        chip(x, y, z, vx, vy, vz, wide, of, floor, lasts);
        if (count == before) return;
        Bit b = all[count - 1];
        b.kind = SPARK;
        b.glow = bright;
        b.drag = 2.2;
    }

    /** A cloud that burns with fire of this colour, so many times as bright, for the first {@code burns} (0 to 1) of its time; what is left of it then is black smoke that rises. */
    void fire(double x, double y, double z, double vx, double vy, double vz, double wide, double to, double thick, double[] of, double bright, double burns, double lasts) {
        int before = count;
        cloud(x, y, z, vx, vy, vz, wide, to, thick, of, lasts);
        if (count == before) return;
        Bit b = all[count - 1];
        b.kind = FIRE;
        b.r = of[0] * bright;
        b.g = of[1] * bright;
        b.b = of[2] * bright;
        b.glow = burns;
        b.drag = 3.4;
        b.falls = -1.3;
    }

    /** Lightning from one place to another that strays up to {@code wide} metres. */
    void arc(double x0, double y0, double z0, double x1, double y1, double z1, double wide, double[] of, double bright, double lasts) {
        Bit b = light(ARC, x0, y0, z0, wide, wide, of, bright, lasts);
        if (b == null) return;
        b.tx = x1;
        b.ty = y1;
        b.tz = z1;
    }

    /** A wave that runs out from (x, y, z) over what faces the way (nx, ny, nz), from {@code wide} metres to {@code to}; {@code thick}: how far in it reaches, 0 to 1. */
    void ring(double x, double y, double z, double nx, double ny, double nz, double wide, double to, double thick, double[] of, double bright, double lasts) {
        Bit b = light(RING, x, y, z, wide, to, of, bright, lasts);
        if (b == null) return;
        b.tx = nx;
        b.ty = ny;
        b.tz = nz;
        b.thick = thick;
    }

    /** A flash: a ball of light that dies away. */
    void ball(double x, double y, double z, double wide, double to, double[] of, double bright, double lasts) {
        light(BALL, x, y, z, wide, to, of, bright, lasts);
    }

    /** Where one looks from. */
    private double eyeX, eyeY, eyeZ;

    /** One looks from (x, y, z) now. */
    void eye(double x, double y, double z) {
        eyeX = x;
        eyeY = y;
        eyeZ = z;
    }

    /** How much one can bear, 0 to 1, of a light so {@code wide} round (x, y, z): right before the eye it would be all there is to see. */
    double bears(double x, double y, double z, double wide) {
        return Math.clamp(far(x, y, z) / (3.5 * wide), 0.07, 1);
    }

    /** How much there is to see, 0 to 1, of a cloud so {@code wide} round (x, y, z): whoever stands in it looks out through it, also when a gun's flash lights it up. */
    private double thins(double x, double y, double z, double wide) {
        return Math.clamp(far(x, y, z) / (1.8 * wide) - 0.25, 0, 1);
    }

    private double far(double x, double y, double z) {
        return Math.sqrt((x - eyeX) * (x - eyeX) + (y - eyeY) * (y - eyeY) + (z - eyeZ) * (z - eyeZ));
    }

    /** Fire that bursts out to all sides and is over at once. */
    void burst(double x, double y, double z, double wide, double to, double[] of, double bright, double lasts) {
        light(BURST, x, y, z, wide, to, of, bright, lasts);
    }

    /** A flame that stands at (x, y, z), so high, for a while. */
    void flame(double x, double y, double z, double high, double wide, double[] of, double bright, double lasts) {
        Bit b = light(FLAME, x, y, z, wide, wide, of, bright, lasts);
        if (b != null) b.thick = high;
    }

    private Bit light(int kind, double x, double y, double z, double wide, double to, double[] of, double bright, double lasts) {
        Bit b = add();
        if (b == null) return null;
        b.kind = kind;
        b.x = x;
        b.y = y;
        b.z = z;
        b.wide = b.from = wide;
        b.grows = to - wide;
        b.lasts = lasts;
        colour(b, of, bright);
        return b;
    }

    private static void colour(Bit b, double[] of, double k) {
        b.r = of[0] * k;
        b.g = of[1] * k;
        b.b = of[2] * k;
    }

    // ---- what happens

    /** A shot has gone into what is made of {@code of} at (x, y, z), which faces the way (nx, ny, nz). {@code pellet}: one of many; {@code heavy}: how heavy it was, 1 for a pistol's. */
    void hit(double x, double y, double z, double nx, double ny, double nz, double[] of, boolean pellet, double heavy) {
        int n = pellet ? 1 : heavy > 1.5 ? 4 : 2;
        for (int i = 0; i < n; i++) {
            double k = any(0.5, 1.6) * Math.sqrt(heavy);
            cloud(x + nx * 0.05, y + ny * 0.05, z + nz * 0.05, nx * k + any(-0.2, 0.2), ny * k + any(0, 0.3), nz * k + any(-0.2, 0.2), 0.05, any(0.22, 0.42) * Math.sqrt(heavy), 0.42, of, any(0.5, 0.9));
        }
        for (int i = 0; i < (pellet ? 2 : Math.round(5 * heavy)); i++) {
            double k = any(1.2, 4.2);
            chip(x + nx * 0.02, y + ny * 0.02, z + nz * 0.02, nx * k + any(-1.4, 1.4), ny * k + any(-0.4, 2.0), nz * k + any(-1.4, 1.4), any(0.006, 0.018), of, y - 3, any(0.5, 1.1));
        }
        // lead on stone strikes a few sparks, on iron many
        int sparks = of == IRON ? pellet ? 5 : 12 : of == STONE ? pellet ? 1 : (int) Math.round(4 * heavy) : 0;
        for (int i = 0; i < sparks; i++) {
            double k = any(1.5, 7.0);
            spark(x + nx * 0.02, y + ny * 0.02, z + nz * 0.02, nx * k + any(-2.6, 2.6), ny * k + any(-1.0, 3.0), nz * k + any(-2.6, 2.6), any(0.0014, 0.0030), EMBERS, any(16, 40), y - 3, any(0.10, 0.45));
        }
        if (sparks > 0) glowing(x + nx * 0.02, y + ny * 0.02, z + nz * 0.02, 0, 0, 0, 0.03, 0.09, 0.8, EMBERS, pellet ? 3 : 6, 0.07);
    }

    /** One of the dead has been hit at (x, y, z) from the way (dx, dy, dz): dust and splinters of bone out of it, and a little out behind. */
    void struck(double x, double y, double z, double dx, double dy, double dz, boolean large, boolean head, double floor) {
        double[] of = head ? BONE : RAGS;
        cloud(x, y, z, -dx * 0.5 + any(-0.2, 0.2), 0.25, -dz * 0.5 + any(-0.2, 0.2), 0.07, any(0.28, 0.45), 0.40, STONE, any(0.45, 0.8));
        for (int i = 0; i < (large ? 2 : 4); i++) {
            double k = i % 2 == 0 ? any(1.0, 3.2) : -any(0.6, 1.8);
            chip(x, y, z, dx * k + any(-1.1, 1.1), dy * k + any(0.3, 2.4), dz * k + any(-1.1, 1.1), any(0.010, 0.030), random.nextBoolean() ? BONE : of, floor, any(0.7, 1.5));
        }
        // (the light in its skull is what one has to hit)
        for (int i = 0; i < (!head ? 0 : large ? 2 : 7); i++) {
            double k = any(1.0, 5.0);
            spark(x, y, z, dx * k + any(-2.4, 2.4), dy * k + any(-0.6, 3.0), dz * k + any(-2.4, 2.4), any(0.0030, 0.0060), EMBERS, any(18, 36), floor, any(0.25, 0.7));
        }
    }

    /** A ghost has been hit at (x, y, z) from the way (dx, dy, dz): what it is made of tears out behind it, with a splinter or two of bone. */
    void torn(double x, double y, double z, double dx, double dy, double dz, boolean large, boolean head, double floor) {
        for (int i = 0; i < (large ? 1 : 3); i++) {
            double k = any(0.7, 2.4);
            glowing(x, y, z, dx * k + any(-0.4, 0.4), dy * k + any(-0.1, 0.5), dz * k + any(-0.4, 0.4), any(0.05, 0.09), any(0.24, 0.42), 0.20, SPIRIT, 1.1, any(0.4, 0.8));
        }
        for (int i = 0; i < (large ? 2 : 6); i++) {
            double k = any(0.8, 3.6);
            glowing(x, y, z, dx * k + any(-1.2, 1.2), dy * k + any(-0.6, 1.6), dz * k + any(-1.2, 1.2), any(0.006, 0.013), 0.003, 0.9, SPIRIT, 18, any(0.25, 0.7));
        }
        if (!large || head) {
            for (int i = 0; i < 2; i++) chip(x, y, z, dx * any(0.6, 2.4) + any(-1.1, 1.1), any(0.3, 2.2), dz * any(0.6, 2.4) + any(-1.1, 1.1), any(0.010, 0.024), BONE, floor, any(0.7, 1.5));
        }
    }

    /** One burns away, {@code far} of the way, 0 to 1, just now about (x, y, z): wisps and sparks that rise from it, for the {@code dt} seconds just gone. */
    void wisps(double x, double y, double z, double far, double dt) {
        double much = Math.sqrt(4 * far * (1 - far));
        for (double n = 34 * much * dt; n > random.nextDouble(); n--) {
            glowing(x + any(-0.28, 0.28), y + any(-0.25, 0.20), z + any(-0.28, 0.28), any(-0.3, 0.3), any(0.4, 1.2), any(-0.3, 0.3), any(0.05, 0.10), any(0.25, 0.45), 0.14, SPIRIT, 0.9, any(0.6, 1.2));
        }
        for (double n = 130 * much * dt; n > random.nextDouble(); n--) {
            glowing(x + any(-0.32, 0.32), y + any(-0.25, 0.20), z + any(-0.32, 0.32), any(-0.5, 0.5), any(0.6, 2.2), any(-0.5, 0.5), any(0.005, 0.012), 0.003, 0.9, SPIRIT, 24, any(0.5, 1.4));
        }
    }

    /** A ghost's bolt is at (x, y, z) and has come (vx, vy, vz) a moment ago: what stays behind of it, for the {@code dt} seconds just gone. */
    void trails(double x, double y, double z, double vx, double vy, double vz, double dt) {
        for (double n = 55 * dt; n > random.nextDouble(); n--) {
            double u = any(0.1, 0.8);
            glowing(x - vx * u, y - vy * u, z - vz * u, any(-0.4, 0.4), any(-0.3, 0.5), any(-0.4, 0.4), any(0.04, 0.08), any(0.16, 0.30), 0.13, SPIRIT, 1.0, any(0.3, 0.7));
            u = any(0, 0.9);
            glowing(x - vx * u, y - vy * u, z - vz * u, any(-0.9, 0.9), any(-0.8, 0.9), any(-0.9, 0.9), any(0.005, 0.010), 0.003, 0.9, SPIRIT, 20, any(0.25, 0.7));
        }
    }

    /** A ghost's bolt breaks on something that faces the way (nx, ny, nz): cold fire that runs out over it, and embers of it that fly off. {@code much}: how much of the fire; less of it right before the eye. */
    void breaks(double x, double y, double z, double nx, double ny, double nz, double much) {
        for (int i = 0; i < 2 + 7 * much; i++) {
            double k = any(0.8, 2.6);
            glowing(x + nx * 0.06, y + ny * 0.06, z + nz * 0.06, nx * any(0.2, 1.0) + any(-k, k), ny * any(0.2, 1.0) + any(-k, k), nz * any(0.2, 1.0) + any(-k, k), any(0.06, 0.12), any(0.30, 0.55), 0.22 * much, SPIRIT, 1.3, any(0.35, 0.8) * (0.4 + 0.6 * much));
        }
        for (int i = 0; i < 22; i++) {
            double k = any(1.0, 4.5);
            glowing(x + nx * 0.03, y + ny * 0.03, z + nz * 0.03, nx * k + any(-2.2, 2.2), ny * k + any(-1.2, 2.6), nz * k + any(-2.2, 2.2), any(0.006, 0.014), 0.003, 0.9, SPIRIT, 24, any(0.25, 0.8));
        }
    }

    /** Somebody at (x, y, z) shoves the air away from them, to the way {@code yaw}: it takes along what lies on the ground, made of {@code of}. */
    void pushes(double x, double y, double z, double yaw, double[] of) {
        for (int i = 0; i < 18; i++) {
            double a = yaw + any(-0.55, 0.55), k = any(3.2, 6.5), off = any(0.5, 1.1), sx = Math.sin(a), sz = Math.cos(a);
            cloud(x + sx * off, y + any(0.05, 0.35), z + sz * off, sx * k, any(0.1, 0.7), sz * k, any(0.07, 0.14), any(0.45, 0.85), 0.24, of, any(0.45, 0.95));
        }
        for (int i = 0; i < 8; i++) {
            // the push itself: air one sees for a moment
            double a = yaw + (i - 3.5) * 0.15, sx = Math.sin(a), sz = Math.cos(a);
            glowing(x + sx * 0.7, y + 1.15 + any(-0.35, 0.35), z + sz * 0.7, sx * 7.5, any(-0.3, 0.3), sz * 7.5, 0.10, any(0.40, 0.60), 0.07, SPIRIT, 0.25, any(0.16, 0.26));
        }
        for (int i = 0; i < 10; i++) {
            double a = yaw + any(-0.6, 0.6), k = any(2.0, 6.0);
            chip(x + Math.sin(a) * 0.7, y + 0.04, z + Math.cos(a) * 0.7, Math.sin(a) * k, any(0.6, 2.4), Math.cos(a) * k, any(0.005, 0.014), of, y, any(0.6, 1.2));
        }
    }

    /** Motes of this colour that rise round what lies at (x, y, z), so many a second, for the {@code dt} seconds just gone. */
    void motes(double x, double y, double z, double[] of, double much, double dt) {
        for (double n = much * dt; n > random.nextDouble(); n--) {
            glowing(x + any(-0.34, 0.34), y + any(0, 0.7), z + any(-0.34, 0.34), any(-0.08, 0.08), any(0.10, 0.40), any(-0.08, 0.08), any(0.004, 0.008), 0.002, 0.9, of, any(5, 14), any(0.9, 2.2));
        }
    }

    /** Something heavy has moved on the ground at (x, y, z): a ring of dust {@code wide} metres round, {@code much} 0 to 1, and splinters of {@code of}. */
    void crumbles(double x, double y, double z, double wide, double much, double[] of) {
        int n = (int) Math.round(10 * much);
        for (int i = 0; i < n; i++) {
            double a = (i + random.nextDouble()) / n * 6.283, k = any(0.5, 1.3);
            cloud(x + Math.sin(a) * wide * 0.8, y + 0.06, z + Math.cos(a) * wide * 0.8, Math.sin(a) * k, any(0.1, 0.5), Math.cos(a) * k, any(0.12, 0.25), any(0.5, 0.95), 0.34, of, any(1.0, 2.2));
        }
        for (int i = 0; i < 14 * much; i++) {
            double a = random.nextDouble() * 6.283, k = any(0.4, 2.0);
            chip(x + Math.sin(a) * wide, y + 0.05, z + Math.cos(a) * wide, Math.sin(a) * k, any(1.0, 3.4) * Math.sqrt(much), Math.cos(a) * k, any(0.010, 0.035), of, y, any(0.9, 1.9));
        }
    }

    /** A line of dust along what slides through the ground, from (x0, z0) to (x1, z1), for the {@code dt} seconds just gone. */
    void grinds(double x0, double y, double z0, double x1, double z1, double dt) {
        for (double n = 34 * dt; n > random.nextDouble(); n--) {
            double t = random.nextDouble();
            cloud(x0 + (x1 - x0) * t, y + 0.05, z0 + (z1 - z0) * t, any(-0.5, 0.5), any(0.1, 0.6), any(-0.5, 0.5), 0.15, any(0.6, 1.1), 0.30, STONE, any(1.2, 2.4));
            if (random.nextInt(3) == 0) chip(x0 + (x1 - x0) * t, y + 0.05, z0 + (z1 - z0) * t, any(-0.8, 0.8), any(1.0, 2.6), any(-0.8, 0.8), any(0.008, 0.024), STONE, y, any(0.8, 1.6));
        }
    }

    /** What lies there crumbles, {@code far} of the way, 0 to 1: ash that rises from it, and embers in it, for the {@code dt} seconds just gone. */
    void fades(double x, double y, double z, double far, double dt) {
        double much = 4 * far * (1 - far);
        for (double n = 26 * much * dt; n > random.nextDouble(); n--) {
            cloud(x + any(-0.55, 0.55), y + any(-0.05, 0.12), z + any(-0.55, 0.55), any(-0.15, 0.15), any(0.15, 0.55), any(-0.15, 0.15), any(0.06, 0.12), any(0.30, 0.55), 0.26, RAGS, any(0.9, 1.7));
        }
        for (double n = 60 * much * dt; n > random.nextDouble(); n--) {
            glowing(x + any(-0.6, 0.6), y + any(-0.06, 0.10), z + any(-0.6, 0.6), any(-0.2, 0.2), any(0.4, 1.2), any(-0.2, 0.2), any(0.006, 0.013), 0.004, 0.9, EMBERS, 26, any(0.5, 1.3));
        }
    }

    /** {@code dt} seconds on, and all that is left of it into {@code scene}. */
    void update(double dt, Scene scene) {
        Puffs out = scene.puffs;
        Streaks lines = scene.streaks;
        out.clear();
        for (int i = count - 1; i >= 0; i--) {
            Bit b = all[i];
            b.age += dt;
            if (b.age < 0) continue;
            if (b.age >= b.lasts) {
                // (the last one into its place)
                all[i] = all[--count];
                all[count] = b;
                continue;
            }
            double k = b.age / b.lasts;
            if (b.kind >= ARC) {
                shines(b, k, lines);
                continue;
            }
            double slows = Math.exp(-b.drag * dt);
            b.vx *= slows;
            b.vz *= slows;
            b.vy = b.vy * slows - b.falls * dt;
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            b.z += b.vz * dt;
            if ((b.kind == CHIP || b.kind == SPARK) && b.y < b.floor + 0.01 && b.vy < 0) {
                b.y = b.floor + 0.01;
                b.vy = b.vy < -1 ? -b.vy * 0.28 : 0;
                b.vx *= 0.45;
                b.vz *= 0.45;
                b.spins *= 0.3;
            }
            b.turn += b.spins * dt;
            b.wide += b.grows * dt;
            switch (b.kind) {
                // (one that flies past right before the eye would be a black square there: it looks no larger than from two metres off)
                case CHIP -> out.chip(b.x, b.y, b.z, b.wide * Math.min(1, (1 - k) * 6) * Math.min(1, far(b.x, b.y, b.z) / 2), b.turn, b.r, b.g, b.b, b.own, b.glow);
                case SPARK -> {
                    // (as the eye keeps it: as long as it flies in a sixtieth of a second and a bit)
                    double v = b.glow * (1 - k * k), l = 0.022;
                    lines.line(b.x - b.vx * l, b.y - b.vy * l, b.z - b.vz * l, b.x, b.y, b.z, b.wide, b.r * v, b.g * v, b.b * v);
                }
                case FIRE -> out.fire(b.x, b.y, b.z, b.wide, b.turn, b.thick * Math.min(1, k * 14) * Math.pow(1 - k, 1.3), b.r, b.g, b.b, b.own, Math.max(0, 1 - k / b.glow));
                default -> out.cloud(b.x, b.y, b.z, b.wide, b.turn, b.thick * Math.min(1, k * 9) * (1 - k) * (1 - k * 0.4) * thins(b.x, b.y, b.z, b.wide), b.r, b.g, b.b, b.own, b.glow == 0 ? 0 : b.glow * bears(b.x, b.y, b.z, 0.6 * b.wide));
            }
        }
    }

    /** One of those that are light alone, {@code k} of its time over, 0 to 1. */
    private void shines(Bit b, double k, Streaks lines) {
        double v = (1 - k) * (1 - k);
        switch (b.kind) {
            case ARC -> lines.arc(b.x, b.y, b.z, b.tx, b.ty, b.tz, b.wide, b.r * (1 - k * k), b.g * (1 - k * k), b.b * (1 - k * k), b.own);
            case RING -> {
                // (fast at first, and slower and slower)
                double wide = b.from + b.grows * (1 - (1 - k) * (1 - k) * (1 - 0.4 * k));
                lines.ring(b.x, b.y, b.z, b.tx, b.ty, b.tz, wide, b.thick, b.r * v, b.g * v, b.b * v, b.own);
            }
            case BALL, BURST -> {
                double wide = b.from + b.grows * Math.sqrt(k), q = v * bears(b.x, b.y, b.z, wide);
                if (b.kind == BALL) lines.ball(b.x, b.y, b.z, wide, b.r * q, b.g * q, b.b * q);
                else lines.burst(b.x, b.y, b.z, wide, b.r * q, b.g * q, b.b * q, b.own);
            }
            default -> {
                double stands = Math.min(1, k * b.lasts * 7) * Math.min(1, (1 - k) * 2.4);
                lines.flame(b.x, b.y, b.z, b.thick * (0.25 + 0.75 * stands), b.wide * (0.5 + 0.5 * stands), b.r * stands, b.g * stands, b.b * stands, b.own);
            }
        }
    }
}
