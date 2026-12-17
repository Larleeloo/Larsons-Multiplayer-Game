package com.larsons.game.mp;

import com.larsons.game.casino.Reels;
import com.larsons.game.gfx.Font;
import com.larsons.game.gfx.Texture;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * How the slot machines are drawn on the screen ({@link SlotPanel}), from the
 * casino's own pictures: the reels' symbols ({@code assets/casino/slot_symbols.png},
 * 3D-Modeling's {@code casino_art.py}: the very picture on the machines' reels,
 * each symbol in its own cell, in {@code casino/Reels}' order, then the blur of
 * a turning reel), the five lines' colours (as the tabs on each machine's
 * bezel have them) and each theme's colour (its cabinet's).
 */
final class SlotArt {

    private SlotArt() {}

    /** The symbols' picture: cells this many across and down (casino_art.SLOT_COLS, SLOT_ROWS), each 320 x 216. */
    static final int COLS = 4, ROWS = 5;
    /** A symbol's cell's width for its height. */
    static final float CELL_ASPECT = 320f / 216f;
    /** Each line's colour (casino_art.SLOT_LINES): the middle, the top, the foot, and the two V's. */
    private static final float[][] LINES = {Theme.rgb(232, 44, 44, 1), Theme.rgb(250, 192, 40, 1),
            Theme.rgb(54, 190, 86, 1), Theme.rgb(64, 134, 240, 1), Theme.rgb(214, 72, 204, 1)};
    /** Each theme's colour (casino_art.SLOT_THEMES' tops: the topper's, the cabinet's). */
    private static final float[][] THEMES = {Theme.rgb(190, 16, 26, 1), Theme.rgb(210, 140, 20, 1),
            Theme.rgb(30, 80, 190, 1), Theme.rgb(120, 30, 170, 1), Theme.rgb(20, 120, 70, 1)};
    /** The reels' ivory, under a symbol drawn without its picture. */
    static final float[] IVORY = Theme.rgb(248, 243, 230, 1);

    private static Texture symbols;
    private static boolean tried;

    /** Line {@code line}'s colour. */
    static float[] line(int line) {
        return LINES[Math.floorMod(line, LINES.length)];
    }

    /** Theme {@code theme}'s colour. */
    static float[] theme(int theme) {
        return THEMES[Math.floorMod(theme, THEMES.length)];
    }

    /** The symbols' picture, read the first time it is asked for; null when there is none (plain symbols then). */
    static Texture symbols(Path assets) {
        if (tried) return symbols;
        tried = true;
        Path p = assets.resolve("casino").resolve("slot_symbols.png");
        try {
            if (!Files.isRegularFile(p)) {
                System.err.println("[arcade] no " + p + ": the slot machines' symbols are drawn without it");
                return null;
            }
            BufferedImage img = ImageIO.read(p.toFile());
            if (img != null) symbols = Texture.of(img, false);
        } catch (Exception e) {
            System.err.println("[arcade] cannot read " + p + ": " + e);
        }
        return symbols;
    }

    /**
     * Symbol {@code symbol} ({@code casino/Reels}', or {@link Reels#BLUR}) over the box {@code (x, y, w, h)}, as it
     * is on the reels (on their ivory); {@code alpha} fades it.
     */
    static void symbol(Ui ui, Path assets, int symbol, float x, float y, float w, float h, float alpha) {
        Texture t = symbols(assets);
        if (t == null) {
            ui.rect(x, y, w, h, Theme.withAlpha(IVORY, alpha));
            Font f = ui.small;
            String n = Reels.name(symbol);
            ui.text(f, Ui.fit(f, n, w - 4), x + 2, y + (h - f.lineHeight()) / 2, Theme.rgb(60, 40, 30, alpha));
            return;
        }
        int col = symbol % COLS, row = symbol / COLS;
        float pu = 1.5f / t.width(), pv = 1.5f / t.height();
        ui.image(t, x, y, w, h, col / (float) COLS + pu, row / (float) ROWS + pv, (col + 1) / (float) COLS - pu,
                (row + 1) / (float) ROWS - pv, new float[]{1, 1, 1, alpha});
    }

