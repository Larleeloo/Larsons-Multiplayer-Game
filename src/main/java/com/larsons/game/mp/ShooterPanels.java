package com.larsons.game.mp;

import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Keys;
import com.larsons.game.shooter.Over;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Slot;
import com.larsons.game.shooter.Stash;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Reward;
import com.larsons.game.tokens.Rewards;
import com.larsons.game.tokens.Tokens;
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
 * What covers the looter-shooter's picture for a while: the bag, with everyone who is in it; what one carries next to what waits
 * at home, at the shrine and at the chest; the shop; the bookmaker's stand; and how a run ended. For a mouse and for a controller, like
 * the arcade's other menus: what can be pressed lights up under the pointer, and what is to be known of it is said beside it.
 */
final class ShooterPanels {

    private static final float[] ROW = Theme.withAlpha(PALE, 0.07f), LIT = Theme.withAlpha(PALE, 0.17f);

    private final Ui ui;
    private final ShooterIcons icons;
    private final ShooterPockets pockets;
    /** What of the bag is picked: one of the guns in hand, or from {@link #BAG} on a slot; -1: nothing. */
    private int picked = -1;
    private static final int BAG = 10;
    /** What the pointer is on in this frame, to be told about: a gun or a slot. */
    private Gun gun;
    private Slot slot;
    /** On which side of the sheet that gun's card goes, and where to if there is no room beside it. */
    private boolean right;
    private float inside;
    /** What is wagered as it stands on the bookmaker's sheet, where one types it, what the host was last told of it, and the round it is for. */
    private long wager, sent = -1;
    private final Field typed = Field.digits("0", 9);
    private int round = Integer.MIN_VALUE;

    ShooterPanels(Ui ui, ShooterIcons icons, ShooterPockets pockets) {
        this.ui = ui;
        this.icons = icons;
        this.pockets = pockets;
    }

    /** What the player asked for: one of {@link Run}'s requests and which, or that it is enough, or something of their pockets; null: nothing yet. */
    record Asked(int what, int which) {}

    static final Asked ENOUGH = new Asked(-1, 0);
    /** {@link Asked#which} is one of {@link Keys#ask}. */
    static final int POCKETS = -2;

    /** It is opened anew. */
    void open() {
        picked = -1;
        round = Integer.MIN_VALUE;
        sent = -1;
    }

    // ------------------------------------------------------------------------------------------------ what they are made of

    private void sheet(float x, float y, float w, float h) {
        ui.panel(x, y, w, h);
        gun = null;
        slot = null;
    }

    /** The pointer is on {@code g}: its card goes to the {@code right} or to the left of the sheet, or to {@code inside} where there is no room beside it. */
    private void on(Gun g, boolean right, float inside) {
        gun = g;
        this.right = right;
        this.inside = inside;
    }

    /** Something one can press, or ({@code may} false) only look at; whether it was pressed. */
    private boolean tile(float x, float y, float w, float h, boolean may, boolean on) {
        boolean hot = ui.hover(x, y, w, h);
        ui.rounded(x, y, w, h, 6, hot ? LIT : ROW);
        if (on) ui.roundedOutline(x, y, w, h, 6, 1.6f, WHITE);
        else if (hot && may) ui.roundedOutline(x, y, w, h, 6, 1.2f, Theme.withAlpha(PALE, 0.55f));
        ui.target(x, y, w, h, Ui.Kind.BUTTON);
        return may && ui.clicked(x, y, w, h);
    }

    /** A gun in a line: what it looks like, {@code name} beside that, and {@code more} under it. */
    private void line(Gun g, float x, float y, float w, float h, String name, String more) {
        float[] k = ShooterHud.colour(g.rgb());
        float gw = Math.min(92, w * 0.36f), tx = x + gw + 22, each = ui.small.lineHeight();
        ui.rounded(x, y, 4, h, 2, k);
        icons.gun(ui, g, x + 12, y + 5, gw, h - 10, k);
        ui.text(ui.small, Ui.fit(ui.small, name, x + w - tx - 6), tx, y + h / 2 - each + 1, WHITE);
        ui.text(ui.tiny, Ui.fit(ui.tiny, more, x + w - tx - 6), tx, y + h / 2 + 1, FAINT);
    }

    private static String each(Gun g) {
        return String.format(Locale.US, "%.0f a second", g.worth());
    }

    private static String worth(Gun g) {
        return ShooterCard.hex(g) + "  \u00b7  " + each(g);
    }

    private void coins(float right, float y, int n, com.larsons.game.gfx.Font f) {
        String say = count(n);
        ui.text(f, say, right - f.width(say), y, GOLD);
        icons.sign(ui, ShooterIcons.Sign.COIN, right - f.width(say) - 16, y + f.lineHeight() / 2, f.lineHeight() * 0.98f, GOLD, 1);
    }

    private void head(String title, float[] c, String how, float x, float y) {
        ui.text(ui.large, title, x + 22, y + 15, c);
        ui.text(ui.small, how, x + 22, y + 47, PALE);
    }

