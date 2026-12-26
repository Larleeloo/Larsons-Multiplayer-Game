package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Monster;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * The grave hound as one sees it (3D-Modeling, {@code looter_shooter/hound.py}). No recording moves it: its paws are put on the ground one after another ({@link Steps}), in the order of a walk,
 * of a trot or of a gallop as it goes faster, and its back does what a dog's does over them: it arches as the hind paws come in under it and stretches as they push off. It has a
 * person's bones by name, its forelegs are arms, its hocks ankles.
 */
final class Hound extends Bodied {

    static final class Kin extends Bodied.Kin {
        Kin(Model model) {
            super(model, 0, (kin, world) -> new Hound((Kin) kin, world));
        }
    }

    private static final float[][] COATS = {{1, 1, 1}, {0.62f, 0.60f, 0.64f}, {1.25f, 1.08f, 0.88f}, {0.92f, 0.96f, 1.04f}, {0.80f, 0.66f, 0.56f}};
    /** Where its paws come down under it: how far to its side, how far ahead the fore ones and the hind ones; and how high its hips and its chest are carried. */
    private static final double SIDE = 0.100, FORE = 0.335, HIND = -0.355, HIPS = 0.745, CHEST = 0.776;
    /** Ticks: it crouches before it leaps, and snaps. */
    private static final double CROUCHES = 18, BITES = 18;

    private final Rags rags;
    private final Steps steps;
    /** Its paws: the fore ones by {@link Limbs#LEFT} and {@link Limbs#RIGHT}, then the hind ones. */
    private final Steps.Foot[] paws;
    private final double[][] restHand = new double[2][], restFoot = new double[2][], restToes = new double[2][];
    private final double[] wrist = new double[3], hock = new double[3], at = new double[3];
    /** How high over its own ground the ground is under its forelegs and its hind legs. */
    private double fore, hind;
    /** How far it is into a gallop, how arched its back is, how low it is carried, how far its nose is up, how far it bends to its left. */
    private double gallops, arch, low, nose, bends, shakes, bit = 9;

    private Hound(Kin kin, Ground world) {
        super(kin, world);
        size = 0.70;
        girth = 1.30;
        crown[1] = -0.03;
        crown[2] = 0.17;
        figure.middle = 0.58f;
        figure.reach = 1.35f;
        figure.ember = Risen.EMBER;
        rags = new Rags(sk, new String[]{"tail 1", "chain 1"}, new double[]{0.125, 0.092}, new double[]{16, 1.5});
        rags.off(limbs.hips, limbs.spine[1], 0.08).off(limbs.spine[1], limbs.neck, 0.15);
        for (int s = 0; s < 2; s++) rags.off(limbs.thigh[s], limbs.shin[s], 0.055).off(limbs.arm[s], limbs.fore[s], 0.045);
        paws = new Steps.Foot[]{new Steps.Foot(SIDE, FORE, 0.22), new Steps.Foot(-SIDE, FORE, 0.72), new Steps.Foot(SIDE, HIND, 0), new Steps.Foot(-SIDE, HIND, 0.5)};
        steps = new Steps(world.rays, paws);
        steps.slack = 0.10;
        steps.shuffles = 1.7;
        for (int s = 0; s < 2; s++) {
            restHand[s] = limbs.turn(limbs.hand[s], new double[4]);
            restFoot[s] = limbs.turn(limbs.foot[s], new double[4]);
            restToes[s] = limbs.turn(limbs.toes[s], new double[4]);
        }
        lies = 1.1;
        crumbles = 1.6;
    }

