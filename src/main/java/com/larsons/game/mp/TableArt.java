package com.larsons.game.mp;

import com.larsons.game.casino.Cards;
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
import java.util.Map;

/**
 * How the poker table is drawn over the casino ({@link HoldemPanel}): soft
 * shapes rather than boxes - rounded trays and pills with a shadow under them,
 * cards with rounded corners that tilt, flip and cast a shadow, casino chips
 * in little stacks, a clock of dots running down.
 *
 * <p>The cards come from {@code assets/casino/poker_cards_large.png} (3D-Modeling's
 * {@code casino_art.py}: 256 x 360 a card, clear round each one's corners), or
 * the smaller {@code poker_cards.png} the felt's own cards are made from when
 * the large one is missing. The chips are the felt's chips' colours.
 */
final class TableArt {

    private TableArt() {}

    /** The deck's picture: 13 ranks across, the four suits down, then the back (and the dealer's button). */
    static final int DECK_COLS = 13, DECK_ROWS = 5;
    /** A card's height for its width. */
    static final float CARD_ASPECT = 180f / 128f;
    /** The chips' colours by kind (casino_art's CHIPS: 1, 5, 25, 100, 500, 1K): the body, then the spots. */
    private static final float[][] CHIP_BODY = {Theme.rgb(240, 238, 232, 1), Theme.rgb(200, 24, 32, 1),
            Theme.rgb(24, 130, 60, 1), Theme.rgb(30, 30, 34, 1), Theme.rgb(110, 40, 160, 1),
            Theme.rgb(230, 180, 40, 1)};
    private static final float[][] CHIP_SPOT = {Theme.rgb(30, 60, 160, 1), Theme.rgb(250, 248, 240, 1),
            Theme.rgb(250, 248, 240, 1), Theme.rgb(250, 248, 240, 1), Theme.rgb(250, 248, 240, 1),
            Theme.rgb(110, 16, 30, 1)};
    /** Casino gold, and the cards' ivory: what the table's own things are drawn in. */
    static final float[] GOLD = Theme.rgb(255, 214, 102, 1), IVORY = Theme.rgb(250, 246, 236, 1);

    private static Texture deck, soft, disc;
    private static boolean deckTried, deckLarge;
    /** Larger lettering than the Ui's own, made once for each size and boldness asked for. */
    private static final Map<Integer, Font> fonts = new HashMap<>();
    private static float fontScale;

    // ------------------------------------------------------------------ lettering

    /** A font {@code size} logical pixels high ({@code bold} or not), for the big numbers: made once. */
    static Font font(Ui ui, int size, boolean bold) {
        if (fontScale != ui.scale()) {
            for (Font f : fonts.values()) f.close();
            fonts.clear();
            fontScale = ui.scale();
        }
        return fonts.computeIfAbsent(size * 2 + (bold ? 1 : 0),
                k -> new Font(java.awt.Font.SANS_SERIF, size, bold, ui.scale()));
    }

    /** {@code s} with a soft dark shadow under it, so it reads over the room. */
    static void shadowed(Ui ui, Font f, String s, float x, float y, float[] c) {
        float a = c[3];
        ui.text(f, s, x + 1, y + 2, Theme.withAlpha(Theme.SOOT, 0.55f * a));
        ui.text(f, s, x, y + 1, Theme.withAlpha(Theme.SOOT, 0.35f * a));
        ui.text(f, s, x, y, c);
    }

    /** {@link #shadowed} centred on {@code cx}. */
    static void centred(Ui ui, Font f, String s, float cx, float y, float[] c) {
        shadowed(ui, f, s, cx - f.width(s) / 2, y, c);
    }

    // ------------------------------------------------------------------ soft shapes

