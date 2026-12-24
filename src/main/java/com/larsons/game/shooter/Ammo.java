package com.larsons.game.shooter;

/**
 * The four kinds of ammo. Every gun shoots every one of them, and what it is loaded with can be changed at any time ({@link
 * Hands}). Fire and ice take hold of what they hit the surer the more ammo a shot uses up ({@link #holds}): of a pistol's hits
 * about one in six, every one of a sniper's.
 */
public enum Ammo {

    /** Knocks back what it hits. Of this one there is always a little: it comes back by itself. */
    KINETIC("Kinetic", "Knocks monsters back", 0xEFE6D4),
    /** Can set a body alight, for as much damage again, bit by bit. It does nothing more to an overshield. */
    FIRE("Fire", "Can set them alight", 0xFF8228),
    /** Can slow walking and striking. */
    ICE("Ice", "Can slow them down", 0x6AD4FF),
    /** Takes an overshield down much faster. */
    ELECTRIC("Electric", "Strips overshields", 0xFFE23C);

    /** For how long a body burns, and is slowed, ticks. */
    static final int BURNS_FOR = 3 * Motion.RATE, SLOWS_FOR = 3 * Motion.RATE;
    /** How fast it still goes about things when it is slowed, and when the element was boosted ({@link Item#ELEMENT}). */
    static final double SLOWED = 0.6, SLOWED_MORE = 0.4;
    /** So much more it burns when the element was boosted. */
    static final double FIERCER = 1.5;
    /** How much more electric ammo does to an overshield, and how much more again when it is boosted. */
    static final double STRIPS = 2.5, STRIPS_MORE = 1.5;
    /** What else than kinetic ammo knocks back only this share of what that does. */
    static final double SOFT = 0.2;

    private static final Ammo[] ALL = values();

    public final String label, says;
    /** Its colour, 0xRRGGBB: of its symbol, and of the light it makes. */
    public final int rgb;

    Ammo(String label, String says, int rgb) {
        this.label = label;
        this.says = says;
        this.rgb = rgb;
    }

    /** How likely a hit takes hold, for a gun that uses so much ammo a shot. */
    static double holds(Gun.Kind k) {
        return 0.02 * k.ammo;
    }

    /** By its number; one there is not counts as the first. */
    public static Ammo of(int i) {
        return i < 0 || i >= ALL.length ? KINETIC : ALL[i];
    }

    /** How many kinds there are. */
    public static final int KINDS = ALL.length;
}
