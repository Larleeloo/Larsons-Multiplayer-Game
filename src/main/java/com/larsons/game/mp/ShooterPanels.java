package com.larsons.game.mp;

import com.larsons.game.input.Input;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Over;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Stash;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.larsons.game.mp.ShooterHud.CHOSEN;
import static com.larsons.game.mp.ShooterHud.FAINT;
import static com.larsons.game.mp.ShooterHud.GOLD;
import static com.larsons.game.mp.ShooterHud.GREEN;
import static com.larsons.game.mp.ShooterHud.PALE;
import static com.larsons.game.mp.ShooterHud.RED;
import static com.larsons.game.mp.ShooterHud.WHITE;
import static com.larsons.game.mp.ShooterHud.count;

/**
 * What covers the looter-shooter's picture for a while: what one carries next to what waits at home, at the shrine and at the
 * chest; how everyone stands; and how a run ended. For a mouse and for a controller, like the arcade's other menus.
 */
final class ShooterPanels {

    private static final float[] SHEET = Theme.rgb(20, 14, 21, 0.95f), ROW = Theme.withAlpha(PALE, 0.07f);

    private final Ui ui;
    private final ShooterHud hud;

    ShooterPanels(Ui ui, ShooterHud hud) {
        this.ui = ui;
        this.hud = hud;
    }

    private void sheet(float x, float y, float w, float h) {
        ui.rounded(x - 1.5f, y - 1.5f, w + 3, h + 3, 13, Theme.withAlpha(PALE, 0.28f));
        ui.rounded(x, y, w, h, 12, SHEET);
    }

    // ------------------------------------------------------------------------------------------------ the shrine and the chest

    /** What the player asked for: one of {@link Run}'s requests and which, or that it is enough; null: nothing yet. */
    record Asked(int what, int which) {}

    static final Asked ENOUGH = new Asked(-1, 0);
    /** How wide the buttons beside things are. */
    private static final float BUTTON = 112;

    /**
     * What one carries beside what waits at home. {@code chest}: in the gatehouse, where one can take things along too; else at a
     * shrine, where one can only send them.
     */
    Asked trade(Play play, Stash home, boolean chest) {
        Body b = play.now();
        Pack.Stat me = play.stat(play.number);
        ui.scrim();
        float w = 760, h = 424, x = (ui.width() - w) / 2, y = (ui.height() - h) / 2, half = (w - 60) / 2, lx = x + 20, rx = x + 40 + half;
        sheet(x, y, w, h);
        Asked asked = null;
        ui.text(ui.large, chest ? "Your chest" : "The shrine", x + 20, y + 14, chest ? GOLD : ShooterHud.BLESSED);
        String how = chest ? "Take along what you want for the next run. What you take is at stake again."
                : "What you send home is safe. When a run ends, the rest is lost, but for half of your coins.";
        ui.text(ui.small, how, x + 20, y + 46, PALE);
        Gun look = null, than = null;
        boolean right = false;

        // on one: three guns, ammo, coins
        float ty = y + 78, rh = 54;
        ui.text(ui.label, "On you", lx, ty, FAINT);
        ty += 24;
        for (int i = 0; i < Hands.GUNS; i++) {
            Gun g = b.guns[i];
            ui.rounded(lx, ty, half, rh - 6, 6, ROW);
            if (g == null) {
                ui.text(ui.small, "Nothing", lx + 66, ty + 15, FAINT);
            } else {
                boolean basic = g.equals(Gun.BASIC);
                gun(g, lx, ty, i == b.gun);
                if (basic) {
                    String say = "everyone has it";
                    ui.text(ui.tiny, say, lx + half - 14 - ui.tiny.width(say), ty + 9, FAINT);
                } else if (ui.button("Send home", lx + half - BUTTON - 8, ty + 9, BUTTON, 30, false, home.guns.size() < Stash.GUNS)) {
                    asked = new Asked(Run.SEND_GUN, i);
                }
                if (ui.hover(lx, ty, half - BUTTON - 12, rh - 6)) look = g;
            }
            ty += rh;
        }
        if (amount(lx, ty, half, b.ammo + " ammo", PALE, "Send " + Run.AMMO_STEP, b.ammo > 0 && home.ammo < Hands.POUCH)) asked = new Asked(Run.SEND_AMMO, 0);
        ty += 44;
        if (amount(lx, ty, half, count(me.coins) + (me.coins == 1 ? " coin" : " coins"), GOLD, "Send all", me.coins > 0)) asked = new Asked(Run.SEND_COINS, 0);

        // at home: ten guns, ammo, coins
        float hy = y + 78;
        ui.text(ui.label, "At home", rx, hy, FAINT);
        boolean full = home.guns.size() >= Stash.GUNS;
        String many = home.guns.size() + " of " + Stash.GUNS + " guns" + (full ? ": no room for more" : "");
        ui.text(ui.tiny, many, rx + half - ui.tiny.width(many), hy + 3, full ? RED : FAINT);
        hy += 24;
        float cw = (half - 8) / 2, ch = 26.4f;
        for (int i = 0; i < Stash.GUNS; i++) {
            float cx = rx + (i % 2) * (cw + 8), cy = hy + (i / 2) * (ch + 6);
            Gun g = i < home.guns.size() ? home.guns.get(i) : null;
            boolean hot = g != null && ui.hover(cx, cy, cw, ch);
            ui.rounded(cx, cy, cw, ch, 5, hot ? Theme.withAlpha(PALE, 0.18f) : ROW);
            if (g == null) continue;
            float[] c = ShooterHud.colour(g.rgb());
            ui.rounded(cx, cy, 4, ch, 2, c);
            ShooterHud.icon(ui, g.kind, cx + 9, cy + 2, 46, c);
            ui.text(ui.small, Ui.fit(ui.small, g.name(), cw - 66), cx + 60, cy + 4, WHITE);
            if (hot) {
                look = g;
                than = ShooterHud.rival(b, g);
                right = true;
            }
            if (chest) {
                ui.target(cx, cy, cw, ch, Ui.Kind.BUTTON);
                if (ui.clicked(cx, cy, cw, ch)) asked = new Asked(Run.TAKE_GUN, i);
            }
        }
        if (amount(rx, ty - 44, half, home.ammo + " ammo", PALE, chest ? "Take " + Run.AMMO_STEP : null, home.ammo > 0 && b.ammo < Hands.POUCH)) asked = new Asked(Run.TAKE_AMMO, 0);
        amount(rx, ty, half, count(home.coins) + (home.coins == 1 ? " coin" : " coins"), GOLD, null, false);

        float fy = y + h - 58;
        if (!chest && ui.button("Send everything but the gun in my hand", lx, fy, half, 40)) asked = new Asked(Run.SEND_ALL, 0);
        if (chest) ui.paragraph(ui.small, "Coins are for the shop, which comes in a later version. They stay with your account on this host.", lx, fy + 2, half, FAINT);
        if (ui.button(chest ? "Done" : "Enough", rx + half - 150, fy, 150, 40, true, true)) asked = ENOUGH;
        if (look != null) hud.card(look, than, right ? Math.min(ui.width() - ShooterHud.CARD_WIDE - 4, x + w + 8) : Math.max(4, x - ShooterHud.CARD_WIDE - 8), y + 80);
        return asked;
    }

