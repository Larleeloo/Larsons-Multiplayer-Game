package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Monster;

import java.util.Arrays;

import static com.larsons.game.mp.Limbs.LEFT;

/**
 * A monster that hangs in the air in robes with nothing under them. No clip moves it: it leans into the way it drifts, banks as it turns, sways and rises and sinks a little all the time, and
 * its robes trail behind. What its arms do is its kind's own ({@link #holds}).
 */
abstract class Floater extends Bodied {

    static class Kin extends Bodied.Kin {
        Kin(Model model, double claws, java.util.function.BiFunction<Bodied.Kin, Ground, Creature> makes) {
            super(model, claws, makes);
        }
    }

    /** What its robes hang on. */
    Rags rags;
    /** How far under the rules' lowest point of it the ground it would stand on is, metres. */
    double under = 0.12;
    /** How far it bobs, metres, and how far it comes up out of the ground when it rises. */
    double bobs = 0.05, deep = 1.7;
    /** How far it leans ahead and over to its right as it goes, radians; how much it is after somebody just now, 0 to 1. */
    double lean, bank, chases;
    /** How far it leans ahead when it hangs still, and how much of its speed goes into its lean. */
    double stoops = 0.05, tips = 0.095;
    /** How much of what its head leans out over its middle is taken back by its hips. */
    double about = 0.6;
    /** Where each wrist is and where it goes, from its own shoulder: out to its own side, up and ahead, metres. */
    final double[][] wrist = new double[2][3], goes = new double[2][3];
    /** How each hand is turned, and how it is to be: which way its fingers point (0 to 2) and which way its palm faces (3 to 5), out to its own side, up and ahead. */
    final double[][] palms = new double[2][6], faces = new double[2][6];
    /** How far its fingers are bent just now, and are to be: 0 straight, 1 claws. */
    final double[] bent = {0.5, 0.5}, bends = {0.5, 0.5};
    /** How quickly its hands go where they are to be: the share of the way in a second, as exp(-that). */
    double quick = 7;

    Floater(Kin kin, Ground world) {
        super(kin, world);
        figure.middle = 1.05f;
        figure.reach = 2.0f;
    }

    /** A new state has just begun (or it has just come). */
    void begins() {}

    /** Where its hands go this frame ({@link #goes}, {@link #faces}, {@link #bends}), and what else its kind does before they are put there; {@link #limbs} has its back already. */
    abstract void holds(double dt);

    /** What its hands hold, once they are where they are to be. */
    void takes(double dt) {}

    /** How far it is up out of the ground, 0 to 1. */
    double up() {
        return state == Monster.RISE ? smooth(ticks / Monster.RISES) : 1;
    }

    /** How much of it one sees as it comes up out of the ground, {@code u} of the way there: all of it at once, unless its kind says otherwise. */
    double shows(double u) {
        return 1;
    }

    /** What its back does on top of leaning and swaying: called before {@link #holds}. */
    void bows(double dt) {}

    @Override
    void moves(double dt) {
        if (!placed) {
            lean = bank = chases = 0;
            for (int s = 0; s < 2; s++) Arrays.fill(wrist[s], 0);
        }
        if (state != was) begins();
        rests(pose);
        limbs.take(pose);
        double u = up();
        sank = -under - deep * (1 - u) + bobs * (Math.sin(time * 1.7 + own) + 0.36 * Math.sin(time * 3.1 + own * 2));
        if (state == Monster.RISE) figure.gone = (float) (1 - shows(u));
        else figure.gone = 0;
        floats(dt);
        bows(dt);
        // (its head stays about where the rules have it, and the rest of it swings under that)
        limbs.move(limbs.hips, -about * limbs.x(limbs.head), 0, -about * limbs.z(limbs.head));
        for (int s = 0; s < 2; s++) bends[s] = 0.6;
        holds(dt);
        for (int s = 0; s < 2; s++) reaches(s, dt);
        takes(dt);
    }

