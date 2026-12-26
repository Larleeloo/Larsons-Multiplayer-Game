package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Rays;

import java.util.Arrays;
import java.util.Random;

/**
 * A body whose joints let go: every bone of it is a stiff piece that falls for itself, tumbles, bounces and comes to lie as it happens to. Pieces can be tied to each other, so that they
 * come no farther apart than what they still have on allows; tied close they are the joints of a body that has more legs than {@link Fall} knows of.
 *
 * <p>First the pieces ({@link #piece}, those of the trunk before those of the limbs), then what ties them ({@link #tie}), then {@link #thrown}.
 */
final class Pieces extends Down {

    private static final double STEP = 1 / 120.0, GRAVITY = 13.0;

    private final Limbs limbs;
    private final Rays rays;
    private final float[] stands;
    /** Of each piece: its bone, which of the points are its own (up to the next one's), how that bone was turned and where its joint was, how heavy it is, how high the ground under it is. */
    private int[] bone = new int[24], from = new int[25];
    private double[][] turned = new double[24][], joint = new double[24][];
    private double[] heavy = new double[24], floor = new double[24];
    private int n, points, rods, ties;
    /** The points: where they are in the room, where they were a step ago, where they were at the beginning in the body's own space, how thick it is there (less than 0: nothing touches there). */
    private double[] at = new double[360], was = new double[360], first = new double[360], thick = new double[120];
    private int[] rod = new int[600], tie = new int[96];
    private double[] long_ = new double[300], most = new double[48];
    private final Bvh.Hit hit = new Bvh.Hit();
    private double left, hard;

    /** Of the body whose bones {@code limbs} has just posed and which stands at {@code stands} in the room. */
    Pieces(Limbs limbs, float[] stands, Rays rays) {
        this.limbs = limbs;
        this.rays = rays;
        this.stands = stands.clone();
    }

    /**
     * One more: the bone it is, how heavy, how thick at its points; and those, three or more that do not lie in a line, from its joint, along the bone's own axes (metres). Which one it is.
     */
    int piece(int bone, double heavy, double thick, double[]... own) {
        if (n == this.bone.length) {
            int more = n * 2;
            this.bone = Arrays.copyOf(this.bone, more);
            from = Arrays.copyOf(from, more + 1);
            turned = Arrays.copyOf(turned, more);
            joint = Arrays.copyOf(joint, more);
            this.heavy = Arrays.copyOf(this.heavy, more);
            floor = Arrays.copyOf(floor, more);
        }
        double[] turn = limbs.turn(bone, new double[4]), o = limbs.at(bone, new double[3]), p = new double[3];
        this.bone[n] = bone;
        turned[n] = turn;
        joint[n] = o;
        this.heavy[n] = heavy;
        for (double[] q : own) {
            Limbs.rotate(turn, q[0], q[1], q[2], p);
            point(o[0] + p[0], o[1] + p[1], o[2] + p[2], q.length > 3 ? q[3] : thick);
        }
        for (int i = from[n]; i < points; i++) {
            for (int j = i + 1; j < points; j++) {
                if (rods * 2 + 2 > rod.length) {
                    rod = Arrays.copyOf(rod, rod.length * 2);
                    long_ = Arrays.copyOf(long_, long_.length * 2);
                }
                rod[rods * 2] = i;
                rod[rods * 2 + 1] = j;
                long_[rods++] = apart(first, i, j);
            }
        }
        from[n + 1] = points;
        return n++;
    }

    private void point(double x, double y, double z, double thick) {
        if (points * 3 + 3 > at.length) {
            at = Arrays.copyOf(at, at.length * 2);
            was = Arrays.copyOf(was, was.length * 2);
            first = Arrays.copyOf(first, first.length * 2);
            this.thick = Arrays.copyOf(this.thick, this.thick.length * 2);
        }
        int o = points * 3;
        first[o] = x;
        first[o + 1] = y;
        first[o + 2] = z;
        this.thick[points++] = thick;
        double[] in = new double[3];
        Rags.room(stands, x, y, z, in);
        System.arraycopy(in, 0, at, o, 3);
    }

