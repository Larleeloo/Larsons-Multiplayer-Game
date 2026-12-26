package com.larsons.game.g3d.world;

/**
 * A lamp in the world: a flame, a glowing gun, a muzzle's flash. Its power is in Blender's watts, as the rooms are lit
 * there. A room may have hundreds: each surface is lit by those that reach it ({@link Lamps}), and the ones that matter
 * most from where the player is throw shadows ({@link Shadows}).
 */
public final class Lamp {

    /** Blender's watts to the shader's units: a lamp's power spread over a sphere. */
    static final float WATTS = (float) (1 / (4 * Math.PI));
    /**
     * Light fainter than this (in the shader's units) is not worth drawing: it sets how far a lamp reaches. A room where
     * the eye is used to the dark, or that has much wet in it for lamps to shine on from afar, may say less.
     */
    static final float FAINT = 0.012f;

    public float x, y, z;
    /** Its colour, and its power in watts. */
    public float r = 1, g = 1, b = 1, watts = 10;
    /**
     * How far it reaches, metres: what is lit by it is lit there and then, with the shadows of everything between. And how far
     * all its light goes: a lamp of the room's own whose faint light is in the soft light ({@link #inSoft}) reaches less far.
     */
    public float reach;
    private float whole;
    /** Whether the light it sends farther than {@link #reach} is kept in the room's soft light ({@link RoomLight#far}). */
    boolean inSoft;
    /** How it wavers: 0 steady, 1 a candle, 2 an open fire. */
    public int flicker;
    /** Whether things stand in its light; a flash that lasts a moment need not. */
    public boolean shadow = true;
    /** How much of its light the air round it takes on, 0 to 1, if it throws no shadow: in thick air a flash right before the eye would be all there is to see. */
    public float airy = 1;
    /** How big it is, metres: a small one shines sharper on what is wet. */
    public float size = 0.05f;
    /**
     * Which way it shines (unit length), and how: {@link #ALL_ROUND}, {@link #AHEAD} (most straight ahead, none to the
     * side, as a window does), {@link #LANTERN} (round about, but its foot and its roof keep its light from what is under
     * and over it), or only inside a cone (the cosine of half its width).
     */
    public float wayX, wayY = -1, wayZ, cone = ALL_ROUND;
    public static final float ALL_ROUND = -3, AHEAD = -2, LANTERN = -4;
    /** Its place in the shadow map ({@link LampPlaces}), and that of what moves in its light; less than 0: none. */
    int tile = -1, moving = -1;
    /** How much it counts from where the player is. */
    float counts;
    /** How bright it burns just now (1: as given). */
    float now = 1;

    public Lamp set(double x, double y, double z, float[] colour, double watts) {
        this.x = (float) x;
        this.y = (float) y;
        this.z = (float) z;
        r = colour[0];
        g = colour[1];
        b = colour[2];
        this.watts = (float) watts;
        return faint(FAINT);
    }

    /** One like it, there. */
    Lamp moved(float x, float y, float z) {
        Lamp l = new Lamp().set(x, y, z, new float[]{r, g, b}, watts);
        l.reach = reach;
        l.whole = whole;
        l.inSoft = inSoft;
        l.flicker = flicker;
        l.shadow = shadow;
        l.airy = airy;
        l.size = size;
        l.wayX = wayX;
        l.wayY = wayY;
        l.wayZ = wayZ;
        l.cone = cone;
        l.now = now;
        return l;
    }

    /** Let it reach as far as its light is stronger than {@code least}. */
    Lamp faint(float least) {
        float most = Math.max(r, Math.max(g, b)) * watts * WATTS;
        reach = whole = (float) Math.max(0.5, Math.min(90, Math.sqrt(most / least)));
        return this;
    }

    /** Let it reach only as far as its light is {@code times} stronger than the faintest that counts: the soft light has the rest. */
    void nearer(float times) {
        if (inSoft) reach = whole / (float) Math.sqrt(times);
    }

    /** How its light fades over a distance whose square is {@code d2}, down to nothing at {@code reach} ({@code fade} in {@link Glsl#LIGHT}). */
    static float fade(float d2, float reach) {
        float q = d2 / (reach * reach), k = Math.max(0, 1 - q * q);
        return k * k / Math.max(d2, 0.01f);
    }

    /** Make it shine toward (x, y, z), as {@code cone} says. */
    public Lamp toward(double x, double y, double z, float cone) {
        double dx = x - this.x, dy = y - this.y, dz = z - this.z, l = Math.max(1e-9, Math.sqrt(dx * dx + dy * dy + dz * dz));
        wayX = (float) (dx / l);
        wayY = (float) (dy / l);
        wayZ = (float) (dz / l);
        this.cone = cone;
        return this;
    }

    /** How much of its light goes a way: to what sees it along (dx, dy, dz) ({@code aimed} in {@link Glsl#LIGHT}). */
    float toward(float dx, float dy, float dz) {
        if (cone == ALL_ROUND) return 1;
        if (cone == LANTERN) {
            float t = Math.max(0, Math.min(1, (Math.abs(dy) - 0.55f) / 0.35f));
            return 1 - t * t * (3 - 2 * t);
        }
        float c = -(dx * wayX + dy * wayY + dz * wayZ);
        if (cone == AHEAD) return Math.max(0, c);
        float t = Math.max(0, Math.min(1, (c - cone) / ((1 - cone) * 0.5f)));
        return t * t * (3 - 2 * t);
    }

    /** Whether it shines one way only. */
    boolean aimed() {
        return cone > ALL_ROUND;
    }

    /** What is nearer to it than this throws no shadow: a lantern's own bars would, far too sharp. */
    float near() {
        return cone == LANTERN ? 0.16f : 0.04f;
    }

    /** Half the width of what an aimed lamp lights, a metre off ({@code lampShade} in {@link Glsl#LIGHT} has the same). */
    float spread() {
        return cone == AHEAD ? 2 : (float) Math.min(2, Math.sqrt(1 - cone * cone) / Math.max(cone, 0.01) * 1.06);
    }

    /** Burn for the moment {@code t}: a flame's few waves on top of each other, each lamp ({@code i}) out of step. */
    void burn(double t, int i) {
        if (flicker == 0) {
            now = 1;
            return;
        }
        double p = i * 1.7, k = flicker == 1 ? 0.6 : 1;
        now = (float) (1 + k * (0.09 * Math.sin(t * 11.0 + p) + 0.05 * Math.sin(t * 23.7 + p * 2.3)
                + 0.03 * Math.sin(t * 41.3 + p * 0.7)));
    }
}