    private void label(String s, String more, float[] c, float x, float y, float w) {
        ui.text(ui.label, s, x, y, FAINT);
        if (more != null) ui.text(ui.tiny, more, x + w - ui.tiny.width(more), y + 3, c);
    }

    /** So much ammo of each kind in a row; which of them was pressed, -1: none. {@code word}: what a press does, null: nothing; {@code goes}: with how much of a kind. */
    private int ammo(int[] n, float x, float y, float w, String word, java.util.function.IntUnaryOperator goes) {
        float each = (w - 3 * 8) / 4;
        int asked = -1;
        for (int i = 0; i < Ammo.KINDS; i++) {
            float ax = x + i * (each + 8);
            int much = word == null ? 0 : Math.min(Run.AMMO_STEP, goes.applyAsInt(i));
            boolean can = much > 0;
            if (tile(ax, y, each, 50, can, false)) asked = i;
            icons.ammo(ui, Ammo.of(i), ax + 20, y + 25, 27, n[i] > 0 ? 1 : 0.4f);
            ui.text(ui.body, String.valueOf(n[i]), ax + 38, y + (word == null ? 13 : 5), n[i] > 0 ? WHITE : FAINT);
            if (word != null) ui.text(ui.tiny, can ? word + " " + much : word, ax + 38, y + 28, can ? PALE : Theme.withAlpha(FAINT, 0.55f));
        }
        return asked;
    }

    /** What is said of what the pointer is on: a gun's card, beside the sheet or over what the gun is not; what an item does along its foot. */
    private void told(Body b, float x, float y, float w, float foot) {
        if (gun != null) {
            boolean own = false;
            for (Gun g : b.guns) own |= g == gun;
            float cw = ShooterCard.WIDE, cx = right ? x + w + 8 : x - cw - 8;
            ShooterCard.draw(ui, gun, own ? null : ShooterCard.rival(b, gun), cx < 6 || cx + cw > ui.width() - 6 ? inside : cx, y + 74, 0);
        }
        if (slot != null && slot.gun() == null) {
            Item i = slot.item();
            float[] c = ShooterHud.colour(i.rgb);
            ui.text(ui.label, i.label, x + 22, foot, c);
            ui.text(ui.small, i.says, x + 34 + ui.label.width(i.label), foot + 1, PALE);
        }
    }

    // ------------------------------------------------------------------------------------------------ the shrine and the chest

