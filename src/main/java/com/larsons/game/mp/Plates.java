package com.larsons.game.mp;

import com.larsons.game.gfx.Font;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.tokens.Unlockables;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

/**
 * Nameplates: a player's name on the plate their look names ({@code
 * plate=rainbow|silver|gold|platinum}, {@link Unlockables}) - over their head
 * in the lobby, in the list of who is here, at the cabinets' games - or on the
 * plain dark one everyone has.
 *
 * <p>The rainbow plate's colours run along it; the metal ones are lit like
 * polished metal, bright along the top, a dark line through the middle where
 * the room is reflected, with a gleam that sweeps across every few seconds -
 * and platinum, the hardest won, glints with points of light and a faint
 * sheen of colour.
 */
final class Plates {

    private Plates() {}

    /** The plates everyone can see, in the order they are won or bought, for previews. */
    static final String[] ALL = {"rainbow", "silver", "gold", "platinum"};

    /** A metal: its colour from top to bottom, its edge, its lettering, and how often it gleams. */
    private record Metal(int[] rows, int edge, int text, double gleam) {}

    private static final Metal SILVER = new Metal(new int[]{0xf0f2f5, 0xd3d7de, 0xb2b8c2, 0x7b8392, 0xa1a8b4,
            0xcbd0d8}, 0x4d5461, 0x1c2230, 3.4);
    private static final Metal GOLD = new Metal(new int[]{0xfff6c4, 0xffe07a, 0xf2c14b, 0xa8740c, 0xd29a26,
            0xf5cf62}, 0x6e4704, 0x341f00, 2.8);
    private static final Metal PLATINUM = new Metal(new int[]{0xffffff, 0xf6f3ff, 0xe4e6f8, 0xb4b8d8, 0xd6daf2,
            0xfaf8ff}, 0x5a5f86, 0x161a34, 2.2);

    /** The plate {@code look} shows its name on (null: the plain one). */
    static String of(Appearance look) {
        if (look == null) return null;
        String p = look.get(Unlockables.PLATE);
        return Unlockables.plate(p) == null ? null : p;
    }

    /** How wide a plate for {@code name} in {@code f} is. */
    static float width(Font f, String name) {
        return f.width(name) + 16;
    }

    /**
     * {@code name} in {@code f} on plate {@code plate} (null: the plain one),
     * the box {@code (x, y, w, h)}, faded to {@code alpha}; {@code text} is
     * the lettering's colour on the plain plate (the others have their own).
     */
    static void draw(Ui ui, Font f, String name, String plate, float x, float y, float w, float h, float alpha,
                     float[] text) {
        double t = System.nanoTime() / 1e9;
        float tx = x + (w - f.width(name)) / 2, ty = y + (h - f.lineHeight()) / 2;
        switch (plate == null ? "" : plate) {
            case "rainbow" -> {
                rainbow(ui, x, y, w, h, alpha, t);
                outlined(ui, f, name, tx, ty, Theme.withAlpha(Theme.TITLE, alpha), Theme.rgb(20, 8, 40, 0.75f * alpha));
            }
            case "silver" -> metal(ui, f, name, x, y, w, h, alpha, t, SILVER, false);
            case "gold" -> metal(ui, f, name, x, y, w, h, alpha, t, GOLD, false);
            case "platinum" -> metal(ui, f, name, x, y, w, h, alpha, t, PLATINUM, true);
            default -> {
                ui.rect(x, y, w, h, Theme.withAlpha(Theme.SOOT, 0.55f * alpha));
                ui.text(f, name, tx, ty, Theme.withAlpha(text, alpha * text[3]));
            }
        }
    }

    /** The colours of the rainbow running along the plate, a gleam sweeping over them. */
    private static void rainbow(Ui ui, float x, float y, float w, float h, float alpha, double t) {
        float strip = 2;
        for (float sx = 0; sx < w; sx += strip) {
            float sw = Math.min(strip, w - sx);
            double hue = (sx / Math.max(1, w) * 0.85 - t * 0.32) % 1.0;
            if (hue < 0) hue += 1;
            float[] c = hsv(hue, 0.62, 1.0, 0.94f * alpha);
            ui.rect(x + sx, y, sw, h, c);
        }
        // lit along the top, a little shadow along the foot
        ui.rect(x, y, w, Math.max(1, h * 0.28f), new float[]{1, 1, 1, 0.22f * alpha});
        ui.rect(x, y + h - Math.max(1, h * 0.22f), w, Math.max(1, h * 0.22f), new float[]{0.1f, 0, 0.2f, 0.16f * alpha});
        gleam(ui, x, y, w, h, alpha, t, 2.4, 0.55f);
        twinkles(ui, x, y, w, h, alpha, t, 3);
        ui.outline(x, y, w, h, 1, new float[]{1, 1, 1, 0.55f * alpha});
    }

