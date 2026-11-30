package com.larsons.game.g3d;

/**
 * 4x4 matrices and quaternions as plain {@code float} arrays, column-major as
 * OpenGL reads them ({@code m[col * 4 + row]}), written into the caller's
 * arrays at an offset - so posing a skeleton of 145 bones for 16 players
 * every frame makes no garbage.
 *
 * <p>Quaternions are {@code (x, y, z, w)}, as glTF stores them.
 */
public final class M4 {

    private M4() {}

    public static float[] identity() {
        float[] m = new float[16];
        identity(m, 0);
        return m;
    }

    public static void identity(float[] m, int o) {
        for (int i = 0; i < 16; i++) m[o + i] = 0;
        m[o] = m[o + 5] = m[o + 10] = m[o + 15] = 1;
    }

    /** {@code out = a * b} (may not alias {@code a} or {@code b}). */
    public static void mul(float[] a, int ao, float[] b, int bo, float[] out, int oo) {
        for (int c = 0; c < 4; c++) {
            float b0 = b[bo + c * 4], b1 = b[bo + c * 4 + 1], b2 = b[bo + c * 4 + 2], b3 = b[bo + c * 4 + 3];
            out[oo + c * 4] = a[ao] * b0 + a[ao + 4] * b1 + a[ao + 8] * b2 + a[ao + 12] * b3;
            out[oo + c * 4 + 1] = a[ao + 1] * b0 + a[ao + 5] * b1 + a[ao + 9] * b2 + a[ao + 13] * b3;
            out[oo + c * 4 + 2] = a[ao + 2] * b0 + a[ao + 6] * b1 + a[ao + 10] * b2 + a[ao + 14] * b3;
            out[oo + c * 4 + 3] = a[ao + 3] * b0 + a[ao + 7] * b1 + a[ao + 11] * b2 + a[ao + 15] * b3;
        }
    }

    public static float[] mul(float[] a, float[] b) {
        float[] out = new float[16];
        mul(a, 0, b, 0, out, 0);
        return out;
    }

    /**
     * The matrix of translation {@code t}, rotation {@code q} and scale
     * {@code s} (each read at its offset): T * R * S, as glTF composes a node.
     */
    public static void fromTRS(float[] t, int to, float[] q, int qo, float[] s, int so, float[] m, int o) {
        float x = q[qo], y = q[qo + 1], z = q[qo + 2], w = q[qo + 3];
        float xx = x * x, yy = y * y, zz = z * z, xy = x * y, xz = x * z, yz = y * z, wx = w * x, wy = w * y,
                wz = w * z;
        float sx = s[so], sy = s[so + 1], sz = s[so + 2];
        m[o] = (1 - 2 * (yy + zz)) * sx;
        m[o + 1] = 2 * (xy + wz) * sx;
        m[o + 2] = 2 * (xz - wy) * sx;
        m[o + 3] = 0;
        m[o + 4] = 2 * (xy - wz) * sy;
        m[o + 5] = (1 - 2 * (xx + zz)) * sy;
        m[o + 6] = 2 * (yz + wx) * sy;
        m[o + 7] = 0;
        m[o + 8] = 2 * (xz + wy) * sz;
        m[o + 9] = 2 * (yz - wx) * sz;
        m[o + 10] = (1 - 2 * (xx + yy)) * sz;
        m[o + 11] = 0;
        m[o + 12] = t[to];
        m[o + 13] = t[to + 1];
        m[o + 14] = t[to + 2];
        m[o + 15] = 1;
    }

    /** A node's matrix from its TRS (each a separate array). */
    public static float[] fromTRS(float[] t, float[] q, float[] s) {
        float[] m = new float[16];
        fromTRS(t, 0, q, 0, s, 0, m, 0);
        return m;
    }

    /** Split an affine matrix into translation, rotation (a quaternion) and scale. */
    public static void decompose(float[] m, float[] t, float[] q, float[] s) {
        t[0] = m[12];
        t[1] = m[13];
        t[2] = m[14];
        float sx = (float) Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
        float sy = (float) Math.sqrt(m[4] * m[4] + m[5] * m[5] + m[6] * m[6]);
        float sz = (float) Math.sqrt(m[8] * m[8] + m[9] * m[9] + m[10] * m[10]);
        if (det3(m) < 0) sx = -sx;
        s[0] = sx;
        s[1] = sy;
        s[2] = sz;
        float r00 = m[0] / sx, r10 = m[1] / sx, r20 = m[2] / sx;
        float r01 = m[4] / sy, r11 = m[5] / sy, r21 = m[6] / sy;
        float r02 = m[8] / sz, r12 = m[9] / sz, r22 = m[10] / sz;
        float trace = r00 + r11 + r22;
        if (trace > 0) {
            float k = 0.5f / (float) Math.sqrt(trace + 1);
            q[3] = 0.25f / k;
            q[0] = (r21 - r12) * k;
            q[1] = (r02 - r20) * k;
            q[2] = (r10 - r01) * k;
        } else if (r00 > r11 && r00 > r22) {
            float k = 2 * (float) Math.sqrt(1 + r00 - r11 - r22);
            q[3] = (r21 - r12) / k;
            q[0] = 0.25f * k;
            q[1] = (r01 + r10) / k;
            q[2] = (r02 + r20) / k;
        } else if (r11 > r22) {
            float k = 2 * (float) Math.sqrt(1 + r11 - r00 - r22);
            q[3] = (r02 - r20) / k;
            q[0] = (r01 + r10) / k;
            q[1] = 0.25f * k;
            q[2] = (r12 + r21) / k;
        } else {
            float k = 2 * (float) Math.sqrt(1 + r22 - r00 - r11);
            q[3] = (r10 - r01) / k;
            q[0] = (r02 + r20) / k;
            q[1] = (r12 + r21) / k;
            q[2] = 0.25f * k;
        }
        normalizeQ(q, 0);
    }

