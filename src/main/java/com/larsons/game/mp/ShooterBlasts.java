package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Stains;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Charge;
import com.larsons.game.shooter.Item;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntFunction;

/**
 * What fire, ice, lightning and a plain blow look like where they strike in the looter-shooter: a shot that goes into a wall or into one of
 * the dead, and a grenade or a rocket that goes off. All of it is put together from what {@link ShooterDust} can do, lamps ({@link
 * ShooterFlashes}) and what stays behind on the ground ({@link ShooterScars}).
 */
final class ShooterBlasts {

    /** The light of a flash of fire, of a blow, and of ice and lightning at their brightest. */
    private static final double[] FLASH = {1.0, 0.72, 0.42}, BLOW = {1.0, 0.92, 0.78}, PALE = {0.72, 0.90, 1.0}, WHITE = {1.0, 0.93, 0.74};

    /** The wave of a blow on its way: from where, how far it goes, and how long it has been. */
    private record Front(double x, double y, double z, double far, double own, double[] age) {}

    /** What runs out through the ground from where something huge has stamped on it: between which distances, how fast, how far it is by now. */
    private record Wave(Place at, double from, double to, double fast, double own, double[] out) {}

    private final Scene scene;
    private final ShooterDust dust;
    /** What a triangle of the room is made of, as {@link ShooterDust} has it. */
    private final IntFunction<double[]> made;
    final ShooterScars scars = new ShooterScars();
    final ShooterFlashes flashes;
    private final List<Front> fronts = new ArrayList<>();
    private final List<Wave> waves = new ArrayList<>();
    private final Bvh.Hit hit = new Bvh.Hit();
    private final Random random = new Random();

    ShooterBlasts(Scene scene, ShooterDust dust, IntFunction<double[]> made) {
        this.scene = scene;
        this.dust = dust;
        this.made = made;
        flashes = new ShooterFlashes(scene, dust, 5);
    }

