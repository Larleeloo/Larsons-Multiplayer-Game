package com.larsons.game.g3d;

/**
 * Where the picture is taken from: an eye, a yaw and a pitch (the game's
 * convention: yaw 0 looks toward +Z, pitch up is positive), a field of view.
 */
public final class Camera {

    public double x, y, z;
    public double yaw, pitch;
    /** The head tilted over to the right, radians: what is level sinks to the left. */
    public double roll;
    /** Vertical field of view, radians. */
    public double fovY = Math.toRadians(70);
    public double near = 0.05, far = 200;

    private float[] view = M4.identity(), proj = M4.identity(), viewProj = M4.identity();
    /** The six planes of what can be seen (a, b, c, d each), for culling. */
    private final float[] planes = new float[24];

    /** Work out the matrices for a picture {@code aspect} wide per tall. */
    public void update(double aspect) {
        view = M4.view(x, y, z, yaw, pitch);
        if (roll != 0) tilt(view);
        proj = M4.perspective(fovY, aspect, near, far);
        viewProj = M4.mul(proj, view);
        float[] m = viewProj;
        // Gribb-Hartmann: rows of the matrix added and taken away
        for (int i = 0; i < 6; i++) {
            int row = i / 2;
            float s = (i % 2 == 0) ? 1 : -1;
            float a = m[3] + s * m[row], b = m[7] + s * m[4 + row], c = m[11] + s * m[8 + row],
                    d = m[15] + s * m[12 + row];
            float l = (float) Math.sqrt(a * a + b * b + c * c);
            planes[i * 4] = a / l;
            planes[i * 4 + 1] = b / l;
            planes[i * 4 + 2] = c / l;
            planes[i * 4 + 3] = d / l;
        }
    }

    /** The picture turned about the way looked, against the way the head tilts. */
    private void tilt(float[] m) {
        float c = (float) Math.cos(roll), s = (float) Math.sin(roll);
        for (int i = 0; i < 4; i++) {
            float a = m[i * 4], b = m[i * 4 + 1];
            m[i * 4] = c * a - s * b;
            m[i * 4 + 1] = s * a + c * b;
        }
    }

    /** The horizontal field of view in degrees made the vertical one for {@code aspect}. */
    public void horizontalFov(double degrees, double aspect) {
        double h = Math.toRadians(degrees);
        fovY = 2 * Math.atan(Math.tan(h / 2) / Math.max(0.1, aspect));
    }

    public float[] view() {
        return view;
    }

    public float[] projection() {
        return proj;
    }

    public float[] viewProj() {
        return viewProj;
    }

    /** Whether a sphere at (x, y, z) of radius r may be in the picture. */
    public boolean sees(double cx, double cy, double cz, double r) {
        for (int i = 0; i < 6; i++) {
            double d = planes[i * 4] * cx + planes[i * 4 + 1] * cy + planes[i * 4 + 2] * cz + planes[i * 4 + 3];
            if (d < -r) return false;
        }
        return true;
    }

    /**
     * Where the point (x, y, z) lands on a screen {@code w} x {@code h}
     * (top-left origin): {x, y, depth}, or null when it is behind the eye.
     */
    public float[] project(double px, double py, double pz, float w, float h) {
        float[] c = M4.transform(viewProj, px, py, pz);
        if (c[3] <= 1e-4f) return null;
        float nx = c[0] / c[3], ny = c[1] / c[3];
        return new float[]{(nx * 0.5f + 0.5f) * w, (1 - (ny * 0.5f + 0.5f)) * h, c[2] / c[3]};
    }

    /** The direction looked in. */
    public double[] forward() {
        double cp = Math.cos(pitch);
        return new double[]{Math.sin(yaw) * cp, Math.sin(pitch), Math.cos(yaw) * cp};
    }

    /**
     * The way from the eye through the point (px, py) of a screen {@code w} x {@code h} (top-left origin), as
     * {@link #project} puts points on it: unit length.
     */
    public double[] ray(double px, double py, double w, double h) {
        double cp = Math.cos(pitch), sp = Math.sin(pitch), sy = Math.sin(yaw), cy = Math.cos(yaw);
        double fx = sy * cp, fy = sp, fz = cy * cp;
        // the screen's right (level) and up (the right crossed with the way looked)
        double rx = -cy, rz = sy;
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
        double tanY = Math.tan(fovY / 2), tanX = tanY * w / Math.max(1, h);
        double nx = (px / Math.max(1, w) * 2 - 1) * tanX, ny = (1 - py / Math.max(1, h) * 2) * tanY;
        if (roll != 0) {
            double c = Math.cos(roll), s = Math.sin(roll), a = nx;
            nx = c * a + s * ny;
            ny = c * ny - s * a;
        }
        double dx = fx + rx * nx + ux * ny, dy = fy + uy * ny, dz = fz + rz * nx + uz * ny;
        double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return new double[]{dx / l, dy / l, dz / l};
    }
}
