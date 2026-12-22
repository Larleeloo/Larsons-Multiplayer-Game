package com.larsons.game.mp;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.gfx.PixelData;
import com.larsons.game.gfx.Texture;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.PlainRoom;
import com.larsons.game.shooter.Play;
import com.larsons.game.ui.Glyphs;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * What is written over the looter-shooter's picture: where the gun points, that a shot has hit, where one was hit from, the
 * scope, what is in hand and what is ready, the others' names, and the signs of the plain room. White on dark glass, as in the
 * game's target picture; there is no health and no ammunition yet, for there is none in the plain room.
 */
final class ShooterHud {

    private static final float[] GLASS = Theme.rgb(18, 12, 18, 0.72f), WHITE = Theme.rgb(255, 255, 255, 1f), PALE = Theme.rgb(214, 219, 232, 1f),
            FAINT = Theme.rgb(166, 170, 188, 1f), CHOSEN = Theme.rgb(110, 214, 255, 1f), GOLD = Theme.rgb(255, 206, 92, 1f), DARK = Theme.rgb(0, 0, 0, 1f),
            STRUCK = Theme.rgb(255, 170, 120, 1f), BLACK = Theme.rgb(3, 3, 5, 1f);
    /** Seconds a hit is marked in the middle, and where one was hit from. */
    private static final double MARKED = 0.28, HURTS = 1.3;
    /** How far off a name and a sign are still written, metres. */
    private static final double NAMES = 90, SIGNS = 34;

    private final Ui ui;
    private final List<double[]> hurts = new ArrayList<>();
    private final Bvh.Hit hit = new Bvh.Hit();
    private double marked;
    private boolean head, down;
    private Texture tube;
    /** How plainly each of the room's signs is written now, 0 to 1: one that a nearer one covers fades out. */
    private double[] plain = {};
    private double step;

    ShooterHud(Ui ui) {
        this.ui = ui;
    }

    /** A shot has hit: in the head, and for the last time? */
    void hit(boolean head, boolean down) {
        if (marked < MARKED * 0.5 || down) {
            this.head = head;
            this.down = down;
        }
        marked = MARKED;
    }

    /** One was hit by what came from (x, z). */
    void hurt(double x, double z) {
        if (hurts.size() < 8) hurts.add(new double[]{x, z, 0});
    }

    void update(double dt) {
        step = dt;
        marked = Math.max(0, marked - dt);
        for (double[] h : hurts) h[2] += dt;
        hurts.removeIf(h -> h[2] > HURTS);
    }

    void close() {
        if (tube != null) tube.close();
        tube = null;
    }

    // ------------------------------------------------------------------------------------------------ in the world

    /** Whether nothing stands between the camera and a place. */
    private boolean clear(Play play, Camera c, double x, double y, double z) {
        double dx = x - c.x, dy = y - c.y, dz = z - c.z, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return l < 0.3 || !play.room.ground.rays.hit((float) c.x, (float) c.y, (float) c.z, (float) (dx / l), (float) (dy / l), (float) (dz / l), (float) (l - 0.25), hit);
    }

