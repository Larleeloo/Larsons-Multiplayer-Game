package com.larsons.game.mp;

import com.larsons.game.account.SaveFolder;
import com.larsons.game.account.Vault;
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
 * Stay Buried's title screen: the way in, with as many bots along as one wants; the scores there are to beat; four of its rooms to walk
 * round in without a fight, and the speed test; and how well all of it is drawn. The launch screen, the lobby's pause menu, the host's
 * screen and the settings lead here.
 */
final class ShooterPage extends Screen {

    private static final float[] PLAIN = {1, 1, 1, 1}, DIM = {0.80f, 0.80f, 0.82f, 1}, OFF = {0.32f, 0.32f, 0.34f, 1};

    private final Screen back;
    private final boolean rooms;
    /** The rooms' pictures, by name: taken in the game itself. */
    private final Map<String, Texture> pictures = new HashMap<>();
    /** The high scores of the lobby that is opened on this computer, for as long as one is in none. */
    private List<Protocol.HighScore> own = List.of();
    private CompletableFuture<Fetched> coming;
    /** This page opened the lobby, only to go into the game: it closes again if the player does not. */
    private boolean opened;
    private String problem;

    /** What is read from the disk while the page is up already. */
    private record Fetched(Map<String, BufferedImage> pictures, List<Protocol.HighScore> own) {}

    ShooterPage(Arcade arcade, Screen back) {
        super(arcade);
        this.back = back;
        rooms = TestRoomScreen.there(arcade);
    }

    @Override
    public void enter() {
        if (opened && arcade.session() == null) arcade.stopServer();
        opened = false;
        Path folder = arcade.settings().assets.resolve("shooter").resolve("pictures");
        coming = CompletableFuture.supplyAsync(() -> {
            Map<String, BufferedImage> read = new HashMap<>();
            for (TestRoomScreen.Place p : TestRoomScreen.Place.values()) {
                Path file = folder.resolve(p.room + "_card.jpg");
                try {
                    if (Files.isRegularFile(file)) read.put(p.room, ImageIO.read(file.toFile()));
                } catch (IOException e) {
                    System.err.println("[shooter] cannot read " + file + ": " + e.getMessage());
                }
            }
            return new Fetched(read, Vault.highScores(SaveFolder.hostFolder(), Server.ARENA_CABINET).stream()
                    .map(h -> new Protocol.HighScore(h.name(), h.score(), h.rooms())).toList());
        });
    }

    @Override
    public void leave() {
        for (Texture t : pictures.values()) t.close();
        pictures.clear();
        coming = null;
        arcade.lobby().save();
    }

