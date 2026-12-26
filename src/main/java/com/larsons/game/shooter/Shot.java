package com.larsons.game.shooter;

/**
 * Where a shot goes and what it meets first: the ground, or a monster where the one who fired saw it. The host asks this
 * to decide, and the player's own computer asks the same at once, to show it.
 */
public final class Shot {

    /** Nothing is hit farther away than this, metres. */
    public static final double FAR = 400;
    /** With the powerup for it ({@link Item#AUTO_AIM}) a shot finds a head this far from where one looks, and no farther away than this. */
    private static final double FINDS = Math.toRadians(11), FINDS_FAR = 70;

    /** How far it went, metres; which of the monsters it met (-1: none) and whether that was the head; else which triangle (-1: none). */
    public double went;
    public int monster, triangle;
    public boolean head;
    /** Where it ended, and which way out of the surface there. */
    public double x, y, z, nx, ny, nz;
    /** Which way to look for the head it found ({@link #finds}). */
    public double yaw, pitch;
    private boolean sure;
    private final double[] line = new double[3];
    private final Trail.Spot spot = new Trail.Spot();

    /** What wants to know of each thing a shot meets, and which way that pellet went. */
    interface Met {
        void at(Shot shot, double[] way);
    }

    /**
     * All of a shot: somebody whose eyes are at (ox, oy, oz) and who looks along (yaw, pitch) fires {@code gun} for the {@code
     * number}th time, raised to the eye by {@code aim}; {@code finds}: with the powerup that finds heads. {@code met} is told where
     * each of its pellets ends, and what one that goes through monsters meets before that.
     */
    void fire(Ground g, Ground.Feel f, Trail[] monsters, double seen, Gun gun, int number, double ox, double oy, double oz, double yaw, double pitch, double aim,
              boolean finds, Met met) {
        aim(g, f, monsters, seen, ox, oy, oz, yaw, pitch, finds);
        for (int i = 0; i < gun.kind.pellets; i++) {
            way(gun, number, i, aim, line);
            long past = 0;
            for (int k = gun.kind.through(); k >= 0; k--) {
                trace(g, f, monsters, seen, ox, oy, oz, line, FAR, 0, past);
                met.at(this, line);
                if (monster < 0) break;
                past |= 1L << monster;
            }
        }
    }

