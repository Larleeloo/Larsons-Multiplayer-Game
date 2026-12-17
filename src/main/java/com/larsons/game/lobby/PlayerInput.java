package com.larsons.game.lobby;

import com.larsons.game.net.Wire;

/**
 * What a player asks for in one simulation tick ({@link Move#TICK} seconds):
 * where they push the stick or the WASD keys, where they look, and which
 * buttons they hold. The client makes one every tick, plays it at once on
 * its own copy of the player (prediction) and sends it to the host, which
 * plays the same input on the real one - so both must see exactly the same
 * numbers: {@link #quantize} rounds them to what the wire carries before
 * either side uses them.
 */
public final class PlayerInput {

    /** Buttons held; AIM: {@link #aimU} and {@link #aimV} say where the player's air hockey mallet goes. */
    public static final int JUMP = 1, CROUCH = 2, SPRINT = 4, WALK = 8, USE = 16, AIM = 32;

    /** Which tick of the client's this is: increasing by one each tick. */
    public int seq;
    /** Sideways (+1: right) and forward (+1) push, -1..1 (a stick pushed part way is a slower walk). */
    public float moveX, moveZ;
    /** Where the player looks: yaw (radians, 0 = facing +Z) and pitch (radians, + up). */
    public float yaw, pitch;
    public int buttons;
    /** An emote asked for this tick (0: none; {@link Emote#id}). */
    public int emote;
    /**
     * At the air hockey table ({@link #AIM} held): where the player's mallet goes, along the table and across
     * it from its middle, in whole millimetres ({@code hockey/Rink}'s u and v).
     */
    public int aimU, aimV;

    public PlayerInput() {}

    public PlayerInput(PlayerInput o) {
        copyFrom(o);
    }

    public PlayerInput copyFrom(PlayerInput o) {
        seq = o.seq;
        moveX = o.moveX;
        moveZ = o.moveZ;
        yaw = o.yaw;
        pitch = o.pitch;
        buttons = o.buttons;
        emote = o.emote;
        aimU = o.aimU;
        aimV = o.aimV;
        return this;
    }

    public boolean has(int button) {
        return (buttons & button) != 0;
    }

    /** Round every number to what the wire carries (so the host's sum is the client's sum). */
    public PlayerInput quantize() {
        moveX = unpackMove(packMove(moveX));
        moveZ = unpackMove(packMove(moveZ));
        yaw = (float) Wire.unpackAngle(Wire.packAngle(yaw));
        pitch = (float) Wire.unpackPitch((short) Wire.packPitch(pitch));
        emote = Math.max(0, Math.min(255, emote));
        buttons &= 0xFF;
        aimU = Math.max(-32_000, Math.min(32_000, aimU));
        aimV = Math.max(-32_000, Math.min(32_000, aimV));
        return this;
    }

    public static int packMove(float v) {
        return Math.round(Math.max(-1f, Math.min(1f, v)) * 127f);
    }

    public static float unpackMove(int b) {
        return Math.max(-127, Math.min(127, (byte) b)) / 127f;
    }

    public void write(Wire.Writer w) {
        w.i32(seq);
        w.u8(packMove(moveX));
        w.u8(packMove(moveZ));
        w.i16(Wire.packAngle(yaw));
        w.i16(Wire.packPitch(pitch));
        w.u8(buttons);
        w.u8(emote);
        w.i16(aimU);
        w.i16(aimV);
    }

    public static PlayerInput read(Wire.Reader r) {
        PlayerInput in = new PlayerInput();
        in.seq = r.i32();
        in.moveX = unpackMove(r.u8());
        in.moveZ = unpackMove(r.u8());
        in.yaw = (float) Wire.unpackAngle(r.u16());
        in.pitch = (float) Wire.unpackPitch(r.i16());
        in.buttons = r.u8();
        in.emote = r.u8();
        in.aimU = r.i16();
        in.aimV = r.i16();
        return in;
    }

    /** Bytes {@link #write} takes. */
    public static final int BYTES = 4 + 1 + 1 + 2 + 2 + 1 + 1 + 2 + 2;

    @Override
    public String toString() {
        return "input#" + seq + String.format("(%.2f,%.2f yaw %.2f pitch %.2f buttons %d emote %d aim %d,%d)",
                moveX, moveZ, yaw, pitch, buttons, emote, aimU, aimV);
    }
}