    /** (Its own music plays to its title.) */
    @Override
    public boolean quiet() {
        return true;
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
        if (inLobby()) {
            arcade.lobbyScreen().goesIn();
            arcade.show(arcade.lobbyScreen());
            return;
        }
        if (arcade.server() == null) {
            int bots = arcade.botsWanted();
            String why = arcade.host(arcade.serverConfig(), true);
            if (why != null) {
                problem = why;
                return;
            }
            opened = true;
            arcade.bots(bots);
        }
        arcade.join("127.0.0.1", arcade.server().port());
        arcade.lobbyScreen().goesIn();
        arcade.show(new ConnectingScreen(arcade, this));
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void render(double dt) {
        if (coming != null && coming.isDone()) {
            Fetched read = coming.join();
            coming = null;
            own = read.own;
            for (Map.Entry<String, BufferedImage> e : read.pictures.entrySet()) {
                if (e.getValue() != null) pictures.put(e.getKey(), Texture.of(e.getValue(), false));
            }
        }
        ui.begin();
        arcade.shooterLook();
        arcade.shooterTitle().draw(ui, dt);
        Input in = ui.input();
        if (in.pressed(GLFW_KEY_ESCAPE)) {
            in.consumeKey(GLFW_KEY_ESCAPE);
            goBack();
        } else {
            page();
        }
        ui.letters(null);
        ui.end();
    }

    /** All of it, below the title's lettering: the game on the left, the scores in the middle, its rooms on the right; and a row at the foot. */
    private void page() {
        float w = Math.min(1200, ui.width() - 80), x = (ui.width() - w) / 2, foot = ui.height() - 58, y = ui.height() * ShooterTitle.FOOT + 14;
        // (a small window has no room for the scores: they are at the bookmaker's stand, too)
        boolean three = w >= 940;
        float gap = 36, all = w - (three ? 2 : 1) * gap, lw = all * (three ? 0.37f : 0.5f), mw = three ? all * 0.255f : 0, rx = x + lw + gap + (three ? mw + gap : 0);
        state();
        if (game(x, y, lw)) return;
        if (three) scores(x + lw + gap, y, mw);
        if (rooms(rx, y, x + w - rx, foot - 14 - y)) return;

        // how well it is drawn: its own setting, for the lobby's says nothing about it
        LobbySettings ls = arcade.lobby();
        ui.rect(x, foot - 6, w, 1, Theme.withAlpha(ShooterHud.PALE, 0.14f));
        ui.text(ui.label, "Drawn at", x, foot + 12, ShooterHud.PALE);
        Quality[] qs = Quality.values();
        float bx = x + ui.label.width("Drawn at") + 18, bw = Math.min(92, (w - 470) / qs.length);
        for (Quality q : qs) {
            if (ui.button(q.label, bx, foot + 4, bw, 36, q == arcade.worldQuality(), true)) ls.worldQuality = q.name().toLowerCase(Locale.ROOT);
            bx += bw + 8;
        }
        if (ui.button("Back", x + w - 120, foot + 4, 120, 36)) goBack();
        else if (ui.button("Settings", x + w - 248, foot + 4, 120, 36)) arcade.settingsMenu().open(null);
    }

    /** In the corner: whether it is open, and who is in it. */
    private void state() {
        Server server = arcade.server();
        Protocol.ArenaState a = inLobby() ? arcade.session().arena() : null;
        if (a == null && server == null) return;
        boolean open = a != null ? a.open() : server.arenaOpen();
        int inside = a == null ? 0 : a.count();
        String say = !open ? "Opening..." : inside == 0 ? "Open  \u00b7  nobody in it yet" : inside + " in it" + (a.playing() > 0 ? "  \u00b7  room " + a.room() : "  \u00b7  in the gatehouse");
        float w = ui.small.width(say) + 38, x = ui.width() - 24 - w;
        ui.rounded(x, 22, w, 28, 14, ShooterHud.GLASS);
        ui.disc(x + 15, 36, 4, open ? ShooterHud.GREEN : ShooterHud.FAINT);
        ui.text(ui.small, say, x + 26, 22 + (28 - ui.small.lineHeight()) / 2, ShooterHud.WHITE);
    }

    /** The way in, and who comes along. True: the player has taken it. */
    private boolean game(float x, float y, float w) {
        Server server = arcade.server();
        boolean in = inLobby(), host = server != null;
        Protocol.ArenaState a = in ? arcade.session().arena() : null;
        boolean go = ui.button("", x, y, w, 50, true, true);
        ui.textCentered(ui.large, a != null && a.count() > 0 ? "Join them" : "Play", x + w / 2, y + (50 - ui.large.lineHeight()) / 2, ui.hover(x, y, w, 50) ? ShooterHud.WHITE : ShooterHud.GOLD);
        if (go) {
            Sounds.play(SoundKeys.ui("select"));
            goIn();
            return problem == null;
        }
        y += 50 + 12;
        if (host || !in) {
            bots(arcade, ui, x, y, w);
            challenge(server, x, y + 38, w);
            y += 2 * 38 + 6;
        }
        String note = problem != null ? problem : !in && !host ? "This opens a lobby on your computer, and you sign in to it. Friends can join you there."
                : host ? "Friends go in at cabinet 3, or from this page. In the middle of a run they join at the next door."
                : (a != null && a.challenge() ? CHALLENGE + "; the host has set it so. " : "") + "In the middle of a run you join at the next door.";
        ui.paragraph(ui.small, note, x, y, w, problem != null ? ShooterHud.RED : ShooterHud.FAINT);
        return false;
    }

    /** The five best there have been in this lobby; or, while one is in none, in the one that is opened on this computer. */
    private void scores(float x, float y, float w) {
        ui.text(ui.label, inLobby() ? "High scores" : "High scores in your lobby", x, y, ShooterHud.PALE);
        List<Protocol.HighScore> best = inLobby() ? arcade.session().highScores(Server.ARENA_CABINET) : own;
        if (best.isEmpty()) {
            ui.paragraph(ui.small, inLobby() ? "Nobody has one yet: the first run's is the one to beat." : "Every lobby keeps its five best runs. Yours has none yet.", x, y + 28, w, ShooterHud.FAINT);
            return;
        }
        Session.Person me = inLobby() ? arcade.session().person(arcade.session().myId()) : null;
        ShooterPanels.scores(ui, best, me == null ? arcade.lobby().name : me.name, x, y + 28, w);
    }

    /** Four of its rooms to walk round in, and the speed test. True: the player has gone to one of them. */
    private boolean rooms(float x, float y, float w, float h) {
        ui.text(ui.label, "Its rooms, without a fight", x, y, ShooterHud.PALE);
        float between = 8, speed = 34, wide = (w - between) / 2, each = Math.min(110, (h - 26 - speed - 2 * between) / 2);
        for (TestRoomScreen.Place p : TestRoomScreen.Place.values()) {
            if (card(p, x + p.ordinal() % 2 * (wide + between), y + 26 + p.ordinal() / 2 * (each + between), wide, each)) {
                TestRoomScreen.open(arcade, p, false);
                return true;
            }
        }
        if (!ui.button("Speed test: how fast they are drawn here", x, y + 26 + 2 * (each + between), w, speed, false, rooms)) return false;
        TestRoomScreen.open(arcade, TestRoomScreen.Place.TOMB, true);
        return true;
    }

    /** What a challenge is, in a line, and in half of one. */
    private static final String CHALLENGE = "Find your ammo: none comes back. Points \u00d7 " + Arena.CHALLENGE, BRIEFLY = "Find your ammo. Points \u00d7 " + Arena.CHALLENGE;

    /** The row that says whether the next run is a challenge, for the host. */
    private void challenge(Server server, float x, float y, float w) {
        LobbySettings ls = arcade.lobby();
        boolean on = server != null ? server.arenaChallenge() : ls.challenge;
        Neon.label(ui, "Challenge", x, y, 32);
        if (ui.button(on ? "On" : "Off", x + 96, y, 64, 32, on, true)) {
            ls.challenge = !on;
            if (server != null) server.arenaChallenge(!on);
        }
        ui.text(ui.small, ui.small.width(CHALLENGE) < w - 174 ? CHALLENGE : Neon.fit(ui, BRIEFLY, w - 174), x + 174, y + (32 - ui.small.lineHeight()) / 2, on ? ShooterHud.PALE : ShooterHud.FAINT);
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

    /** A room's picture to press, its name over its foot; whether it was. */
    private boolean card(TestRoomScreen.Place place, float x, float y, float w, float h) {
        boolean hot = rooms && ui.hover(x, y, w, h);
        ui.rect(x, y, w, h, Theme.SOOT);
        Texture t = pictures.get(place.room);
        if (t != null) {
            // (it fills the card: what does not fit is cut off all round)
            float a = t.width() / (float) t.height(), want = w / h, u = a > want ? (1 - want / a) / 2 : 0, v = a < want ? (1 - a / want) / 2 : 0;
            ui.image(t, x, y, w, h, u, v, 1 - u, 1 - v, !rooms ? OFF : hot ? PLAIN : DIM);
        }
        int n = 16;
        float high = Math.min(h, 46);
        for (int i = 0; i < n; i++) ui.rect(x, y + h - high * (n - i) / n, w, high / n, Theme.withAlpha(Theme.SOOT, 0.85f * (i + 1) / n));
        ui.textShadowed(ui.label, place.label, x + 11, y + h - 25, !rooms ? ShooterHud.FAINT : ShooterHud.WHITE);
        ui.roundedOutline(x, y, w, h, 2, 1.4f, Theme.withAlpha(hot ? ShooterHud.GOLD : ShooterHud.PALE, hot ? 0.95f : 0.28f));
        return rooms && ui.clicked(x, y, w, h);
    }
}
