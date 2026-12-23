package com.larsons.game.shooter;

/** What a player has and has done in a run, from room to room; the host's own. */
final class Hero {

    /** The most health there is; what mends by itself, up to how much, how much of it a second, and after how long out of trouble. */
    static final double FULL = 100, MENDS_TO = 60, MENDS = 8, MENDS_AFTER = 5;
    /** What one has again when helped up, when getting up alone, and at least at the start of a room. */
    static final double HELPED = 50, RETURNS = 60;

    /** Their place at the table, and the way to their computer. */
    final int number;
    final Run.Guest guest;
    final String name;
    /** What waits for them at home. */
    final Stash stash;
    /** What they carry, between two rooms. */
    final Body hands = new Body();
    double health = FULL;
    int coins, score, kills, heads, downs, helped, shots, hits, hurts, taken;
    /** Alone one gets up by oneself, once a run. */
    boolean second = true;

    Hero(int number, String name, Stash stash, Run.Guest guest) {
        this.number = number;
        this.name = name;
        this.stash = stash;
        this.guest = guest;
    }

    /** A new run: what they carry is theirs, and all that was done before is history. */
    void setOut() {
        score = kills = heads = downs = helped = shots = hits = hurts = taken = 0;
        second = true;
        health = FULL;
    }

    /** Home again, with nothing but what everyone is given. */
    void empty() {
        hands.set(new Body());
        coins = 0;
        health = FULL;
        second = true;
    }
}
