package com.larsons.game.mp;

import com.larsons.game.gfx.Font;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Slot;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import static com.larsons.game.mp.ShooterHud.AMBER;
import static com.larsons.game.mp.ShooterHud.CHOSEN;
import static com.larsons.game.mp.ShooterHud.DARK;
import static com.larsons.game.mp.ShooterHud.FAINT;
import static com.larsons.game.mp.ShooterHud.GLASS;
import static com.larsons.game.mp.ShooterHud.GOLD;
import static com.larsons.game.mp.ShooterHud.PALE;
import static com.larsons.game.mp.ShooterHud.RED;
import static com.larsons.game.mp.ShooterHud.STRUCK;
import static com.larsons.game.mp.ShooterHud.WHITE;

/**
 * What a player has on them, along the foot of the looter-shooter's picture: their health and what is over it, the ten slots of
 * the bag with the one that is chosen, their three guns, what is in the one that is up and how much of each kind of ammo there is
 * for it; and what works for them just now, what has just come in, and what the chosen thing is. As in the game's target picture.
 */
final class ShooterPockets {

    /** How far everything stands from the picture's edge; how wide and high the health and the guns are, and the space between things. */
    static final float EDGE = 22, WIDE = 298, HEALTH = 74, GUNS = 120, GAP = 8;
    /** A slot and the next one where there is room enough, the smallest they get beside the rest, and the dash's and the shove's boxes. */
    private static final float SLOT = 45.6f, STEP = 52, LEAST = 41, PILL = 112, PILL_LEAST = 92;
    static final float[] SHIELD = Theme.rgb(112, 200, 255, 1f), SOLID = Theme.rgb(24, 19, 27, 1f);
    /** Seconds something new in a slot is marked, what has come in is told, and what the chosen thing does. */
    private static final double MARKED = 0.9, GAINS = 1.8, TELLS = 2.6;

    private final Ui ui;
    private final ShooterIcons icons;
    /** Large figures: there are none of that size among the letters all is written in. */
    private Font figures;
    private float made;

    private double step, time;
    /** The health and the shield as they are shown, on their way to what they are; and how far the shield's bar has come in, 0 to 1. */
    private double health = 100, shield, shielded;
    /** How long ago something came into each slot. */
    private final double[] came = new double[Hands.SLOTS];
    /** What has just come in of each kind of ammo, and of coins, and how long ago; which kinds there was none of when it was asked for. */
    private final int[] ammo = new int[Ammo.KINDS];
    private int coins;
    private double gained = 9, wanting = 9;
    /** What is being told about, in which slot it is, and for how long already. */
    private Slot told;
    private String says = "";
    private double telling = 9;

    ShooterPockets(Ui ui, ShooterIcons icons) {
        this.ui = ui;
        this.icons = icons;
        java.util.Arrays.fill(came, 9);
    }

    /** Another room: what was going on is over. */
    void enter() {
        gained = telling = wanting = 9;
        java.util.Arrays.fill(came, 9);
        java.util.Arrays.fill(ammo, 0);
        coins = 0;
    }

    void close() {
        if (figures != null) figures.close();
        figures = null;
    }

    void update(double dt) {
        step = dt;
        time += dt;
        gained += dt;
        telling += dt;
        wanting += dt;
        for (int i = 0; i < came.length; i++) came[i] += dt;
    }

    // ---- what has happened

    void gained(Ammo kind, int ammo, int coins) {
        if (gained > GAINS) {
            java.util.Arrays.fill(this.ammo, 0);
            this.coins = 0;
        }
        if (kind != null) this.ammo[kind.ordinal()] += ammo;
        this.coins += coins;
        gained = 0;
    }

    /** Something has come into slot {@code i}. */
    void came(int i, Slot what) {
        if (i < 0 || i >= came.length) return;
        came[i] = 0;
        tell(what);
    }

    /** Say what {@code what} is and what it does, for a moment. */
    void tell(Slot what) {
        say(what, what == null ? "" : what.gun() != null ? "a spare gun" : what.item().says);
    }