    private double any(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    /** {@code dt} seconds on. */
    void update(double dt) {
        flashes.update(dt);
        scars.update(dt, scene.stains);
        for (int i = fronts.size() - 1; i >= 0; i--) {
            Front f = fronts.get(i);
            double t = f.age[0] / 0.34;
            if (t >= 1) {
                fronts.remove(i);
                continue;
            }
            double k = (1 - t) * (1 - t);
            scene.bubbles.front(f.x, f.y, f.z, 0.3 + (f.far - 0.3) * (1 - (1 - t) * (1 - t)), 0.34, 0.32, 0.28, k, f.own);
            f.age[0] += dt;
        }
        for (int i = waves.size() - 1; i >= 0; i--) if (runs(waves.get(i), dt)) waves.remove(i);
    }

    /** What glows in the ground where a wave runs through it. */
    private static final double[] BELOW = {1.0, 0.56, 0.20};

    /** A stamp at (x, y, z) runs out through the ground, from {@code from} metres to {@code to}, {@code fast} metres a second: a low wall of earth, with light in the cracks before it, so that one sees when to jump. */
    void waves(double x, double y, double z, double from, double to, double fast) {
        waves.add(new Wave(ground(x, y, z), from, to, fast, random.nextDouble(), new double[]{from, 0}));
    }

    /** A wave goes on for {@code dt} seconds; whether it is over. */
    private boolean runs(Wave w, double dt) {
        double r = w.out[0], on = Math.min(w.to, r + w.fast * dt), left = 1 - (r - w.from) / (w.to - w.from), k = Math.min(1, left * 3);
        if (r >= w.to) return true;
        Place p = w.at;
        scene.streaks.ring(p.x, p.floor + 0.14, p.z, 0, 1, 0, r + 0.12, 0.34 / (r + 0.12), BELOW[0] * 0.8 * k, BELOW[1] * 0.8 * k, BELOW[2] * 0.8 * k, w.own);
        // (as much earth for every metre of it, however long it has become)
        for (w.out[1] += (on * on - r * r) * 3.0; w.out[1] >= 1; w.out[1]--) {
            double a = any(0, 6.283), s = Math.sin(a), c = Math.cos(a), at = any(r, on + 0.05), way = clear(p, s, c, at);
            if (way < at) continue;
            double px = p.x + s * at, pz = p.z + c * at;
            if (random.nextInt(5) < 3) dust.cloud(px, p.floor + 0.08, pz, s * 3.4 + any(-0.4, 0.4), any(0.9, 2.3), c * 3.4 + any(-0.4, 0.4), 0.16, any(0.5, 0.8), 0.42 * k, p.of, any(0.35, 0.75));
            else dust.chip(px, p.floor + 0.06, pz, s * 2.4 + any(-0.8, 0.8), any(1.6, 3.4), c * 2.4 + any(-0.8, 0.8), any(0.015, 0.060), random.nextInt(3) == 0 ? p.of : ShooterDust.EARTH, p.floor, any(0.5, 1.2));
        }
        w.out[0] = on;
        return false;
    }

    // ------------------------------------------------------------------------------------------------ shots

    /**
     * A shot loaded with {@code loads} has gone into the room at (x, y, z), where it faces the way (nx, ny, nz); {@code heavy}: how heavy it
     * was, 1 for a pistol's. This is what its load does; the dust and the splinters are {@link ShooterDust#hit}.
     */
    void wall(Ammo loads, double x, double y, double z, double nx, double ny, double nz, double heavy) {
        double k = Math.sqrt(heavy), ox = x + nx * 0.03, oy = y + ny * 0.03, oz = z + nz * 0.03;
        switch (loads) {
            case KINETIC -> dust.ring(x + nx * 0.02, y + ny * 0.02, z + nz * 0.02, nx, ny, nz, 0.03, 0.24 * k, 0.16, BLOW, 0.30, 0.13);
            case FIRE -> {
                flares(ox, oy, oz, nx, ny, nz, k);
                scars.add(Stains.SOOT, x, y, z, nx, ny, nz, any(0.10, 0.16) * k, 0.05, any(0.9, 1.6), 6, 4);
            }
            case ICE -> {
                freezes(ox, oy, oz, nx, ny, nz, k, y - 3);
                scars.add(Stains.FROST, x, y, z, nx, ny, nz, any(0.13, 0.20) * k, 0.18, 1, any(3.5, 5), 2.5);
            }
            case ELECTRIC -> {
                double[] a = beside(nx, ny, nz), b = Limbs.cross(nx, ny, nz, a[0], a[1], a[2]);
                int n = heavy < 0.6 ? 1 : 2 + random.nextInt(2);
                double first = any(0, 6.283);
                for (int i = 0; i < n; i++) {
                    // (over what it has struck, and a little out of that)
                    double w = first + (i + any(-0.3, 0.3)) * 6.283 / n, far = any(0.14, 0.38) * k, c = Math.cos(w) * far, s = Math.sin(w) * far;
                    dust.arc(ox, oy, oz, ox + a[0] * c + b[0] * s, oy + a[1] * c + b[1] * s, oz + a[2] * c + b[2] * s, 0.045 * k, ShooterDust.BRIGHT, 5, any(0.08, 0.14));
                }
                sparkles(ox, oy, oz, nx, ny, nz, k, y - 3);
                scars.add(Stains.BURN, x, y, z, nx, ny, nz, any(0.10, 0.15) * k, 0.04, 0.35, 5, 3);
            }
        }
    }

    /** ... into one of the dead, from the way (dx, dy, dz); {@code floor}: how high the ground is under it. */
    void body(Ammo loads, double x, double y, double z, double dx, double dy, double dz, double heavy, double floor) {
        double k = Math.sqrt(heavy), ox = x - dx * 0.05, oy = y - dy * 0.05, oz = z - dz * 0.05;
        switch (loads) {
            case KINETIC -> {
                dust.burst(ox, oy, oz, 0.03 * k, 0.10 * k, FLASH, 3.5, 0.06);
                dust.ring(ox, oy, oz, -dx, -dy, -dz, 0.05, 0.40 * k, 0.14, BLOW, 0.30, 0.15);
                dust.cloud(x + dx * 0.1, y, z + dz * 0.1, dx * 2.4 * k, 0.3, dz * 2.4 * k, 0.07, 0.40 * k, 0.26, ShooterDust.STONE, any(0.4, 0.7));
            }
            case FIRE -> flares(ox, oy, oz, -dx, -dy, -dz, 1.25 * k);
            case ICE -> freezes(ox, oy, oz, -dx, -dy, -dz, 1.15 * k, floor);
            case ELECTRIC -> {
                int n = heavy < 0.6 ? 1 : 3;
                for (int i = 0; i < n; i++) dust.arc(ox, oy, oz, x + any(-0.28, 0.28) * k, Math.max(floor + 0.1, y + any(-0.45, 0.35) * k), z + any(-0.28, 0.28) * k, 0.06, ShooterDust.BRIGHT, 5.5, any(0.08, 0.15));
                sparkles(ox, oy, oz, -dx, -dy, -dz, k, floor);
            }
        }
    }

    /** A little fire bursts out of where a shot went in, {@code k} times as large as a pistol's. */
    private void flares(double x, double y, double z, double nx, double ny, double nz, double k) {
        dust.burst(x, y, z, 0.05 * k, 0.15 * k, ShooterDust.FLAMES, 6, 0.07);
        for (int i = 0; i < (k < 0.8 ? 1 : 2); i++) {
            double v = any(0.4, 1.3);
            dust.fire(x, y, z, nx * v + any(-0.3, 0.3), ny * v + any(-0.1, 0.4), nz * v + any(-0.3, 0.3), 0.035 * k, any(0.12, 0.19) * k, 0.8, ShooterDust.FLAMES, 4.5, 0.55, any(0.32, 0.60));
        }
        for (int i = 0; i < 4 * k; i++) {
            double v = any(1.0, 4.5);
            dust.spark(x, y, z, nx * v + any(-1.6, 1.6), ny * v + any(-0.4, 2.4), nz * v + any(-1.6, 1.6), any(0.0018, 0.0036), ShooterDust.EMBERS, any(18, 40), y - 3, any(0.20, 0.65));
        }
    }

    private void freezes(double x, double y, double z, double nx, double ny, double nz, double k, double floor) {
        dust.ball(x, y, z, 0.05 * k, 0.13 * k, ShooterDust.COLD, 1.3, 0.09);
        for (int i = 0; i < 5 * k; i++) {
            double v = any(0.9, 3.4);
            dust.shard(x, y, z, nx * v + any(-1.3, 1.3), ny * v + any(-0.3, 1.9), nz * v + any(-1.3, 1.3), any(0.006, 0.017), ShooterDust.ICE, any(0.6, 2.6), floor, any(0.5, 1.2));
        }
        for (int i = 0; i < (k < 0.8 ? 1 : 3); i++) {
            double v = any(0.3, 1.1);
            dust.vapour(x, y, z, nx * v + any(-0.3, 0.3), ny * v + any(-0.2, 0.3), nz * v + any(-0.3, 0.3), 0.05 * k, any(0.20, 0.34) * k, 0.34, any(0.6, 1.2));
        }
    }

    private void sparkles(double x, double y, double z, double nx, double ny, double nz, double k, double floor) {
        dust.ball(x, y, z, 0.04 * k, 0.12 * k, ShooterDust.BRIGHT, 1.8, 0.08);
        for (int i = 0; i < 5 * k; i++) {
            double v = any(1.5, 6.5);
            dust.spark(x, y, z, nx * v + any(-2.2, 2.2), ny * v + any(-0.8, 2.8), nz * v + any(-2.2, 2.2), any(0.0014, 0.0030), ShooterDust.BRIGHT, any(14, 34), floor, any(0.10, 0.40));
        }
    }

    /** Some way square to (x, y, z). */
    private static double[] beside(double x, double y, double z) {
        double[] a = Math.abs(y) < 0.9 ? new double[]{-z, 0, x} : new double[]{0, z, -y};
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new double[]{a[0] / l, a[1] / l, a[2] / l};
    }

    // ------------------------------------------------------------------------------------------------ blasts

    /** Where something goes off: a little off what it struck, the way out of that, how high the ground is there and what that is made of. */
    private record Place(double x, double y, double z, double nx, double ny, double nz, double floor, boolean ground, double[] of) {}

    /** {@code c} goes off. */
    void bursts(Charge c) {
        Place p = place(c);
        if (c.item == null) {
            switch (c.loads) {
                case KINETIC -> {
                    fireball(p, 0.80, c.far());
                    blow(p, 0.75, c.far());
                }
                case FIRE -> {
                    fireball(p, 1.0, c.far());
                    burnsOn(p, c.far(), 10);
                }
                case ICE -> ice(p, 0.85, c.far());
                case ELECTRIC -> {
                    fireball(p, 0.35, c.far());
                    lightning(p, 0.85, c.far());
                }
            }
            return;
        }
        switch (c.item) {
            case FIRE -> {
                fireball(p, 0.85, c.far());
                burnsOn(p, c.far(), 16);
            }
            case ICE -> ice(p, 1, c.far());
            case ELECTRIC -> lightning(p, 1, c.far());
            case KINETIC -> blow(p, 1.25, c.far());
            default -> fireball(p, 1.1, c.far());
        }
    }

    /** Where the ground is under (x, y, z), a little above it, and what it is made of. */
    private Place ground(double x, double y, double z) {
        boolean there = scene.room.rays.hit((float) x, (float) (y + 0.8), (float) z, 0, -1, 0, 2.4f, hit);
        double floor = there ? y + 0.8 - hit.t : y;
        return new Place(x, floor + 0.08, z, 0, 1, 0, floor, there, made.apply(there ? hit.triangle : -1));
    }

    /** Something heavy comes down on the ground at (x, y, z): what lay there flies up, and dust runs out from it. */
    void slams(double x, double y, double z, double k) {
        Place p = ground(x, y, z);
        double q = Math.sqrt(k);
        debris(p, (int) (13 * k), (int) (22 * k), 0.50 * q, 0.75 * q);
        for (int i = 0; i < 7 * k; i++) dust.cloud(p.x + any(-0.2, 0.2) * k, p.floor + 0.1, p.z + any(-0.2, 0.2) * k, any(-0.8, 0.8), any(0.6, 2.2) * q, any(-0.8, 0.8), 0.18 * q, any(0.6, 1.0) * q, 0.45, p.of, any(0.8, 1.6));
        stirs(p, 1.7 * k, 0.26, (int) (12 * k), 0.8);
    }

    /** A blade goes into it: a little earth comes up beside it. */
    void digs(double x, double y, double z) {
        Place p = ground(x, y, z);
        for (int i = 0; i < 12; i++) dust.chip(p.x, p.floor + 0.05, p.z, any(-1.4, 1.4), any(0.8, 2.4), any(-1.4, 1.4), any(0.012, 0.035), i % 2 == 0 ? p.of : ShooterDust.EARTH, p.floor, any(0.7, 1.6));
        for (int i = 0; i < 4; i++) dust.cloud(p.x, p.floor + 0.08, p.z, any(-0.6, 0.6), any(0.2, 0.8), any(-0.6, 0.6), 0.10, any(0.35, 0.55), 0.35, p.of, any(0.5, 1.0));
    }

    /** What has gone foul in a bloated corpse, as light and as a cloud. */
    private static final double[] FOUL = {1.0, 0.60, 0.20}, WIND = {0.30, 0.27, 0.13};

    /** A bloated corpse bursts, its middle at (x, y, z): what was alight in it, the wind it held, and what is left of its bones and its clothes. */
    void splits(double x, double y, double z) {
        boolean ground = scene.room.rays.hit((float) x, (float) y, (float) z, 0, -1, 0, 2.2f, hit);
        Place p = new Place(x, y, z, 0, 0, 0, ground ? y - hit.t : y - 2.2, ground, made.apply(ground ? hit.triangle : -1));
        double[] v = new double[3];
        fronts.add(new Front(x, y - 0.3, z, 3.0, random.nextDouble(), new double[1]));
        dust.ball(x, y, z, 0.45, 1.5, FOUL, 6, 0.12);
        dust.burst(x, y, z, 0.5, 1.5, FOUL, 5, 0.14);
        flashes.light(x, y + 0.5, z, new double[]{1, 0.60, 0.20}, 1500, 0.50, false);
        for (int i = 0; i < 26; i++) {
            out(p, 0.8, v);
            double go = any(1.5, 7.5), large = any(0.9, 1.7);
            dust.glowing(x + v[0] * 0.25, y + v[1] * 0.25, z + v[2] * 0.25, v[0] * go, v[1] * go * 0.7 + 0.3, v[2] * go, large * 0.3, large, any(0.35, 0.6), WIND, any(0.15, 0.7), any(0.9, 2.4));
        }
        for (int i = 0; i < 14; i++) {
            out(p, 0.8, v);
            double go = any(1, 4.5);
            dust.cloud(x + v[0] * 0.3, y + v[1] * 0.3, z + v[2] * 0.3, v[0] * go, v[1] * go + 0.4, v[2] * go, 0.2, any(0.6, 1.1), 0.5, ShooterDust.RAGS, any(0.8, 1.8));
        }
        for (int i = 0; i < 64; i++) {
            // (rags fly wide and slowly, bones hard)
            out(p, 1, v);
            boolean rag = i % 5 < 2;
            double go = rag ? any(1.5, 6) : any(3, 11);
            dust.chip(x + v[0] * 0.2, y + v[1] * 0.2, z + v[2] * 0.2, v[0] * go, v[1] * go + (rag ? 2.6 : 1.8), v[2] * go, rag ? any(0.025, 0.075) : any(0.010, 0.032), rag ? ShooterDust.RAGS : ShooterDust.BONE, p.floor, any(1.6, 3.6));
        }
        for (int i = 0; i < 34; i++) {
            out(p, 1, v);
            double go = any(3, 13);
            dust.spark(x, y, z, v[0] * go, v[1] * go + 1.5, v[2] * go, any(0.0022, 0.0048), ShooterDust.EMBERS, any(16, 40), p.floor, any(0.30, 1.1));
        }
        if (!ground) return;
        dust.ring(x, p.floor + 0.12, z, 0, 1, 0, 0.5, 2.8, 0.20, FOUL, 0.22, 0.32);
        stirs(p, 2.8, 0.32, 22, 0.8);
        scars.add(Stains.SOOT, x, p.floor, z, 0, 1, 0, 1.3, 0.08, 1.2, 12, 6);
    }

    /** The colour of steam, as light. */
    static final double[] STEAM = {0.50, 0.53, 0.56};

    /** A boiler bursts, its middle at (x, y, z): the fire that was in it, its steam, and the iron it was made of. */
    void boils(double x, double y, double z) {
        boolean ground = scene.room.rays.hit((float) x, (float) y, (float) z, 0, -1, 0, 3.4f, hit);
        Place p = new Place(x, y, z, 0, 0, 0, ground ? y - hit.t : y - 3.4, ground, made.apply(ground ? hit.triangle : -1));
        double[] v = new double[3];
        fireball(p, 1.45, 7);
        fronts.add(new Front(x, y - 0.4, z, 8, random.nextDouble(), new double[1]));
        flashes.light(x, y + 1.0, z, new double[]{1, 0.62, 0.30}, 5200, 0.55, false);
        for (int i = 0; i < 44; i++) {
            // (its steam is out before one sees where from)
            out(p, 0.6, v);
            double go = any(5, 15), large = any(1.0, 2.0);
            dust.glowing(x + v[0] * 0.5, y + v[1] * 0.4, z + v[2] * 0.5, v[0] * go, v[1] * go * 0.7 + 0.4, v[2] * go, large * 0.30, large, any(0.30, 0.50), STEAM, any(0.10, 0.30), any(1.2, 3.2));
        }
        for (int i = 0; i < 90; i++) {
            out(p, 1, v);
            double go = any(4, 15);
            dust.chip(x + v[0] * 0.4, y + v[1] * 0.4, z + v[2] * 0.4, v[0] * go, v[1] * go + 3.0, v[2] * go, any(0.015, 0.075), i % 4 == 0 ? ShooterDust.WOOD : ShooterDust.IRON, p.floor, any(2.0, 4.2));
        }
        for (int i = 0; i < 60; i++) {
            out(p, 1, v);
            double go = any(5, 19);
            dust.spark(x, y, z, v[0] * go, v[1] * go + 2.5, v[2] * go, any(0.0028, 0.0065), ShooterDust.EMBERS, any(20, 48), p.floor, any(0.5, 1.8));
        }
        if (ground) burnsOn(new Place(x, p.floor + 0.1, z, 0, 1, 0, p.floor, true, p.of), 4.2, 12);
    }

    private Place place(Charge c) {
        double x = c.x + c.nx * 0.12, y = c.y + c.ny * 0.12, z = c.z + c.nz * 0.12;
        boolean ground = scene.room.rays.hit((float) x, (float) (y + 0.25), (float) z, 0, -1, 0, 1.9f, hit);
        return new Place(x, y, z, c.nx, c.ny, c.nz, ground ? y + 0.25 - hit.t : y - 1.9, ground, made.apply(ground ? hit.triangle : -1));
    }

    /** What stays on the ground of it, and on the wall it struck: {@code wide} metres from its middle to its rim. */
    private void marks(Place p, int kind, double wide, double grows, double glows, double stays, double fades) {
        double off = p.y - p.floor;
        if (p.ground && off < 1.3) scars.add(kind, p.x, p.floor, p.z, 0, 1, 0, wide * (1 - 0.45 * off), grows, glows, stays, fades);
        if (p.ny < 0.7 && scene.room.rays.hit((float) p.x, (float) p.y, (float) p.z, (float) -p.nx, (float) -p.ny, (float) -p.nz, 0.6f, hit)) {
            scars.add(kind, p.x - p.nx * hit.t, p.y - p.ny * hit.t, p.z - p.nz * hit.t, p.nx, p.ny, p.nz, wide, grows, glows, stays, fades);
        }
    }

    /** Some way out from what it struck, mostly: into {@code out}. */
    private void out(Place p, double flat, double[] out) {
        double x, y, z, l;
        do {
            x = any(-1, 1);
            y = any(-1, 1);
            z = any(-1, 1);
            l = x * x + y * y + z * z;
        } while (l > 1 || l < 0.01);
        l = Math.sqrt(l);
        double in = (x * p.nx + y * p.ny + z * p.nz) / l;
        // (what would go into the wall is thrown back by it)
        double k = in < 0 ? -2 * in : 0;
        out[0] = x / l + p.nx * k;
        out[1] = (y / l + p.ny * k) * flat;
        out[2] = z / l + p.nz * k;
    }

    /** Dust and splinters of the ground, thrown up and outward. */
    private void debris(Place p, int clouds, int chips, double hard, double large) {
        double[] v = new double[3];
        if (p.ground) for (int i = 0; i < clouds; i++) {
            double a = (i + any(0, 1)) * 6.283 / clouds, k = any(3.5, 9.5) * hard, s = Math.sin(a), c = Math.cos(a);
            dust.cloud(p.x + s * 0.3, p.floor + 0.12, p.z + c * 0.3, s * k, any(0.2, 1.4), c * k, any(0.12, 0.25), any(0.65, 1.25) * large, 0.40, p.of, any(0.9, 2.1));
        }
        for (int i = 0; i < chips; i++) {
            out(p, 1, v);
            double k = any(2.5, 9) * hard;
            dust.chip(p.x, Math.max(p.floor + 0.05, p.y), p.z, v[0] * k, v[1] * k + 2.2, v[2] * k, any(0.012, 0.050) * large, p.of, p.ground ? p.floor : p.floor - 3, any(1.1, 2.6));
        }
    }

    /** Its wave, which goes {@code far} metres in {@code lasts} seconds, takes along what lies on the ground as it comes by. */
    private void stirs(Place p, double far, double lasts, int many, double thick) {
        if (!p.ground) return;
        for (int i = 0; i < many; i++) {
            double a = i * 2.399 + any(-0.2, 0.2), s = Math.sin(a), c = Math.cos(a), r = far * any(0.10, 0.92), on = clear(p, s, c, r);
            if (on < r) continue;
            double left = 1 - r / far, k = 1.2 + 6.5 * left;
            dust.later = lasts * (1 - Math.sqrt(left));
            dust.cloud(p.x + s * r, p.floor + any(0.05, 0.22), p.z + c * r, s * k, any(0.1, 0.9), c * k, any(0.12, 0.24), any(0.6, 1.1), 0.34 * thick, p.of, any(0.8, 1.9));
        }
        dust.later = 0;
    }

    /** Fire and black smoke, {@code k} times as large as a grenade's; its wave goes {@code far} metres. */
    private void fireball(Place p, double k, double far) {
        double[] v = new double[3];
        dust.ball(p.x, p.y, p.z, 0.35 * k, 1.5 * k, FLASH, 9, 0.11);
        dust.ball(p.x, p.y + 0.2, p.z, 0.9 * k, 2.6 * k, ShooterDust.FLAMES, 1.1, 0.34);
        dust.burst(p.x, p.y, p.z, 0.6 * k, 1.7 * k, ShooterDust.FLAMES, 6, 0.13);
        flashes.light(p.x + p.nx * 0.5, p.y + 1.1, p.z + p.nz * 0.5, new double[]{1, 0.55, 0.22}, 2300 * k, 0.60, false);
        for (int i = 0; i < 26 * k; i++) {
            out(p, 0.85, v);
            double go = any(2.5, 10.5) * k, large = any(0.55, 1.1) * k;
            dust.fire(p.x + v[0] * 0.15, p.y + v[1] * 0.15, p.z + v[2] * 0.15, v[0] * go, v[1] * go + 0.8, v[2] * go, large * 0.35, large, 0.95, ShooterDust.FLAMES, 6, any(0.50, 0.75), any(0.7, 1.5));
        }
        for (int i = 0; i < 9 * k; i++) {
            // what is left of it rises, black
            out(p, 0.6, v);
            double large = any(0.9, 1.5) * k;
            dust.later = any(0.10, 0.30);
            dust.fire(p.x + v[0] * 0.6 * k, p.y + 0.4 * k + v[1] * 0.4, p.z + v[2] * 0.6 * k, v[0] * 0.9, any(0.8, 1.9), v[2] * 0.9, large * 0.45, large, 0.55, ShooterDust.FLAMES, 2.2, any(0.12, 0.25), any(1.8, 3.2));
        }
        dust.later = 0;
        for (int i = 0; i < 40 * k; i++) {
            out(p, 1, v);
            double go = any(4, 17) * Math.sqrt(k);
            dust.spark(p.x, p.y, p.z, v[0] * go, v[1] * go + 1.5, v[2] * go, any(0.0022, 0.0052), ShooterDust.EMBERS, any(18, 44), p.floor, any(0.30, 1.2));
        }
        for (int i = 0; i < 16 * k; i++) {
            out(p, 1, v);
            dust.later = any(0.1, 0.5);
            dust.glowing(p.x + v[0] * any(0.3, 1.4) * k, p.y + 0.2 + v[1] * any(0.2, 1.2) * k, p.z + v[2] * any(0.3, 1.4) * k, any(-0.4, 0.4), any(0.3, 1.3), any(-0.4, 0.4), any(0.005, 0.011), 0.003, 0.9, ShooterDust.EMBERS, any(14, 30), any(0.9, 2.4));
        }
        dust.later = 0;
        if (p.ground) dust.ring(p.x, p.floor + 0.10, p.z, 0, 1, 0, 0.4, far * 0.95, 0.14, FLASH, 0.45 * Math.min(1, k), 0.30);
        stirs(p, far * 0.95, 0.30, (int) (18 * k), 0.8);
        debris(p, (int) (20 * k), (int) (20 * k), 1, 1);
        marks(p, Stains.SOOT, 2.0 * k, 0.08, 2.8, 14, 6);
    }

    /** Flames that stand on the ground round it for a while. */
    private void burnsOn(Place p, double far, int many) {
        if (!p.ground) return;
        for (int i = 0; i < many; i++) {
            double a = (i + any(0, 1)) * 2.399, r = far * 0.66 * Math.sqrt((i + 0.6) / many), s = Math.sin(a), c = Math.cos(a);
            r = clear(p, s, c, r);
            double x = p.x + s * r, z = p.z + c * r;
            if (!scene.room.rays.hit((float) x, (float) (p.floor + 0.7), (float) z, 0, -1, 0, 1.6f, hit)) continue;
            double y = p.floor + 0.7 - hit.t, high = any(0.60, 1.35) * (1.15 - 0.5 * r / far), lasts = any(1.4, 2.8);
            dust.later = r / 11;
            for (int j = 0; j < 5; j++) dust.flame(x + any(-0.24, 0.24), y - 0.04, z + any(-0.24, 0.24), high * (j == 0 ? 1 : any(0.35, 0.8)), high * any(0.17, 0.27), ShooterDust.FLAMES, 2.6, lasts * (j == 0 ? 1 : any(0.6, 0.95)));
            if (i % 3 == 0) dust.fire(x, y + 0.25, z, any(-0.2, 0.2), any(0.7, 1.3), any(-0.2, 0.2), 0.14, any(0.45, 0.8), 0.40, ShooterDust.FLAMES, 2.5, 0.3, any(1.2, 2.2));
            if (i % 2 == 0) scars.add(Stains.SOOT, x, y, z, 0, 1, 0, any(0.35, 0.6), 0.4, lasts + 0.6, lasts + 6, 5);
        }
        dust.later = 0;
        flashes.light(p.x, p.floor + 0.8, p.z, new double[]{1, 0.50, 0.17}, 190, 2.8, false);
    }

    /** How far one gets from it that way over the ground, {@code r} metres at the most, before there is a wall. */
    private double clear(Place p, double dx, double dz, double r) {
        return scene.room.rays.hit((float) p.x, (float) (p.floor + 0.45), (float) p.z, (float) dx, 0, (float) dz, (float) r, hit) ? Math.max(0.1, hit.t - 0.15) : r;
    }

    private void ice(Place p, double k, double far) {
        double[] v = new double[3];
        dust.ball(p.x, p.y, p.z, 0.3 * k, 1.3 * k, PALE, 7, 0.10);
        dust.ball(p.x, p.y + 0.2, p.z, 0.9 * k, 2.9 * k, ShooterDust.COLD, 0.55, 0.45);
        flashes.light(p.x + p.nx * 0.5, p.y + 1.1, p.z + p.nz * 0.5, new double[]{0.45, 0.76, 1}, 1300 * k, 0.65, false);
        for (int i = 0; i < 52 * k; i++) {
            out(p, 1, v);
            double go = any(3, 11) * Math.sqrt(k);
            dust.shard(p.x, p.y, p.z, v[0] * go, v[1] * go + 1.6, v[2] * go, any(0.014, 0.055), ShooterDust.ICE, any(0.5, 1.8), p.floor, any(0.9, 2.2));
        }
        if (p.ground) for (int i = 0; i < 24 * k; i++) {
            double a = i * 2.399, go = any(3, 9.5), s = Math.sin(a), c = Math.cos(a);
            dust.vapour(p.x + s * 0.25, p.floor + any(0.10, 0.30), p.z + c * 0.25, s * go, any(0, 0.5), c * go, any(0.18, 0.3), any(0.9, 1.6) * k, 0.40, any(1.5, 3.2));
        }
        for (int i = 0; i < 14 * k; i++) {
            out(p, 1, v);
            double go = any(1.5, 6);
            dust.vapour(p.x, p.y, p.z, v[0] * go, v[1] * go + 1.2, v[2] * go, any(0.16, 0.28), any(0.7, 1.2) * k, 0.46, any(0.9, 2.0));
        }
        for (int i = 0; i < 44 * k; i++) {
            // glints that hang in the air, and sink
            out(p, 0.8, v);
            double off = any(0.5, 2.8) * k;
            dust.later = any(0.05, 0.6);
            dust.glowing(p.x + v[0] * off, p.y + 0.5 + Math.abs(v[1]) * off * 0.7, p.z + v[2] * off, any(-0.25, 0.25), any(-0.7, -0.1), any(-0.25, 0.25), any(0.003, 0.0065), 0.002, 0.9, ShooterDust.COLD, any(8, 24), any(0.8, 2.4));
        }
        dust.later = 0;
        if (p.ground) dust.ring(p.x, p.floor + 0.10, p.z, 0, 1, 0, 0.4, far * 0.98, 0.18, ShooterDust.COLD, 0.55, 0.36);
        debris(p, 6, 8, 0.8, 0.8);
        marks(p, Stains.FROST, far * 0.80, 0.40, 1, 5.5, 3);
    }

    private void lightning(Place p, double k, double far) {
        double[] v = new double[3];
        double top = Math.max(p.y, p.floor + 0.55);
        dust.ball(p.x, p.y, p.z, 0.25 * k, 1.0 * k, WHITE, 9, 0.09);
        dust.ball(p.x, top, p.z, 0.7 * k, 2.2 * k, ShooterDust.BRIGHT, 0.9, 0.40);
        flashes.light(p.x + p.nx * 0.5, top + 0.8, p.z + p.nz * 0.5, new double[]{1, 0.82, 0.48}, 2000 * k, 0.65, true);
        for (int i = 0; i < 18 * k; i++) {
            // to the ground all round, one after the other
            double a = i * 2.399 + any(-0.3, 0.3), r = clear(p, Math.sin(a), Math.cos(a), any(0.25, 0.85) * far), x = p.x + Math.sin(a) * r, z = p.z + Math.cos(a) * r;
            double y = scene.room.rays.hit((float) x, (float) (p.floor + 0.9), (float) z, 0, -1, 0, 2.2f, hit) ? p.floor + 0.9 - hit.t : p.floor;
            dust.later = i < 5 ? 0 : any(0, 0.42);
            dust.arc(p.x, top, p.z, x, y + 0.02, z, any(0.14, 0.26), ShooterDust.BRIGHT, i < 5 ? 9 : 6, any(0.10, 0.18));
            if (i % 2 == 1) continue;
            // and on over it from there
            double b = a + any(-1.4, 1.4), on = any(0.4, 1.1);
            dust.later += 0.03;
            dust.arc(x, y + 0.04, z, x + Math.sin(b) * on, y + 0.06, z + Math.cos(b) * on, 0.09, ShooterDust.BRIGHT, 4.5, any(0.10, 0.22));
        }
        for (int i = 0; i < 7; i++) {
            // a ball of it that hangs there and crackles
            out(p, 1, v);
            double r = any(0.35, 0.75) * k;
            dust.later = any(0, 0.5);
            dust.arc(p.x + v[0] * r, top + v[1] * r, p.z + v[2] * r, p.x - v[1] * r, top + v[2] * r, p.z - v[0] * r, 0.12, ShooterDust.BRIGHT, 5, any(0.08, 0.16));
        }
        dust.later = 0;
        for (int i = 0; i < 54 * k; i++) {
            out(p, 1, v);
            double go = any(4, 15);
            dust.spark(p.x, p.y, p.z, v[0] * go, v[1] * go + 1.5, v[2] * go, any(0.0016, 0.0038), ShooterDust.BRIGHT, any(16, 40), p.floor, any(0.2, 0.9));
        }
        for (int i = 0; i < 6 * k; i++) dust.smoke(p.x + any(-0.4, 0.4), p.y + 0.2, p.z + any(-0.4, 0.4), any(-0.5, 0.5), any(0.4, 1.4), any(-0.5, 0.5), 0.2, any(0.6, 1.1), 0.24, any(1.2, 2.4));
        if (p.ground) dust.ring(p.x, p.floor + 0.10, p.z, 0, 1, 0, 0.4, far * 0.98, 0.12, ShooterDust.BRIGHT, 0.45, 0.28);
        debris(p, 7, 8, 0.8, 0.8);
        marks(p, Stains.BURN, 2.6 * k, 0.06, 1.1, 10, 5);
    }

    /** A blow that throws everything back: air, dust and stone, and no fire at all. */
    private void blow(Place p, double k, double far) {
        fronts.add(new Front(p.x, p.floor + Math.min(0.4, p.y - p.floor), p.z, far * k * 0.9, random.nextDouble(), new double[1]));
        dust.ball(p.x, p.y, p.z, 0.3 * k, 1.1 * k, BLOW, 3.5, 0.09);
        flashes.light(p.x + p.nx * 0.5, p.y + 1.1, p.z + p.nz * 0.5, new double[]{1, 0.93, 0.80}, 700 * k, 0.20, false);
        if (p.ground) {
            dust.ring(p.x, p.floor + 0.12, p.z, 0, 1, 0, 0.5, far * k, 0.24, BLOW, 0.20, 0.38);
            stirs(p, far * k, 0.38, (int) (46 * k), 1);
        }
        debris(p, (int) (34 * k), (int) (30 * k), 1.45, 1.15);
        marks(p, Stains.STAR, far * 0.55, 0.05, 0, 16, 6);
    }
}