    /** A bone that ends where the next one begins, so wide to its side. */
    int limb(int bone, int next, double heavy, double thick, double wide) {
        double[] turn = limbs.turn(bone, new double[4]), a = limbs.at(bone, new double[3]), b = limbs.at(next, new double[3]), q = new double[3];
        Limbs.rotate(new double[]{-turn[0], -turn[1], -turn[2], turn[3]}, b[0] - a[0], b[1] - a[1], b[2] - a[2], q);
        // (square to it, whichever way it runs along its own axes)
        double[] s = Math.abs(q[0]) < Math.abs(q[2]) ? new double[]{wide, 0, 0} : new double[]{0, 0, wide};
        return piece(bone, heavy, thick, new double[3], q, new double[]{q[0] / 2 + s[0], q[1] / 2 + s[1], q[2] / 2 + s[2]});
    }

    /** The {@code i}th point of piece {@code a} and the {@code j}th of piece {@code b} come no farther apart than {@code most}, or than they are. */
    void tie(int a, int i, int b, int j, double most) {
        if (ties == this.most.length) {
            this.most = Arrays.copyOf(this.most, ties * 2);
            tie = Arrays.copyOf(tie, ties * 8);
        }
        int p = from[a] + i, q = from[b] + j, o = ties * 4;
        tie[o] = p;
        tie[o + 1] = q;
        tie[o + 2] = a;
        tie[o + 3] = b;
        this.most[ties++] = Math.max(most, apart(first, p, q));
    }

    /**
     * And down they go: the body was going (vx, vy, vz), and is struck at {@code where} (null: nowhere) with (hx, hy, hz) metres a second; {@code apart}: how much each of them goes its
     * own way and turns over.
     */
    void thrown(double vx, double vy, double vz, double[] where, double hx, double hy, double hz, double apart, Random r) {
        for (int k = 0; k < n; k++) {
            double ox = (r.nextDouble() - 0.5) * apart, oy = r.nextDouble() * 0.5 * apart, oz = (r.nextDouble() - 0.5) * apart;
            for (int i = from[k]; i < from[k + 1]; i++) {
                int o = i * 3;
                double near = where == null ? 0 : Math.exp(-(sq(at[o] - where[0]) + sq(at[o + 1] - where[1]) + sq(at[o + 2] - where[2])) / (2 * 0.24 * 0.24)), w = 0.18 + near;
                was[o] = at[o] - (vx + hx * w + ox + (r.nextDouble() - 0.5) * 0.8 * apart) * STEP;
                was[o + 1] = at[o + 1] - (vy + hy * w + oy + (r.nextDouble() - 0.5) * 0.8 * apart) * STEP;
                was[o + 2] = at[o + 2] - (vz + hz * w + oz + (r.nextDouble() - 0.5) * 0.8 * apart) * STEP;
            }
        }
    }

    /** Piece {@code k} is flung away besides: so fast in the room, metres a second, and turning over about its middle, radians a second. */
    void flung(int k, double vx, double vy, double vz, double wx, double wy, double wz) {
        double x = 0, y = 0, z = 0;
        int m = from[k + 1] - from[k];
        for (int i = from[k]; i < from[k + 1]; i++) {
            x += at[i * 3] / m;
            y += at[i * 3 + 1] / m;
            z += at[i * 3 + 2] / m;
        }
        for (int i = from[k]; i < from[k + 1]; i++) {
            int o = i * 3;
            double[] turns = Limbs.cross(wx, wy, wz, at[o] - x, at[o + 1] - y, at[o + 2] - z);
            was[o] -= (vx + turns[0]) * STEP;
            was[o + 1] -= (vy + turns[1]) * STEP;
            was[o + 2] -= (vz + turns[2]) * STEP;
        }
    }

