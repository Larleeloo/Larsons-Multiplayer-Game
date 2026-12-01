package com.larsons.game.ui;

/**
 * The menus' colours: stained oak and brass, iron and copper, cream
 * lettering - the game's steampunk-meets-medieval look, which every panel,
 * button and bar is drawn in ({@link Ui}). Straight RGBA, 0–1.
 */
public final class Theme {

    private Theme() {}

    public static final float[] BACKGROUND = rgb(20, 15, 12, 1f);
    /** A panel's stained oak, where the wood itself is not drawn. */
    public static final float[] PANEL = rgb(40, 29, 20, 0.95f);
    /** The brass that frames a panel and a button. */
    public static final float[] PANEL_EDGE = rgb(150, 112, 54, 1f);
    public static final float[] SCRIM = rgb(10, 7, 5, 0.6f);
    public static final float[] TITLE = rgb(248, 234, 204, 1f);
    public static final float[] ITEM = rgb(210, 194, 164, 1f);
    public static final float[] ITEM_SELECTED = rgb(255, 214, 110, 1f);
    public static final float[] ITEM_DISABLED = rgb(134, 118, 98, 1f);
    public static final float[] ACCENT = rgb(244, 198, 96, 1f);
    public static final float[] WARNING = rgb(236, 116, 88, 1f);
    /** Verdigris: what is well. */
    public static final float[] OK = rgb(126, 204, 160, 1f);
    public static final float[] HINT = rgb(234, 224, 202, 1f);
    public static final float[] BUTTON = rgb(54, 41, 30, 1f);
    public static final float[] BUTTON_HOVER = rgb(84, 62, 40, 1f);

    // the metalwork: brass lit from the top left, iron, copper and the ink on parchment
    public static final float[] BRASS = rgb(176, 134, 64, 1f);
    public static final float[] BRASS_LIGHT = rgb(232, 196, 116, 1f);
    public static final float[] BRASS_DARK = rgb(96, 68, 30, 1f);
    public static final float[] COPPER = rgb(190, 110, 70, 1f);
    public static final float[] IRON = rgb(58, 56, 58, 1f);
    public static final float[] SOOT = rgb(14, 10, 8, 1f);
    public static final float[] INK = rgb(52, 34, 20, 1f);
    public static final float[] INK_FADED = rgb(112, 88, 62, 1f);

    /**
     * The arcade's colours instead (the multiplayer game, {@code mp/Arcade}):
     * dark glass and neon - cyan edges, pink for what is chosen, white
     * lettering. The same names, so every page drawn with them changes with
     * them; set once, before anything is drawn.
     */
    public static void arcade() {
        set(BACKGROUND, 8, 6, 20, 1f);
        set(PANEL, 14, 12, 34, 0.93f);
        set(PANEL_EDGE, 0, 214, 255, 1f);
        set(SCRIM, 4, 2, 12, 0.62f);
        set(TITLE, 255, 255, 255, 1f);
        set(ITEM, 206, 212, 240, 1f);
        set(ITEM_SELECTED, 255, 236, 120, 1f);
        set(ITEM_DISABLED, 112, 114, 152, 1f);
        set(ACCENT, 255, 84, 196, 1f);
        set(WARNING, 255, 104, 104, 1f);
        set(OK, 96, 255, 170, 1f);
        set(HINT, 226, 230, 255, 1f);
        set(BUTTON, 22, 18, 52, 0.96f);
        set(BUTTON_HOVER, 54, 28, 98, 1f);
        set(BRASS, 0, 196, 255, 1f);
        set(BRASS_LIGHT, 150, 240, 255, 1f);
        set(BRASS_DARK, 34, 64, 128, 1f);
        set(COPPER, 255, 140, 60, 1f);
        set(IRON, 60, 60, 82, 1f);
        set(SOOT, 5, 4, 14, 1f);
        set(INK, 30, 24, 60, 1f);
        set(INK_FADED, 100, 96, 140, 1f);
    }

    private static void set(float[] c, int r, int g, int b, float a) {
        c[0] = r / 255f;
        c[1] = g / 255f;
        c[2] = b / 255f;
        c[3] = a;
    }

    public static float[] rgb(int r, int g, int b, float a) {
        return new float[]{r / 255f, g / 255f, b / 255f, a};
    }

    /** The colour {@code 0xRRGGBB}, {@code a} opaque. */
    public static float[] hex(int rgb, float a) {
        return rgb(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, a);
    }

    public static float[] withAlpha(float[] c, float a) {
        return new float[]{c[0], c[1], c[2], a};
    }
}
