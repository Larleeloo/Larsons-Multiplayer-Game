package com.larsons.game.mp;

import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Loot;
import com.larsons.game.shooter.Play;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * What there is to take in a room of the looter-shooter: guns and items hang in the air and turn, and light their place in their own
 * colour; boxes of ammo stand open on the ground, in the colour of what they are full of, until somebody has it. A box's lid then
 * falls shut and it stays where it is, dark.
 */
final class ShooterFinds {

    /** How long something takes to come to where it lies, a box's lid to open once it is there, and to fall shut, seconds. */
    private static final double DROPS = 0.45, OPENS = 0.35, SHUTS = 0.30;
    /** How far a box's lid leans back, radians. */
    private static final double BACK = 1.85;
    /** How much larger than in a hand an item is that hangs there to be seen from far off. */
    private static final double LARGE = 1.9;
    /** How many of them have a lamp of their own at once, up to how far away anybody sees that they light the ground, and how many empty boxes stay. */
    private static final int SHINES = 5, LIT = 45, EMPTIES = 24;

    /** One of them: a gun in as many parts as move, an item, or a box, its lid and what stands in it. */
    private static final class Found {
        Loot loot;
        Arm arm;
        Thing thing, lid, load;
        double since;
    }

    /** A box somebody had, and since when. */
    private record Empty(Thing box, Thing lid, double since) {}

    private final Play play;
    private final ShooterProps props;
    private final ShooterCast cast;
    private final Scene scene;
    private final Found[] found = new Found[Arena.THINGS];
    private final Deque<Empty> empties = new ArrayDeque<>();
    private final Lamp[] shines = new Lamp[SHINES];
    private final double[] near = new double[SHINES];
    private double time;

    ShooterFinds(Play play, Scene scene, ShooterProps props, ShooterCast cast) {
        this.play = play;
        this.scene = scene;
        this.props = props;
        this.cast = cast;
        for (int i = 0; i < found.length; i++) found[i] = new Found();
        for (int i = 0; i < shines.length; i++) shines[i] = new Lamp();
    }

    void update(double dt) {
        time += dt;
        int lit = 0;
        for (int i = 0; i < found.length; i++) {
            Found f = found[i];
            Loot is = play.loot(i);
            if (f.loot != null && !f.loot.equals(is)) gone(f);
            if (is == null) continue;
            if (f.loot == null) comes(f, is);
            double t = Math.min(1, (time - f.since) / DROPS), k = smooth(t), size, y, bright;
            double[] c = own(is.rgb());
            if (is.box()) {
                size = 0.35 + 0.65 * k;
                y = is.y() + 0.55 * Math.sin(Math.PI * t);
                ShooterCast.place(f.thing, is.x(), y, is.z(), i * 1.3, 0, 0);
                bright = 0.75 + 0.12 * Math.sin(time * 2.3 + i);
                y += 0.30;
            } else if (is.item() != null) {
                size = LARGE * (0.35 + 0.65 * k);
                y = is.y() + 0.62 * k + 0.55 * Math.sin(Math.PI * t) + 0.040 * Math.sin(time * 2.0 + i);
                ShooterCast.place(f.thing, is.x(), y, is.z(), time * 1.15 + i * 1.3, 0, 0);
                bright = 0.80 + 0.12 * Math.sin(time * 2.6 + i);
            } else {
                float[] middle = f.arm.held.prop().middle();
                size = f.arm.held.how().large * (0.35 + 0.65 * k);
                y = is.y() + 0.78 * k + 0.55 * Math.sin(Math.PI * t) + 0.045 * Math.sin(time * 1.7 + i);
                // (it turns about its middle, not about its grip)
                double yaw = time * 0.85 + i * 1.3, off = middle[2] * size;
                ShooterCast.place(f.thing, is.x() - Math.sin(yaw) * off, y, is.z() - Math.cos(yaw) * off, yaw, -0.16, 0);
                bright = 0.45 + 0.9 * is.gun().bright();
            }
            for (int m = 0; m < 12; m++) if (m % 4 != 3) f.thing.matrix[m] *= (float) size;
            if (f.arm != null) f.arm.follow();
            else if (is.box()) {
                System.arraycopy(f.thing.matrix, 0, f.load.matrix, 0, 16);
                hangs(f.lid, f.thing, BACK * smooth((time - f.since - DROPS * 0.8) / OPENS));
            }
            double far = cast.far(is.x(), y, is.z());
            // light that stands over it, to be found by, and motes that rise in it
            // (there are more items than guns: theirs is a fainter one)
            double v = (is.item() != null ? 0.17 : 0.30) * bright * k * ShooterCast.faint(far + 0.5), r = c[0], g = c[1], b = c[2];
            scene.streaks.beam(is.x(), is.y(), is.z(), 2.6 * k, 0.12, r * v, g * v, b * v, i * 0.137 % 1);
            scene.streaks.ball(is.x(), y + 0.04, is.z(), 0.42, r * 0.050 * bright, g * 0.050 * bright, b * 0.050 * bright);
            if (far > LIT) continue;
            if (far < 24) cast.dust.motes(is.x(), is.y() + 0.1, is.z(), c, 7 * bright, dt);
            // the nearest of them have a lamp
            boolean spare = lit < SHINES;
            int at = spare ? lit++ : farthest();
            if (!spare && far >= near[at]) continue;
            near[at] = far;
            Lamp lamp = shines[at].set(is.x(), y + 0.25, is.z(), new float[]{(float) r, (float) g, (float) b}, 9 * bright * k);
            lamp.shadow = false;
            if (!scene.lamps.contains(lamp)) scene.lamps.add(lamp);
        }
        for (int i = lit; i < SHINES; i++) scene.lamps.remove(shines[i]);
        for (Empty e : empties) {
            double t = (time - e.since - 0.10) / SHUTS;
            // (it falls the faster the farther it has come, and jumps once)
            hangs(e.lid, e.box, t < 0 ? BACK : t < 1 ? BACK * (1 - t * t) : t < 1.5 ? 0.10 * Math.sin((t - 1) * 2 * Math.PI) : 0);
        }
    }

