package com.larsons.game.g3d.world;

import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

/** Works out {@link RoomLight}'s grid: rays from each of its points, what they meet, and how much light that sends back. */
final class RoomLightMaker {

    private static final float FAR = 80;
    /** Less light than this from a lamp is hardly any ({@link #direct}). */
    private static final float SELDOM = 0.03f;

    private final RoomFile room;
    private final Sky sky;
    private final Bvh rays;
    private final float[] places;
    private final int[] triangles;
    private final List<Lamp> lamps;
    private final RoomLight.Care care;
    private final byte[] open;
    /** Which surface each triangle is of, and each surface's colour as light. */
    private final byte[] made;
    private final Surface[] surfaces;
    private final float[][] colours;
    /** What lies over a surface in places (mud on the ground), and how much of it does at each corner; null: nothing. */
    private final float[][] over;
    private final byte[] share;

    private final float[] from = new float[3], step = new float[3];
    private final int[] n = new int[3];
    private boolean[] good;

    RoomLightMaker(RoomFile room, Sky sky, Bvh rays, float[] places, int[] triangles, List<Lamp> lamps, Map<String, float[]> colour,
                   RoomLight.Care care, byte[] open) {
        this.room = room;
        this.sky = sky;
        this.rays = rays;
        this.places = places;
        this.triangles = triangles;
        this.lamps = lamps;
        this.care = care;
        this.open = open;
        surfaces = room.surfaces.values().toArray(new Surface[0]);
        colours = new float[surfaces.length][];
        over = new float[surfaces.length][];
        for (int i = 0; i < surfaces.length; i++) {
            Surface s = surfaces[i];
            float[] c = s.texture == null ? s.colour : colour.getOrDefault(s.texture, new float[]{0.2f, 0.2f, 0.2f});
            colours[i] = c.clone();
            // what lies wet is darker, and dust and wear are a little paler: on the whole, as the shader has them in patches
            float wet = s.wet <= 0 ? 0 : s.wet >= 1 ? 1 : Math.max(0, Math.min(1, (0.5f - (0.85f - 0.6f * s.wet)) / 0.3f + 0.5f));
            for (int k = 0; k < 3; k++) colours[i][k] *= (s.texture == null ? 1 : s.tint[k]) * (1 - 0.45f * wet);
            if (s.ground) {
                // (its turf and its mud on the whole, as the shader has them)
                float[] mud = colour.getOrDefault(s.over, c), a = {0.775f, 0.77f, 0.52f}, b = {0.54f, 0.525f, 0.51f};
                over[i] = new float[3];
                for (int k = 0; k < 3; k++) {
                    colours[i][k] *= a[k];
                    over[i][k] = mud[k] * b[k];
                }
            }
        }
        made = new byte[triangles.length / 3];
        int t = 0;
        for (RoomFile.Shape s : room.shapes) {
            int which = 0;
            while (surfaces[which] != s.surface) which++;
            for (int i = 0; i < s.triangles.length / 3; i++) made[t++] = (byte) which;
        }
        byte[] on = null;
        int at = 0;
        for (RoomFile.Shape s : room.shapes) {
            if (s.surface.ground) {
                if (on == null) on = new byte[places.length / 3];
                for (int i = 0; i < s.corners(); i++) on[at + i] = (byte) Math.round(s.marks[i * 4 + 2] * 255);
            }
            at += s.corners();
        }
        share = on;
    }