    /**
     * What one carries beside what waits at home, each thing one press away from the other side. {@code chest}: in the gatehouse,
     * where one can take things along too; else at a shrine, where one can only send them.
     */
    Asked trade(Play play, Stash home, boolean chest) {
        Body b = play.now();
        Pack.Stat me = play.stat(play.number);
        ui.scrim();
        float w = 1030, h = 574, x = (ui.width() - w) / 2, y = Math.max(8, (ui.height() - h) / 2 - 10), half = (w - 66) / 2, lx = x + 22, rx = x + w - 22 - half;
        sheet(x, y, w, h);
        Asked asked = null;
        head(chest ? "Your chest" : "The shrine", chest ? GOLD : ShooterHud.BLESSED, chest ? "Press what you want to take along for the next run. What you take is at stake again."
                : "Press what you want to send home: there it is safe. When a run ends the rest is lost, but for half of your coins.", x, y);
        float top = y + 82;

        // on one: three guns, the bag, ammo, coins
        boolean full = home.guns.size() >= Stash.GUNS;
        label("On you", "press to send it home", FAINT, lx, top, half);
        float ty = top + 24;
        for (int i = 0; i < Hands.GUNS; i++) {
            Gun g = b.guns[i];
            float gh = 66;
            boolean basic = g != null && g.equals(Gun.BASIC);
            if (tile(lx, ty, half, gh, g != null && !basic && !full, false)) asked = new Asked(Run.SEND_GUN, i);
            if (g == null) {
                ui.text(ui.small, "An empty hand", lx + 126, ty + 24, FAINT);
            } else {
                line(g, lx, ty, half - 90, gh, g.name(), basic ? "everyone has this one" : worth(g));
                if (i == b.gun) ui.text(ui.tiny, "in your hand", lx + half - 12 - ui.tiny.width("in your hand"), ty + 10, CHOSEN);
                icons.ammo(ui, b.loads[i], lx + half - 22, ty + gh - 20, 19, 1);
                String in = b.loaded[i] + " / " + g.magazine;
                ui.text(ui.tiny, in, lx + half - 36 - ui.tiny.width(in), ty + gh - 28, FAINT);
                if (ui.hover(lx, ty, half, gh)) on(g, false, rx + 8);
            }
            ty += gh + 6;
        }
        ty += 4;
        float cell = (half - 9 * 5) / 10;
        for (int i = 0; i < Hands.SLOTS; i++) {
            Slot l = b.bag[i];
            float sx = lx + i * (cell + 5);
            boolean may = l != null && (l.gun() == null || !full);
            if (l != null) ui.target(sx, ty, cell, cell, Ui.Kind.BUTTON);
            pockets.slot(sx, ty, cell, l, l == null ? 0 : ui.hover(sx, ty, cell, cell) ? 2 : 1);
            if (l == null) continue;
            if (may && ui.clicked(sx, ty, cell, cell)) asked = new Asked(Run.SEND_ITEM, i);
            if (ui.hover(sx, ty, cell, cell)) {
                slot = l;
                if (l.gun() != null) on(l.gun(), false, rx + 8);
            }
        }
        ty += cell + 10;
        int k = ammo(b.ammo, lx, ty, half, "send", i -> Math.min(b.ammo[i] - (chest && i == 0 ? Hands.START : 0), Hands.POUCH - home.ammo[i]));
        if (k >= 0) asked = new Asked(Run.SEND_AMMO, k);
        ty += 58;
        if (tile(lx, ty, half, 38, me.coins > 0, false)) asked = new Asked(Run.SEND_COINS, 0);
        ui.text(ui.small, "Coins", lx + 14, ty + 10, PALE);
        coins(lx + half - 14, ty + 8, me.coins, ui.body);
        float low = ty + 38;

        // at home: ten guns, ten stacks, ammo, coins
        label("At home", chest ? home.guns.isEmpty() && home.items.isEmpty() ? null : "press to take it along" : home.guns.size() + " of " + Stash.GUNS + " guns" + (full ? ": no room for more" : ""), full && !chest ? RED : FAINT, rx, top, half);
        float hy = top + 24, cw = (half - 8) / 2, ch = 38;
        for (int i = 0; i < Stash.GUNS; i++) {
            float cx = rx + i % 2 * (cw + 8), cy = hy + i / 2 * (ch + 5.6f);
            Gun g = i < home.guns.size() ? home.guns.get(i) : null;
            if (g == null) {
                ui.rounded(cx, cy, cw, ch, 6, Theme.withAlpha(PALE, 0.035f));
                continue;
            }
            if (tile(cx, cy, cw, ch, chest, false)) asked = new Asked(Run.TAKE_GUN, i);
            line(g, cx, cy, cw, ch, g.kind.label.substring(0, 1).toUpperCase(Locale.ROOT) + g.kind.label.substring(1), each(g));
            if (ui.hover(cx, cy, cw, ch)) on(g, true, lx + half - ShooterCard.WIDE - 8);
        }
        hy = top + 24 + 3 * 72 + 4;
        for (int i = 0; i < Stash.ITEMS; i++) {
            Slot l = i < home.items.size() ? home.items.get(i) : null;
            float sx = rx + i * (cell + 5);
            if (l != null) ui.target(sx, hy, cell, cell, Ui.Kind.BUTTON);
            pockets.slot(sx, hy, cell, l, l == null ? 0 : ui.hover(sx, hy, cell, cell) ? 2 : 1);
            if (l == null) continue;
            if (chest && ui.clicked(sx, hy, cell, cell)) asked = new Asked(Run.TAKE_ITEM, i);
            if (ui.hover(sx, hy, cell, cell)) slot = l;
        }
        hy += cell + 10;
        k = ammo(home.ammo, rx, hy, half, chest ? "take" : null, i -> Math.min(home.ammo[i], Hands.POUCH - b.ammo[i]));
        if (k >= 0) asked = new Asked(Run.TAKE_AMMO, k);
        hy += 58;
        ui.rounded(rx, hy, half, 38, 6, ROW);
        ui.text(ui.small, chest ? "Coins, for the shop beside the chest" : "Coins", rx + 14, hy + 10, PALE);
        coins(rx + half - 14, hy + 8, home.coins, ui.body);

        float fy = y + h - 52;
        if (ui.button("Send all but the gun in my hand", lx, fy, 280, 38)) asked = new Asked(Run.SEND_ALL, 0);
        if (ui.button(chest ? "Done" : "Enough", rx + half - 150, fy, 150, 38, true, true)) asked = ENOUGH;
        told(b, x, y, w, low + 8);
        return asked;
    }

    // ------------------------------------------------------------------------------------------------ the shop