    /** The light of what has the colour 0xRRGGBB, as bright as light of that colour can be. */
    static double[] own(int rgb) {
        double[] c = {light(rgb >> 16 & 255), light(rgb >> 8 & 255), light(rgb & 255)};
        double most = Math.max(0.05, Math.max(c[0], Math.max(c[1], c[2])));
        for (int i = 0; i < 3; i++) c[i] /= most;
        return c;
    }

    private static double light(int c) {
        return Math.pow(c / 255.0, 2.2);
    }

    private void comes(Found f, Loot is) {
        f.loot = is;
        f.since = time;
        if (is.box()) {
            double[] c = own(is.rgb());
            scene.things.add(f.thing = new Thing(props.box));
            scene.things.add(f.lid = new Thing(props.boxLid));
            scene.things.add(f.load = new Thing(props.boxLoad).dye(c[0], c[1], c[2]));
        } else if (is.item() != null) {
            scene.things.add(f.thing = new Thing(props.items.get(is.item())));
            Arm.dye(f.thing, is.rgb(), 1);
        } else {
            f.arm = new Arm(props, is.gun());
            f.arm.dye(is.gun().rgb(), 1);
            f.thing = f.arm.body;
            scene.things.addAll(f.arm.things);
            cast.hear("find", is.x(), is.y() + 0.5, is.z(), 0.6 + 0.5 * is.gun().bright());
        }
    }

    private void gone(Found f) {
        double[] c = own(f.loot.rgb());
        if (!f.loot.box()) {
            // (what somebody has taken leaves some of its light where it hung)
            if (f.arm != null) scene.things.removeAll(f.arm.things);
            else scene.things.remove(f.thing);
            cast.dust.motes(f.loot.x(), f.loot.y() + 0.55, f.loot.z(), c, 26, 1);
        } else {
            scene.things.remove(f.load);
            cast.dust.motes(f.loot.x(), f.loot.y() + 0.15, f.loot.z(), c, 46, 1);
            cast.hear("lid", f.loot.x(), f.loot.y() + 0.2, f.loot.z(), 1);
            empties.add(new Empty(f.thing, f.lid, time));
            if (empties.size() > EMPTIES) {
                Empty e = empties.remove();
                scene.things.remove(e.box);
                scene.things.remove(e.lid);
            }
        }
        f.loot = null;
        f.arm = null;
        f.thing = f.lid = f.load = null;
    }

    /** Put the lid of {@code box} where it is when it is open so far (radians): 0 is shut. */
    private void hangs(Thing lid, Thing box, double open) {
        float[] m = M4.identity();
        double s = Math.sin(open), c = Math.cos(open);
        m[5] = (float) c;
        m[6] = (float) -s;
        m[9] = (float) s;
        m[10] = (float) c;
        for (int i = 0; i < 3; i++) m[12 + i] = (float) props.boxHangs[i];
        System.arraycopy(M4.mul(box.matrix, m), 0, lid.matrix, 0, 16);
    }

    private int farthest() {
        int at = 0;
        for (int i = 1; i < near.length; i++) if (near[i] > near[at]) at = i;
        return at;
    }

    private static double smooth(double t) {
        double k = Math.clamp(t, 0.0, 1.0);
        return k * k * (3 - 2 * k);
    }
}
