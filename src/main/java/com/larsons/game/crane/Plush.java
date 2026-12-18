package com.larsons.game.crane;

import com.larsons.game.tokens.Tokens;

/**
 * One plush in the claw machine: what kind it is and where it is - in the pile, in the claw, falling, down
 * the prize chute or waiting in the prize door - as the host's {@link Crane} has it.
 *
 * <p>Each kind is one of the arcade's pets made soft (and a teddy bear, a bunny and a duck, as every claw
 * machine has), with what winning it brings in tickets, how big it is (the ball it is taken for, as it lies
 * and falls), how often the machine is stocked with it, and how well the claw holds it: a big or a heavy one
 * slips out more often. The golden bear is the machine's big prize: there is one in it at a time, and it is
 * the hardest of all to carry to the chute. The models are 3D-Modeling's {@code claw_machine.py} plushes
 * ({@code plush_<id>} in {@code poker_props.glb}), each as big as {@link Kind#radius} round its middle.
 */
public final class Plush {

    /** The kinds, in the order the wire numbers them. */
    public enum Kind {
        TEDDY("teddy", "Teddy bear", 100, 0.089, 10, 1.0, 0.55),
        PUPPY("puppy", "Puppy", 100, 0.086, 10, 1.0, 0.55),
        KITTEN("kitten", "Kitten", 100, 0.084, 10, 1.0, 0.55),
        BUNNY("bunny", "Bunny", 100, 0.084, 9, 1.0, 0.57),
        DUCK("duck", "Duck", 120, 0.075, 7, 1.0, 0.47),
        SNAIL("snail", "Snail", 150, 0.072, 6, 0.95, 0.33),
        NARWHAL("narwhal", "Narwhal", 200, 0.082, 5, 0.9, 0.25),
        STEGOSAURUS("stegosaurus", "Stegosaurus", 200, 0.089, 5, 0.9, 0.25),
        TIGER("tiger", "Tiger", 300, 0.098, 3, 0.85, 0.22),
        ALIEN("alien", "Space alien", 500, 0.084, 2, 0.8, 0.12),
        GOLDEN("golden_bear", "Golden bear", 2_000, 0.12, 0, 0.6, 0.04);

        /** Its model's name ({@code plush_<id>}) and what the panel calls it. */
        public final String id, label;
        /** The tickets winning it brings (and a prize: every plush is one). */
        public final long tickets;
        /** How far its soft body reaches from its middle, metres: the ball it is taken for. */
        public final double radius;
        /** How often the machine is stocked with it, against the others (0: the golden bear, one at a time). */
        public final int stock;
        /** How surely a claw closed round it gets hold of it at all (1: as surely as anything), and keeps hold of it. */
        public final double grip, hold;

        Kind(String id, String label, long tickets, double radius, int stock, double grip, double hold) {
            this.id = id;
            this.label = label;
            this.tickets = tickets;
            this.radius = radius;
            this.stock = stock;
            this.grip = grip;
            this.hold = hold;
        }

        /** Its model's name in {@code poker_props.glb}. */
        public String model() {
            return "plush_" + id;
        }

        /** "a Teddy bear plush", "an Alien plush": as a line about winning it says it. */
        public String withArticle() {
            char c = Character.toLowerCase(label.charAt(0));
            return ("aeiou".indexOf(c) >= 0 ? "an " : "a ") + label + " plush";
        }

        /** What winning it brings: "100 tickets and a prize". */
        public String brings() {
            return Tokens.count(tickets, "ticket") + " and a prize";
        }

        /** Kind number {@code n}, or null. */
        public static Kind of(int n) {
            Kind[] all = values();
            return n >= 0 && n < all.length ? all[n] : null;
        }
    }

    /**
     * Lying in the pile, still; in the claw; falling (or rolling, or sliding: moving by itself); gone down the
     * prize chute (won); in the prize door at the machine's foot, to be taken; taken (its place in the machine
     * free for the next one stocked).
     */
    public enum State { REST, HELD, FALL, CHUTE, DOOR, GONE }

    public final Kind kind;
    State state = State.REST;
    /** Where its middle is, in the machine ({@link Crane}'s u, w and y), and how fast it goes. */
    double u, w, y, vu, vw, vy;
    /** How it is turned (radians): round the upright, then tipped forward, then over to its side. */
    double yaw, pitch, roll;
    /** How fast it tumbles as it falls (pitch, roll; radians a second), and the way it settles to lie. */
    double spinP, spinR, restPitch, restRoll;
    /** Ticks it has hardly moved (it comes to rest after a few), ticks it has been falling, and ticks left in the door. */
    int still, falling, doorTicks;
    /** Where it hangs in the claw: under the hub, this far off its middle (u, w) and this far down. */
    double holdU, holdW, holdY;

    Plush(Kind kind) {
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    public State state() {
        return state;
    }

    public double u() {
        return u;
    }

    public double w() {
        return w;
    }

    public double y() {
        return y;
    }

    public double yaw() {
        return yaw;
    }

    public double pitch() {
        return pitch;
    }

    public double roll() {
        return roll;
    }

    public double radius() {
        return kind.radius;
    }

    /** Whether it is in the pit to be won: lying, in the claw or falling there (not down the chute or gone). */
    public boolean inPit() {
        return state == State.REST || state == State.HELD || state == State.FALL;
    }

    @Override
    public String toString() {
        return String.format(java.util.Locale.ROOT, "%s %s (%.3f, %.3f, %.3f)", kind.id, state, u, w, y);
    }
}