    /** Six guns and four kinds of ammo, for the coins one has at home. */
    Asked shop(Play play, Stash home) {
        Body b = play.now();
        ui.scrim();
        float w = 1030, h = 560, x = (ui.width() - w) / 2, y = Math.max(8, (ui.height() - h) / 2 - 10), in = w - 44, lx = x + 22;
        sheet(x, y, w, h);
        Asked asked = null;
        head("The shop", GOLD, home.room > 0 ? "New guns each time you come back, as bright as those in the farthest room you have cleared: room " + home.room + "." : "New guns each time you come back. The farther you get, the brighter they are.", x, y);
        coins(x + w - 24, y + 14, home.coins, ui.large);
        float tw = (in - 2 * 12) / 3, th = 142, ty = y + 80;
        for (int i = 0; i < Stash.OFFERS; i++) {
            Gun g = home.offers[i];
            float cx = lx + i % 3 * (tw + 12), cy = ty + i / 3 * (th + 12);
            boolean hot = g != null && ui.hover(cx, cy, tw, th);
            ui.rounded(cx, cy, tw, th, 8, hot ? LIT : ROW);
            if (g == null) {
                ui.textCentered(ui.body, "Sold", cx + tw / 2, cy + th / 2 - 11, FAINT);
                continue;
            }
            float[] c = ShooterHud.colour(g.rgb());
            // (as if it lay in its own light, as in its niche)
            for (int n = 0; n < 5; n++) ui.disc(cx + 106, cy + 52, 92 - n * 14, Theme.withAlpha(c, 0.022f));
            icons.gun(ui, g, cx + 14, cy + 14, 184, 76, c);
            if (hot) ui.roundedOutline(cx, cy, tw, th, 8, 1.4f, Theme.withAlpha(c, 0.8f));
            float rx = cx + tw - 14;
            String name = g.name();
            ui.text(ui.body, name, cx + 16, cy + 98, WHITE);
            ui.text(ui.tiny, ShooterCard.hex(g), cx + 16, cy + 120, FAINT);
            Gun than = ShooterCard.rival(b, g);
            String much = String.format(Locale.US, "%.0f", g.worth()), what = "damage a second";
            ui.text(ui.large, much, rx - 14 - ui.large.width(much), cy + 12, WHITE);
            if (Math.abs(g.worth() - than.worth()) > 0.5) ShooterCard.arrow(ui, rx - 4, cy + 27, g.worth() > than.worth());
            ui.text(ui.tiny, what, rx - ui.tiny.width(what), cy + 40, FAINT);
            boolean may = g.price() <= home.coins;
            coins(rx, cy + 68, g.price(), ui.body);
            if (!may) ui.rect(rx - ui.body.width(count(g.price())), cy + 80, ui.body.width(count(g.price())), 1.5f, RED);
            if (ui.button("Buy", rx - 104, cy + th - 42, 104, 32, false, may)) asked = new Asked(Run.BUY_GUN, i);
            // (the card covers a neighbour rather than the gun it is about)
            if (hot) on(g, i % 3 > 0, i % 3 == 0 ? cx + tw + 8 : cx - ShooterCard.WIDE - 8);
        }
        ty += 2 * (th + 12) + 4;
        float aw = (in - 3 * 12) / 4;
        for (int i = 0; i < Ammo.KINDS; i++) {
            Ammo a = Ammo.of(i);
            float ax = lx + i * (aw + 12);
            boolean room = b.ammo[i] + Run.AMMO_STEP <= Hands.POUCH || home.ammo[i] + Run.AMMO_STEP <= Hands.POUCH, may = room && home.coins >= Run.AMMO_PRICE;
            if (tile(ax, ty, aw, 62, may, false)) asked = new Asked(Run.BUY_AMMO, i);
            icons.ammo(ui, a, ax + 28, ty + 31, 36, 1);
            ui.text(ui.small, Run.AMMO_STEP + " " + a.label.toLowerCase(Locale.ROOT), ax + 54, ty + 10, WHITE);
            ui.text(ui.tiny, "you have " + b.ammo[i], ax + 54, ty + 33, FAINT);
            coins(ax + aw - 12, ty + 20, Run.AMMO_PRICE, ui.body);
        }
        float fy = y + h - 52;
        ui.text(ui.small, "A gun goes into an empty hand, else into your bag, else into your chest.", lx, fy + 9, FAINT);
        if (ui.button("Done", x + w - 172, fy, 150, 38, true, true)) asked = ENOUGH;
        told(b, x, y, w, fy);
        return asked;
    }

    // ------------------------------------------------------------------------------------------------ the bookmaker

    /** What a place wins, or once won, in a line from {@code x} on: tokens, tickets and prizes, {@code apart} from one another. */
    private void wins(long tokens, long tickets, int prizes, float x, float y, float apart, float[] c) {
        long[] n = {tokens, tickets, prizes};
        for (int i = 0; i < 3; i++) {
            if (n[i] <= 0) continue;
            float cx = x + i * apart;
            icons.sign(ui, ShooterIcons.Sign.values()[ShooterIcons.Sign.TOKEN.ordinal() + i], cx + 10, y + ui.body.lineHeight() / 2 + 1, 20, c, 1);
            ui.text(ui.body, count(n[i]), cx + 26, y, c);
        }
    }

    private static long parse(String s) {
        return s.isBlank() ? 0 : Long.parseLong(s.strip());
    }

