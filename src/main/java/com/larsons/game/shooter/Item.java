package com.larsons.game.shooter;

/**
 * What one finds besides guns, and carries in the bag, three of a kind to a slot: eight powerups, and five grenades. A powerup
 * works at once and for a while ({@link Body#boosts}); a grenade is thrown the way one looks ({@link Charge}).
 */
public enum Item {

    RELOAD("Reload", "Reloading takes half as long, for 20 seconds", 20, 0xFFC04A),
    SPEED("Speed", "You move 30% faster, for 20 seconds", 20, 0x9BE85A),
    DAMAGE("Damage", "Your shots do 50% more, for 15 seconds", 15, 0xFF4E6A),
    ELEMENT("Element", "Your ammo's element always takes hold, and harder, for 15 seconds", 15, 0xE27CFF),
    JUMP("Jump", "You jump twice as high and dash twice, for 30 seconds", 30, 0x54E0C6),
    AUTO_AIM("Auto-aim", "Your shots find weak spots, for 10 seconds", 10, 0xA58CFF),
    HEALTH("Health", "60 health at once", 0, 0xFF5548),
    SHIELD("Shield", "75 over your health, until it is used up", 0, 0x6CC0FF),
    BLAST("Grenade", "A blast that hurts everything within 5 meters", 0, 0xE8703A),
    FIRE("Fire grenade", "Sets everything within 5 meters alight", 0, Ammo.FIRE.rgb),
    ICE("Ice grenade", "Freezes everything within 5 meters for 4 seconds", 0, Ammo.ICE.rgb),
    ELECTRIC("Electric grenade", "Strips every overshield within 5 meters", 0, Ammo.ELECTRIC.rgb),
    KINETIC("Kinetic grenade", "Throws everything within 5 meters back 8 meters", 0, Ammo.KINETIC.rgb);

    /** So many of them last for a while: the first ones. */
    public static final int BOOSTS = 6;
    /** The most of one kind in a slot. */
    public static final int STACK = 3;
    /** What {@link #HEALTH} mends and {@link #SHIELD} adds; how much more {@link #DAMAGE} does, and how much faster {@link #SPEED} is. */
    public static final int MENDS = 60, SHIELDS = 75;
    static final double HARDER = 1.5, FASTER = 1.3;

    private static final Item[] ALL = values();

    public final String label, says;
    /** For how many ticks it works; 0: it is done at once. */
    public final int lasts;
    /** Its colour, 0xRRGGBB. */
    public final int rgb;

    Item(String label, String says, int seconds, int rgb) {
        this.label = label;
        this.says = says;
        this.lasts = seconds * Motion.RATE;
        this.rgb = rgb;
    }

    /** Whether it is thrown. */
    public boolean grenade() {
        return ordinal() >= BLAST.ordinal();
    }

    /** By its number; null: there is none of that number. */
    public static Item of(int i) {
        return i < 0 || i >= ALL.length ? null : ALL[i];
    }

    /** How many there are. */
    public static final int KINDS = ALL.length;

    /** For an account: {@link #parse} makes the same one of it. */
    String text() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Null: nothing that is known here. */
    static Item parse(String text) {
        for (Item i : ALL) if (i.text().equals(text)) return i;
        return null;
    }
}
