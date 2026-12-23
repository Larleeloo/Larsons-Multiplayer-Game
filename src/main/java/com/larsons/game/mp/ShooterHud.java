package com.larsons.game.mp;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.gfx.Font;
import com.larsons.game.gfx.PixelData;
import com.larsons.game.gfx.Texture;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Loot;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Site;
import com.larsons.game.shooter.Trail;
import com.larsons.game.ui.Glyphs;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What is written over the looter-shooter's picture while one plays: how the room and one's friends are, one's health, guns and
 * ammo, where the gun points and what a shot did, where the last monsters are, what a gun on the ground is like next to the one
 * in hand, and how long until a door takes everyone along. White on dark glass, as in the game's target picture. What covers
 * the picture is elsewhere ({@link ShooterPanels}).
 */
final class ShooterHud {

    static final float[] GLASS = Theme.rgb(18, 12, 18, 0.72f), WHITE = Theme.rgb(255, 255, 255, 1f), PALE = Theme.rgb(214, 219, 232, 1f),
            FAINT = Theme.rgb(166, 170, 188, 1f), CHOSEN = Theme.rgb(110, 214, 255, 1f), GOLD = Theme.rgb(255, 206, 92, 1f), DARK = Theme.rgb(0, 0, 0, 1f),
            STRUCK = Theme.rgb(255, 170, 120, 1f), RED = Theme.rgb(238, 84, 76, 1f), GREEN = Theme.rgb(128, 226, 150, 1f), AMBER = Theme.rgb(255, 176, 84, 1f),
            BLESSED = Theme.rgb(120, 255, 200, 1f);
    /** What a gun's colour says: red, green and blue, as they are written here. */
    static final float[][] CHANNEL = {Theme.rgb(255, 96, 84, 1f), Theme.rgb(110, 230, 110, 1f), Theme.rgb(98, 156, 255, 1f)};
    /** What there is more of behind a door. */
    static final float[][] MORE = {Theme.rgb(206, 132, 255, 1f), Theme.rgb(98, 192, 255, 1f), GOLD};
    /** Seconds a hit is marked in the middle, where one was hit from, a number over a monster, its health, and what one gained. */
    private static final double MARKED = 0.28, HURTS = 1.3, NUMBERS = 0.85, BARS = 2.6, GAINS = 1.6, NOTES = 3.6;
    /** How far off a name and a sign are still written, metres; and how many of the last monsters are pointed out. */
    private static final double NAMES = 90, SIGNS = 34;
    static final int LAST = 5;
    /** In a challenge: with less ammo than this the nearest boxes of it are pointed out, and so many of them. */
    private static final int SCARCE = 100, BOXES = 3;

    private final Ui ui;
    private final List<double[]> hurts = new ArrayList<>();
    private final Bvh.Hit hit = new Bvh.Hit();
    private final Trail.Spot spot = new Trail.Spot();
    private double marked, step, time;
    private boolean head, down;
    /** Dark, or red, toward the picture's edge. */
    private Texture edge;
    /** How plainly each of the room's signs is written now, 0 to 1: one that a nearer one covers fades out. */
    private double[] plain = {};
    /** What of each monster's health is left as this player's last hit found it, and how long ago that was. */
    private final double[] rest = new double[Arena.MONSTERS], since = new double[Arena.MONSTERS];

    private record Number(double x, double y, double z, String text, float[] colour, boolean large, double[] age) {}

    private final List<Number> numbers = new ArrayList<>();

    private record Note(String text, float[] colour, double[] age) {}

    private final List<Note> notes = new ArrayList<>();
    private int ammo, coins;
    private double gained = 9;
    /** The most monsters this room still had to be beaten, and how much of a hurry the health is shown to be in. */
    private int most;
    private double health = 100;
    private double titled;

    ShooterHud(Ui ui) {
        this.ui = ui;
        java.util.Arrays.fill(since, 9);
    }

    /** Another room: nothing of the last one is left to be told. */
    void enter(boolean titled) {
        hurts.clear();
        numbers.clear();
        notes.clear();
        java.util.Arrays.fill(since, 9);
        gained = 9;
        ammo = coins = 0;
        most = 0;
        marked = 0;
        this.titled = titled ? 3.4 : 0;
    }

    // ------------------------------------------------------------------------------------------------ what happens

    /** A shot or a shove of the player's has hit, by the host's word: {@code at}: where the monster stands; {@code tall}: how high its head is. */
    void hit(Play.Hit h, double[] at, double tall) {
        if (marked < MARKED * 0.5 || h.down()) {
            head = h.head();
            down = h.down();
        }
        marked = MARKED;
        rest[h.monster()] = h.left();
        since[h.monster()] = 0;
        if (numbers.size() < 40 && h.harm() > 0) {
            numbers.add(new Number(at[0] + (Math.random() - 0.5) * 0.5, at[1] + tall + 0.15, at[2] + (Math.random() - 0.5) * 0.5, String.valueOf(h.harm()), h.head() ? GOLD : h.down() ? STRUCK : WHITE,
                    h.head() || h.down(), new double[1]));
        }
    }

    /** One was hit by what came from (x, z). */
    void hurt(double x, double z) {
        if (hurts.size() < 8) hurts.add(new double[]{x, z, 0});
    }

    /** Ammo and coins have come in. */
    void gained(int ammo, int coins) {
        if (gained > GAINS) this.ammo = this.coins = 0;
        this.ammo += ammo;
        this.coins += coins;
        gained = 0;
    }

    /** Something everyone should know, for a few seconds. */
    void note(String text, float[] colour) {
        notes.add(new Note(text, colour, new double[1]));
        if (notes.size() > 4) notes.remove(0);
    }

    void update(double dt) {
        step = dt;
        time += dt;
        titled = Math.max(0, titled - dt);
        marked = Math.max(0, marked - dt);
        gained += dt;
        for (double[] h : hurts) h[2] += dt;
        hurts.removeIf(h -> h[2] > HURTS);
        for (Number n : numbers) n.age[0] += dt;
        numbers.removeIf(n -> n.age[0] > NUMBERS);
        for (Note n : notes) n.age[0] += dt;
        notes.removeIf(n -> n.age[0] > NOTES);
        for (int i = 0; i < since.length; i++) since[i] += dt;
    }

