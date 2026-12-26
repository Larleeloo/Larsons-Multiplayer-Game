package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Skeleton;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * What the face and the head of a player do: the face its clip makes, lids that shut now and then, eyes that wander about where the player looks and lids
 * that go with them, and the head turned the way they look, as far as a neck lets it. The body follows later, or not at all.
 */
final class Face {

    /** The shapes a face makes, as the models name them (3D-Modeling's {@code player_bodies_v3/faces.py}). */
    static final List<String> SHAPES = List.of("blink.L", "blink.R", "look_down", "look_up", "smile", "open", "frown", "oo", "ee", "press", "brow_up",
            "brow_down", "brow_sad", "squint", "wide", "sneer", "smirk", "puff");
    private static final Map<String, Integer> AT = new HashMap<>();

    static {
        for (int i = 0; i < SHAPES.size(); i++) AT.put(SHAPES.get(i), i);
    }

    private static final int BLINK_L = 0, BLINK_R = 1, DOWN = 2, UP = 3;
    /** How far the head turns from where the body faces, and how far up and down (radians). */
    static final double MOST_TURN = Math.toRadians(62), MOST_UP = Math.toRadians(38), MOST_DOWN = Math.toRadians(48);
    /** How long a lid takes to shut, stays so, and takes to open, seconds. */
    private static final double SHUTS = 0.07, STAYS = 0.035, OPENS = 0.13;

    private final int neck, head;
    private final int[] eye = new int[2];
    private final float[] now = new float[SHAPES.size()], want = new float[SHAPES.size()], raw = new float[64];
    private final float[] turn = new float[4], q = new float[4];
    private final Random random = new Random();
    /** Seconds since the last blink began, and until the next does. */
    private double blinked = 9, until = 1 + 3 * random.nextDouble();
    /** Where the eyes are, of where the player looks, and where they go next (radians), and how long they stay. */
    private double eyeYaw, eyePitch, toYaw, toPitch, stays;
    /** How far the head is turned and how fast it turns. */
    private double yaw, pitch, yawing, pitching;

    Face(Skeleton sk) {
        neck = sk.bone("Neck");
        head = sk.bone("Head");
        eye[0] = sk.bone("eye.L");
        eye[1] = sk.bone("eye.R");
    }

    /** How far the shape called {@code name} is on. */
    double morph(String name) {
        Integer i = AT.get(name);
        return i == null ? 0 : now[i];
    }

    /** The face that {@code c} makes at {@code time}, {@code much} of it, on top of what is wanted already this frame. */
    void play(Clip c, double time, boolean loop, double much) {
        if (c == null || much <= 0 || c.shapes.size() > raw.length || !c.shape((float) time, loop, raw)) return;
        for (int k = 0; k < c.shapes.size(); k++) {
            Integer i = AT.get(c.shapes.get(k));
            if (i != null) want[i] += (float) (raw[k] * much);
        }
    }

    /** That shape, that far on, on top of what is wanted already this frame. */
    void play(String shape, double much) {
        want[AT.get(shape)] += (float) much;
    }

    /**
     * {@code dt} seconds on: the head of {@code pose} turned {@code yaw} to its left and {@code pitch} up of where the body faces (as far as it goes,
     * {@code much} of it), the eyes ahead of it; and the face as {@link #play} said since the last time.
     */
    void look(double dt, float[] pose, double yaw, double pitch, double much) {
        // the head after it, like something heavy on a spring: quick, and it does not swing past
        double wy = Math.max(-MOST_TURN, Math.min(MOST_TURN, yaw)) * much, wp = Math.max(-MOST_DOWN, Math.min(MOST_UP, pitch)) * much;
        double stiff = 13, step = Math.min(dt, 0.1);
        for (double left = step; left > 1e-6; left -= 1 / 90.0) {
            double h = Math.min(left, 1 / 90.0);
            yawing += (stiff * stiff * (wy - this.yaw) - 2 * stiff * yawing) * h;
            pitching += (stiff * stiff * (wp - this.pitch) - 2 * stiff * pitching) * h;
            this.yaw += yawing * h;
            this.pitch += pitching * h;
        }
        turn(pose, neck, 0.40 * this.yaw, 0.35 * this.pitch);
        turn(pose, head, 0.60 * this.yaw, 0.65 * this.pitch);
        // the eyes there first; and they never lie quite still
        stays -= dt;
        if (stays < 0) {
            boolean back = random.nextInt(3) == 0;
            toYaw = back ? 0 : Math.toRadians(random.nextGaussian() * 5.5);
            toPitch = back ? 0 : Math.toRadians(random.nextGaussian() * 2.6 - 0.8);
            stays = 0.35 + 2.2 * random.nextDouble() * random.nextDouble() + (back ? 0.8 : 0);
            // (a large dart often comes with a blink)
            if (Math.abs(toYaw - eyeYaw) > 0.16 && random.nextInt(3) == 0) until = Math.min(until, 0.02);
        }
        double k = 1 - Math.exp(-dt * 38);
        double ahead = Math.max(-0.35, Math.min(0.35, wy - this.yaw)), over = Math.max(-0.25, Math.min(0.25, wp - this.pitch));
        eyeYaw += (toYaw + ahead - eyeYaw) * k;
        eyePitch += (toPitch + over - eyePitch) * k;
        for (int e : eye) turn(pose, e, eyeYaw, eyePitch);
        want[DOWN] += (float) Math.max(0, Math.min(1, -eyePitch / 0.42));
        want[UP] += (float) Math.max(0, Math.min(1, eyePitch / 0.38));
        // a blink
        until -= dt;
        blinked += dt;
        if (until < 0) {
            blinked = 0;
            until = random.nextInt(7) == 0 ? 0.28 : 1.6 + 4.2 * random.nextDouble();
        }
        double shut = blinked < SHUTS ? blinked / SHUTS : blinked < SHUTS + STAYS ? 1 : Math.max(0, 1 - (blinked - SHUTS - STAYS) / OPENS);
        shut = shut * shut * (3 - 2 * shut);
        double ease = 1 - Math.exp(-dt * 13);
        for (int i = 0; i < now.length; i++) {
            float w = Math.max(-0.3f, Math.min(1.1f, want[i]));
            now[i] += (float) ((w - now[i]) * (i <= UP ? 1 - Math.exp(-dt * 40) : ease));
            want[i] = 0;
        }
        for (int i = BLINK_L; i <= BLINK_R; i++) now[i] = (float) Math.max(Math.min(1, now[i]), shut);
    }

    /** Bone {@code b} of {@code pose} turned on the one it sits on: {@code yaw} to the left, {@code pitch} up. */
    private void turn(float[] pose, int b, double yaw, double pitch) {
        if (b < 0 || Math.abs(yaw) < 1e-5 && Math.abs(pitch) < 1e-5) return;
        double cy = Math.cos(yaw / 2), sy = Math.sin(yaw / 2), cx = Math.cos(-pitch / 2), sx = Math.sin(-pitch / 2);
        // (about the way up, then about what is to the left of that)
        turn[0] = (float) (cy * sx);
        turn[1] = (float) (sy * cx);
        turn[2] = (float) (-sy * sx);
        turn[3] = (float) (cy * cx);
        int o = b * Skeleton.STRIDE + Skeleton.R;
        M4.mulQ(turn, 0, pose, o, q, 0);
        M4.normalizeQ(q, 0);
        System.arraycopy(q, 0, pose, o, 4);
    }
}
