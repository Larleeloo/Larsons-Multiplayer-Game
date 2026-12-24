package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * What a player asks for in one tick of the looter-shooter (a sixtieth of a second): where they push the stick, where
 * they look, which buttons they hold, and which moment of the others they had before their eyes. Played at once on the
 * player's own computer and again on the host ({@link Motion}), so both must see the same numbers: {@link #round} makes
 * them what a packet carries before either uses them.
 */
public final class Keys {

    /** Buttons held. */
    public static final int JUMP = 1, CROUCH = 2, SPRINT = 4, FIRE = 8, AIM = 16, SHOVE = 32, RELOAD = 64, USE = 128, STOW = 256;

    /**
     * What can be asked of one's pockets ({@link #ask}), each with a number added to it: shoot that kind of ammo ({@link Ammo}); use
     * what is in that slot of the bag, or lay it down; put that one of the three guns into the bag, or lay it down.
     */
    public static final int LOAD = 1, USE_SLOT = 16, DROP_SLOT = 32, STOW_GUN = 48, DROP_GUN = 56;

    /** Which tick of the player's this is: one more each time. */
    public int number;
    /** Sideways (+1: right) and ahead (+1), -1 to 1. */
    public float side, ahead;
    /** Where they look: yaw (0: toward +z) and pitch (+ up), radians. */
    public float yaw, pitch;
    public int buttons;
    /** Which of their three guns they want in hand. */
    public int gun;
    /** What {@link #USE} is meant for ({@link Arena#LOOT}, {@link Arena#FRIEND}), and {@link #STOW}: 0 for nothing. */
    public int on;
    /** One of the above, or 0. It is asked once, when it changes: for the same again there has to be a tick without it between the two. */
    public int ask;
    /** The moment of the host's world that was on their screen, in sixteenths of a tick: what they shot at was there then. */
    public int seen;

    public Keys() {}

    public Keys(Keys o) {
        set(o);
    }

    public Keys set(Keys o) {
        number = o.number;
        side = o.side;
        ahead = o.ahead;
        yaw = o.yaw;
        pitch = o.pitch;
        buttons = o.buttons;
        gun = o.gun;
        on = o.on;
        ask = o.ask;
        seen = o.seen;
        return this;
    }

    public boolean has(int button) {
        return (buttons & button) != 0;
    }

    /** Round every number to what a packet carries. */
    public Keys round() {
        side = push(pack(side));
        ahead = push(pack(ahead));
        yaw = (float) Wire.unpackAngle(Wire.packAngle(yaw));
        pitch = (float) Wire.unpackPitch((short) Wire.packPitch(pitch));
        buttons &= 0xFFFF;
        gun = Math.max(0, Math.min(255, gun));
        on = Math.max(0, Math.min(255, on));
        ask = Math.max(0, Math.min(255, ask));
        return this;
    }

    private static int pack(float v) {
        return Math.round(Math.max(-1f, Math.min(1f, v)) * 127f);
    }

    private static float push(int b) {
        return Math.max(-127, Math.min(127, (byte) b)) / 127f;
    }

    /** Bytes {@link #write} takes. */
    public static final int BYTES = 1 + 1 + 2 + 2 + 2 + 1 + 1 + 1 + 2;

    /** Everything but its number, which a packet says once for all it carries. */
    public void write(Wire.Writer w) {
        w.u8(pack(side)).u8(pack(ahead));
        w.i16(Wire.packAngle(yaw)).i16(Wire.packPitch(pitch));
        w.i16(buttons).u8(gun).u8(on).u8(ask).i16(seen);
    }

    /** Input {@code number} out of a packet; {@code now}: the host's tick, near which the moment they saw must be. */
    public static Keys read(Wire.Reader r, int number, int now) {
        Keys k = new Keys();
        k.number = number;
        k.side = push(r.u8());
        k.ahead = push(r.u8());
        k.yaw = (float) Wire.unpackAngle(r.u16());
        k.pitch = (float) Wire.unpackPitch(r.i16());
        k.buttons = r.u16();
        k.gun = r.u8();
        k.on = r.u8();
        k.ask = r.u8();
        k.seen = now * 16 + (short) (r.i16() - now * 16);
        return k;
    }

    @Override
    public String toString() {
        return String.format("keys %d (%.2f, %.2f) look %.2f %.2f buttons %x gun %d ask %d", number, side, ahead, yaw, pitch, buttons, gun, ask);
    }
}