    /** ... or something else about it. */
    void say(Slot what, String says) {
        told = what;
        this.says = says;
        telling = what == null ? 9 : 0;
    }

    /** Another kind of ammo was asked for, and there is none. */
    void none() {
        wanting = 0;
    }

    // ---- where things are

    private float w, foot, slot, apart, slots, row, pill;

    private void lay() {
        w = ui.width();
        foot = ui.height() - EDGE;
        float beside = EDGE + WIDE + GAP, free = w - 2 * (beside + PILL_LEAST + 12);
        apart = Math.min(STEP, free * STEP / (9 * STEP + SLOT));
        row = foot;
        pill = PILL;
        // (in a narrow window they stand in a row of their own, over the rest)
        if (apart < LEAST) {
            apart = Math.min(STEP, (w - 2 * EDGE) * STEP / (9 * STEP + SLOT));
            row = foot - GUNS - 14;
        }
        slot = apart * SLOT / STEP;
        slots = (w - 9 * apart - slot) / 2;
        if (row == foot) pill = Math.min(PILL, slots - beside - 12);
    }

    private Font figures() {
        if (figures == null || made != ui.scale()) {
            if (figures != null) figures.close();
            made = ui.scale();
            figures = Font.own("Inter-SemiBold", 30, made);
        }
        return figures;
    }

    private void glass(float x, float y, float w, float h) {
        ui.rounded(x, y, w, h, 8, GLASS);
    }

    private void shadowed(Font f, String text, float x, float y, float[] c) {
        ui.text(f, text, x + 1, y + 1, Theme.withAlpha(DARK, 0.75f * c[3]));
        ui.text(f, text, x, y, c);
    }

    // ---- how one is

    /** One's health, what is over it, and what works for one just now. */
    void health(Pack.Stat me, Body b) {
        lay();
        double is = me.there ? me.health : 100, over = me.there ? me.shield : 0;
        // (what is lost runs out behind it)
        health = is > health ? is : health + (is - health) * Math.min(1, step * 4);
        shield += (over - shield) * Math.min(1, step * 10);
        shielded = Math.max(0, Math.min(1, shielded + (over > 0 ? step : -step) * 5));
        float x = EDGE, y = foot - HEALTH, bx = x + 82, bw = WIDE - 82 - 16, s = (float) (shielded * shielded * (3 - 2 * shielded));
        glass(x, y, WIDE, HEALTH);
        String n = String.valueOf((int) Math.ceil(is));
        ui.text(figures(), n, x + 16, y + 7, is > 30 ? WHITE : RED);
        ui.text(ui.tiny, "health", x + 17, y + 48, FAINT);
        // the shield over it, once there is one
        if (s > 0.01) {
            float full = Math.max(Item.SHIELDS, (float) over);
            ui.rounded(bx, y + 22, bw, 7, 3.5f, Theme.withAlpha(PALE, 0.18f * s));
            if (shield > 0.5) ui.rounded(bx, y + 22, (float) Math.max(7, bw * shield / full), 7, 3.5f, Theme.withAlpha(SHIELD, s));
            String say = "shield " + (int) Math.ceil(over);
            ui.text(ui.tiny, say, bx + bw - ui.tiny.width(say), y + 55, Theme.withAlpha(SHIELD, s));
        }
        float by = y + 28 + 8 * s, bh = 17;
        float[] c = is > 30 ? RED : Theme.withAlpha(RED, (float) (0.75 + 0.25 * Math.sin(time * 6)));
        ui.rounded(bx, by, bw, bh, 5, Theme.withAlpha(PALE, 0.18f));
        if (health > is + 0.5) ui.rounded(bx, by, (float) Math.max(10, bw * health / 100), bh, 5, Theme.withAlpha(STRUCK, 0.75f));
        if (is > 0) ui.rounded(bx, by, (float) Math.max(10, bw * is / 100), bh, 5, c);
        for (int i = 1; i < 4; i++) ui.rect(bx + bw * i / 4 - 0.6f, by, 1.2f, bh, Theme.withAlpha(DARK, 0.6f));
        // and what one has taken that still works, with the seconds it does
        float at = x;
        y -= 38;
        for (int i = 0; i < Item.BOOSTS; i++) {
            int left = b.boosts[i];
            if (left <= 0) continue;
            Item it = Item.of(i);
            float[] k = ShooterHud.colour(it.rgb);
            String secs = String.valueOf((left + Motion.RATE - 1) / Motion.RATE);
            // (its last seconds are pointed out)
            float a = left < 3 * Motion.RATE ? (float) (0.6 + 0.4 * Math.cos(left * 2 * Math.PI / 30)) : 1;
            ui.rounded(at, y, 60, 30, 7, GLASS);
            icons.item(ui, it, at + 16, y + 13, 21, a);
            ui.text(ui.label, secs, at + 31, y + 4, Theme.withAlpha(WHITE, a));
            ui.rounded(at + 7, y + 25, 46, 2.4f, 1.2f, Theme.withAlpha(PALE, 0.2f));
            ui.rounded(at + 7, y + 25, (float) Math.max(2.4, 46 * Math.min(1, left / (double) it.lasts)), 2.4f, 1.2f, k);
            at += 65;
        }
    }

