package com.larsons.game.mp;

import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Gun;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.larsons.game.mp.ShooterHud.FAINT;
import static com.larsons.game.mp.ShooterHud.GREEN;
import static com.larsons.game.mp.ShooterHud.PALE;
import static com.larsons.game.mp.ShooterHud.RED;
import static com.larsons.game.mp.ShooterHud.WHITE;

/**
 * All there is to say of a gun, on a card: its colour, which says what it is like - red how hard and how fast it hits, green how
 * straight it shoots and how little it kicks, blue how handy it is and how much goes into it - and each of those, line by line,
 * with an arrow for what is better or worse than in another gun.
 */
final class ShooterCard {

    private ShooterCard() {}

    /** How wide a card is, how high without anything written under its lines, and how much each line of that adds ({@link #draw}). */
    static final float WIDE = 232, HIGH = 232, MORE = 27;
    private static final float ROW = 21;
    /** Red, green and blue as they are written here: which of a gun's three a line belongs to. */
    private static final float[][] CHANNEL = {Theme.rgb(255, 96, 84, 1f), Theme.rgb(110, 230, 110, 1f), Theme.rgb(98, 156, 255, 1f)};
    private static final float[] SHEET = Theme.rgb(18, 12, 18, 0.93f);

    /** One line of a gun: what it is, as it is written, and how it compares, + better. */
    private record Line(int channel, String name, String value, double better) {}

    private static List<Line> lines(Gun g, Gun than) {
        List<Line> l = new ArrayList<>();
        String each = String.format(Locale.US, g.damage < 20 ? "%.1f" : "%.0f", g.damage) + (g.kind.pellets > 1 ? " \u00d7 " + g.kind.pellets : "");
        l.add(new Line(0, "Damage", each, g.damage * g.kind.pellets - than.damage * than.kind.pellets));
        l.add(new Line(0, "Shots a second", String.format(Locale.US, g.rate < 2 ? "%.2f" : "%.1f", g.rate), g.rate - than.rate));
        l.add(new Line(1, "Spread", String.format(Locale.US, g.spread < 0.2 ? "%.2f\u00b0" : "%.1f\u00b0", g.spread), than.spread - g.spread));
        l.add(new Line(1, "Kick", String.format(Locale.US, "%.1f\u00b0", g.kick), than.kick - g.kick));
        l.add(new Line(2, "Handling", String.format(Locale.US, "%.2f s", g.raise()), than.raise() - g.raise()));
        l.add(new Line(2, "Reload", String.format(Locale.US, "%.1f s", g.reload), than.reload - g.reload));
        l.add(new Line(2, "Magazine", String.valueOf(g.magazine), g.magazine - than.magazine));
        return l;
    }

    /** The one of a player's guns another is to be compared with: the best of its kind in their hands, else the one that is up. */
    static Gun rival(Body b, Gun g) {
        Gun best = null;
        for (Gun o : b.guns) if (o != null && o.kind == g.kind && (best == null || o.worth() > best.worth())) best = o;
        return best == null ? b.held() : best;
    }

    /** A gun's colour as it is written: {@code #76EC54}. */
    static String hex(Gun g) {
        return String.format(Locale.ROOT, "#%06X", g.rgb());
    }

    /**
     * The card of {@code g}, compared with {@code than} (null: with nothing). {@code more}: so many lines are to be written under
     * it by whoever draws it, from {@link #HIGH} on, {@link #MORE} apart.
     */
    static void draw(Ui ui, Gun g, Gun than, float x, float y, int more) {
        float[] c = ShooterHud.colour(g.rgb());
        float w = WIDE, h = HIGH + more * MORE;
        ui.rounded(x, y, w, h, 9, c);
        ui.rounded(x + 1.6f, y + 1.6f, w - 3.2f, h - 3.2f, 8, SHEET);
        ui.rounded(x + 12, y + 12, 32, 32, 5, c);
        com.larsons.game.gfx.Font f = ui.body.width(g.name()) <= w - 66 ? ui.body : ui.small;
        ui.text(f, Ui.fit(f, g.name(), w - 62), x + 54, y + 9 + (ui.body.lineHeight() - f.lineHeight()) / 2, WHITE);
        ui.text(ui.tiny, hex(g), x + 54, y + 30, FAINT);
        float ly = y + 54;
        ui.text(ui.small, "Damage a second", x + 12, ly, PALE);
        value(ui, String.format(Locale.US, "%.0f", g.worth()), than == null ? 0 : g.worth() - than.worth(), 0.5, x + w - 12, ly);
        ly += 23;
        ui.rect(x + 12, ly - 2, w - 24, 1, Theme.withAlpha(PALE, 0.18f));
        for (Line l : lines(g, than == null ? g : than)) {
            ui.rounded(x + 12, ly + 3, 4, 13, 1.5f, CHANNEL[l.channel]);
            ui.text(ui.small, l.name, x + 23, ly, PALE);
            value(ui, l.value, than == null ? 0 : l.better, 0.004, x + w - 12, ly);
            ly += ROW;
        }
    }

    /** {@code least}: a difference smaller than that is none. */
    private static void value(Ui ui, String v, double better, double least, float right, float y) {
        ui.text(ui.small, v, right - 16 - ui.small.width(v), y, WHITE);
        if (Math.abs(better) < least) return;
        arrow(ui, right - 5, y + 9, better > 0);
    }

    /** An arrow head up for what is better, down for what is worse, its middle at (cx, cy). */
    static void arrow(Ui ui, float cx, float cy, boolean up) {
        ui.triangle(cx - 5.2f, cy + (up ? 4 : -4), cx + 5.2f, cy + (up ? 4 : -4), cx, cy + (up ? -4.6f : 4.6f), up ? GREEN : RED);
    }
}
