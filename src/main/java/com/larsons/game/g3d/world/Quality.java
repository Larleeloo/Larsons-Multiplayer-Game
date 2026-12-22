package com.larsons.game.g3d.world;

/**
 * How well the looter-shooter's world is drawn, from {@link #LOW}, for graphics built into the processor, to
 * {@link #ULTRA}, for cards with time to spare. The settings' "Graphics" row picks one; everything it changes is listed
 * here and nowhere else.
 */
public enum Quality {

    /** Built-in graphics: a smaller picture, single-tap shadows, no mirrored floors. */
    LOW("Low", 0.667f, 0, 1, 2, 2048, 128, 1024, 0, 1, 0, 80, 45, 32, 0, 0, 24, 16, 0.25f, 0.6f, 0.45f),
    MEDIUM("Medium", 1f, 2, 0, 4, 4096, 192, 1536, 2, 2, 6, 112, 63, 48, 1, 16, 40, 8, 0.5f, 0.8f, 0.7f),
    /** What the target pictures look like. */
    HIGH("High", 1f, 4, 0, 8, 4096, 256, 2048, 4, 3, 10, 160, 90, 64, 2, 28, 64, 4, 1f, 1f, 1f),
    ULTRA("Ultra", 1f, 4, 0, 16, 8192, 512, 4096, 8, 3, 16, 192, 108, 96, 3, 48, 96, 1, 1.5f, 1.25f, 1.6f);

    /** Its name in the settings. */
    public final String label;
    /** The picture's size to the window's; how many samples smooth its edges. */
    public final float scale;
    public final int samples;
    /** How often textures are halved, and how many times smoothed at a slant. */
    public final int halvings, slant;
    /** The shadow map's width; each lamp's six faces in it; the moon's part; for how many lamps what moves throws shadows; how soft a shadow's edge (1 to 3); steps toward the moon for the shadows of small things (0: none). */
    public final int shadowMap, lampShadow, moonShadow, moving, shade, close;
    /** The fog's cells: across, down, deep. */
    public final int fogAcross, fogDown, fogDeep;
    /** Dark corners worked out from the picture (0 none, to 3); steps a mirrored ray may take (0: none is sent). */
    public final int contact, mirror;
    /** The most lamps one thing is lit by at once. */
    public final int lamps;
    /**
     * How many times stronger than the faintest that counts a lamp's light must be to be worked out at every pixel, shadows and
     * all (1: all of it is). The rest was worked out with the soft light, once and more roughly: one of {@link RoomLight#NEARER}.
     */
    public final int nearer;
    /** How many sparks, smoke puffs and drops; how far off models get simpler; how far small things are drawn. */
    public final float particles, detail, far;

    Quality(String label, float scale, int samples, int halvings, int slant, int shadowMap, int lampShadow,
            int moonShadow, int moving, int shade, int close, int fogAcross, int fogDown, int fogDeep, int contact, int mirror, int lamps, int nearer,
            float particles, float detail, float far) {
        this.label = label;
        this.scale = scale;
        this.samples = samples;
        this.halvings = halvings;
        this.slant = slant;
        this.shadowMap = shadowMap;
        this.lampShadow = lampShadow;
        this.moonShadow = moonShadow;
        this.moving = moving;
        this.shade = shade;
        this.close = close;
        this.fogAcross = fogAcross;
        this.fogDown = fogDown;
        this.fogDeep = fogDeep;
        this.contact = contact;
        this.mirror = mirror;
        this.lamps = lamps;
        this.nearer = nearer;
        this.particles = particles;
        this.detail = detail;
        this.far = far;
    }

    /**
     * What a card is likely to manage, by the name it goes by ({@code renderer}, as OpenGL has it; {@code software}: there is
     * no card at work): a first guess, until the player picks one or the speed test has measured it.
     */
    public static Quality suits(String renderer, boolean software) {
        String n = renderer == null ? "" : renderer.toLowerCase(java.util.Locale.ROOT);
        if (software) return LOW;
        if (n.contains("geforce") || n.contains("nvidia") || n.contains("quadro") || n.contains("rtx")) {
            return n.matches(".*\\b(mx ?\\d{3}|gts? ?\\d{3,4}m?|[3-9]\\d{2}m)\\b.*") ? MEDIUM : HIGH;
        }
        if (n.contains("radeon")) return n.matches(".*radeon *(\\(tm\\))? *(rx|pro|vii|r9).*") ? HIGH : n.matches(".*\\b[78]\\d0m\\b.*") ? MEDIUM : LOW;
        if (n.contains("arc")) return n.matches(".*\\b[ab]\\d{3}\\b.*") ? HIGH : MEDIUM;
        if (n.contains("intel") || n.contains("iris") || n.contains("uhd")) return LOW;
        return MEDIUM;
    }

    /** The one called {@code name} (its {@link #label} or its Java name, in any case), or {@code fallback}. */
    public static Quality of(String name, Quality fallback) {
        for (Quality q : values()) if (q.name().equalsIgnoreCase(name) || q.label.equalsIgnoreCase(name)) return q;
        return fallback;
    }
}
