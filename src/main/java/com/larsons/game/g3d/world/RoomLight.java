package com.larsons.game.g3d.world;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The light in a room that comes from no lamp but from everything the lamps shine on: a candle's glow off the wall
 * beside it, the cold light that spreads from where the moon falls. It is worked out once, by sending rays through the
 * room - from a grid of points about a step apart, each keeping how bright it is there and from which side - and looked
 * up by the shader for a thousandth of what the rays cost. With it, for every corner of every shape, how open it
 * lies: the dirt gathers in what is hemmed in, and little light gets there.
 *
 * <p>The faint light of lamps far off can be kept here too ({@link #far}), so that a surface needs to look only at the few lamps
 * that matter most to it: for a card that is most of the work in a room full of candles.
 *
 * <p>Working it out takes seconds, so it is done when the room is made ({@link com.larsons.game.tools.RoomLightTool})
 * and kept in {@code <room>.light} beside it. A room without one, or changed since, is worked out as it loads, with fewer
 * rays.
 */
public final class RoomLight {

    /** How carefully to work it out: rays from each corner and each grid point, from there to each lamp, the grid's step (at least), how often light bounces. */
    public record Care(int cornerRays, int gridRays, int lampRays, float step, int bounces) {
        /** Good enough to load with. */
        public static final Care QUICK = new Care(12, 96, 4, 1.0f, 2);
        /** For the file that is kept. */
        public static final Care FULL = new Care(96, 1024, 24, 0.75f, 2);
    }

    private static final int FORMAT = 7;
    /** How much stronger than the faintest that counts a lamp's light may be and still be kept here: a grid for each ({@link Quality#nearer}). */
    static final int[] NEARER = {1, 4, 8, 16};
    /** How near things make a corner dirty, and how near they keep light away. */
    private static final float NEAR_BY = 0.5f, ALL_TOLD = 1.6f;

    /** Two bytes a corner, shape after shape: how open within {@link #NEAR_BY}, and within {@link #ALL_TOLD}. */
    final byte[] open;
    /** The grid: its first point, its steps, how many points each way. */
    final float[] from, step;
    final int nx, ny, nz;
    /**
     * Twelve numbers a point (x fastest, then y, then z): for red, green and blue the light from all round, and how much
     * more of it comes from +x, +y and +z.
     */
    final float[] grid;
    /** The same for the lamps' own light: all that is missing where they reach only as far as each of {@link #NEARER} says. */
    final float[][] far;
    /** What it was worked out from ({@link #mark}). */
    final long made;

    private RoomLight(byte[] open, float[] from, float[] step, int nx, int ny, int nz, float[] grid, float[][] far, long made) {
        this.open = open;
        this.from = from;
        this.step = step;
        this.nx = nx;
        this.ny = ny;
        this.nz = nz;
        this.grid = grid;
        this.far = far;
        this.made = made;
    }

    /** All that a surface asks for in one: with the light of lamps that reach only as far as {@code nearer} lets them ({@link Lamp#nearer}). */
    float[] all(int nearer) {
        for (int i = 0; i < NEARER.length; i++) {
            if (NEARER[i] != nearer) continue;
            float[] sum = grid.clone();
            for (int k = 0; k < sum.length; k++) sum[k] += far[i][k];
            return sum;
        }
        return grid;
    }

    /**
     * What lights the air at each point, from all sides at once (three numbers a point): for the fog, which has no side. Under a
     * roof all there is; out of doors only what the lamps send there, for the fog's own colour has the sky's light already.
     */
    float[] air(int nearer, boolean inside) {
        float[] all = inside ? all(nearer) : null, out = new float[nx * ny * nz * 3];
        for (int i = 0; i < NEARER.length && !inside; i++) if (NEARER[i] == nearer) all = far[i];
        for (int k = 0; k < out.length && all != null; k++) out[k] = Math.max(0, all[k * 4]);
        return out;
    }

    // ------------------------------------------------------------------------------------------------ on disk

    /** The one kept for {@code f} in {@code folder}, or null when there is none that fits. */
    static RoomLight read(Path folder, RoomFile f) {
        Path p = folder.resolve(f.name + ".light");
        if (!Files.isRegularFile(p)) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(p)), 1 << 16))) {
            if (in.readInt() != FORMAT) return null;
            long made = in.readLong();
            if (made != mark(f)) return null;
            byte[] open = new byte[in.readInt()];
            in.readFully(open);
            float[] from = new float[3], step = new float[3];
            for (int i = 0; i < 3; i++) from[i] = in.readFloat();
            for (int i = 0; i < 3; i++) step[i] = in.readFloat();
            int nx = in.readInt(), ny = in.readInt(), nz = in.readInt();
            float[][] grids = new float[1 + NEARER.length][nx * ny * nz * 12];
            for (float[] g : grids) for (int i = 0; i < g.length; i++) g[i] = Float.float16ToFloat(in.readShort());
            return new RoomLight(open, from, step, nx, ny, nz, grids[0], Arrays.copyOfRange(grids, 1, grids.length), made);
        } catch (IOException e) {
            System.out.println("[world] " + p + " cannot be read (" + e.getMessage() + "): working the light out again");
            return null;
        }
    }

    void write(Path file) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file)), 1 << 16))) {
            out.writeInt(FORMAT);
            out.writeLong(made);
            out.writeInt(open.length);
            out.write(open);
            for (float v : from) out.writeFloat(v);
            for (float v : step) out.writeFloat(v);
            out.writeInt(nx);
            out.writeInt(ny);
            out.writeInt(nz);
            for (float v : grid) out.writeShort(Float.floatToFloat16(v));
            for (float[] g : far) for (float v : g) out.writeShort(Float.floatToFloat16(v));
        }
    }

    /** A number that changes when anything the light depends on does: the shapes, the surfaces, the lamps. */
    static long mark(RoomFile f) {
        long h = 1125899906842597L;
        for (RoomFile.Shape s : f.shapes) {
            h = h * 31 + s.surface.name.hashCode();
            for (int i = 0; i < s.places.length; i += 7) h = h * 31 + Float.floatToIntBits(s.places[i]);
            h = h * 31 + s.triangles.length;
        }
        for (RoomFile.Lamp l : f.lamps) h = mark(mark(mark(h, l.x(), l.y(), l.z(), l.watts(), l.size()), l.colour()), l.to()) * 31 + l.kind().hashCode();
        h = mark(mark(mark(h, f.sky.colour()), f.sky.toward()), f.sky.size(), f.sky.strength(), f.faint);
        if (f.sky.lights() != 1) h = mark(h, f.sky.lights());
        if (f.bounce != 1) h = mark(h, f.bounce);
        if (f.beam != null) h = mark(mark(mark(mark(h, f.beam.from()), f.beam.to()), f.beam.colour()), f.beam.watts(), f.beam.cone());
        if (f.moon != null) h = mark(mark(mark(h, f.moon.toward()), f.moon.colour()), f.moon.power());
        if (f.area != null) h = mark(mark(mark(h, f.area.from()), f.area.to()), f.area.step());
        for (Surface s : f.surfaces.values()) h = mark(mark(mark(mark(h, s.tint), s.colour), s.glow), s.wet, s.grime, s.low, s.shine);
        return h;
    }

    private static long mark(long h, float... all) {
        if (all != null) for (float v : all) h = h * 31 + Float.floatToIntBits(v);
        return h;
    }

    // ------------------------------------------------------------------------------------------------ working it out

    /**
     * Work it out for {@code room}: {@code colour} gives each texture's own colour as light (linear), by name.
     */
    static RoomLight of(RoomFile room, Sky sky, Bvh rays, float[] places, int[] triangles, List<Lamp> lamps,
                        Map<String, float[]> colour, Care care) {
        byte[] open = open(room, rays, care.cornerRays);
        return new RoomLightMaker(room, sky, rays, places, triangles, lamps, colour, care, open).make(mark(room));
    }

    /**
     * ... for a room of which {@code plain} is all there is to work it out from: a few large triangles in the place of what is seen of it. None
     * of those lies more open than another.
     */
    static RoomLight plain(RoomFile plain, Sky sky, List<Lamp> lamps, Map<String, float[]> colour, Care care) {
        int nv = 0, nt = 0;
        for (RoomFile.Shape s : plain.shapes) {
            nv += s.places.length;
            nt += s.triangles.length;
        }
        float[] places = new float[nv];
        int[] triangles = new int[nt];
        int v = 0, t = 0;
        for (RoomFile.Shape s : plain.shapes) {
            System.arraycopy(s.places, 0, places, v, s.places.length);
            for (int i : s.triangles) triangles[t++] = i + v / 3;
            v += s.places.length;
        }
        byte[] open = new byte[nv / 3 * 2];
        Arrays.fill(open, (byte) 205);
        Bvh rays = Bvh.of(places, triangles);
        return new RoomLightMaker(plain, sky, rays, places, triangles, outside(lamps, rays), colour, care, open).make(0);
    }

    /** How deep a lamp that shines one way may stand in a wall or over a roof, metres. */
    private static final float WITHIN = 1.4f;

    /**
     * The same lamps; but one that shines in through a window, or through a hole in the roof, stands in the midst of a plain wall, which has
     * neither: it is taken out of that on the side that it shines to.
     */
    private static List<Lamp> outside(List<Lamp> lamps, Rays rays) {
        List<Lamp> out = new ArrayList<>(lamps.size());
        Bvh.Hit h = new Bvh.Hit();
        for (Lamp l : lamps) {
            if (!l.aimed()) {
                out.add(l);
                continue;
            }
            float on = 0;
            while (on < WITHIN && rays.hit(l.x + l.wayX * on, l.y + l.wayY * on, l.z + l.wayZ * on, l.wayX, l.wayY, l.wayZ, WITHIN - on, h)) on += h.t + 0.03f;
            out.add(on == 0 ? l : l.moved(l.x + l.wayX * on, l.y + l.wayY * on, l.z + l.wayZ * on));
        }
        return out;
    }

    /** What {@link RoomLightMaker} comes to. */
    static RoomLight made(byte[] open, float[] from, float[] step, int[] n, float[] grid, float[][] far, long mark) {
        return new RoomLight(open, from, step, n[0], n[1], n[2], grid, far, mark);
    }

    /** How open every corner lies ({@link #open}). */
    static byte[] open(RoomFile room, Rays rays, int count) {
        List<byte[]> out = new ArrayList<>();
        int all = 0;
        for (RoomFile.Shape s : room.shapes) {
            byte[] o = open(s, rays, count);
            out.add(o);
            all += o.length;
        }
        byte[] one = new byte[all];
        int at = 0;
        for (byte[] o : out) {
            System.arraycopy(o, 0, one, at, o.length);
            at += o.length;
        }
        return one;
    }

    /**
     * A few millimetres from each corner into the faces it belongs to. A floor that ends exactly where a wall stands has its
     * last corners in the wall's own plane, where a ray that starts would never meet it.
     */
    private static float[] inward(RoomFile.Shape s, int[] same, int corners) {
        float[] in = new float[corners * 3];
        float[] shortest = new float[corners];
        Arrays.fill(shortest, Float.MAX_VALUE);
        for (int t = 0; t < s.triangles.length; t += 3) {
            for (int k = 0; k < 3; k++) {
                int i = s.triangles[t + k], j = same[i];
                double l = 0;
                float[] d = new float[3];
                for (int a = 0; a < 3; a++) {
                    d[a] = (s.places[s.triangles[t] * 3 + a] + s.places[s.triangles[t + 1] * 3 + a] + s.places[s.triangles[t + 2] * 3 + a]) / 3 - s.places[i * 3 + a];
                    l += d[a] * d[a];
                }
                l = Math.sqrt(l);
                if (l < 1e-6) continue;
                for (int a = 0; a < 3; a++) in[j * 3 + a] += (float) (d[a] / l);
                shortest[j] = (float) Math.min(shortest[j], l);
            }
        }
        for (int j = 0; j < corners; j++) {
            double l = Math.sqrt(in[j * 3] * in[j * 3] + in[j * 3 + 1] * in[j * 3 + 1] + in[j * 3 + 2] * in[j * 3 + 2]);
            float by = l < 0.2 ? 0 : (float) (Math.min(0.004, shortest[j] * 0.3) / l);
            for (int a = 0; a < 3; a++) in[j * 3 + a] *= by;
        }
        return in;
    }

    static byte[] open(RoomFile.Shape s, Rays rays, int count) {
        return open(s, rays, count, Integer.MAX_VALUE);
    }

    /** ... where the triangles from {@code solid} on are those of things that are solid all through: whoever sees one from behind is in it. */
    static byte[] open(RoomFile.Shape s, Rays rays, int count, int solid) {
        int n = s.corners();
        // corners that lie in the same place and face the same way have the same answer
        Map<Long, Integer> seen = new HashMap<>(n * 2);
        int[] same = new int[n], first = new int[n];
        int m = 0;
        for (int i = 0; i < n; i++) {
            long k = 17;
            for (int a = 0; a < 3; a++) k = k * 1_000_003 + Math.round(s.places[i * 3 + a] * 2000);
            for (int a = 0; a < 3; a++) k = k * 1_000_003 + Math.round(s.ways[i * 3 + a] * 40);
            Integer was = seen.putIfAbsent(k, m);
            if (was == null) first[m++] = i;
            same[i] = was == null ? m - 1 : was;
        }
        float[] in = inward(s, same, m);
        float[] near = new float[m], far = new float[m];
        int blocks = Math.max(1, m / 256);
        int most = m;
        IntStream.range(0, blocks).parallel().forEach(b -> {
            Bvh.Hit h = new Bvh.Hit();
            SplittableRandom r = new SplittableRandom(b * 7919L + 5);
            for (int j = (int) ((long) most * b / blocks); j < (int) ((long) most * (b + 1) / blocks); j++) {
                int i = first[j];
                float nx = s.ways[i * 3], ny = s.ways[i * 3 + 1], nz = s.ways[i * 3 + 2];
                float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (l < 1e-6f) {
                    near[j] = far[j] = 1;
                    continue;
                }
                nx /= l;
                ny /= l;
                nz /= l;
                float ox = s.places[i * 3] + nx * 0.004f + in[j * 3], oy = s.places[i * 3 + 1] + ny * 0.004f + in[j * 3 + 1], oz = s.places[i * 3 + 2] + nz * 0.004f + in[j * 3 + 2];
                // two directions across
                float tx = Math.abs(nx) > 0.6f ? 0 : 1, ty = 1 - tx, ux = -nz * ty, uy = nz * tx, uz = nx * ty - ny * tx;
                float ul = (float) (1 / Math.sqrt(ux * ux + uy * uy + uz * uz));
                ux *= ul;
                uy *= ul;
                uz *= ul;
                float vx = ny * uz - nz * uy, vy = nz * ux - nx * uz, vz = nx * uy - ny * ux;
                double turn = r.nextDouble();
                float sn = 0, sf = 0;
                int inside = 0;
                for (int k = 0; k < count; k++) {
                    double q = (k + r.nextDouble()) / count, a = 2 * Math.PI * ((k * 0.61803398875 + turn) % 1), rad = Math.sqrt(q);
                    float x = (float) (rad * Math.cos(a)), y = (float) (rad * Math.sin(a)), z = (float) Math.sqrt(Math.max(0, 1 - q));
                    float dx = x * ux + y * vx + z * nx, dy = x * uy + y * vy + z * ny, dz = x * uz + y * vz + z * nz;
                    if (!rays.hit(ox, oy, oz, dx, dy, dz, ALL_TOLD, h)) {
                        sn++;
                        sf++;
                        continue;
                    }
                    if (h.back && (h.t < NEAR_BY || h.triangle >= solid)) inside++;
                    if (h.t >= NEAR_BY) sn++;
                    sf += h.t / ALL_TOLD;
                }
                boolean buried = inside * 2 > count;
                near[j] = buried ? -1 : sn / count;
                far[j] = buried ? -1 : sf / count;
            }
        });
        // a corner buried in something else says nothing of the face that comes out of it: it takes its neighbours' answer
        for (int pass = 0; pass < 6; pass++) {
            float[] a = new float[m], b = new float[m];
            int[] c = new int[m];
            boolean any = false;
            for (int t = 0; t < s.triangles.length; t += 3) {
                for (int k = 0; k < 3; k++) {
                    int i = same[s.triangles[t + k]];
                    if (near[i] >= 0) continue;
                    any = true;
                    for (int q = 1; q < 3; q++) {
                        int j = same[s.triangles[t + (k + q) % 3]];
                        if (near[j] < 0) continue;
                        a[i] += near[j];
                        b[i] += far[j];
                        c[i]++;
                    }
                }
            }
            if (!any) break;
            for (int i = 0; i < m; i++) {
                if (near[i] < 0 && c[i] > 0) {
                    near[i] = a[i] / c[i] * 0.6f;
                    far[i] = b[i] / c[i] * 0.6f;
                }
            }
        }
        byte[] out = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            out[i * 2] = (byte) Math.round(Math.max(0, near[same[i]]) * 255);
            out[i * 2 + 1] = (byte) Math.round(Math.max(0, far[same[i]]) * 255);
        }
        return out;
    }
}
