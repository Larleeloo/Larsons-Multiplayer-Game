package com.larsons.game.g3d.world;

import java.util.Arrays;
import java.util.List;

/**
 * What a piece of a thing looks like from its left side, flat: how much of each little square it covers, how bright it is there
 * and how near. So a thing put together from pieces can be shown as a symbol of itself ({@link Pieces#side}, {@link #laid}): what each piece looks like
 * is found out once, as it is read, and laying some of them over each other takes no time.
 */
public final class Outline {

    /** Light falls on it from above and from behind whoever looks at it. */
    private static final double LX = 0.60, LY = 0.74, LZ = 0.30;
    /** So many looks a square each way. */
    private static final int FINE = 4;

    /** Its first square, left and top, counted from where the piece's own middle is, and how many there are. */
    private final int left, top, wide, high;
    private final float[] cover, tone, near;

    private Outline(int left, int top, int wide, int high) {
        this.left = left;
        this.top = top;
        this.wide = wide;
        this.high = high;
        cover = new float[wide * high];
        tone = new float[wide * high];
        near = new float[wide * high];
    }

    /** {@code shapes}, {@code scale} squares to a metre; what lies ahead is on the left. */
    static Outline of(List<RoomFile.Shape> shapes, double scale) {
        // (one looks through glass at what is in it)
        shapes = shapes.stream().filter(s -> !s.surface.glass).toList();
        double l = 1e9, r = -1e9, t = 1e9, b = -1e9;
        for (RoomFile.Shape s : shapes) {
            for (int i = 0; i < s.places.length; i += 3) {
                l = Math.min(l, -s.places[i + 2]);
                r = Math.max(r, -s.places[i + 2]);
                t = Math.min(t, -s.places[i + 1]);
                b = Math.max(b, -s.places[i + 1]);
            }
        }
        if (l > r) return new Outline(0, 0, 0, 0);
        int left = (int) Math.floor(l * scale), top = (int) Math.floor(t * scale);
        Outline o = new Outline(left, top, (int) Math.floor(r * scale) - left + 1, (int) Math.floor(b * scale) - top + 1);
        int w = o.wide * FINE, h = o.high * FINE;
        float[] deep = new float[w * h], bright = new float[w * h];
        Arrays.fill(deep, -1e9f);
        double k = scale * FINE;
        for (RoomFile.Shape s : shapes) for (int i = 0; i < s.triangles.length; i += 3) o.draw(s, i, k, w, h, deep, bright);
        for (int y = 0; y < o.high; y++) {
            for (int x = 0; x < o.wide; x++) {
                float n = 0, sum = 0, most = -1e9f;
                for (int j = 0; j < FINE; j++) {
                    for (int i = 0; i < FINE; i++) {
                        int at = (y * FINE + j) * w + x * FINE + i;
                        if (deep[at] < -1e8f) continue;
                        n++;
                        sum += bright[at];
                        most = Math.max(most, deep[at]);
                    }
                }
                int at = y * o.wide + x;
                o.cover[at] = n / (FINE * FINE);
                o.tone[at] = n == 0 ? 0 : sum / n;
                o.near[at] = most;
            }
        }
        return o;
    }

