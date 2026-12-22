package com.larsons.game.g3d.world;

import com.larsons.game.util.Json;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * The shapes of a room or a thing as they are on disk ({@code <name>.shapes}), a tenth as large as a {@code .glb} of
 * them would be: numbers of 16 bits or less, each kept as the step from the one before, low bytes and high bytes apart,
 * and all of it packed. {@code write_shapes()} in 3D-Modeling's {@code looter_shooter/to_game.py} writes them.
 */
final class ShapeFile {

    private ShapeFile() {}

    private static final int MAGIC = 'L' | 'S' << 8 | 'H' << 16 | '1' << 24;

    /** Every shape in {@code file}, each made of one of {@code surfaces}. */
    @SuppressWarnings("unchecked")
    static List<RoomFile.Shape> read(Path file, Map<String, Surface> surfaces) throws IOException {
        byte[] all = Files.readAllBytes(file);
        ByteBuffer b = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        if (all.length < 8 || b.getInt() != MAGIC) throw new IOException(file + " is not a file of shapes");
        int head = b.getInt();
        if (head < 2 || head > all.length - 8) throw new IOException(file + " is cut short");
        List<Map<String, Object>> list = (List<Map<String, Object>>) (List<?>) Json.asArray(Json.parse(new String(all, 8, head, StandardCharsets.UTF_8)));
        // where each shape's numbers start in what is packed
        int n = list.size();
        long[] at = new long[n + 1];
        for (int i = 0; i < n; i++) {
            Map<String, Object> m = list.get(i);
            long v = (long) Json.num(m, "corners", 0), t = (long) Json.num(m, "triangles", 0);
            at[i + 1] = at[i] + v * (3 * 3 + 2 * 2 + (m.containsKey("uv") ? 2 * 3 : 0) + 4 * 2) + t * 3 * (v < 1 << 22 ? 3 : 4);
        }
        if (at[n] > Integer.MAX_VALUE - 16) throw new IOException(file + " is too large");
        byte[] raw = unpack(all, 8 + head, (int) at[n], file);
        RoomFile.Shape[] out = new RoomFile.Shape[n];
        IntStream.range(0, n).parallel().forEach(i -> out[i] = shape(list.get(i), surfaces, raw, (int) at[i]));
        return new ArrayList<>(List.of(out));
    }

    private static byte[] unpack(byte[] all, int from, int size, Path file) throws IOException {
        byte[] raw = new byte[size];
        Inflater z = new Inflater();
        try {
            z.setInput(all, from, all.length - from);
            int n = 0;
            while (n < size) {
                int k = z.inflate(raw, n, size - n);
                if (k <= 0) throw new IOException(file + " is cut short");
                n += k;
            }
        } catch (DataFormatException e) {
            throw new IOException(file + " is damaged", e);
        } finally {
            z.end();
        }
        return raw;
    }

    private static RoomFile.Shape shape(Map<String, Object> m, Map<String, Surface> surfaces, byte[] raw, int at) {
        String made = Json.str(m, "made", "");
        Surface s = surfaces.get(made);
        if (s == null) throw new IllegalArgumentException("nothing says what \"" + made + "\" is made of");
        int v = (int) Json.num(m, "corners", 0), t = (int) Json.num(m, "triangles", 0);
        float[] lo = Surface.three(m.get("lo"), 0, 0, 0), hi = Surface.three(m.get("hi"), 0, 0, 0);
        float[] places = new float[v * 3], ways = new float[v * 3], uvs = new float[v * 2], marks = new float[v * 4];
        int[] column = new int[v];
        for (int a = 0; a < 3; a++) {
            at = column(raw, at, 3, column);
            float k = (hi[a] - lo[a]) / 65535;
            for (int i = 0; i < v; i++) places[i * 3 + a] = lo[a] + column[i] * k;
        }
        int[] other = new int[v];
        at = column(raw, at, 2, column);
        at = column(raw, at, 2, other);
        for (int i = 0; i < v; i++) {
            // the ball of all ways, folded out into a square
            float x = column[i] / 2047f * 2 - 1, y = other[i] / 2047f * 2 - 1, z = 1 - Math.abs(x) - Math.abs(y);
            if (z < 0) {
                float q = x;
                x = (1 - Math.abs(y)) * (q < 0 ? -1 : 1);
                y = (1 - Math.abs(q)) * (y < 0 ? -1 : 1);
            }
            float l = (float) (1 / Math.sqrt(x * x + y * y + z * z));
            ways[i * 3] = x * l;
            ways[i * 3 + 1] = y * l;
            ways[i * 3 + 2] = z * l;
        }
        if (m.get("uv") instanceof List<?> q && q.size() == 4) {
            for (int a = 0; a < 2; a++) {
                float from = ((Number) q.get(a)).floatValue(), k = (((Number) q.get(a + 2)).floatValue() - from) / 65535;
                at = column(raw, at, 3, column);
                for (int i = 0; i < v; i++) uvs[i * 2 + a] = from + column[i] * k;
            }
        }
        for (int a = 0; a < 4; a++) {
            at = column(raw, at, 2, column);
            for (int i = 0; i < v; i++) marks[i * 4 + a] = column[i] / 255f;
        }
        int[] triangles = new int[t * 3];
        column(raw, at, v < 1 << 22 ? 3 : 4, triangles);
        for (int i : triangles) if (i < 0 || i >= v) throw new IllegalArgumentException("a triangle of \"" + Json.str(m, "name", "") + "\" has no such corner");
        return new RoomFile.Shape(Json.str(m, "name", ""), s, places, ways, uvs, marks, triangles);
    }

    /** One column of numbers: {@code bytes} runs of bytes, the low ones first, each number a step from the last. Where the next begins. */
    private static int column(byte[] raw, int at, int bytes, int[] out) {
        int n = out.length, sum = 0;
        for (int i = 0; i < n; i++) {
            int z = 0;
            for (int k = 0; k < bytes; k++) z |= (raw[at + k * n + i] & 255) << 8 * k;
            sum += z >>> 1 ^ -(z & 1);
            out[i] = sum;
        }
        return at + bytes * n;
    }
}
