package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Motion;

import java.util.function.BiFunction;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * A monster on its feet. How it walks, hurries and runs are recordings of people, bent into its own gait in the workshop (3D-Modeling, {@code looter_shooter});
 * so are some of the things it does once. The rest is worked out on top of them: its feet stand on the ground there is, it leans into its turns, it takes a
 * hit, and it climbs out over an edge with its hands. What only its own kind does ({@link #begins}, {@link #leans}, {@link #holds}) comes in between.
 */
abstract class Walker extends Bodied {

    static class Kin extends Bodied.Kin {
        /** By manner, and in each: walking, hurrying, running; and how fast each of those was recorded, metres a second. */
        final Clip[][] gaits;
        final double[][] speeds;
        final Clip idle;

        Kin(Model model, double claws, BiFunction<Bodied.Kin, Ground, Creature> makes, String[][] gaits, double[][] speeds) {
            super(model, claws, makes);
            this.gaits = new Clip[gaits.length][];
            for (int i = 0; i < gaits.length; i++) {
                this.gaits[i] = new Clip[gaits[i].length];
                for (int j = 0; j < gaits[i].length; j++) this.gaits[i][j] = clip(gaits[i][j]);
            }
            this.speeds = speeds;
            idle = clip("idle");
        }
    }

    private final Kin kin;
    final Gait gait;
    private final float[] other;
    private final double[][] restFoot;
    /** What hangs from it; null: nothing. */
    Rags rags;
    /** Which manner of gait it has. */
    int manner;
    /** How much of each it leans into a turn, and how far it does just now. */
    double bank;
    /** How much of what it holds hangs on its back, for it climbs with both hands: 1 all of it, and down to 0 while it takes it up again. */
    private double slung;
    /** What it does once: the recording, how far into it, how much of it its legs do. */
    Clip act;
    double acted;
    private double legs;
    /** How high over its own ground the ground is under each foot, and which way it faces there. */
    private final double[] under = new double[2];
    private final double[][] slope = {{0, 1, 0}, {0, 1, 0}};

    Walker(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        gait = new Gait(sk);
        other = sk.newPose();
        restFoot = new double[][]{limbs.turn(limbs.foot[0], new double[4]), limbs.turn(limbs.foot[1], new double[4])};
    }

    /** Another one comes: its manner of going, in what step it is; what it wears is its kind's to say. */
    @Override
    void dresses(java.util.Random n) {
        manner = n.nextInt(kin.gaits.length);
        gait.phase = n.nextDouble();
        act = null;
        bank = slung = 0;
        if (rags != null) rags.anew();
    }

    /** Its state is another one than a moment ago ({@link #was}). */
    abstract void begins();

    /** What its kind does with its trunk, before its feet are put on the ground. */
    void leans(double dt) {}

    /** ... and with its hands, after that. */
    void holds(double dt) {}

    /** What it holds, while its hands are at the edge it climbs over ({@link #slings}). */
    void carries(double dt) {}

    /** How fast its legs go, metres a second (0: it stands). */
    double paces() {
        return state == Monster.WALK || state == Monster.HURT || state == Monster.STRIKE ? speed : 0;
    }

    /** Whether it is on its way over an edge. */
    final boolean climbing() {
        return state == Monster.CLIMB || state == Monster.GRAVE || state == Monster.RISE;
    }

    @Override
    void moves(double dt) {
        bank += (clamp(-turning * speed * 0.035, -0.22, 0.22) - bank) * Math.min(1, dt * 9);
        if (state != was) {
            if (climbing()) act = null;
            begins();
            if (was == Monster.CLIMB || was == Monster.GRAVE) eases(0.28);
        }
        clips(dt);
        limbs.take(pose);
        bends();
        double w = climbing() ? 1 : 0;
        slung = w == 0 ? Math.max(0, slung - dt / 0.55) : state == Monster.CLIMB ? Math.min(1, slung + dt / 0.2) : 1;
        if (w == 0) leans(dt);
        if (w < 1) feet(dt, 1 - w);
        if (w > 0) climbs(w);
        looks(dt, 0.75 * (1 - w), 0.95, -0.6, 0.7);
        if (w == 0) holds(dt);
        else carries(dt);
    }

    /**
     * Where what it holds is while that hangs on its back, and on its way from there round its right side into its hands: {@code at} and the ways {@code way} and {@code face}
     * ({@link Held#lies}) go so far toward {@code back}, the same three as its chest has them. How much its right hand has of it, and its left one.
     */
    final double[] slings(double[] at, double[] way, double[] face, double[][] back) {
        if (slung == 0) return BOTH;
        double[] chest = limbs.turn(limbs.spine[2], new double[4]), o = limbs.at(limbs.spine[2], new double[3]);
        double much = smooth(slung / 0.75);
        for (int i = 0; i < 3; i++) {
            double[] to = i == 0 ? at : i == 1 ? way : face, v = Limbs.rotate(chest, back[i][0], back[i][1], back[i][2], new double[3]);
            for (int k = 0; k < 3; k++) to[k] += (v[k] + (i == 0 ? o[k] : 0) - to[k]) * much;
        }
        double[] aside = Limbs.rotate(chest, -0.34 * size * Math.sin(Math.PI * much), 0, 0, new double[3]);
        for (int k = 0; k < 3; k++) at[k] += aside[k];
        return new double[]{smooth((1 - slung) / 0.4), smooth((0.45 - slung) / 0.45)};
    }

    private static final double[] BOTH = {1, 1};

    @Override
    void swings(double dt, double ground) {
        if (rags != null) rags.update(dt, all, figure.bones, figure.matrix, ground);
    }

    @Override
    void rests(float[] pose) {
        super.rests(pose);
        kin.idle.sample((float) own, true, pose);
    }

    /** It does a recording once: {@code in} seconds to go over into it, {@code legs} so much of it its legs do too. */
    final void acts(Clip c, double in, double legs) {
        act = c;
        acted = Math.max(0, ticks / Motion.RATE);
        this.legs = legs;
        eases(in);
    }

    /** The recordings, blended into {@link #pose}. */
    private void clips(double dt) {
        System.arraycopy(kin.stands, 0, pose, 0, pose.length);
        double before = gait.phase, v = paces();
        gait.play(dt, v, false, kin.idle, time + own, kin.gaits[manner], kin.speeds[manner], pose);
        stepped = v > 0.4 && act == null && (before < 0.5 != gait.phase < 0.5);
        if (act != null) {
            acted += dt;
            System.arraycopy(kin.stands, 0, other, 0, other.length);
            act.sample((float) Math.min(acted, act.duration), false, other);
            // once the blow has fallen the legs go on
            boolean done = state == Monster.WALK || state == Monster.HURT;
            if (done && speed > 0.7) legs = Math.max(0, legs - dt / 0.16);
            double end = act.duration - 0.26, out = done ? smooth((acted - end) / 0.26) : 0;
            Skeleton.blend(pose, other, (float) (1 - out), kin.upper, pose);
            float low = (float) ((1 - out) * smooth(legs));
            for (int b = 0; b < sk.size(); b++) {
                if (kin.upper[b]) continue;
                int o = b * Skeleton.STRIDE;
                for (int k = 0; k < 3; k++) pose[o + k] += (other[o + k] - pose[o + k]) * low;
                M4.nlerp(pose, o + Skeleton.R, other, o + Skeleton.R, low, pose, o + Skeleton.R);
            }
            if (acted >= act.duration || out >= 1) act = null;
        }
        // (where there is no grave it comes up through the floor)
        sank = state == Monster.RISE ? -1.85 * size * (1 - smooth(ticks / Monster.RISES)) : 0;
    }

    // ------------------------------------------------------------------------------------------------ the body

    /** What a hit does to its back, and a turn at speed. */
    private void bends() {
        if (Math.abs(bank) > 1e-3) limbs.turn(limbs.hips, 0, 0, 1, bank * 0.5);
        if (Math.abs(bowed) + Math.abs(leant) < 1e-3 && Math.abs(bank) < 1e-3) return;
        double[] share = {0.30, 0.40, 0.55};
        for (int i = 0; i < 3; i++) {
            limbs.turn(limbs.spine[i], 1, 0, 0, bowed * share[i]);
            limbs.turn(limbs.spine[i], 0, 0, 1, (leant + bank * 0.3) * share[i]);
        }
        limbs.turn(limbs.neck, 1, 0, 0, -bowing * 0.020);
        // the arms fly up
        for (int s = 0; s < 2; s++) limbs.turn(limbs.arm[s], 0, 0, s == LEFT ? 1 : -1, clamp(Math.abs(bowed) * 0.55, 0, 0.5));
    }

    /** Its feet on what is under them. */
    private void feet(double dt, double on) {
        for (int s = 0; s < 2; s++) {
            double h = clamp(under(limbs.x(limbs.foot[s]), limbs.z(limbs.foot[s]) + 0.05 * size, 0.55), -0.5, 0.45), k = placed ? Math.min(1, dt * 14) : 1;
            boolean flat = way[1] > 0.5;
            under[s] += (h - under[s]) * k;
            for (int i = 0; i < 3; i++) slope[s][i] += ((flat ? way[i] : i == 1 ? 1 : 0) - slope[s][i]) * k;
        }
        double sink = Math.min(0, Math.min(under[0], under[1])) * on;
        if (Math.abs(under[0]) + Math.abs(under[1]) < 0.004) return;
        double[][] ankle = new double[2][], turned = new double[2][], knees = new double[2][];
        for (int s = 0; s < 2; s++) {
            ankle[s] = limbs.at(limbs.foot[s], new double[3]);
            turned[s] = limbs.turn(limbs.foot[s], new double[4]);
            int h = limbs.thigh[s], k = limbs.shin[s], a = limbs.foot[s];
            knees[s] = new double[]{limbs.x(k) - (limbs.x(h) + limbs.x(a)) / 2, limbs.y(k) - (limbs.y(h) + limbs.y(a)) / 2, limbs.z(k) - (limbs.z(h) + limbs.z(a)) / 2 + 0.03 * size};
        }
        limbs.move(limbs.hips, 0, sink, 0);
        for (int s = 0; s < 2; s++) {
            double down = clamp(1 - (ankle[s][1] - 0.11 * size) / (0.18 * size), 0, 1) * on;
            limbs.step(s, ankle[s][0], ankle[s][1] + under[s] * on, ankle[s][2], knees[s][0], knees[s][1], knees[s][2]);
            limbs.set(limbs.foot[s], Limbs.between(turned[s], Limbs.then(turned[s], Limbs.onto(0, 1, 0, slope[s][0], slope[s][1], slope[s][2])), down, new double[4]));
        }
    }

    /** Both its feet stay where they are while its hips go somewhere else: so far to its left, up and ahead (metres), its knees bending as they must. */
    final void shifts(double left, double up, double ahead) {
        double[][] ankle = new double[2][], turned = new double[2][], knees = new double[2][];
        for (int s = 0; s < 2; s++) {
            ankle[s] = limbs.at(limbs.foot[s], new double[3]);
            turned[s] = limbs.turn(limbs.foot[s], new double[4]);
            int h = limbs.thigh[s], k = limbs.shin[s], a = limbs.foot[s];
            knees[s] = new double[]{limbs.x(k) - (limbs.x(h) + limbs.x(a)) / 2, limbs.y(k) - (limbs.y(h) + limbs.y(a)) / 2, limbs.z(k) - (limbs.z(h) + limbs.z(a)) / 2 + 0.05 * size};
        }
        limbs.move(limbs.hips, left, up, ahead);
        for (int s = 0; s < 2; s++) {
            limbs.step(s, ankle[s][0], ankle[s][1], ankle[s][2], knees[s][0], knees[s][1], knees[s][2]);
            limbs.set(limbs.foot[s], turned[s]);
        }
    }

    /**
     * Over an edge: hands on it from below, the body drawn up between them and bent over it, a foot onto it, and the other one
     * after. Where its feet are the host says; {@code w}: how much of it is that.
     */
    private void climbs(double w) {
        double c = Math.cos(yaw), s = Math.sin(yaw), ey, ez, q = 1 / size;
        if (edge != null) {
            ey = (edge[1] - y) * q;
            ez = clamp((edge[0] - x) * s + (edge[2] - z) * c, -0.9 * size, 0.9 * size) * q;
        } else {
            // (out of the bare floor: hands on it ahead)
            ey = Math.max(0, -sank) * q;
            ez = 0.34;
        }
        double up = smooth((0.86 - ey) / 0.42), over = smooth((0.16 - ez) / 0.30);
        double[][] ankle = {limbs.at(limbs.foot[0], new double[3]), limbs.at(limbs.foot[1], new double[3])};
        double low = smooth((1.55 - ey) / 0.7) * (1 - over);
        limbs.turn(limbs.hips, 1, 0, 0, (0.10 + 0.55 * low) * w);
        limbs.turn(limbs.spine[1], 1, 0, 0, 0.22 * low * w);
        // it heaves itself from side to side
        double heave = Math.sin(time * 7.5 + own) * (1 - over) * w;
        limbs.turn(limbs.spine[0], 0, 0, 1, 0.09 * heave);
        limbs.turn(limbs.neck, 1, 0, 0, -(0.30 + 0.45 * low) * w);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1, kick = Math.sin(time * 9 + own + (i == LEFT ? 0 : Math.PI));
            double hang = limbs.y(limbs.hips) * q - 0.80, k = i == RIGHT ? up : over;
            // against the side of it, feeling for a hold; then up on it
            double fx = side * 0.12, fy = hang + 0.10 + 0.09 * kick, fz = Math.min(0.10, ez - 0.16) + 0.05 * kick;
            double gx = side * (i == RIGHT ? 0.14 : 0.11), gy = Math.max(0.10, ey + 0.10), gz = Math.max(-0.05, ez + 0.16);
            double tx = fx + (gx - fx) * k, ty = fy + (gy - fy) * k + 0.16 * Math.sin(Math.PI * k), tz = fz + (gz - fz) * k;
            limbs.step(i, ankle[i][0] + (tx * size - ankle[i][0]) * w, ankle[i][1] + (ty * size - ankle[i][1]) * w, ankle[i][2] + (tz * size - ankle[i][2]) * w, side * 0.35, 0.35, 1);
            limbs.set(limbs.foot[i], Limbs.then(restFoot[i], Limbs.about(1, 0, 0, 0.75 * (1 - k))), w);
        }
        // its hands stay where they took hold until it is up
        double held = w * (1 - smooth((limbs.y(limbs.arm[0]) * q - ey - 0.62) / 0.35)) * (1 - over);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1;
            double[] at = limbs.at(limbs.hand[i], new double[3]);
            double hx = side * (0.25 + 0.03 * Math.sin(own + i * 2)) * size, hy = (ey + 0.045) * size, hz = (ez + 0.09 + 0.06 * Math.sin(own * 3 + i * 5)) * size;
            limbs.reach(i, at[0] + (hx - at[0]) * held, at[1] + (hy - at[1]) * held, at[2] + (hz - at[2]) * held, side, -0.25 + 0.9 * up, -0.7);
            // palms down, the fingers over the edge
            limbs.set(limbs.hand[i], flat(side * -0.12, -0.10, 1, 0, -1, 0), held);
        }
    }
}
