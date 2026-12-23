package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * Something slow that a monster throws, cold fire or a stone: it flies straight, and can be stepped out of the way of. The host tells
 * everyone near when it leaves the hand, and from there on each computer knows where it is. It strikes a player where that
 * player saw it: at the moment of the host's world that was on their screen, against where they stood by then.
 */
public final class Bolt {

    /** Metres a second, half as wide as it is, and the longest it lasts, ticks. */
    public static final double SPEED = 11, WIDE = 0.16;
    static final int LONGEST = 5 * Motion.RATE;

    public final int number;
    /** Which monster threw it, and at which tick of the host's. */
    public final int from, start;
    public final double x, y, z, vx, vy, vz;
    /** After so many ticks it meets the ground. */
    public final double life;
    /** A stone, and not fire. */
    public final boolean stone;
    /** What it does to whom it strikes: the host's to know. */
    double harm;
    /** It has struck somebody. */
    boolean over;

    /** Thrown along (yaw, pitch); all of it rounded to what a packet carries. */
    private Bolt(Ground g, Ground.Feel f, int number, int from, int start, float x, float y, float z, int yaw, int pitch, boolean stone) {
        this.number = number;
        this.stone = stone;
        this.from = from;
        this.start = start;
        this.x = x;
        this.y = y;
        this.z = z;
        double[] way = new double[3];
        Hands.look(Wire.unpackAngle(yaw), Wire.unpackPitch((short) pitch), way);
        vx = way[0] * SPEED;
        vy = way[1] * SPEED;
        vz = way[2] * SPEED;
        double far = SPEED * LONGEST / Motion.RATE;
        if (g.rays.hit(x, y, z, (float) way[0], (float) way[1], (float) way[2], (float) far, f.ray)) far = f.ray.t;
        life = far / SPEED * Motion.RATE;
        packedYaw = yaw;
        packedPitch = pitch;
    }

    private final int packedYaw, packedPitch;

    static Bolt thrown(Ground g, Ground.Feel f, int number, int from, int start, double x, double y, double z, double yaw, double pitch, boolean stone) {
        return new Bolt(g, f, number & 0xFFFF, from, start, (float) x, (float) y, (float) z, Wire.packAngle(yaw), Wire.packPitch(pitch), stone);
    }

    /** Bytes {@link #write} takes. */
    static final int BYTES = 2 + 1 + 2 + 12 + 4;

    void write(Wire.Writer w) {
        w.i16(number).u8(from | (stone ? 128 : 0)).i16(start).f32((float) x).f32((float) y).f32((float) z).i16(packedYaw).i16(packedPitch);
    }

    /** {@code now}: the tick of the snapshot that told of it. */
    static Bolt read(Wire.Reader r, Ground g, Ground.Feel f, int now) {
        int number = r.u16(), from = r.u8(), start = now + (short) (r.i16() - now);
        return new Bolt(g, f, number, from & 127, start, r.f32(), r.f32(), r.f32(), r.u16(), r.i16(), (from & 128) != 0);
    }

    /** Whether it is in the air at {@code tick} (host ticks, with fractions). */
    public boolean flies(double tick) {
        return !over && tick >= start && tick <= start + life;
    }

    public double x(double tick) {
        return x + vx * (tick - start) * Motion.TICK;
    }

    public double y(double tick) {
        return y + vy * (tick - start) * Motion.TICK;
    }

    public double z(double tick) {
        return z + vz * (tick - start) * Motion.TICK;
    }

    /**
     * Whether it met a player who went from {@code a} to {@code b} while the world on their screen went from tick {@code
     * from} to {@code to}. A near miss is a miss: the player is taken a little slimmer than they are.
     */
    boolean meets(Body a, Body b, double from, double to) {
        double t0 = Math.max(from, start), t1 = Math.min(to, start + life);
        if (over || t1 < t0 || to <= from) return false;
        double k0 = (t0 - from) / (to - from), k1 = (t1 - from) / (to - from);
        double ax = x(t0) - (a.x + (b.x - a.x) * k0), ay = y(t0) - (a.y + (b.y - a.y) * k0), az = z(t0) - (a.z + (b.z - a.z) * k0);
        double bx = x(t1) - (a.x + (b.x - a.x) * k1), by = y(t1) - (a.y + (b.y - a.y) * k1), bz = z(t1) - (a.z + (b.z - a.z) * k1);
        // where on its way past them it is nearest, as seen from above; then whether its height is right there
        double dx = bx - ax, dz = bz - az, l = dx * dx + dz * dz, near = l < 1e-12 ? 0 : Math.max(0, Math.min(1, -(ax * dx + az * dz) / l));
        double px = ax + dx * near, pz = az + dz * near, r = Motion.WIDE * 0.85 + WIDE * 0.7;
        if (px * px + pz * pz > r * r) return false;
        double h = ay + (by - ay) * near;
        return h > 0 && h < b.tall() - 0.05;
    }
}
