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
 * Half a zombie as one sees it (3D-Modeling, {@code looter_shooter/crawler.py}): it has no legs, and is quicker than those who do. No recording moves it. It pulls
 * itself along hand over hand, and bounds on both when it hurries; its spine and hips drag behind it and swing out in turns; it rears up to claw at one's
 * knees, crouches before it leaps, climbs with its hands alone, and shot down it lies there and crumbles away.
 */
final class Crawler extends Bodied {

    static final class Kin extends Bodied.Kin {
        Kin(Model model) {
            super(model, 0.7, (kin, world) -> new Crawler((Kin) kin, world));
        }
    }

    /** How long it is from its hips to its neck, metres, and how high those lie over the ground. */
    private static final double BACK = 0.56, LIES_AT = 0.165;
    /** How far its trunk leans ahead as it crawls: all but flat. */
    private static final double FLAT = Math.toRadians(74);
    /** It crouches so many ticks before it leaps, and rears up so many before its claws come down. */
    private static final double CROUCHES = 18, STRIKES = 20;

    private final Rags rags;
    private final Steps steps;
    private final double[][] hand = new double[2][3], fingers = {{0, 0, 1}, {0, 0, 1}};
    /** How high over its own ground the ground is under its chest and under its hips. */
    private double chest, tail;
    /** Its hips, dragged along: how far round they have swung to its left, radians. */
    private double drags;
    private double lean = FLAT, high, rears, hangs, wound;
    /** Where its hands hold on as it climbs: how high in the room, and how far the next hold is, 0 to 1. */
    private final double[] hold = new double[2], next = {1, 1}, had = new double[2];
    private int strikes;

    private Crawler(Kin kin, Ground world) {
        super(kin, world);
        figure.middle = 0.34f;
        figure.reach = 1.15f;
        figure.ember = Risen.EMBER;
        rags = new Rags(sk, new String[]{"tail back left 1", "tail back right 1", "tail side left 1", "tail side right 1", "hair 1"}, new double[]{0.17, 0.17, 0.17, 0.17, 0.16}, new double[]{7, 7, 7, 7, 34});
        rags.off(limbs.hips, limbs.spine[1], 0.085);
        steps = new Steps(world.rays, new Steps.Foot(0.27, 0.30, 0), new Steps.Foot(-0.27, 0.30, 0.5));
        steps.slack = 0.09;
        steps.shuffles = 2.2;
    }