    /** A soft blot: opaque in the middle of a 64 x 64 square, fading to nothing at its edges (9-sliced). */
    private static Texture soft() {
        if (soft == null) {
            int n = 64;
            int[] argb = new int[n * n];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    // distance in from the nearest edge, as a fraction of the half: 0 at the edge, 1 a third in
                    double dx = Math.min(x + 0.5, n - x - 0.5) / (n / 3.0), dy = Math.min(y + 0.5, n - y - 0.5) / (n / 3.0);
                    double d = Math.min(1, Math.min(dx, dy));
                    // (round at the corners)
                    if (dx < 1 && dy < 1) d = Math.max(0, 1 - Math.hypot(1 - dx, 1 - dy));
                    double a = d * d * (3 - 2 * d);
                    argb[y * n + x] = ((int) Math.round(a * 255) << 24) | 0xFFFFFF;
                }
            }
            soft = Texture.upload(PixelData.of(argb, n, n), false);
        }
        return soft;
    }

    /** A round disc, smooth at its edge (128 across: big enough for a chip close up). */
    private static Texture disc() {
        if (disc == null) {
            int n = 128;
            int[] argb = new int[n * n];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
                    double a = Math.max(0, Math.min(1, (1 - Math.hypot(dx, dy)) * n / 2));
                    argb[y * n + x] = ((int) Math.round(a * 255) << 24) | 0xFFFFFF;
                }
            }
            disc = Texture.upload(PixelData.of(argb, n, n), false);
        }
        return disc;
    }

    /**
     * A soft shadow (or glow, in a light colour) round the box {@code (x, y, w, h)}, reaching {@code spread}
     * beyond it, {@code c}'s alpha at its darkest.
     */
    static void shadow(Ui ui, float x, float y, float w, float h, float spread, float[] c) {
        soft(ui, x, y, w, h, spread, c, true);
    }

    /** A soft glow round the edge of the box {@code (x, y, w, h)} alone, its middle left clear. */
    static void halo(Ui ui, float x, float y, float w, float h, float spread, float[] c) {
        soft(ui, x, y, w, h, spread, c, false);
    }

    private static void soft(Ui ui, float x, float y, float w, float h, float spread, float[] c, boolean middle) {
        Texture t = soft();
        float s = Math.max(1, spread);
        float x0 = x - s, y0 = y - s, x1 = x + w + s, y1 = y + h + s;
        // the corners take a third of the texture each way, the edges and the middle stretch
        float[] xs = {x0, x0 + 2 * s, x1 - 2 * s, x1}, ys = {y0, y0 + 2 * s, y1 - 2 * s, y1};
        if (xs[1] > xs[2]) xs[1] = xs[2] = (x0 + x1) / 2;
        if (ys[1] > ys[2]) ys[1] = ys[2] = (y0 + y1) / 2;
        float[] us = {0, 1 / 3f, 2 / 3f, 1};
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (xs[i + 1] - xs[i] <= 0 || ys[j + 1] - ys[j] <= 0 || (!middle && i == 1 && j == 1)) continue;
                ui.image(t, xs[i], ys[j], xs[i + 1] - xs[i], ys[j + 1] - ys[j], us[i], us[j], us[i + 1], us[j + 1], c);
            }
        }
    }

    /** A rectangle with rounded corners, {@code r} in radius. */
    static void round(Ui ui, float x, float y, float w, float h, float r, float[] c) {
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        if (r < 1) {
            ui.rect(x, y, w, h, c);
            return;
        }
        Texture d = disc();
        // the corners: quarters of the disc; the cross between them
        ui.image(d, x, y, r, r, 0, 0, 0.5f, 0.5f, c);
        ui.image(d, x + w - r, y, r, r, 0.5f, 0, 1, 0.5f, c);
        ui.image(d, x, y + h - r, r, r, 0, 0.5f, 0.5f, 1, c);
        ui.image(d, x + w - r, y + h - r, r, r, 0.5f, 0.5f, 1, 1, c);
        ui.rect(x + r, y, w - 2 * r, h, c);
        ui.rect(x, y + r, r, h - 2 * r, c);
        ui.rect(x + w - r, y + r, r, h - 2 * r, c);
    }

    /** A rounded rectangle's edge, {@code t} thick, round a fill of {@code fill} (null: none drawn). */
    static void roundEdged(Ui ui, float x, float y, float w, float h, float r, float t, float[] edge, float[] fill) {
        round(ui, x, y, w, h, r, edge);
        if (fill != null) round(ui, x + t, y + t, w - 2 * t, h - 2 * t, Math.max(0, r - t), fill);
    }

    /** A pill: a rounded rectangle whose ends are half circles. */
    static void pill(Ui ui, float x, float y, float w, float h, float[] c) {
        round(ui, x, y, w, h, h / 2, c);
    }

    /** A disc {@code r} in radius. */
    static void dot(Ui ui, float cx, float cy, float r, float[] c) {
        ui.image(disc(), cx - r, cy - r, 2 * r, 2 * r, c);
    }

    /** An ellipse {@code rx} across and {@code ry} down from its middle. */
    static void ellipse(Ui ui, float cx, float cy, float rx, float ry, float[] c) {
        ui.image(disc(), cx - rx, cy - ry, 2 * rx, 2 * ry, c);
    }

    /**
     * A clock of {@code dots} dots in a ring {@code r} round {@code (cx, cy)}: {@code left} of them (0..1) lit
     * in {@code on}, going round from the top, the rest dim.
     */
    static void dotRing(Ui ui, float cx, float cy, float r, int dots, double left, float dotR, float[] on) {
        double f = Math.max(0, Math.min(1, left));
        for (int i = 0; i < dots; i++) {
            double a = 2 * Math.PI * i / dots;
            float x = cx + (float) (Math.sin(a) * r), y = cy - (float) (Math.cos(a) * r);
            boolean lit = i < Math.ceil(f * dots - 1e-6);
            dot(ui, x, y, dotR, lit ? on : Theme.withAlpha(Theme.SOOT, 0.55f));
        }
    }

    /**
     * A button as the table has them: a soft pill in {@code c} (its edge, and its fill when the pointer is on
     * it), its label in {@code font}. {@code lit}: drawn as if chosen (a toggle that is on). True the frame
     * it is clicked.
     */
    static boolean button(Ui ui, String label, Font font, float x, float y, float w, float h, float[] c,
                          boolean enabled, boolean lit) {
        boolean hot = enabled && ui.hover(x, y, w, h);
        float a = enabled ? 1 : 0.45f;
        shadow(ui, x, y + 2, w, h, 6, Theme.withAlpha(Theme.SOOT, 0.45f * a));
        float r = Math.min(h / 2, 14);
        float[] fill = lit ? Theme.withAlpha(c, hot ? 0.62f : 0.5f)
                : hot ? Theme.withAlpha(mix(Theme.PANEL, c, 0.35f), 0.97f) : Theme.withAlpha(Theme.PANEL, 0.9f);
        roundEdged(ui, x, y, w, h, r, hot || lit ? 2 : 1.5f, Theme.withAlpha(c, (hot || lit ? 1f : 0.8f) * a), fill);
        // (lit along its top, as glass is)
        round(ui, x + 3, y + 3, w - 6, Math.max(2, h * 0.42f), Math.max(0, r - 3),
                Theme.withAlpha(Theme.TITLE, hot ? 0.10f : 0.05f));
        float[] text = !enabled ? Theme.ITEM_DISABLED : lit ? Theme.TITLE : hot ? Theme.TITLE : c;
        Font f = font;
        if (f.width(label) > w - 14) f = ui.body;
        if (f.width(label) > w - 12) f = ui.small;
        String shown = Ui.fit(f, label, w - 10);
        ui.text(f, shown, x + (w - f.width(shown)) / 2, y + (h - f.lineHeight()) / 2, text);
        return enabled && ui.clicked(x, y, w, h);
    }

    /** {@code a} toward {@code b} by {@code k} (0..1), opaque. */
    static float[] mix(float[] a, float[] b, float k) {
        return new float[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k, 1};
    }

    // ------------------------------------------------------------------ cards

    /** The deck's picture, read the first time it is asked for; null when there is none (plain cards then). */
    static Texture deck(Path assets) {
        if (deckTried) return deck;
        deckTried = true;
        for (String name : new String[]{"poker_cards_large.png", "poker_cards.png"}) {
            Path p = assets.resolve("casino").resolve(name);
            try {
                if (!Files.isRegularFile(p)) continue;
                BufferedImage img = ImageIO.read(p.toFile());
                if (img == null) continue;
                deck = Texture.of(img, false);
                deckLarge = name.contains("large");
                return deck;
            } catch (Exception e) {
                System.err.println("[arcade] cannot read " + p + ": " + e);
            }
        }
        System.err.println("[arcade] no cards' picture in " + assets.resolve("casino") + ": plain cards instead");
        return null;
    }

    /**
     * A card {@code w} x {@code h} whose middle is {@code (cx, cy)}, turned {@code angle} radians (clockwise), with
     * its shadow: its face ({@code card}), or its back ({@link Cards#HIDDEN}). {@code shown} 0..1 turns it over
     * from its back (0) to its face (1), narrowing to an edge between; {@code alpha} fades it; {@code glow} (null:
     * none) lights it round its edge.
     */
    static void card(Ui ui, Path assets, int card, float cx, float cy, float w, float h, double angle, double shown,
                     float alpha, float[] glow) {
        double s = Math.max(0, Math.min(1, shown));
        // turning over: the back narrows to its edge, then the face widens from it
        float across = (float) Math.abs(Math.cos(Math.PI * s));
        boolean face = s >= 0.5 && Cards.real(card);
        float cw = Math.max(1, w * across);
        if (angle != 0) ui.turn(cx, cy, angle, 1);
        float x = cx - cw / 2, y = cy - h / 2;
        float lift = (float) Math.sin(Math.PI * s) * h * 0.06f;
        y -= lift;
        float r = w * 0.07f;
        // the shadow it casts, further off as it is lifted
        shadow(ui, x + 2, y + 4 + lift * 1.5f, cw - 4, h - 4, Math.max(6, w * 0.09f),
                Theme.withAlpha(Theme.SOOT, 0.5f * alpha));
        if (glow != null) shadow(ui, x - 2, y - 2, cw + 4, h + 4, Math.max(8, w * 0.12f), Theme.withAlpha(glow, glow[3] * alpha));
        Texture tex = deck(assets);
        if (tex != null) {
            int col = face ? Cards.rank(card) : 0, row = face ? Cards.suit(card) : 4;
            float pu = 1.5f / tex.width(), pv = 1.5f / tex.height();
            float u0 = col / (float) DECK_COLS + pu, u1 = (col + 1) / (float) DECK_COLS - pu;
            float v0 = row / (float) DECK_ROWS + pv, v1 = (row + 1) / (float) DECK_ROWS - pv;
            if (!deckLarge) {
                // (the small deck's cells are green round each card's corners: a pale card under it hides them)
                round(ui, x + 1, y + 1, cw - 2, h - 2, r, Theme.withAlpha(IVORY, alpha));
            }
            float k = face ? 1 : 0.92f;
            ui.image(tex, x, y, cw, h, u0, v0, u1, v1, new float[]{alpha * k, alpha * k, alpha * k, alpha});
        } else {
            plain(ui, face ? card : Cards.HIDDEN, x, y, cw, h, r, alpha);
        }
        if (angle != 0) ui.straight();
    }

    /** A card drawn without its picture: ivory with its corner, or red for its back. */
    private static void plain(Ui ui, int card, float x, float y, float w, float h, float r, float alpha) {
        if (!Cards.real(card)) {
            round(ui, x, y, w, h, r, Theme.withAlpha(IVORY, alpha));
            round(ui, x + 3, y + 3, w - 6, h - 6, Math.max(0, r - 3), Theme.rgb(150, 14, 30, alpha));
            return;
        }
        round(ui, x, y, w, h, r, Theme.withAlpha(IVORY, alpha));
        String c = Cards.corner(card) + "shdc".charAt(Cards.suit(card));
        ui.text(ui.body, c, x + 6, y + 4, Cards.red(card) ? new float[]{0.75f, 0.1f, 0.12f, alpha}
                : Theme.withAlpha(Theme.SOOT, alpha));
    }

    /** Where a card will lie: a faint outline on the felt. */
    static void slot(Ui ui, float x, float y, float w, float h, float alpha) {
        float r = w * 0.07f;
        roundEdged(ui, x, y, w, h, r, 1.5f, Theme.withAlpha(GOLD, 0.22f * alpha), Theme.withAlpha(Theme.SOOT, 0.28f * alpha));
    }

    // ------------------------------------------------------------------ chips

    /** One chip of kind {@code kind} (0: 1, ... 5: 1000) seen from above at a slant: {@code r} across, half as high. */
    static void chip(Ui ui, int kind, float cx, float cy, float r, float alpha) {
        float[] body = CHIP_BODY[kind], spot = CHIP_SPOT[kind];
        float ry = r * 0.55f, edge = Math.max(2, r * 0.3f);
        // its edge (the side seen), darker, with the spots as stripes
        ellipse(ui, cx, cy + edge, r, ry, Theme.withAlpha(mix(body, Theme.SOOT, 0.45f), alpha));
        ui.rect(cx - r, cy, 2 * r, edge, Theme.withAlpha(mix(body, Theme.SOOT, 0.3f), alpha));
        for (int k = -2; k <= 2; k++) {
            float sx = cx + k * r * 0.42f;
            ui.rect(sx - r * 0.07f, cy + 1, r * 0.14f, edge - 1, Theme.withAlpha(spot, 0.9f * alpha));
        }
        // its top: the body, the spots round its rim, a ring inside
        ellipse(ui, cx, cy, r, ry, Theme.withAlpha(body, alpha));
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4 + Math.PI / 8;
            ellipse(ui, cx + (float) Math.cos(a) * r * 0.82f, cy + (float) Math.sin(a) * ry * 0.82f, r * 0.13f,
                    ry * 0.15f, Theme.withAlpha(spot, alpha));
        }
        ellipse(ui, cx, cy, r * 0.6f, ry * 0.6f, Theme.withAlpha(spot, 0.85f * alpha));
        ellipse(ui, cx, cy, r * 0.5f, ry * 0.5f, Theme.withAlpha(body, alpha));
        ellipse(ui, cx - r * 0.12f, cy - ry * 0.2f, r * 0.3f, ry * 0.18f, Theme.withAlpha(Theme.TITLE, 0.16f * alpha));
    }

    /**
     * {@code amount} as chips, the fewest it takes ({@link TableProps#breakDown}): a stack of each kind side by
     * side, the biggest first, their feet on {@code baseY} and the first at {@code x}; at most {@code most}
     * chips high. The width they took.
     */
    static float stack(Ui ui, long amount, float x, float baseY, float r, int most, float alpha) {
        int[] counts = TableProps.breakDown(amount);
        float step = Math.max(2, r * 0.3f), gap = r * 2.25f;
        float px = x + r;
        int stacks = 0;
        for (int kind = counts.length - 1; kind >= 0; kind--) {
            if (counts[kind] == 0) continue;
            int n = Math.min(most, counts[kind]);
            for (int i = 0; i < n; i++) chip(ui, kind, px, baseY - r * 0.55f - step - i * step, r, alpha);
            px += gap;
            if (++stacks == 4) break;           // (four kinds at most: a stack of the rest says enough)
        }
        return stacks == 0 ? 0 : px - gap + r - x;
    }

    /** The width {@link #stack} takes for {@code amount}. */
    static float stackWidth(long amount, float r) {
        int[] counts = TableProps.breakDown(amount);
        int stacks = 0;
        for (int c : counts) if (c > 0) stacks++;
        stacks = Math.min(stacks, 4);
        return stacks == 0 ? 0 : (stacks - 1) * r * 2.25f + 2 * r;
    }
}
