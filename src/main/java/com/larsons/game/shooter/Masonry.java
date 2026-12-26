package com.larsons.game.shooter;

import com.larsons.game.util.Json;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The pieces rooms are put together from, as the rules know them: walls, vaults, columns, coffins, each with the plain shape one walks
 * on and runs into. What they look like is with the pictures ({@code assets/shooter/kit}) under the same names; these are part of the program
 * ({@code shooter/kit/<family>.ground}, which 3D-Modeling's {@code looter_shooter/masonry.py} writes), so that a host with no
 * pictures at all has the same rooms.
 */
final class Masonry {

    /**
     * One of them, round its own foot; the places on it that mean something: x, y, z, a way one looks there, and more; and where it is in the way of
     * who walks by: least x and z, most x and z of everything on it that is higher than a step and lower than a head.
     */
    record Piece(String name, List<Ground.Part> parts, Map<String, List<double[]>> spots, List<double[]> feet) {
        List<double[]> spots(String what) {
            return spots.getOrDefault(what, List.of());
        }
    }

    /** What there is, file by file. */
    static final List<String> FAMILIES = List.of("crypt", "things", "yard", "ruins", "swamp", "catacomb", "chapel", "cistern", "gate");

    private static final Map<String, Piece> ALL = new LinkedHashMap<>();

    static {
        for (String f : FAMILIES) read("/shooter/kit/" + f + ".ground");
    }

    private Masonry() {}

    static Piece get(String name) {
        Piece p = ALL.get(name);
        if (p == null) throw new IllegalArgumentException("there is no piece called " + name);
        return p;
    }

    static boolean has(String name) {
        return ALL.containsKey(name);
    }

    static Iterable<Piece> all() {
        return ALL.values();
    }

    /** Higher than this is no step any more, and what begins above that is over everybody's head. */
    private static final double STEP = 0.3, HEAD = 1.9;

    /** Add the outline of each thing in it that hangs together. */
    private static void feet(float[] at, int[] of, List<double[]> into) {
        int[] root = new int[at.length / 3];
        for (int i = 0; i < root.length; i++) root[i] = i;
        for (int t = 0; t < of.length; t += 3) {
            for (int k = 1; k < 3; k++) {
                int a = of[t], b = of[t + k];
                while (root[a] != a) a = root[a];
                while (root[b] != b) b = root[b];
                root[Math.max(a, b)] = Math.min(a, b);
            }
        }
        Map<Integer, double[]> all = new LinkedHashMap<>();
        for (int i = 0; i < root.length; i++) {
            int a = i;
            while (root[a] != a) a = root[a];
            double[] b = all.computeIfAbsent(a, k -> new double[]{1e9, 1e9, 1e9, -1e9, -1e9, -1e9});
            for (int k = 0; k < 3; k++) {
                b[k] = Math.min(b[k], at[i * 3 + k]);
                b[3 + k] = Math.max(b[3 + k], at[i * 3 + k]);
            }
        }
        for (double[] b : all.values()) if (b[4] > STEP && b[1] < HEAD) into.add(new double[]{b[0], b[2], b[3], b[5]});
    }

    private static void read(String name) {
        try (InputStream in = Masonry.class.getResourceAsStream(name)) {
            if (in == null) throw new IllegalStateException("the game was built without " + name);
            ByteBuffer b = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
            if (b.getInt() != ('L' | 'G' << 8 | 'K' << 16 | '1' << 24)) throw new IllegalStateException(name + " holds no pieces");
            byte[] head = new byte[b.getInt()];
            b.get(head);
            Map<String, Object> j = Json.obj(Json.asObject(Json.parse(new String(head, StandardCharsets.UTF_8))), "pieces");
            for (Map.Entry<String, Object> e : j.entrySet()) {
                Map<String, Object> p = Json.asObject(e.getValue()), s = Json.obj(p, "spots");
                List<Ground.Part> parts = new ArrayList<>();
                List<double[]> feet = new ArrayList<>();
                for (Object o : (List<?>) p.get("parts")) {
                    Map<String, Object> q = Json.asObject(o);
                    float[] at = new float[((Number) q.get("corners")).intValue() * 3];
                    int[] of = new int[((Number) q.get("triangles")).intValue() * 3];
                    for (int i = 0; i < at.length; i++) at[i] = b.getFloat();
                    for (int i = 0; i < of.length; i++) of[i] = b.getInt();
                    parts.add(Finished.part(Json.str(q, "name", "?"), Ground.Kind.valueOf(Json.str(q, "kind", "STONE")), at, of));
                    feet(at, of, feet);
                }
                Map<String, List<double[]>> spots = new LinkedHashMap<>();
                for (String k : s.keySet()) spots.put(k, List.copyOf(Finished.rows(s, k)));
                if (ALL.put(e.getKey(), new Piece(e.getKey(), List.copyOf(parts), spots, List.copyOf(feet))) != null) throw new IllegalStateException("two pieces called " + e.getKey());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