    @Override
    void update(double dt) {
        age += dt;
        hard = 0;
        for (int k = 0; k < n; k++) {
            double x = 0, y = 0, z = 0;
            int m = from[k + 1] - from[k];
            for (int i = from[k]; i < from[k + 1]; i++) {
                x += at[i * 3] / m;
                y += at[i * 3 + 1] / m;
                z += at[i * 3 + 2] / m;
            }
            floor[k] = rays.hit((float) x, (float) (y + 0.35), (float) z, 0, -1, 0, 4f, hit) && hit.ny > 0.3 ? y + 0.35 - hit.t : -1e9;
        }
        left = Math.min(0.1, left + dt);
        for (; left >= STEP; left -= STEP) step();
    }

    private void step() {
        double fastest = 14 * STEP;
        for (int k = 0; k < n; k++) {
            double ax = 0, ay = 0, az = 0;
            for (int i = from[k]; i < from[k + 1]; i++) {
                int o = i * 3;
                double vx = (at[o] - was[o]) * 0.996, vy = (at[o + 1] - was[o + 1]) * 0.996 - GRAVITY * STEP * STEP, vz = (at[o + 2] - was[o + 2]) * 0.996, l = Math.sqrt(vx * vx + vy * vy + vz * vz);
                double w = l > fastest ? fastest / l : 1;
                for (int c = 0; c < 3; c++) was[o + c] = at[o + c];
                at[o] += vx * w;
                at[o + 1] += vy * w;
                at[o + 2] += vz * w;
                ax += vx * w;
                ay += vy * w;
                az += vz * w;
            }
            wall(k, ax, ay, az);
        }
        for (int again = 0; again < 6; again++) {
            for (int r = 0; r < rods; r++) {
                int a = rod[r * 2] * 3, b = rod[r * 2 + 1] * 3;
                double dx = at[b] - at[a], dy = at[b + 1] - at[a + 1], dz = at[b + 2] - at[a + 2], d = Math.max(1e-6, Math.sqrt(dx * dx + dy * dy + dz * dz)), w = (d - long_[r]) / d * 0.5;
                pull(a, dx * w, dy * w, dz * w);
                pull(b, -dx * w, -dy * w, -dz * w);
            }
            for (int t = 0; t < ties; t++) {
                int a = tie[t * 4] * 3, b = tie[t * 4 + 1] * 3;
                double dx = at[b] - at[a], dy = at[b + 1] - at[a + 1], dz = at[b + 2] - at[a + 2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d <= most[t] || d < 1e-6) continue;
                double wa = heavy[tie[t * 4 + 2]], wb = heavy[tie[t * 4 + 3]], w = (d - most[t]) / d, u = w * wb / (wa + wb), v = w * wa / (wa + wb);
                pull(a, dx * u, dy * u, dz * u);
                pull(b, -dx * v, -dy * v, -dz * v);
            }
            for (int k = 0; k < n; k++) {
                for (int i = from[k]; i < from[k + 1]; i++) {
                    if (thick[i] < 0) continue;
                    int o = i * 3;
                    double low = floor[k] + thick[i];
                    if (at[o + 1] >= low) continue;
                    at[o + 1] = low;
                    if (again == 0) {
                        double fell = (was[o + 1] - low) / STEP;
                        hard = Math.max(hard, fell * Math.min(1, heavy[k]));
                        // the ground holds it, and throws it up again a little
                        at[o] += (was[o] - at[o]) * 0.30;
                        at[o + 2] += (was[o + 2] - at[o + 2]) * 0.30;
                        was[o + 1] = fell > 1.0 ? low - (fell - 0.6) * 0.30 * STEP : low + (was[o + 1] - low) * 0.2;
                    } else if (was[o + 1] < low - 14 * STEP) was[o + 1] = low;
                }
            }
        }
    }