    /** A gun in its row: what it looks like, its name, what it is worth. */
    private void gun(Gun g, float x, float y, boolean held) {
        float[] c = ShooterHud.colour(g.rgb());
        ui.rounded(x, y, 4, 48, 2, c);
        ShooterHud.icon(ui, g.kind, x + 10, y + 11, 50, c);
        ui.text(ui.small, g.name(), x + 68, y + 6, held ? CHOSEN : WHITE);
        ui.text(ui.tiny, String.format(Locale.US, "%.0f damage a second", g.worth()) + (held ? ", in your hand" : ""), x + 68, y + 26, FAINT);
    }

    /** So much of something, and a button for it ({@code button} null: none); whether it was pressed. */
    private boolean amount(float x, float y, float w, String text, float[] c, String button, boolean may) {
        ui.rounded(x, y, w, 38, 6, ROW);
        ui.text(ui.body, text, x + 14, y + 8, c);
        return button != null && ui.button(button, x + w - BUTTON - 8, y + 4, BUTTON, 30, false, may);
    }

    // ------------------------------------------------------------------------------------------------ how everyone stands

    /** Everyone's name, health, guns, coins and score, the best first. */
    void scores(Play play, Session s) {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < Arena.SEATS; i++) if (play.stat(i).there) all.add(i);
        all.sort((a, b) -> play.stat(b).score - play.stat(a).score);
        float w = 620, rh = 34, h = 96 + all.size() * rh, x = (ui.width() - w) / 2, y = Math.max(20, (ui.height() - h) / 2 - 30);
        sheet(x, y, w, h);
        boolean gate = play.place.number() == 0;
        ui.text(ui.large, gate ? "In the gatehouse" : "Room " + play.place.number(), x + 20, y + 14, WHITE);
        if (!gate) ui.text(ui.small, ShooterHud.room(play.place.site()), x + 30 + ui.large.width("Room " + play.place.number()), y + 21, FAINT);
        float ty = y + 52;
        String[] head = {"Health", "In hand", "Coins", "Score"};
        float[] at = {x + 250, x + 366, x + 490, x + w - 24};
        for (int i = 0; i < 4; i++) ui.text(ui.tiny, head[i], i < 2 ? at[i] : at[i] - ui.tiny.width(head[i]), ty, FAINT);
        ty += 22;
        for (int i : all) {
            Pack.Stat t = play.stat(i);
            Session.Person who = s.inPlace(i);
            boolean me = i == play.number, isDown = t.state == Arena.DOWN, out = t.state == Arena.OUT || t.state == Arena.AWAY;
            ui.rounded(x + 12, ty, w - 24, rh - 5, 6, me ? Theme.withAlpha(CHOSEN, 0.16f) : ROW);
            ui.text(ui.body, Ui.fit(ui.body, who == null ? "Player " + (i + 1) : who.name, 210), x + 24, ty + 4, isDown ? RED : out ? FAINT : WHITE);
            if (isDown || out) {
                ui.text(ui.small, isDown ? "down, " + (int) Math.ceil(t.left) + " s" : t.state == Arena.AWAY ? "on the way" : "out", at[0], ty + 6, isDown ? RED : FAINT);
            } else {
                ui.rounded(at[0], ty + 11, 90, 7, 3.5f, Theme.withAlpha(PALE, 0.2f));
                ui.rounded(at[0], ty + 11, Math.max(7, 90 * t.health / 100f), 7, 3.5f, t.health > 60 ? GREEN : t.health > 30 ? GOLD : RED);
            }
            ShooterHud.icon(ui, t.gun, at[1] - 4, ty + 3, 46, ShooterHud.colour(t.rgb));
            String coins = count(t.coins), score = count(t.score);
            ui.text(ui.body, coins, at[2] - ui.body.width(coins), ty + 4, GOLD);
            ui.text(ui.body, score, at[3] - ui.body.width(score), ty + 4, WHITE);
            ty += rh;
        }
    }

    // ------------------------------------------------------------------------------------------------ the end of a run

    /** How the last run ended. Whether it has been read. */
    boolean over(Over o, int number, Stash home, Input in) {
        float rh = 34, w = 760, h = 172 + o.rows().size() * rh, x = (ui.width() - w) / 2, y = Math.max(16, (ui.height() - h) / 2 - 20);
        sheet(x, y, w, h);
        String title = o.rooms() == 0 ? "The run is over" : "You cleared " + o.rooms() + (o.rooms() == 1 ? " room" : " rooms");
        ui.text(ui.large, title, x + 22, y + 16, WHITE);
        String time = "in " + o.seconds() / 60 + ":" + String.format(Locale.ROOT, "%02d", o.seconds() % 60) + (o.challenge() ? ", as a challenge" : "");
        ui.text(ui.body, time, x + 34 + ui.large.width(title), y + 20, FAINT);
        String far = home.room > 0 ? "Your farthest: room " + home.room + "  \u00b7  your best score: " + count(home.score) : "";
        ui.text(ui.small, far, x + w - 22 - ui.small.width(far), y + 23, PALE);
        String[] head = {"Beaten", "By the head", "Helped up", "Was down", "Coins home", "Score"};
        float[] at = {x + 300, x + 392, x + 476, x + 556, x + 646, x + w - 26};
        float ty = y + 56;
        for (int i = 0; i < head.length; i++) ui.text(ui.tiny, head[i], at[i] - ui.tiny.width(head[i]), ty, FAINT);
        ty += 22;
        for (Over.Row r : o.rows()) {
            boolean me = r.place() == number;
            ui.rounded(x + 12, ty, w - 24, rh - 5, 6, me ? Theme.withAlpha(CHOSEN, 0.16f) : ROW);
            ui.text(ui.body, Ui.fit(ui.body, r.name(), 190), x + 26, ty + 4, WHITE);
            String[] v = {count(r.kills()), count(r.heads()), String.valueOf(r.helped()), String.valueOf(r.downs()), "+" + count(r.coins()), count(r.score())};
            for (int i = 0; i < v.length; i++) ui.text(ui.body, v[i], at[i] - ui.body.width(v[i]), ty + 4, i == 4 ? GOLD : i == 5 ? WHITE : PALE);
            if (r.best()) ui.text(ui.tiny, "best yet", x + 26 + ui.body.width(Ui.fit(ui.body, r.name(), 190)) + 9, ty + 8, GREEN);
            ty += rh;
        }
        ui.text(ui.small, "Half of the coins you had on you are home now, with all that you sent there. Go again whenever you like.", x + 22, ty + 12, FAINT);
        return ui.button("Go on", x + (w - 180) / 2, ty + 38, 180, 40, true, true);
    }
}