    /** The others' names over their heads, and the signs that say what a place is there to try. */
    void world(Play play, ShooterCast cast, Camera c, Session s, boolean names) {
        float w = ui.width(), h = ui.height();
        List<PlainRoom.Sign> signs = play.room.signs;
        if (plain.length != signs.size()) plain = new double[signs.size()];
        // the nearest first: what they cover is not written
        List<double[]> near = new ArrayList<>();
        for (int i = 0; i < plain.length; i++) {
            PlainRoom.Sign g = signs.get(i);
            double d = Math.sqrt((g.x() - c.x) * (g.x() - c.x) + (g.y() - c.y) * (g.y() - c.y) + (g.z() - c.z) * (g.z() - c.z));
            float[] at = d > SIGNS || d < 1.2 ? null : c.project(g.x(), g.y(), g.z(), w, h);
            if (at == null || at[2] > 1 || at[0] < -200 || at[0] > w + 200 || !clear(play, c, g.x(), g.y(), g.z())) plain[i] = 0;
            else near.add(new double[]{d, i, at[0], at[1]});
        }
        near.sort((a, b) -> Double.compare(a[0], b[0]));
        List<float[]> taken = new ArrayList<>();
        for (double[] n : near) {
            int i = (int) n[1];
            String text = signs.get(i).text();
            var f = n[0] < 14 ? ui.body : ui.small;
            float tw = f.width(text) + 22, th = f.lineHeight() + 10, x = (float) n[2] - tw / 2, y = (float) n[3] - th / 2;
            boolean free = true;
            for (float[] t : taken) free &= x > t[0] + t[2] || x + tw < t[0] || y > t[1] + t[3] || y + th < t[1];
            if (free) taken.add(new float[]{x, y, tw, th});
            plain[i] = Math.max(0, Math.min(1, plain[i] + (free ? step : -step) * 7));
            float a = (float) (Math.min(1, Math.min((SIGNS - n[0]) / 8, (n[0] - 1.2) / 1.5)) * 0.92 * plain[i]);
            if (a < 0.02) continue;
            ui.rounded(x, y, tw, th, 7, Theme.withAlpha(GLASS, 0.62f * a));
            ui.text(f, text, x + 11, y + 5, Theme.withAlpha(WHITE, a));
        }
        if (!names) return;
        for (int i = 0; i < Arena.SEATS; i++) {
            double[] p = cast.head(i);
            Session.Person who = p == null ? null : s.inPlace(i);
            if (who == null) continue;
            double d = Math.sqrt((p[0] - c.x) * (p[0] - c.x) + (p[1] - c.y) * (p[1] - c.y) + (p[2] - c.z) * (p[2] - c.z));
            if (d > NAMES) continue;
            float[] at = c.project(p[0], p[1] + 0.22 + d * 0.004, p[2], w, h);
            if (at == null || at[2] > 1 || !clear(play, c, p[0], p[1] - 0.15, p[2])) continue;
            float a = (float) Math.max(0.35, Math.min(1, 1.5 - d / 45)), nw = Plates.width(ui.small, who.name);
            Plates.draw(ui, ui.small, who.name, Plates.of(who.look), at[0] - nw / 2, at[1] - 22, nw, 22, a, WHITE);
        }
    }

    // ------------------------------------------------------------------------------------------------ where the gun points

    /**
     * The middle of the picture. {@code scope}: how far the eye is in the scope, 0 to 1; {@code tanY}: how much of the world
     * half the picture's height is, a metre off.
     */
    void middle(Body b, double yaw, double scope, double tanY) {
        float w = ui.width(), h = ui.height(), cx = w / 2, cy = h / 2;
        if (scope > 0) scope(cx, cy, h, (float) scope);
        Hands.Gun g = Hands.Gun.of(b.gun);
        double hip = 1 - b.aim();
        float a = (float) (Math.max(0, Math.min(1, hip * 1.6 - 0.35)) * (b.climb > 0 || Hands.shoving(b) || b.change > 0 ? 0.35 : 1));
        if (a > 0.02) {
            // as wide as its shots stray
            float gap = (float) Math.max(4, Math.tan(Math.toRadians(g.stray) * hip) / tanY * h / 2), l = 9;
            for (int i = 0; i < 4; i++) {
                float dx = i == 0 ? 1 : i == 1 ? -1 : 0, dy = i == 2 ? 1 : i == 3 ? -1 : 0;
                ui.line(cx + dx * (gap - 1), cy + dy * (gap - 1), cx + dx * (gap + l + 1), cy + dy * (gap + l + 1), 4, Theme.withAlpha(DARK, 0.35f * a));
                ui.line(cx + dx * gap, cy + dy * gap, cx + dx * (gap + l), cy + dy * (gap + l), 2, Theme.withAlpha(WHITE, 0.92f * a));
            }
            ui.disc(cx, cy, 2.2f, Theme.withAlpha(DARK, 0.4f * a));
            ui.disc(cx, cy, 1.4f, Theme.withAlpha(WHITE, 0.9f * a));
        }
        if (marked > 0) {
            float k = (float) (marked / MARKED), in = 7 + 4 * k + (down ? 3 : 0), out = in + (down ? 13 : 9);
            float[] c = Theme.withAlpha(head ? GOLD : down ? STRUCK : WHITE, Math.min(1, k * 1.6f));
            for (int i = 0; i < 4; i++) {
                float dx = (i & 1) == 0 ? 0.7071f : -0.7071f, dy = i < 2 ? 0.7071f : -0.7071f;
                ui.line(cx + dx * in, cy + dy * in, cx + dx * out, cy + dy * out, 4, Theme.withAlpha(DARK, 0.4f * c[3]));
                ui.line(cx + dx * in, cy + dy * in, cx + dx * out, cy + dy * out, head || down ? 2.6f : 2f, c);
            }
        }
        // a pale arc toward each blow
        for (double[] o : hurts) {
            double to = -Math.IEEEremainder(Math.atan2(o[0] - b.x, o[1] - b.z) - yaw, 2 * Math.PI), k = 1 - o[2] / HURTS;
            float r = h * 0.20f;
            for (int i = 0; i < 4; i++) ui.arc(cx, cy, r + i * 3.4f, 3.4f, to - 0.34 + i * 0.045, to + 0.34 - i * 0.045, Theme.withAlpha(STRUCK, (float) (0.85 * k * (1 - i * 0.22))));
        }
    }