    void close() {
        if (edge != null) edge.close();
        edge = null;
    }

    // ------------------------------------------------------------------------------------------------ in the world

    /** Whether nothing stands between the camera and a place. */
    private boolean clear(Play play, Camera c, double x, double y, double z) {
        double dx = x - c.x, dy = y - c.y, dz = z - c.z, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return l < 0.3 || !play.room.ground().rays.hit((float) c.x, (float) c.y, (float) c.z, (float) (dx / l), (float) (dy / l), (float) (dz / l), (float) (l - 0.25), hit);
    }

    private static double far(Camera c, double x, double y, double z) {
        return Math.sqrt((x - c.x) * (x - c.x) + (y - c.y) * (y - c.y) + (z - c.z) * (z - c.z));
    }

    /** What is written at its own place in the room: signs, what is behind the doors, names, what a hit did, and which way to go. */
    void world(Play play, ShooterCast cast, Camera c, Session s, boolean names) {
        signs(play, c);
        doors(play, c);
        if (names) names(play, cast, c, s);
        monsters(play, c);
        ways(play, cast, c, s);
    }

    /** The signs that say what a place is there to try. */
    private void signs(Play play, Camera c) {
        float w = ui.width(), h = ui.height();
        List<Layout.Sign> signs = play.room.signs;
        if (plain.length != signs.size()) plain = new double[signs.size()];
        // the nearest first: what they cover is not written
        List<double[]> near = new ArrayList<>();
        for (int i = 0; i < plain.length; i++) {
            Layout.Sign g = signs.get(i);
            double d = far(c, g.x(), g.y(), g.z());
            float[] at = d > SIGNS || d < 1.2 ? null : c.project(g.x(), g.y(), g.z(), w, h);
            if (at == null || at[2] > 1 || at[0] < -200 || at[0] > w + 200 || !clear(play, c, g.x(), g.y(), g.z())) plain[i] = 0;
            else near.add(new double[]{d, i, at[0], at[1]});
        }
        near.sort((a, b) -> Double.compare(a[0], b[0]));
        List<float[]> taken = new ArrayList<>();
        for (double[] n : near) {
            int i = (int) n[1];
            String text = signs.get(i).text();
            Font f = n[0] < 14 ? ui.body : ui.small;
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
    }

    /** How a room is described at its door. */
    static String room(Site s) {
        return s.size().label + ", " + s.size().across + " m" + (s.foul() ? ", fog and mud" : "");
    }

    /** What is behind the doors that stand, and who waits at them. */
    private void doors(Play play, Camera c) {
        float w = ui.width(), h = ui.height();
        List<Door> doors = play.doors();
        for (int i = 0; i < doors.size(); i++) {
            Door d = doors.get(i);
            if (d.gate() == Run.UNPLACED) continue;
            Layout.Gate g = play.room.gates.get(d.gate());
            // (over the sign that hangs there; lower, the nearer one is, so that it stays in the picture)
            double x = g.x() + 0.4 * Math.sin(g.yaw()), z = g.z() + 0.4 * Math.cos(g.yaw()), y = g.y() + Math.min(4.1, 1.7 + 0.30 * Math.hypot(x - c.x, z - c.z)), far = far(c, x, y, z);
            float[] at = far > 60 ? null : c.project(x, y, z, w, h);
            if (at == null || at[2] > 1 || !clear(play, c, x, g.y() + 1.7, z)) continue;
            boolean near = far < 22;
            Font f = near ? ui.body : ui.small;
            String more = d.says(), room = room(d.to());
            float mw = f.width(more), rw = near ? ui.small.width(room) : 0, tw = Math.max(mw, rw) + 28, th = near ? 54 : 26, px = at[0] - tw / 2, py = at[1] - th / 2;
            // (where one aims it does not stand in the way)
            float beside = Math.max(Math.abs(at[0] - w / 2) / (tw / 2 + 16), Math.abs(at[1] - h / 2) / (th / 2 + 16));
            float a = (float) (Math.min(1, (60 - far) / 12) * Math.clamp((beside - 0.8) / 0.5, 0.25, 1));
            int waits = play.waiting(i);
            ui.rounded(px, py, tw, th, 8, Theme.withAlpha(GLASS, 0.80f * a));
            ui.rounded(px, py, 4, th, 2, Theme.withAlpha(MORE[d.more()], a));
            ui.text(f, more, at[0] - mw / 2 + 2, py + 5, Theme.withAlpha(MORE[d.more()], a));
            if (near) ui.text(ui.small, room, at[0] - rw / 2 + 2, py + 30, Theme.withAlpha(PALE, a));
            for (int k = 0; k < waits; k++) ui.disc(at[0] + (k - (waits - 1) / 2f) * 13, py + th + 9, 4.5f, Theme.withAlpha(GREEN, a));
        }
        double[] at = play.shrine();
        if (at == null) return;
        double far = far(c, at[0], at[1] + 2, at[2]);
        float[] p = far > 60 ? null : c.project(at[0], at[1] + 2.1, at[2], w, h);
        if (p == null || p[2] > 1 || !clear(play, c, at[0], at[1] + 1.8, at[2])) return;
        String say = "Save point: send things home";
        float tw = ui.small.width(say) + 22;
        ui.rounded(p[0] - tw / 2, p[1] - 13, tw, 26, 7, GLASS);
        ui.text(ui.small, say, p[0] - tw / 2 + 11, p[1] - 8, BLESSED);
    }

    /** The others' names over their heads. */
    private void names(Play play, ShooterCast cast, Camera c, Session s) {
        float w = ui.width(), h = ui.height();
        for (int i = 0; i < Arena.SEATS; i++) {
            double[] p = cast.head(i);
            Session.Person who = p == null ? null : s.inPlace(i);
            if (who == null || play.stat(i).state == Arena.DOWN) continue;
            double d = far(c, p[0], p[1], p[2]);
            if (d > NAMES) continue;
            float[] at = c.project(p[0], p[1] + 0.22 + d * 0.004, p[2], w, h);
            if (at == null || at[2] > 1 || !clear(play, c, p[0], p[1] - 0.15, p[2])) continue;
            float a = (float) Math.max(0.35, Math.min(1, 1.5 - d / 45)), nw = Plates.width(ui.small, who.name);
            Plates.draw(ui, ui.small, who.name, Plates.of(who.look), at[0] - nw / 2, at[1] - 22, nw, 22, a, WHITE);
        }
    }

    /** What the player's hits did: a number that rises and fades, and for a while how much of a monster's health is left. */
    private void monsters(Play play, Camera c) {
        float w = ui.width(), h = ui.height();
        for (int i = 0; i < since.length; i++) {
            if (since[i] > BARS || !play.monster(i, spot) || Monster.state(spot.is) == Monster.DOWN) continue;
            Monster.Kind k = Monster.kind(spot.is);
            float[] at = c.project(spot.x, spot.y + k.tall + 0.24, spot.z, w, h);
            if (at == null || at[2] > 1) continue;
            float a = (float) Math.min(1, (BARS - since[i]) / 0.5), bw = (float) Math.max(26, Math.min(74, 420 / Math.max(3, far(c, spot.x, spot.y, spot.z)))), x = at[0] - bw / 2;
            ui.rect(x - 1.5f, at[1] - 1.5f, bw + 3, 7, Theme.withAlpha(DARK, 0.62f * a));
            ui.rect(x, at[1], (float) (bw * Math.max(0.02, rest[i])), 4, Theme.withAlpha(AMBER, a));
        }
        for (Number n : numbers) {
            double t = n.age[0] / NUMBERS;
            float[] at = c.project(n.x, n.y + 0.55 * Math.sqrt(t), n.z, w, h);
            if (at == null || at[2] > 1) continue;
            Font f = n.large ? ui.large : ui.body;
            float a = (float) Math.min(1, (1 - t) * 2.5), tw = f.width(n.text);
            ui.text(f, n.text, at[0] - tw / 2 + 1.2f, at[1] - f.lineHeight() / 2 + 1.2f, Theme.withAlpha(DARK, 0.75f * a));
            ui.text(f, n.text, at[0] - tw / 2, at[1] - f.lineHeight() / 2, Theme.withAlpha(n.colour, a));
        }
    }

    /** Which way it is to what matters just now: a friend who is down, the last few monsters, the doors, the shrine. */
    private void ways(Play play, ShooterCast cast, Camera c, Session s) {
        for (int i = 0; i < Arena.SEATS; i++) {
            Pack.Stat t = play.stat(i);
            double[] p = i == play.number || !t.there || t.state != Arena.DOWN ? null : cast.head(i);
            if (p == null) continue;
            Session.Person who = s.inPlace(i);
            float[] at = way(c, p[0], p[1] + 0.35, p[2], RED, true);
            // a cross in a ring that runs out
            ui.disc(at[0], at[1], 15, Theme.withAlpha(GLASS, 0.85f));
            ui.arc(at[0], at[1], 13.5f, 3, 0, 2 * Math.PI * Math.min(1, t.left * Motion.RATE / Arena.DOWN_FOR), RED);
            if (t.helped > 0) ui.arc(at[0], at[1], 13.5f, 3, 0, 2 * Math.PI * Math.min(1, t.helped), GREEN);
            ui.rect(at[0] - 2, at[1] - 7, 4, 14, WHITE);
            ui.rect(at[0] - 7, at[1] - 2, 14, 4, WHITE);
            String say = (who == null ? "" : who.name + "  ") + (int) Math.ceil(t.left) + " s";
            float tw = ui.small.width(say);
            shadowed(ui.small, say, at[0] - tw / 2, at[1] + 18, PALE);
        }
        if (play.phase() == Arena.FIGHT && play.left() <= LAST && play.left() > 0) {
            for (int i = 0; i < Arena.MONSTERS; i++) {
                if (!play.monster(i, spot) || Monster.state(spot.is) == Monster.DOWN) continue;
                Monster.Kind k = Monster.kind(spot.is);
                float[] at = way(c, spot.x, spot.y + k.tall + 0.55, spot.z, AMBER, false);
                if (at[2] == 0) ui.diamond(at[0], at[1], 6, Theme.withAlpha(AMBER, clear(play, c, spot.x, spot.y + k.tall * 0.7, spot.z) ? 0.9f : 0.55f));
            }
        }
        if (play.place.challenge() && play.stands() && play.now().ammo < SCARCE) boxes(play, c);
        if (play.phase() != Arena.CLEAR) return;
        for (Door d : play.doors()) {
            if (d.gate() == Run.UNPLACED) continue;
            Layout.Gate g = play.room.gates.get(d.gate());
            double y = g.y() + 1.9;
            float[] at = way(c, g.x(), y, g.z(), MORE[d.more()], false);
            if (at[2] == 0 && far(c, g.x(), y, g.z()) > 60) ui.diamond(at[0], at[1], 6, MORE[d.more()]);
        }
        double[] at = play.shrine();
        if (at != null) way(c, at[0], at[1] + 1.6, at[2], BLESSED, false);
    }

    /** Where the nearest boxes of ammo are, and how far off. */
    private void boxes(Play play, Camera c) {
        Body b = play.now();
        double least = 0;
        for (int n = 0; n < BOXES; n++) {
            // (the next nearest after the last one)
            Loot next = null;
            double most = 1e9;
            for (int i = 0; i < Arena.THINGS; i++) {
                Loot l = play.loot(i);
                double d = l == null || !l.box() ? 0 : far(c, l.x(), l.y(), l.z());
                if (d <= least || d >= most) continue;
                most = d;
                next = l;
            }
            if (next == null) return;
            least = most;
            float[] at = way(c, next.x(), next.y() + 0.85, next.z(), MORE[Door.AMMO], true);
            float a = at[2] == 1 || clear(play, c, next.x(), next.y() + 0.4, next.z()) ? 0.95f : 0.6f;
            cartridges(at[0] - 9, at[1] - 8, Theme.withAlpha(MORE[Door.AMMO], a));
            String say = (int) Math.round(Math.hypot(next.x() - b.x, next.z() - b.z)) + " m";
            shadowed(ui.small, say, at[0] - ui.small.width(say) / 2, at[1] + 11, Theme.withAlpha(PALE, a));
        }
    }

    /** Three cartridges in a row, their sign for ammo. */
    private void cartridges(float x, float y, float[] c) {
        for (int i = 0; i < 3; i++) ui.rounded(x + i * 6.5f, y, 4.5f, 15, 2, c);
    }

    /**
     * Where (x, y, z) is on the picture, {x, y, 0}; out of sight, an arrow at the picture's edge toward it, and where that is,
     * {x, y, 1}; {@code room}: leave some for what is written there.
     */
    private float[] way(Camera c, double x, double y, double z, float[] colour, boolean room) {
        float w = ui.width(), h = ui.height(), cx = w / 2, cy = h / 2;
        float[] at = c.project(x, y, z, w, h);
        if (at != null && at[2] <= 1 && at[0] > 30 && at[0] < w - 30 && at[1] > 40 && at[1] < h - 60) return new float[]{at[0], at[1], 0};
        // round the middle, as on a compass: straight ahead is up
        double rel = Math.IEEEremainder(Math.atan2(x - c.x, z - c.z) - c.yaw, 2 * Math.PI), sx = -Math.sin(rel), sy = -Math.cos(rel);
        float rx = Math.min(w * 0.36f, h * 0.62f), ry = h * 0.34f, ax = (float) (cx + sx * rx), ay = (float) (cy + sy * ry);
        double l = Math.hypot(sx * rx, sy * ry), dx = sx * rx / l, dy = sy * ry / l;
        double out = room ? 26 : 10;
        float tx = (float) (ax + dx * (out + 9)), ty = (float) (ay + dy * (out + 9));
        for (int i = 1; i >= 0; i--) {
            float[] k = i == 1 ? Theme.withAlpha(DARK, 0.5f) : colour;
            float thick = i == 1 ? 6 : 3;
            ui.line(tx, ty, (float) (tx - dx * 10 - dy * 8), (float) (ty - dy * 10 + dx * 8), thick, k);
            ui.line(tx, ty, (float) (tx - dx * 10 + dy * 8), (float) (ty - dy * 10 - dx * 8), thick, k);
        }
        return new float[]{ax, ay, 1};
    }

    private void shadowed(Font f, String text, float x, float y, float[] c) {
        ui.text(f, text, x + 1, y + 1, Theme.withAlpha(DARK, 0.75f * c[3]));
        ui.text(f, text, x, y, c);
    }

    // ------------------------------------------------------------------------------------------------ where the gun points

    /**
     * The middle of the picture. {@code tanY}: how much of the world half the picture's height is, a metre off.
     */
    void middle(Body b, double yaw, double tanY) {
        float w = ui.width(), h = ui.height(), cx = w / 2, cy = h / 2;
        Gun g = b.held();
        double aim = b.aim(), stray = g.spread * (g.kind.pellets > 1 ? 1 : 1 - 0.4 * aim);
        // (one with a charge of shot keeps its ring at the eye too: it is where the pellets go)
        float a = (float) ((g.kind.pellets > 1 ? 1 - 0.45 * aim : Math.max(0, Math.min(1, (1 - aim) * 1.6 - 0.35)))
                * (b.climb > 0 || Hands.shoving(b) || b.change > 0 || b.reload > 0 ? 0.35 : 1));
        if (a > 0.02 && !b.down) {
            // as wide as its shots stray
            float gap = (float) Math.max(4, Math.tan(Math.toRadians(stray)) / tanY * h / 2), l = 9;
            for (int i = 0; i < 4; i++) {
                float dx = i == 0 ? 1 : i == 1 ? -1 : 0, dy = i == 2 ? 1 : i == 3 ? -1 : 0;
                ui.line(cx + dx * (gap - 1), cy + dy * (gap - 1), cx + dx * (gap + l + 1), cy + dy * (gap + l + 1), 4, Theme.withAlpha(DARK, 0.35f * a));
                ui.line(cx + dx * gap, cy + dy * gap, cx + dx * (gap + l), cy + dy * (gap + l), 2, Theme.withAlpha(WHITE, 0.92f * a));
            }
            ui.disc(cx, cy, 2.2f, Theme.withAlpha(DARK, 0.4f * a));
            ui.disc(cx, cy, 1.4f, Theme.withAlpha(WHITE, 0.9f * a));
        }
        if (b.reload > 0) {
            double t = 1 - b.reload / (double) g.reloads();
            ui.arc(cx, cy, 25, 5, 0, 2 * Math.PI, Theme.withAlpha(DARK, 0.35f));
            ui.arc(cx, cy, 25, 3, 0, 2 * Math.PI * t, Theme.withAlpha(WHITE, 0.9f));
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

    /** The picture's edge turns red as one is hurt and dark as one is down. {@code how}: how one is; {@code dark}: 0 to 1. */
    void edge(double how, boolean isDown) {
        double red = isDown ? 0.20 : how < 35 ? (1 - how / 35) * (0.42 + 0.10 * Math.sin(time * 4.4)) : 0;
        for (double[] h : hurts) red = Math.max(red, 0.40 * (1 - h[2] / 0.45));
        if (red <= 0.01 && !isDown) return;
        if (edge == null) {
            int n = 256;
            int[] argb = new int[n * n];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    double u = Math.abs((x + 0.5) / n * 2 - 1), v = Math.abs((y + 0.5) / n * 2 - 1), r = Math.pow(Math.pow(u, 3) + Math.pow(v, 3), 1 / 3.0);
                    double k = Math.max(0, Math.min(1, (r - 0.42) / 0.62));
                    argb[y * n + x] = (int) Math.round(255 * k * k * (3 - 2 * k)) << 24 | 0xFFFFFF;
                }
            }
            edge = Texture.upload(PixelData.of(argb, n, n), false);
        }
        if (isDown) ui.image(edge, 0, 0, ui.width(), ui.height(), new float[]{0.02f, 0.015f, 0.03f, 0.85f});
        ui.image(edge, 0, 0, ui.width(), ui.height(), new float[]{0.62f, 0.04f, 0.03f, (float) red});
    }

    // ------------------------------------------------------------------------------------------------ round the edge

    private void glass(float x, float y, float w, float h) {
        ui.rounded(x, y, w, h, 8, GLASS);
    }

    static String count(long n) {
        return String.format(Locale.US, "%,d", n);
    }

    /** The room and how it goes, the others and how they are, the score and the coins. {@code waits}: the run is in this room, and one is not in it (0: one is). */
    void corners(Play play, Session s, int waits) {
        float w = ui.width(), x = 20, y = 18;
        int phase = play.phase(), left = play.left();
        most = Math.max(most, left);
        boolean gate = play.place.number() == 0;
        String name = gate ? "Gatehouse" : "Room " + play.place.number(), size = gate ? "" : play.place.site().size().label;
        String state = switch (phase) {
            case Arena.FIGHT -> left + " left";
            case Arena.CLEAR -> "Cleared";
            case Arena.LOST -> "Lost";
            default -> "";
        };
        // (as wide as its longest line will be in this room)
        float nw = ui.large.width(name), pw = Math.max(246, 54 + nw + ui.small.width(size) + Math.max(ui.body.width("Cleared"), ui.body.width(most + " left")));
        glass(x, y, pw, gate ? 42 : 60);
        ui.text(ui.large, name, x + 14, y + 7, WHITE);
        if (!size.isEmpty()) ui.text(ui.small, size, x + 22 + nw, y + 14, FAINT);
        if (!state.isEmpty()) ui.text(ui.body, state, x + pw - 14 - ui.body.width(state), y + 11, phase == Arena.CLEAR ? GREEN : AMBER);
        if (!gate) {
            double done = phase == Arena.CLEAR ? 1 : most == 0 ? 0 : 1 - left / (double) most;
            bar(x + 14, y + 43, pw - 28, 6, done, phase == Arena.CLEAR ? GREEN : AMBER);
        }
        y += (gate ? 42 : 60) + 8;
        // the others
        int n = 0;
        for (int i = 0; i < Arena.SEATS; i++) if (i != play.number && play.stat(i).there) n++;
        float each = n > 9 ? 20 : 26;
        for (int i = 0; i < Arena.SEATS; i++) {
            Pack.Stat t = play.stat(i);
            if (i == play.number || !t.there) continue;
            Session.Person who = s.inPlace(i);
            mate(x, y, who == null ? "Player " + (i + 1) : who.name, t, each - 4);
            y += each;
        }
        // what it has come to
        Pack.Stat me = play.stat(play.number);
        boolean hard = play.place.challenge();
        String[] names = {"Score", "Coins", "Challenge"}, values = {count(me.score), count(me.coins), "\u00d7 " + Arena.CHALLENGE};
        float rw = 158, rx = w - 20 - rw;
        glass(rx, 18, rw, hard ? 78 : 56);
        for (int i = 0; i < (hard ? 3 : 2); i++) {
            float ry = 24 + i * 22;
            ui.text(ui.small, names[i], rx + 14, ry + 1, i == 2 ? AMBER : FAINT);
            ui.text(ui.body, values[i], rx + rw - 14 - ui.body.width(values[i]), ry - 2, i == 1 ? GOLD : i == 2 ? AMBER : WHITE);
        }
        if (waits > 0) top("The others are in room " + waits + ": you join them at their next door", 18);
    }

    private void bar(float x, float y, float w, float h, double full, float[] c) {
        ui.rounded(x, y, w, h, h / 2, Theme.withAlpha(PALE, 0.20f));
        if (full > 0.01) ui.rounded(x, y, (float) Math.max(h, w * Math.min(1, full)), h, h / 2, c);
    }

    private void mate(float x, float y, String name, Pack.Stat t, float h) {
        ui.rounded(x, y, 178, h, 6, Theme.withAlpha(GLASS, 0.62f));
        boolean isDown = t.state == Arena.DOWN, out = t.state == Arena.OUT || t.state == Arena.AWAY;
        float ty = y + (h - ui.small.lineHeight()) / 2;
        ui.text(ui.small, Ui.fit(ui.small, name, isDown || out ? 96 : 84), x + 10, ty, isDown ? RED : out ? FAINT : WHITE);
        if (isDown || out) {
            String say = isDown ? "down " + (int) Math.ceil(t.left) + " s" : t.state == Arena.AWAY ? "coming" : "out";
            ui.text(ui.small, say, x + 168 - ui.small.width(say), ty, isDown ? RED : FAINT);
        } else {
            bar(x + 98, y + h / 2 - 2.5f, 70, 5, t.health / 100.0, t.health > 60 ? GREEN : t.health > 30 ? GOLD : RED);
        }
    }

    /** One's health. */
    void health(Play play) {
        Pack.Stat me = play.stat(play.number);
        double is = me.there ? me.health : 100;
        // (what is lost runs out behind it)
        health = is > health ? is : health + (is - health) * Math.min(1, step * 4);
        float w = 250, h = 58, x = 20, y = ui.height() - 20 - h;
        glass(x, y, w, h);
        String n = String.valueOf((int) Math.ceil(is));
        float[] c = is > 30 ? RED : Theme.withAlpha(RED, (float) (0.75 + 0.25 * Math.sin(time * 6)));
        ui.text(ui.large, n, x + 14, y + 8, is > 30 ? WHITE : RED);
        ui.text(ui.tiny, "health", x + 14, y + 36, FAINT);
        float bx = x + 68, bw = w - 82, by = y + 21, bh = 16;
        ui.rounded(bx, by, bw, bh, 5, Theme.withAlpha(PALE, 0.18f));
        if (health > is + 0.5) ui.rounded(bx, by, (float) Math.max(10, bw * health / 100), bh, 5, Theme.withAlpha(STRUCK, 0.75f));
        if (is > 0) ui.rounded(bx, by, (float) Math.max(10, bw * is / 100), bh, 5, c);
        for (int i = 1; i < 4; i++) ui.rect(bx + bw * i / 4 - 0.75f, by, 1.5f, bh, Theme.withAlpha(DARK, 0.55f));
    }

    /** The colour of a gun as it is written here: a dull one a little brighter than it is, so that it shows on dark glass. */
    static float[] colour(int rgb) {
        float[] c = Theme.hex(rgb, 1);
        for (int i = 0; i < 3; i++) c[i] += (1 - c[i]) * 0.14f;
        return c;
    }

    /** What a gun of this kind looks like, in a box so wide and half as high, its muzzle to the left. */
    static void icon(Ui ui, Gun.Kind kind, float x, float y, float w, float[] c) {
        float u = w / 100;
        if (kind == Gun.Kind.PISTOL) {
            ui.rounded(x + 20 * u, y + 9 * u, 60 * u, 12 * u, 1.5f * u, c);
            ui.rect(x + 23 * u, y + 20 * u, 50 * u, 5 * u, c);
            ui.line(x + 68 * u, y + 20 * u, x + 75 * u, y + 44 * u, 14 * u, c);
            ui.line(x + 47 * u, y + 25 * u, x + 49 * u, y + 33 * u, 2.4f * u, c);
            ui.line(x + 48 * u, y + 32.5f * u, x + 64 * u, y + 32.5f * u, 2.4f * u, c);
        } else {
            ui.rect(x + 3 * u, y + 13 * u, 66 * u, 5 * u, c);
            ui.rect(x + 9 * u, y + 20 * u, 48 * u, 4 * u, c);
            ui.rounded(x + 22 * u, y + 18 * u, 21 * u, 9 * u, 1.5f * u, c);
            ui.rounded(x + 52 * u, y + 11 * u, 26 * u, 15 * u, 2 * u, c);
            ui.line(x + 74 * u, y + 19 * u, x + 97 * u, y + 27 * u, 11 * u, c);
            ui.line(x + 71 * u, y + 24 * u, x + 77 * u, y + 40 * u, 8 * u, c);
        }
    }

    /** The guns one carries, what is in the one in hand, and the ammo in one's pockets. */
    void guns(Play play, Input in) {
        Body b = play.now();
        float sw = 84, sh = 40, w = sw * Hands.GUNS + 8 * (Hands.GUNS - 1) + 24, h = 112, x = ui.width() - 20 - w, y = ui.height() - 20 - h;
        glass(x, y, w, h);
        for (int i = 0; i < Hands.GUNS; i++) {
            float sx = x + 12 + i * (sw + 8), sy = y + 12;
            boolean on = i == b.gun;
            Gun g = b.guns[i];
            float[] c = g == null ? FAINT : colour(g.rgb());
            ui.rounded(sx, sy, sw, sh, 6, on ? c : Theme.withAlpha(PALE, 0.10f));
            if (on) ui.rounded(sx + 2, sy + 2, sw - 4, sh - 4, 5, Theme.rgb(26, 22, 30, 1f));
            if (!in.usingPad()) ui.text(ui.tiny, String.valueOf(i + 1), sx + 6, sy + 3, on ? WHITE : FAINT);
            if (g != null) icon(ui, g.kind, sx + 14, sy + 6, sw - 26, on ? c : Theme.withAlpha(c, 0.80f));
        }
        Gun g = b.held();
        int is = b.loaded[b.gun];
        boolean low = is * 4 <= g.magazine, none = b.ammo < g.kind.ammo;
        String n = String.valueOf(is), of = " / " + g.magazine;
        float ty = y + 58;
        ui.text(ui.title, n, x + 12, ty - 12, b.reload > 0 ? FAINT : is == 0 ? RED : low ? AMBER : WHITE);
        ui.text(ui.body, of, x + 14 + ui.title.width(n), ty + 16, FAINT);
        String per = g.kind.ammo == 1 ? "1 ammo a shot" : g.kind.ammo + " ammo a shot", all = String.valueOf(b.ammo);
        float aw = ui.large.width(all);
        ui.text(ui.large, all, x + w - 14 - aw, ty + 2, none ? RED : b.ammo < 60 ? AMBER : PALE);
        cartridges(x + w - 14 - aw - 26, ty + 8, Theme.withAlpha(none ? RED : GOLD, 0.9f));
        ui.text(ui.tiny, per, x + w - 14 - ui.tiny.width(per), ty + 32, FAINT);
        if (gained < GAINS && (ammo > 0 || coins > 0)) {
            float a = (float) Math.min(1, (GAINS - gained) * 2.5), gy = y - 26 - (float) (6 * Math.min(1, gained * 4));
            String gun = ammo > 0 ? "+" + ammo + " ammo" : "", coin = coins > 0 ? "+" + coins + (coins == 1 ? " coin" : " coins") : "";
            float cw = ui.body.width(coin), gx = x + w - 6 - cw;
            if (coins > 0) shadowed(ui.body, coin, gx, gy, Theme.withAlpha(GOLD, a));
            if (ammo > 0) shadowed(ui.body, gun, gx - ui.body.width(gun) - (coins > 0 ? 14 : -cw), gy, Theme.withAlpha(PALE, a));
        }
    }

    /** The dash and the shove: whether each is ready. */
    void ready(Body b, Input in) {
        double shove = 1 - b.shove / (double) Hands.SHOVE_EVERY;
        boolean air = !b.ground && b.climb == 0;
        float w = 112, h = 34, gap = 8, x = ui.width() / 2f - w - gap / 2, y = ui.height() - 20 - h;
        pill(x, y, w, h, "Dash", in, Action.SHOOTER_JUMP, air ? b.dashes > 0 ? 1 : 0 : 1, air && b.dashes > 0);
        pill(x + w + gap, y, w, h, "Shove", in, Action.SHOOTER_SHOVE, shove, false);
    }

    private void pill(float x, float y, float w, float h, String name, Input in, Action a, double ready, boolean now) {
        ui.rounded(x, y, w, h, 8, Theme.withAlpha(GLASS, 0.6f));
        float[] c = ready >= 1 ? WHITE : FAINT;
        float gw = Glyphs.width(ui, in, a, 19), tw = ui.small.width(name), at = x + (w - gw - 7 - tw) / 2;
        Glyphs.draw(ui, in, a, at, y + 5, 19);
        ui.text(ui.small, name, at + gw + 7, y + 6, now ? CHOSEN : c);
        ui.rounded(x + 10, y + h - 6, w - 20, 3, 1.5f, Theme.withAlpha(PALE, 0.18f));
        if (ready > 0.02) ui.rounded(x + 10, y + h - 6, (float) ((w - 20) * Math.min(1, ready)), 3, 1.5f, ready >= 1 ? CHOSEN : PALE);
    }

    // ------------------------------------------------------------------------------------------------ what to do now

    /** A line in the lower middle that says what a button does here; {@code hold}: it is to be held; {@code done}: how far that has got (less than 0: no matter). */
    void prompt(Input in, String text, boolean hold, double done, float[] colour) {
        // (on a controller the button that reloads is held for it)
        Action a = ShooterScreen.oneButton(in) ? Action.SHOOTER_RELOAD : Action.SHOOTER_USE;
        String say = (hold || a == Action.SHOOTER_RELOAD ? "hold: " : "") + text;
        float gw = Glyphs.width(ui, in, a, 26), tw = ui.body.width(say), w = gw + tw + 38, h = done >= 0 ? 52 : 42, x = (ui.width() - w) / 2, y = ui.height() * 0.66f;
        glass(x, y, w, h);
        Glyphs.draw(ui, in, a, x + 14, y + 8, 26);
        ui.text(ui.body, say, x + 24 + gw, y + 10, colour);
        if (done >= 0) bar(x + 14, y + 40, w - 28, 5, done, GREEN);
    }

    /** A line in the lower middle that is only there to be known. */
    void say(String text, String more, float[] colour, double done) {
        float tw = Math.max(ui.large.width(text), ui.small.width(more)), w = tw + 44, h = (more.isEmpty() ? 44 : 66) + (done >= 0 ? 12 : 0), x = (ui.width() - w) / 2, y = ui.height() * 0.66f;
        glass(x, y, w, h);
        ui.textCentered(ui.large, text, ui.width() / 2f, y + 9, colour);
        if (!more.isEmpty()) ui.textCentered(ui.small, more, ui.width() / 2f, y + 40, PALE);
        if (done >= 0) bar(x + 14, y + h - 14, w - 28, 6, done, GREEN);
    }

    /** A line at the top, {@code y} from it; how high it is. */
    float top(String text, float y) {
        float tw = ui.body.width(text) + 32;
        glass((ui.width() - tw) / 2, y, tw, 36);
        ui.text(ui.body, text, (ui.width() - tw) / 2 + 16, y + 7, PALE);
        return 44;
    }

    /** What is noted for everyone, one under the other, below the top. */
    void notes(float y) {
        for (Note n : notes) {
            float a = (float) Math.min(1, Math.min(n.age[0] * 5, (NOTES - n.age[0]) * 2)), tw = ui.body.width(n.text) + 30;
            ui.rounded((ui.width() - tw) / 2, y, tw, 32, 8, Theme.withAlpha(GLASS, 0.72f * a));
            ui.text(ui.body, n.text, (ui.width() - tw) / 2 + 15, y + 5, Theme.withAlpha(n.colour, a));
            y += 38;
        }
    }

    /** That a door takes everyone along, in how many seconds, and what is behind it; how high that is (0: none does). */
    float leaving(Play play) {
        int to = play.goingTo();
        if (to < 0 || to >= play.doors().size()) return 0;
        Door d = play.doors().get(to);
        String n = String.valueOf((int) Math.ceil(play.going())), say = "through the door: " + d.says().toLowerCase(Locale.ROOT) + ", " + room(d.to()).toLowerCase(Locale.ROOT);
        float nw = ui.title.width(n), sw = ui.body.width(say), w = nw + sw + 58, h = 74, x = (ui.width() - w) / 2, y = 18;
        glass(x, y, w, h);
        ui.text(ui.title, n, x + 20, y + 2, MORE[d.more()]);
        ui.text(ui.body, say, x + 38 + nw, y + 14, WHITE);
        ui.text(ui.small, "Everyone goes. Step away from it to stop it.", x + 38 + nw, y + 40, FAINT);
        return h + 8;
    }

    /** Which room this is, for a moment after one has come into it. */
    void title(Play play, int more) {
        if (titled <= 0) return;
        float a = (float) Math.min(1, Math.min(titled / 0.8, (3.4 - titled) / 0.35)), cx = ui.width() / 2f, y = ui.height() * 0.24f;
        Site is = play.place.site();
        String name = "Room " + play.place.number(), what = room(is) + (more >= 0 ? "  \u00b7  " + new Door(0, is, more).says().toLowerCase(Locale.ROOT) : "");
        ui.textCentered(ui.title, name, cx + 2, y + 2, Theme.withAlpha(DARK, 0.7f * a));
        ui.textCentered(ui.title, name, cx, y, Theme.withAlpha(WHITE, a));
        ui.textCentered(ui.body, what, cx + 1, y + 69, Theme.withAlpha(DARK, 0.7f * a));
        ui.textCentered(ui.body, what, cx, y + 68, Theme.withAlpha(more >= 0 ? MORE[more] : PALE, a));
    }

    // ---- a gun that lies there, next to one's own

    /** One line of a gun: what it is, as it is written, and how it compares, + better. */
    private record Line(int channel, String name, String value, double better) {}

    private static List<Line> lines(Gun g, Gun than) {
        List<Line> l = new ArrayList<>();
        String each = String.format(Locale.US, g.damage < 20 ? "%.1f" : "%.0f", g.damage) + (g.kind.pellets > 1 ? " \u00d7 " + g.kind.pellets : "");
        l.add(new Line(0, "Damage", each, g.damage * g.kind.pellets - than.damage * than.kind.pellets));
        l.add(new Line(0, "Shots a second", String.format(Locale.US, "%.1f", g.rate), g.rate - than.rate));
        l.add(new Line(1, "Spread", String.format(Locale.US, "%.1f\u00b0", g.spread), than.spread - g.spread));
        l.add(new Line(1, "Kick", String.format(Locale.US, "%.1f\u00b0", g.kick), than.kick - g.kick));
        l.add(new Line(2, "Handling", String.format(Locale.US, "%.2f s", g.raise()), than.raise() - g.raise()));
        l.add(new Line(2, "Reload", String.format(Locale.US, "%.1f s", g.reload), than.reload - g.reload));
        l.add(new Line(2, "Magazine", String.valueOf(g.magazine), g.magazine - than.magazine));
        return l;
    }

    /** The one of a player's guns another is to be compared with: the best of its kind they carry, else the one in hand. */
    static Gun rival(Body b, Gun g) {
        Gun best = null;
        for (Gun o : b.guns) if (o != null && o.kind == g.kind && (best == null || o.worth() > best.worth())) best = o;
        return best == null ? b.held() : best;
    }

    static final float CARD_WIDE = 226, CARD_HIGH = 218;

    /** All there is to say of {@code g}, and how it compares with {@code than} (null: with nothing). */
    void card(Gun g, Gun than, float x, float y) {
        float[] c = colour(g.rgb());
        float w = CARD_WIDE, h = CARD_HIGH;
        ui.rounded(x, y, w, h, 9, c);
        ui.rounded(x + 1.6f, y + 1.6f, w - 3.2f, h - 3.2f, 8, Theme.rgb(18, 12, 18, 0.93f));
        ui.rounded(x + 11, y + 11, 20, 20, 4, c);
        ui.text(ui.body, Ui.fit(ui.body, g.name(), w - 50), x + 39, y + 9, WHITE);
        String worth = String.format(Locale.US, "%.0f", g.worth());
        float ly = y + 38;
        ui.text(ui.small, "Damage a second", x + 12, ly, PALE);
        value(worth, than == null ? 0 : g.worth() - than.worth(), x + w - 12, ly);
        ly += 23;
        ui.rect(x + 12, ly - 3, w - 24, 1, Theme.withAlpha(PALE, 0.18f));
        for (Line l : lines(g, than == null ? g : than)) {
            ui.rect(x + 12, ly + 3, 3, 13, CHANNEL[l.channel]);
            ui.text(ui.small, l.name, x + 21, ly, PALE);
            value(l.value, than == null ? 0 : l.better, x + w - 12, ly);
            ly += 21;
        }
    }

    private void value(String v, double better, float right, float y) {
        ui.text(ui.small, v, right - 16 - ui.small.width(v), y, WHITE);
        if (Math.abs(better) < 0.05 && !(Math.abs(better) > 0.008 && v.endsWith("s"))) return;
        float s = better > 0 ? -1 : 1, cx = right - 5, cy = y + 9;
        float[] c = better > 0 ? GREEN : RED;
        // (an arrow head, line by line)
        for (int i = 0; i < 7; i++) ui.rect(cx - i * 0.75f - 0.4f, cy + s * (3.5f - i), i * 1.5f + 0.8f, 1.05f, c);
    }

    /** The gun one could take now: its card, a line to it, and what taking it does. */
    void found(Play play, Camera c, Loot l, Input in) {
        Body b = play.now();
        float w = ui.width(), h = ui.height(), x = Math.min(w - CARD_WIDE - 22, w / 2 + Math.max(150, w * 0.17f)), y = h * 0.24f;
        float[] at = c.project(l.x(), l.y() + 0.8, l.z(), w, h), k = colour(l.gun().rgb());
        if (at != null && at[2] <= 1 && at[0] < x - 10) ui.line(x, y + CARD_HIGH * 0.7f, at[0], at[1], 1.6f, Theme.withAlpha(k, 0.8f));
        Gun than = rival(b, l.gun());
        card(l.gun(), than, x, y);
        String next = "next to your " + than.name().toLowerCase(Locale.ROOT);
        float nw = ui.tiny.width(next) + 18;
        ui.rounded(x, y + CARD_HIGH + 5, nw, 19, 6, GLASS);
        ui.text(ui.tiny, next, x + 9, y + CARD_HIGH + 7, FAINT);
        boolean full = true;
        for (Gun g : b.guns) full &= g != null;
        prompt(in, full ? "take it, and leave your " + b.held().name().toLowerCase(Locale.ROOT) + " here" : "take it", false, -1, WHITE);
    }

    /** Along the foot: which keys do what. */
    void keys(Input in) {
        String d = "  \u00b7  ";
        String s = in.label(Action.SHOOTER_SPRINT) + " sprint" + d + in.label(Action.SHOOTER_JUMP) + " jump, climb, dash in the air" + d + in.label(Action.SHOOTER_CROUCH) + " crouch, slide in a sprint" + d
                + (in.usingPad() ? in.label(Action.SHOOTER_NEXT) + " other gun" + d : "") + in.label(Action.SHOOTER_RELOAD) + " reload" + d + "hold " + in.label(Action.SHOOTER_ORBIT) + " look at yourself" + d
                + (in.usingPad() ? "" : in.label(Action.CHAT) + " chat" + d) + in.label(Action.PAUSE) + " settings, leave";
        s = Ui.fit(ui.tiny, s, ui.width() - 40);
        float w = ui.tiny.width(s), x = (ui.width() - w) / 2, y = ui.height() - 17;
        ui.text(ui.tiny, s, x + 1, y + 1, Theme.withAlpha(DARK, 0.7f));
        ui.text(ui.tiny, s, x, y, Theme.withAlpha(PALE, 0.85f));
    }
}
