package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.RoomFile;
import com.larsons.game.g3d.world.Tour;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.Paths;

import java.util.ArrayList;
import java.util.List;

/**
 * The way through one of the looter-shooter's test rooms: where one stands at first, and how the speed test's camera goes. The rooms that were built in the
 * workshop have theirs from there; in one that is put together out of its pieces it is the end of the way there that somebody would walk who has come in.
 */
final class TestWay {

    /** The camera goes no farther than this in a room out of pieces, metres; it looks at where it will be so many metres later, and has a stop so often. */
    static final int FAR = 46;
    private static final int AHEAD = 9, EVERY = 2;
    /** It is drawn tight so many times over, like a string, and keeps so far away from what stands beside it, metres. */
    private static final int TIGHTER = 40;
    private static final float CLEAR = 0.6f;

    /** Where one stands at first (the eyes), what one looks at from there, and how wide one sees then (degrees, side to side). */
    final double[] stand, look;
    final double across;
    final Tour tour;

    /** As the workshop says. */
    TestWay(RoomFile f) {
        stand = new double[]{f.stand[0], f.stand[1], f.stand[2]};
        look = new double[]{f.look[0], f.look[1], f.look[2]};
        across = f.across;
        tour = new Tour(f);
    }

    /**
     * In {@code room}: one stands at {@code first} (x, z, and what one looks at: x, y, z; null: where the way begins), and the way goes to ({@code to}: x, z), or,
     * if that is null or nobody gets there, to the gate that is the farthest from where a party comes in.
     */
    TestWay(Layout room, double[] first, double[] to) {
        List<double[]> line = line(room, to);
        int last = line.size() - 1 - AHEAD;
        List<float[]> stops = new ArrayList<>();
        for (int i = Math.max(last % EVERY, last - FAR); i <= last; i += EVERY) {
            double[] at = line.get(i), see = line.get(i + AHEAD);
            stops.add(new float[]{(float) at[0], (float) (at[1] + Motion.EYE), (float) at[2], (float) see[0], (float) (see[1] + Motion.EYE - 0.25), (float) see[2]});
        }
        tour = new Tour(stops);
        float[] a = stops.get(0);
        stand = first == null ? new double[]{a[0], a[1], a[2]} : new double[]{first[0], room.height(first[0], first[1]) + Motion.EYE, first[1]};
        look = first == null ? new double[]{a[3], a[4], a[5]} : new double[]{first[2], first[3], first[4]};
        across = 90;
    }

    /** That way, a place a metre, its corners cut as far as there is room for it. */
    private static List<double[]> line(Layout room, double[] to) {
        Paths paths = Paths.of(room);
        double[] s = room.starts.get(0);
        int from = paths.at(s[0], s[1], s[2]);
        List<double[]> best = List.of(), ends = new ArrayList<>();
        if (to != null) ends.add(new double[]{to[0], room.height(to[0], to[1]), to[1]});
        else for (Layout.Gate g : room.gates) ends.add(new double[]{g.x() + 1.5 * Math.sin(g.yaw()), g.y(), g.z() + 1.5 * Math.cos(g.yaw())});
        for (double[] e : ends) {
            int end = paths.at(e[0], e[1], e[2]);
            Paths.Way w = from < 0 || end < 0 ? null : paths.route(from, end, Integer.MAX_VALUE);
            if (w == null) continue;
            List<double[]> line = new ArrayList<>();
            double[] at = null;
            double over = 0;
            for (int p : w.places()) {
                double[] next = {paths.x(p), paths.y(p), paths.z(p)};
                double l = at == null ? 0 : Math.hypot(next[0] - at[0], next[2] - at[2]);
                for (; at != null && over <= l; over++) {
                    double k = over / l;
                    line.add(new double[]{at[0] + (next[0] - at[0]) * k, at[1] + (next[1] - at[1]) * k, at[2] + (next[2] - at[2]) * k});
                }
                over -= l;
                at = next;
            }
            if (line.size() > best.size()) best = line;
        }
        if (best.size() < 2 * AHEAD) {
            if (to != null) return line(room, null);
            throw new IllegalStateException("no way through " + room.site);
        }
        Bvh rays = room.ground().rays;
        for (int n = 0; n < TIGHTER; n++) {
            for (int i = 1; i < best.size() - 1; i++) {
                double[] a = best.get(i - 1), b = best.get(i), c = best.get(i + 1), mid = new double[3];
                for (int j = 0; j < 3; j++) mid[j] = (a[j] + 2 * b[j] + c[j]) / 4;
                if (clear(rays, mid) >= clear(rays, b)) best.set(i, mid);
            }
        }
        return best;
    }

    /** How far it is from somebody who stands at {@code p} to whatever is beside them, as far as that matters; less than nothing: they do not stand on anything there. */
    private static float clear(Bvh rays, double[] p) {
        Bvh.Hit hit = new Bvh.Hit();
        float x = (float) p[0], y = (float) p[1], z = (float) p[2], least = CLEAR;
        if (!rays.blocked(x, y + 0.6f, z, 0, -1, 0, 1.2f, hit)) return -1;
        for (int i = 0; i < 12; i++) {
            float dx = (float) Math.sin(i * Math.PI / 6), dz = (float) Math.cos(i * Math.PI / 6);
            for (float h : new float[]{0.6f, (float) Motion.EYE}) if (rays.hit(x, y + h, z, dx, 0, dz, least, hit)) least = hit.t;
        }
        return least;
    }
}