    /** The scope: a round picture in the dark of its tube, two fine lines, and marks to hold over with. */
    private void scope(float cx, float cy, float h, float a) {
        if (tube == null) {
            int n = 512;
            int[] argb = new int[n * n];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    double r = Math.hypot((x + 0.5) / n * 2 - 1, (y + 0.5) / n * 2 - 1);
                    // dark round the edge, softly, then the tube
                    double k = Math.max(0, Math.min(1, (r - 0.80) / 0.17));
                    argb[y * n + x] = (int) Math.round(255 * (k * k * (3 - 2 * k))) << 24;
                }
            }
            tube = Texture.upload(PixelData.of(argb, n, n), false);
        }
        float r = h * 0.47f, w = ui.width();
        float[] dark = Theme.withAlpha(BLACK, a), line = Theme.withAlpha(BLACK, 0.9f * a);
        ui.rect(0, 0, cx - r, h, dark);
        ui.rect(cx + r, 0, w - cx - r, h, dark);
        ui.rect(cx - r, 0, 2 * r, cy - r, dark);
        ui.rect(cx - r, cy + r, 2 * r, h - cy - r, dark);
        ui.image(tube, cx - r, cy - r, 2 * r, 2 * r, new float[]{0.01f, 0.01f, 0.02f, a});
        float in = r * 0.93f, thick = r * 0.42f;
        for (int i = 0; i < 4; i++) {
            float dx = i == 0 ? 1 : i == 1 ? -1 : 0, dy = i == 2 ? 1 : i == 3 ? -1 : 0;
            ui.line(cx + dx * 5, cy + dy * 5, cx + dx * thick, cy + dy * thick, 1.3f, line);
            if (i != 3) ui.line(cx + dx * thick, cy + dy * thick, cx + dx * in, cy + dy * in, 4.5f, line);
            for (int k = 1; k <= 4 && i != 3; k++) {
                float at = thick * k / 5, l = 4;
                ui.line(cx + dx * at - dy * l, cy + dy * at - dx * l, cx + dx * at + dy * l, cy + dy * at + dx * l, 1.3f, line);
            }
        }
        ui.disc(cx, cy, 2.4f, Theme.withAlpha(Theme.rgb(255, 90, 60, 1f), a));
    }

    // ------------------------------------------------------------------------------------------------ round the edge

    private float glass(float x, float y, float w, float h) {
        ui.rounded(x, y, w, h, 8, GLASS);
        return x + 14;
    }

    /** The room, who is in it, and how it goes. */
    void corners(Play play, Session s, int here, int monsters) {
        float w = ui.width();
        String who = here + (here == 1 ? " player" : " players") + (monsters > 0 ? "  \u00b7  " + monsters + " monsters" : "");
        float pw = Math.max(ui.large.width("The plain room"), ui.small.width(who)) + 28, x = glass(20, 18, pw, 62);
        ui.text(ui.large, "The plain room", x, 24, WHITE);
        ui.text(ui.small, who, x, 54, FAINT);
        String[] names = {"Hits", "Down", "Struck"}, values = {String.valueOf(play.hits()), String.valueOf(play.downs()), String.valueOf(play.hurts())};
        float rw = 132, rx = w - 20 - rw;
        glass(rx, 18, rw, 74);
        for (int i = 0; i < 3; i++) {
            float y = 24 + i * 21;
            ui.text(ui.small, names[i], rx + 14, y + 1, FAINT);
            ui.text(ui.body, values[i], rx + rw - 14 - ui.body.width(values[i]), y - 2, i == 1 ? GOLD : WHITE);
        }
    }

    /** What is in hand, and what else there is. */
    void guns(Body b, Input in) {
        Hands.Gun[] all = Hands.Gun.values();
        float sw = 128, sh = 40, w = sw * all.length + 8 * (all.length - 1) + 24, h = sh + 46, x = ui.width() - 20 - w, y = ui.height() - 20 - h;
        glass(x, y, w, h);
        for (int i = 0; i < all.length; i++) {
            float sx = x + 12 + i * (sw + 8), sy = y + 12;
            boolean on = i == b.gun;
            ui.rounded(sx, sy, sw, sh, 6, on ? CHOSEN : Theme.withAlpha(PALE, 0.10f));
            if (on) ui.rounded(sx + 2, sy + 2, sw - 4, sh - 4, 5, Theme.rgb(20, 40, 54, 1f));
            ui.text(ui.tiny, in.usingPad() ? "" : String.valueOf(i + 1), sx + 7, sy + 4, on ? CHOSEN : FAINT);
            String name = i == 0 ? "Light" : "Heavy, scope";
            ui.text(ui.small, name, sx + (sw - ui.small.width(name)) / 2 + 3, sy + (sh - ui.small.lineHeight()) / 2, on ? WHITE : FAINT);
        }
        Hands.Gun g = Hands.Gun.of(b.gun);
        String heavy = "weight " + (int) g.weight;
        float hw = ui.tiny.width(heavy);
        ui.text(ui.small, Ui.fit(ui.small, g.label, w - 34 - hw), x + 12, y + sh + 20, PALE);
        ui.text(ui.tiny, heavy, x + w - 12 - hw, y + sh + 23, FAINT);
    }

    /** The dash and the shove: whether each is ready. */
    void ready(Body b, Input in) {
        double shove = 1 - b.shove / (double) Hands.SHOVE_EVERY;
        boolean air = !b.ground && b.climb == 0;
        float w = 132, h = 40, gap = 10, x = ui.width() / 2f - w - gap / 2, y = ui.height() - 20 - h - 16;
        pill(x, y, w, h, "Dash", in, Action.SHOOTER_JUMP, air ? b.dashes > 0 ? 1 : 0 : 1, air && b.dashes > 0);
        pill(x + w + gap, y, w, h, "Shove", in, Action.SHOOTER_SHOVE, shove, false);
    }

    private void pill(float x, float y, float w, float h, String name, Input in, Action a, double ready, boolean now) {
        ui.rounded(x, y, w, h, 8, GLASS);
        float[] c = ready >= 1 ? WHITE : FAINT;
        float gw = Glyphs.width(ui, in, a, 22), tw = ui.small.width(name), at = x + (w - gw - 8 - tw) / 2;
        Glyphs.draw(ui, in, a, at, y + 7, 22);
        ui.text(ui.small, name, at + gw + 8, y + 9, now ? CHOSEN : c);
        ui.rounded(x + 10, y + h - 7, w - 20, 3, 1.5f, Theme.withAlpha(PALE, 0.18f));
        if (ready > 0.02) ui.rounded(x + 10, y + h - 7, (float) ((w - 20) * Math.min(1, ready)), 3, 1.5f, ready >= 1 ? CHOSEN : PALE);
    }

    /** Along the foot: which keys do what. */
    void keys(Input in) {
        String s = in.usingPad()
                ? in.label(Action.SHOOTER_SPRINT) + " sprint  \u00b7  " + in.label(Action.SHOOTER_JUMP) + " jump, climb, dash in the air  \u00b7  " + in.label(Action.SHOOTER_CROUCH)
                + " crouch, slide in a sprint  \u00b7  " + in.label(Action.SHOOTER_NEXT) + " other gun  \u00b7  hold " + in.label(Action.SHOOTER_ORBIT) + " look at yourself  \u00b7  "
                + in.label(Action.PAUSE) + " menu"
                : in.label(Action.SHOOTER_SPRINT) + " sprint  \u00b7  " + in.label(Action.SHOOTER_JUMP) + " jump, climb, dash in the air  \u00b7  " + in.label(Action.SHOOTER_CROUCH)
                + " crouch, slide in a sprint  \u00b7  " + in.label(Action.SHOOTER_SHOVE) + " shove  \u00b7  hold " + in.label(Action.SHOOTER_ORBIT) + " look at yourself  \u00b7  "
                + in.label(Action.CHAT) + " chat  \u00b7  " + in.label(Action.PAUSE) + " menu";
        s = Ui.fit(ui.tiny, s, ui.width() - 40);
        float w = ui.tiny.width(s), x = (ui.width() - w) / 2, y = ui.height() - 24;
        ui.text(ui.tiny, s, x + 1, y + 1, Theme.withAlpha(DARK, 0.7f));
        ui.text(ui.tiny, s, x, y, Theme.withAlpha(PALE, 0.85f));
    }
}