    RoomLight make(long mark) {
        RoomFile.Area area = room.area;
        for (int a = 0; a < 3; a++) {
            float lo = area == null ? rays.min[a] + 0.1f : area.from()[a], hi = area == null ? rays.max[a] - 0.1f : area.to()[a];
            n[a] = Math.max(2, Math.round((hi - lo) / (area == null ? care.step() : Math.max(area.step(), care.step()))) + 1);
            step[a] = (hi - lo) / (n[a] - 1);
            from[a] = lo;
        }
        int points = n[0] * n[1] * n[2], count = care.gridRays();
        good = new boolean[points];
        // where every ray ends, kept so that the second bounce needs no new ones: the light it met there, where, facing what
        float[] met = new float[points * count * 3], at = new float[points * count * 6];
        int[] what = new int[points * count];
        byte[] shade = new byte[points * count], mud = share == null ? null : new byte[points * count];
        double[][] ways = sphere(count);
        AtomicInteger dark = new AtomicInteger();
        IntStream.range(0, points).parallel().forEach(p -> {
            Bvh.Hit h = new Bvh.Hit(), s = new Bvh.Hit();
            float ox = from[0] + p % n[0] * step[0], oy = from[1] + p / n[0] % n[1] * step[1], oz = from[2] + p / (n[0] * n[1]) * step[2];
            float[] turn = turn(p), light = new float[3], c0 = new float[3];
            int inside = 0;
            for (int i = 0; i < count; i++) {
                float[] d = way(ways[i], turn);
                int k = p * count + i;
                what[k] = -1;
                if (!rays.hit(ox, oy, oz, d[0], d[1], d[2], FAR, h)) {
                    sky.at(d[0], d[1], d[2], light);
                    for (int c = 0; c < 3; c++) met[k * 3 + c] = light[c] * room.sky.lights();
                    continue;
                }
                if (h.back) inside++;
                float side = h.back ? -1 : 1, nx = h.nx * side, ny = h.ny * side, nz = h.nz * side;
                float x = ox + d[0] * h.t + nx * 0.01f, y = oy + d[1] * h.t + ny * 0.01f, z = oz + d[2] * h.t + nz * 0.01f;
                what[k] = h.triangle;
                at[k * 6] = x;
                at[k * 6 + 1] = y;
                at[k * 6 + 2] = z;
                at[k * 6 + 3] = nx;
                at[k * 6 + 4] = ny;
                at[k * 6 + 5] = nz;
                shade[k] = corner(h, 1);
                if (mud != null) mud[k] = (byte) Math.round(share(h) * 255);
                direct(x, y, z, nx, ny, nz, (i * 0.6180339887498949 + p * 0.7548776662466927) % 1, s, light);
                back(h, y, colour(h, c0), light);
                for (int c = 0; c < 3; c++) met[k * 3 + c] = light[c];
            }
            good[p] = inside * 5 < count;
            if (!good[p]) dark.incrementAndGet();
        });
        float[] first = null;
        for (int bounce = 1; bounce <= care.bounces(); bounce++) {
            float[] seen = bounce == 1 ? null : first;
            float[] next = new float[points * 12];
            IntStream.range(0, points).parallel().forEach(p -> {
                float[] turn = turn(p), e = new float[3], own = new float[3];
                double[] sum = new double[12];
                Bvh.Hit h = new Bvh.Hit();
                for (int i = 0; i < count; i++) {
                    int k = p * count + i;
                    float r = met[k * 3], g = met[k * 3 + 1], b = met[k * 3 + 2];
                    if (seen != null && what[k] >= 0) {
                        // what that place itself is lit by, one bounce back
                        look(seen, at[k * 6] + at[k * 6 + 3] * 0.3f, at[k * 6 + 1] + at[k * 6 + 4] * 0.3f, at[k * 6 + 2] + at[k * 6 + 5] * 0.3f,
                                at[k * 6 + 3], at[k * 6 + 4], at[k * 6 + 5], e);
                        colour(what[k], mud == null ? 0 : (mud[k] & 255) / 255f, own);
                        float o = (shade[k] & 255) / 255f;
                        r += e[0] * own[0] * o;
                        g += e[1] * own[1] * o;
                        b += e[2] * own[2] * o;
                    }
                    float[] d = way(ways[i], turn);
                    add(sum, 0, r, d);
                    add(sum, 4, g, d);
                    add(sum, 8, b, d);
                }
                for (int c = 0; c < 12; c++) next[p * 12 + c] = (float) (sum[c] / count * (c % 4 == 0 ? 1 : 2));
            });
            fill(next);
            first = next;
        }
        return RoomLight.made(open, from, step, n, first, far(points), mark);
    }