    private static float det3(float[] m) {
        return m[0] * (m[5] * m[10] - m[9] * m[6]) - m[4] * (m[1] * m[10] - m[9] * m[2])
                + m[8] * (m[1] * m[6] - m[5] * m[2]);
    }

    /** The inverse of a general 4x4 matrix (identity if it has none). */
    public static float[] invert(float[] m) {
        float[] inv = new float[16];
        inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14]
                + m[13] * m[6] * m[11] - m[13] * m[7] * m[10];
        inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14]
                - m[12] * m[6] * m[11] + m[12] * m[7] * m[10];
        inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13]
                + m[12] * m[5] * m[11] - m[12] * m[7] * m[9];
        inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13]
                - m[12] * m[5] * m[10] + m[12] * m[6] * m[9];
        inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14]
                - m[13] * m[2] * m[11] + m[13] * m[3] * m[10];
        inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14]
                + m[12] * m[2] * m[11] - m[12] * m[3] * m[10];
        inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13]
                - m[12] * m[1] * m[11] + m[12] * m[3] * m[9];
        inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13]
                + m[12] * m[1] * m[10] - m[12] * m[2] * m[9];
        inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14]
                + m[13] * m[2] * m[7] - m[13] * m[3] * m[6];
        inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14]
                - m[12] * m[2] * m[7] + m[12] * m[3] * m[6];
        inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13]
                + m[12] * m[1] * m[7] - m[12] * m[3] * m[5];
        inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13]
                - m[12] * m[1] * m[6] + m[12] * m[2] * m[5];
        inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10]
                - m[9] * m[2] * m[7] + m[9] * m[3] * m[6];
        inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10]
                + m[8] * m[2] * m[7] - m[8] * m[3] * m[6];
        inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9]
                - m[8] * m[1] * m[7] + m[8] * m[3] * m[5];
        inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9]
                + m[8] * m[1] * m[6] - m[8] * m[2] * m[5];
        float det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12];
        if (Math.abs(det) < 1e-20) return identity();
        float k = 1 / det;
        for (int i = 0; i < 16; i++) inv[i] *= k;
        return inv;
    }

    /** A perspective projection, {@code fovY} radians, OpenGL's -1..1 depth. */
    public static float[] perspective(double fovY, double aspect, double near, double far) {
        float f = (float) (1 / Math.tan(fovY / 2));
        float[] m = new float[16];
        m[0] = (float) (f / aspect);
        m[5] = f;
        m[10] = (float) ((far + near) / (near - far));
        m[11] = -1;
        m[14] = (float) (2 * far * near / (near - far));
        return m;
    }

    /**
     * The view from {@code eye} looking along yaw (0: toward +Z, turning
     * left as it grows) and pitch (+: up) - the game's own convention.
     */
    public static float[] view(double ex, double ey, double ez, double yaw, double pitch) {
        double cp = Math.cos(pitch);
        double fx = Math.sin(yaw) * cp, fy = Math.sin(pitch), fz = Math.cos(yaw) * cp;
        return lookAt(ex, ey, ez, ex + fx, ey + fy, ez + fz, 0, 1, 0);
    }

    public static float[] lookAt(double ex, double ey, double ez, double cx, double cy, double cz,
                                 double ux, double uy, double uz) {
        double fx = cx - ex, fy = cy - ey, fz = cz - ez;
        double fl = Math.sqrt(fx * fx + fy * fy + fz * fz);
        fx /= fl;
        fy /= fl;
        fz /= fl;
        // s = f x up
        double sx = fy * uz - fz * uy, sy = fz * ux - fx * uz, sz = fx * uy - fy * ux;
        double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 1e-9) {
            sx = 1;
            sy = sz = 0;
        } else {
            sx /= sl;
            sy /= sl;
            sz /= sl;
        }
        // u = s x f
        double vx = sy * fz - sz * fy, vy = sz * fx - sx * fz, vz = sx * fy - sy * fx;
        float[] m = new float[16];
        m[0] = (float) sx;
        m[4] = (float) sy;
        m[8] = (float) sz;
        m[1] = (float) vx;
        m[5] = (float) vy;
        m[9] = (float) vz;
        m[2] = (float) -fx;
        m[6] = (float) -fy;
        m[10] = (float) -fz;
        m[12] = (float) -(sx * ex + sy * ey + sz * ez);
        m[13] = (float) -(vx * ex + vy * ey + vz * ez);
        m[14] = (float) (fx * ex + fy * ey + fz * ez);
        m[15] = 1;
        return m;
    }

    /** A model placed at (x, y, z), turned {@code yaw} about Y, scaled {@code s}. */
    public static void placement(double x, double y, double z, double yaw, double s, float[] m, int o) {
        float c = (float) (Math.cos(yaw) * s), sn = (float) (Math.sin(yaw) * s);
        identity(m, o);
        m[o] = c;
        m[o + 2] = -sn;
        m[o + 8] = sn;
        m[o + 10] = c;
        m[o + 5] = (float) s;
        m[o + 12] = (float) x;
        m[o + 13] = (float) y;
        m[o + 14] = (float) z;
    }

    /** Transform the point (x, y, z) by {@code m}: {x, y, z, w}. */
    public static float[] transform(float[] m, double x, double y, double z) {
        return new float[]{
                (float) (m[0] * x + m[4] * y + m[8] * z + m[12]),
                (float) (m[1] * x + m[5] * y + m[9] * z + m[13]),
                (float) (m[2] * x + m[6] * y + m[10] * z + m[14]),
                (float) (m[3] * x + m[7] * y + m[11] * z + m[15])};
    }

    // ------------------------------------------------------------------ quaternions

    public static void normalizeQ(float[] q, int o) {
        float l = (float) Math.sqrt(q[o] * q[o] + q[o + 1] * q[o + 1] + q[o + 2] * q[o + 2] + q[o + 3] * q[o + 3]);
        if (l < 1e-12f) {
            q[o] = q[o + 1] = q[o + 2] = 0;
            q[o + 3] = 1;
            return;
        }
        float k = 1 / l;
        q[o] *= k;
        q[o + 1] *= k;
        q[o + 2] *= k;
        q[o + 3] *= k;
    }

    /**
     * {@code a} toward {@code b} by {@code t}, the short way round, written to
     * {@code out} (may alias {@code a}): a normalised lerp, which for the
     * small steps between animation keys is a slerp to the eye.
     */
    public static void nlerp(float[] a, int ao, float[] b, int bo, float t, float[] out, int oo) {
        float dot = a[ao] * b[bo] + a[ao + 1] * b[bo + 1] + a[ao + 2] * b[bo + 2] + a[ao + 3] * b[bo + 3];
        float tb = dot < 0 ? -t : t, ta = 1 - t;
        out[oo] = a[ao] * ta + b[bo] * tb;
        out[oo + 1] = a[ao + 1] * ta + b[bo + 1] * tb;
        out[oo + 2] = a[ao + 2] * ta + b[bo + 2] * tb;
        out[oo + 3] = a[ao + 3] * ta + b[bo + 3] * tb;
        normalizeQ(out, oo);
    }

    /** {@code a} toward {@code b} by {@code t}: a true slerp, for blends far apart. */
    public static void slerp(float[] a, int ao, float[] b, int bo, float t, float[] out, int oo) {
        double ax = a[ao], ay = a[ao + 1], az = a[ao + 2], aw = a[ao + 3];
        double bx = b[bo], by = b[bo + 1], bz = b[bo + 2], bw = b[bo + 3];
        double dot = ax * bx + ay * by + az * bz + aw * bw;
        if (dot < 0) {
            dot = -dot;
            bx = -bx;
            by = -by;
            bz = -bz;
            bw = -bw;
        }
        double ka, kb;
        if (dot > 0.9995) {
            ka = 1 - t;
            kb = t;
        } else {
            double th = Math.acos(dot), s = Math.sin(th);
            ka = Math.sin((1 - t) * th) / s;
            kb = Math.sin(t * th) / s;
        }
        out[oo] = (float) (ax * ka + bx * kb);
        out[oo + 1] = (float) (ay * ka + by * kb);
        out[oo + 2] = (float) (az * ka + bz * kb);
        out[oo + 3] = (float) (aw * ka + bw * kb);
        normalizeQ(out, oo);
    }

    /** {@code out = a * b} as quaternions (b applied first). */
    public static void mulQ(float[] a, int ao, float[] b, int bo, float[] out, int oo) {
        float ax = a[ao], ay = a[ao + 1], az = a[ao + 2], aw = a[ao + 3];
        float bx = b[bo], by = b[bo + 1], bz = b[bo + 2], bw = b[bo + 3];
        out[oo] = aw * bx + ax * bw + ay * bz - az * by;
        out[oo + 1] = aw * by - ax * bz + ay * bw + az * bx;
        out[oo + 2] = aw * bz + ax * by - ay * bx + az * bw;
        out[oo + 3] = aw * bw - ax * bx - ay * by - az * bz;
    }

    /** The rotation of {@code radians} about the axis (x, y, z) (a unit vector). */
    public static void axisAngle(double x, double y, double z, double radians, float[] q, int o) {
        double s = Math.sin(radians / 2);
        q[o] = (float) (x * s);
        q[o + 1] = (float) (y * s);
        q[o + 2] = (float) (z * s);
        q[o + 3] = (float) Math.cos(radians / 2);
    }
}
