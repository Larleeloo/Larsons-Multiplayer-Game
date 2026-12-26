package com.larsons.game.shooter;

import com.larsons.game.shooter.Places.Frame;
import com.larsons.game.shooter.Places.Idea;

/**
 * Where a boss waits: a level place in the middle of the room, wide enough for something that large to run and fly in, with things to get behind that are far
 * enough apart for it to come round them. Each boss has one made for it. The Pale Reaper's is a ring of stones far older than the graves outside
 * it; the Barrow Beast's a court of broken columns, and it is dazed when it runs into one; the Iron Sexton's is the yard where the graves are dug, with low walls and
 * heaps of earth to crouch behind when its gun comes round. {@link Places} puts them there.
 */
final class Lairs {

    private static final double H = Places.H, QUARTER = Places.QUARTER;
    /** How far they reach, each way; and how far from the middle ways to them end. */
    private static final double REACH = 27, DOOR = 28.4;

    private final Outdoors o;

    Lairs(Outdoors o) {
        this.o = o;
    }

    Idea of(Monster.Kind boss) {
        return new Idea(-REACH, -REACH, REACH, REACH, boss == Monster.Kind.REAPER ? this::ring : boss == Monster.Kind.BEAST ? this::court : this::yard);
    }

    private boolean luck(double of) {
        return o.next() < of;
    }

    private double any() {
        return o.next() * 6.283;
    }

    /** Something {@code r} metres from the middle in the direction {@code t}, looking to the middle, and {@code turn} more. */
    private void round(Frame f, String piece, double t, double r, double turn, double size) {
        f.put(piece, r * StrictMath.sin(t), r * StrictMath.cos(t), t + Math.PI + turn, size);
    }

    /** The ways in from all four sides; and where the boss is when they come in, which is as far from them as from the other gates. */
    private void open(Frame f, double wide) {
        for (int d = 0; d < 4; d++) {
            double u = d == 1 ? 1 : d == 3 ? -1 : 0, w = d == 0 ? 1 : d == 2 ? -1 : 0;
            f.way(wide, u * 10, w * 10, u * DOOR, w * DOOR);
            f.door(u * DOOR, w * DOOR);
        }
        double x = f.x(0, 0), z = f.z(0, 0);
        o.later.add(() -> {
            o.lair = new double[]{x, o.land.height(x, z) + 0.02, z};
            // (nothing grows here, and nobody is buried here)
            o.free.keep(x, z, x, z, REACH - 0.5);
        });
    }

    /** A ring of great stones, a wider one of stones with others across them, and those who mourn round both. */
    private void ring(Frame f) {
        f.paving(-2, -2, 2, 2, f.y);
        o.land.trodden(f.x(0, 0), f.z(0, 0), 13);
        int in = 6 + o.upTo(2), out = 8;
        double first = any(), turn = QUARTER / 2;
        for (int i = 0; i < in; i++) round(f, "menhir " + (luck(0.6) ? 3 : 1), first + i * 2 * Math.PI / in, 10.4 + 0.8 * o.next(), 0.3 * (o.next() - 0.5), 1.25 + 0.2 * o.next());
        for (int i = 0; i < out; i++) {
            // (between the ways in, two and two)
            double t = i / 2 * QUARTER + turn + (i % 2 == 0 ? -0.27 : 0.27);
            if (luck(0.8)) round(f, "dolmen", t, 19.0, 0, 1.45);
            else round(f, "menhir fallen", t, 19.0, any(), 1.4);
            round(f, "mourner", i / 2 * QUARTER + turn + (i % 2 == 0 ? -0.52 : 0.52), 23.6, 0, 1.15);
        }
        for (int d = 0; d < 4; d++) {
            double t = d * QUARTER;
            round(f, "brazier", t + turn, 14.6, 0, 1.2);
            round(f, luck(0.5) ? "lantern of the dead" : "obelisk", t + turn, 24.6, 0, 1);
            for (int s = -1; s <= 1; s += 2) round(f, "crook lantern", t + s * 0.115, 24.8, s * QUARTER, 1.1);
            if (luck(0.7)) round(f, "candles " + (1 + o.upTo(3)), t + turn + 0.5, 9.2, 0, 1);
        }
        open(f, 3.2);
    }

