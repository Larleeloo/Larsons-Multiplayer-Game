package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * Something that a monster throws or fires: it flies straight, and none is so fast that nobody can step out of its way. The host tells
 * everyone near when it leaves the hand, and from there on each computer knows where it is. It strikes a player where that
 * player saw it: at the moment of the host's world that was on their screen, against where they stood by then.
 */
public final class Bolt {

    /** What it is, how fast, metres a second, and half as wide as it is. */
    public enum Sort {
        /** A ghost's cold fire; a stone, or a clod of earth; a spectre's orb; and the fire of the Pale Reaper's. */
        FIRE(11, 0.16), STONE(11, 0.16), ORB(14, 0.15), COLD(12.5, 0.24),
        /** A skeleton's rifle ball, a round of a risen guard's, and one of the Iron Sexton's. */
        BALL(40, 0.05), ROUND(30, 0.05), SLUG(26, 0.09);

        public final double speed, wide;

        Sort(double speed, double wide) {
            this.speed = speed;
            this.wide = wide;
        }

        /** Whether it came out of a gun. */
        public boolean lead() {
            return this == BALL || this == ROUND || this == SLUG;
        }
    }

    private static final Sort[] SORTS = Sort.values();
    /** The longest one lasts, ticks. */
    static final int LONGEST = 5 * Motion.RATE;

    public final int number;
    /** Which monster threw it, and at which tick of the host's. */
    public final int from, start;
    public final double x, y, z, vx, vy, vz;
    /** After so many ticks it meets the ground. */
    public final double life;
    public final Sort sort;
    /** What it does to whom it strikes: the host's to know. */
    double harm;
    /** It has struck somebody. */
    boolean over;

    /** Thrown along (yaw, pitch); all of it rounded to what a packet carries. */
    private Bolt(Ground g, Ground.Feel f, int number, int from, int start, float x, float y, float z, int yaw, int pitch, Sort sort) {
        this.number = number;
        this.sort = sort;
        this.from = from;
        this.start = start;
        this.x = x;
        this.y = y;
        this.z = z;
        double[] way = new double[3];
        Hands.look(Wire.unpackAngle(yaw), Wire.unpackPitch((short) pitch), way);
        vx = way[0] * sort.speed;
        vy = way[1] * sort.speed;
        vz = way[2] * sort.speed;
        double far = sort.speed * LONGEST / Motion.RATE;
        if (g.rays.hit(x, y, z, (float) way[0], (float) way[1], (float) way[2], (float) far, f.ray)) far = f.ray.t;
        life = far / sort.speed * Motion.RATE;
        packedYaw = yaw;
        packedPitch = pitch;
    }

    private final int packedYaw, packedPitch;

    static Bolt thrown(Ground g, Ground.Feel f, int number, int from, int start, double x, double y, double z, double yaw, double pitch, Sort sort) {
        return new Bolt(g, f, number & 0xFFFF, from, start, (float) x, (float) y, (float) z, Wire.packAngle(yaw), Wire.packPitch(pitch), sort);
    }

    /** Bytes {@link #write} takes. */
    static final int BYTES = 2 + 1 + 1 + 2 + 12 + 4;

    void write(Wire.Writer w) {
        w.i16(number).u8(from).u8(sort.ordinal()).i16(start).f32((float) x).f32((float) y).f32((float) z).i16(packedYaw).i16(packedPitch);
    }

    /** {@code now}: the tick of the snapshot that told of it. */
    static Bolt read(Wire.Reader r, Ground g, Ground.Feel f, int now) {
        int number = r.u16(), from = r.u8(), sort = r.u8(), start = now + (short) (r.i16() - now);
        if (sort >= SORTS.length) throw new Wire.Malformed("a bolt of sort " + sort);
        return new Bolt(g, f, number, from, start, r.f32(), r.f32(), r.f32(), r.u16(), r.i16(), SORTS[sort]);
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
        double px = ax + dx * near, pz = az + dz * near, r = Motion.WIDE * 0.85 + sort.wide * 0.7;
        if (px * px + pz * pz > r * r) return false;
        double h = ay + (by - ay) * near;
        return h > 0 && h < b.tall() - 0.05;
    }
}
