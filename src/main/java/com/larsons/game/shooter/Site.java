package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * Which room it is: how large, the number it is made out of, and whether it is foul - fog to hide in and mud to wade
 * through. That is all a computer has to be told of a room to make the same one ({@link Layout#of}).
 */
public record Site(Size size, int number, boolean foul) {

    /** How large a room can be. */
    public enum Size {
        /** Where a party sets out from: no room of a run, and nothing in it does any harm. */
        GATEHOUSE("Gatehouse", 65, 0, 20, 1),
        HOUSE("House", 16, 0.75, 7, 1), HALL("Hall", 40, 1, 14, 1), FIELD("Field", 100, 1.3, 30, 1),
        STADIUM("Stadium", 230, 1.7, 45, 3), FIVE("Five stadiums", 500, 2.3, 55, 6),
        /** Rooms that are finished ({@link Finished}): {@link Site#number} is the gate one comes in by. */
        TOMB("Tomb", 42, 1.1, 13, 1), GRAVEYARD("Graveyard", 92, 1.3, 26, 1),
        /** Where a boss waits ({@link Site#boss}). */
        LAIR("Lair", 84, 1, 24, 1);

        public final String label;
        /** How wide it is, metres. */
        public final int across;
        /** How much more, or less, is in it than its number asks for; and how far off its monsters come up, metres, more or less. */
        public final double more, start;
        /** The fewest players it is made for. */
        public final int players;

        Size(String label, int across, double more, double start, int players) {
            this.label = label;
            this.across = across;
            this.more = more;
            this.start = start;
            this.players = players;
        }

        /** Whether it has a roof. */
        public boolean roofed() {
            return this == HOUSE || this == HALL || this == TOMB;
        }

        /** Whether it is under the sky, and one sees from one end of it to the other. */
        boolean field() {
            return this == FIELD || this == LAIR;
        }

        /** Whether it was built in the workshop, and is the same every time. */
        public boolean finished() {
            return this == TOMB || this == GRAVEYARD;
        }
    }

    /** What kind of place it is; {@code pieces}: what the names of those begin with that a room of it is built of, if it has a roof. */
    public enum Style {
        CRYPT("crypt"), CATACOMB("catacomb"), CHAPEL("chapel"), CISTERN("cistern"), GRAVEYARD(""), RUINS(""), SWAMP("");

        public final String pieces;

        Style(String pieces) {
            this.pieces = pieces;
        }
    }

    private static final Monster.Kind[] BOSSES = {Monster.Kind.REAPER, Monster.Kind.BEAST, Monster.Kind.SEXTON};

    /** Who waits there (null: there is no boss in it). */
    public Monster.Kind boss() {
        return size == Size.LAIR ? BOSSES[Math.floorMod(number, BOSSES.length)] : null;
    }

    /** The lair of that one, {@code luck} times another. */
    static Site lair(Monster.Kind boss, int luck) {
        for (int i = 0; ; i++) if (BOSSES[i] == boss) return new Site(Size.LAIR, luck * BOSSES.length + i, false);
    }

    /** Goes by its number, so that whoever knows that knows this too. There is fog in every swamp, and most fog is in one. */
    public Style style() {
        if (size == Size.LAIR) return boss() == Monster.Kind.BEAST ? Style.RUINS : Style.GRAVEYARD;
        if (size == Size.TOMB) return Style.CRYPT;
        if (size == Size.GATEHOUSE || size == Size.GRAVEYARD) return Style.GRAVEYARD;
        int h = (number ^ number >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        double luck = ((h ^ h >>> 15) >>> 1) / 2147483648.0;
        if (size.roofed()) return luck < 0.30 ? Style.CRYPT : luck < 0.55 ? Style.CATACOMB : luck < 0.78 ? Style.CHAPEL : Style.CISTERN;
        if (foul) return luck < 0.25 ? Style.GRAVEYARD : luck < 0.45 ? Style.RUINS : Style.SWAMP;
        return luck < 0.5 ? Style.GRAVEYARD : Style.RUINS;
    }

    /** What a night is like under the sky. */
    public enum Night { CLEAR, HAZY, RAIN, FOUL }

    private static final Night[] NIGHTS = {Night.CLEAR, Night.HAZY, Night.CLEAR, Night.RAIN, Night.CLEAR, Night.HAZY, Night.CLEAR};

    /** ... and which one it has, if it is under the sky; by its number, too. */
    public Night night() {
        if (size == Size.LAIR) return boss() == Monster.Kind.REAPER ? Night.HAZY : boss() == Monster.Kind.BEAST ? Night.CLEAR : Night.RAIN;
        return foul ? Night.FOUL : NIGHTS[light(NIGHTS.length)];
    }

    /** Which of {@code n} kinds of stone and light it has, 0 to n - 1; by its number, too. */
    public int light(int n) {
        int h = number * 0x2C1B3C6D;
        h ^= h >>> 15;
        return Math.floorMod(h * 0x297A2D39 >>> 7, n);
    }

    /**
     * How much it reminds of {@code o}, for somebody who has just been there: 0 is not at all; about 8 is the same kind of place, just as large, drawn the
     * same way and in the same light.
     */
    double like(Site o) {
        boolean roofed = size.roofed(), both = roofed == o.size.roofed(), same = style() == o.style();
        double d = (both ? 0.5 : 0) + (size == o.size ? 1.5 : 0) + (foul && o.foul ? 0.5 : 0) + (same ? 3 : 0);
        if (both && !roofed && night() == o.night()) d += 0.8;
        if (same && roofed && light(3) == o.light(3)) d += 0.8;
        // (a plan is known again even if the stone is another)
        if (roofed && size == o.size && !size.finished() && Indoors.plan(this) == Indoors.plan(o)) d += 1.5;
        return d;
    }

    private static final Size[] SIZES = Size.values();

    /** Where a party meets. (By this number the moon stands over its gates.) */
    public static final Site GATEHOUSE = new Site(Size.GATEHOUSE, 1366, false);

    /** The one of those that are the same room, whichever gate one comes in by, that stands for all of them. */
    public Site same() {
        return size.finished() ? new Site(size, 0, false) : this;
    }

    public void write(Wire.Writer w) {
        w.u8(size.ordinal() | (foul ? 128 : 0)).i32(number);
    }

    public static Site read(Wire.Reader r) {
        int is = r.u8(), size = is & 127;
        if (size >= SIZES.length) throw new Wire.Malformed("a room of size " + size);
        return new Site(SIZES[size], r.i32(), (is & 128) != 0);
    }
}