    /**
     * What one wagers on the run, what each place would bring with as many as are here, what the others have wagered, and the best there have been.
     * {@code last}: what one staked the last time. Whether they are done with it.
     */
    boolean bets(Session s, long last) {
        Session.Cabinet c = s.cabinet(Server.ARENA_CABINET);
        Protocol.Seat me = c == null ? null : c.seat(s.myId());
        List<Protocol.Seat> all = c == null ? List.of() : c.state().seats();
        boolean may = me != null && c.state().phase() != Match.Phase.PLAYING.ordinal();
        long tokens = s.wallet() == null ? 0 : s.wallet().tokens();
        if (me != null && round != c.state().round()) {
            // (from the host's word on it: when it is opened, and after each run)
            round = c.state().round();
            wager = me.wager();
        }
        ui.scrim();
        float w = 1030, h = 574, x = (ui.width() - w) / 2, y = Math.max(8, (ui.height() - h) / 2 - 10), half = (w - 66) / 2, lx = x + 22, rx = x + w - 22 - half;
        sheet(x, y, w, h);
        head("The bookmaker", GOLD, may ? "Whoever has the most points when everyone is down comes first. What is wagered here counts for the next run."
                : "The others are out on a run. When it is over, one can wager on the next.", x, y);

        // on one side what one wagers, and what that could bring
        float top = y + 82, ty = top + 24, bh = 44;
        label("Your wager", "you have " + Tokens.count(tokens, "token"), PALE, lx, top, half);
        int[] by = {-10, -1, 1, 10};
        float[] at = {lx, lx + 74, lx + half - 130, lx + half - 64}, wide = {64, 56, 56, 64};
        for (int i = 0; i < 4; i++) if (ui.button(by[i] < 0 ? String.valueOf(by[i]) : "+" + by[i], at[i], ty, wide[i], bh, false, may)) wager += by[i];
        float fx = lx + 140, fw = half - 280;
        if (may) {
            typed.draw(ui, fx, ty, fw, bh, "0");
            if (typed.typing()) wager = parse(typed.text);
        } else {
            ui.rounded(fx, ty, fw, bh, 6, ROW);
            ui.text(ui.body, typed.text, fx + 10, ty + (bh - ui.body.lineHeight()) / 2, FAINT);
        }
        icons.sign(ui, ShooterIcons.Sign.TOKEN, fx + fw - 22, ty + bh / 2, 26, may ? GOLD : FAINT, 1);
        ty += bh + 8;
        float third = (half - 2 * 8) / 3;
        if (ui.button("None", lx, ty, third, 36, false, may)) wager = 0;
        if (ui.button(last > 0 ? "As last time: " + count(last) : "As last time", lx + third + 8, ty, third, 36, false, may && last > 0)) wager = last;
        if (ui.button("All of them", lx + 2 * (third + 8), ty, third, 36, false, may)) wager = tokens;
        wager = Math.max(0, Math.min(Math.min(tokens, Tokens.MAX_WAGER), wager));
        if (!typed.typing()) typed.text = String.valueOf(wager);
        if (may && me.wager() != wager && sent != wager) {
            s.wager(wager);
            sent = wager;
        }
        ty += 36 + 12;
        ty += ui.paragraph(ui.small, "It is staked as you all set out, and is gone then: what comes back is what your place wins. Whoever leaves on the way loses it, and whoever"
                + " joins on the way plays for fun.", lx, ty, half, PALE) + 14;
        int here = all.size();
        long much = wager > 0 ? wager : 10;
        if (here < 2) {
            label("What each place wins", null, FAINT, lx, ty, half);
            ui.paragraph(ui.small, "Alone you play for fun. With two or more of you there is something to win, and the more you are, the more it is.", lx, ty + 26, half, FAINT);
        } else {
            label(wager > 0 ? "What each place wins" : "What each place would win with a wager of " + much, "with " + here + " of you", FAINT, lx, ty, half);
            ty += 24;
            for (int place = 1; place <= Rewards.placesPaid(here); place++) {
                Reward r = Rewards.STANDARD.reward(place, here, much);
                ui.rounded(lx, ty, half, 28, 6, ROW);
                ui.text(ui.body, Tokens.place(place), lx + 14, ty + 3, wager > 0 ? WHITE : FAINT);
                wins(r.tokens(), r.tickets(), r.prizes(), lx + 84, ty + 3, 138, wager > 0 ? GOLD : FAINT);
                ty += 31;
            }
        }

        // on the other what everyone has wagered, and what there is to beat
        long pot = 0;
        for (Protocol.Seat t : all) pot += may ? t.wager() : t.staked();
        label("In the gatehouse", pot > 0 ? Tokens.count(pot, "token") + " in all" : null, PALE, rx, top, half);
        float hy = top + 24, cw = (half - 8) / 2;
        for (int i = 0; i < all.size(); i++) {
            Protocol.Seat t = all.get(i);
            Session.Person who = s.person(t.id());
            boolean mine = t.id() == s.myId();
            float cx = rx + i % 2 * (cw + 8), cy = hy + i / 2 * 30;
            long put = mine && may ? wager : may ? t.wager() : t.staked();
            String say = put > 0 ? count(put) : "no wager";
            ui.rounded(cx, cy, cw, 27, 6, mine ? Theme.withAlpha(CHOSEN, 0.16f) : ROW);
            float sw = (put > 0 ? ui.body : ui.tiny).width(say) + (put > 0 ? 22 : 0);
            ui.text(ui.small, Ui.fit(ui.small, who == null ? "Someone" : who.name, cw - sw - 30), cx + 12, cy + 5, WHITE);
            if (put > 0) icons.sign(ui, ShooterIcons.Sign.TOKEN, cx + cw - sw, cy + 13.5f, 17, GOLD, 1);
            ui.text(put > 0 ? ui.body : ui.tiny, say, cx + cw - 10 - (put > 0 ? ui.body : ui.tiny).width(say), cy + (put > 0 ? 2 : 7), put > 0 ? GOLD : FAINT);
        }
        hy += Math.max(4, (all.size() + 1) / 2) * 30 + 14;
        label("High scores", null, FAINT, rx, hy, half);
        hy += 24;
        List<Protocol.HighScore> best = s.highScores(Server.ARENA_CABINET);
        if (best.isEmpty()) ui.paragraph(ui.small, "Nobody has one yet: the first run's is the one to beat.", rx, hy + 2, half, FAINT);
        scores(ui, best, s.person(s.myId()) == null ? "" : s.person(s.myId()).name, rx, hy, half);
        return ui.button("Done", rx + half - 150, y + h - 52, 150, 38, true, true);
    }

