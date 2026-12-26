package com.larsons.game.mp;

/** How a body that nobody holds up any more comes to lie on the ground: in one piece ({@link Fall}), or every bone for itself ({@link Pieces}). */
abstract class Down {

    /** For how long already, seconds. */
    double age;

    /** {@code dt} seconds on. */
    abstract void update(double dt);

    /** How fast something heavy of it comes down on the ground just now, metres a second. */
    abstract double lands();

    /** Pose the body's bones as it lies (they were given to {@link Limbs#take} as they were when it began, or any other way). */
    abstract void into();

    /** Where the middle of it is in the room, into {@code out}. */
    abstract double[] middle(double[] out);

    /** How high the ground under it is. */
    abstract double low();
}