    /**
     * What the lamps themselves send past where each of {@link RoomLight#NEARER} lets them reach, however far, at every point of
     * the grid: seen from a few places round it, so that a shadow's edge lies across the grid's steps instead of jumping from
     * one to the next.
     */
    private float[][] far(int points) {
        int levels = RoomLight.NEARER.length, looks = care.lampRays();
        float[][] out = new float[levels][points * 12];
        double[][] aside = sphere(looks);
        IntStream.range(0, points).parallel().forEach(p -> {
            if (!good[p]) return;
            Bvh.Hit h = new Bvh.Hit();
            float ox = from[0] + p % n[0] * step[0], oy = from[1] + p / n[0] % n[1] * step[1], oz = from[2] + p / (n[0] * n[1]) * step[2];
            float[] turn = turn(p);
            // (no farther to the side than there is room)
            float[] at = new float[looks * 3];
            for (int i = 0; i < looks; i++) {
                float[] d = way(aside[i], turn);
                float wide = 0.6f * Math.max(step[0], step[2]) * (float) Math.cbrt((i * 0.618034 + 0.5) % 1), room = rays.hit(ox, oy, oz, d[0], d[1], d[2], wide + 0.05f, h) ? h.t - 0.05f : wide;
                for (int a = 0; a < 3; a++) at[i * 3 + a] = (a == 0 ? ox : a == 1 ? oy : oz) + d[a] * Math.max(0, Math.min(wide, room));
            }
            for (Lamp l : lamps) {
                for (int i = 0; i < looks; i++) {
                    float x = at[i * 3], y = at[i * 3 + 1], z = at[i * 3 + 2], dx = l.x - x, dy = l.y - y, dz = l.z - z, d2 = dx * dx + dy * dy + dz * dz;
                    float d = (float) Math.sqrt(d2);
                    dx /= d;
                    dy /= d;
                    dz /= d;
                    float all = 1 / Math.max(d2, 0.01f), most = all - Lamp.fade(d2, l.reach / (float) Math.sqrt(RoomLight.NEARER[levels - 1]));
                    float v = (float) (l.watts * Lamp.WATTS * l.toward(dx, dy, dz) / Math.PI / looks);
                    if (v * most < 1e-7f || rays.blocked(x, y, z, dx, dy, dz, d - (l.cone == Lamp.LANTERN ? l.near() : 0.02f), h)) continue;
                    for (int k = 0; k < levels; k++) {
                        float w = v * (all - Lamp.fade(d2, l.reach / (float) Math.sqrt(RoomLight.NEARER[k])));
                        // (light from one side as nearly as four numbers can say it: a quarter all round, half as it is faced)
                        for (int c = 0; c < 3; c++) {
                            float e = w * (c == 0 ? l.r : c == 1 ? l.g : l.b);
                            int o = p * 12 + c * 4;
                            out[k][o] += e * 0.25f;
                            out[k][o + 1] += e * 0.5f * dx;
                            out[k][o + 2] += e * 0.5f * dy;
                            out[k][o + 3] += e * 0.5f * dz;
                        }
                    }
                }
            }
        });
        for (float[] g : out) fill(g);
        return out;
    }

    private static void add(double[] sum, int o, float v, float[] d) {
        sum[o] += v;
        sum[o + 1] += v * d[0];
        sum[o + 2] += v * d[1];
        sum[o + 3] += v * d[2];
    }

    /** How open the place a ray met lies: its triangle's corners' answers in their shares ({@code which} 0: near by, 1: all told). */
    private byte corner(Bvh.Hit h, int which) {
        int t = h.triangle * 3;
        float v = (1 - h.u - h.v) * (open[triangles[t] * 2 + which] & 255) + h.u * (open[triangles[t + 1] * 2 + which] & 255)
                + h.v * (open[triangles[t + 2] * 2 + which] & 255);
        return (byte) Math.round(v);
    }

    /** How much of a place is what lies over its surface. */
    private float share(Bvh.Hit h) {
        if (share == null) return 0;
        int t = h.triangle * 3;
        float v = (1 - h.u - h.v) * (share[triangles[t]] & 255) + h.u * (share[triangles[t + 1]] & 255) + h.v * (share[triangles[t + 2]] & 255);
        // (mud wins where half of it is path, as the shader has it)
        float k = Math.max(0, Math.min(1, (v / 255 - 0.32f) / 0.30f));
        return k * k * (3 - 2 * k);
    }

    private float[] colour(Bvh.Hit h, float[] out) {
        return colour(h.triangle, share(h), out);
    }

    /** The colour of a triangle, {@code mud} of it what lies over its surface. */
    private float[] colour(int triangle, float mud, float[] out) {
        int m = made[triangle];
        for (int i = 0; i < 3; i++) out[i] = over[m] == null ? colours[m][i] : colours[m][i] * (1 - mud) + over[m][i] * mud;
        return out;
    }

