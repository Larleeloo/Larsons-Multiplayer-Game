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
    /** The ground out of doors: a second texture on it where people walk, how large it is laid and how deep its bumps are. */
    public final boolean ground;
    public final String over;
    public final float metresOver, bumpOver;
    /** Grass on it ({@link Grass}): tufts a square metre where it grows thickest (0: none), and how tall the tallest are, metres. */
    public final float grass, tall;
    /** Standing water; grass that sways in the wind; a ghost, and how strongly it shows; a doorway full of light. */
    public final boolean ripples, sways, ghost, veil;
    /** It takes the colour of the {@link Thing} it is on, what it glows with too: a gun's inlays. */
    public final boolean dyed;
    /** Whether it throws shadows: what is round a lamp's light must not, or the lamp lights nothing but that. */
    public final boolean casts;
    /** How brightly the texture shines of itself: a window with a light behind it. */
    public final float shine, strength;
    /** How strong the lines are that rule a plain one into metres (0: there are none). */
    public final float ruled;
    /**
     * What a shot leaves in it ({@link Marks}): 0 a crater as in stone, 1 a hole as in wood, 2 a dent as in metal, 3 a pit as in earth,
     * -1 nothing. As its texture says, or as its file does ({@code hit}: "stone", "wood" ...).
     */
    final int hit;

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
        ground = Json.bool(j, "ground", false);
        over = Json.str(j, "over", null);
        metresOver = num(j, "metres over", 1);
        bumpOver = num(j, "bump over", 1);
        grass = num(j, "grass", 0);
        tall = num(j, "tall", 0.3f);
        ripples = Json.bool(j, "ripples", false);
        sways = Json.bool(j, "sways", false);
        ghost = Json.bool(j, "ghost", false);
        veil = Json.bool(j, "veil", false);
        dyed = Json.bool(j, "dyed", false);
        casts = Json.bool(j, "casts", true);
        shine = num(j, "shine", 0);
        strength = num(j, "strength", 1);
        ruled = num(j, "ruled", 0);
        colour = three(j.get("colour"), 0.5f, 0.5f, 0.5f);
        glow = new float[3];
        if (j.get("glow") instanceof List<?> g && g.size() == 4) {
            float k = ((Number) g.get(3)).floatValue();
            for (int i = 0; i < 3; i++) glow[i] = ((Number) g.get(i)).floatValue() * k;
        }
        if (spark) for (int i = 0; i < 3; i++) glow[i] = colour[i] * strength;
        String takes = Json.str(j, "hit", null);
        hit = takes != null ? List.of("stone", "wood", "metal", "earth").indexOf(takes)
                : glass || ghost || veil || ripples || sways || spark || shine > 0 ? -1 : ground || texture == null ? ground ? 3 : 0 : switch (texture) {
            case "wood", "walnut", "bark", "linen", "leather", "hide" -> 1;
            case "iron", "steel", "brass" -> 2;
            case "soil", "mud" -> 3;
            default -> 0;
        };
    }

    /** What a shot leaves in it: 0 a crater as in stone, 1 a hole as in wood, 2 a dent as in metal, 3 a pit as in earth, -1 nothing. */
    public int takes() {
        return hit;
    }

    /** Whether light goes through it: it is drawn last, and the soft light does not stop at it. */
    public boolean clear() {
        return glass || ghost || veil;
    }

    static float num(Map<String, Object> j, String key, double fallback) {
        return (float) Json.num(j, key, fallback);
    }

    /** The same way, one metre long. */
    static float[] unit(float[] v) {
        float l = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return l < 1e-9f ? new float[]{0, 1, 0} : new float[]{v[0] / l, v[1] / l, v[2] / l};
    }

    /** Three numbers out of a list, or the ones given. */
    static float[] three(Object o, float a, float b, float c) {
        if (!(o instanceof List<?> l) || l.size() < 3) return new float[]{a, b, c};
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) out[i] = ((Number) l.get(i)).floatValue();
        return out;
    }
}
