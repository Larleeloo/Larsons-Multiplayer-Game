package com.larsons.game.mp;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.gfx.Font;
import com.larsons.game.gfx.PixelData;
import com.larsons.game.gfx.Texture;
import com.larsons.game.input.Action;
import com.larsons.game.input.Bind;
import com.larsons.game.input.Input;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Loot;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Site;
import com.larsons.game.shooter.Trail;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Glyphs;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What is written over the looter-shooter's picture while one plays: how the room and one's friends are, where the gun points and
 * what a shot did, where the last monsters are, what a gun on the ground is like next to the one in hand, and how long until a
 * door takes everyone along. White on dark glass, as in the game's target picture. One's own health, bag and guns are along its
 * foot ({@link ShooterPockets}); what covers the picture is elsewhere ({@link ShooterPanels}).
 */
final class ShooterHud {

    static final float[] GLASS = Theme.rgb(18, 12, 18, 0.72f), WHITE = Theme.rgb(255, 255, 255, 1f), PALE = Theme.rgb(214, 219, 232, 1f),
            FAINT = Theme.rgb(166, 170, 188, 1f), CHOSEN = Theme.rgb(110, 214, 255, 1f), GOLD = Theme.rgb(255, 206, 92, 1f), DARK = Theme.rgb(0, 0, 0, 1f),
            STRUCK = Theme.rgb(255, 170, 120, 1f), BOSS = Theme.rgb(214, 62, 54, 1f), RED = Theme.rgb(238, 84, 76, 1f), GREEN = Theme.rgb(128, 226, 150, 1f), AMBER = Theme.rgb(255, 176, 84, 1f),
            BLESSED = Theme.rgb(120, 255, 200, 1f);
    /** What fire does to them, bit by bit. */
    private static final float[] BURNT = Theme.rgb(255, 150, 66, 1f);
    /** What there is more of behind a door. */
    static final float[][] MORE = {Theme.rgb(206, 132, 255, 1f), Theme.rgb(98, 192, 255, 1f), GOLD, Theme.rgb(170, 240, 96, 1f)};
    /** Seconds a hit is marked in the middle, where one was hit from, a number over a monster, its health, and what is noted for everyone. */
    private static final double MARKED = 0.28, HURTS = 1.3, NUMBERS = 0.85, BARS = 2.6, NOTES = 3.6;
    /** How far off a name, a sign and what an item is are still written, metres; and how many of the last monsters are pointed out, if there are not more players than that. */
    private static final double NAMES = 90, SIGNS = 27, ITEMS = 7;
    static final int LAST = 5;
    /** With less ammo than this the nearest boxes of it are pointed out, and so many of them. */
    private static final int SCARCE = 100, BOXES = 3;

    private final Ui ui;
    private final ShooterIcons icons;
    /** What the player has on them. */
    final ShooterPockets pockets;
    private final List<double[]> hurts = new ArrayList<>();
    private final Bvh.Hit hit = new Bvh.Hit();
    private final Trail.Spot spot = new Trail.Spot();
    private double marked, step, time;
    private boolean head, down;
    /** Dark, or red, toward the picture's edge; and what a scope leaves of it. */
    private Texture edge, scope;
    /** How plainly each of the room's signs is written now, 0 to 1: one that a nearer one covers fades out. */
    private double[] plain = {};
    /** What of each monster's health is left as this player's last hit found it, and how long ago that was. */
    private final double[] rest = new double[Arena.MONSTERS], since = new double[Arena.MONSTERS];

    private record Number(double x, double y, double z, String text, float[] colour, boolean large, double[] age) {}

    private final List<Number> numbers = new ArrayList<>();

    private record Note(String text, float[] colour, double[] age) {}

    private final List<Note> notes = new ArrayList<>();
    /** The most monsters this room still had to be beaten. */
    private int most;
    private double titled;

    ShooterHud(Ui ui, ShooterIcons icons) {
        this.ui = ui;
        this.icons = icons;
        pockets = new ShooterPockets(ui, icons);
        java.util.Arrays.fill(since, 9);
    }

    /** Another room: nothing of the last one is left to be told. */
    void enter(boolean titled) {
        hurts.clear();
        numbers.clear();
        notes.clear();
        java.util.Arrays.fill(since, 9);
        pockets.enter();
        most = 0;
        marked = 0;
        this.titled = titled ? 3.4 : 0;
    }

