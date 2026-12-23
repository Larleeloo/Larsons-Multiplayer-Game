package com.larsons.game.mp;

import com.larsons.game.g3d.world.Prop;
import com.larsons.game.g3d.world.Thing;

import java.util.ArrayList;
import java.util.List;

/**
 * A gun as things in a room: what its owner holds, and what of it moves as it shoots and is loaded - a bolt or a pump, a
 * hammer, a magazine. Whoever shows it puts {@link #body} somewhere and says how the rest is ({@link #back}, {@link #tips},
 * {@link #full}); {@link #follow} then puts that where it belongs. Its light is the colour of the gun.
 */
final class Arm {

    final ShooterProps.Held held;
    final Thing body;
    /** All of it, for the room it is in. */
    final List<Thing> things = new ArrayList<>();
    private final Thing slides, hammer, magazine;

    /** How far its bolt or its pump is back, 0 to 1; how far its hammer is tipped, radians (ahead; less than 0: toward its owner). */
    double back, tips;
    /** Whether its magazine is there, and how far that is from where it goes in, as the gun has it, metres. */
    boolean full = true;
    final double[] off = new double[3];

    Arm(ShooterProps.Held held) {
        this.held = held;
        body = thing(held.prop());
        slides = thing(held.slides());
        hammer = thing(held.hammer());
        magazine = thing(held.magazine());
    }

    private Thing thing(Prop p) {
        if (p == null) return null;
        Thing t = new Thing(p);
        things.add(t);
        return t;
    }

    void show(boolean on) {
        for (Thing t : things) t.shown = on;
    }

    /** Give it the colour 0xRRGGBB, as light; {@code lit}: how much of its light there is. */
    void dye(int rgb, double lit) {
        for (Thing t : things) dye(t, rgb, lit);
    }

    /** ... of its magazine alone. */
    void fills(int rgb, double lit) {
        dye(magazine, rgb, lit);
    }

    /** One of a gun's things, or what a gun is loaded with, in the colour of the gun. */
    static void dye(Thing t, int rgb, double lit) {
        t.dye(light(rgb >> 16 & 255) * lit, light(rgb >> 8 & 255) * lit, light(rgb & 255) * lit);
    }

    private static double light(int c) {
        return Math.pow(c / 255.0, 2.2);
    }

    /** All of it to where the body is now. */
    void follow() {
        if (slides != null) put(slides, body.matrix, 0, 0, -back * held.back(), 0);
        if (hammer != null) put(hammer, body.matrix, held.hangs()[0], held.hangs()[1], held.hangs()[2], tips);
        if (magazine != null) {
            put(magazine, body.matrix, held.feeds()[0] + off[0], held.feeds()[1] + off[1], held.feeds()[2] + off[2], 0);
            magazine.shown = body.shown && full;
        }
    }

    /** {@code t} at (x, y, z) in the axes of {@code of}, turned {@code turn} about the way x points: positive tips its top ahead. */
    static void put(Thing t, float[] of, double x, double y, double z, double turn) {
        float c = (float) Math.cos(turn), s = (float) Math.sin(turn);
        for (int r = 0; r < 3; r++) {
            float up = of[4 + r], on = of[8 + r];
            t.matrix[r] = of[r];
            t.matrix[4 + r] = up * c + on * s;
            t.matrix[8 + r] = on * c - up * s;
            t.matrix[12 + r] = (float) (of[r] * x + up * y + on * z + of[12 + r]);
        }
    }

    /** A place in the gun's own axes, in the room. */
    double[] at(double[] own, double[] out) {
        float[] m = body.matrix;
        for (int r = 0; r < 3; r++) out[r] = m[r] * own[0] + m[4 + r] * own[1] + m[8 + r] * own[2] + m[12 + r];
        return out;
    }
}
