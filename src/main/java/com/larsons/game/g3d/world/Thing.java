package com.larsons.game.g3d.world;

import com.larsons.game.g3d.M4;

/** One {@link Prop} standing somewhere, and the light it gives off, if any. Where it stands may change every frame. */
public final class Thing {

    /** What it is; null: nothing yet, and then it is not {@link #shown}. */
    public Prop prop;
    /** From its own axes to the room's (column after column). */
    public final float[] matrix = M4.identity();
    /** Its own light, which goes where it goes; null: none. */
    public Lamp lamp;
    /** Where its light is, seen from its middle. */
    public final float[] lampAt = new float[3];
    /** What has hold of it, as of a {@link Figure}. */
    public final float[] taken = new float[4];
    /** Its own colour, for what of it is {@link Surface#dyed}. */
    public final float[] dye = {1, 1, 1};
    /** What one sees through it, if it is a {@link Surface#veil} (null: only a passage full of light), and how far that has cleared up, 0 to 1. */
    public Glimpse through;
    public float clears;
    /** Where it stands in this frame, and where it stood in the last one ({@link #look}). */
    private final float[] is = new float[16];
    final float[] was = new float[16];
    private boolean rests;

    /** Whether it is drawn, and whether it throws shadows. */
    public boolean shown = true, casts;

    public Thing(Prop prop) {
        be(prop);
    }

    /** One that is nothing yet: what is held changes from one moment to the next, and stays the same thing in its room. */
    public Thing() {
        shown = false;
    }

    /** Be {@code prop} from now on; null: nothing, and not shown. */
    public void be(Prop prop) {
        this.prop = prop;
        if (prop == null) shown = false;
        else casts = prop.casts;
    }

    /** Give it its own colour, as light. */
    public Thing dye(double red, double green, double blue) {
        dye[0] = (float) red;
        dye[1] = (float) green;
        dye[2] = (float) blue;
        return this;
    }

    /** Stand it at (x, y, z), turned as the nine numbers {@code turn} say (row after row; null: not at all), then {@code yaw} about its middle. */
    public Thing stand(double x, double y, double z, float[] turn, double yaw) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        for (int k = 0; k < 3; k++) {
            float a = turn == null ? k == 0 ? 1 : 0 : turn[k], b = turn == null ? k == 1 ? 1 : 0 : turn[3 + k], d = turn == null ? k == 2 ? 1 : 0 : turn[6 + k];
            matrix[k * 4] = c * a + s * d;
            matrix[k * 4 + 1] = b;
            matrix[k * 4 + 2] = -s * a + c * d;
        }
        matrix[12] = (float) x;
        matrix[13] = (float) y;
        matrix[14] = (float) z;
        if (lamp != null) {
            lamp.x = (float) x + lampAt[0];
            lamp.y = (float) y + lampAt[1];
            lamp.z = (float) z + lampAt[2];
        }
        return this;
    }

    /** Whether it stands where it stood a frame ago, as {@link #look} last found it. */
    boolean rests() {
        return rests;
    }

    /** Once a frame: whether it has moved since the last one. */
    void look() {
        System.arraycopy(is, 0, was, 0, 16);
        System.arraycopy(matrix, 0, is, 0, 16);
        rests = java.util.Arrays.equals(was, is);
    }

    /** Where the middle of its shape is in the room. */
    void middle(float[] out) {
        float[] m = prop.middle;
        for (int r = 0; r < 3; r++) out[r] = matrix[r] * m[0] + matrix[4 + r] * m[1] + matrix[8 + r] * m[2] + matrix[12 + r];
    }
}
