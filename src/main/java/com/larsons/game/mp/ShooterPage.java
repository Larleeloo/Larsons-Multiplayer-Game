package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.g3d.world.Quality;
import com.larsons.game.gfx.Texture;
import com.larsons.game.input.Input;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Arena;
import com.larsons.game.ui.Theme;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * Everything there is of the looter-shooter so far, on one page, while it is still being made: the game itself, opened with
 * the host's switch and with as many bots in it as wanted, four of its rooms to walk round in without a fight, the speed test,
 * and how well all of it is drawn. The launch screen, the lobby's pause menu, the host's screen and the settings lead here.
 */
final class ShooterPage extends Screen {

    /** The pictures on its cards, by file name: taken in the game itself. */
    private static final List<String> PICTURES = List.of("run", "tomb_card", "graveyard_card", "cistern_card", "abbey_card");
    private static final float[] PLAIN = {1, 1, 1, 1}, DIM = {0.86f, 0.86f, 0.86f, 1}, OFF = {0.32f, 0.32f, 0.34f, 1};

    private final Screen back;
    private final Backdrop backdrop;
    private final boolean rooms;
    private final Map<String, Texture> pictures = new HashMap<>();
    private CompletableFuture<Map<String, BufferedImage>> coming;
    /** This page opened the lobby, only to go into the game: it closes again if the player does not. */
    private boolean opened;
    private String problem;

    ShooterPage(Arcade arcade, Screen back) {
        super(arcade);
        this.back = back;
        backdrop = new Backdrop(arcade);
        rooms = TestRoomScreen.there(arcade);
    }

    @Override
    public void enter() {
        if (opened && arcade.session() == null) arcade.stopServer();
        opened = false;
        Path folder = arcade.settings().assets.resolve("shooter").resolve("pictures");
        coming = CompletableFuture.supplyAsync(() -> {
            Map<String, BufferedImage> read = new HashMap<>();
            for (String p : PICTURES) {
                Path file = folder.resolve(p + ".jpg");
                try {
                    if (Files.isRegularFile(file)) read.put(p, ImageIO.read(file.toFile()));
                } catch (IOException e) {
                    System.err.println("[shooter] cannot read " + file + ": " + e.getMessage());
                }
            }
            return read;
        });
    }

    @Override
    public void leave() {
        for (Texture t : pictures.values()) t.close();
        pictures.clear();
        coming = null;
        arcade.lobby().save();
    }

    private void goBack() {
        Sounds.play(SoundKeys.ui("back"));
        // (the lobby may have closed meanwhile, but then the arcade has already gone elsewhere)
        arcade.show(back);
    }

    private boolean inLobby() {
        return arcade.session() != null && arcade.session().joined();
    }

    // ------------------------------------------------------------------ going in