    /**
     * What lamps and moon shine onto a place, over pi. A lamp that hardly lights it is only looked after now and then ({@code luck},
     * 0 to 1, says when) and counts for so much more when it is: over the many places a grid point sees it comes to the same.
     */
    private void direct(float x, float y, float z, float nx, float ny, float nz, double luck, Bvh.Hit h, float[] out) {
        out[0] = out[1] = out[2] = 0;
        for (Lamp l : lamps) {
            float dx = l.x - x, dy = l.y - y, dz = l.z - z, d2 = dx * dx + dy * dy + dz * dz;
            float d = (float) Math.sqrt(d2);
            dx /= d;
            dy /= d;
            dz /= d;
            float cos = nx * dx + ny * dy + nz * dz;
            if (cos <= 0) continue;
            cos *= l.toward(dx, dy, dz);
            float v = (float) (l.watts * room.bounce * Lamp.WATTS * cos / Math.max(d2, 0.01f) / Math.PI);
            if (v < SELDOM) {
                luck = (luck + 0.6180339887498949) % 1;
                if (luck * SELDOM >= v) continue;
                v = SELDOM;
            }
            if (rays.blocked(x, y, z, dx, dy, dz, d - (l.cone == Lamp.LANTERN ? l.near() : 0.02f), h)) continue;
            out[0] += l.r * v;
            out[1] += l.g * v;
            out[2] += l.b * v;
        }
        RoomFile.Moon far = room.moon;
        if (far != null) {
            float[] w = far.toward();
            float cos = nx * w[0] + ny * w[1] + nz * w[2];
            if (cos > 0 && !rays.blocked(x, y, z, w[0], w[1], w[2], 200, h)) {
                for (int i = 0; i < 3; i++) out[i] += far.colour()[i] * far.power() * cos / (float) Math.PI;
            }
        }
        RoomFile.Beam m = room.beam;
        if (m == null || m.watts() <= 0) return;
        float[] a = m.from(), b = m.to();
        float dx = a[0] - x, dy = a[1] - y, dz = a[2] - z, d2 = dx * dx + dy * dy + dz * dz, d = (float) Math.sqrt(d2);
        dx /= d;
        dy /= d;
        dz /= d;
        float cos = nx * dx + ny * dy + nz * dz;
        if (cos <= 0) return;
        float ax = b[0] - a[0], ay = b[1] - a[1], az = b[2] - a[2], al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        double c = -(dx * ax + dy * ay + dz * az) / al, edge = Math.cos(Math.toRadians(m.cone()) / 2);
        double t = Math.max(0, Math.min(1, (c - edge) / ((1 - edge) * 0.5)));
        float v = (float) (m.watts() * Lamp.WATTS * cos * t * t * (3 - 2 * t) / d2 / Math.PI);
        if (v < 1e-5f || rays.blocked(x, y, z, dx, dy, dz, d - 0.02f, h)) return;
        for (int i = 0; i < 3; i++) out[i] += m.colour()[i] * v;
    }

    /** {@code light} on what a ray met made what it sends back: times its colour as it has aged there, and its own glow. */
    private void back(Bvh.Hit h, float y, float[] c, float[] light) {
        Surface s = surfaces[made[h.triangle]];
        if (s.shine > 0) {
            for (int i = 0; i < 3; i++) light[i] = c[i] * s.shine;
            return;
        }
        float o = (corner(h, 0) & 255) / 255f, t = Math.max(0, Math.min(1, (o - 0.25f) / 0.6f)), dirty = (1 - t * t * (3 - 2 * t)) * s.grime;
        float q = Math.max(0, Math.min(1, (y - 0.45f + 0.35f) / 0.8f)), damp = (1 - q * q * (3 - 2 * q)) * s.low;
        for (int i = 0; i < 3; i++) light[i] = light[i] * c[i] * (1 - 0.78f * dirty) * (1 - 0.65f * damp) + s.glow[i];
    }

