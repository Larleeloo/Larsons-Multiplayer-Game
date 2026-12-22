package com.larsons.game.g3d.world;

import com.larsons.game.util.Json;

import java.util.List;
import java.util.Map;

/**
 * What a wall, a floor or a thing in a room is made of: a texture and how it has aged, in the words of the kit that
 * builds the rooms ({@code surface()} in 3D-Modeling's {@code looter_shooter/kit.py}). The shader reads the same
 * numbers the target pictures were made with, so a room looks in the game as it did there.
 */
public final class Surface {

    public final String name;
    /** The texture's name ({@link Pictures}); null: one plain colour. */
    public final String texture;
    /** How many metres one turn of the texture covers, and how much smaller or larger it is laid here. */
    public final float metres, scale;
    /** Laid by the model's own coordinates (metres), rather than from the three axes. */
    public final boolean uv;
    public final float[] tint;
    /** How much each part's brightness differs from the next; how deep the bumps are; how rough. */
    public final float vary, bump, rough;
    /** How much of it is wet, mossy, dusty; how dark its corners; how pale its cut edges; how damp near the ground. */
    public final float wet, moss, dust, grime, wear, low;
    /** How far one axis' picture runs into the next round a corner. */
    public final float blend;
    /** How far a strip's rim is eaten away, and how deep the folds along it are. */
    public final float fray, crease;
    /** How much of it is metal: 0 to 1, or less than 0 where the texture says. */
    public final float metal;
    /** Light it gives off itself (colour times strength). */
    public final float[] glow;
    /** A plain one's colour (linear). */
    public final float[] colour;
    /** Clear glass; light alive in a tube ({@code spark}: its colour, its threads' size, how dark between them). */
    public final boolean glass, spark;
    public final float sparkScale, sparkDark;

    Surface(String name, Map<String, Object> j) {
        this.name = name;
        texture = Json.str(j, "texture", null);
        metres = num(j, "metres", 1);
        scale = num(j, "scale", 1);
        uv = Json.bool(j, "uv", false);
        tint = three(j.get("tint"), 1, 1, 1);
        boolean plain = texture == null;
        vary = num(j, "vary", plain ? 0 : 0.22f);
        bump = num(j, "bump", 1);
        rough = num(j, "rough", 1);
        wet = num(j, "wet", 0);
        moss = num(j, "moss", 0);
        dust = num(j, "dust", 0);
        grime = num(j, "grime", plain ? 0 : 0.5f);
        wear = num(j, "wear", plain ? 0 : 0.35f);
        low = num(j, "low", 0);
        blend = num(j, "blend", 0.2f);
        fray = num(j, "fray", 0);
        crease = num(j, "crease", 0);
        metal = num(j, "metal", plain ? 0 : -1);
        glass = Json.bool(j, "glass", false);
        spark = Json.bool(j, "spark", false);
        sparkScale = num(j, "scale", 60);
        sparkDark = num(j, "dark", 0.15f);
        colour = three(j.get("colour"), 0.5f, 0.5f, 0.5f);
        glow = new float[3];
        if (j.get("glow") instanceof List<?> g && g.size() == 4) {
            float k = ((Number) g.get(3)).floatValue();
            for (int i = 0; i < 3; i++) glow[i] = ((Number) g.get(i)).floatValue() * k;
        }
        if (spark) {
            float k = num(j, "strength", 1);
            for (int i = 0; i < 3; i++) glow[i] = colour[i] * k;
        }
    }

    /** Whether light goes through it: it is drawn last, and the soft light does not stop at it. */
    public boolean clear() {
        return glass;
    }

    static float num(Map<String, Object> j, String key, double fallback) {
        return (float) Json.num(j, key, fallback);
    }

    /** Three numbers out of a list, or the ones given. */
    static float[] three(Object o, float a, float b, float c) {
        if (!(o instanceof List<?> l) || l.size() < 3) return new float[]{a, b, c};
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) out[i] = ((Number) l.get(i)).floatValue();
        return out;
    }
}
