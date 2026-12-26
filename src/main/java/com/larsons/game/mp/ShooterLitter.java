package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Prop;
import com.larsons.game.g3d.world.Rays;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Thing;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What guns throw out and let go: cases, shells, empty glasses; and the ice that one of the dead falls to pieces as. It all tumbles,
 * bounces on whatever is there, lies about for a while and is gone. Only to be seen and heard: nobody else has the same ones in the
 * same places.
 */
final class ShooterLitter {

    /** So many at most, the oldest going first; and how long one lies there, seconds. */
    private static final int MOST = 72;
    private static final double LIES = 9, SHRINKS = 0.5;
    /** How much of its speed is left after it has bounced: straight up, and along the ground. */
    private static final double SPRINGS = 0.36, SLIDES = 0.62;
    /** What was thrown out near the eye was seen through a longer lens ({@link Fighter#update}): how long it takes to be as wide as it is, seconds. */
    private static final double NARROWS = 0.16;

    private static final class Bit {
        Thing thing;
        double x, y, z, vx, vy, vz, age, lay = -1;
        /** Its axes, one after the other, as they are turned; the way it tumbles (radians a second); and what its first ones are drawn out by. */
        final double[] turned = new double[9], wide = new double[9];
        double sx, sy, sz, size = 1;
        /** How far its middle is off the ground when it lies. */
        double high;
        /** What it is heard as when it first meets the ground (null: it is not), how fast it can tumble and how long it lies there. */
        String sound;
        double tumbles, lies = LIES;
    }

    private final List<Bit> bits = new ArrayList<>();
    private final Scene scene;
    private final Rays rays;
    private final Heard heard;
    private final Bvh.Hit hit = new Bvh.Hit();
    private final Random random = new Random();

    /** Whoever lets one of the shooter's sounds be heard from somewhere. */
    interface Heard {
        void at(String sound, double x, double y, double z, double loud);
    }

    /** In the room {@code scene}, on whatever {@code rays} meet. */
    ShooterLitter(Scene scene, Rays rays, Heard heard) {
        this.scene = scene;
        this.rays = rays;
        this.heard = heard;
    }

    /** {@code s} leaves a gun. */
    void add(Fighter.Spent s) {
        add(s, 1);
    }

    /** ... of a gun {@code size} times as large. */
    void add(Fighter.Spent s, double size) {
        boolean small = s.prop().reach() * size < 0.03;
        Bit b = add(s.prop(), s.matrix()[12], s.matrix()[13], s.matrix()[14], s.vx(), s.vy(), s.vz());
        Arm.dye(b.thing, s.rgb(), 0.02);
        b.sound = small ? "case" : "shell";
        b.tumbles = small ? 26 : 12;
        b.high = (small ? 0.006 : 0.012) * size;
        b.size = size;
        // its own axes, square to each other again, and what they were drawn out to
        double[] t = b.turned;
        for (int i = 0; i < 9; i++) t[i] = b.wide[i] = s.matrix()[i / 3 * 4 + i % 3];
        square(t);
        for (int i = 0; i < 9; i++) b.wide[i] -= t[i];
        spin(b, b.tumbles);
    }

    /** A lump of ice {@code size} times as large as {@code prop} flies off; {@code sound}: what it is heard as when it comes down, or null. */
    void ice(Prop prop, double x, double y, double z, double vx, double vy, double vz, double size, String sound) {
        Bit b = add(prop, x, y, z, vx, vy, vz);
        b.thing.taken[0] = 1;
        b.thing.taken[3] = random.nextFloat();
        b.sound = sound;
        b.tumbles = 9;
        b.high = 0.45 * size * prop.reach();
        b.lies = 1.6 + 1.6 * random.nextDouble();
        for (int i = 0; i < 9; i++) b.turned[i] = random.nextDouble() - 0.5;
        square(b.turned);
        b.size = size;
        spin(b, b.tumbles);
    }

    private Bit add(Prop prop, double x, double y, double z, double vx, double vy, double vz) {
        if (bits.size() >= MOST) scene.things.remove(bits.removeFirst().thing);
        Bit b = new Bit();
        b.thing = new Thing(prop);
        b.x = x;
        b.y = y;
        b.z = z;
        b.vx = vx;
        b.vy = vy;
        b.vz = vz;
        scene.things.add(b.thing);
        bits.add(b);
        return b;
    }

    private void spin(Bit b, double fast) {
        b.sx = (random.nextDouble() - 0.5) * 2 * fast;
        b.sy = (random.nextDouble() - 0.5) * 2 * fast;
        b.sz = (random.nextDouble() - 0.5) * 2 * fast;
    }