    @Override
    void dresses(Random n) {
        float[] skin = Risen.SKINS[n.nextInt(Risen.SKINS.length)], wool = Risen.WOOLS[n.nextInt(Risen.WOOLS.length)];
        boolean hairy = n.nextInt(100) < 65, dressed = n.nextInt(100) < 75;
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : figure.model.parts) {
            float[] tint = switch (p.name) {
                case "Body" -> skin;
                case "Shirt" -> dressed ? wool : null;
                case "Hair" -> hairy ? ONE : null;
                case "Eyes" -> eyes;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        steps.anew();
        steps.round = n.nextDouble();
        rags.anew();
        chest = tail = drags = rears = hangs = wound = 0;
        lean = FLAT;
        high = LIES_AT;
        figure.middle = 0.34f;
        strikes = n.nextInt(2);
    }

    @Override
    double flinches(double height) {
        // (it is low down, all of it)
        return Math.max(0, Math.min(1, (height - 0.05) / 0.3)) * 0.8;
    }

    @Override
    double gapes() {
        return state == Monster.STRIKE || state == Monster.LEAP ? 0.62 : state == Monster.FLOWN || state == Monster.HURT ? 0.45 : 0.16 + 0.10 * Math.sin(time * 2.3 + own);
    }

    @Override
    double legs() {
        return 6;
    }

    // ------------------------------------------------------------------------------------------------ how it goes

    @Override
    void moves(double dt) {
        System.arraycopy(of.stands, 0, pose, 0, pose.length);
        limbs.take(pose);
        boolean up = state == Monster.CLIMB || state == Monster.GRAVE || state == Monster.RISE, leaps = state == Monster.LEAP, flown = state == Monster.FLOWN;
        if (state != was) {
            if (was == Monster.CLIMB || was == Monster.GRAVE || was == Monster.RISE || was == Monster.FLOWN || was == Monster.LEAP) {
                steps.anew();
                eases(0.16);
            } else if (leaps || flown || up) eases(0.10);
            if (state == Monster.STRIKE) strikes = 1 - strikes;
            if (up) next[0] = next[1] = 1;
        }
        // (where there is no grave it comes up through the floor)
        double u = clamp(ticks / Monster.RISES, 0, 1);
        sank = state == Monster.RISE ? -1.25 * (1 - smooth(u / 0.9)) : 0;
        double k = placed ? Math.min(1, dt * 11) : 1;
        chest += ((up || leaps ? 0 : clamp(under(0, 0.28, 0.6), -0.45, 0.5)) - chest) * k;
        tail += ((up || leaps ? 0 : clamp(under(0, -0.38, 0.6), -0.45, 0.5)) - tail) * k;
        if (up) climbs(dt);
        else if (leaps) leaps(dt);
        else if (flown) thrown(dt);
        else crawls(dt);
        looks(dt, up ? 0.5 : 0.85, 1.1, -0.5, 0.9);
    }

    /** Along the ground, hand over hand; and what it does with one of them meanwhile. */
    private void crawls(double dt) {
        double fast = smooth((speed - 0.9) / 2.8), stride = 0.78 + 0.74 * fast, stands = 0.62 - 0.18 * fast;
        // the faster it goes the more its hands come down together: it bounds
        steps.feet[1].begins = 0.5 - 0.30 * fast;
        steps.feet[0].ahead = 0.29 + 0.02 * fast;
        steps.feet[1].ahead = 0.29 + 0.02 * fast;
        steps.update(dt, x, y, z, yaw, vx, vz, turning, stride, stands, 0.13 + 0.05 * fast);
        stepped = steps.put && speed > 0.4;
        double goes = smooth(speed / 0.8), round = 2 * Math.PI * (steps.round - steps.feet[1].begins / 2 - stands / 2);
        // up as it pushes itself over its hands, down as it reaches for the next hold
        double heave = Math.cos(round) * fast + (1 - fast) * 0.6 * Math.cos(2 * round), breath = 0.012 * Math.sin(time * 2.1 + own);
        double claws = 0, reared = 0, falls = 0;
        if (state == Monster.STRIKE) {
            double s = ticks / STRIKES;
            reared = smooth(s / 0.55) * (1 - smooth((s - 1.15) / 0.5));
            claws = smooth(s / 0.5) * (1 - smooth((s - 1.2) / 0.4));
            falls = smooth((s - 0.62) / 0.36);
        }
        rears += (reared - rears) * Math.min(1, dt * 22);
        double slope = Math.atan2(chest - tail, 0.66);
        lean = FLAT - slope - rears * 0.52 - 0.10 * heave * goes;
        high = LIES_AT + tail + (0.030 * heave * fast + 0.018 * Math.max(0, Math.sin(round * 2)) * goes) + 0.02 * rears;
        // the hips are dragged: they stay behind in a turn, and are thrown from side to side as it pulls
        drags += (clamp(-turning * 0.16, -0.6, 0.6) + 0.20 * Math.sin(round) * goes * (1 - 0.4 * fast) - drags) * Math.min(1, dt * 7);
        wound = Math.sin(round) * goes * (1 - 0.65 * fast);
        trunk(-0.31, high, breath + 0.02 * heave * goes);
        // the hands: where they were put, or on their way
        double c = Math.cos(yaw), s = Math.sin(yaw);
        for (int i = 0; i < 2; i++) {
            Steps.Foot f = steps.feet[i];
            double side = i == LEFT ? 1 : -1, dx = f.x - x, dz = f.z - z, air = f.up < 0 ? 0 : Math.sin(Math.PI * f.up);
            double[] h = hand[i];
            h[0] = dx * c - dz * s;
            h[1] = f.y - y + 0.048 + 0.03 * air;
            h[2] = dx * s + dz * c - 0.05;
            double[] w = {f.way[0] * c - f.way[2] * s, f.way[1], f.way[0] * s + f.way[2] * c};
            double[] to = {side * 0.22, -0.06 - 1.1 * air, 1 - 0.3 * air};
            double strikes_ = i == strikes ? claws : 0;
            if (strikes_ > 0) {
                // up over its head, and down across whoever stands there
                double hx = side * (0.30 - 0.42 * falls), hy = 0.78 - 0.50 * falls + chest, hz = 0.34 + 0.42 * Math.sin(Math.PI * 0.5 * falls) - 0.05 * (1 - falls);
                h[0] += (hx - h[0]) * strikes_;
                h[1] += (hy - h[1]) * strikes_;
                h[2] += (hz - h[2]) * strikes_;
            }
            reaches(i, h[0], h[1], h[2], 1 - strikes_, w, to, dt);
            if (strikes_ > 0) limbs.turn(limbs.hand[i], 1, 0, 0, (-0.5 + 1.1 * falls) * strikes_);
            grips(i, -0.45 * (1 - air) * (1 - strikes_) + 0.35 * strikes_ * falls);
        }
    }

    /**
     * Its trunk from its hips, which are {@code ahead} of its middle and {@code height} up, to its head: {@link #lean} so far, the hips swung out behind it, wound to the
     * side of the hand that reaches, bent by what hits it; the head up, whatever the back does.
     */
    private void trunk(double ahead, double height, double breath) {
        double over = clamp(lean + bowed * 0.5, -0.3, 1.75);
        limbs.turn(limbs.hips, 1, 0, 0, over);
        limbs.turn(limbs.hips, 0, 1, 0, drags);
        limbs.move(limbs.hips, -Math.sin(drags) * 0.30 - limbs.x(limbs.hips), height - limbs.y(limbs.hips), ahead - limbs.z(limbs.hips));
        for (int i = 0; i < 3; i++) {
            // back to where it goes, and its shoulders with the hands
            limbs.turn(limbs.spine[i], 0, 1, 0, (-drags + 0.20 * wound) / 3);
            limbs.turn(limbs.spine[i], 0, 0, 1, (0.26 * wound + leant * 1.1) / 3);
            limbs.turn(limbs.spine[i], 1, 0, 0, -0.09 - breath * 2 - 0.06 * rears);
        }
        double back = over - 0.27 - 0.18 * rears;
        limbs.turn(limbs.neck, 1, 0, 0, -0.42 * back - bowing * 0.012);
        limbs.turn(limbs.head, 1, 0, 0, -0.50 * back);
        // one leg's bone is left, and trails
        limbs.turn(limbs.thigh[LEFT], 1, 0, 0, 0.10 + 0.10 * Math.sin(time * 1.3 + own));
        limbs.turn(limbs.thigh[LEFT], 0, 1, 0, drags * 0.8);
        limbs.turn(limbs.thigh[RIGHT], 1, 0, 0, 0.10);
    }

    /** A wrist put there; its palm so much ({@code flat}) on ground that faces {@code way}, the fingers pointing {@code to}. */
    private void reaches(int i, double hx, double hy, double hz, double flat, double[] way, double[] to, double dt) {
        double side = i == LEFT ? 1 : -1, a = limbs.arm[i];
        // the shoulder goes with it
        limbs.turn(limbs.shoulder[i], 0, 1, 0, -side * clamp(hz - limbs.z(limbs.arm[i]) - 0.10, -0.25, 0.35) * 0.9);
        limbs.reach(i, hx, hy, hz, side * 0.95, 0.62, -0.42);
        if (flat <= 0) return;
        double k = placed ? Math.min(1, dt * 16) : 1;
        for (int q = 0; q < 3; q++) fingers[i][q] += (to[q] - fingers[i][q]) * k;
        double[] f = fingers[i];
        limbs.set(limbs.hand[i], flat(f[0], f[1], f[2], -way[0], -way[1], -way[2] - Math.max(0, -f[1]) * 0.8), flat);
    }

    // ------------------------------------------------------------------------------------------------ and what else it does

    /** It crouches over its hands; then it is in the air, stretched out, its claws ahead of it. */
    private void leaps(double dt) {
        double down = smooth(ticks / (CROUCHES * 0.7)), flies = smooth((ticks - CROUCHES) / 7);
        drags += (0.10 * Math.sin(time * 31) * down * (1 - flies) - drags) * Math.min(1, dt * 12);
        wound *= Math.max(0, 1 - dt * 8);
        rears += (0 - rears) * Math.min(1, dt * 12);
        lean = FLAT + 0.10 * down * (1 - flies) - 0.20 * flies;
        trunk(-0.31 - 0.10 * down * (1 - flies), LIES_AT + tail - 0.02 * down + 0.10 * flies, 0);
        double[] level = {0, 1, 0};
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1;
            double hx = side * (0.27 - 0.10 * flies), hy = chest + 0.05 + 0.42 * flies, hz = 0.20 - 0.06 * down + 0.66 * flies;
            reaches(i, hx, hy, hz, 1 - flies, level, new double[]{side * 0.3, -0.05, 1}, dt);
            if (flies > 0) limbs.turn(limbs.hand[i], 1, 0, 0, -0.55 * flies);
            grips(i, 0.35 * down - 0.55 * flies);
        }
    }