    /** Polished metal: lit along the top, the room's dark line through it, a gleam, an engraved name. */
    private static void metal(Ui ui, Font f, String name, float x, float y, float w, float h, float alpha, double t,
                              Metal m, boolean sparkle) {
        int n = m.rows.length;
        // the bands of the metal's shine, top to bottom, each fading into the next
        int rows = Math.max(n, Math.round(h / 1.5f));
        float rh = h / rows;
        for (int i = 0; i < rows; i++) {
            double at = i / (double) Math.max(1, rows - 1) * (n - 1);
            int lo = (int) Math.floor(at), hi = Math.min(n - 1, lo + 1);
            float k = (float) (at - lo);
            ui.rect(x, y + i * rh, w, rh + 0.5f, mix(m.rows[lo], m.rows[hi], k, alpha));
        }
        if (sparkle) {
            // platinum: a sheen of every colour drifting along it, like light on a pearl
            for (float sx = 0; sx < w; sx += 3) {
                double hue = (sx / Math.max(1, w) * 0.7 + t * 0.12) % 1.0;
                ui.rect(x + sx, y, Math.min(3, w - sx), h, hsv(hue, 0.55, 1.0, 0.16f * alpha));
            }
        }
        gleam(ui, x, y, w, h, alpha, t, m.gleam, sparkle ? 0.9f : 0.75f);
        ui.outline(x, y, w, h, 1, Theme.withAlpha(Theme.hex(m.edge, 1), alpha));
        if (sparkle) {
            // and an edge that shifts through the colours
            ui.outline(x + 1, y + 1, w - 2, h - 2, 1, hsv(t * 0.15, 0.45, 1.0, 0.9f * alpha));
        }
        ui.rect(x + 1, y + 1, w - 2, 1, new float[]{1, 1, 1, 0.65f * alpha});
        if (sparkle) twinkles(ui, x, y, w, h, alpha, t, 4);
        // the name cut into it: light below each letter, the letter dark
        float tx = x + (w - f.width(name)) / 2, ty = y + (h - f.lineHeight()) / 2;
        ui.text(f, name, tx, ty + 1, new float[]{1, 1, 1, 0.55f * alpha});
        ui.text(f, name, tx, ty, Theme.withAlpha(Theme.hex(m.text, 1), alpha));
    }

    /**
     * A slanted band of light that sweeps across the plate every {@code
     * period} seconds (and is gone between): added to what is there, kept
     * within the plate.
     */
    private static void gleam(Ui ui, float x, float y, float w, float h, float alpha, double t, double period,
                              float strength) {
        double phase = (t % period) / period;               // 0..1 of the sweep's round
        double sweep = 0.55;                                // the part of it spent crossing
        if (phase > sweep) return;
        float band = Math.max(10, h * 0.9f), slant = 0.6f;
        float centre = (float) (x - band - h * slant + (w + 2 * band + h * slant) * (phase / sweep));
        float rowH = 1.5f;
        for (float ry = 0; ry < h; ry += rowH) {
            float rh = Math.min(rowH, h - ry);
            float c = centre + (h - ry) * slant;                // leaning: further on at the top
            for (int s = -3; s <= 3; s++) {
                float sw = band / 7f;
                float sx = c + s * sw - sw / 2;
                float x0 = Math.max(x + 1, sx), x1 = Math.min(x + w - 1, sx + sw);
                if (x1 <= x0) continue;
                float k = (float) (1 - Math.abs(s) / 3.5);
                ui.batch().glowRect(ui.white(), x0, y + ry, x1 - x0, rh, 0, 0, 1, 1, 1, 1, 1,
                        strength * k * k * alpha);
            }
        }
    }

    /** Points of light that come and go along the plate: {@code n} of them. */
    private static void twinkles(Ui ui, float x, float y, float w, float h, float alpha, double t, int n) {
        for (int i = 0; i < n; i++) {
            double speed = 0.7 + 0.23 * i;
            double life = (t * speed + i * 0.37) % 1.0;
            int cycle = (int) Math.floor(t * speed + i * 0.37);
            // a new place for it each time it comes back, along the plate's top and bottom edges
            double rx = frac(Math.sin((cycle + 1) * 12.9898 + i * 78.233) * 43758.5453);
            double ry = frac(Math.sin((cycle + 1) * 39.3468 + i * 11.135) * 24634.6345);
            float px = x + 4 + (float) rx * (w - 8), py = y + 2 + (float) ry * (h - 4);
            float b = (float) Math.sin(Math.PI * life);
            b = b * b;
            float r = 1.5f + 3.5f * b;
            ui.batch().glowRect(ui.white(), px - r, py - 0.5f, 2 * r, 1, 0, 0, 1, 1, 1, 1, 1, 0.9f * b * alpha);
            ui.batch().glowRect(ui.white(), px - 0.5f, py - r, 1, 2 * r, 0, 0, 1, 1, 1, 1, 1, 0.9f * b * alpha);
            ui.batch().glowRect(ui.white(), px - 1, py - 1, 2, 2, 0, 0, 1, 1, 1, 1, 1, 0.8f * b * alpha);
        }
    }

    /** {@code s} in {@code c} with an edge of {@code edge} all round it, to be read on any colour. */
    private static void outlined(Ui ui, Font f, String s, float x, float y, float[] c, float[] edge) {
        ui.text(f, s, x - 1, y, edge);
        ui.text(f, s, x + 1, y, edge);
        ui.text(f, s, x, y - 1, edge);
        ui.text(f, s, x, y + 1, edge);
        ui.text(f, s, x + 1, y + 1, edge);
        ui.text(f, s, x, y, c);
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }

    private static float[] mix(int a, int b, float k, float alpha) {
        float[] ca = Theme.hex(a, 1), cb = Theme.hex(b, 1);
        return new float[]{ca[0] + (cb[0] - ca[0]) * k, ca[1] + (cb[1] - ca[1]) * k, ca[2] + (cb[2] - ca[2]) * k,
                0.97f * alpha};
    }

    /** A colour from its hue, saturation and value (all 0..1). */
    static float[] hsv(double h, double s, double v, float a) {
        double r, g, b;
        double hh = (h % 1.0 + 1.0) % 1.0 * 6;
        int i = (int) Math.floor(hh);
        double f = hh - i, p = v * (1 - s), q = v * (1 - s * f), u = v * (1 - s * (1 - f));
        switch (i) {
            case 0 -> { r = v; g = u; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = u; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = u; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return new float[]{(float) r, (float) g, (float) b, a};
    }
}
