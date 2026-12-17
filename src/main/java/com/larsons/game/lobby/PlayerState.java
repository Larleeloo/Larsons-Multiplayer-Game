package com.larsons.game.lobby;

import com.larsons.game.net.Wire;

/**
 * Where a player is and how they are moving: what the host simulates and
 * sends in every snapshot, and what a client predicts for its own player.
 * Positions are the feet, in metres, Y up.
 */
public final class PlayerState {

    public static final int ON_GROUND = 1, CROUCHING = 2, SPRINTING = 4, WALKING = 8, SEATED = 16, AT_TABLE = 32;

    public double x, y, z;
    public double vx, vy, vz;
    public float yaw, pitch;
    public boolean onGround = true, crouching, sprinting, walking;
    /**
     * Sitting in a chair (at a casino table) - put there and stood up again by
     * the host alone - facing {@code seatYaw} (radians): held there, whatever
     * the stick says, the head still free to look round.
     */
    public boolean seated;
    /**
     * Standing at an end of the air hockey table - put there and let go again by the host alone - facing
     * {@code seatYaw} down the table: held there, as in a chair, the hand on the mallet.
     */
    public boolean atTable;
    public float seatYaw;
    /** The buttons of the last input played (a jump is a press, not a hold). */
    public int lastButtons;
    /** The emote playing (0: none), and a counter that changes each time one starts (so the same twice replays). */
    public int emote, emoteSeq;
    /** Seconds the emote has left. */
    public double emoteLeft;

    public PlayerState() {}

    public PlayerState(PlayerState o) {
        copyFrom(o);
    }

    public PlayerState copyFrom(PlayerState o) {
        x = o.x;
        y = o.y;
        z = o.z;
        vx = o.vx;
        vy = o.vy;
        vz = o.vz;
        yaw = o.yaw;
        pitch = o.pitch;
        onGround = o.onGround;
        crouching = o.crouching;
        sprinting = o.sprinting;
        walking = o.walking;
        seated = o.seated;
        atTable = o.atTable;
        seatYaw = o.seatYaw;
        lastButtons = o.lastButtons;
        emote = o.emote;
        emoteSeq = o.emoteSeq;
        emoteLeft = o.emoteLeft;
        return this;
    }

    public int flags() {
        return (onGround ? ON_GROUND : 0) | (crouching ? CROUCHING : 0) | (sprinting ? SPRINTING : 0)
                | (walking ? WALKING : 0) | (seated ? SEATED : 0) | (atTable ? AT_TABLE : 0);
    }

    public void setFlags(int f) {
        onGround = (f & ON_GROUND) != 0;
        crouching = (f & CROUCHING) != 0;
        sprinting = (f & SPRINTING) != 0;
        walking = (f & WALKING) != 0;
        seated = (f & SEATED) != 0;
        atTable = (f & AT_TABLE) != 0;
    }

    /** Ground speed, metres a second. */
    public double speed() {
        return Math.hypot(vx, vz);
    }

    /** How far this is from {@code o} (position only), metres. */
    public double distance(PlayerState o) {
        double dx = x - o.x, dy = y - o.y, dz = z - o.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** As a snapshot carries it. */
    public void write(Wire.Writer w) {
        w.f32((float) x).f32((float) y).f32((float) z);
        w.f32((float) vx).f32((float) vy).f32((float) vz);
        w.i16(Wire.packAngle(yaw));
        w.i16(Wire.packPitch(pitch));
        w.u8(flags());
        w.u8(lastButtons);
        w.u8(emote);
        w.u8(emoteSeq);
        w.i16((int) Math.round(Math.max(0, Math.min(30, emoteLeft)) * 1000));
        w.i16(Wire.packAngle(seatYaw));
    }

    public static PlayerState read(Wire.Reader r) {
        PlayerState s = new PlayerState();
        s.x = r.f32();
        s.y = r.f32();
        s.z = r.f32();
        s.vx = r.f32();
        s.vy = r.f32();
        s.vz = r.f32();
        s.yaw = (float) Wire.unpackAngle(r.u16());
        s.pitch = (float) Wire.unpackPitch(r.i16());
        s.setFlags(r.u8());
        s.lastButtons = r.u8();
        s.emote = r.u8();
        s.emoteSeq = r.u8();
        s.emoteLeft = r.u16() / 1000.0;
        s.seatYaw = (float) Wire.unpackAngle(r.u16());
        return s;
    }

    /** Bytes {@link #write} takes. */
    public static final int BYTES = 6 * 4 + 2 + 2 + 4 + 2 + 2;

    /** Round to what the wire carries (the host's copy after a snapshot is exactly this). */
    public PlayerState quantize() {
        x = (float) x;
        y = (float) y;
        z = (float) z;
        vx = (float) vx;
        vy = (float) vy;
        vz = (float) vz;
        yaw = (float) Wire.unpackAngle(Wire.packAngle(yaw));
        pitch = (float) Wire.unpackPitch((short) Wire.packPitch(pitch));
        emoteLeft = Math.round(Math.max(0, Math.min(30, emoteLeft)) * 1000) / 1000.0;
        seatYaw = (float) Wire.unpackAngle(Wire.packAngle(seatYaw));
        return this;
    }

    @Override
    public String toString() {
        return String.format("(%.3f, %.3f, %.3f) v(%.2f, %.2f, %.2f)%s%s", x, y, z, vx, vy, vz,
                onGround ? " ground" : " air", crouching ? " crouch" : seated ? " seated" : atTable ? " at a table" : "");
    }
}