    /** What is left of a great round court: broken columns all about, a wall round it with four gaps. */
    private void court(Frame f) {
        for (int i = 0; i < 9; i++) if (luck(0.7)) f.paving(2 * (i % 3) - 3, 2 * (i / 3) - 3, 2 * (i % 3) - 1, 2 * (i / 3) - 1, f.y);
        // an inner ring one can run between, and is run into behind
        int in = 6, out = 10;
        double first = any();
        for (int i = 0; i < in; i++) round(f, luck(0.65) ? "temple column" : luck(0.5) ? "temple column broken" : "abbey column", first + i * 2 * Math.PI / in, 10.2 + 1.2 * o.next(), any(), 1.05);
        for (int i = 0; i < out; i++) {
            double t = first + 0.3 + i * 2 * Math.PI / out, what = o.next();
            round(f, what < 0.30 ? "temple column" : what < 0.55 ? "temple column broken" : what < 0.75 ? "abbey column" : "abbey pier broken", t, 17.4 + 1.4 * o.next(), any(), 1.05);
        }
        int walls = 36;
        for (int i = 0; i < walls; i++) {
            double t = (i + 0.5) * 2 * Math.PI / walls, side = Math.abs(((t + QUARTER / 2) % QUARTER) - QUARTER / 2);
            if (side < 0.17) continue;
            double gone = 0.75 * o.noise(f.x(23.8 * StrictMath.sin(t), 23.8 * StrictMath.cos(t)), f.z(23.8 * StrictMath.sin(t), 23.8 * StrictMath.cos(t)), 9, 131) + 0.25 * o.next();
            boolean end = side < 0.35;
            round(f, end ? "abbey pier" : gone < 0.42 ? "abbey window" : gone < 0.50 ? "abbey wall" : gone < 0.62 ? "abbey window open" : gone < 0.72 ? "abbey wall broken" : "abbey wall low", t, 23.8, 0, 1);
            if (!end && luck(0.4)) round(f, "ivy 1", t, 23.3, 0, 1 + 0.4 * o.next());
        }
        String[] lies = {"giant head", "giant hand", "giant feet", "giant sword"};
        int which = o.upTo(4);
        for (int d = 0; d < 4; d++) {
            double t = d * QUARTER + QUARTER / 2;
            round(f, lies[(which + d) % 4], t, 21.0, 0.6 * (o.next() - 0.5), 1);
            round(f, "brazier", t + 0.33, 20.8, 0, 1.2);
            round(f, luck(0.5) ? "drums" : "fallen wall 1", t - 0.42, 14.2, any(), 0.8);
            for (int s = -1; s <= 1; s += 2) round(f, "crook lantern", d * QUARTER + s * 0.13, 21.6, s * QUARTER, 1.1);
        }
        open(f, 3.6);
    }

    /** Where graves are dug: low walls in two rings, heaps of earth, sheds, and what one digs with. */
    private void yard(Frame f) {
        f.yard(-17, -17, 17, 17, 5);
        double first = o.upTo(2) * QUARTER / 2;
        for (int i = 0; i < 4; i++) round(f, luck(0.6) ? "low wall 1" : "low wall 2", first + i * QUARTER, 9.6, 0.24 * (o.next() - 0.5), 1);
        for (int i = 0; i < 8; i++) {
            double t = first + QUARTER / 4 + i * QUARTER / 2, what = o.next();
            round(f, what < 0.5 ? "low wall 1" : what < 0.75 ? "low wall 2" : "stone block 2", t, 16.2 + 0.8 * o.next(), 0.3 * (o.next() - 0.5), 1);
        }
        for (int d = 0; d < 4; d++) {
            double t = d * QUARTER + QUARTER / 2;
            round(f, d % 2 == 0 ? "shed" : "mausoleum", t, 25.0, 0, 1);
            round(f, luck(0.5) ? "crates" : "barrels", t + 0.17, 22.4, any(), 1);
            round(f, luck(0.5) ? "cart" : "coffins", t - 0.20, 21.6, any(), 1);
            round(f, "brazier", t + 0.36, 20.4, 0, 1.2);
            for (int s = -1; s <= 1; s += 2) {
                round(f, "dug earth", t + s * 0.30, 23.6, any(), 1.15);
                round(f, "crook lantern", d * QUARTER + s * 0.115, 24.4, s * QUARTER, 1.1);
                round(f, luck(0.5) ? "grave cross 3" : "headstone " + (1 + o.upTo(9)), t + s * 0.45, 24.4, 0.2 * (o.next() - 0.5), 1);
            }
            if (luck(0.6)) round(f, "planks", t + 0.6, 19.4, any(), 1);
        }
        round(f, "spades", 0.7, 12.6, 0, 1);
        round(f, "spades", 3.9, 13.0, 0, 1);
        open(f, 3.2);
    }
}
