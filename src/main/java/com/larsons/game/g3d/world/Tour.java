package com.larsons.game.g3d.world;

import com.larsons.game.g3d.Camera;

import java.util.List;

/**
 * A way for the camera through a room, the same every time: stops, each with what is looked at from there, and an even,
 * unhurried curve through them. The speed test takes it, so that one computer's numbers can be held against another's.
 */
public final class Tour {

    private final List<float[]> stops;

    /** The one {@code f} has, or standing where its picture was taken if it has none. */
    public Tour(RoomFile f) {
        this(f.tour.isEmpty() ? List.of(new float[]{f.stand[0], f.stand[1], f.stand[2], f.look[0], f.look[1], f.look[2]}) : f.tour);
    }

    /** Through {@code stops}, six numbers each: where, and what is looked at. */
    public Tour(List<float[]> stops) {
        this.stops = List.copyOf(stops);
    }

    /** Put {@code c} where it is {@code share} of the way along (0: the first stop, 1: the last). */
    public void at(double share, Camera c) {
        double t = Math.max(0, Math.min(1, share)) * (stops.size() - 1);
        int i = (int) Math.min(t, Math.max(0, stops.size() - 2));
        double f = t - i;
        double[] v = new double[6];
        for (int k = 0; k < 6; k++) {
            // (Catmull and Rom's curve: through every stop, as fast into it as out of it)
            double a = stop(i - 1, k), b = stop(i, k), d = stop(i + 1, k), e = stop(i + 2, k);
            v[k] = b + 0.5 * f * (d - a + f * (2 * a - 5 * b + 4 * d - e + f * (3 * (b - d) + e - a)));
        }
        c.x = v[0];
        c.y = v[1];
        c.z = v[2];
        double dx = v[3] - v[0], dy = v[4] - v[1], dz = v[5] - v[2];
        c.yaw = Math.atan2(dx, dz);
        c.pitch = Math.atan2(dy, Math.hypot(dx, dz));
    }

    private double stop(int i, int k) {
        return stops.get(Math.max(0, Math.min(stops.size() - 1, i)))[k];
    }
}