    /** The dash and the shove: whether each is ready. */
    void ready(Body b, Input in) {
        lay();
        double shove = 1 - b.shove / (double) Hands.SHOVE_EVERY;
        boolean air = !b.ground && b.climb == 0;
        float h = (HEALTH - 4) / 2, x = EDGE + WIDE + GAP, y = foot - HEALTH;
        pill(x, y, h, "Dash", ShooterIcons.Sign.DASH, in, Action.SHOOTER_JUMP, air ? b.dashes > 0 ? 1 : 0 : 1, air && b.dashes > 0);
        pill(x, y + h + 4, h, "Shove", ShooterIcons.Sign.SHOVE, in, Action.SHOOTER_SHOVE, shove, false);
    }

    private void pill(float x, float y, float h, String name, ShooterIcons.Sign s, Input in, Action a, double ready, boolean now) {
        ui.rounded(x, y, pill, h, 7, Theme.withAlpha(GLASS, 0.60f));
        float[] c = now ? CHOSEN : ready >= 1 ? WHITE : FAINT;
        // (narrow: its symbol, not its name)
        float gw = ShooterHud.keyWide(ui, in, a, 18), tw = ui.small.width(name);
        boolean words = gw + tw + 24 < pill;
        float all = gw + 7 + (words ? tw : 20), at = x + (pill - all) / 2;
        ShooterHud.key(ui, in, a, at, y + 5, 18);
        if (words) ui.text(ui.small, name, at + gw + 7, y + 5, c);
        else icons.sign(ui, s, at + gw + 17, y + 14, 20, c, 1);
        ui.rounded(x + 9, y + h - 6, pill - 18, 2.4f, 1.2f, Theme.withAlpha(PALE, 0.18f));
        if (ready > 0.02) ui.rounded(x + 9, y + h - 6, (float) ((pill - 18) * Math.min(1, ready)), 2.4f, 1.2f, ready >= 1 ? CHOSEN : PALE);
    }

    // ---- the bag

