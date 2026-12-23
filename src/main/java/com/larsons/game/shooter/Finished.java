package com.larsons.game.shooter;

import com.larsons.game.util.Json;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A room that was built in the workshop (3D-Modeling, {@code looter_shooter/}) and is the same every time, but for the gate one
 * comes in by. It is in two pieces: how it looks is with the rest of the pictures ({@code assets/shooter/rooms}), and what one
 * walks on and runs into, where its gates are and where its dead lie is part of the program ({@code shooter/<name>.ground},
 * which {@code looter_shooter/hull.py} writes), so that a host with no pictures at all has it as well.
 */
final class Finished extends Layout {

    /** What the file says. */
    private record Made(List<Ground.Part> parts, Ground ground, List<Gate> gates, List<double[]> graves) {}

    private static final Map<Site.Size, Made> made = new EnumMap<>(Site.Size.class);

    Finished(Site site) {
        super(site);
        Made m;
        synchronized (made) {
            m = made.computeIfAbsent(site.size(), Finished::read);
        }
        parts.addAll(m.parts);
        gates.addAll(m.gates);
        graves.addAll(m.graves);
        starts(gates.remove(Math.floorMod(site.number(), gates.size())), 2.4, 1.1);
        done(m.ground);
    }

    /** How its files are called. */
    static String name(Site.Size size) {
        return size.name().toLowerCase(Locale.ROOT);
    }

    private static Made read(Site.Size size) {
        String name = "/shooter/" + name(size) + ".ground";
        try (InputStream in = Finished.class.getResourceAsStream(name)) {
            if (in == null) throw new IllegalStateException("the game was built without " + name);
            ByteBuffer b = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
            if (b.getInt() != ('L' | 'G' << 8 | 'R' << 16 | '1' << 24)) throw new IllegalStateException(name + " is no ground");
            byte[] head = new byte[b.getInt()];
            b.get(head);
            Map<String, Object> j = Json.asObject(Json.parse(new String(head, StandardCharsets.UTF_8)));
            List<Ground.Part> parts = new ArrayList<>();
            for (Object o : (List<?>) j.get("parts")) {
                Map<String, Object> p = Json.asObject(o);
                float[] at = new float[((Number) p.get("corners")).intValue() * 3];
                int[] of = new int[((Number) p.get("triangles")).intValue() * 3];
                for (int i = 0; i < at.length; i++) at[i] = b.getFloat();
                for (int i = 0; i < of.length; i++) of[i] = b.getInt();
                parts.add(part(Json.str(p, "name", "?"), Ground.Kind.valueOf(Json.str(p, "kind", "STONE")), at, of));
            }
            List<Gate> gates = new ArrayList<>();
            for (double[] g : rows(j, "gates")) gates.add(new Gate(g[0], g[1], g[2], g[3]));
            return new Made(List.copyOf(parts), new Ground(parts), List.copyOf(gates), List.copyOf(rows(j, "graves")));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<double[]> rows(Map<String, Object> j, String key) {
        List<double[]> out = new ArrayList<>();
        for (Object row : (List<?>) j.get(key)) out.add(((List<?>) row).stream().mapToDouble(v -> ((Number) v).doubleValue()).toArray());
        return out;
    }

    /** Each triangle with corners of its own, which look the way it does. */
    private static Ground.Part part(String name, Ground.Kind kind, float[] at, int[] of) {
        float[] places = new float[of.length * 3], ways = new float[of.length * 3];
        int[] triangles = new int[of.length];
        for (int t = 0; t < of.length; t += 3) {
            for (int k = 0; k < 9; k++) places[t * 3 + k] = at[of[t + k / 3] * 3 + k % 3];
            int o = t * 3;
            double ux = places[o + 3] - places[o], uy = places[o + 4] - places[o + 1], uz = places[o + 5] - places[o + 2];
            double vx = places[o + 6] - places[o], vy = places[o + 7] - places[o + 1], vz = places[o + 8] - places[o + 2];
            double x = uy * vz - uz * vy, y = uz * vx - ux * vz, z = ux * vy - uy * vx, l = Math.max(1e-12, Math.sqrt(x * x + y * y + z * z));
            for (int k = 0; k < 3; k++) {
                ways[o + k * 3] = (float) (x / l);
                ways[o + k * 3 + 1] = (float) (y / l);
                ways[o + k * 3 + 2] = (float) (z / l);
                triangles[t + k] = t + k;
            }
        }
        return new Ground.Part(name, kind, places, ways, triangles);
    }
}