    /** The high scores {@code best}, a line of 25 each: the one of whoever is called {@code own} stands out. */
    static void scores(Ui ui, List<Protocol.HighScore> best, String own, float x, float y, float w) {
        for (int i = 0; i < best.size(); i++, y += 25) {
            Protocol.HighScore b = best.get(i);
            float[] c = b.name().equalsIgnoreCase(own) ? CHOSEN : WHITE;
            String rooms = b.rooms() == 1 ? "1 room" : b.rooms() + " rooms", score = count(b.score());
            ui.text(ui.small, String.valueOf(i + 1), x + 12, y + 2, FAINT);
            ui.text(ui.small, Ui.fit(ui.small, b.name(), w * 0.70f - 36 - ui.small.width(rooms) - 10), x + 36, y + 2, c);
            ui.text(ui.small, rooms, x + w * 0.70f - ui.small.width(rooms), y + 2, FAINT);
            ui.text(ui.body, score, x + w - 12 - ui.body.width(score), y - 1, c);
        }
    }

    // ------------------------------------------------------------------------------------------------ the bag, and everyone

    /** What is in one's hands and in one's bag, to be used, laid down and moved about; and how everyone stands. */
    Asked bag(Play play, Session s) {
        Body b = play.now();
        boolean gate = play.phase() == Arena.GATE;
        float w = Math.min(1240, ui.width() - 40), h = 482, x = (ui.width() - w) / 2, y = Math.max(8, (ui.height() - h) / 2 - 40), half = (w - 66) * 0.5f, lx = x + 22, rx = x + w - 22 - half;
        sheet(x, y, w, h);
        Asked asked = null;
        ui.text(ui.large, "What you carry", lx, y + 15, WHITE);
        float ty = y + 54, gh = 56;
        for (int i = 0; i < Hands.GUNS; i++) {
            Gun g = b.guns[i];
            if (tile(lx, ty, half, gh, g != null, picked == i && g != null)) picked = i;
            if (g == null) {
                ui.text(ui.small, "An empty hand", lx + 126, ty + 18, FAINT);
            } else {
                line(g, lx, ty, half - 110, gh, g.name(), worth(g));
                if (i == b.gun) ui.text(ui.tiny, "in your hand", lx + half - 12 - ui.tiny.width("in your hand"), ty + 7, CHOSEN);
                icons.ammo(ui, b.loads[i], lx + half - 22, ty + gh - 18, 19, 1);
                String in = b.loaded[i] + " / " + g.magazine;
                ui.text(ui.tiny, in, lx + half - 36 - ui.tiny.width(in), ty + gh - 26, FAINT);
                if (ui.hover(lx, ty, half, gh)) gun = g;
            }
            ty += gh + 6;
        }
        ty += 6;
        float cw = (half - 4 * 8) / 5, ch = 66;
        for (int i = 0; i < Hands.SLOTS; i++) {
            Slot l = b.bag[i];
            float cx = lx + i % 5 * (cw + 8), cy = ty + i / 5 * (ch + 8);
            if (l == null) {
                ui.rounded(cx, cy, cw, ch, 6, Theme.withAlpha(PALE, 0.035f));
                continue;
            }
            if (tile(cx, cy, cw, ch, true, picked == BAG + i)) picked = BAG + i;
            float[] c = ShooterPockets.colour(l);
            if (l.gun() != null) icons.gun(ui, l.gun(), cx + 8, cy + 8, cw - 34, 32, c);
            else icons.item(ui, l.item(), cx + 24, cy + 23, 33, 1);
            if (l.gun() != null) icons.ammo(ui, l.loads(), cx + cw - 15, cy + 16, 16, 1);
            else if (l.count() > 1) ui.text(ui.body, "\u00d7 " + l.count(), cx + 46, cy + 12, WHITE);
            ui.text(ui.tiny, Ui.fit(ui.tiny, l.gun() != null ? l.gun().name() : l.item().label, cw - 14), cx + 8, cy + ch - 20, PALE);
            if (ui.hover(cx, cy, cw, ch)) {
                slot = l;
                gun = l.gun();
            }
        }
        ty += 2 * (ch + 8) + 4;
        // what is picked, or else what the pointer is on: what it does, and what one can do with it
        boolean hand = picked >= 0 && picked < Hands.GUNS && b.guns[picked] != null;
        Slot is = picked >= BAG ? b.bag[picked - BAG] : null;
        if (!hand && is == null) picked = -1;
        Slot say = is != null ? is : hand ? null : slot;
        if (say != null && say.gun() == null) {
            float[] c = ShooterPockets.colour(say);
            ui.text(ui.label, say.item().label, lx, ty, c);
            ui.text(ui.small, Ui.fit(ui.small, say.item().says, half - ui.label.width(say.item().label) - 12), lx + 12 + ui.label.width(say.item().label), ty + 1, PALE);
        } else if (hand || is != null) {
            Gun g = hand ? b.guns[picked] : is.gun();
            ui.text(ui.label, g.name(), lx, ty, ShooterHud.colour(g.rgb()));
            ui.text(ui.small, worth(g), lx + 12 + ui.label.width(g.name()), ty + 1, PALE);
        } else {
            ui.text(ui.small, "Press something to use it, to lay it down for the others or to put it elsewhere.", lx, ty + 1, FAINT);
        }
        ty += 26;
        float bw = (half - 12) / 2;
        if (hand) {
            int guns = 0;
            for (Gun g : b.guns) if (g != null) guns++;
            if (ui.button("Into the bag", lx, ty, bw, 36, false, guns > 1 && b.room() >= 0)) asked = new Asked(POCKETS, Keys.STOW_GUN + picked);
            if (ui.button("Lay it down", lx + bw + 12, ty, bw, 36, false, guns > 1 && !gate)) asked = new Asked(POCKETS, Keys.DROP_GUN + picked);
        } else if (is != null) {
            String use = is.gun() != null ? "Take it in hand" : is.item().grenade() ? "Throw it" : "Use it";
            if (ui.button(use, lx, ty, bw, 36)) asked = new Asked(POCKETS, Keys.USE_SLOT + picked - BAG);
            if (ui.button(is.count() > 1 && is.gun() == null ? "Lay them down" : "Lay it down", lx + bw + 12, ty, bw, 36, false, !gate)) asked = new Asked(POCKETS, Keys.DROP_SLOT + picked - BAG);
        }
        everyone(play, s, rx, y, half);
        if (gun != null) {
            // (over the others: they are not what one looks at now)
            boolean own = false;
            for (Gun g : b.guns) own |= g == gun;
            ShooterCard.draw(ui, gun, own ? null : ShooterCard.rival(b, gun), rx, y + 54, 0);
        }
        return asked;
    }