    /** Into the game: from a lobby straight away, else into one opened here for it. */
    private void goIn() {
        Server s = arcade.server();
        if (s != null) s.arena(true);
        if (inLobby()) {
            arcade.lobbyScreen().goesIn();
            arcade.show(arcade.lobbyScreen());
            return;
        }
        if (s == null) {
            int bots = arcade.botsWanted();
            String why = arcade.host(arcade.serverConfig(), true);
            if (why != null) {
                problem = why;
                return;
            }
            opened = true;
            s = arcade.server();
            s.arena(true);
            arcade.bots(bots);
        }
        arcade.join("127.0.0.1", s.port());
        arcade.lobbyScreen().goesIn();
        arcade.show(new ConnectingScreen(arcade, this));
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void render(double dt) {
        backdrop.draw(dt, false);
        if (coming != null && coming.isDone()) {
            Map<String, BufferedImage> read = coming.join();
            coming = null;
            for (Map.Entry<String, BufferedImage> e : read.entrySet()) {
                if (e.getValue() != null) pictures.put(e.getKey(), Texture.of(e.getValue(), false));
            }
        }
        ui.begin();
        Input in = ui.input();
        if (in.pressed(GLFW_KEY_ESCAPE)) {
            in.consumeKey(GLFW_KEY_ESCAPE);
            goBack();
            ui.end();
            return;
        }
        ui.scrim();
        float w = Math.min(1080, ui.width() - 32), h = Math.min(660, ui.height() - 32), x = (ui.width() - w) / 2, y = (ui.height() - h) / 2;
        ui.panel(x, y, w, h);
        float cx = x + 26, cw = w - 52, cy = y + 16;
        cy += Neon.heading(ui, "The looter-shooter", "The new game for cabinet 3, still being made. All its kinds of rooms are there now; most of its monsters are still to come.", cx, cy, cw) + 6;
        float foot = y + h - 62, gap = 16, lw = (cw - gap) * 0.54f, rw = cw - gap - lw, rx = cx + lw + gap, high = foot - 14 - cy;
        game(cx, cy, lw, high);

        float speed = 44, between = 12, wide = (rw - between) / 2, each = (high - speed - 2 * between) / 2;
        for (TestRoomScreen.Place p : TestRoomScreen.Place.values()) {
            float px = rx + p.ordinal() % 2 * (wide + between), py = cy + p.ordinal() / 2 * (each + between);
            String line = !rooms ? "Not in this copy of it" : switch (p) {
                case TOMB -> "Walk round it by torchlight";
                case GRAVEYARD -> "By moonlight, or in rain";
                case CISTERN -> "Quays over dark water";
                case ABBEY -> "In the rain, 230 m wide";
            };
            if (card(p.room + "_card", p.label, line, px, py, wide, each, rooms)) {
                TestRoomScreen.open(arcade, p, false);
                break;
            }
        }
        if (ui.button("Speed test: how fast these rooms are drawn here", rx, cy + 2 * (each + between), rw, speed, false, rooms)) TestRoomScreen.open(arcade, TestRoomScreen.Place.TOMB, true);

        // how well it is drawn: its own setting, for the lobby's says nothing about it
        LobbySettings ls = arcade.lobby();
        float bw = Math.min(92, (cw - 390) / 4);
        Neon.label(ui, "Drawn at", cx, foot, 38);
        Quality[] qs = Quality.values();
        for (int i = 0; i < qs.length; i++) {
            if (ui.button(qs[i].label, cx + 84 + i * (bw + 8), foot, bw, 38, qs[i] == arcade.worldQuality(), true)) ls.worldQuality = qs[i].name().toLowerCase(Locale.ROOT);
        }
        float nx = cx + 84 + qs.length * (bw + 8) + 8;
        Neon.note(ui, "All of it, apart from the lobby's own graphics.", nx, foot + 10, cx + cw - 132 - nx);
        if (ui.button("Back", cx + cw - 120, foot, 120, 38)) goBack();
        ui.end();
    }

    /** The game: what it is, whether it is open, the way in, the host's switch and the bots. */
    private void game(float x, float y, float w, float h) {
        Session s = arcade.session();
        Server server = arcade.server();
        boolean in = inLobby(), host = server != null;
        Protocol.ArenaState a = in ? s.arena() : null;
        boolean open = host ? server.arenaOpen() : a != null && a.open(), opening = host && server.arenaWanted() && !open;
        int inside = a == null ? 0 : a.count();

        float below = host || !in ? 196 : 112, ph = h - below;
        String state = !in && !host ? "" : opening ? "Opening..." : open ? inside == 0 ? "Open  \u00b7  nobody in it yet" : inside + " in it" + (a.playing() > 0 ? "  \u00b7  room " + a.room() : "  \u00b7  in the gatehouse")
                : host ? "Closed: cabinet 3 plays Lucky Draw" : "Closed: only the host can open it";
        ui.rect(x, y, w, h, Theme.withAlpha(Theme.SOOT, 0.55f));
        picture("run", x, y, w, ph, PLAIN);
        shade(x, y, w, ph, 96);
        ui.textShadowed(ui.large, "Room after room of the dead", x + 16, y + ph - 62, Theme.TITLE);
        ui.text(ui.small, Neon.fit(ui, "Clear a room, choose a door, send home the best of it. 1 to 16 players", w - 32), x + 17, y + ph - 28, Theme.HINT);
        if (!state.isEmpty()) {
            float sw = ui.small.width(state) + 34;
            ui.rounded(x + w - sw - 12, y + 12, sw, 26, 13, Theme.withAlpha(Theme.SOOT, 0.78f));
            ui.disc(x + w - sw + 2, y + 25, 4, open ? Theme.OK : Theme.ITEM_DISABLED);
            ui.text(ui.small, state, x + w - sw + 12, y + 17, open ? Theme.OK : Theme.HINT);
        }

        float by = y + ph + 14, bx = x + 16, bw = w - 32;
        boolean may = !in || host || open;
        if (host) {
            float half = (bw - 12) * 0.56f;
            if (ui.button(open || opening ? "Go in" : "Open it and go in", bx, by, half, 46, true, true)) {
                goIn();
                return;
            }
            if (ui.button(open || opening ? "Close it" : "Open it for the lobby", bx + half + 12, by, bw - half - 12, 46)) {
                server.arena(!(open || opening));
                Sounds.play(SoundKeys.ui(open || opening ? "back" : "select"));
            }
        } else if (ui.button("Go in", bx, by, bw, 46, may, may)) {
            goIn();
            return;
        }
        by += 46 + 10;
        if (host || !in) {
            bots(arcade, ui, bx, by, bw);
            by += 38;
            challenge(server, bx, by, bw);
            by += 38;
        }
        String note = problem != null ? problem : !in && !host ? "This opens a lobby on your computer, as Host and play does, and you sign in to it. Friends can join you there."
                : host ? "The switch is yours alone. Friends go in at cabinet 3, or from this page." : open ? a != null && a.challenge() ? CHALLENGE + "; the host has set it so. In the middle of a run you join at the next door."
                : "Or play at cabinet 3 in the arcade: it leads in there while this is open. In the middle of a run you join at the next door." : "Ask your host: the switch is on their own page like this one.";
        ui.paragraph(ui.small, note, bx, by, bw, problem != null ? Theme.WARNING : Theme.ITEM_DISABLED);
    }

    /** What a challenge is, in a line. */
    private static final String CHALLENGE = "Find your ammo: none comes back. Points \u00d7 " + Arena.CHALLENGE;

    /** The row that says whether the next run is a challenge, for the host. */
    private void challenge(Server server, float x, float y, float w) {
        LobbySettings ls = arcade.lobby();
        boolean on = server != null ? server.arenaChallenge() : ls.challenge;
        Neon.label(ui, "Challenge", x, y, 32);
        if (ui.button(on ? "On" : "Off", x + 86, y, 64, 32, on, true)) {
            ls.challenge = !on;
            if (server != null) server.arenaChallenge(!on);
        }
        ui.text(ui.small, Neon.fit(ui, CHALLENGE, w - 164), x + 164, y + 8, on ? Theme.HINT : Theme.ITEM_DISABLED);
    }

    /** The row that says how many bots play along, for the host. */
    static void bots(Arcade arcade, com.larsons.game.ui.Ui ui, float x, float y, float w) {
        int most = arcade.mostBots(), now = arcade.botsWanted();
        Neon.label(ui, "Bots", x, y, 32);
        String after = now == 0 ? "none" : String.valueOf(now), what = w < 420 ? "" : "They come in after you";
        float side = what.isEmpty() ? 58 : 58 + ui.small.width(what) + 14, sw = w - 56 - side;
        double v = ui.slider(x + 56, y + 5, sw, 22, now / (double) Math.max(1, most));
        ui.text(ui.body, after, x + 56 + sw + 16, y + (32 - ui.body.lineHeight()) / 2, Theme.ITEM_SELECTED);
        if (!what.isEmpty()) ui.text(ui.small, what, x + w - ui.small.width(what), y + 8, Theme.ITEM_DISABLED);
        arcade.wantBots((int) Math.round(v * most));
    }

    /** A picture to press, its name over its foot; whether it was. */
    private boolean card(String picture, String name, String line, float x, float y, float w, float h, boolean there) {
        boolean hot = there && ui.hover(x, y, w, h);
        ui.rect(x, y, w, h, Theme.SOOT);
        picture(picture, x, y, w, h, !there ? OFF : hot ? PLAIN : DIM);
        shade(x, y, w, h, 84);
        ui.textShadowed(ui.large, name, x + 14, y + h - 58, !there ? Theme.ITEM_DISABLED : hot ? Theme.ITEM_SELECTED : Theme.TITLE);
        ui.text(ui.small, line, x + 15, y + h - 26, there ? Theme.HINT : Theme.ITEM_DISABLED);
        if (hot) ui.glow(x, y, w, h, Theme.BRASS_LIGHT, 1);
        else ui.outline(x, y, w, h, 1, Theme.withAlpha(there ? Theme.BRASS : Theme.BRASS_DARK, 0.8f));
        return there && ui.clicked(x, y, w, h);
    }

    /** Picture {@code name} filling the box, what does not fit cut off all round. */
    private void picture(String name, float x, float y, float w, float h, float[] c) {
        Texture t = pictures.get(name);
        if (t == null) return;
        float a = t.width() / (float) t.height(), want = w / h;
        float u = a > want ? (1 - want / a) / 2 : 0, v = a < want ? (1 - a / want) / 2 : 0;
        ui.image(t, x, y, w, h, u, v, 1 - u, 1 - v, c);
    }

    /** Darker toward the foot, for words to stand on. */
    private void shade(float x, float y, float w, float h, float high) {
        int n = 24, foot = Math.round(y + h);
        for (int i = 0; i < n; i++) {
            int from = foot - Math.round(high * (n - i) / n), to = foot - Math.round(high * (n - i - 1) / n);
            ui.rect(x, from, w, to - from, Theme.withAlpha(Theme.SOOT, 0.88f * (i + 1) / n));
        }
    }
}
