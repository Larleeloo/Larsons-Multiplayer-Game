package com.larsons.game.mp;

import com.larsons.game.gfx.Font;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

/**
 * The arcade's lettering and the pieces its menus share: words lit like
 * neon tubes, a screen's heading, a note under a setting, the grid on the
 * floor of a retro sunset.
 */
final class Neon {

    private Neon() {}

    /** {@code s} in {@code c}, with the soft glow a neon tube throws round it. */
    static void text(Ui ui, Font f, String s, float x, float y, float[] c) {
        for (int i = 3; i >= 1; i--) {
            float a = 0.10f / i;
            float[] g = Theme.withAlpha(c, a * c[3]);
            ui.text(f, s, x - i, y, g);
            ui.text(f, s, x + i, y, g);
            ui.text(f, s, x, y - i, g);
            ui.text(f, s, x, y + i, g);
        }
        ui.text(f, s, x, y, c);
    }

    /** {@link #text} centred on {@code cx}. */
    static void centred(Ui ui, Font f, String s, float cx, float y, float[] c) {
        text(ui, f, s, cx - f.width(s) / 2, y, c);
    }

    /** The arcade's name, large, in pink and cyan. */
    static void logo(Ui ui, float x, float y, float alpha) {
        Font f = ui.title;
        text(ui, f, "LARSON'S", x, y, Theme.withAlpha(Theme.ACCENT, alpha));
        text(ui, f, "ARCADE", x + f.width("LARSON'S") + 18, y, Theme.withAlpha(Theme.BRASS_LIGHT, alpha));
    }

    /** A screen's heading and the line under it; the height they take. */
    static float heading(Ui ui, String title, String sub, float x, float y, float w) {
        text(ui, ui.large, title, x, y, Theme.TITLE);
        float h = ui.large.lineHeight() + 6;
        ui.rect(x, y + h, Math.min(w, ui.large.width(title) + 40), 2, Theme.ACCENT);
        h += 12;
        if (sub != null && !sub.isEmpty()) h += ui.paragraph(ui.small, sub, x, y + h, w, Theme.HINT) + 6;
        return h;
    }

    /** A note in small type; the height it took. */
    static float note(Ui ui, String s, float x, float y, float w) {
        return ui.paragraph(ui.small, s, x, y, w, Theme.ITEM_DISABLED);
    }

    /** {@code s} cut short to fit {@code w} in the small type. */
    static String fit(Ui ui, String s, float w) {
        return Ui.fit(ui.small, s, w);
    }

    /** A label at the left of a row of {@code h}. */
    static void label(Ui ui, String s, float x, float y, float h) {
        ui.text(ui.body, s, x, y + (h - ui.body.lineHeight()) / 2, Theme.ITEM);
    }

    /** The dark of the arcade at night, a sunset's glow along the foot and a grid running into it. */
    static void sunset(Ui ui, double time) {
        float w = ui.width(), h = ui.height();
        ui.rect(0, 0, w, h, Theme.BACKGROUND);
        float horizon = h * 0.62f;
        for (int i = 0; i < 24; i++) {
            float t = i / 23f;
            float[] c = {0.55f + 0.4f * t, 0.12f + 0.2f * t, 0.45f - 0.2f * t, 0.05f + 0.012f * i};
            ui.rect(0, horizon - (24 - i) * 9, w, 9, c);
        }
        ui.rect(0, horizon, w, h - horizon, Theme.withAlpha(Theme.SOOT, 0.96f));
        float[] line = Theme.withAlpha(Theme.ACCENT, 0.45f);
        // lines running into the distance, and across, coming nearer
        for (int i = -14; i <= 14; i++) {
            float x0 = w / 2 + i * 14, x1 = w / 2 + i * w / 10f;
            int steps = 40;
            for (int k = 0; k < steps; k++) {
                float a = k / (float) steps;
                ui.rect(x0 + (x1 - x0) * a, horizon + (h - horizon) * a, 1.2f, (h - horizon) / steps + 1, line);
            }
        }
        double shift = (time * 0.35) % 1.0;
        for (int k = 0; k < 12; k++) {
            double d = (k + shift) / 12.0;
            float y = horizon + (float) ((h - horizon) * d * d);
            ui.rect(0, y, w, 1.2f, Theme.withAlpha(Theme.ACCENT, (float) (0.15 + 0.4 * d)));
        }
        ui.rect(0, horizon - 1, w, 2, Theme.withAlpha(Theme.BRASS_LIGHT, 0.7f));
    }
}
