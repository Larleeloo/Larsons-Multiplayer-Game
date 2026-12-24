package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * What is in one slot of a bag ({@link Body#bag}): up to three of one item, or a spare gun with so many shots of so much a kind
 * in it. An empty slot is null.
 */
public record Slot(Item item, int count, Gun gun, Ammo loads) {

    /** {@code count} of {@code item}. */
    public static Slot of(Item item, int count) {
        return count <= 0 ? null : new Slot(item, Math.min(Item.STACK, count), null, null);
    }

    /** A gun with {@code loaded} shots of {@code loads} in it. */
    public static Slot of(Gun gun, int loaded, Ammo loads) {
        return new Slot(null, loaded, gun, loads);
    }

    /** One less of it; null: that was the last. */
    Slot less() {
        return of(item, count - 1);
    }

    // ---- on its way to a player: a byte says what it is, and for a gun nine more which and with what in it

    private static final int GUN = 15;

    /** {@code s}: null for an empty one. */
    static void write(Wire.Writer w, Slot s) {
        if (s == null) {
            w.u8(0);
        } else if (s.gun == null) {
            w.u8(s.item.ordinal() + 1 | s.count << 4);
        } else {
            w.u8(GUN | s.loads.ordinal() << 4).i64(s.gun.code).u8(s.count);
        }
    }

    static Slot read(Wire.Reader r) {
        int is = r.u8(), what = is & 15;
        if (what == 0) return null;
        if (what != GUN) {
            Item i = Item.of(what - 1);
            if (i == null) throw new Wire.Malformed("item " + what);
            return of(i, is >> 4);
        }
        Gun g = Gun.of(r.i64());
        int loaded = r.u8();
        if (g == null) throw new Wire.Malformed("no gun that is known");
        return of(g, loaded, Ammo.of(is >> 4 & 3));
    }
}
