package com.larsons.game.g3d.world;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Who has which part of the shadow map ({@link Shadows}). There is room in it for a few dozen lamps, and a large room has hundreds: those get a place that count
 * most from where the player is, the finest places first, and as the player walks on the places go from one lamp to the next. Nothing but arithmetic: whoever asks
 * draws what stands still into the places that have changed hands.
 *
 * <p>Two maps may have places for the same lamps: a door can lead to a room like the one it is in, and what is seen through it is drawn with a map of its own. So
 * who has what is kept here, and a lamp's own {@link Lamp#tile} is only told it for as long as one draws with this map ({@link #rank}).
 */
final class LampPlaces {

    /** How many times as much as another a lamp must count to get that one's place: between two that count much the same it stays where it is. */
    private static final float MORE = 1.5f;
    /** No tile is less wide than this, texels. */
    private static final int LEAST = 64;

    private final int size;
    private final Tiles free;
    /** Each block given out: x, y of its first tile and a tile's width, in texture units; how many texels that is (below 0: it is one tile). */
    private final List<float[]> blocks = new ArrayList<>();
    /** The blocks given back. */
    private final List<Integer> spare = new ArrayList<>();
    /** The lamps that have one, and which. */
    private final List<Lamp> have = new ArrayList<>();
    private final Map<Lamp, Integer> theirs = new IdentityHashMap<>();
    /** There is no room left for a new block of six tiles as wide as this, nor for a single one for a lamp that would be served as well by such a six. */
    private int full, narrow;

    /** For a map {@code size} texels wide. */
    LampPlaces(int size) {
        this.size = size;
        free = new Tiles(size);
        clear();
    }

    /** All of it is free again: another room. */
    void clear() {
        free.clear();
        blocks.clear();
        spare.clear();
        have.clear();
        theirs.clear();
        full = narrow = Integer.MAX_VALUE;
    }

    /** A free corner {@code w} by {@code h} that is no lamp's: its place, or null when there is no room left. */
    int[] take(int w, int h) {
        return free.take(w, h);
    }

    /**
     * A free block for a lamp that shines all round, or for one that is aimed: six tiles {@code tile} texels wide, or a single one three times as wide. Narrower if
     * that is all there is, but wider than {@code least}: its number, or -1.
     */
    int block(int tile, boolean aimed, int least) {
        int best = -1, n = least;
        for (int i = 0; i < spare.size(); i++) {
            int k = Math.min(tile, fine(spare.get(i), aimed));
            if (k > n || k == n && best >= 0 && wide(spare.get(i)) < wide(spare.get(best))) {
                best = i;
                n = k;
            }
        }
        for (int k = tile; k >= LEAST && k > n; k = k * 3 / 4 / 32 * 32) {
            if (k >= (aimed ? narrow : full)) continue;
            int[] at = take(k * 3, k * (aimed ? 3 : 2));
            if (at != null) {
                int w = aimed ? k * 3 : k;
                blocks.add(new float[]{at[0] / (float) size, at[1] / (float) size, w / (float) size, aimed ? -w : w});
                return blocks.size() - 1;
            }
            if (aimed) narrow = k;
            else full = k;
        }
        return best < 0 ? -1 : spare.remove(best);
    }

    /** A block's place, as the shader wants it. An aimed lamp in a block of six has a tile twice as wide in it. */
    float[] box(int number, boolean aimed) {
        float[] b = blocks.get(number);
        return aimed && b[3] > 0 ? new float[]{b[0], b[1], b[2] * 2, -b[3] * 2} : b;
    }

    /** How fine a lamp's shadows would be in block {@code number}, as a tile's width in a block of six; 0: it has no use for that one. */
    private int fine(int number, boolean aimed) {
        float n = blocks.get(number)[3];
        return Math.round(n > 0 ? aimed ? n * 2 / 3 : n : aimed ? -n / 3 : 0);
    }

    private float wide(int number) {
        return Math.abs(blocks.get(number)[3]);
    }

    /**
     * Put {@code lamps} in order: those first of whose light most could meet an eye at (x, y, z), and each of them told which place it has here. Those that had one
     * and are not among them have given it back after that.
     */
    void rank(List<Lamp> lamps, double x, double y, double z) {
        for (Lamp l : have) l.counts = -1;
        for (Lamp l : lamps) {
            double dx = l.x - x, dy = l.y - y, dz = l.z - z;
            l.counts = (float) (l.watts / (4 + dx * dx + dy * dy + dz * dz));
            l.tile = theirs.getOrDefault(l, -1);
        }
        have.removeIf(l -> {
            if (l.counts >= 0) return false;
            spare.add(theirs.remove(l));
            l.tile = l.moving = -1;
            return true;
        });
        lamps.sort((a, b) -> Float.compare(b.counts, a.counts));
    }

    /**
     * See that those of {@code lamps} have places that come first in it, {@code tile} texels a tile for a bright one. {@code changed} gets those that have another
     * place now, about {@code some} of them at most. False: there may be more to do.
     */
    boolean share(List<Lamp> lamps, int tile, int some, List<Lamp> changed) {
        for (Lamp l : lamps) {
            if (!l.shadow) continue;
            // (a candle's need not be as fine as a fire's)
            int wants = l.watts >= 20 ? tile : l.watts >= 8 ? tile * 3 / 4 : tile / 2, had = l.tile, best = had < 0 ? 0 : fine(had, l.aimed());
            if (best >= wants) continue;
            if (changed.size() >= some) return false;
            Lamp from = null;
            for (Lamp o : have) {
                if (o.counts * MORE >= l.counts) continue;
                int k = Math.min(wants, fine(o.tile, l.aimed()));
                if (k > best || k == best && from != null && wide(o.tile) < wide(from.tile)) {
                    best = k;
                    from = o;
                }
            }
            int block = block(wants, l.aimed(), best);
            if (block < 0 && from == null) continue;
            if (had < 0) have.add(l);
            if (block < 0) {
                // they change places, if that one has any use for what this one had
                block = from.tile;
                if (had >= 0 && fine(had, from.aimed()) > 0) {
                    gets(from, had);
                    if (!changed.contains(from)) changed.add(from);
                    had = -1;
                } else {
                    from.tile = from.moving = -1;
                    have.remove(from);
                    theirs.remove(from);
                    changed.remove(from);
                }
            }
            if (had >= 0) spare.add(had);
            gets(l, block);
            if (!changed.contains(l)) changed.add(l);
        }
        return true;
    }

    private void gets(Lamp l, int block) {
        l.tile = block;
        theirs.put(l, block);
    }
}
