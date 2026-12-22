package com.larsons.game.g3d.world;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** The simple shapes the stand-ins are made of: closed, as large as asked for, and facing outward all over. */
class ShaperTest {

    private static RoomFile.Shape shape(Consumer<Shaper> what) {
        Shaper s = new Shaper("test", new LinkedHashMap<>(Map.of("surfaces", Map.of("gray", Map.of()))));
        what.accept(s.of("gray"));
        RoomFile f = s.file();
        assertEquals(1, f.shapes.size());
        return f.shapes.get(0);
    }

    /** Every triangle is wound the way its corners face, and they all face out; what is inside them is {@code volume} cubic metres. */
    private static void check(RoomFile.Shape s, double volume, double within) {
        double inside = 0;
        for (int t = 0; t < s.triangles.length; t += 3) {
            double[][] p = new double[3][3];
            double[] face = new double[3];
            for (int k = 0; k < 3; k++) {
                for (int i = 0; i < 3; i++) {
                    p[k][i] = s.places[s.triangles[t + k] * 3 + i];
                    face[i] += s.ways[s.triangles[t + k] * 3 + i];
                }
            }
            double[] a = {p[1][0] - p[0][0], p[1][1] - p[0][1], p[1][2] - p[0][2]}, b = {p[2][0] - p[0][0], p[2][1] - p[0][1], p[2][2] - p[0][2]};
            double[] n = {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
            double area = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            inside += (p[0][0] * n[0] + p[0][1] * n[1] + p[0][2] * n[2]) / 6;
            if (area < 1e-9) continue;              // (at a ball's poles)
            assertTrue(n[0] * face[0] + n[1] * face[1] + n[2] * face[2] > 0, "triangle " + t / 3 + " is inside out");
        }
        assertEquals(volume, inside, within);
    }

    @Test
    void aBoxIsClosedAndFacesOut() {
        check(shape(s -> s.box(0, 0, 0, 2, 1, 3, 0)), 6, 1e-6);
        check(shape(s -> s.box(5, -2, 1, 2, 1, 3, 0.1)), 5.89, 0.03);
    }

    @Test
    void postsAndBallsToo() {
        check(shape(s -> s.post(1, 0, 0, 1, 4, 0, 0.5, 0.5, 0)), Math.PI, 0.08);
        check(shape(s -> s.post(0, 1, -1, 2, 1, 3, 0.4, 0.2, 1)), 1.15, 0.12);
        check(shape(s -> s.ball(3, 1, 2, 1, 0.5, 2)), 4 / 3.0 * Math.PI, 0.18);
    }

    @Test
    void turnedPartsStandWhereTheyShould() {
        RoomFile.Shape s = shape(t -> t.from(0, 1, 0, 90, 0, 0).box(0, 2, 0, 0.2, 0.2, 0.2, 0));
        // up, turned a quarter about x, is ahead
        for (int v = 0; v < s.corners(); v++) {
            assertEquals(1, s.places[v * 3 + 1], 0.101);
            assertEquals(2, s.places[v * 3 + 2], 0.101);
        }
        check(s, 0.008, 1e-6);
    }
}
