package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

import java.util.Arrays;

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
    /** Ticks in the air that led nowhere: wedged between two slopes. And ticks of pushing on without getting anywhere (at most 255). */
    public int stuck, press;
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
    /** The guns they carry (null: an empty place), how many shots are in each, and of which kind of ammo. */
    public final Gun[] guns = {Gun.BASIC, null, null};
    public final int[] loaded = {Gun.BASIC.magazine, 0, 0};
    public final Ammo[] loads = {Ammo.KINETIC, Ammo.KINETIC, Ammo.KINETIC};
    /** Which of them is in hand; ticks until it is up after a change; how far it is raised to the eye (0 to 255); ticks until it can fire again. */
    public int gun, change, raised, wait;
    /** Ticks of a reload that are left; and how long ago a little kinetic ammo crept back, ticks ({@link Hands#NEVER}: it does not; {@link Hands#FREE}: none is used up). */
    public int reload, creep;
    /** The ammo they carry of each kind ({@link Ammo}), besides what is in the guns. */
    public final int[] ammo = {Hands.START, 0, 0, 0};
    /** The bag: what else they carry (null: an empty slot). */
    public final Slot[] bag = new Slot[Hands.SLOTS];
    /** For how many more ticks each of the powerups works that last for a while ({@link Item#BOOSTS}). */
    public final int[] boosts = new int[Item.BOOSTS];
    /** Ticks until they are done with what they are using; and what that is, 16 times its number and the slot of the bag it is in. */
    public int uses, using;
    /** What the last input asked of the pockets; the slot they mean to use as soon as their hands are free (one more than its number; 0: none), and for how many more ticks they do. */
    public int asked, wish, wishes;
    /** Shots fired so far (16 bits of it), grenades thrown and rockets fired (8 bits of it), and ticks until the next shove. */
    public int shots, launched, shove;
    /** Down: they crawl, and can do nothing else until somebody helps them up. */
    public boolean down;

    // what came of the last tick, for whoever has played it: it does not travel
    /** The powerup that took effect in it, the grenade that left the hand, and what was laid down (null: nothing). */
    Item used, threw;
    Slot dropped;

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
        press = o.press;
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
            loads[i] = o.loads[i];
        }
        System.arraycopy(o.bag, 0, bag, 0, bag.length);
        System.arraycopy(o.ammo, 0, ammo, 0, ammo.length);
        System.arraycopy(o.boosts, 0, boosts, 0, boosts.length);
        gun = o.gun;
        change = o.change;
        raised = o.raised;
        wait = o.wait;
        reload = o.reload;
        creep = o.creep;
        uses = o.uses;
        using = o.using;
        asked = o.asked;
        wish = o.wish;
        wishes = o.wishes;
        shots = o.shots;
        launched = o.launched;
        shove = o.shove;
        down = o.down;
        used = o.used;
        threw = o.threw;
        dropped = o.dropped;
        return this;
    }

    /** The gun in hand. */
    public Gun held() {
        return guns[gun];
    }

    /** What it is loaded with, and how much more of that they carry. */
    public Ammo loads() {
        return loads[gun];
    }

    public int pouch() {
        return ammo[loads[gun].ordinal()];
    }

    /** All the ammo they carry, whatever kind it is. */
    public int all() {
        int n = 0;
        for (int a : ammo) n += a;
        return n;
    }

    /** What they are using just now; null: nothing. */
    public Item using() {
        return uses > 0 ? Item.of(using >> 4) : null;
    }

    /** The first empty hand and the first empty slot of the bag; -1: there is none. */
    public int hand() {
        for (int i = 0; i < guns.length; i++) if (guns[i] == null) return i;
        return -1;
    }

    public int room() {
        for (int i = 0; i < bag.length; i++) if (bag[i] == null) return i;
        return -1;
    }

    /** The slot one more {@code item} would go into: beside others of its kind if there is room, else an empty one; -1: nowhere. */
    public int room(Item item) {
        for (int i = 0; i < bag.length; i++) if (bag[i] != null && bag[i].item() == item && bag[i].count() < Item.STACK) return i;
        return room();
    }

    /** {@code l}, a gun and what is in it, into hand {@code i}; null: nothing. */
    void hold(int i, Slot l) {
        guns[i] = l == null ? null : l.gun();
        loaded[i] = l == null ? 0 : l.count();
        loads[i] = l == null ? Ammo.KINETIC : l.loads();
    }

    /** One more {@code item} into the bag. Whether there was room. */
    boolean gets(Item item) {
        int i = room(item);
        if (i >= 0) bag[i] = Slot.of(item, bag[i] == null ? 1 : bag[i].count() + 1);
        return i >= 0;
    }

    /** Whether that powerup works just now. */
    public boolean has(Item boost) {
        return boosts[boost.ordinal()] > 0;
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
        air = slide = dash = leap = duck = stuck = press = climb = climbs = 0;
        dashes = 1;
        high = Motion.EYE;
        lift = rise = 0;
        change = raised = wait = reload = shove = uses = asked = wish = wishes = 0;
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

    private static final int GROUND = 1, CROUCHING = 2, SPRINTING = 4, CLIMBING = 8, DOWN = 16, CARRIES = 32, BOOSTED = 64;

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

    /** {@code all}: which guns they carry as well, and what is in the bag, for whoever does not know. */
    public void write(Wire.Writer w, boolean all) {
        w.f32((float) x).f32((float) y).f32((float) z).f32((float) vx).f32((float) vy).f32((float) vz).f32((float) stood);
        w.f32((float) high).f32((float) lift).f32((float) rise);
        w.i16(Wire.packAngle(yaw)).i16(Wire.packPitch(pitch));
        w.u8((ground ? GROUND : 0) | (crouching ? CROUCHING : 0) | (sprinting ? SPRINTING : 0) | (climb > 0 ? CLIMBING : 0) | (down ? DOWN : 0) | (all ? CARRIES : 0) | (boosted() ? BOOSTED : 0));
        w.u8(air).u8(slide).u8(dash).u8(dashes).u8(leap).u8(duck).u8(stuck).u8(press);
        w.i16(buttons).u8(gun).u8(change).u8(raised).u8(wait).i16(shots).u8(shove);
        w.i16(reload).u8(creep).u8(uses).u8(using).u8(asked).u8(wish).u8(wishes).u8(launched);
        for (int n : ammo) w.i16(n);
        int kinds = 0;
        for (int i = 0; i < loaded.length; i++) {
            w.u8(loaded[i]);
            kinds |= loads[i].ordinal() << 2 * i;
        }
        w.u8(kinds);
        if (all) {
            for (Gun g : guns) w.i64(g == null ? 0 : g.code);
            for (Slot l : bag) Slot.write(w, l);
        }
        if (boosted()) for (int n : boosts) w.i16(n);
        if (climb > 0) {
            w.u8(climb).u8(climbs);
            w.f32((float) fromX).f32((float) fromY).f32((float) fromZ).f32((float) toX).f32((float) toY).f32((float) toZ);
        }
    }

    private boolean boosted() {
        for (int n : boosts) if (n > 0) return true;
        return false;
    }

    /** {@code known}: somebody who carries what they do, for when the packet leaves that out. */
    public static Body read(Wire.Reader r, Body known) {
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
        b.press = r.u8();
        b.buttons = r.u16();
        b.gun = r.u8();
        b.change = r.u8();
        b.raised = r.u8();
        b.wait = r.u8();
        b.shots = r.u16();
        b.shove = r.u8();
        b.reload = r.u16();
        b.creep = r.u8();
        b.uses = r.u8();
        b.using = r.u8();
        b.asked = r.u8();
        b.wish = r.u8();
        b.wishes = r.u8();
        b.launched = r.u8();
        for (int i = 0; i < b.ammo.length; i++) b.ammo[i] = r.u16();
        for (int i = 0; i < b.loaded.length; i++) b.loaded[i] = r.u8();
        int kinds = r.u8();
        for (int i = 0; i < b.loads.length; i++) b.loads[i] = Ammo.of(kinds >> 2 * i & 3);
        boolean all = (is & CARRIES) != 0;
        for (int i = 0; i < b.guns.length; i++) b.guns[i] = all ? Gun.of(r.i64()) : known.guns[i];
        for (int i = 0; i < b.bag.length; i++) b.bag[i] = all ? Slot.read(r) : known.bag[i];
        if ((is & BOOSTED) != 0) for (int i = 0; i < b.boosts.length; i++) b.boosts[i] = r.u16();
        if (b.gun >= b.guns.length || b.guns[b.gun] == null) throw new Wire.Malformed("nothing in their hands");
        if (b.uses > 0 && b.using() == null || b.wish > b.bag.length) throw new Wire.Malformed("using what there is not");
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
                && dash == o.dash && dashes == o.dashes && leap == o.leap && duck == o.duck && stuck == o.stuck && press == o.press && buttons == o.buttons
                && climb == o.climb && (climb == 0 || climbs == o.climbs && near(toX, o.toX) && near(toY, o.toY) && near(toZ, o.toZ))
                && gun == o.gun && change == o.change && raised == o.raised && wait == o.wait && shots == o.shots && launched == o.launched && shove == o.shove
                && down == o.down && reload == o.reload && creep == o.creep && uses == o.uses && (uses == 0 || using == o.using)
                && asked == o.asked && wish == o.wish && (wish == 0 || wishes == o.wishes)
                && Arrays.equals(ammo, o.ammo) && Arrays.equals(loaded, o.loaded) && Arrays.equals(loads, o.loads) && Arrays.equals(boosts, o.boosts) && carries(o);
    }

    /** Whether they carry the same guns, and the same in the bag. */
    boolean carries(Body o) {
        return Arrays.equals(guns, o.guns) && Arrays.equals(bag, o.bag);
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
