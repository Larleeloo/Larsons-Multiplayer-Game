package com.larsons.game.g3d.world;

import java.util.Arrays;

/**
 * The sorting of lamps into the cells of what a camera sees ({@link Lamps} says what for): nothing but arithmetic, done
 * once a frame. No cell that a lamp's light reaches into is ever left out; a few may be named that it just misses.
 */
final class LampCells {

    /** The most entries all cells together may have. */
    final int most;
    // (cell, lamp) pairs as they are found, then sorted by cell
    private int[] pairCell = new int[1 << 14], pairLamp = new int[1 << 14];
    private int pairs;
    private final int[] start = new int[Lamps.CELLS + 1], at = new int[Lamps.CELLS];
    /** The lamps of the first cell, then those of the next ({@link #first}, {@link #count}). */
    int[] sorted = new int[1 << 14];
    private float tanX, tanY;
    private float[] k;
    private final float[] edge = new float[Lamps.DEEP + 1];

    LampCells(int most) {
        this.most = most;
    }

    /** Begin a frame: half the picture's width and height a metre off, and how far cells are told apart. */
    void begin(float tanX, float tanY, float far) {
        this.tanX = tanX;
        this.tanY = tanY;
        k = Lamps.slices(far);
        for (int i = 1; i <= Lamps.DEEP; i++) edge[i] = (float) Math.exp((i - k[1]) / k[0]);
        pairs = 0;
    }

    /** Lamp {@code i} is at (x, y, z) as the camera sees it, {@code z} ahead: slice by slice, the cells its light reaches into. */
    void add(int i, float x, float y, float z, float reach) {
        if (z + reach <= 0) return;
        int s0 = slice(z - reach, k), s1 = slice(z + reach, k);
        for (int s = s0; s <= s1; s++) {
            float z0 = s == 0 ? 0.02f : edge[s], z1 = s == Lamps.DEEP - 1 ? Math.max(edge[s + 1], z + reach) : edge[s + 1];
            float off = z < z0 ? z0 - z : z > z1 ? z - z1 : 0;
            float r2 = reach * reach - off * off;
            if (r2 <= 0) continue;
            float r = (float) Math.sqrt(r2);
            int x0 = tile(lowest(x - r, z0, z1) / tanX, Lamps.ACROSS), x1 = tile(highest(x + r, z0, z1) / tanX, Lamps.ACROSS);
            // (rows from the bottom of the picture up, as the shader counts them)
            int y0 = tile(lowest(y - r, z0, z1) / tanY, Lamps.DOWN), y1 = tile(highest(y + r, z0, z1) / tanY, Lamps.DOWN);
            if (x1 < 0 || x0 >= Lamps.ACROSS || y1 < 0 || y0 >= Lamps.DOWN) continue;
            x0 = Math.max(0, x0);
            y0 = Math.max(0, y0);
            x1 = Math.min(Lamps.ACROSS - 1, x1);
            y1 = Math.min(Lamps.DOWN - 1, y1);
            for (int b = y0; b <= y1; b++) for (int a = x0; a <= x1; a++) pair((s * Lamps.DOWN + b) * Lamps.ACROSS + a, i);
        }
    }

    private static int slice(float z, float[] k) {
        return z <= Lamps.NEAR ? 0 : Math.max(0, Math.min(Lamps.DEEP - 1, (int) (Math.log(z) * k[0] + k[1])));
    }

    private static float lowest(float v, float z0, float z1) {
        return v < 0 ? v / z0 : v / z1;
    }

    private static float highest(float v, float z0, float z1) {
        return v > 0 ? v / z0 : v / z1;
    }

    private static int tile(float ndc, int n) {
        return (int) Math.floor(Math.max(-2, Math.min(2, ndc)) * 0.5f * n + 0.5f * n);
    }

    private void pair(int cell, int lamp) {
        if (pairs >= most) return;
        if (pairs == pairCell.length) {
            pairCell = Arrays.copyOf(pairCell, pairs * 2);
            pairLamp = Arrays.copyOf(pairLamp, pairs * 2);
        }
        pairCell[pairs] = cell;
        pairLamp[pairs++] = lamp;
    }

    /** All lamps have been added: sort what was found by cell. */
    void end() {
        Arrays.fill(start, 0);
        for (int i = 0; i < pairs; i++) start[pairCell[i] + 1]++;
        for (int c = 0; c < Lamps.CELLS; c++) start[c + 1] += start[c];
        if (sorted.length < pairs) sorted = new int[pairCell.length];
        System.arraycopy(start, 0, at, 0, Lamps.CELLS);
        for (int i = 0; i < pairs; i++) sorted[at[pairCell[i]]++] = pairLamp[i];
    }

    /** Where cell {@code c}'s lamps begin in {@link #sorted}; for the cell after the last, how many entries there are. */
    int first(int c) {
        return start[c];
    }

    int count(int c) {
        return start[c + 1] - start[c];
    }
}