    /**
     * Symbol {@code symbol} alone, {@code h} high, its middle at {@code (cx, cy)}: the middle of its cell (its
     * ivory's edges trimmed), for the pays and the badges.
     */
    static void icon(Ui ui, Path assets, int symbol, float cx, float cy, float h, float alpha) {
        Texture t = symbols(assets);
        float w = h * 1.08f;
        if (t == null) {
            symbol(ui, assets, symbol, cx - w / 2, cy - h / 2, w, h, alpha);
            return;
        }
        int col = symbol % COLS, row = symbol / COLS;
        // (the cell is wider than the symbol: its middle 73% across, 100% down)
        float cu = (col + 0.5f) / COLS, half = 0.73f / 2 / COLS;
        float pv = 1.5f / t.height();
        ui.image(t, cx - w / 2, cy - h / 2, w, h, cu - half, row / (float) ROWS + pv, cu + half,
                (row + 1) / (float) ROWS - pv, new float[]{1, 1, 1, alpha});
    }

    /** A straight stroke {@code t} thick from {@code (x0, y0)} to {@code (x1, y1)}, in {@code c}. */
    static void stroke(Ui ui, float x0, float y0, float x1, float y1, float t, float[] c) {
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.hypot(dx, dy);
        if (l < 0.01f) return;
        float nx = -dy / l * t / 2, ny = dx / l * t / 2;
        ui.batch().quad(ui.white(), x0 + nx, y0 + ny, 0, x1 + nx, y1 + ny, 0, x1 - nx, y1 - ny, 0, x0 - nx, y0 - ny, 0,
                0, 0, 1, 1, c[0], c[1], c[2], c[3]);
    }

    /**
     * A line through {@code points} (x, y pairs): a soft glow {@code glow} wide under a stroke {@code t} thick,
     * round-jointed, in {@code c}.
     */
    static void line(Ui ui, float[] points, float t, float glow, float[] c, float alpha) {
        int n = points.length / 2;
        if (glow > 0) {
            float[] g = Theme.withAlpha(c, 0.16f * alpha);
            for (int pass = 0; pass < 3; pass++) {
                float w = t + glow * (3 - pass) / 3f;
                for (int i = 0; i + 1 < n; i++) {
                    stroke(ui, points[2 * i], points[2 * i + 1], points[2 * i + 2], points[2 * i + 3], w, g);
                }
                for (int i = 0; i < n; i++) TableArt.dot(ui, points[2 * i], points[2 * i + 1], w / 2, g);
            }
        }
        float[] dark = Theme.withAlpha(Theme.SOOT, 0.55f * alpha);
        for (int i = 0; i + 1 < n; i++) {
            stroke(ui, points[2 * i], points[2 * i + 1] + 1.5f, points[2 * i + 2], points[2 * i + 3] + 1.5f, t + 2, dark);
        }
        float[] col = Theme.withAlpha(c, alpha);
        for (int i = 0; i + 1 < n; i++) {
            stroke(ui, points[2 * i], points[2 * i + 1], points[2 * i + 2], points[2 * i + 3], t, col);
        }
        for (int i = 0; i < n; i++) TableArt.dot(ui, points[2 * i], points[2 * i + 1], t / 2, col);
    }

    /**
     * A meter as a machine has them (TOKENS, BET, WIN): its name small over a dark inset with its figure in lit
     * gold; {@code lit} 0..1 glows it.
     */
    static void meter(Ui ui, String name, String value, float x, float y, float w, float h, float k, float[] c,
                      float lit) {
        Font label = TableArt.font(ui, Math.round(10 * k), true);
        Font big = TableArt.font(ui, Math.round(Math.min(22 * k, h * 0.55f)), true);
        ui.text(label, name, x + (w - label.width(name)) / 2, y, Theme.withAlpha(Theme.HINT, 0.95f));
        float iy = y + label.lineHeight() + 2 * k, ih = h - label.lineHeight() - 2 * k;
        if (lit > 0) TableArt.shadow(ui, x - 2, iy - 2, w + 4, ih + 4, 10 * k, Theme.withAlpha(c, 0.5f * lit));
        TableArt.roundEdged(ui, x, iy, w, ih, 7 * k, 1.5f, Theme.withAlpha(c, 0.35f + 0.5f * lit),
                Theme.rgb(14, 8, 18, 0.94f));
        TableArt.round(ui, x + 3, iy + 3, w - 6, ih * 0.4f, 5 * k, Theme.withAlpha(Theme.TITLE, 0.04f));
        String v = Ui.fit(big, value, w - 10 * k);
        TableArt.shadowed(ui, big, v, x + (w - big.width(v)) / 2, iy + (ih - big.lineHeight()) / 2, c);
    }
}