    // ------------------------------------------------------------------------------------------------ what happens

    /** A shot or a shove of the player's has hit, by the host's word: {@code at}: where the monster stands; {@code tall}: how high its head is. */
    void hit(Play.Hit h, double[] at, double tall) {
        // (what still burns on it was hit a while ago: that is not marked again)
        if (!h.burn() || h.down()) {
            if (marked < MARKED * 0.5 || h.down()) {
                head = h.head();
                down = h.down();
            }
            marked = MARKED;
        }
        rest[h.monster()] = h.left();
        since[h.monster()] = 0;
        if (numbers.size() < 40 && h.harm() > 0) {
            float[] c = h.burn() ? BURNT : h.head() ? GOLD : h.down() ? STRUCK : h.shield() ? ShooterPockets.SHIELD : WHITE;
            numbers.add(new Number(at[0] + (Math.random() - 0.5) * 0.5, at[1] + tall + 0.15, at[2] + (Math.random() - 0.5) * 0.5, String.valueOf(h.harm()), c, h.head() || h.down(), new double[1]));
        }
    }

    /** One was hit by what came from (x, z). {@code shielded}: an overshield took it. */
    void hurt(double x, double z, boolean shielded) {
        if (hurts.size() < 8) hurts.add(new double[]{x, z, 0, shielded ? 1 : 0});
    }

    /** One has used something whose light is {@code of}: for a moment there is a little of that at the edge of one's eye. */
    void uses(double[] of) {
        double most = Math.max(1e-6, Math.max(of[0], Math.max(of[1], of[2])));
        for (int i = 0; i < 3; i++) used[i] = (float) Math.pow(of[i] / most, 1 / 2.2);
        used[3] = 1;
    }

    /** The colour of that, and how much of it is left. */
    private final float[] used = new float[4];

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
        used[3] = (float) Math.max(0, used[3] - dt / 0.75);
        pockets.update(dt);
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
        if (scope != null) scope.close();
        edge = scope = null;
        pockets.close();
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
        lay(play);
        signs(play, c);
        doors(play, c);
        if (names) names(play, cast, c, s);
        items(play, c);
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

