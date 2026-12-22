package com.larsons.game.shooter;

/**
 * Where a shot goes and what it meets first: the ground, or a monster where the one who fired saw it. The host asks this
 * to decide, and the player's own computer asks the same at once, to show it.
 */
public final class Shot {

    /** Nothing is hit farther away than this, metres. */
    public static final double FAR = 400;

    /** How far it went, metres; which of the monsters it met (-1: none) and whether that was the head; else which triangle (-1: none). */
    public double went;
    public int monster, triangle;
    public boolean head;
    /** Where it ended, and which way out of the surface there. */
    public double x, y, z, nx, ny, nz;
    private final Trail.Spot spot = new Trail.Spot();

    /** From (ox, oy, oz) along {@code way} (unit length), past {@code monsters} as they were at {@code seen} (sixteenths of a tick). */
    public Shot trace(Ground g, Ground.Feel f, Trail[] monsters, double seen, double ox, double oy, double oz, double[] way) {
        went = FAR;
        monster = triangle = -1;
        head = false;
        nx = -way[0];
        ny = -way[1];
        nz = -way[2];
        if (g.rays.hit((float) ox, (float) oy, (float) oz, (float) way[0], (float) way[1], (float) way[2], (float) FAR, f.ray)) {
            went = f.ray.t;
            triangle = f.ray.triangle;
            nx = f.ray.nx;
            ny = f.ray.ny;
            nz = f.ray.nz;
        }
        for (int i = 0; i < monsters.length; i++) {
            if (monsters[i] == null || !monsters[i].at(seen, spot)) continue;
            Monster.Kind k = Monster.kind(spot.is);
            if (k == null || Monster.state(spot.is) == Monster.DOWN) continue;
            meet(i, k, ox, oy, oz, way);
        }
        x = ox + way[0] * went;
        y = oy + way[1] * went;
        z = oz + way[2] * went;
        return this;
    }

    /** A monster: a round post with a ball for a head on top of it. */
    private void meet(int i, Monster.Kind k, double ox, double oy, double oz, double[] way) {
        double x = ox - spot.x, y = oy - spot.y, z = oz - spot.z;
        // (far off the line?)
        double mid = y - k.tall / 2, along = -(x * way[0] + mid * way[1] + z * way[2]), r = k.tall / 2 + 0.3;
        double off = x * x + mid * mid + z * z - along * along;
        if (off > r * r || along < -r || along - r > went) return;
        double top = k.tall - 2 * k.head, t = ball(x, y - k.tall + k.head, z, way, k.head);
        if (t < went) take(t, i, true);
        double a = way[0] * way[0] + way[2] * way[2];
        if (a > 1e-9) {
            double b = x * way[0] + z * way[2], c = x * x + z * z - k.wide * k.wide, d = b * b - a * c;
            if (d <= 0) return;
            t = (-b - Math.sqrt(d)) / a;
            if (t < 0 && c < 0) t = 0;
            double h = y + way[1] * t;
            if (t >= 0 && t < went && h >= 0 && h <= top) {
                take(t, i, false);
                return;
            }
        }
        // in through the top or the bottom
        if (Math.abs(way[1]) > 1e-9) {
            t = ((way[1] < 0 ? top : 0) - y) / way[1];
            double px = x + way[0] * t, pz = z + way[2] * t;
            if (t >= 0 && t < went && px * px + pz * pz <= k.wide * k.wide) take(t, i, false);
        }
    }

    private void take(double t, int i, boolean head) {
        went = t;
        monster = i;
        triangle = -1;
        this.head = head;
    }

    private static double ball(double x, double y, double z, double[] way, double r) {
        double b = x * way[0] + y * way[1] + z * way[2], c = x * x + y * y + z * z - r * r, d = b * b - c;
        if (d <= 0) return Double.MAX_VALUE;
        double t = -b - Math.sqrt(d);
        return t >= 0 ? t : c < 0 ? 0 : Double.MAX_VALUE;
    }
}