    private void pull(int o, double x, double y, double z) {
        at[o] += x;
        at[o + 1] += y;
        at[o + 2] += z;
    }

    /** A piece does not go through a wall: its points' ways together were (x, y, z). */
    private void wall(int k, double x, double y, double z) {
        int m = from[k + 1] - from[k], o = from[k] * 3;
        double l = Math.sqrt(x * x + y * y + z * z);
        if (l / m < 0.012 || !rays.hit((float) was[o], (float) was[o + 1], (float) was[o + 2], (float) (x / l), (float) (y / l), (float) (z / l), (float) (l / m + 0.06), hit) || Math.abs(hit.ny) >= 0.7) return;
        double in = (x * hit.nx + y * hit.ny + z * hit.nz) / m;
        if (in >= 0) return;
        for (int i = from[k]; i < from[k + 1]; i++) pull(i * 3, -1.3 * in * hit.nx, -1.3 * in * hit.ny, -1.3 * in * hit.nz);
    }

    @Override
    double lands() {
        return hard;
    }

    @Override
    double[] middle(double[] out) {
        Arrays.fill(out, 0);
        // (of its trunk: what came first)
        int m = from[Math.min(2, n)];
        for (int i = 0; i < m; i++) for (int c = 0; c < 3; c++) out[c] += at[i * 3 + c] / m;
        return out;
    }

    @Override
    double low() {
        return floor[0] > -1e8 ? floor[0] : at[1];
    }

    @Override
    void into() {
        double[] a = new double[3], b = new double[3], c = new double[3], p = new double[3];
        for (int k = 0; k < n; k++) {
            int o = from[k] * 3;
            double[] q = Limbs.then(inverse(axes(first, o)), axes(own(o, a), own(o + 3, b), own(o + 6, c)));
            Limbs.rotate(q, joint[k][0] - first[o], joint[k][1] - first[o + 1], joint[k][2] - first[o + 2], p);
            limbs.put(bone[k], a[0] + p[0], a[1] + p[1], a[2] + p[2], Limbs.then(turned[k], q));
        }
    }

    /** A point as the body has it. */
    private double[] own(int o, double[] out) {
        double x = at[o] - stands[12], y = at[o + 1] - stands[13], z = at[o + 2] - stands[14];
        for (int k = 0; k < 3; k++) out[k] = x * stands[k * 4] + y * stands[k * 4 + 1] + z * stands[k * 4 + 2];
        return out;
    }

    private static double[] axes(double[] p, int o) {
        return axes(new double[]{p[o], p[o + 1], p[o + 2]}, new double[]{p[o + 3], p[o + 4], p[o + 5]}, new double[]{p[o + 6], p[o + 7], p[o + 8]});
    }

    /** The turn of a piece: from its first point to its second, and over to its third. */
    private static double[] axes(double[] a, double[] b, double[] c) {
        double[] y = unit(b[0] - a[0], b[1] - a[1], b[2] - a[2]), z = Limbs.cross(c[0] - a[0], c[1] - a[1], c[2] - a[2], y[0], y[1], y[2]);
        z = unit(z[0], z[1], z[2]);
        return Limbs.turn(Limbs.cross(y[0], y[1], y[2], z[0], z[1], z[2]), y, z, new double[4]);
    }

    private static double[] unit(double x, double y, double z) {
        double l = Math.max(1e-9, Math.sqrt(x * x + y * y + z * z));
        return new double[]{x / l, y / l, z / l};
    }

    private static double[] inverse(double[] q) {
        return new double[]{-q[0], -q[1], -q[2], q[3]};
    }

    private static double apart(double[] p, int i, int j) {
        return Math.sqrt(sq(p[i * 3] - p[j * 3]) + sq(p[i * 3 + 1] - p[j * 3 + 1]) + sq(p[i * 3 + 2] - p[j * 3 + 2]));
    }

    private static double sq(double d) {
        return d * d;
    }
}
