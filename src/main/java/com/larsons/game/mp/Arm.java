package com.larsons.game.mp;

import com.larsons.game.g3d.world.Thing;
import com.larsons.game.shooter.Gun;

import java.util.ArrayList;
import java.util.List;

/**
 * A gun as things in a room: what its owner holds, and what of it moves as it shoots and is loaded - a bolt or a pump, a
 * hammer, a magazine, a belt of cartridges, rockets. Whoever shows it says which gun it is ({@link #take}), puts {@link #body}
 * somewhere and says how the rest is ({@link #back}, {@link #tips}, {@link #full} ...); {@link #follow} then puts that where it belongs. Its light is
 * the colour of the gun.
 */
final class Arm {

    /** The most cartridges of a belt one sees at once. */
    private static final int BELT = 13;

    private final ShooterProps props;
    /** The gun it is; null: none. */
    ShooterProps.Held held;
    final Thing body = thing();
    /** All of it, for the room it is in. */
    final List<Thing> things = new ArrayList<>();
    private final Thing slides = thing(), hammer = thing(), magazine = thing();
    /** The cartridges on its belt or the rockets in it, and the round that somebody is just putting in. */
    private final Thing[] rounds = new Thing[BELT];
    private final Thing round = thing();

    /**
     * How far its bolt or its pump is back, 0 to 1, and how far its bolt is turned up, radians; how far its hammer is tipped, radians (ahead; less
     * than 0: toward its owner).
     */
    double back, turned, tips;
    /** Whether its magazine is there, and how far that is from where it goes in, as the gun has it, metres. */
    boolean full = true;
    final double[] off = new double[3];
    /** How many shots are in it; how far what is left has moved up since the last one, 0 to 1; and how far its belt has come up out of its box, 0 to 1. */
    int left;
    double runs = 1, laid = 1;
    /** Whether somebody is putting a round in, and how far that is from where it goes in, as the gun has it, metres. */
    boolean brings;
    final double[] bring = new double[3];
    /** Which one that is, of those that go in one after the other. */
    int which;

    /** One of the guns of {@code props}: none yet. */
    Arm(ShooterProps props) {
        this.props = props;
        things.addAll(List.of(body, slides, hammer, magazine, round));
        for (int i = 0; i < rounds.length; i++) things.add(rounds[i] = thing());
    }

    /** {@code gun}, whole and full. */
    Arm(ShooterProps props, Gun gun) {
        this(props);
        take(gun);
        left = gun.magazine;
        show(true);
    }

    private static Thing thing() {
        return new Thing();
    }

    /** Be {@code gun} from now on. */
    void take(Gun gun) {
        if (held != null && held.gun().equals(gun)) return;
        held = props.held(gun);
        body.be(held.prop());
        slides.be(held.slides());
        hammer.be(held.hammer());
        magazine.be(held.magazine());
        round.be(held.round());
        for (Thing t : rounds) t.be(held.round());
        for (Thing t : things) t.shown = false;
    }

    /** Whether it is there at all; {@link #follow} says of each thing whether it is to be seen. */
    void show(boolean on) {
        body.shown = on && held != null;
        if (!body.shown) for (Thing t : things) t.shown = false;
    }

    /** Give it the colour 0xRRGGBB, as light; {@code lit}: how much of its light there is. */
    void dye(int rgb, double lit) {
        for (Thing t : things) dye(t, rgb, lit);
    }

    /** ... of what is in the left hand alone: a magazine, a round. */
    void fills(int rgb, double lit) {
        dye(magazine, rgb, lit);
        dye(round, rgb, lit);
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
        if (!body.shown) return;
        if (slides.prop != null) {
            double[] axis = held.axis();
            put(slides, body.matrix, 0, 0, -back * held.back(), 0);
            if (axis != null && turned != 0) leans(slides, axis[0], axis[1], turned);
            slides.shown = true;
        }
        if (hammer.prop != null) {
            put(hammer, body.matrix, held.hangs()[0], held.hangs()[1], held.hangs()[2], tips);
            hammer.shown = true;
        }
        if (magazine.prop != null) {
            put(magazine, body.matrix, held.feeds()[0] + off[0], held.feeds()[1] + off[1], held.feeds()[2] + off[2], 0);
            magazine.shown = full;
        }
        for (Thing t : rounds) t.shown = false;
        if (held.belt() != null) belt();
        else if (held.kind().launches()) rockets();
        round.shown = brings && round.prop != null;
        if (round.shown) at(round, which == 0 || held.rack() == null ? held.feeds() : held.rack(), bring);
    }

    private void at(Thing t, double[] place, double[] off) {
        put(t, body.matrix, place[0] + off[0], place[1] + off[1], place[2] + off[2], 0);
    }

    /** The cartridges between the box and the gun: with each shot all of them move up by one, and the last of them leave the box empty. */
    private void belt() {
        double[][] runs = held.belt();
        int end = runs.length - 1;
        for (int i = 0; i < rounds.length && i < left; i++) {
            double s = end - (i + 1 - this.runs) * 4;
            if (s < 0 || s > laid * end + 1e-6) continue;
            int a = (int) s, b = Math.min(end, a + 1);
            double k = s - a;
            double[] p = new double[4];
            for (int c = 0; c < 4; c++) p[c] = runs[a][c] + (runs[b][c] - runs[a][c]) * k;
            put(rounds[i], body.matrix, p[0], p[1], p[2], 0);
            leans(rounds[i], 0, 0, p[3]);
            rounds[i].shown = true;
        }
    }

    /** One in its mouth, and a second that waits in the rack until that has gone, and then comes forward out of the tube. */
    private void rockets() {
        if (left > 0) {
            at(rounds[0], held.feeds(), new double[]{0, 0, -0.16 * (1 - runs)});
            rounds[0].shown = runs > 0;
        }
        if (held.rack() != null && (left > 1 || left > 0 && runs <= 0)) {
            at(rounds[1], held.rack(), new double[3]);
            rounds[1].shown = true;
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

    /** ... and then turned over by {@code by} about the line that runs ahead through (x, y) in its own axes: positive brings its left side up. */
    private static void leans(Thing t, double x, double y, double by) {
        float c = (float) Math.cos(by), s = (float) Math.sin(by);
        for (int r = 0; r < 3; r++) {
            float left = t.matrix[r], up = t.matrix[4 + r];
            t.matrix[r] = left * c + up * s;
            t.matrix[4 + r] = up * c - left * s;
            t.matrix[12 + r] += (float) ((left - t.matrix[r]) * x + (up - t.matrix[4 + r]) * y);
        }
    }

    /** A place in the gun's own axes, in the room. */
    double[] at(double[] own, double[] out) {
        float[] m = body.matrix;
        for (int r = 0; r < 3; r++) out[r] = m[r] * own[0] + m[4 + r] * own[1] + m[8 + r] * own[2] + m[12 + r];
        return out;
    }
}