    private void floats(double dt) {
        double c = Math.cos(yaw), s = Math.sin(yaw), ahead = vx * s + vz * c, aside = vx * c - vz * s;
        double to = stoops + clamp(ahead * tips, -0.30, 0.38);
        if (state == Monster.FLOWN) to = -0.42 * (1 - smooth(ticks / Monster.FLIES));
        lean += (to - lean) * Math.min(1, dt * (state == Monster.FLOWN ? 14 : 4));
        bank += (clamp(-aside * 0.085 - turning * 0.05, -0.34, 0.34) - bank) * Math.min(1, dt * 4);
        chases = clamp(chases + ((state == Monster.WALK || state == Monster.HURT) && ahead > 0.8 ? dt : -dt) * 2.2, 0, 1);
        double over = lean + 0.7 * bowed, aslant = bank + 0.6 * leant + 0.045 * Math.sin(time * 1.15 + own), nod = 0.035 * Math.sin(time * 1.7 + own + 0.8);
        limbs.turn(limbs.hips, 1, 0, 0, over);
        limbs.turn(limbs.hips, 0, 0, 1, aslant);
        for (int i = 0; i < 3; i++) {
            limbs.turn(limbs.spine[i], 1, 0, 0, nod * 0.6 + 0.20 * bowed);
            limbs.turn(limbs.spine[i], 0, 0, 1, -0.35 * aslant + 0.15 * leant);
        }
        limbs.turn(limbs.neck, 1, 0, 0, -0.045 * bowing - 0.55 * (over - stoops));
    }

    /** Three numbers so much nearer to where they are to be. */
    static void towards(double[] at, double a, double b, double c, double by) {
        at[0] += (a - at[0]) * by;
        at[1] += (b - at[1]) * by;
        at[2] += (c - at[2]) * by;
    }

    /** A hand turned so much nearer to this: which way its fingers point, which way its palm faces (out to its own side, up, ahead). */
    final void turns(int side, double fx, double fy, double fz, double px, double py, double pz, double by) {
        double[] f = faces[side], to = {fx, fy, fz, px, py, pz};
        for (int k = 0; k < 6; k++) f[k] += (to[k] - f[k]) * by;
    }

    private void reaches(int s, double dt) {
        double side = s == LEFT ? 1 : -1, k = placed ? 1 - Math.exp(-dt * quick) : 1;
        for (int i = 0; i < 3; i++) wrist[s][i] += (goes[s][i] - wrist[s][i]) * k;
        for (int i = 0; i < 6; i++) palms[s][i] += (faces[s][i] - palms[s][i]) * k;
        bent[s] += (bends[s] - bent[s]) * k;
        double[] w = wrist[s], p = palms[s], chest = limbs.turn(limbs.spine[2], new double[4]);
        // (the shoulder goes along a little)
        limbs.turn(limbs.shoulder[s], 0, 1, 0, -side * clamp(w[2] - 0.25, -0.2, 0.3) * 0.7);
        limbs.turn(limbs.shoulder[s], 0, 0, 1, side * clamp(w[1] + 0.1, -0.2, 0.4) * 0.5);
        int a = limbs.arm[s];
        double[] to = Limbs.rotate(chest, side * w[0], w[1], w[2], new double[3]), way = Limbs.rotate(chest, side * 0.85, -0.75, -0.40, new double[3]);
        limbs.reach(s, limbs.x(a) + to[0], limbs.y(a) + to[1], limbs.z(a) + to[2], way[0], way[1], way[2]);
        double[] f = Limbs.rotate(chest, side * p[0], p[1], p[2], new double[3]), q = Limbs.rotate(chest, side * p[3], p[4], p[5], new double[3]);
        limbs.hold(s, flat(f[0], f[1], f[2], q[0], q[1], q[2]), 0.45);
        grips(s, bent[s] - 0.5 + 0.06 * Math.sin(time * 1.9 + s * 2.3 + own));
    }

    @Override
    void swings(double dt, double ground) {
        // (what comes up through the floor does not lie on it)
        double floor = fall != null ? ground : Math.min(y, y + sank) - 0.6;
        if (rags != null) rags.update(dt, all, figure.bones, figure.matrix, floor);
        int h = limbs.spine[2] * 16;
        Rags.room(figure.matrix, all[h + 12], all[h + 13] + 0.02, all[h + 14] + 0.05, heart);
    }

    /** There is hardly any body in it. */
    @Override
    double legs() {
        return 0.15;
    }

    @Override
    double flinches(double high) {
        return 0.55 + 0.45 * super.flinches(high);
    }
}
