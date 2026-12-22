package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * A player of the looter-shooter as {@link Motion} moves them: where they are, how fast, what they are in the middle of,
 * and what their hands are doing ({@link Hands}). The host's is the true one; the player's own computer works out the
 * same one ahead of it, so all that the next tick depends on is in here and travels exactly ({@link #round}).
 */
public final class Body {

    /** The feet, metres, y up, and how fast they go, metres a second. */
    public double x, y, z, vx, vy, vz;
    public float yaw, pitch;
    /** Standing on something; crouched; sprinting. */
    public boolean ground = true, crouching, sprinting;
    /** Ticks in the air (at most 255); past {@link Motion#LATE} it is too late to jump off what one stood on. */
    public int air;
    /** Ticks of a slide that are left (0: not sliding; 1: slowing down), of a dash, and how many dashes until the ground. */
    public int slide, dash, dashes = 1;
    /** Ticks ago a jump and a crouch were asked for still count. */
    public int leap, duck;
    /** Ticks in the air that led nowhere: wedged between two slopes. */
    public int stuck;
    /** The height at which one last stood. */
    public double stood;
    /** Pulling oneself up: which tick of how many, from where, to where. */
    public int climb, climbs;
    public double fromX, fromY, fromZ, toX, toY, toZ;
    /** The buttons of the last input. */
    public int buttons;
    /**
     * The eyes: how high above the feet, how far the feet they go by are from the true ones, and how fast those rise.
     * Stairs and rubble lift the feet at once and the eyes smoothly; a shot leaves from where the eyes are, so they are
     * worked out here rather than by whoever draws.
     */
    public double high = Motion.EYE, lift, rise;

    // the hands ({@link Hands})
    /** The gun in hand; ticks until it is up after a change; how far it is raised to the eye (0 to 255); ticks until it can fire again. */
    public int gun, change, raised, wait;
    /** Shots fired so far (16 bits of it), and ticks until the next shove. */
    public int shots, shove;

    public Body() {}

    public Body(Body o) {
        set(o);
    }

    public Body set(Body o) {
        x = o.x;
        y = o.y;
        z = o.z;
        vx = o.vx;
        vy = o.vy;
        vz = o.vz;
        yaw = o.yaw;
        pitch = o.pitch;
        ground = o.ground;
        crouching = o.crouching;
        sprinting = o.sprinting;
        air = o.air;
        slide = o.slide;
        dash = o.dash;
        dashes = o.dashes;
        leap = o.leap;
        duck = o.duck;
        stuck = o.stuck;
        stood = o.stood;
        climb = o.climb;
        climbs = o.climbs;
        fromX = o.fromX;
        fromY = o.fromY;
        fromZ = o.fromZ;
        toX = o.toX;
        toY = o.toY;
        toZ = o.toZ;
        buttons = o.buttons;
        high = o.high;
        lift = o.lift;
        rise = o.rise;
        gun = o.gun;
        change = o.change;
        raised = o.raised;
        wait = o.wait;
        shots = o.shots;
        shove = o.shove;
        return this;
    }

    /** Stand still at (x, y, z), looking along {@code yaw}: come into the room, or back into it. */
    public Body stand(double x, double y, double z, double yaw) {
        this.x = x;
        this.y = stood = y;
        this.z = z;
        vx = vy = vz = 0;
        this.yaw = (float) yaw;
        pitch = 0;
        ground = true;
        crouching = sprinting = false;
        air = slide = dash = leap = duck = stuck = climb = climbs = 0;
        dashes = 1;
        high = Motion.EYE;
        lift = rise = 0;
        return round();
    }

    /** How tall they are just now, metres. */
    public double tall() {
        return crouching ? Motion.LOW : Motion.TALL;
    }

    /** The height of their eyes in the room. */
    public double eyes() {
        return y + lift + high;
    }

    /** Speed over the ground, metres a second. */
    public double speed() {
        return Math.sqrt(vx * vx + vz * vz);
    }

    /** How far their gun is raised to the eye, 0 to 1. */
    public double aim() {
        return raised / 255.0;
    }

    public double distance(Body o) {
        double dx = x - o.x, dy = y - o.y, dz = z - o.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static final int GROUND = 1, CROUCHING = 2, SPRINTING = 4, CLIMBING = 8;

    /** Round to what a packet carries: whoever goes on from here, goes on from the same numbers. */
    public Body round() {
        x = (float) x;
        y = (float) y;
        z = (float) z;
        vx = (float) vx;
        vy = (float) vy;
        vz = (float) vz;
        stood = (float) stood;
        high = (float) high;
        lift = (float) lift;
        rise = (float) rise;
        fromX = (float) fromX;
        fromY = (float) fromY;
        fromZ = (float) fromZ;
        toX = (float) toX;
        toY = (float) toY;
        toZ = (float) toZ;
        yaw = (float) Wire.unpackAngle(Wire.packAngle(yaw));
        pitch = (float) Wire.unpackPitch((short) Wire.packPitch(pitch));
        return this;
    }

    public void write(Wire.Writer w) {
        w.f32((float) x).f32((float) y).f32((float) z).f32((float) vx).f32((float) vy).f32((float) vz).f32((float) stood);
        w.f32((float) high).f32((float) lift).f32((float) rise);
        w.i16(Wire.packAngle(yaw)).i16(Wire.packPitch(pitch));
        w.u8((ground ? GROUND : 0) | (crouching ? CROUCHING : 0) | (sprinting ? SPRINTING : 0) | (climb > 0 ? CLIMBING : 0));
        w.u8(air).u8(slide).u8(dash).u8(dashes).u8(leap).u8(duck).u8(stuck);
        w.i16(buttons).u8(gun).u8(change).u8(raised).u8(wait).i16(shots).u8(shove);
        if (climb > 0) {
            w.u8(climb).u8(climbs);
            w.f32((float) fromX).f32((float) fromY).f32((float) fromZ).f32((float) toX).f32((float) toY).f32((float) toZ);
        }
    }

    public static Body read(Wire.Reader r) {
        Body b = new Body();
        b.x = r.f32();
        b.y = r.f32();
        b.z = r.f32();
        b.vx = r.f32();
        b.vy = r.f32();
        b.vz = r.f32();
        b.stood = r.f32();
        b.high = r.f32();
        b.lift = r.f32();
        b.rise = r.f32();
        b.yaw = (float) Wire.unpackAngle(r.u16());
        b.pitch = (float) Wire.unpackPitch(r.i16());
        int is = r.u8();
        b.ground = (is & GROUND) != 0;
        b.crouching = (is & CROUCHING) != 0;
        b.sprinting = (is & SPRINTING) != 0;
        b.air = r.u8();
        b.slide = r.u8();
        b.dash = r.u8();
        b.dashes = r.u8();
        b.leap = r.u8();
        b.duck = r.u8();
        b.stuck = r.u8();
        b.buttons = r.u16();
        b.gun = r.u8();
        b.change = r.u8();
        b.raised = r.u8();
        b.wait = r.u8();
        b.shots = r.u16();
        b.shove = r.u8();
        if ((is & CLIMBING) != 0) {
            b.climb = r.u8();
            b.climbs = r.u8();
            b.fromX = r.f32();
            b.fromY = r.f32();
            b.fromZ = r.f32();
            b.toX = r.f32();
            b.toY = r.f32();
            b.toZ = r.f32();
        }
        return b;
    }

    /** Whether going on from {@code o} comes to the same as going on from here. */
    public boolean same(Body o) {
        return near(x, o.x) && near(y, o.y) && near(z, o.z) && near(vx, o.vx) && near(vy, o.vy) && near(vz, o.vz) && near(stood, o.stood)
                && near(high, o.high) && near(lift, o.lift) && near(rise, o.rise) && ground == o.ground && crouching == o.crouching && sprinting == o.sprinting && air == o.air && slide == o.slide
                && dash == o.dash && dashes == o.dashes && leap == o.leap && duck == o.duck && stuck == o.stuck && buttons == o.buttons
                && climb == o.climb && (climb == 0 || climbs == o.climbs && near(toX, o.toX) && near(toY, o.toY) && near(toZ, o.toZ))
                && gun == o.gun && change == o.change && raised == o.raised && wait == o.wait && shots == o.shots && shove == o.shove;
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) <= 1e-4;
    }

    @Override
    public String toString() {
        return String.format("(%.3f, %.3f, %.3f) at (%.2f, %.2f, %.2f)%s%s%s%s%s", x, y, z, vx, vy, vz, ground ? " on the ground" : " in the air for " + air,
                crouching ? " low" : "", slide > 0 ? " sliding " + slide : "", dash > 0 ? " dashing " + dash : "", climb > 0 ? " climbing " + climb + "/" + climbs : "");
    }
}