    /** Everyone's name, health, gun, coins and score, the best first. */
    private void everyone(Play play, Session s, float x, float y, float w) {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < Arena.SEATS; i++) if (play.stat(i).there) all.add(i);
        all.sort((a, b) -> play.stat(b).score - play.stat(a).score);
        boolean gate = play.place.number() == 0;
        String title = gate ? "In the gatehouse" : "Room " + play.place.number();
        ui.text(ui.large, title, x, y + 15, WHITE);
        if (!gate) ui.text(ui.small, ShooterHud.room(play.place.site()), x + 12 + ui.large.width(title), y + 22, FAINT);
        String[] head = {"Health", "In hand", "Coins", "Score"};
        float[] at = {x + w * 0.38f, x + w * 0.57f, x + w * 0.83f, x + w - 12};
        float ty = y + 50, rh = Math.min(34, 398f / Math.max(1, all.size())), th = ui.body.lineHeight(), sh = ui.small.lineHeight();
        for (int i = 0; i < 4; i++) ui.text(ui.tiny, head[i], i < 2 ? at[i] : at[i] - ui.tiny.width(head[i]), ty, FAINT);
        ty += 20;
        for (int i : all) {
            Pack.Stat t = play.stat(i);
            Session.Person who = s.inPlace(i);
            boolean me = i == play.number, isDown = t.state == Arena.DOWN, out = t.state == Arena.OUT || t.state == Arena.AWAY;
            float high = rh - 4, my = ty + (high - th) / 2, sy = ty + (high - sh) / 2;
            ui.rounded(x, ty, w, high, 6, me ? Theme.withAlpha(CHOSEN, 0.16f) : ROW);
            ui.text(ui.small, Ui.fit(ui.small, who == null ? "Player " + (i + 1) : who.name, at[0] - x - 22), x + 12, sy, isDown ? RED : out ? FAINT : WHITE);
            if (isDown || out) {
                ui.text(ui.small, isDown ? "down, " + (int) Math.ceil(t.left) + " s" : t.state == Arena.AWAY ? "on the way" : "out", at[0], sy, isDown ? RED : FAINT);
            } else {
                float hw = w * 0.15f, hy = ty + high / 2 - 3;
                ui.rounded(at[0], hy, hw, 6, 3, Theme.withAlpha(PALE, 0.2f));
                ui.rounded(at[0], hy, Math.max(6, hw * t.health / 100f), 6, 3, t.health > 60 ? GREEN : t.health > 30 ? GOLD : RED);
                if (t.shield > 0) ui.rounded(at[0], hy - 5, Math.max(3, hw * Math.min(1, t.shield / (float) Item.SHIELDS)), 3, 1.5f, ShooterPockets.SHIELD);
            }
            icons.gun(ui, t.gun, at[1], ty + 3, w * 0.13f, high - 6, ShooterHud.colour(t.gun.rgb()));
            String coins = count(t.coins), score = count(t.score);
            ui.text(ui.body, coins, at[2] - ui.body.width(coins), my, GOLD);
            ui.text(ui.body, score, at[3] - ui.body.width(score), my, WHITE);
            ty += rh;
        }
    }

    // ------------------------------------------------------------------------------------------------ the end of a run

    /** How the last run ended; {@code paid}: what its places won, if there were wagers to be won (null: there were none). Whether it has been read. */
    boolean over(Over o, int number, Stash home, Session s, Protocol.MatchState paid) {
        // (with sixteen of them the lines are a little closer together, so that all of it is on the screen)
        float more = paid == null ? 0 : 300, rh = Math.min(34, (float) Math.floor((ui.height() - 204) / Math.max(1, o.rows().size()))), in = Math.round((rh - 26) / 2);
        float w = 800 + more, h = 172 + o.rows().size() * rh, x = (ui.width() - w) / 2, y = Math.max(16, (ui.height() - h) / 2 - 20);
        sheet(x, y, w, h);
        String title = o.rooms() == 0 ? "The run is over" : "You cleared " + o.rooms() + (o.rooms() == 1 ? " room" : " rooms");
        ui.text(ui.large, title, x + 22, y + 16, WHITE);
        String time = "in " + o.seconds() / 60 + ":" + String.format(Locale.ROOT, "%02d", o.seconds() % 60) + (o.challenge() ? ", as a challenge" : "");
        ui.text(ui.body, time, x + 34 + ui.large.width(title), y + 20, FAINT);
        String far = home.room > 0 ? "Your farthest: room " + home.room + "  \u00b7  your best score: " + count(home.score) : "";
        ui.text(ui.small, far, x + w - 22 - ui.small.width(far), y + 23, PALE);
        String[] head = {"Beaten", "By the head", "Helped up", "Was down", "Coins home", "Score"};
        float[] at = {x + 320, x + 416, x + 504, x + 588, x + 682, x + 774};
        float ty = y + 56;
        for (int i = 0; i < head.length; i++) ui.text(ui.tiny, head[i], at[i] - ui.tiny.width(head[i]), ty, FAINT);
        if (paid != null) ui.text(ui.tiny, "Place, and what it won", x + 812, ty, FAINT);
        ty += 22;
        for (Over.Row r : o.rows()) {
            boolean me = r.place() == number;
            ui.rounded(x + 12, ty, w - 24, rh - 5, 6, me ? Theme.withAlpha(CHOSEN, 0.16f) : ROW);
            ui.text(ui.body, Ui.fit(ui.body, r.name(), 190), x + 26, ty + in, WHITE);
            String[] v = {count(r.kills()), count(r.heads()), String.valueOf(r.helped()), String.valueOf(r.downs()), "+" + count(r.coins()), count(r.score())};
            for (int i = 0; i < v.length; i++) ui.text(ui.body, v[i], at[i] - ui.body.width(v[i]), ty + in, i == 4 ? GOLD : i == 5 ? WHITE : PALE);
            if (r.best()) ui.text(ui.tiny, "best yet", x + 26 + ui.body.width(Ui.fit(ui.body, r.name(), 190)) + 9, ty + in + 4, GREEN);
            Session.Person who = paid == null ? null : s.inPlace(r.place());
            if (who != null) for (Protocol.Seat t : paid.seats()) {
                if (t.id() != who.id) continue;
                boolean won = t.tokens() > 0 || t.tickets() > 0 || t.prizes() > 0;
                if (t.place() > 0) ui.text(ui.body, Tokens.place(t.place()), x + 812, ty + in, t.staked() > 0 ? WHITE : PALE);
                if (won) wins(t.tokens(), t.tickets(), t.prizes(), x + 860, ty + in, 84, GOLD);
                else ui.text(ui.small, t.staked() > 0 ? "lost " + Tokens.count(t.staked(), "token") : "played for fun", x + 860, ty + in + 2, FAINT);
            }
            ty += rh;
        }
        ui.text(ui.small, "Half of the coins you had on you are home now, with all that you sent there. Go again whenever you like.", x + 22, ty + 12, FAINT);
        return ui.button("Go on", x + (w - 180) / 2, ty + 38, 180, 40, true, true);
    }
}
