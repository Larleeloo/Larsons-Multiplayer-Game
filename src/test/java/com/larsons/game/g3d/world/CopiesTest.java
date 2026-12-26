package com.larsons.game.g3d.world;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** A room of copies is to be the same to a ray, and to a shot's mark, as one in which every triangle lies by itself. */
class CopiesTest {

    private static final String MADE = "\"surfaces\": {\"plaster\": {\"colour\": [0.6, 0.5, 0.4]}, \"boards\": {\"colour\": [0.3, 0.2, 0.1], \"hit\": \"wood\"}}";

    @TempDir
    static Path folder;
    private static Kit kit;
    private static Copies copies;
    /** The same room, triangle for triangle. */
    private static Bvh all;
    private static float[] places;
    private static int[] triangles;

    @BeforeAll
    static void build() throws IOException {
        new SmallRoom().box("plaster", -0.5, 0, -0.25, 0.5, 2, 0.25, false, 3).flat("plaster", -1, 0, -1, 0, 0, 2, 2, 0, 0, 2)
                .box("boards", 0, 0, 0, 1, 0.4, 0.6, false, 2).write(folder, "small", MADE + ", \"pieces\": {\"boards\": {\"beside\": [[-1, -1, -1, 2, 0, 2], [-1, 0, -1, 2, 1, 0]]}}");
        kit = Kit.load(folder, new Textures(folder, Quality.LOW, false));
        float[] ground = {-30, 0, -30, -30, 0, 30, 30, 0, 30, 30, 0, -30};
        int[] two = {0, 1, 2, 0, 2, 3};
        Random r = new Random(3);
        List<Copies.Copy> some = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            double a = r.nextDouble() * 6.283, size = 0.6 + r.nextDouble(), c = Math.cos(a) * size, s = Math.sin(a) * size, flip = i % 3 == 0 ? -1 : 1;
            some.add(new Copies.Copy(i % 2 == 0 ? "plaster" : "boards", new float[]{(float) (c * flip), 0, (float) s, (float) (r.nextDouble() * 24 - 12), 0, (float) (size * 1.2), 0,
                    (float) (r.nextDouble() * 3), (float) (-s * flip), 0, (float) c, (float) (r.nextDouble() * 24 - 12)}, r.nextFloat(), 0.5f));
        }
        copies = new Copies(kit, some, 5, Bvh.of(ground, two));
        // every triangle by its number there
        List<float[]> at = new ArrayList<>();
        List<Integer> of = new ArrayList<>();
        for (int i = 0; i < two.length; i++) {
            at.add(new float[]{ground[two[i] * 3], ground[two[i] * 3 + 1], ground[two[i] * 3 + 2]});
            of.add(i);
        }
        int n = 2;
        for (Copies.Copy c : some) n += kit.get(c.piece()).triangles();
        float[] corner = new float[8];
        for (int t = 2; t < n; t++) {
            for (int k = 0; k < 3; k++) {
                copies.corner(t, k, corner);
                of.add(at.size());
                at.add(new float[]{corner[0], corner[1], corner[2]});
            }
        }
        places = new float[at.size() * 3];
        for (int i = 0; i < places.length; i++) places[i] = at.get(i / 3)[i % 3];
        triangles = of.stream().mapToInt(i -> i).toArray();
        all = Bvh.of(places, triangles);
    }

    @Test
    void aRayMeetsTheSameTriangleOfTheSameCopy() {
        Random r = new Random(5);
        Bvh.Hit a = new Bvh.Hit(), b = new Bvh.Hit();
        int met = 0, own = 0, backs = 0;
        for (int i = 0; i < 20_000; i++) {
            float x = r.nextFloat() * 30 - 15, y = r.nextFloat() * 6, z = r.nextFloat() * 30 - 15;
            double u = r.nextDouble() * 2 - 1, t = r.nextDouble() * 6.283, s = Math.sqrt(1 - u * u);
            float dx = (float) (s * Math.cos(t)), dy = (float) u, dz = (float) (s * Math.sin(t)), far = 2 + r.nextFloat() * 30;
            boolean one = all.hit(x, y, z, dx, dy, dz, far, a), other = copies.hit(x, y, z, dx, dy, dz, far, b);
            assertEquals(one, other);
            if (!one) continue;
            met++;
            assertEquals(a.t, b.t, 2e-4 + a.t * 2e-5);
            assertEquals(Math.abs(a.nx), Math.abs(b.nx), 1e-3);
            // (a copy turned inside out like a glove still has its outside outside)
            if (b.triangle < 2) own++;
            if (b.back) backs++;
            assertEquals(b.back, b.nx * dx + b.ny * dy + b.nz * dz > 0);
            assertTrue(copies.blocked(x, y, z, dx, dy, dz, far, b));
        }
        assertTrue(met > 8000 && own > 1000 && backs > 100, met + " " + own + " " + backs);
    }

    @Test
    void nothingThatLiesInABoxIsLeftOut() {
        Random r = new Random(6);
        int found = 0;
        for (int i = 0; i < 300; i++) {
            float[] lo = new float[3], hi = new float[3];
            for (int k = 0; k < 3; k++) {
                lo[k] = (r.nextFloat() - 0.5f) * (k == 1 ? 4 : 26);
                hi[k] = lo[k] + r.nextFloat() * 2;
            }
            TreeSet<Integer> one = new TreeSet<>(), other = new TreeSet<>();
            all.within(lo, hi, one::add);
            copies.within(lo, hi, other::add);
            for (int t : one) if (!other.contains(t)) assertTrue(misses(t, lo, hi), "triangle " + t + " reaches into it");
            found += other.size();
        }
        assertTrue(found > 1000);
    }

    /** Whether nothing is left of a triangle once all of it is cut off that lies outside the box. */
    private static boolean misses(int t, float[] lo, float[] hi) {
        List<double[]> face = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            int v = triangles[t * 3 + k] * 3;
            face.add(new double[]{places[v], places[v + 1], places[v + 2]});
        }
        for (int side = 0; side < 6; side++) {
            int a = side / 2;
            double way = side % 2 == 0 ? 1 : -1, to = side % 2 == 0 ? hi[a] : -lo[a];
            List<double[]> left = new ArrayList<>();
            for (int i = 0; i < face.size(); i++) {
                double[] p = face.get(i), q = face.get((i + 1) % face.size());
                double u = p[a] * way - to, w = q[a] * way - to;
                if (u <= 0) left.add(p);
                if (u < 0 && w > 0 || u > 0 && w < 0) {
                    double f = u / (u - w);
                    left.add(new double[]{p[0] + (q[0] - p[0]) * f, p[1] + (q[1] - p[1]) * f, p[2] + (q[2] - p[2]) * f});
                }
            }
            face = left;
        }
        double size = 0;
        for (int i = 2; i < face.size(); i++) {
            double[] a = face.get(0), b = face.get(i - 1), c = face.get(i);
            double x = (b[1] - a[1]) * (c[2] - a[2]) - (b[2] - a[2]) * (c[1] - a[1]), y = (b[2] - a[2]) * (c[0] - a[0]) - (b[0] - a[0]) * (c[2] - a[2]),
                    z = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
            size += Math.sqrt(x * x + y * y + z * z);
        }
        return size < 1e-4;
    }

    @Test
    void aCopysCornersKnowWhatTheyAreMadeOf() {
        float[] c = new float[8];
        int boards = 0;
        for (int t = 2; t < triangles.length / 3; t++) {
            Surface s = copies.surface(t);
            if (s.name.equals("boards")) boards++;
            copies.corner(t, 0, c);
            assertTrue(c[7] <= 128, "it stands where only half the light gets to: " + c[7]);
            double l = Math.sqrt(c[3] * c[3] + c[4] * c[4] + c[5] * c[5]);
            assertTrue(l > 0.3);
        }
        assertEquals(30 * kit.get("boards").triangles(), boards);
    }

    @Test
    void howOpenItsCornersLieIsKeptBesideTheKit() throws IOException {
        Path one = folder.resolve("kept");
        Files.createDirectories(one);
        for (String end : new String[]{".json", ".shapes"}) Files.copy(folder.resolve("small" + end), one.resolve("small" + end));
        assertEquals(List.of("small"), Kit.names(one));
        assertFalse(Kit.worked(one, "small"));
        Kit.work(one, "small");
        assertTrue(Kit.worked(one, "small"));
        Kit k = Kit.load(one, new Textures(folder, Quality.LOW, false));
        // the boards' foot lies on a floor and one of their sides against a wall; their top is free
        float[] c = new float[8];
        double top = 0, foot = 0, side = 0;
        int tops = 0, feet = 0, sides = 0;
        for (int t = 0; t < k.get("boards").triangles(); t++) {
            for (int i = 0; i < 3; i++) {
                k.get("boards").corner(t, i, c);
                if (c[4] > 0.9) {
                    top += c[6];
                    tops++;
                } else if (c[5] > 0.9 && c[1] < 0.01) {
                    foot += c[6];
                    feet++;
                } else if (c[5] < -0.9) {
                    side += c[6];
                    sides++;
                }
            }
        }
        assertTrue(top / tops > 200 && foot / feet < 160 && side / sides < 40, top / tops + " " + foot / feet + " " + side / sides);
        // and is out of date once a piece is another one
        new SmallRoom().box("plaster", -0.5, 0, -0.25, 0.5, 2.5, 0.25, false, 3).box("boards", 0, 0, 0, 1, 0.4, 0.6, false, 2).write(one, "small", MADE);
        assertFalse(Kit.worked(one, "small"));
    }
}
