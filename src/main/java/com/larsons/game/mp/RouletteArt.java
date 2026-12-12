package com.larsons.game.mp;

import com.larsons.game.casino.Spin;
import com.larsons.game.gfx.Font;
import com.larsons.game.gfx.PixelData;
import com.larsons.game.gfx.Texture;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * How roulette is drawn on the screen ({@link RoulettePanel}), from the
 * casino's own pictures in {@code assets/casino} (3D-Modeling's {@code
 * casino_art.py}): the wheel's turning part ({@code roulette_wheel.png}, the
 * picture on the table's wheel, its square's corners cut away here), the bowl
 * round it ({@code roulette_bowl.png}), the layout ({@code
 * roulette_layout.png}: cut from the felt on the table, so it is the same
 * felt) and each stool's chips ({@code roulette_chips.png}: the colour its
 * player bets in, as at a real table).
 */
final class RouletteArt {

    private RouletteArt() {}

    /** The layout picture's part of the felt's (fractions of its 2048 x 1024: casino_art.LAYOUT_CROP). */
    static final double U0 = 57 / 2048.0, V0 = 66 / 1024.0, U1 = 1911 / 2048.0, V1 = 884 / 1024.0;
    /** The layout picture's width for its height. */
    static final float LAYOUT_ASPECT = (float) ((U1 - U0) * 2048 / ((V1 - V0) * 1024));
    /** How far the bowl's picture reaches, the turning part's radius 1 (its 0.5 m of the wheel's 0.405). */
    static final float BOWL = 0.5f / (float) Spin.RADIUS;
    /** Each stool's chips' colour (casino_art.WHEEL_CHIPS), and the colour of the inlays round their rims. */
    private static final float[][] COLOURS = {Theme.rgb(230, 60, 140, 1), Theme.rgb(60, 160, 235, 1),
            Theme.rgb(245, 140, 40, 1), Theme.rgb(150, 90, 220, 1), Theme.rgb(240, 210, 60, 1),
            Theme.rgb(40, 190, 170, 1), Theme.rgb(235, 235, 235, 1), Theme.rgb(150, 95, 60, 1)};
    private static final float[] INLAY = Theme.rgb(246, 238, 220, 1), INLAY_DARK = Theme.rgb(60, 54, 50, 1);
    /** The numbers' colours: green, red, black (as the felt and the wheel have them). */
    static final float[] GREEN = Theme.rgb(0, 128, 64, 1), RED = Theme.rgb(196, 22, 32, 1),
            BLACK = Theme.rgb(24, 22, 26, 1);

    private static final Map<String, Texture> pictures = new HashMap<>();
    private static final Map<String, Boolean> tried = new HashMap<>();

    /** Stool {@code stool}'s colour. */
    static float[] colour(int stool) {
        return COLOURS[Math.floorMod(stool, COLOURS.length)];
    }

    /** A number's colour ({@code casino/Wheel.GREEN, RED, BLACK}). */
    static float[] numberColour(int colour) {
        return colour == 1 ? RED : colour == 2 ? BLACK : GREEN;
    }

    // ------------------------------------------------------------------ the pictures

    /** The wheel's turning part, round (its corners clear); null when its picture is missing. */
    static Texture rotor(Path assets) {
        return picture(assets, "roulette_wheel.png", 1);
    }

    /** The bowl round it (clear inside its gilt lip and outside its rim). */
    static Texture bowl(Path assets) {
        return picture(assets, "roulette_bowl.png", 0);
    }

    /** The layout, cut from the felt. */
    static Texture layout(Path assets) {
        return picture(assets, "roulette_layout.png", 0);
    }

    /**
     * The stools' chips: their tops in the first row, eight across (as {@code casino_chips.png} lays them out),
     * each cut round.
     */
    static Texture chips(Path assets) {
        return picture(assets, "roulette_chips.png", 2);
    }

    /**
     * {@code name} from {@code assets/casino}, read the first time it is asked for; {@code cut} 1: cut round,
     * 2: each of the eight squares along its top cut round (a chip's top).
     */
    private static Texture picture(Path assets, String name, int cut) {
        if (tried.containsKey(name)) return pictures.get(name);
        tried.put(name, true);
        Path p = assets.resolve("casino").resolve(name);
        try {
            if (!Files.isRegularFile(p)) {
                System.err.println("[arcade] no " + p + ": roulette is drawn without it");
                return null;
            }
            BufferedImage img = ImageIO.read(p.toFile());
            if (img == null) return null;
            Texture t = cut == 1 ? Texture.upload(roundCut(img), false)
                    : cut == 2 ? Texture.upload(chipCut(img), false) : Texture.of(img, false);
            pictures.put(name, t);
            return t;
        } catch (Exception e) {
            System.err.println("[arcade] cannot read " + p + ": " + e);
            return null;
        }
    }