    /** How a room is described at its door: how large it is, or who waits there. */
    static String room(Site s) {
        return (s.boss() == null ? s.size().label : s.boss().label + "'s lair") + ", " + s.size().across + " m" + (s.foul() ? ", fog and mud" : "");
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

    /** What the items near by are, and whether there is room for them. */
    private void items(Play play, Camera c) {
        float w = ui.width(), h = ui.height();
        Body b = play.now();
        for (int i = 0; i < Arena.THINGS; i++) {
            Loot l = play.loot(i);
            if (l == null || l.item() == null) continue;
            double d = Math.hypot(Math.hypot(l.x() - b.x, l.z() - b.z), 2 * (l.y() - b.y));
            float[] at = d > ITEMS ? null : c.project(l.x(), l.y() + 1.02, l.z(), w, h);
            if (at == null || at[2] > 1 || at[0] < -80 || at[0] > w + 80 || !clear(play, c, l.x(), l.y() + 0.7, l.z())) continue;
            boolean full = b.room(l.item()) < 0;
            String name = l.item().label, more = full ? "  your bag is full" : "";
            float a = (float) Math.min(1, (ITEMS - d) / 1.6), nw = ui.label.width(name), tw = nw + ui.small.width(more), x = at[0] - tw / 2, y = at[1] - 24;
            ui.rounded(x - 10, y, tw + 20, 25, 7, Theme.withAlpha(GLASS, 0.66f * a));
            ui.text(ui.label, name, x, y + 3, Theme.withAlpha(colour(l.item().rgb), a));
            if (full) ui.text(ui.small, more, x + nw, y + 4, Theme.withAlpha(RED, a));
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
            // its overshield over that, and what has taken hold of it
            double over = Monster.shield(spot.is);
            if (over > 0) {
                ui.rect(x - 1.5f, at[1] - 7.5f, bw + 3, 6, Theme.withAlpha(DARK, 0.62f * a));
                ui.rect(x, at[1] - 6, (float) (bw * over), 3, Theme.withAlpha(ShooterPockets.SHIELD, a));
            }
            float sx = at[0] + bw / 2 + 11;
            if (Monster.burns(spot.is)) {
                icons.ammo(ui, Ammo.FIRE, sx, at[1], 17, a);
                sx += 16;
            }
            if (Monster.cold(spot.is) > 0) icons.ammo(ui, Ammo.ICE, sx, at[1], 17, a);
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
        int party = 0;
        for (int i = 0; i < Arena.SEATS; i++) {
            Pack.Stat t = play.stat(i);
            if (t.there) party++;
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
        if (play.phase() == Arena.FIGHT && play.left() <= Math.max(LAST, party) && play.left() > 0) {
            for (int i = 0; i < Arena.MONSTERS; i++) {
                if (!play.monster(i, spot) || Monster.state(spot.is) == Monster.DOWN) continue;
                Monster.Kind k = Monster.kind(spot.is);
                float[] at = way(c, spot.x, spot.y + k.tall + 0.55, spot.z, AMBER, false);
                if (at[2] == 0) ui.diamond(at[0], at[1], 6, Theme.withAlpha(AMBER, clear(play, c, spot.x, spot.y + k.tall * 0.7, spot.z) ? 0.9f : 0.55f));
            }
        }
        if (play.stands() && play.now().all() < SCARCE) boxes(play, c);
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
            float[] at = way(c, next.x(), next.y() + 0.85, next.z(), colour(next.loads().rgb), true);
            float a = at[2] == 1 || clear(play, c, next.x(), next.y() + 0.4, next.z()) ? 0.95f : 0.6f;
            icons.ammo(ui, next.loads(), at[0], at[1] - 1, 21, a);
            String say = (int) Math.round(Math.hypot(next.x() - b.x, next.z() - b.z)) + " m";
            shadowed(ui.small, say, at[0] - ui.small.width(say) / 2, at[1] + 11, Theme.withAlpha(PALE, a));
        }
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
        if (ax > cardX - 24 && ax < cardX + ShooterCard.WIDE + 24 && ay > cardY - 24 && ay < cardY + cardHigh + 24) ax = cardX - (float) out - 20;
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
            for (int i = 0; i < 4; i++) ui.arc(cx, cy, r + i * 3.4f, 3.4f, to - 0.34 + i * 0.045, to + 0.34 - i * 0.045, Theme.withAlpha(o[3] > 0 ? ShooterPockets.SHIELD : STRUCK, (float) (0.85 * k * (1 - i * 0.22))));
        }
    }

    /** How far one's eye is at a scope, 0 to 1, how it was held a moment ago, how far its hole lags behind that, and how much a shot has shaken it. */
    private double scopeIn, scopeYaw, scopePitch, scopeX, scopeY, scopeKick;

    /** The player's gun went off. */
    void fired() {
        scopeKick = 1;
    }

    /**
     * What is left of the picture as one looks through a scope: a round hole in the dark that lags a little behind every turn, and
     * fine lines across it, thick farther out, where it is easy to lose them, with a point of the gun's own light where it shoots.
     */
    void scope(boolean through, Gun g, double yaw, double pitch) {
        if (!through) {
            scopeIn = 0;
            return;
        }
        float w = ui.width(), h = ui.height(), cx = w / 2, cy = h / 2;
        double by = Math.max(1e-4, step), turned = scopeIn == 0 ? 0 : Math.IEEEremainder(yaw - scopeYaw, 2 * Math.PI) / by, tipped = scopeIn == 0 ? 0 : (pitch - scopePitch) / by;
        scopeYaw = yaw;
        scopePitch = pitch;
        scopeIn = Math.min(1, Math.max(0.6, scopeIn + step * 8));
        double soft = 1 - Math.exp(-step * 11);
        scopeX += (Math.clamp(turned * 60, -30, 30) - scopeX) * soft;
        scopeY += (Math.clamp(tipped * 60, -30, 30) - 26 * scopeKick - scopeY) * soft;
        scopeKick = Math.max(0, scopeKick - step * 5);
        if (scope == null) scope = Texture.upload(tube(512), false);
        float r = (float) (h * 0.462 * (1 - 0.09 * scopeKick)), ox = cx + (float) scopeX, oy = cy + (float) scopeY, out = r * TUBE, a = (float) scopeIn;
        float[] c = {1, 1, 1, a}, dark = Theme.withAlpha(TUBE_DARK, a);
        ui.image(scope, ox, oy, out, out, 0, 0, 1, 1, c);
        ui.image(scope, ox - out, oy, out, out, 1, 0, 0, 1, c);
        ui.image(scope, ox, oy - out, out, out, 0, 1, 1, 0, c);
        ui.image(scope, ox - out, oy - out, out, out, 1, 1, 0, 0, c);
        ui.rect(0, 0, ox - out, h, dark);
        ui.rect(ox + out, 0, w - ox - out, h, dark);
        if (oy - out > 0) ui.rect(ox - out, 0, 2 * out, oy - out, dark);
        if (oy + out < h) ui.rect(ox - out, oy + out, 2 * out, h - oy - out, dark);

        float[] k = colour(g.rgb()), light = {0.45f + 0.55f * k[0], 0.45f + 0.55f * k[1], 0.45f + 0.55f * k[2], 1};
        for (int i = 0; i < 4; i++) {
            float dx = i == 0 ? 1 : i == 1 ? -1 : 0, dy = i == 2 ? 1 : i == 3 ? -1 : 0, from = r * 0.045f, thick = r * 0.42f, to = r * 0.93f;
            ui.line(cx + dx * from, cy + dy * from, cx + dx * thick, cy + dy * thick, 3, Theme.withAlpha(DARK, 0.45f * a));
            ui.line(cx + dx * from, cy + dy * from, cx + dx * thick, cy + dy * thick, 1.1f, Theme.withAlpha(light, 0.85f * a));
            // (nothing above: that is where one looks for what comes)
            if (i < 3) {
                ui.line(cx + dx * thick, cy + dy * thick, cx + dx * to, cy + dy * to, 5, Theme.withAlpha(DARK, 0.85f * a));
                ui.line(cx + dx * thick, cy + dy * thick, cx + dx * to, cy + dy * to, 1.2f, Theme.withAlpha(light, 0.4f * a));
            }
            for (int n = 1; n < 5; n++) {
                float at = r * 0.0825f * n, half = n == 2 || n == 4 ? 6 : 3.5f;
                ui.line(cx + dx * at - dy * half, cy + dy * at - dx * half, cx + dx * at + dy * half, cy + dy * at + dx * half, 2.6f, Theme.withAlpha(DARK, 0.4f * a));
                ui.line(cx + dx * at - dy * half, cy + dy * at - dx * half, cx + dx * at + dy * half, cy + dy * at + dx * half, 1.1f, Theme.withAlpha(light, 0.75f * a));
            }
        }
        ui.disc(cx, cy, 6, Theme.withAlpha(k, 0.22f * a));
        ui.disc(cx, cy, 3.6f, Theme.withAlpha(DARK, 0.4f * a));
        ui.disc(cx, cy, 2.2f, Theme.withAlpha(light, a));
    }

    /** How far beyond its hole a scope's tube is drawn, and what is dark beyond that. */
    private static final float TUBE = 1.14f;
    private static final float[] TUBE_DARK = Theme.rgb(7, 5, 6, 1f);

    /** A quarter of what one sees of a scope from behind, {@code n} by {@code n}, its middle at one corner: nothing, darker toward the rim, the brass of the rim itself, and dark. */
    private static PixelData tube(int n) {
        int[] argb = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                double r = Math.hypot(x + 0.5, y + 0.5) / n * TUBE, in = Math.clamp((r - 0.72) / 0.28, 0, 1), rim = Math.clamp((r - 0.992) / 0.012, 0, 1);
                // (light from above falls on the rim's lower half: both lower quarters are lit alike, and the upper ones a little too)
                double brass = rim * Math.exp(-Math.pow((r - 1.012) / 0.012, 2)) * 0.55 + rim * Math.exp(-Math.pow((r - 1.055) / 0.03, 2)) * 0.14;
                double alpha = rim + (1 - rim) * 0.62 * in * in * in;
                int red = (int) Math.round(7 + brass * 150), green = (int) Math.round(5 + brass * 106), blue = (int) Math.round(6 + brass * 52);
                argb[y * n + x] = (int) Math.round(255 * alpha) << 24 | red << 16 | green << 8 | blue;
            }
        }
        return PixelData.of(argb, n, n);
    }

    /** The picture's edge turns red as one is hurt and dark as one is down. {@code how}: how one is; {@code dark}: 0 to 1. */
    void edge(double how, boolean isDown) {
        double red = isDown ? 0.20 : how < 35 ? (1 - how / 35) * (0.42 + 0.10 * Math.sin(time * 4.4)) : 0;
        for (double[] h : hurts) if (h[3] == 0) red = Math.max(red, 0.40 * (1 - h[2] / 0.45));
        if (red <= 0.01 && !isDown && used[3] <= 0) return;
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
        if (used[3] > 0) ui.image(edge, 0, 0, ui.width(), ui.height(), new float[]{used[0], used[1], used[2], 0.34f * used[3] * used[3]});
        if (red > 0.01) ui.image(edge, 0, 0, ui.width(), ui.height(), new float[]{0.62f, 0.04f, 0.03f, (float) red});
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
        float w = ui.width(), x = ShooterPockets.EDGE, y = 21;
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
        float nw = ui.large.width(name), pw = Math.max(264, 54 + nw + ui.small.width(size) + Math.max(ui.body.width("Cleared"), ui.body.width(most + " left")));
        glass(x, y, pw, gate ? 46 : 70);
        ui.text(ui.large, name, x + 16, y + 9, WHITE);
        if (!size.isEmpty()) ui.text(ui.small, size, x + 25 + nw, y + 16, FAINT);
        if (!state.isEmpty()) ui.text(ui.body, state, x + pw - 16 - ui.body.width(state), y + 13, phase == Arena.CLEAR ? GREEN : AMBER);
        if (!gate) {
            double done = phase == Arena.CLEAR ? 1 : most == 0 ? 0 : 1 - left / (double) most;
            bar(x + 16, y + 48, pw - 32, 7, done, phase == Arena.CLEAR ? GREEN : AMBER);
        }
        y += (gate ? 46 : 70) + 10;
        // the others
        int n = 0;
        for (int i = 0; i < Arena.SEATS; i++) if (i != play.number && play.stat(i).there) n++;
        float each = n > 9 ? 22 : 29;
        for (int i = 0; i < Arena.SEATS; i++) {
            Pack.Stat t = play.stat(i);
            if (i == play.number || !t.there) continue;
            Session.Person who = s.inPlace(i);
            mate(x, y, who == null ? "Player " + (i + 1) : who.name, t, each - 4);
            y += each;
        }
        // what it has come to; and with others, what one has wagered and how one stands
        Pack.Stat me = play.stat(play.number);
        List<Line> lines = new ArrayList<>(List.of(new Line("Score", count(me.score), FAINT, WHITE), new Line("Coins", count(me.coins), FAINT, GOLD)));
        if (play.place.challenge()) lines.add(new Line("Challenge", "\u00d7 " + Arena.CHALLENGE, AMBER, AMBER));
        Session.Cabinet c = s.cabinet(Server.ARENA_CABINET);
        Protocol.Seat seat = c == null ? null : c.seat(s.myId());
        if (seat != null && n > 0) {
            long wager = gate ? seat.wager() : seat.staked();
            if (gate || wager > 0) lines.add(new Line("Wager", wager == 0 ? "none" : count(wager), FAINT, wager == 0 ? PALE : GOLD));
            if (!gate && seat.playing()) lines.add(new Line("Place", place(play, s, c, me.score), FAINT, WHITE));
        }
        float rw = 190, rx = w - ShooterPockets.EDGE - rw;
        glass(rx, 21, rw, 15 + 23 * lines.size());
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            float ry = 29 + i * 23;
            ui.text(ui.small, l.name, rx + 14, ry + 1, l.dull);
            ui.text(ui.body, l.value, rx + rw - 14 - ui.body.width(l.value), ry - 2, l.bright);
        }
        if (waits > 0) top("The others are in room " + waits + ": you join them at their next door", 18);
    }

    /** Something to count: what it is and how much of it there is, and the colour of each. */
    private record Line(String name, String value, float[] dull, float[] bright) {}

    /** Which place {@code score} is among those whose run this is a round of: whoever came in on the way is not one of them. */
    private static String place(Play play, Session s, Session.Cabinet c, int score) {
        int before = 0, all = 0;
        for (int i = 0; i < Arena.SEATS; i++) {
            Session.Person who = play.stat(i).there ? s.inPlace(i) : null;
            Protocol.Seat seat = who == null ? null : c.seat(who.id);
            if (seat == null || !seat.playing() || seat.forfeited()) continue;
            all++;
            if (play.stat(i).score > score) before++;
        }
        return Tokens.place(before + 1) + " of " + all;
    }

    private void bar(float x, float y, float w, float h, double full, float[] c) {
        ui.rounded(x, y, w, h, h / 2, Theme.withAlpha(PALE, 0.20f));
        if (full > 0.01) ui.rounded(x, y, (float) Math.max(h, w * Math.min(1, full)), h, h / 2, c);
    }

    private void mate(float x, float y, String name, Pack.Stat t, float h) {
        ui.rounded(x, y, 189, h, 6, Theme.withAlpha(GLASS, 0.62f));
        boolean isDown = t.state == Arena.DOWN, out = t.state == Arena.OUT || t.state == Arena.AWAY;
        float ty = y + (h - ui.small.lineHeight()) / 2;
        ui.text(ui.small, Ui.fit(ui.small, name, isDown || out ? 96 : 84), x + 10, ty, isDown ? RED : out ? FAINT : WHITE);
        if (isDown || out) {
            String say = isDown ? "down " + (int) Math.ceil(t.left) + " s" : t.state == Arena.AWAY ? "coming" : "out";
            ui.text(ui.small, say, x + 178 - ui.small.width(say), ty, isDown ? RED : FAINT);
        } else {
            bar(x + 98, y + h / 2 - 2.5f, 80, 5, t.health / 100.0, t.health > 60 ? GREEN : t.health > 30 ? GOLD : RED);
            if (t.shield > 0) bar(x + 98, y + h / 2 - 7, 80, 2.5f, t.shield / (double) Math.max(Item.SHIELDS, t.shield), ShooterPockets.SHIELD);
        }
    }

    /** The colour of a gun as it is written here: a dull one a little brighter than it is, so that it shows on dark glass. */
    static float[] colour(int rgb) {
        float[] c = Theme.hex(rgb, 1);
        for (int i = 0; i < 3; i++) c[i] += (1 - c[i]) * 0.14f;
        return c;
    }

    // ---- what to press

    /** How wide {@link #key} draws the key or button for {@code a}, {@code h} high. */
    static float keyWide(Ui ui, Input in, Action a, float h) {
        Bind b = Glyphs.shown(in, a);
        return b != null && b.onPad() ? Glyphs.width(ui, b, h) : Math.max(h, (h >= 24 ? ui.small : ui.tiny).width(word(b)) + h * 0.62f);
    }

    /** What to press for {@code a}: a key in a thin white line; on a controller, the button as it looks. Its width. */
    static float key(Ui ui, Input in, Action a, float x, float y, float h) {
        Bind b = Glyphs.shown(in, a);
        if (b != null && b.onPad()) return Glyphs.draw(ui, b, x, y, h);
        float w = keyWide(ui, in, a, h);
        Font f = h >= 24 ? ui.small : ui.tiny;
        String word = word(b);
        ui.rounded(x, y, w, h, 4.5f, Theme.rgb(34, 29, 38, 0.92f));
        ui.roundedOutline(x, y, w, h, 4.5f, 1.2f, Theme.withAlpha(WHITE, 0.80f));
        ui.text(f, word, x + (w - f.width(word)) / 2, y + (h - f.lineHeight()) / 2, WHITE);
        return w;
    }

    private static String word(Bind b) {
        return b == null ? "?" : b.label();
    }

    // ------------------------------------------------------------------------------------------------ what to do now

    /** A line in the lower middle that says what a button does here; {@code hold}: it is to be held; {@code done}: how far that has got (less than 0: no matter). */
    void prompt(Input in, String text, boolean hold, double done, float[] colour) {
        // (on a controller the button that reloads is held for it)
        Action a = ShooterScreen.oneButton(in) ? Action.SHOOTER_RELOAD : Action.SHOOTER_USE;
        String say = (hold || a == Action.SHOOTER_RELOAD ? "hold: " : "") + text;
        float gw = keyWide(ui, in, a, 26), tw = ui.body.width(say), w = gw + tw + 38, h = done >= 0 ? 52 : 42, x = (ui.width() - w) / 2, y = ui.height() * 0.66f;
        glass(x, y, w, h);
        key(ui, in, a, x + 14, y + 8, 26);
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

    /** The boss of this room; how much of it and of the overshield round it is left, 0 to 1; how much of it was a moment ago; and how far its bar has come in, 0 to 1. */
    private Monster.Kind boss;
    private double bossLeft, bossShield, bossHad, bossIn;
    /** How long that part of its bar still shows which it has just lost, seconds. */
    private double bossHurt;

    /** How it goes with the room's boss, at the top of the screen, with a mark at every quarter of its health; how high that is (0: there is none, or none any more). */
    float boss(Play play) {
        Monster.Kind kind = null;
        double left = 0, shield = 0;
        for (int i = 0; i < Arena.MONSTERS && kind == null; i++) {
            if (!play.monster(i, spot) || !Monster.kind(spot.is).boss()) continue;
            kind = Monster.kind(spot.is);
            left = Monster.state(spot.is) == Monster.DOWN ? 0 : Monster.health(spot.is);
            shield = Monster.shield(spot.is);
        }
        if (kind != null) {
            if (kind != boss) {
                bossLeft = bossHad = 1;
                bossIn = 0;
            }
            if (left < bossLeft - 1e-6) bossHurt = 0.45;
            boss = kind;
            bossLeft = left;
            bossShield = shield;
        }
        bossIn = Math.clamp(bossIn + step * (kind != null ? 1.6 : -0.9), 0, 1);
        if (bossIn <= 0) boss = null;
        if (boss == null) return 0;
        bossHurt = Math.max(0, bossHurt - step);
        if (bossHurt == 0) bossHad = Math.max(bossLeft, bossHad - step * 0.45);
        float a = (float) (bossIn * bossIn * (3 - 2 * bossIn)), w = Math.clamp(ui.width() - 596f, 300, 620), h = 72, x = (ui.width() - w) / 2, y = 18 - 14 * (1 - a), bx = x + 20, by = y + 46, bw = w - 40, bh = 12;
        ui.rounded(x, y, w, h, 8, Theme.withAlpha(GLASS, GLASS[3] * a));
        ui.textCentered(ui.large, boss.label, ui.width() / 2f, y + 6, Theme.withAlpha(WHITE, a));
        if (bossShield > 0) {
            ui.rounded(bx, by - 8, bw, 5, 2.5f, Theme.withAlpha(ShooterPockets.SHIELD, 0.20f * a));
            ui.rounded(bx, by - 8, (float) Math.max(5, bw * bossShield), 5, 2.5f, Theme.withAlpha(ShooterPockets.SHIELD, a));
        }
        ui.rounded(bx, by, bw, bh, 4, Theme.withAlpha(PALE, 0.20f * a));
        if (bossHad > bossLeft) ui.rounded(bx, by, (float) Math.max(8, bw * bossHad), bh, 4, Theme.withAlpha(PALE, 0.80f * a));
        if (bossLeft > 0) ui.rounded(bx, by, (float) Math.max(8, bw * bossLeft), bh, 4, Theme.withAlpha(BOSS, a));
        for (int i = 1; i < 4; i++) ui.rect(bx + bw * i / 4 - 1, by - 1, 2, bh + 2, Theme.withAlpha(DARK, 0.85f * a));
        // (what is said below it moves up once there is nothing left of it to be seen)
        return (h + 8) * (float) Math.min(1, bossIn * 4);
    }

    /** That a door takes everyone along, in how many seconds, and what is behind it; how high that is (0: none does). */
    float leaving(Play play) {
        int to = play.goingTo();
        if (to < 0 || to >= play.doors().size()) return 0;
        Door d = play.doors().get(to);
        String room = room(d.to()), n = String.valueOf((int) Math.ceil(play.going()));
        String say = "through the door: " + d.says().toLowerCase(Locale.ROOT) + ", " + (d.to().boss() == null ? room.toLowerCase(Locale.ROOT) : "the " + room);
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

    /** Where the card of the gun one could take is, for nothing else to be drawn half behind it; {@link #cardHigh} 0: there is none. */
    private float cardX, cardY, cardHigh;

    private void lay(Play play) {
        Body b = play.now();
        // (whoever takes aim wants to see what at)
        Loot l = play.meant() >= Arena.LOOT && b.aim() < 0.4 ? play.loot(play.meant() - Arena.LOOT) : null;
        cardX = Math.min(ui.width() - ShooterCard.WIDE - ShooterPockets.EDGE, ui.width() / 2f + Math.max(150, ui.width() * 0.17f));
        cardY = ui.height() * 0.24f;
        cardHigh = l == null || l.gun() == null ? 0 : ShooterCard.HIGH + (b.hand() < 0 ? 2 : 1) * ShooterCard.MORE;
        if (cardHigh == 0) cardY = -1000;
    }

    /** The gun one could take now: its card with what one can do about it, and a line from there to where it is. */
    void found(Play play, Camera c, Loot l, Input in) {
        if (cardHigh == 0) return;
        Body b = play.now();
        boolean hands = b.hand() < 0;
        int more = hands ? 2 : 1;
        float w = ui.width(), h = ui.height(), high = cardHigh, x = cardX, y = cardY;
        float[] at = c.project(l.x(), l.y() + 0.98, l.z(), w, h), k = colour(l.gun().rgb());
        if (at != null && at[2] <= 1 && at[0] < x - 10) {
            // (a dark gun's line is lighter than the gun, to be seen before a dark wall)
            float[] light = new float[]{0.4f + 0.6f * k[0], 0.4f + 0.6f * k[1], 0.4f + 0.6f * k[2], 1};
            ui.line(x, y + high * 0.86f, at[0], at[1], 1.6f, Theme.withAlpha(light, 0.8f));
            ui.disc(at[0], at[1], 4.5f, light);
        }
        Gun than = ShooterCard.rival(b, l.gun());
        ShooterCard.draw(ui, l.gun(), than, x, y, more);
        boolean one = ShooterScreen.oneButton(in);
        does(in, one ? Action.SHOOTER_RELOAD : Action.SHOOTER_USE, (one ? "hold: " : "") + (hands ? "take, and drop yours" : "take"), x + 12, y + ShooterCard.HIGH);
        if (hands && b.room() >= 0) does(in, one ? Action.SHOOTER_ORBIT : Action.SHOOTER_STOW, "put it in your bag", x + 12, y + ShooterCard.HIGH + ShooterCard.MORE);
        else if (hands) ui.text(ui.small, "your bag is full", x + 12, y + ShooterCard.HIGH + ShooterCard.MORE + 2, RED);
        if (than == b.held()) return;
        String next = "next to your " + Character.toLowerCase(than.name().charAt(0)) + than.name().substring(1);
        float nw = ui.tiny.width(next) + 18;
        ui.rounded(x, y + high + 5, nw, 19, 6, GLASS);
        ui.text(ui.tiny, next, x + 9, y + high + 7, FAINT);
    }

    private void does(Input in, Action a, String what, float x, float y) {
        float kw = key(ui, in, a, x, y, 21);
        ui.text(ui.small, what, x + kw + 9, y + 2, PALE);
    }

    /** Along the foot: which keys do what. */
    void keys(Input in) {
        String d = "  \u00b7  ";
        String s = in.label(Action.SHOOTER_SPRINT) + " sprint" + d + in.label(Action.SHOOTER_JUMP) + " jump, climb, dash" + d + in.label(Action.SHOOTER_CROUCH) + " crouch, slide" + d
                + (in.usingPad() ? in.label(Action.SHOOTER_NEXT) + " other gun" + d : "") + in.label(Action.SHOOTER_RELOAD) + " reload" + d + in.label(Action.SHOOTER_LOAD) + " other ammo" + d
                + (in.usingPad() ? "D-pad" : "wheel") + " choose, " + in.label(Action.SHOOTER_ITEM) + " use item" + d + in.label(Action.PLAYERS) + " bag, scores" + d + "hold " + in.label(Action.SHOOTER_ORBIT) + " look at yourself" + d
                + (in.usingPad() ? "" : in.label(Action.CHAT) + " chat" + d) + in.label(Action.PAUSE) + " settings, leave";
        s = Ui.fit(ui.tiny, s, ui.width() - 40);
        float w = ui.tiny.width(s), x = (ui.width() - w) / 2, y = ui.height() - 17;
        ui.text(ui.tiny, s, x + 1, y + 1, Theme.withAlpha(DARK, 0.7f));
        ui.text(ui.tiny, s, x, y, Theme.withAlpha(PALE, 0.85f));
    }
}
