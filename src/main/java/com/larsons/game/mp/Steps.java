package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Rays;

/**
 * Feet that stay where they were put while the body goes on over them, are lifted, and are put down again ahead of it: for whatever goes without recordings -
 * a crawler's hands, a hound's paws, six legs of bone, the two of a machine. All of it in the room, so that nothing slides over the ground however the body
 * goes and turns.
 */
final class Steps {

    static final class Foot {
        /** Where it belongs under the body: so far to its left, so far ahead, metres. */
        double left, ahead;
        /** When in a round it is put down, 0 to 1. */
        double begins;
        /** Where it is in the room, and which way the ground faces there. */
        double x, y, z;
        final double[] way = {0, 1, 0};
        /** How far it is on its way through the air, 0 to 1; less than 0: it stands. */
        double up = -1;
        /** Whether it has come down since the last frame. */
        boolean put;
        private double fromX, fromY, fromZ, toX, toY, toZ;
        private final double[] toWay = {0, 1, 0};
        private boolean stays;

        Foot(double left, double ahead, double begins) {
            this.left = left;
            this.ahead = ahead;
            this.begins = begins;
        }
    }

    final Foot[] feet;
    private final Rays rays;
    private final Bvh.Hit hit = new Bvh.Hit();
    /** How far up and down it looks for the ground, metres. */
    double looks = 0.7;
    /** How far a foot may be from where it belongs before it is put right though the body stands still, metres. */
    double slack = 0.10;
    /** How many rounds a second it steps on the spot. */
    double shuffles = 1.5;
    /** Where in a round it is. */
    double round;
    /** Whether one of them came down in this frame. */
    boolean put;
    private boolean placed;

    Steps(Rays rays, Foot... feet) {
        this.rays = rays;
        this.feet = feet;
    }

    /** It comes, or was somewhere where its feet were not on the ground: they stand where they belong. */
    void anew() {
        placed = false;
    }

    /**
     * {@code dt} seconds on. The body is at (x, y, z), faces {@code yaw}, goes ({@code vx}, {@code vz}) metres a second and turns by {@code turning} radians a second.
     * {@code stride}: how far it gets in a round, metres; {@code stands}: how much of a round each foot stands, 0 to 1; {@code high}: how high it is lifted, metres.
     */
    void update(double dt, double x, double y, double z, double yaw, double vx, double vz, double turning, double stride, double stands, double high) {
        put = false;
        double v = Math.hypot(vx, vz), rate = Math.min(6, v / stride);
        double c = Math.cos(yaw), s = Math.sin(yaw);
        // (it is somewhere else all at once, as after a gap in what came over the network: its feet are not to go there one by one)
        for (Foot f : feet) placed &= far(f, x, z, c, s) < stride + 1;
        if (!placed) {
            for (Foot f : feet) {
                f.up = -1;
                f.x = x + f.left * c + f.ahead * s;
                f.z = z + f.ahead * c - f.left * s;
                f.y = ground(f.x, y, f.z, f.way);
            }
            placed = true;
        }
        boolean still = v < 0.25;
        if (still) {
            // (on the spot: only while one of them is not where it belongs)
            boolean off = false;
            for (Foot f : feet) off |= f.up >= 0 || far(f, x, z, c, s) > slack;
            rate = off ? shuffles : 0;
        }
        double before = round;
        round += rate * dt;
        for (Foot f : feet) {
            f.put = false;
            double at = round - f.begins, u = at - Math.floor(at);
            boolean again = Math.floor(at) != Math.floor(before - f.begins);
            if (u < stands && !(again && f.up < 0)) {
                if (f.up >= 0) lands(f);
                continue;
            }
            if (rate <= 0) continue;
            if (f.up < 0) {
                f.fromX = f.x;
                f.fromY = f.y;
                f.fromZ = f.z;
                f.stays = still && far(f, x, z, c, s) < slack * 0.5;
            }
            if (f.stays) {
                f.up = -1;
                continue;
            }
            f.up = u < stands ? 1 : (u - stands) / (1 - stands);
            // where the body will be when it comes down, and so far ahead that the body is over it in the middle of its stand
            double rest = u < stands ? 0 : (1 - u) / rate, half = still ? 0 : stands / rate / 2, then = yaw + turning * Math.min(0.4, rest + half * 0.6), ct = Math.cos(then), st = Math.sin(then);
            f.toX = x + vx * (still ? 0 : rest + half) + f.left * ct + f.ahead * st;
            f.toZ = z + vz * (still ? 0 : rest + half) + f.ahead * ct - f.left * st;
            f.toY = ground(f.toX, y, f.toZ, f.toWay);
            if (u < stands) {
                lands(f);
                continue;
            }
            double t = f.up * f.up * (3 - 2 * f.up), lift = Math.sin(Math.PI * Math.pow(f.up, 0.8));
            f.x = f.fromX + (f.toX - f.fromX) * t;
            f.z = f.fromZ + (f.toZ - f.fromZ) * t;
            f.y = f.fromY + (f.toY - f.fromY) * t + (high + 0.5 * Math.abs(f.toY - f.fromY)) * lift;
            for (int k = 0; k < 3; k++) f.way[k] += (f.toWay[k] - f.way[k]) * 0.3;
        }
    }

    private void lands(Foot f) {
        f.up = -1;
        f.put = put = true;
        f.x = f.toX;
        f.y = f.toY;
        f.z = f.toZ;
        System.arraycopy(f.toWay, 0, f.way, 0, 3);
    }

    private static double far(Foot f, double x, double z, double c, double s) {
        return Math.hypot(x + f.left * c + f.ahead * s - f.x, z + f.ahead * c - f.left * s - f.z);
    }

    /** How high the ground is there, near {@code y}, and which way it faces; {@code y} where there is none. */
    private double ground(double x, double y, double z, double[] way) {
        way[0] = way[2] = 0;
        way[1] = 1;
        if (!rays.hit((float) x, (float) (y + looks), (float) z, 0, -1, 0, (float) (2 * looks), hit) || hit.ny < 0.3) return y;
        way[0] = hit.nx;
        way[1] = hit.ny;
        way[2] = hit.nz;
        return y + looks - hit.t;
    }
}
