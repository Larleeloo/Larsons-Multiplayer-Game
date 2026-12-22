package com.larsons.game.g3d.world;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.DeflaterOutputStream;

/** A room of a few oblongs, put together for a test and written the way 3D-Modeling's {@code to_game.py} writes the real ones. */
final class SmallRoom {

    /** What is made of one surface: corners (x y z), the ways they face, and triangles. */
    private static final class Mesh {
        final String made;
        final List<float[]> places = new ArrayList<>(), ways = new ArrayList<>();
        final List<int[]> triangles = new ArrayList<>();

        Mesh(String made) {
            this.made = made;
        }
    }

    private final List<Mesh> meshes = new ArrayList<>();

    private Mesh mesh(String made) {
        for (Mesh m : meshes) if (m.made.equals(made)) return m;
        Mesh m = new Mesh(made);
        meshes.add(m);
        return m;
    }

    /** A flat oblong: a corner, the two sides from it, cut into {@code n} by {@code n}; it faces along the first side crossed with the second. */
    SmallRoom flat(String made, double x, double y, double z, double ax, double ay, double az, double bx, double by, double bz, int n) {
        Mesh m = mesh(made);
        double wx = ay * bz - az * by, wy = az * bx - ax * bz, wz = ax * by - ay * bx, l = Math.sqrt(wx * wx + wy * wy + wz * wz);
        int first = m.places.size();
        for (int j = 0; j <= n; j++) {
            for (int i = 0; i <= n; i++) {
                double u = i / (double) n, v = j / (double) n;
                m.places.add(new float[]{(float) (x + ax * u + bx * v), (float) (y + ay * u + by * v), (float) (z + az * u + bz * v)});
                m.ways.add(new float[]{(float) (wx / l), (float) (wy / l), (float) (wz / l)});
            }
        }
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int a = first + j * (n + 1) + i, c = a + n + 1;
                m.triangles.add(new int[]{a, a + 1, c + 1});
                m.triangles.add(new int[]{a, c + 1, c});
            }
        }
        return this;
    }

    /** A box from one corner to the other, seen from outside or ({@code inward}) from within. */
    SmallRoom box(String made, double x0, double y0, double z0, double x1, double y1, double z1, boolean inward, int n) {
        double w = x1 - x0, h = y1 - y0, d = z1 - z0;
        double[][] f = {{x0, y0, z0, 0, 0, d, 0, h, 0}, {x1, y0, z0, 0, h, 0, 0, 0, d}, {x0, y0, z0, w, 0, 0, 0, 0, d},
                {x0, y1, z0, 0, 0, d, w, 0, 0}, {x0, y0, z0, 0, h, 0, w, 0, 0}, {x0, y0, z1, w, 0, 0, 0, h, 0}};
        for (double[] a : f) {
            if (inward) flat(made, a[0], a[1], a[2], a[6], a[7], a[8], a[3], a[4], a[5], n);
            else flat(made, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], n);
        }
        return this;
    }

    float[] places() {
        List<float[]> all = new ArrayList<>();
        for (Mesh m : meshes) all.addAll(m.places);
        float[] out = new float[all.size() * 3];
        for (int i = 0; i < out.length; i++) out[i] = all.get(i / 3)[i % 3];
        return out;
    }

    int[] triangles() {
        List<Integer> all = new ArrayList<>();
        int from = 0;
        for (Mesh m : meshes) {
            for (int[] t : m.triangles) for (int i : t) all.add(from + i);
            from += m.places.size();
        }
        return all.stream().mapToInt(i -> i).toArray();
    }

    /** Write it into {@code folder} as room {@code name}: {@code json} is what goes into its description beside the name. */
    void write(Path folder, String name, String json) throws IOException {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(name + ".json"), "{\"name\": \"" + name + "\", " + json + "}", StandardCharsets.UTF_8);
        StringBuilder head = new StringBuilder("[");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (Mesh m : meshes) {
            int n = m.places.size();
            float[] lo = m.places.get(0).clone(), hi = lo.clone();
            for (float[] p : m.places) {
                for (int a = 0; a < 3; a++) {
                    lo[a] = Math.min(lo[a], p[a]);
                    hi[a] = Math.max(hi[a], p[a]);
                }
            }
            if (head.length() > 1) head.append(',');
            head.append(String.format(Locale.ROOT, "{\"name\":\"%s\",\"made\":\"%s\",\"corners\":%d,\"triangles\":%d,\"lo\":[%s,%s,%s],\"hi\":[%s,%s,%s]}", m.made, m.made, n,
                    m.triangles.size(), lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]));
            for (int a = 0; a < 3; a++) {
                int[] c = new int[n];
                for (int i = 0; i < n; i++) c[i] = (int) Math.rint((m.places.get(i)[a] - lo[a]) / Math.max(hi[a] - lo[a], 1e-9) * 65535);
                column(body, c, 3);
            }
            int[] u = new int[n], v = new int[n];
            for (int i = 0; i < n; i++) {
                float[] w = m.ways.get(i);
                double s = Math.abs(w[0]) + Math.abs(w[1]) + Math.abs(w[2]), x = w[0] / s, y = w[1] / s;
                if (w[2] < 0) {
                    double q = x;
                    x = (1 - Math.abs(y)) * (q < 0 ? -1 : 1);
                    y = (1 - Math.abs(q)) * (y < 0 ? -1 : 1);
                }
                u[i] = (int) Math.rint((x + 1) / 2 * 2047);
                v[i] = (int) Math.rint((y + 1) / 2 * 2047);
            }
            column(body, u, 2);
            column(body, v, 2);
            for (int a = 0; a < 4; a++) column(body, new int[n], 2);
            int[] t = new int[m.triangles.size() * 3];
            for (int i = 0; i < t.length; i++) t[i] = m.triangles.get(i / 3)[i % 3];
            column(body, t, 3);
        }
        byte[] h = head.append(']').toString().getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put("LSH1".getBytes(StandardCharsets.US_ASCII)).putInt(h.length).array());
        out.write(h);
        try (DeflaterOutputStream z = new DeflaterOutputStream(out)) {
            z.write(body.toByteArray());
        }
        Files.write(folder.resolve(name + ".shapes"), out.toByteArray());
    }

    /** One column of numbers as steps from one to the next, the low bytes of all of them first. */
    private static void column(ByteArrayOutputStream out, int[] c, int bytes) {
        int[] z = new int[c.length];
        for (int i = 0; i < c.length; i++) {
            int step = c[i] - (i == 0 ? 0 : c[i - 1]);
            z[i] = step < 0 ? -2 * step - 1 : 2 * step;
        }
        for (int k = 0; k < bytes; k++) for (int v : z) out.write(v >>> 8 * k & 255);
    }
}
