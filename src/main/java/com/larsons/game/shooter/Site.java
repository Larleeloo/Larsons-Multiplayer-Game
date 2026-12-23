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
        GATEHOUSE("Gatehouse", 126, 0, 20, 1),
        HOUSE("House", 16, 0.75, 7, 1), HALL("Hall", 40, 1, 14, 1), FIELD("Field", 100, 1.3, 30, 1),
        STADIUM("Stadium", 230, 1.7, 45, 3), FIVE("Five stadiums", 500, 2.3, 55, 6),
        /** Rooms that are finished ({@link Finished}): {@link Site#number} is the gate one comes in by. */
        TOMB("Tomb", 42, 1.1, 13, 1), GRAVEYARD("Graveyard", 92, 1.3, 26, 1);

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

        /** Whether it was built in the workshop, and is the same every time. */
        public boolean finished() {
            return this == TOMB || this == GRAVEYARD;
        }
    }

    private static final Size[] SIZES = Size.values();

    /** Where a party meets. */
    public static final Site GATEHOUSE = new Site(Size.GATEHOUSE, 1, false);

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