    void update(double dt) {
        for (int i = bits.size() - 1; i >= 0; i--) {
            Bit b = bits.get(i);
            b.age += dt;
            if (b.lay < 0) {
                for (int n = (int) Math.ceil(dt / 0.008), k = 0; k < n && b.lay < 0; k++) flies(b, dt / n);
            } else if ((b.lay += dt) > b.lies + SHRINKS) {
                scene.things.remove(b.thing);
                bits.remove(i);
                continue;
            }
            double size = b.size * (b.lay < b.lies ? 1 : Math.max(0.01, 1 - (b.lay - b.lies) / SHRINKS)), wide = Math.max(0, 1 - b.age / NARROWS);
            for (int k = 0; k < 9; k++) b.thing.matrix[k / 3 * 4 + k % 3] = (float) ((b.turned[k] + b.wide[k] * wide) * size);
            b.thing.matrix[12] = (float) b.x;
            b.thing.matrix[13] = (float) b.y;
            b.thing.matrix[14] = (float) b.z;
        }
    }

    private void flies(Bit b, double dt) {
        b.vy -= 9.8 * dt;
        double v = Math.sqrt(b.vx * b.vx + b.vy * b.vy + b.vz * b.vz), far = v * dt;
        if (v > 1e-6 && rays.hit((float) b.x, (float) b.y, (float) b.z, (float) (b.vx / v), (float) (b.vy / v), (float) (b.vz / v), (float) (far + b.high), hit)) {
            double nx = hit.nx, ny = hit.ny, nz = hit.nz, into = b.vx * nx + b.vy * ny + b.vz * nz;
            if (into > 0) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
                into = -into;
            }
            // (its first bounce is heard, and all the others with it)
            if (into < -0.5 && b.sound != null) {
                heard.at(b.sound, b.x, b.y, b.z, Math.min(1, -into * 0.35));
                b.sound = null;
            }
            b.vx = (b.vx - into * nx) * SLIDES - into * nx * SPRINGS;
            b.vy = (b.vy - into * ny) * SLIDES - into * ny * SPRINGS;
            b.vz = (b.vz - into * nz) * SLIDES - into * nz * SPRINGS;
            spin(b, Math.min(b.tumbles, -into * 9));
            if (ny > 0.6 && -into * SPRINGS < 0.28) {
                rests(b, nx, ny, nz);
                return;
            }
        } else {
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            b.z += b.vz * dt;
        }
        // (it is given up where there is no ground)
        if (b.age > 6) b.lay = b.lies;
        turn(b.turned, b.sx * dt, b.sy * dt, b.sz * dt);
    }

    /** It lies down where it is: along the ground, whose way up is (nx, ny, nz). */
    private void rests(Bit b, double nx, double ny, double nz) {
        if (rays.hit((float) b.x, (float) (b.y + 0.05), (float) b.z, 0, -1, 0, 0.2f, hit)) b.y += 0.05 - hit.t + b.high;
        double[] t = b.turned;
        // its length (z) square to the way up
        double over = t[6] * nx + t[7] * ny + t[8] * nz;
        t[6] -= over * nx;
        t[7] -= over * ny;
        t[8] -= over * nz;
        square(t);
        b.lay = 0;
    }

    /** Make three axes square to each other and one long again, the last one keeping its way. */
    private static void square(double[] t) {
        unit(t, 6);
        double over = t[3] * t[6] + t[4] * t[7] + t[5] * t[8];
        for (int k = 0; k < 3; k++) t[3 + k] -= over * t[6 + k];
        unit(t, 3);
        t[0] = t[4] * t[8] - t[5] * t[7];
        t[1] = t[5] * t[6] - t[3] * t[8];
        t[2] = t[3] * t[7] - t[4] * t[6];
    }

    private static void unit(double[] t, int o) {
        double l = Math.sqrt(t[o] * t[o] + t[o + 1] * t[o + 1] + t[o + 2] * t[o + 2]);
        if (l < 1e-9) {
            t[o] = o == 3 ? 0 : 1;
            t[o + 1] = o == 3 ? 1 : 0;
            t[o + 2] = 0;
            return;
        }
        for (int k = 0; k < 3; k++) t[o + k] /= l;
    }

    /** Turn three axes about (x, y, z), whose length is how far, radians. */
    private static void turn(double[] t, double x, double y, double z) {
        double a = Math.sqrt(x * x + y * y + z * z);
        if (a < 1e-9) return;
        x /= a;
        y /= a;
        z /= a;
        double c = Math.cos(a), s = Math.sin(a);
        for (int o = 0; o < 9; o += 3) {
            double px = t[o], py = t[o + 1], pz = t[o + 2], d = (px * x + py * y + pz * z) * (1 - c);
            t[o] = px * c + (y * pz - z * py) * s + x * d;
            t[o + 1] = py * c + (z * px - x * pz) * s + y * d;
            t[o + 2] = pz * c + (x * py - y * px) * s + z * d;
        }
    }
}
