package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Ground;

/**
 * One of the workshop's monsters as one sees it: {@link Risen} on their feet, {@link Ghost} in the air, and so on. What it does is the
 * host's to say; how that looks is worked out here, on this computer alone.
 *
 * <p>Whoever shows it ({@link ShooterCast}) fills in what it is doing ({@link #x} to {@link #edge}) and calls {@link #update} once a frame. When it has come to
 * its end ({@link #falls}) it does that by itself, wherever its place in the room is by then, until nothing is left of it ({@link #gone}); then it can come again as another one.
 */
abstract class Creature {

    /** What all of one kind share: their model, and what is worked out from that once. */
    interface Kin {
        Creature another(Ground world);

        Model model();
    }

    // ---- what it is doing just now

    /** Its feet, or the bottom of it if it floats, and which way it faces. */
    double x, y, z, yaw;
    /** What the host says it is doing ({@link com.larsons.game.shooter.Monster#state}), and for how many ticks it has been. */
    int state;
    double ticks;
    /** Whom it is after: where their eyes are (null: nobody near). */
    double[] prey;
    /** The edge it climbs over: a place on it, and the way over it (flat, unit length); null: not known. */
    double[] edge;
    /** Of a boss: how much of its health is left, 0 to 1. */
    double health = 1;

    // ---- what comes of it

    final Figure figure;
    /** What fire, cold and lightning do to it just now. */
    final ShooterElements.Taken taken = new ShooterElements.Taken();
    /** Whether a foot has come down since the last update, or its body on the ground (how hard, metres a second). */
    boolean stepped;
    double thud;
    /** Where the palm of its right hand is in the room: what it throws lies in it. */
    final double[] palm = new double[3];
    /** Where the light in it burns in the room, its colour, and how strong a lamp that is, watts (0: there is none in it). */
    final double[] heart = new double[3];
    double[] shines = Ghost.COLD;
    double watts;
    /** Where what it is about to let fly grows, and how far it has: 0 to 1. */
    final double[] fire = new double[3];
    double grown;

    Creature(Model model) {
        figure = new Figure(model);
    }

    /** Another one comes: {@code seed} says how it looks and how it goes. */
    abstract void comes(long seed);

    /** {@code dt} seconds on. */
    abstract void update(double dt);

    /** Struck at (px, py, pz) by what came along (dx, dy, dz): {@code hard}, 1 for a pistol's shot. */
    abstract void hit(double px, double py, double pz, double dx, double dy, double dz, double hard);

    /** Where it is in the room, from its head to its feet ({@link Limbs#PLACES}); how many places that are. */
    abstract int places(double[][] out);

    /** How far it is up out of the ground (below 0: it comes up yet, or has gone down there), metres. */
    double sunk() {
        return 0;
    }

    /** Whether it has come to its end. */
    abstract boolean falls();

    /** Whether nothing is left of it. */
    abstract boolean gone();

    /** How much of it is gone already, 0 to 1, and where the middle of what is left of it is. */
    abstract double ends(double[] middle);

    /** What it lets out into the room besides its light: called once a frame after {@link #update}, when what glows and flies is drawn. */
    void shows(ShooterCast cast, double dt) {}

    /** Whether it has something in its palm just now that it is about to throw. */
    boolean lifts() {
        return state == com.larsons.game.shooter.Monster.THROW && ticks < com.larsons.game.shooter.Monster.THROWS;
    }

    /** Whether it burns away into the air; if not, it crumbles to dust where it lies. */
    boolean burns() {
        return false;
    }
}
