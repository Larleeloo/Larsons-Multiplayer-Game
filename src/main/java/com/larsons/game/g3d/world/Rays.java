package com.larsons.game.g3d.world;

import java.util.function.IntConsumer;

/**
 * What a ray can meet: the triangles of one tree ({@link Bvh}), or a whole room, which may be put together out of a thousand copies of
 * pieces that each have a tree of their own ({@link Copies}). Asked from any number of threads at once, each with a {@link
 * Bvh.Hit} of its own.
 */
public interface Rays {

    /** The first triangle met within {@code max} metres of (ox, oy, oz) along the unit vector (dx, dy, dz), into {@code h}. */
    boolean hit(float ox, float oy, float oz, float dx, float dy, float dz, float max, Bvh.Hit h);

    /** Whether anything stands in the way within {@code max} metres of (ox, oy, oz) along the unit vector (dx, dy, dz). */
    boolean blocked(float ox, float oy, float oz, float dx, float dy, float dz, float max, Bvh.Hit h);

    /** Every triangle that may lie in the box from {@code lo} to {@code hi}, by its number (none that does is left out). */
    void within(float[] lo, float[] hi, IntConsumer each);
}