    /** Thrown back: up on its tail, its arms flung ahead; then it slides, clawing at the ground. */
    private void thrown(double dt) {
        double u = clamp(ticks / Monster.FLIES, 0, 1), back = Math.sin(Math.PI * Math.min(1, u * 1.25)) * (1 - u * 0.3), slides = smooth((u - 0.45) / 0.4);
        drags += (0.35 * Math.sin(own + u * 5) - drags) * Math.min(1, dt * 9);
        rears = back;
        lean = FLAT - 0.85 * back;
        trunk(-0.34, LIES_AT + tail + 0.10 * back, 0);
        double[] level = {0, 1, 0};
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1;
            reaches(i, side * (0.36 - 0.06 * slides), chest + 0.05 + 0.55 * (1 - slides) * smooth(u / 0.2), 0.52 + 0.02 * i, slides, level, new double[]{side * 0.25, -0.35, 1}, dt);
            grips(i, 0.25 * slides - 0.35 * (1 - slides));
        }
    }

    /** Hand over hand up a wall, over its edge, and down flat again; or out of a grave, or up through a floor. */
    private void climbs(double dt) {
        double c = Math.cos(yaw), s = Math.sin(yaw), ey, ez;
        if (edge != null) {
            ey = edge[1] - y;
            ez = clamp((edge[0] - x) * s + (edge[2] - z) * c, -0.7, 0.8);
        } else {
            ey = Math.max(0, -sank);
            ez = 0.36;
        }
        // so much of it hangs still; the rest lies over the edge already
        double to = smooth((ey - 0.02) / 0.55);
        hangs += (to - hangs) * (placed ? Math.min(1, dt * 14) : 1);
        rears = 0;
        wound = Math.sin(time * 6.5 + own) * 0.5 * hangs;
        drags += (0.30 * Math.sin(time * 6.5 + own + 0.7) * hangs - drags) * Math.min(1, dt * 9);
        lean = FLAT + (Math.toRadians(12) - FLAT) * hangs;
        trunk(-0.31 + (0.24 + Math.min(0, ez - 0.36)) * hangs, LIES_AT + 0.12 * hangs, 0);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1, sy = limbs.y(limbs.arm[i]), top = Math.min(ey, sy + 0.36 + 0.05 * i);
            // a hold in the room: when it has come down to its shoulder this hand goes for the next, if the other one holds
            double at = hold[i] - y - sank;
            if (next[i] >= 1 && (hold[i] == 0 || at < sy - 0.10 && ey > at + 0.12 || at > sy + 0.55) && next[1 - i] >= 1) {
                had[i] = clamp(at, sy - 0.4, sy + 0.45);
                next[i] = placed && hold[i] != 0 ? 0 : 1;
                hold[i] = y + sank + top;
            }
            next[i] = Math.min(1, next[i] + dt / 0.17);
            double n = smooth(next[i]), hy = hold[i] - y - sank, on = smooth((hy - ey + 0.10) / 0.09);
            hy = had[i] + (hy - had[i]) * n;
            if (next[i] >= 1) hy = hold[i] - y - sank;
            // on the wall the palm lies against it, on the edge flat
            double hz = ez + 0.10 * on - 0.05 * (1 - on) - 0.12 * Math.sin(Math.PI * n) * (next[i] < 1 ? 1 : 0), over = 1 - hangs;
            double hx = side * (0.21 + 0.05 * Math.sin(own + i * 2));
            hy = Math.max(hy + 0.045 * on, 0.048 * over);
            hz = hz + (0.30 - hz) * over * 0.5;
            double[] way = {0, on, on - 1};
            reaches(i, hx, hy, hz, 1, way, new double[]{side * 0.12, 1 - 1.15 * on, 0.15 + 0.85 * on}, dt);
            grips(i, 0.15);
        }
    }

    @Override
    void swings(double dt, double ground) {
        if (state == Monster.CLIMB || state == Monster.GRAVE || state == Monster.RISE) ground -= 1.5;
        rags.update(dt, all, figure.bones, figure.matrix, ground);
    }
}