    @Override
    void dresses(Random n) {
        float[] coat = COATS[n.nextInt(COATS.length)];
        boolean chained = n.nextInt(100) < 55, shaggy = n.nextInt(100) < 78;
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : figure.model.parts) {
            float[] tint = switch (p.name) {
                case "Body" -> coat;
                case "Fur" -> shaggy ? coat : null;
                case "Collar" -> chained ? ONE : null;
                case "Eyes" -> eyes;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 0.58f;
        steps.anew();
        steps.round = n.nextDouble();
        rags.anew();
        fore = hind = gallops = arch = low = nose = bends = shakes = 0;
        bit = 9;
    }

    @Override
    double flinches(double high) {
        return Math.max(0, Math.min(1, (high - 0.1) / 0.4));
    }

    /** It pants; it opens wide to bite, and shuts. */
    @Override
    double gapes() {
        if (state == Monster.STRIKE) return ticks < BITES - 4 ? 0.42 * smooth(ticks / 9) : -0.30;
        if (bit < 0.35) return -0.30;
        if (state == Monster.LEAP) return ticks < CROUCHES ? -0.15 : 0.45;
        if (state == Monster.FLOWN || state == Monster.HURT) return 0.25;
        return -0.10 + (0.07 + 0.05 * gallops) * Math.sin(time * (5 + 5 * gallops) + own);
    }

    // ------------------------------------------------------------------------------------------------ how it goes

    @Override
    void moves(double dt) {
        System.arraycopy(of.stands, 0, pose, 0, pose.length);
        limbs.take(pose);
        boolean up = state == Monster.CLIMB || state == Monster.GRAVE || state == Monster.RISE, leaps = state == Monster.LEAP, flown = state == Monster.FLOWN;
        if (state != was) {
            if (was == Monster.STRIKE) bit = 0;
            if (was == Monster.CLIMB || was == Monster.GRAVE || was == Monster.RISE || was == Monster.FLOWN || was == Monster.LEAP) {
                steps.anew();
                eases(was == Monster.LEAP ? 0.12 : 0.2);
            } else if (flown || up) eases(0.10);
        }
        bit += dt;
        double u = clamp(ticks / Monster.RISES, 0, 1);
        sank = state == Monster.RISE ? -1.15 * (1 - smooth(u / 0.9)) : 0;
        boolean flies = leaps && ticks >= CROUCHES;
        double k = placed ? Math.min(1, dt * 12) : 1;
        fore += ((up || flies ? 0 : clamp(under(0, 0.32, 0.7), -0.45, 0.55)) - fore) * k;
        hind += ((up || flies ? 0 : clamp(under(0, -0.36, 0.7), -0.45, 0.55)) - hind) * k;
        bends += (clamp(turning * 0.16, -0.45, 0.45) - bends) * Math.min(1, dt * 8);
        if (up) climbs(dt);
        else if (flies) leaps(dt);
        else if (flown) thrown(dt);
        else runs(dt);
        looks(dt, up ? 0.4 : flown ? 0.2 : 0.8, 1.0, -0.6, 0.8);
        // it tears at what it has bitten
        shakes = bit < 0.45 ? Math.sin(bit * 46) * 0.30 * (1 - bit / 0.45) : 0;
        if (shakes != 0) {
            limbs.turn(limbs.neck, 0, 1, 0, shakes);
            limbs.turn(limbs.head, 0, 0, 1, shakes * 0.8);
        }
    }

    /** On its paws, however fast; and what it does with its head meanwhile. */
    private void runs(double dt) {
        double v = speed, trots = smooth((v - 1.0) / 1.0), fast = smooth((v - 3.0) / 1.3), goes = smooth(v / 0.7);
        gallops += (fast - gallops) * (placed ? Math.min(1, dt * 5) : 1);
        double g = gallops, stride = 0.78 + 0.29 * v, stands = (0.62 - 0.18 * trots) * (1 - g) + 0.24 * g, high = 0.08 + 0.03 * trots + 0.05 * g;
        paws[0].begins = (0.22 + 0.30 * trots) * (1 - g) + 0.62 * g;
        paws[1].begins = (0.72 + 0.30 * trots) * (1 - g) + 1.50 * g;
        paws[3].begins = 0.5 * (1 - g) + 0.11 * g;
        for (int i = 0; i < 4; i++) paws[i].left = (i % 2 == 0 ? 1 : -1) * (SIDE - 0.03 * g);
        double crouch = state == Monster.LEAP ? smooth(ticks / (CROUCHES * 0.75)) : 0, bites = 0, lunges = 0;
        if (state == Monster.STRIKE) {
            bites = smooth(ticks / 8) * (1 - smooth((ticks - 9) / 7));
            lunges = smooth((ticks - 8) / 8);
        } else if (bit < 0.3) lunges = 1 - smooth(bit / 0.3);
        steps.update(dt, x, y, z, yaw, vx, vz, turning, stride, stands, high);
        stepped = steps.put && v > 0.4;
        double round = 2 * Math.PI * steps.round, two = 2 * round;
        // gathered, its hind paws under it, just before they come down; stretched as they have pushed off
        double wave = Math.cos(round - 2 * Math.PI * 0.94);
        arch = g * wave + 0.35 * crouch + 0.25 * bites - 0.18 * lunges;
        double breath = 0.006 * Math.sin(time * 2.4 + own) * (1 - goes), bob = goes * (1 - g) * (0.012 + 0.012 * trots) * Math.cos(two - 1.2);
        double hipsUp = hind - 0.055 * g - 0.050 * g * Math.cos(round - 2 * Math.PI * 0.17) + bob + breath - 0.13 * crouch - 0.05 * bites + 0.01 * lunges;
        double chestUp = fore - 0.075 * g - 0.050 * g * Math.cos(round - 2 * Math.PI * 0.68) + bob - breath - 0.17 * crouch - 0.03 * bites - 0.05 * lunges - 0.012 * (1 - g);
        double sway = goes * (1 - g) * 0.07 * Math.cos(round);
        trunk(hipsUp, chestUp, -0.075 * crouch - 0.06 * bites + 0.10 * lunges, sway, 0.10 * g);
        double c = Math.cos(yaw), s = Math.sin(yaw);
        for (int i = 0; i < 4; i++) {
            Steps.Foot f = paws[i];
            double dx = f.x - x, dz = f.z - z, t = steps.round - f.begins, h;
            t -= Math.floor(t);
            if (f.up < 0) {
                double p = clamp(t / stands, 0, 1);
                h = goes * (-0.22 * (1 - smooth(p / 0.4)) + (0.45 + 0.35 * g) * smooth((p - 0.55) / 0.45));
            } else {
                double q = f.up;
                h = goes * ((0.45 + 0.35 * g) + (0.95 + 0.25 * g - (0.45 + 0.35 * g)) * smooth(q / 0.35) - (1.17 + 0.25 * g) * smooth((q - 0.45) / 0.5)) + (1 - goes) * 0.5 * Math.sin(Math.PI * q);
            }
            leg(i, dx * c - dz * s, f.y - y, dx * s + dz * c, h, f.way[0] * c - f.way[2] * s, f.way[1], f.way[0] * s + f.way[2] * c);
        }
    }

    /**
     * Its trunk: how much higher than when it stands its hips and its chest are, how far ahead of where it stands all of it is, how far its hips sway to its left, and how
     * far its head is stretched out. Its back is arched by {@link #arch}, bent by {@link #bends}, and by what hits it.
     */
    private void trunk(double hipsUp, double chestUp, double ahead, double sway, double stretched) {
        double pitch = -Math.atan2(chestUp - hipsUp, 0.50) - bowed * 0.35, bend = 0.40 * arch;
        limbs.turn(limbs.hips, 1, 0, 0, pitch - bend);
        limbs.turn(limbs.hips, 0, 1, 0, sway - bends * 0.5);
        limbs.turn(limbs.hips, 0, 0, 1, leant * 0.5 - bends * 0.35);
        limbs.move(limbs.hips, 0, hipsUp + 0.05 * Math.max(0, arch), ahead + 0.05 * arch);
        for (int i = 0; i < 3; i++) {
            limbs.turn(limbs.spine[i], 1, 0, 0, bend * 0.66 + bowed * 0.12);
            limbs.turn(limbs.spine[i], 0, 1, 0, (bends * 1.3 - sway * 1.6) / 3 + leant * 0.25);
        }
        // its head stays where it was, whatever the chest does under it
        double chest = pitch + bend;
        limbs.turn(limbs.neck, 1, 0, 0, -0.55 * chest + 0.28 * stretched * 4 * 0.5 - bowing * 0.010);
        limbs.turn(limbs.head, 1, 0, 0, -0.35 * chest - 0.14 * stretched);
        nose = chest;
    }

    /**
     * A leg, its paw on (or over) the place (px, py, pz) in its own space: {@code h}, how far it has rolled over its toes, or is folded back in the air, radians; and which way the
     * ground faces there.
     */
    private void leg(int i, double px, double py, double pz, double h, double wx, double wy, double wz) {
        int s = i % 2;
        double tilt = Math.atan2(wz, Math.max(0.2, wy)), over = Math.atan2(wx, Math.max(0.2, wy));
        double a = h + tilt, c = Math.cos(a), n = Math.sin(a);
        double[] turned = Limbs.then(Limbs.about(1, 0, 0, a), Limbs.about(0, 0, 1, -over));
        if (i < 2) {
            // from the toes it stands on back to its wrist
            double y = 0.158, z = -0.120, up = y * c - z * n, back = y * n + z * c;
            // its shoulder goes with it
            limbs.turn(limbs.shoulder[s], 1, 0, 0, -clamp((pz - FORE) * 0.95, -0.42, 0.42));
            wrist[0] = px;
            wrist[1] = py + up;
            wrist[2] = pz + 0.047 + back;
            limbs.reach(s, wrist[0], wrist[1], wrist[2], (s == LEFT ? 1 : -1) * 0.12, 0, -1);
            limbs.set(limbs.hand[s], Limbs.then(restHand[s], turned));
        } else {
            double y = 0.222, z = -0.120, up = y * c - z * n, back = y * n + z * c;
            hock[0] = px;
            hock[1] = py + up;
            hock[2] = pz + 0.030 + back;
            limbs.step(s, hock[0], hock[1], hock[2], (s == LEFT ? 1 : -1) * 0.18, 0, 1);
            limbs.set(limbs.foot[s], Limbs.then(restFoot[s], turned));
            limbs.set(limbs.toes[s], Limbs.then(restToes[s], Limbs.about(1, 0, 0, tilt + Math.max(0, h - 1.0))));
        }
    }

    /** In the air: stretched out, its forepaws ahead of it; before it comes down it draws them in and brings the hind ones up. */
    private void leaps(double dt) {
        double t = (ticks - CROUCHES) / 60, out = smooth(t / 0.13), in = smooth((t - 0.30) / 0.22);
        arch = -0.75 * out + 0.95 * in;
        gallops = 1;
        trunk(0.05 * out - 0.04 * in, 0.10 * out - 0.10 * in, 0.05, 0, 0.10);
        for (int i = 0; i < 4; i++) {
            double side = i % 2 == 0 ? 1 : -1, own_ = 0.03 * side;
            if (i < 2) leg(i, side * 0.085, 0.02 + (0.36 + own_) * out - 0.26 * in, FORE + (0.30 + own_) * out - 0.10 * in, 0.55 * out - 0.45 * in, 0, 1, 0);
            else leg(i, side * 0.090, 0.02 + (0.30 - own_) * out - 0.16 * in, HIND - (0.42 - own_) * out + 0.62 * in, 1.25 * out - 0.75 * in, 0, 1, 0);
        }
    }

    /** Thrown back: up on its hind legs, its forepaws beating the air, down again and sliding. */
    private void thrown(double dt) {
        double u = clamp(ticks / Monster.FLIES, 0, 1), up = Math.sin(Math.PI * Math.min(1, u * 1.15)), slides = smooth((u - 0.6) / 0.35);
        arch = 0.55 * up - 0.2 * slides;
        gallops *= Math.max(0, 1 - dt * 6);
        trunk(-0.13 * up - 0.05 * slides, 0.24 * up - 0.09 * slides, -0.05 * up, 0.10 * Math.sin(own + u * 6), 0);
        for (int i = 0; i < 4; i++) {
            double side = i % 2 == 0 ? 1 : -1, beats = Math.sin(time * 19 + own + i * 2.2);
            if (i < 2) leg(i, side * (0.11 + 0.03 * slides), (0.34 + 0.09 * beats) * up, FORE + 0.10 * up + 0.12 * slides + 0.06 * beats * up, 0.9 * up - 0.15 * slides, 0, 1, 0);
            else leg(i, side * 0.12, 0.02 * up, HIND + 0.16 * up + 0.05 * i * slides, 0.2 * up, 0, 1, 0);
        }
    }

    /** Up a wall, its forepaws hooked over the edge and its hind ones running against it; or out of a grave, or up through a floor. */
    private void climbs(double dt) {
        double c = Math.cos(yaw), s = Math.sin(yaw), ey, ez;
        if (edge != null) {
            ey = edge[1] - y;
            ez = clamp((edge[0] - x) * s + (edge[2] - z) * c, -0.7, 0.8);
        } else {
            ey = Math.max(0, -sank);
            ez = 0.30;
        }
        // so much of it hangs still; the rest is over the edge already
        double hangs = smooth((ey - 0.04) / 0.50), over = 1 - hangs, run = time * 15 + own;
        arch += (0.25 * Math.sin(run) * hangs - arch) * Math.min(1, dt * 12);
        double steep = 1.05 * hangs;
        limbs.turn(limbs.hips, 1, 0, 0, -steep - 0.4 * arch);
        limbs.turn(limbs.hips, 0, 1, 0, 0.08 * Math.sin(run * 0.5));
        limbs.move(limbs.hips, 0, -0.18 * hangs, (0.30 + Math.min(0, ez - 0.30)) * hangs);
        for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], 1, 0, 0, 0.27 * arch + 0.05 * hangs);
        limbs.turn(limbs.neck, 1, 0, 0, 0.45 * steep);
        limbs.turn(limbs.head, 1, 0, 0, 0.35 * steep);
        nose = -steep;
        for (int i = 0; i < 4; i++) {
            double side = i % 2 == 0 ? 1 : -1, beat = Math.sin(run + (i % 2 == 0 ? 0 : Math.PI));
            if (i < 2) {
                double hy = Math.min(ey + 0.02, limbs.y(limbs.arm[i]) + 0.22) + 0.05 * Math.max(0, beat) * hangs, hz = ez + 0.10 + 0.05 * beat * hangs;
                leg(i, side * 0.12, hy * hangs, hz * hangs + FORE * over, 0.25 * hangs, 0, 1, 0);
            } else {
                double y0 = Math.max(0, 0.16 + 0.15 * beat), z0 = Math.min(ez - 0.10, 0.20) - 0.05 * beat;
                leg(i, side * 0.12, y0 * hangs, z0 * hangs + HIND * over, 1.05 * hangs, 0, 1, 0);
            }
        }
    }

    @Override
    void swings(double dt, double ground) {
        if (state == Monster.CLIMB || state == Monster.GRAVE || state == Monster.RISE) ground -= 1.5;
        rags.update(dt, all, figure.bones, figure.matrix, ground);
    }
}
