package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Motion;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.larsons.game.mp.Limbs.LEFT;

/**
 * A bloated corpse as one sees it (3D-Modeling, {@code looter_shooter/bloated.py}): it wades along behind its belly, which goes its own way a moment after the rest of
 * it, and something is alight in there that shows through the splits. Beside somebody it stands, throws its head back and swells, brighter and brighter, until it
 * bursts; shot down it does that before it has quite lain down.
 */
final class Bloated extends Walker {

    static final class Kin extends Walker.Kin {
        final Clip flown;
        final int belly;

        Kin(Model model) {
            super(model, 0.6, (kin, world) -> new Bloated((Kin) kin, world), new String[][]{{"walk a", "jog a", "run a"}}, new double[][]{{0.64, 1.35, 1.73}});
            flown = clip("flown");
            belly = model.skeleton.bone("belly");
        }

        @Override
        String[] own() {
            return new String[]{"belly"};
        }
    }

    /** What is alight in it: the colour of the light it throws round it, and of what flies apart in the end. */
    static final double[] FOUL = {1.0, 0.56, 0.16};
    private static final float[][] SKINS = {{1, 1, 1}, {0.88f, 0.96f, 0.84f}, {1.08f, 0.92f, 0.90f}, {0.82f, 0.82f, 0.92f}};
    /** How long it swells, and how long after it has fallen it bursts, seconds (as the host has it). */
    private static final double SWELLS = 50.0 / Motion.RATE, FUSE = 14.0 / Motion.RATE;

    private final Kin kin;
    /** What shines in it, as a tint. */
    private final float[] glow = {1, 1, 1};
    /** Where its belly is in the room, how fast it goes, and how much larger than it was it is. */
    private final double[] at = new double[3], goes = new double[3];
    private double swells, beats, swelled;
    /** How long after it has fallen it bursts, seconds (less than 0: it has not yet); whether it does just now, and whether it has. */
    private double fuse = -1;
    private boolean bursts, burst;

    Bloated(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        figure.reach = 1.75f;
        figure.ember = Risen.EMBER;
        shines = FOUL;
        String[] hangs = {"tail front left 1", "tail front right 1", "tail back left 1", "tail back right 1", "rope 1", "hair 1"};
        rags = new Rags(sk, hangs, new double[]{0.14, 0.14, 0.14, 0.14, 0.10, 0.16}, new double[]{14, 14, 14, 14, 9, 60});
        for (int s = 0; s < 2; s++) rags.off(limbs.thigh[s], limbs.shin[s], 0.15);
        rags.off(kin.belly, limbs.spine[0], 0.325);
        lies = FUSE;
        crumbles = 0.01;
    }

