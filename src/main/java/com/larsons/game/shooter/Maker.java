package com.larsons.game.shooter;

import java.util.Arrays;

/**
 * Puts simple shapes together out of triangles: blocks, ramps, stairs. What it makes is the same to the last bit
 * wherever it runs, so a room made of it need not be sent to anybody ({@link Layout}).
 */
final class Maker {

    private float[] places = new float[1024], ways = new float[1024];
    private int[] triangles = new int[1024];
    private int corners, count;
    // how what is being made is turned and where it goes: across, up, ahead, each three numbers, then the place
    private final double[] turn = {1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0};

    /** From now on, what is made goes to (x, y, z), turned by {@code yaw} and then leaning by {@code lean} and {@code tilt} (radians). */
    Maker at(double x, double y, double z, double yaw, double lean, double tilt) {
        double cy = StrictMath.cos(yaw), sy = StrictMath.sin(yaw), cl = StrictMath.cos(lean), sl = StrictMath.sin(lean),
                ct = StrictMath.cos(tilt), st = StrictMath.sin(tilt);
        // tilt about z first, then lean about x, then yaw about y
        double[][] m = {
                {cy * ct + sy * sl * st, -cy * st + sy * sl * ct, sy * cl},
                {cl * st, cl * ct, -sl},
                {-sy * ct + cy * sl * st, sy * st + cy * sl * ct, cy * cl}};
        for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) turn[i * 3 + k] = m[i][k];
        turn[9] = x;
        turn[10] = y;
        turn[11] = z;
        return this;
    }

    /** ... as three rows of four numbers say. */
    Maker at(double[] rows) {
        for (int i = 0; i < 3; i++) {
            System.arraycopy(rows, i * 4, turn, i * 3, 3);
            turn[9 + i] = rows[i * 4 + 3];
        }
        return this;
    }

    /** ... only turned. */
    Maker at(double x, double y, double z, double yaw) {
        return at(x, y, z, yaw, 0, 0);
    }

    /** ... and as it is given. */
    Maker home() {
        return at(0, 0, 0, 0, 0, 0);
    }

    int corner(double x, double y, double z, double nx, double ny, double nz) {
        if (corners * 3 + 3 > places.length) {
            places = Arrays.copyOf(places, places.length * 2);
            ways = Arrays.copyOf(ways, ways.length * 2);
        }
        double[] m = turn;
        for (int i = 0; i < 3; i++) {
            places[corners * 3 + i] = (float) (m[i * 3] * x + m[i * 3 + 1] * y + m[i * 3 + 2] * z + m[9 + i]);
            ways[corners * 3 + i] = (float) (m[i * 3] * nx + m[i * 3 + 1] * ny + m[i * 3 + 2] * nz);
        }
        return corners++;
    }

    void triangle(int a, int b, int c) {
        if (count + 3 > triangles.length) triangles = Arrays.copyOf(triangles, triangles.length * 2);
        triangles[count++] = a;
        triangles[count++] = b;
        triangles[count++] = c;
    }

    /** A flat piece with these corners, seen from where they go round against the clock: x y z each (two in one place count once). */
    void flat(double... p) {
        int n = 0;
        for (int i = 0; i < p.length; i += 3) {
            int before = n == 0 ? p.length - 3 : n * 3 - 3;
            if (p[i] == p[before] && p[i + 1] == p[before + 1] && p[i + 2] == p[before + 2]) continue;
            for (int k = 0; k < 3; k++) p[n * 3 + k] = p[i + k];
            n++;
        }
        if (n < 3) return;
        double ux = p[3] - p[0], uy = p[4] - p[1], uz = p[5] - p[2], vx = p[6] - p[0], vy = p[7] - p[1], vz = p[8] - p[2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx, l = Math.sqrt(nx * nx + ny * ny + nz * nz);
        int first = corners;
        for (int i = 0; i < n; i++) corner(p[i * 3], p[i * 3 + 1], p[i * 3 + 2], nx / l, ny / l, nz / l);
        for (int i = 2; i < n; i++) triangle(first, first + i - 1, first + i);
    }

    /** A block between two corners; {@code sunk}: nothing is seen of its underside, so it has none. */
    void block(double x0, double y0, double z0, double x1, double y1, double z1, boolean sunk) {
        flat(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        if (!sunk) flat(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        flat(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        flat(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        flat(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        flat(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
    }

    /** A ramp as wide as x0 to x1 that rises along z, from (z0, y0) to (z1, y1), standing on {@code foot}. */
    void ramp(double x0, double x1, double z0, double y0, double z1, double y1, double foot) {
        flat(x0, y0, z0, x0, y1, z1, x1, y1, z1, x1, y0, z0);
        flat(x0, foot, z1, x1, foot, z1, x1, y1, z1, x0, y1, z1);
        if (y0 > foot) flat(x1, foot, z0, x0, foot, z0, x0, y0, z0, x1, y0, z0);
        flat(x1, foot, z1, x1, foot, z0, x1, y0, z0, x1, y1, z1);
        flat(x0, foot, z0, x0, foot, z1, x0, y1, z1, x0, y0, z0);
    }

    /** Stairs as wide as x0 to x1 going up along z from (z, y): {@code steps} of them, each so deep and so high, standing on {@code foot}. */
    void stairs(double x0, double x1, double z, double y, int steps, double deep, double high, double foot) {
        for (int i = 0; i < steps; i++) {
            double a = z + i * deep, b = a + deep, low = y + i * high, top = low + high;
            flat(x1, low, a, x0, low, a, x0, top, a, x1, top, a);
            flat(x0, top, a, x0, top, b, x1, top, b, x1, top, a);
            flat(x1, foot, b, x1, foot, a, x1, top, a, x1, top, b);
            flat(x0, foot, a, x0, foot, b, x0, top, b, x0, top, a);
        }
        if (y > foot) flat(x1, foot, z, x0, foot, z, x0, y, z, x1, y, z);
        double b = z + steps * deep, top = y + steps * high;
        flat(x0, foot, b, x1, foot, b, x1, top, b, x0, top, b);
    }

    boolean empty() {
        return count == 0;
    }

    /** All of it, as one part of a room. */
    Ground.Part part(String name, Ground.Kind kind) {
        return new Ground.Part(name, kind, Arrays.copyOf(places, corners * 3), Arrays.copyOf(ways, corners * 3), Arrays.copyOf(triangles, count));
    }
}