    /** {@code img} with everything outside the circle in its square made clear (its edge soft, a pixel wide). */
    static PixelData roundCut(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
        double cx = w / 2.0, cy = h / 2.0, r = Math.min(w, h) / 2.0 - 0.5;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy);
                double a = Math.max(0, Math.min(1, r - d + 0.5));
                int i = y * w + x;
                int alpha = (int) Math.round(((argb[i] >>> 24) & 0xFF) * a);
                argb[i] = (alpha << 24) | (argb[i] & 0xFFFFFF);
            }
        }
        return PixelData.of(argb, w, h);
    }

    /** The chips' picture with each top (the first row's eight squares) cut round. */
    static PixelData chipCut(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
        int cs = w / 8;
        double r = cs / 2.0 - 1.5;
        for (int y = 0; y < Math.min(h, cs); y++) {
            for (int x = 0; x < w; x++) {
                double cx = (x / cs) * cs + cs / 2.0;
                double d = Math.hypot(x + 0.5 - cx, y + 0.5 - cs / 2.0);
                double a = Math.max(0, Math.min(1, r - d + 0.5));
                int i = y * w + x;
                argb[i] = ((int) Math.round(255 * a) << 24) | (argb[i] & 0xFFFFFF);
            }
        }
        return PixelData.of(argb, w, h);
    }

    // ------------------------------------------------------------------ the wheel

    /**
     * The wheel seen from above, its middle at {@code (cx, cy)} and its turning part {@code r} in radius: the
     * bowl, the turning part turned {@code angle} (clockwise, as {@link Spin}'s), and the ball where {@code ball}
     * says (null: none on the wheel).
     */
    static void wheel(Ui ui, Path assets, float cx, float cy, float r, double angle, Spin.Ball ball, float alpha) {
        float br = r * BOWL;
        TableArt.shadow(ui, cx - br, cy - br + 8, 2 * br, 2 * br, br * 0.16f, Theme.withAlpha(Theme.SOOT, 0.6f * alpha));
        Texture rot = rotor(assets), bowl = bowl(assets);
        float[] tint = {alpha, alpha, alpha, alpha};
        if (rot != null) {
            ui.turn(cx, cy, angle, 1);
            ui.image(rot, cx - r, cy - r, 2 * r, 2 * r, tint);
            ui.straight();
        } else {
            TableArt.dot(ui, cx, cy, r, Theme.rgb(110, 50, 24, alpha));
            for (int i = 0; i < 38; i++) {
                double a = angle + 2 * Math.PI * i / 38;
                int pocket = com.larsons.game.casino.Wheel.pocketAt(i);
                float px = cx + (float) Math.cos(a) * r * 0.86f, py = cy + (float) Math.sin(a) * r * 0.86f;
                TableArt.dot(ui, px, py, r * 0.06f, Theme.withAlpha(numberColour(com.larsons.game.casino.Wheel.colour(pocket)), alpha));
            }
        }
        if (bowl != null) {
            ui.image(bowl, cx - br, cy - br, 2 * br, 2 * br, tint);
        } else {
            for (int i = 0; i < 3; i++) {
                float rr = r * (1.02f + 0.08f * i);
                TableArt.dotRing(ui, cx, cy, rr, 90, 1, r * 0.03f, Theme.rgb(90, 36, 18, alpha));
            }
        }
        if (ball != null) ball(ui, cx, cy, r, ball, alpha);
    }

    /** The ball: ivory, lit from above, its shadow under it further off as it hops. */
    static void ball(Ui ui, float cx, float cy, float r, Spin.Ball b, float alpha) {
        float out = (float) b.out() * r;
        float bx = cx + (float) Math.cos(b.angle()) * out, by = cy + (float) Math.sin(b.angle()) * out;
        float lift = (float) (b.hop() / Spin.RADIUS) * r;
        float br = (float) (Spin.BALL / Spin.RADIUS) * r * 1.35f * (1 + lift / (r * 0.1f) * 0.15f);
        TableArt.dot(ui, bx + br * 0.35f + lift * 0.4f, by + br * 0.45f + lift * 0.8f, br * 1.05f,
                Theme.withAlpha(Theme.SOOT, 0.45f * alpha));
        by -= lift;
        TableArt.dot(ui, bx, by, br, Theme.rgb(236, 230, 214, alpha));
        TableArt.dot(ui, bx - br * 0.08f, by - br * 0.1f, br * 0.82f, Theme.rgb(250, 248, 242, alpha));
        TableArt.dot(ui, bx - br * 0.32f, by - br * 0.36f, br * 0.3f, Theme.rgb(255, 255, 255, 0.9f * alpha));
    }

    // ------------------------------------------------------------------ chips

    /**
     * One of stool {@code stool}'s chips seen from above at a slant, {@code r} across: its edge in its colour with
     * the inlays as stripes, its top from the chips' picture.
     */
    static void chip(Ui ui, Path assets, int stool, float cx, float cy, float r, float alpha) {
        float[] body = colour(stool);
        float[] inlay = stool == 6 ? INLAY_DARK : INLAY;
        float ry = r * 0.55f, edge = Math.max(2, r * 0.3f);
        TableArt.ellipse(ui, cx, cy + edge, r, ry, Theme.withAlpha(TableArt.mix(body, Theme.SOOT, 0.45f), alpha));
        ui.rect(cx - r, cy, 2 * r, edge, Theme.withAlpha(TableArt.mix(body, Theme.SOOT, 0.25f), alpha));
        for (int k = -1; k <= 1; k += 2) {
            float sx = cx + k * r * 0.5f;
            ui.rect(sx - r * 0.1f, cy + 1, r * 0.2f, edge - 1, Theme.withAlpha(inlay, 0.95f * alpha));
        }
        Texture t = chips(assets);
        if (t != null) {
            int cell = Math.floorMod(stool, COLOURS.length);
            float u0 = cell / 8f + 0.5f / t.width(), u1 = (cell + 1) / 8f - 0.5f / t.width();
            ui.image(t, cx - r, cy - ry, 2 * r, 2 * ry, u0, 0.004f, u1, 0.496f, new float[]{alpha, alpha, alpha, alpha});
        } else {
            TableArt.ellipse(ui, cx, cy, r, ry, Theme.withAlpha(body, alpha));
            TableArt.ellipse(ui, cx, cy, r * 0.6f, ry * 0.6f, Theme.withAlpha(inlay, 0.85f * alpha));
            TableArt.ellipse(ui, cx, cy, r * 0.5f, ry * 0.5f, Theme.withAlpha(body, alpha));
        }
    }

    /** How many chips high a bet of {@code amount} stands, its table's least bet {@code least} (1 to 9). */
    static int chipsFor(long amount, long least) {
        double x = amount / (double) Math.max(1, least);
        if (x <= 1) return 1;
        return (int) Math.max(1, Math.min(9, Math.round(Math.log(x) / Math.log(2) * 1.4) + 1));
    }

    /**
     * A bet on the layout: {@code chips} of stool {@code stool}'s chips stacked with their feet at
     * {@code (cx, baseY)}, {@code amount} on the top one; lit round in {@code glow} (null: not). Its top's middle.
     */
    static float stack(Ui ui, Path assets, int stool, long amount, int chips, float cx, float baseY, float r, Font f,
                       float alpha, float[] glow) {
        float step = Math.max(2, r * 0.32f);
        float topY = baseY - r * 0.55f - (chips - 1) * step;
        if (glow != null) {
            TableArt.shadow(ui, cx - r, topY - r * 0.6f, 2 * r, baseY - topY + r * 0.6f, r * 0.9f,
                    Theme.withAlpha(glow, glow[3] * alpha));
        }
        TableArt.ellipse(ui, cx + r * 0.1f, baseY + r * 0.05f, r * 1.05f, r * 0.5f, Theme.withAlpha(Theme.SOOT, 0.35f * alpha));
        for (int i = 0; i < chips; i++) chip(ui, assets, stool, cx, baseY - r * 0.55f - i * step, r, alpha);
        if (f != null) {
            String n = amount >= 10_000 ? String.format(Locale.ROOT, "%.0fk", amount / 1000.0) : String.valueOf(amount);
            float tw = f.width(n);
            float ty = topY - f.lineHeight() / 2f;
            ui.text(f, n, cx - tw / 2 + 1, ty + 1, Theme.withAlpha(Theme.SOOT, 0.9f * alpha));
            ui.text(f, n, cx - tw / 2, ty, stool == 6 || stool == 4 ? Theme.withAlpha(Theme.SOOT, alpha)
                    : Theme.withAlpha(Theme.TITLE, alpha));
        }
        return topY;
    }
}
