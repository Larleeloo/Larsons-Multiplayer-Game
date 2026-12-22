package com.larsons.game.g3d.world;

import java.util.ArrayList;
import java.util.List;

/** Who has which part of a square picture: hands out oblong pieces of it that do not overlap, until there is no room left. */
final class Tiles {

    private final int size;
    /** What is still free: x, y, width, height. */
    private final List<int[]> free = new ArrayList<>();

    Tiles(int size) {
        this.size = size;
        clear();
    }

    /** All of it is free again. */
    void clear() {
        free.clear();
        free.add(new int[]{0, 0, size, size});
    }

    /** A free piece {@code w} by {@code h}, where it fits most snugly: its place, or null when there is no room left. */
    int[] take(int w, int h) {
        int best = -1;
        long least = Long.MAX_VALUE;
        for (int i = 0; i < free.size(); i++) {
            int[] f = free.get(i);
            if (f[2] < w || f[3] < h) continue;
            long waste = Math.min(f[2] - w, f[3] - h) * 65536L + Math.max(f[2] - w, f[3] - h);
            if (waste < least) {
                least = waste;
                best = i;
            }
        }
        if (best < 0) return null;
        int[] f = free.remove(best);
        // what is left of it, cut so that the larger piece stays whole
        if (f[2] - w > f[3] - h) {
            put(f[0] + w, f[1], f[2] - w, f[3]);
            put(f[0], f[1] + h, w, f[3] - h);
        } else {
            put(f[0], f[1] + h, f[2], f[3] - h);
            put(f[0] + w, f[1], f[2] - w, h);
        }
        return new int[]{f[0], f[1]};
    }

    private void put(int x, int y, int w, int h) {
        if (w > 0 && h > 0) free.add(new int[]{x, y, w, h});
    }
}