    /** The ten slots, and what is in them; {@code chosen}: the one that is used next. */
    void slots(Body b, Input in, int chosen) {
        lay();
        float y = row - slot;
        for (int i = 0; i < Hands.SLOTS; i++) {
            Slot l = b.bag[i];
            boolean on = i == chosen && l != null;
            float x = slots + i * apart;
            slot(x, y, slot, l, on ? 2 : l == null ? 0 : 1);
            if (came[i] < MARKED && l != null) {
                float k = (float) (1 - came[i] / MARKED), out = 3 * (1 - k);
                ui.roundedOutline(x - out, y - out, slot + 2 * out, slot + 2 * out, 7 + out, 1.6f, Theme.withAlpha(colour(l), k));
            }
            // (as far as they are with using it)
            if (b.uses > 0 && (b.using & 15) == i && b.using() != null) {
                boolean thrown = b.using().grenade();
                double all = thrown ? Hands.THROWS - Hands.LEAVES : Hands.USES - Hands.WORKS, is = (thrown ? Hands.THROWS : Hands.USES) - b.uses;
                if (is <= all) ui.rounded(x + 3, y + slot - 6, (float) ((slot - 6) * Math.max(0.08, is / all)), 3, 1.5f, WHITE);
            }
            if (on) {
                float kw = ShooterHud.keyWide(ui, in, Action.SHOOTER_ITEM, 19);
                ShooterHud.key(ui, in, Action.SHOOTER_ITEM, x + (slot - kw) / 2, y - 25, 19);
            }
        }
        if (telling < TELLS && told != null) {
            float a = (float) Math.min(1, Math.min(telling * 7, (TELLS - telling) * 3));
            String name = told.gun() != null ? told.gun().name() : told.item().label;
            float nw = ui.label.width(name), sw = ui.small.width(says), all = nw + sw + 38, x = (w - all) / 2, ty = y - 62;
            ui.rounded(x, ty, all, 28, 7, Theme.withAlpha(GLASS, GLASS[3] * a));
            ui.text(ui.label, name, x + 13, ty + 5, Theme.withAlpha(colour(told), a));
            ui.text(ui.small, says, x + 25 + nw, ty + 6, Theme.withAlpha(PALE, a));
        }
    }

    /** The colour of what is in a slot. */
    static float[] colour(Slot l) {
        return ShooterHud.colour(l.gun() != null ? l.gun().rgb() : l.item().rgb);
    }

    /** One slot, {@code s} wide and high, and what is in it (null: nothing). {@code how}: 0 empty, 1 as it is, 2 chosen. */
    void slot(float x, float y, float s, Slot l, int how) {
        ui.rounded(x, y, s, s, 6, how == 0 ? Theme.withAlpha(GLASS, 0.46f) : GLASS);
        if (how == 0) ui.roundedOutline(x, y, s, s, 6, 1, Theme.withAlpha(PALE, 0.07f));
        else if (how == 2) ui.roundedOutline(x, y, s, s, 6, 1.6f, WHITE);
        if (l == null) return;
        if (l.gun() != null) {
            icons.gun(ui, l.gun(), x + s * 0.09f, y + s * 0.18f, s * 0.82f, s * 0.60f, colour(l));
            icons.ammo(ui, l.loads(), x + s - 9, y + s - 10, 12, 1);
            return;
        }
        icons.item(ui, l.item(), x + s / 2, y + s / 2, s * 0.68f, 1);
        if (l.count() < 2) return;
        String n = String.valueOf(l.count());
        float nx = x + s - 5 - ui.small.width(n), ny = y + s - 2 - ui.small.lineHeight();
        shadowed(ui.small, n, nx, ny, WHITE);
    }

    // ---- the guns

