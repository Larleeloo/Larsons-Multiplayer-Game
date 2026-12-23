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
    /** The guns they carry (null: an empty place), and how many shots are in each. */
    public final Gun[] guns = {Gun.BASIC, null, null};
    public final int[] loaded = {Gun.BASIC.magazine, 0, 0};
    /** Which of them is in hand; ticks until it is up after a change; how far it is raised to the eye (0 to 255); ticks until it can fire again. */
    public int gun, change, raised, wait;
    /** Ticks of a reload that are left; the ammo they carry; and how long ago a little of it crept back, ticks ({@link Hands#NEVER}: it does not). */
    public int reload, ammo = Hands.START, creep;
    /** Shots fired so far (16 bits of it), and ticks until the next shove. */
    public int shots, shove;
    /** Down: they crawl, and can do nothing else until somebody helps them up. */
    public boolean down;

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
        return hands(o);
    }

    /** Take over what {@code o} has in its hands and its pockets. */
    public Body hands(Body o) {
        for (int i = 0; i < guns.length; i++) {
            guns[i] = o.guns[i];
            loaded[i] = o.loaded[i];
        }
        gun = o.gun;
        change = o.change;
        raised = o.raised;
        wait = o.wait;
        reload = o.reload;
        ammo = o.ammo;
        creep = o.creep;
        shots = o.shots;
        shove = o.shove;
        down = o.down;
        return this;
    }

    /** The gun in hand. */
    public Gun held() {
        return guns[gun];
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
        change = raised = wait = reload = shove = 0;
        down = false;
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

    private static final int GROUND = 1, CROUCHING = 2, SPRINTING = 4, CLIMBING = 8, DOWN = 16, GUNS = 32;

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

    /** {@code all}: which guns they carry as well, for whoever does not know. */
    public void write(Wire.Writer w, boolean all) {
        w.f32((float) x).f32((float) y).f32((float) z).f32((float) vx).f32((float) vy).f32((float) vz).f32((float) stood);
        w.f32((float) high).f32((float) lift).f32((float) rise);
        w.i16(Wire.packAngle(yaw)).i16(Wire.packPitch(pitch));
        w.u8((ground ? GROUND : 0) | (crouching ? CROUCHING : 0) | (sprinting ? SPRINTING : 0) | (climb > 0 ? CLIMBING : 0) | (down ? DOWN : 0) | (all ? GUNS : 0));
        w.u8(air).u8(slide).u8(dash).u8(dashes).u8(leap).u8(duck).u8(stuck);
        w.i16(buttons).u8(gun).u8(change).u8(raised).u8(wait).i16(shots).u8(shove);
        w.i16(reload).i16(ammo).u8(creep);
        for (int n : loaded) w.u8(n);
        if (all) for (Gun g : guns) w.i64(g == null ? 0 : g.code);
        if (climb > 0) {
            w.u8(climb).u8(climbs);
            w.f32((float) fromX).f32((float) fromY).f32((float) fromZ).f32((float) toX).f32((float) toY).f32((float) toZ);
        }
    }

    /** {@code known}: the guns they carry when the packet leaves them out. */
    public static Body read(Wire.Reader r, Gun[] known) {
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
        b.down = (is & DOWN) != 0;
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
        b.reload = r.u16();
        b.ammo = r.u16();
        b.creep = r.u8();
        for (int i = 0; i < b.loaded.length; i++) b.loaded[i] = r.u8();
        for (int i = 0; i < b.guns.length; i++) b.guns[i] = (is & GUNS) != 0 ? Gun.of(r.i64()) : known == null ? null : known[i];
        if (b.gun >= b.guns.length || b.guns[b.gun] == null) throw new Wire.Malformed("nothing in their hands");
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
                && gun == o.gun && change == o.change && raised == o.raised && wait == o.wait && shots == o.shots && shove == o.shove
                && down == o.down && reload == o.reload && ammo == o.ammo && creep == o.creep && java.util.Arrays.equals(loaded, o.loaded) && carries(o);
    }

    /** Whether they carry the same guns. */
    boolean carries(Body o) {
        for (int i = 0; i < guns.length; i++) if (!java.util.Objects.equals(guns[i], o.guns[i])) return false;
        return true;
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) <= 1e-4;
    }

    @Override
    public String toString() {
        return String.format("(%.3f, %.3f, %.3f) at (%.2f, %.2f, %.2f)%s%s%s%s%s", x, y, z, vx, vy, vz, ground ? " on the ground" : " in the air for " + air,
                down ? " down" : crouching ? " low" : "", slide > 0 ? " sliding " + slide : "", dash > 0 ? " dashing " + dash : "", climb > 0 ? " climbing " + climb + "/" + climbs : "");
    }
}
