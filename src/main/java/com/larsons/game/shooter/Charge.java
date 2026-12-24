package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * What a player throws or fires that is on its way for a while and then goes off: a grenade, which bounces, or a rocket. It
 * belongs to whoever let it go: it moves on by one tick with each of theirs, past the monsters where they saw them then ({@link
 * Keys#seen}), on their own computer at once and on the host in the same way. So it goes off where they saw it go off. The
 * others are told when it leaves the hand and where it went off, and work out for themselves how it gets there.
 */
public final class Charge {

    /** How fast a rocket flies and a grenade is thrown, metres a second; how far above where one looks it is thrown; and how fast it falls. */
    static final double ROCKET = 35, THROWN = 17, LIFT = 0.11, FALLS = 16;
    /** What is left of its speed after a bounce, away from what it met and along it. */
    private static final double BOUNCES = 0.42, SLIDES = 0.75;
    /** Half as thick as it is, metres. */
    static final double THICK = 0.07;
    /** After so many ticks a grenade goes off wherever it is, and a rocket that has met nothing. */
    public static final int FUSE = 84, LONGEST = 5 * Motion.RATE;
    /** How far from it a rocket and a grenade do anything, metres. */
    public static final double BLAST = 4, GRENADE = 5;
    /** Nearer than this a rocket hurts whoever fired it, metres, and so much at the most. */
    public static final double CLOSE = 10;
    static final double SELF = 50;

    /** Whose it is, and which one of theirs ({@link Body#launched}). */
    public final int who, number;
    /** Which grenade; null: a rocket. */
    public final Item item;
    /** What the rocket was loaded with. */
    public final Ammo loads;
    /** Where it is, where it was a tick ago, and how fast it goes, metres and seconds. */
    public double x, y, z, wasX, wasY, wasZ, vx, vy, vz;
    /** Where it struck, which way is out of that. */
    public double nx, ny = 1, nz;
    /** Ticks it has been on its way; and for those who only watch it, at which tick of the host's it began. */
    public int age;
    int start;
    /** How often it has met something and gone on. */
    public int bounces;
    /** It lies still. */
    private boolean lies;
    /** It has gone off, or it is known that it is about to; and whoever watches it has been told that it is on its way. */
    boolean over, told;
    /** The host's to know: what a rocket does, and whether its element takes hold harder. */
    double harm;
    boolean more;

    private Charge(int who, int number, Item item, Ammo loads, double x, double y, double z, double vx, double vy, double vz) {
        this.who = who;
        this.number = number;
        this.item = item;
        this.loads = loads;
        this.x = wasX = x;
        this.y = wasY = y;
        this.z = wasZ = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
    }

    /** {@code b} has just thrown {@code item}. */
    static Charge thrown(int who, Body b, Item item) {
        double[] way = new double[3];
        Hands.look(b.yaw, Math.min(1.5, b.pitch + LIFT), way);
        return new Charge(who, b.launched, item, Ammo.KINETIC, b.x, b.eyes(), b.z, way[0] * THROWN, way[1] * THROWN, way[2] * THROWN);
    }

    /** {@code b} has just fired a rocket along {@code way}. */
    static Charge fired(int who, Body b, double[] way) {
        return new Charge(who, b.launched, null, b.loads(), b.x, b.eyes(), b.z, way[0] * ROCKET, way[1] * ROCKET, way[2] * ROCKET);
    }

    /** From how far away it does anything, metres. */
    public double far() {
        return item == null ? BLAST : GRENADE;
    }

    /** One tick on its way, past {@code monsters} as they were at {@code seen}. Whether it goes off now. */
    boolean step(Ground g, Ground.Feel f, Trail[] monsters, double seen, Shot shot) {
        age++;
        wasX = x;
        wasY = y;
        wasZ = z;
        if (item != null && !lies) vy -= FALLS * Motion.TICK;
        double v = Math.sqrt(vx * vx + vy * vy + vz * vz), l = v * Motion.TICK;
        if (l > 1e-6) {
            double[] way = {vx / v, vy / v, vz / v};
            shot.trace(g, f, monsters, seen, x, y, z, way, l + THICK, THICK, 0);
            boolean met = shot.monster >= 0;
            if (met || shot.triangle >= 0) {
                double on = Math.max(0, Math.min(l, shot.went - (met ? 0 : THICK)));
                x += way[0] * on;
                y += way[1] * on;
                z += way[2] * on;
                nx = shot.nx;
                ny = shot.ny;
                nz = shot.nz;
                if (met || item == null) return true;
                bounce();
            } else {
                x += way[0] * l;
                y += way[1] * l;
                z += way[2] * l;
            }
        }
        // (out of the room, over a wall?)
        if (x < g.minX || x > g.maxX || z < g.minZ || z > g.maxZ || y < g.lowest - 2) return true;
        return age >= (item == null ? LONGEST : FUSE);
    }

    private void bounce() {
        double into = vx * nx + vy * ny + vz * nz;
        if (into >= 0) return;
        bounces++;
        vx = (vx - into * nx) * SLIDES - into * nx * BOUNCES;
        vy = (vy - into * ny) * SLIDES - into * ny * BOUNCES;
        vz = (vz - into * nz) * SLIDES - into * nz * BOUNCES;
        if (ny > 0.7 && vx * vx + vy * vy + vz * vz < 0.7) {
            lies = true;
            vx = vy = vz = 0;
        }
    }

    /** What is left of its harm this far from it: half of it at the edge. */
    double left(double away) {
        return away > far() ? 0 : 1 - 0.5 * away / far();
    }

    // ---- what the others are told

    /** What it is, as one number: a rocket with one of the four kinds of ammo, or one of the grenades. */
    private int what() {
        return item == null ? loads.ordinal() : 8 + item.ordinal();
    }

    void writeStart(Wire.Writer w) {
        w.u8(who).u8(number).u8(what()).i16(start).f32((float) x).f32((float) y).f32((float) z).f32((float) vx).f32((float) vy).f32((float) vz);
    }

    /** {@code now}: the tick of the snapshot that told of it. */
    static Charge readStart(Wire.Reader r, int now) {
        int who = r.u8(), number = r.u8(), what = r.u8(), start = now + (short) (r.i16() - now);
        Charge c = new Charge(who, number, what < 8 ? null : Item.of(what - 8), Ammo.of(what), r.f32(), r.f32(), r.f32(), r.f32(), r.f32(), r.f32());
        c.start = start;
        return c;
    }

    void writeEnd(Wire.Writer w, int tick) {
        w.u8(who).u8(number).u8(what()).i16(tick).f32((float) x).f32((float) y).f32((float) z).u8((int) Math.round(nx * 127)).u8((int) Math.round(ny * 127)).u8((int) Math.round(nz * 127));
    }

    /** ... where it goes off, and when ({@link #start}). */
    static Charge readEnd(Wire.Reader r, int now) {
        int who = r.u8(), number = r.u8(), what = r.u8(), at = now + (short) (r.i16() - now);
        Charge c = new Charge(who, number, what < 8 ? null : Item.of(what - 8), Ammo.of(what), r.f32(), r.f32(), r.f32(), 0, 0, 0);
        c.nx = r.i8() / 127.0;
        c.ny = r.i8() / 127.0;
        c.nz = r.i8() / 127.0;
        c.start = at;
        return c;
    }
}