    /** The guns one carries, what is in the one that is up, and the ammo there is, of each kind. {@code learns}: say what changes that, too. */
    void guns(Body b, Input in, boolean learns) {
        lay();
        float sw = 88, sh = 35, next = 94, x = w - EDGE - WIDE, y = foot - GUNS;
        glass(x, y, WIDE, GUNS);
        for (int i = 0; i < Hands.GUNS; i++) {
            float sx = x + 11 + i * next, sy = y + 8;
            boolean on = i == b.gun;
            Gun g = b.guns[i];
            float[] c = g == null ? FAINT : ShooterHud.colour(g.rgb());
            ui.rounded(sx, sy, sw, sh, 6, on ? SOLID : Theme.withAlpha(PALE, 0.06f));
            if (on) ui.roundedOutline(sx, sy, sw, sh, 6, 1.6f, c);
            if (g != null) icons.gun(ui, g, sx + 11, sy + 4, sw - 18, sh - 8, on ? c : Theme.withAlpha(c, 0.72f));
            if (!in.usingPad()) ui.text(ui.tiny, String.valueOf(i + 1), sx + 5, sy + 1, on ? WHITE : FAINT);
        }
        // what is in it: as large as it fits beside the ammo
        Gun g = b.held();
        int is = b.loaded[b.gun];
        boolean low = is * 4 <= g.magazine;
        String n = String.valueOf(is), of = "/ " + g.magazine;
        float bw = 40, each = 44.8f, bx = x + WIDE - 11 - 3 * each - bw, by = y + 53, room = bx - x - 12;
        Font f = String.valueOf(g.magazine).length() > 2 ? figures() : ui.title;
        float[] c = b.reload > 0 ? FAINT : is == 0 ? RED : low ? AMBER : WHITE;
        float base = y + 86;
        ui.text(f, n, x + 13, base - f.ascent(), c);
        float nw = f.width(n);
        if (nw + 6 + ui.body.width(of) < room) ui.text(ui.body, of, x + 18 + nw, base - ui.body.ascent(), FAINT);
        else ui.text(ui.tiny, of, x + 16 + nw, base - ui.tiny.ascent(), FAINT);
        String takes = g.kind.ammo + " ammo a shot";
        ui.text(ui.tiny, takes, Math.min(x + 14, bx - 9 - ui.tiny.width(takes)), y + 94, FAINT);
        // and what it can shoot
        Ammo now = b.loads();
        for (int i = 0; i < Ammo.KINDS; i++) {
            Ammo k = Ammo.of(i);
            float ax = bx + i * each;
            boolean on = k == now, none = b.ammo[i] < g.kind.ammo;
            float[] kc = ShooterHud.colour(k.rgb);
            ui.rounded(ax, by, bw, 56, 6, on ? SOLID : Theme.withAlpha(PALE, 0.06f));
            if (on) ui.roundedOutline(ax, by, bw, 56, 6, 1.6f, kc);
            else if (wanting < 0.5) ui.roundedOutline(ax, by, bw, 56, 6, 1.6f, Theme.withAlpha(RED, (float) (1 - wanting * 2)));
            icons.ammo(ui, k, ax + bw / 2, by + 20, 25, on ? 1 : none ? 0.35f : 0.88f);
            String many = String.valueOf(b.ammo[i]);
            ui.text(ui.tiny, many, ax + (bw - ui.tiny.width(many)) / 2, by + 36, none ? on ? RED : Theme.withAlpha(FAINT, 0.7f) : on ? WHITE : PALE);
        }
        float over = y - 8;
        if (learns) {
            float kw = ShooterHud.keyWide(ui, in, Action.SHOOTER_LOAD, 19), tw = ui.tiny.width("other ammo"), kx = x + WIDE - 11 - kw - 7 - tw;
            ui.rounded(kx - 8, over - 25, kw + tw + 23, 27, 7, GLASS);
            ShooterHud.key(ui, in, Action.SHOOTER_LOAD, kx, over - 21, 19);
            ui.text(ui.tiny, "other ammo", kx + kw + 7, over - 19, PALE);
            over -= 33;
        }
        gains(x + WIDE - 6, over - 22);
    }

    /** What has just come in, from the right on: coins, and ammo of each kind. */
    private void gains(float right, float y) {
        if (gained >= GAINS) return;
        float a = (float) Math.min(1, (GAINS - gained) * 2.5), x = right;
        y -= (float) (6 * Math.min(1, gained * 4));
        for (int i = -1; i < Ammo.KINDS; i++) {
            int n = i < 0 ? coins : ammo[i];
            if (n <= 0) continue;
            float[] c = i < 0 ? GOLD : ShooterHud.colour(Ammo.of(i).rgb);
            String say = "+" + n;
            x -= ui.label.width(say);
            shadowed(ui.label, say, x, y, Theme.withAlpha(c, a));
            x -= 13;
            if (i < 0) icons.sign(ui, ShooterIcons.Sign.COIN, x, y + 9.5f, 19, GOLD, a);
            else icons.ammo(ui, Ammo.of(i), x, y + 9.5f, 19, a);
            x -= 21;
        }
    }
}
