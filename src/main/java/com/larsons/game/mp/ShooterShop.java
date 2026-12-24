package com.larsons.game.mp;

import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Stash;

/**
 * The shop's cabinet in the looter-shooter's gatehouse. What it has for the player who looks at it - everyone sees their own offers -
 * hangs in its six niches, each lit in the colour of the gun in it; a niche goes dark when its gun is sold.
 */
final class ShooterShop {

    /** How long a niche takes to light up, or to go dark, seconds. */
    private static final double LIGHTS = 0.5;
    /** The lamp behind the head of its arch: watts, how far it reaches, metres (its light would go through the boards), and how white it is. */
    private static final double WATTS = 11, REACH = 1.15, WHITE = 0.30;

    /** One niche: the gun in it, its lamps, and how far it is lit, 0 to 1. */
    private static final class Niche {
        Gun gun;
        Arm arm;
        final Thing bar;
        final Lamp lamp = new Lamp();
        double lit;

        Niche(Thing bar) {
            this.bar = bar;
        }
    }

    private final ShooterProps props;
    private final Scene scene;
    private final double[] at;
    private final Niche[] niches = new Niche[Stash.OFFERS];
    private double time;

    /** At {@code at}: where it stands and the way it faces, as {@link com.larsons.game.shooter.Layout#shop} has it. */
    ShooterShop(ShooterProps props, Scene scene, double[] at) {
        this.props = props;
        this.scene = scene;
        this.at = at;
        scene.things.add(new Thing(props.shop).stand(at[0], at[1], at[2], null, at[3]));
        for (int i = 0; i < niches.length; i++) {
            Niche n = niches[i] = new Niche(new Thing(props.shopLamps[i]).stand(at[0], at[1], at[2], null, at[3]).dye(0, 0, 0));
            n.lamp.shadow = false;
            scene.things.add(n.bar);
        }
    }

    /** {@code dt} seconds on; it has {@code offers} (null in there: sold). */
    void update(double dt, Gun[] offers) {
        // (whoever comes in finds all of them lit)
        boolean first = time == 0;
        time += Math.max(1e-6, dt);
        double c = Math.cos(at[3]), s = Math.sin(at[3]);
        for (int i = 0; i < niches.length; i++) {
            Niche n = niches[i];
            Gun g = offers[i];
            if (n.gun == null ? g != null : !n.gun.equals(g)) {
                if (n.arm != null) scene.things.removeAll(n.arm.things);
                n.gun = g;
                n.arm = g == null ? null : new Arm(props, g);
                if (n.arm != null) {
                    n.arm.dye(g.rgb(), 1);
                    scene.things.addAll(n.arm.things);
                    n.lit = first ? 1 : 0;
                }
            }
            n.lit = g == null ? Math.max(0, n.lit - dt / LIGHTS) : Math.min(1, n.lit + dt / LIGHTS);
            double[] own = props.niches[i], of = g == null ? new double[]{0.2, 0.2, 0.2} : ShooterFinds.own(g.rgb());
            double x = at[0] + own[0] * c + own[2] * s, y = at[1] + own[1], z = at[2] + own[2] * c - own[0] * s, k = n.lit * n.lit * (3 - 2 * n.lit);
            n.bar.dye(of[0] * k, of[1] * k, of[2] * k);
            float[] light = new float[3];
            for (int m = 0; m < 3; m++) light[m] = (float) (of[m] + (1 - of[m]) * WHITE);
            n.lamp.set(x + 0.11 * s, y + 0.19, z + 0.11 * c, light, WATTS * k);
            n.lamp.reach = (float) REACH;
            if (k > 0 && !scene.lamps.contains(n.lamp)) scene.lamps.add(n.lamp);
            else if (k <= 0) scene.lamps.remove(n.lamp);
            if (n.arm == null) continue;
            // its left side to the front, its muzzle to the left; it hangs by a thread and is never quite still
            float[] middle = n.arm.held.prop().middle();
            double size = Math.min(n.arm.held.how().large, 0.90 * props.nicheWide / n.arm.held.prop().size()[2]), yaw = at[3] - Math.PI / 2 + 0.05 * Math.sin(time * 0.7 + i * 1.9);
            double cy = Math.cos(yaw), sy = Math.sin(yaw), mx = middle[0] * size, mz = middle[2] * size;
            ShooterCast.place(n.arm.body, x - mx * cy - mz * sy, y - middle[1] * size, z - mz * cy + mx * sy, yaw, 0, 0);
            for (int m = 0; m < 12; m++) if (m % 4 != 3) n.arm.body.matrix[m] *= (float) size;
            n.arm.follow();
        }
    }
}