    /** What the grid {@code g} says lights a place facing (nx, ny, nz), as the shader asks it. */
    private void look(float[] g, float x, float y, float z, float nx, float ny, float nz, float[] out) {
        float fx = Math.max(0, Math.min(n[0] - 1.001f, (x - from[0]) / step[0])), fy = Math.max(0, Math.min(n[1] - 1.001f, (y - from[1]) / step[1])),
                fz = Math.max(0, Math.min(n[2] - 1.001f, (z - from[2]) / step[2]));
        int ix = (int) fx, iy = (int) fy, iz = (int) fz;
        fx -= ix;
        fy -= iy;
        fz -= iz;
        out[0] = out[1] = out[2] = 0;
        for (int c = 0; c < 8; c++) {
            int cx = c & 1, cy = c >> 1 & 1, cz = c >> 2;
            float w = (cx == 1 ? fx : 1 - fx) * (cy == 1 ? fy : 1 - fy) * (cz == 1 ? fz : 1 - fz);
            int o = (((iz + cz) * n[1] + iy + cy) * n[0] + ix + cx) * 12;
            for (int i = 0; i < 3; i++) out[i] += w * (g[o + i * 4] + g[o + i * 4 + 1] * nx + g[o + i * 4 + 2] * ny + g[o + i * 4 + 3] * nz);
        }
        for (int i = 0; i < 3; i++) out[i] = Math.max(0, out[i]);
    }

    /** Points inside a wall take after their neighbours in the open, so that what is asked near a wall is not darkened by it. */
    private void fill(float[] g) {
        boolean[] have = good.clone();
        for (int pass = 0; pass < Math.max(n[0], Math.max(n[1], n[2])); pass++) {
            boolean[] next = have.clone();
            boolean any = false;
            for (int z = 0; z < n[2]; z++) {
                for (int y = 0; y < n[1]; y++) {
                    for (int x = 0; x < n[0]; x++) {
                        int p = (z * n[1] + y) * n[0] + x;
                        if (have[p]) continue;
                        double total = 0;
                        double[] sum = new double[12];
                        for (int dz = -1; dz <= 1; dz++) {
                            for (int dy = -1; dy <= 1; dy++) {
                                for (int dx = -1; dx <= 1; dx++) {
                                    int a = x + dx, b = y + dy, c = z + dz;
                                    if (a < 0 || b < 0 || c < 0 || a >= n[0] || b >= n[1] || c >= n[2]) continue;
                                    int q = (c * n[1] + b) * n[0] + a;
                                    if (!have[q]) continue;
                                    double w = 1.0 / (dx * dx + dy * dy + dz * dz);
                                    total += w;
                                    for (int i = 0; i < 12; i++) sum[i] += w * g[q * 12 + i];
                                }
                            }
                        }
                        if (total == 0) {
                            any = true;
                            continue;
                        }
                        for (int i = 0; i < 12; i++) g[p * 12 + i] = (float) (sum[i] / total);
                        next[p] = true;
                    }
                }
            }
            have = next;
            if (!any) break;
        }
    }

    /** {@code count} directions spread evenly over a ball. */
    private static double[][] sphere(int count) {
        double[][] out = new double[count][];
        for (int i = 0; i < count; i++) {
            double z = 1 - (2 * i + 1.0) / count, r = Math.sqrt(1 - z * z), a = i * Math.PI * (3 - Math.sqrt(5));
            out[i] = new double[]{Math.cos(a) * r, Math.sin(a) * r, z};
        }
        return out;
    }

    /** A turn of one's own for every grid point, so that they do not all miss the same thing. */
    private static float[] turn(int p) {
        SplittableRandom r = new SplittableRandom(p * 31L + 11);
        double a = r.nextDouble() * 2 * Math.PI, b = Math.acos(2 * r.nextDouble() - 1), c = r.nextDouble() * 2 * Math.PI;
        double ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b), cc = Math.cos(c), sc = Math.sin(c);
        return new float[]{(float) (ca * cc - sa * cb * sc), (float) (-ca * sc - sa * cb * cc), (float) (sa * sb),
                (float) (sa * cc + ca * cb * sc), (float) (-sa * sc + ca * cb * cc), (float) (-ca * sb),
                (float) (sb * sc), (float) (sb * cc), (float) cb};
    }

    private static float[] way(double[] d, float[] t) {
        return new float[]{(float) (t[0] * d[0] + t[1] * d[1] + t[2] * d[2]), (float) (t[3] * d[0] + t[4] * d[1] + t[5] * d[2]),
                (float) (t[6] * d[0] + t[7] * d[1] + t[8] * d[2])};
    }
}