    @Override
    void dresses(Random n) {
        super.dresses(n);
        boolean shirt = n.nextInt(100) < 70, hairy = n.nextInt(100) < 60;
        float[] skin = SKINS[n.nextInt(SKINS.length)], linen = Risen.LINENS[n.nextInt(Risen.LINENS.length)];
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            float[] tint = switch (p.name) {
                case "Body" -> skin;
                case "Shirt" -> shirt ? linen : null;
                case "Hair" -> hairy ? ONE : null;
                case "Eyes" -> eyes;
                case "Glow" -> glow;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 0.95f;
        swells = swelled = 0;
        beats = n.nextDouble() * 6;
        fuse = -1;
        bursts = burst = false;
    }

    @Override
    void begins() {
        if (state == Monster.FLOWN) acts(kin.flown, 0.05, 1);
    }

    @Override
    void hit(double px, double py, double pz, double dx, double dy, double dz, double hard) {
        super.hit(px, py, pz, dx, dy, dz, hard);
        // (it goes through all of that like a wave)
        goes[0] += dx * hard * 1.3;
        goes[1] += (dy + 0.3) * hard * 1.3;
        goes[2] += dz * hard * 1.3;
    }

    @Override
    void leans(double dt) {
        swells = state == Monster.SWELL ? smooth(ticks / Motion.RATE / SWELLS) : Math.max(0, swells - dt * 3);
        if (swells <= 0) return;
        double shakes = 0.05 * swells * Math.sin(time * 47);
        for (int i = 0; i < 3; i++) limbs.turn(limbs.spine[i], 1, 0, 0, -0.13 * swells + shakes * 0.3);
        limbs.turn(limbs.neck, 1, 0, 0, -0.30 * swells);
        for (int s = 0; s < 2; s++) limbs.turn(limbs.arm[s], 0, 0, 1, (s == LEFT ? 1 : -1) * (0.55 * swells + shakes));
    }

    @Override
    void holds(double dt) {
        if (swells > 0) limbs.turn(limbs.head, 1, 0, 0, -0.55 * swells + 0.06 * swells * Math.sin(time * 39));
        belly(dt, yaw, y + sank);
    }

    /** Its belly hangs on it as on a spring, and grows. */
    private void belly(double dt, double yaw, double low) {
        double c = Math.cos(yaw), s = Math.sin(yaw), lx = limbs.x(kin.belly), ly = limbs.y(kin.belly), lz = limbs.z(kin.belly);
        double[] to = {x + lx * c + lz * s, low + ly, z + lz * c - lx * s};
        if (!placed || Math.abs(to[0] - at[0]) + Math.abs(to[1] - at[1]) + Math.abs(to[2] - at[2]) > 1) {
            System.arraycopy(to, 0, at, 0, 3);
            java.util.Arrays.fill(goes, 0);
        }
        for (double left = dt; left > 0; left -= 1 / 120.0) {
            double t = Math.min(left, 1 / 120.0);
            for (int i = 0; i < 3; i++) {
                goes[i] += ((to[i] - at[i]) * 230 - goes[i] * 7) * t;
                at[i] = to[i] + clamp(at[i] + goes[i] * t - to[i], -0.055, 0.055);
            }
        }
        double dx = at[0] - to[0], dy = at[1] - to[1], dz = at[2] - to[2];
        limbs.move(kin.belly, dx * c - dz * s, dy, dx * s + dz * c);
        grows(dt);
    }

    /** How large its belly is, and how brightly it burns in there. */
    private void grows(double dt) {
        double breath = 0.012 * Math.sin(time * 2.1 + own), k = 1 + breath + 0.24 * swells + 0.03 * swells * Math.sin(time * 41);
        swelled += (k - swelled) * (placed ? Math.min(1, dt * 30) : 1);
        for (int i = 0; i < 3; i++) pose[kin.belly * Skeleton.STRIDE + Skeleton.S + i] *= (float) swelled;
        beats += dt * (2.2 + 20 * swells);
        double beat = 0.5 + 0.5 * Math.sin(beats), hurt = since < 0.4 ? 0.8 * Math.exp(-since * 9) : 0, lit = 0.55 + 0.35 * beat + hurt + swells * (2.6 + 1.6 * beat);
        java.util.Arrays.fill(glow, (float) lit);
        watts = 4.5 * lit;
    }

    @Override
    double gapes() {
        return Math.max(super.gapes(), Math.max(0.50 * swells, state == Monster.FLOWN || state == Monster.HURT ? 0.35 : 0));
    }

    @Override
    void dies(double dt) {
        if (fuse < 0) fuse = was == Monster.SWELL && swells > 0.9 ? 0 : FUSE;
        lies = fuse;
        swells = Math.max(swells, smooth(fall.age / FUSE) * 1.3);
        grows(dt);
        java.util.Arrays.fill(eyes, 1);
        if (fall.age < fuse || burst) return;
        bursts = burst = true;
    }

    @Override
    void swings(double dt, double ground) {
        super.swings(dt, ground);
        int b = kin.belly * 16;
        Rags.room(figure.matrix, all[b + 12], all[b + 13] + 0.05, all[b + 14] + 0.12, heart);
    }

    @Override
    void shows(ShooterCast cast, double dt) {
        if (!bursts) return;
        bursts = false;
        cast.splits(heart[0], heart[1], heart[2]);
    }
}
