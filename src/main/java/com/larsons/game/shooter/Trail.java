package com.larsons.game.shooter;

/**
 * Where one thing has been this last while, as the host's snapshots told it. What a player sees of the others is always a
 * moment ago, between two snapshots ({@link Clock}); and what they shot at is looked up at that same moment. The host
 * keeps the same trails of its monsters, out of the same rounded numbers, so that both find the thing in the same place to
 * the last bit.
 *
 * <p>Times are sixteenths of a host tick.
 */
public final class Trail {

    /** Where it was, which way it faced, and what else was said of it ({@code is}); its speed then, metres a second. */
    public static final class Spot {
        public double x, y, z, yaw, pitch, vx, vy, vz;
        public int is;
        /** How far past the last thing heard this is, ticks (0: not at all). */
        public double late;
    }

    /** A tick in these times. */
    public static final int TICK = 16;
    /** How many places are kept: two seconds of them at 30 snapshots a second. */
    private static final int KEPT = 64;
    /** Past the last word of it, it is carried on for so long. */
    private static final double CARRIED = 6 * TICK;

    private final int[] when = new int[KEPT], is = new int[KEPT];
    private final double[] x = new double[KEPT], y = new double[KEPT], z = new double[KEPT];
    private final double[] yaw = new double[KEPT], pitch = new double[KEPT];
    /** It was not on its way here from the place before: it came into the world, or was put there. */
    private final boolean[] anew = new boolean[KEPT];
    /** The newest one's place in the ring, how many there are, and until when it is known to have stayed there. */
    private int newest = -1, count, until;

    /** Nothing is known of it any more. */
    public void clear() {
        newest = -1;
        count = 0;
    }

    public boolean empty() {
        return count == 0;
    }

    /** What was last said of it (0: nothing). */
    public int lastIs() {
        return count == 0 ? 0 : is[newest];
    }

    /** How far, over the ground, (x, z) is from where it was last. */
    double far(double x, double z) {
        return count == 0 ? 0 : Math.hypot(x - this.x[newest], z - this.z[newest]);
    }

    /**
     * At {@code time} it was at (x, y, z). What is said last counts: dated earlier than what is known already (each player's
     * time runs a little differently), it is taken for just after that. Else whoever left would stand there for ever.
     */
    public void add(int time, double x, double y, double z, double yaw, double pitch, int is, boolean anew) {
        if (count > 0) {
            if (time - when[newest] <= 0) time = when[newest] + 1;
            int o = newest, still = Math.min(until, time - TICK);
            // (it stood still until then)
            if (!anew && still - when[o] > 0) put(still, this.x[o], this.y[o], this.z[o], this.yaw[o], this.pitch[o], this.is[o], false);
        }
        put(time, x, y, z, yaw, pitch, is, anew || count == 0);
    }

    private void put(int time, double x, double y, double z, double yaw, double pitch, int is, boolean anew) {
        newest = (newest + 1) % KEPT;
        count = Math.min(KEPT, count + 1);
        when[newest] = until = time;
        this.x[newest] = x;
        this.y[newest] = y;
        this.z[newest] = z;
        this.yaw[newest] = yaw;
        this.pitch[newest] = pitch;
        this.is[newest] = is;
        this.anew[newest] = anew;
    }

    /** At {@code time} it was still as last heard. */
    public void rest(int time) {
        if (count > 0 && time - until > 0) until = time;
    }

    /** Where it was at {@code time}. False: nothing is known of it so long ago. */
    public boolean at(double time, Spot out) {
        if (count == 0) return false;
        int b = -1, a = newest;
        for (int i = 0; i < count; i++) {
            if (when[a] <= time) {
                fill(a, b, time, out);
                return true;
            }
            b = a;
            a = (a + KEPT - 1) % KEPT;
        }
        return false;
    }

    /** Between place {@code a} and the next ({@code b}; -1: there is none). */
    private void fill(int a, int b, double time, Spot out) {
        out.is = is[a];
        out.late = 0;
        if (b < 0) {
            out.x = x[a];
            out.y = y[a];
            out.z = z[a];
            out.yaw = yaw[a];
            out.pitch = pitch[a];
            out.vx = out.vy = out.vz = 0;
            double past = time - until;
            int before = (a + KEPT - 1) % KEPT;
            if (until != when[a] || past <= 0) return;
            out.late = past / TICK;
            if (count < 2 || anew[a]) return;
            // nothing newer has come: on as it went
            double k = 1.0 / (when[a] - when[before]), on = Math.min(past, CARRIED) * k, s = k * TICK * Motion.RATE;
            out.vx = (x[a] - x[before]) * s;
            out.vy = (y[a] - y[before]) * s;
            out.vz = (z[a] - z[before]) * s;
            out.x += (x[a] - x[before]) * on;
            out.y += (y[a] - y[before]) * on;
            out.z += (z[a] - z[before]) * on;
            return;
        }
        double k = 1.0 / (when[b] - when[a]), t = anew[b] ? 0 : (time - when[a]) * k, s = anew[b] ? 0 : k * TICK * Motion.RATE;
        out.x = x[a] + (x[b] - x[a]) * t;
        out.y = y[a] + (y[b] - y[a]) * t;
        out.z = z[a] + (z[b] - z[a]) * t;
        out.vx = (x[b] - x[a]) * s;
        out.vy = (y[b] - y[a]) * s;
        out.vz = (z[b] - z[a]) * s;
        out.yaw = yaw[a] + Math.IEEEremainder(yaw[b] - yaw[a], 2 * Math.PI) * t;
        out.pitch = pitch[a] + (pitch[b] - pitch[a]) * t;
    }
}