    /** One triangle, each look at the middle of its share of a square. */
    private void draw(RoomFile.Shape s, int i, double k, int w, int h, float[] deep, float[] bright) {
        int a = s.triangles[i] * 3, b = s.triangles[i + 1] * 3, c = s.triangles[i + 2] * 3;
        double ax = -s.places[a + 2] * k - left * FINE, ay = -s.places[a + 1] * k - top * FINE, bx = -s.places[b + 2] * k - left * FINE, by = -s.places[b + 1] * k - top * FINE;
        double cx = -s.places[c + 2] * k - left * FINE, cy = -s.places[c + 1] * k - top * FINE, area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        if (Math.abs(area) < 1e-9) return;
        float light = light(s, a, b, c);
        int x0 = Math.max(0, (int) Math.floor(Math.min(ax, Math.min(bx, cx)))), x1 = Math.min(w - 1, (int) Math.ceil(Math.max(ax, Math.max(bx, cx))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(ay, Math.min(by, cy)))), y1 = Math.min(h - 1, (int) Math.ceil(Math.max(ay, Math.max(by, cy))));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                double px = x + 0.5, py = y + 0.5;
                double u = ((bx - px) * (cy - py) - (by - py) * (cx - px)) / area, v = ((cx - px) * (ay - py) - (cy - py) * (ax - px)) / area, q = 1 - u - v;
                if (u < 0 || v < 0 || q < 0) continue;
                float d = (float) (u * s.places[a] + v * s.places[b] + q * s.places[c]);
                int at = y * w + x;
                if (d <= deep[at]) continue;
                deep[at] = d;
                bright[at] = light;
            }
        }
    }

    /** How bright that triangle is: what shines is brightest, brass brighter than iron and wood. */
    private static float light(RoomFile.Shape s, int a, int b, int c) {
        if (s.surface.dyed) return 1;
        double x = s.ways[a] + s.ways[b] + s.ways[c], y = s.ways[a + 1] + s.ways[b + 1] + s.ways[c + 1], z = s.ways[a + 2] + s.ways[b + 2] + s.ways[c + 2];
        double l = Math.max(1e-6, Math.sqrt(x * x + y * y + z * z)), side = x < 0 ? -1 : 1, lit = Math.max(0, side * (x * LX + y * LY + z * LZ) / l);
        return (float) (("brass".equals(s.surface.texture) ? 0.92 : 0.70) * (0.60 + 0.40 * lit));
    }

    /** A picture of white, more or less bright, on nothing: {@code argb} row by row from the top. */
    public record Picture(int wide, int high, int[] argb) {}

    /** Some of them laid over each other, the nearest in front. {@code at}: where the middle of each is, metres to the left, up and ahead (null: at nought). */
    static Picture laid(List<Outline> some, List<double[]> at, double scale) {
        int l = Integer.MAX_VALUE, t = Integer.MAX_VALUE, r = Integer.MIN_VALUE, b = Integer.MIN_VALUE;
        int[] dx = new int[some.size()], dy = new int[some.size()];
        for (int i = 0; i < some.size(); i++) {
            Outline o = some.get(i);
            double[] p = at.get(i);
            dx[i] = o.left + (p == null ? 0 : (int) Math.round(-p[2] * scale));
            dy[i] = o.top + (p == null ? 0 : (int) Math.round(-p[1] * scale));
            if (o.wide == 0) continue;
            l = Math.min(l, dx[i]);
            t = Math.min(t, dy[i]);
            r = Math.max(r, dx[i] + o.wide);
            b = Math.max(b, dy[i] + o.high);
        }
        if (l > r) return new Picture(1, 1, new int[1]);
        // (a margin of nothing, so that its edge stays soft where it is made smaller)
        int w = r - l + 4, h = b - t + 4;
        int[] argb = new int[w * h];
        float[][] all = new float[some.size()][];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int n = 0;
                for (int i = 0; i < some.size(); i++) {
                    Outline o = some.get(i);
                    int ox = x - 2 + l - dx[i], oy = y - 2 + t - dy[i];
                    if (ox < 0 || oy < 0 || ox >= o.wide || oy >= o.high) continue;
                    int k = oy * o.wide + ox;
                    if (o.cover[k] > 0) all[n++] = new float[]{o.near[k] + (at.get(i) == null ? 0 : (float) at.get(i)[0]), o.cover[k], o.tone[k]};
                }
                if (n == 0) continue;
                Arrays.sort(all, 0, n, (p, q) -> Float.compare(q[0], p[0]));
                float a = 0, c = 0;
                for (int i = 0; i < n; i++) {
                    float part = (1 - a) * all[i][1];
                    c += part * all[i][2];
                    a += part;
                }
                int v = Math.min(255, Math.round(255 * c / a));
                argb[y * w + x] = Math.min(255, Math.round(255 * a)) << 24 | v << 16 | v << 8 | v;
            }
        }
        return new Picture(w, h, argb);
    }
}