    /** Where they mean to shoot: the way they look, or with {@code finds} at a head that is near to that. */
    void aim(Ground g, Ground.Feel f, Trail[] monsters, double seen, double ox, double oy, double oz, double yaw, double pitch, boolean finds) {
        sure = finds && finds(g, f, monsters, seen, ox, oy, oz, yaw, pitch);
        if (sure) return;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    /** ... and which way a pellet goes from there: a single one that has found a head does not stray. */
    void way(Gun gun, int number, int pellet, double aim, double[] out) {
        if (sure && gun.kind.pellets == 1) Hands.look(yaw, pitch, out);
        else Hands.way(gun, number, pellet, yaw, pitch, aim, out);
    }

    /** From (ox, oy, oz) along {@code way} (unit length), past {@code monsters} as they were at {@code seen} (sixteenths of a tick). */
    public Shot trace(Ground g, Ground.Feel f, Trail[] monsters, double seen, double ox, double oy, double oz, double[] way) {
        return trace(g, f, monsters, seen, ox, oy, oz, way, FAR, 0, 0);
    }

    /**
     * ... no farther than {@code far}, of something {@code thick} metres to each side, and past those monsters without meeting
     * them whose bits are set in {@code through}.
     */
    Shot trace(Ground g, Ground.Feel f, Trail[] monsters, double seen, double ox, double oy, double oz, double[] way, double far, double thick, long through) {
        went = far;
        monster = triangle = -1;
        head = false;
        nx = -way[0];
        ny = -way[1];
        nz = -way[2];
        if (g.rays.hit((float) ox, (float) oy, (float) oz, (float) way[0], (float) way[1], (float) way[2], (float) far, f.ray)) {
            went = f.ray.t;
            triangle = f.ray.triangle;
            double out = f.ray.back ? -1 : 1;
            nx = f.ray.nx * out;
            ny = f.ray.ny * out;
            nz = f.ray.nz * out;
        }
        for (int i = 0; i < monsters.length; i++) {
            if ((through >>> i & 1) != 0 || monsters[i] == null || !monsters[i].at(seen, spot)) continue;
            Monster.Kind k = Monster.kind(spot.is);
            int state = Monster.state(spot.is);
            if (k == null || Monster.gone(state)) continue;
            if (k.shape == null) meet(i, k, thick, ox, oy, oz, way);
            else meet(i, k.shape, state, thick, ox, oy, oz, way);
        }
        x = ox + way[0] * went;
        y = oy + way[1] * went;
        z = oz + way[2] * went;
        return this;
    }

    /**
     * Whether there is a head near enough to where somebody at (ox, oy, oz) looks, with nothing before it; the nearest to that is
     * the one that is meant, and {@link #yaw} and {@link #pitch} lead to the middle of it.
     */
    public boolean finds(Ground g, Ground.Feel f, Trail[] monsters, double seen, double ox, double oy, double oz, double yaw, double pitch) {
        double fx = StrictMath.sin(yaw) * StrictMath.cos(pitch), fy = StrictMath.sin(pitch), fz = StrictMath.cos(yaw) * StrictMath.cos(pitch), best = StrictMath.cos(FINDS);
        boolean found = false;
        for (Trail t : monsters) {
            if (t == null || !t.at(seen, spot)) continue;
            Monster.Kind k = Monster.kind(spot.is);
            int state = Monster.state(spot.is);
            if (k == null || Monster.gone(state) || state == Monster.RISE) continue;
            k.weak(spot, line);
            double x = line[0] - ox, y = line[1] - oy, z = line[2] - oz, l = Math.sqrt(x * x + y * y + z * z);
            if (l > FINDS_FAR || l < 0.3) continue;
            double near = (x * fx + y * fy + z * fz) / l;
            if (near <= best || g.rays.blocked((float) ox, (float) oy, (float) oz, (float) (x / l), (float) (y / l), (float) (z / l), (float) (l - k.weakWide(state)), f.ray)) continue;
            best = near;
            found = true;
            this.yaw = StrictMath.atan2(x, z);
            this.pitch = StrictMath.atan2(y, Math.sqrt(x * x + z * z));
        }
        return found;
    }

    /** A monster: a round post with a ball for a head on top of it, both {@code thick} metres more than they are. */
    private void meet(int i, Monster.Kind k, double thick, double ox, double oy, double oz, double[] way) {
        double x = ox - spot.x, y = oy - spot.y, z = oz - spot.z, wide = k.wide + thick;
        // (far off the line?)
        double mid = y - k.tall / 2, along = -(x * way[0] + mid * way[1] + z * way[2]), r = k.tall / 2 + 0.3 + thick;
        double off = x * x + mid * mid + z * z - along * along;
        if (off > r * r || along < -r || along - r > went) return;
        double top = k.tall - 2 * k.head, t = ball(x, y - k.tall + k.head, z, way, k.head + thick);
        if (t < went) take(t, i, true);
        double a = way[0] * way[0] + way[2] * way[2];
        if (a > 1e-9) {
            double b = x * way[0] + z * way[2], c = x * x + z * z - wide * wide, d = b * b - a * c;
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
            if (t >= 0 && t < went && px * px + pz * pz <= wide * wide) take(t, i, false);
        }
    }

    /** ... or something with a shape of its own, which goes round with it. */
    private void meet(int i, Shape s, int state, double thick, double ox, double oy, double oz, double[] way) {
        double x = ox - spot.x, y = oy - spot.y, z = oz - spot.z, mid = y - s.middle, r = s.reach + thick;
        double along = -(x * way[0] + mid * way[1] + z * way[2]), off = x * x + mid * mid + z * z - along * along;
        if (off > r * r || along < -r || along - r > went) return;
        double cos = StrictMath.cos(spot.yaw), sin = StrictMath.sin(spot.yaw), px = x * cos - z * sin, pz = x * sin + z * cos, wx = way[0] * cos - way[2] * sin, wz = way[0] * sin + way[2] * cos;
        for (int k = 0; k < s.rods.length; k++) {
            if (!s.rods[k].there(state)) continue;
            double t = s.meets(k, px, y, pz, wx, way[1], wz, thick);
            if (t < went) take(t, i, (s.rods[k].open() >>> state & 1) != 0);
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
