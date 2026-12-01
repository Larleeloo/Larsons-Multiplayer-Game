package com.larsons.game.mp;

import com.larsons.game.net.Addresses;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.ui.Theme;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * Setting up a lobby to host: its name, its welcome, the port (four digits,
 * the one to forward on the router), how many may join - and this
 * computer's addresses, for the players: the one on the home network, and
 * the one the internet sees once the port is forwarded. "Host a lobby" goes
 * on to the host's dashboard ({@link ServerScreen}); "Host and play" steps
 * into the lobby.
 */
final class HostScreen extends Screen {

    private final boolean play;
    private final Backdrop backdrop;
    private final Field name, welcome, port, player;
    private int maxPlayers;
    private String error;
    private final List<String> lan;
    private final CompletableFuture<String> internet;
    private float scroll;

    HostScreen(Arcade arcade, boolean play) {
        super(arcade);
        this.play = play;
        this.backdrop = new Backdrop(arcade);
        LobbySettings ls = arcade.lobby();
        name = Field.text(ls.serverName, Protocol.MAX_NAME + 12);
        welcome = Field.text(ls.welcome, Protocol.MAX_CHAT);
        int p = arcade.options().port() > 0 ? arcade.options().port() : ls.hostPort;
        port = Field.digits(String.valueOf(p), 4);
        player = Field.text(ls.name, Protocol.MAX_NAME);
        maxPlayers = ls.maxPlayers;
        lan = Addresses.lan();
        internet = Addresses.publicAddress();
    }

    @Override
    public void render(double dt) {
        backdrop.draw(dt, true);
        ui.begin();
        var in = ui.input();
        if (!Field.anyTyping() && in.pressed(GLFW_KEY_ESCAPE)) {
            in.consumeKey(GLFW_KEY_ESCAPE);
            arcade.show(new LaunchScreen(arcade));
            ui.end();
            return;
        }
        float w = Math.min(640, ui.width() - 40), h = Math.min(ui.height() - 40, 660);
        float x = Math.max(20, ui.width() * 0.045f), y = (ui.height() - h) / 2;
        ui.panel(x, y, w, h);
        float cx = x + 26, cw = w - 52, cy = y + 20;
        cy += Neon.heading(ui, play ? "Host and play" : "Host a lobby",
                play ? "Your computer runs the lobby and you play in it. Friends join with your address and port."
                        : "Your computer runs the lobby for others to join. You can step in too, from the host's"
                        + " screen.", cx, cy, cw);
        cy += 8;
        float lw = 170, fx = cx + lw, fw = cw - lw, rh = 38, gap = 10;
        Neon.label(ui, "Lobby name", cx, cy, rh);
        name.draw(ui, fx, cy, fw, rh, "Larson's Arcade");
        cy += rh + gap;
        Neon.label(ui, "Welcome message", cx, cy, rh);
        welcome.draw(ui, fx, cy, fw, rh, "Said to each player as they arrive");
        cy += rh + gap;
        Neon.label(ui, "Port", cx, cy, rh);
        boolean go = port.draw(ui, fx, cy, 110, rh, "7777");
        ui.text(ui.small, "4 digits, " + Protocol.MIN_PORT + " to " + Protocol.MAX_PORT, fx + 124, cy + 11,
                Theme.ITEM_DISABLED);
        cy += rh + gap;
        Neon.label(ui, "Most players", cx, cy, rh);
        double v = ui.slider(fx, cy + 8, fw - 70, 22, (maxPlayers - 2) / (double) (Protocol.MAX_PLAYERS - 2));
        maxPlayers = 2 + (int) Math.round(v * (Protocol.MAX_PLAYERS - 2));
        ui.text(ui.body, String.valueOf(maxPlayers), fx + fw - 50, cy + 8, Theme.ITEM);
        cy += rh + gap;
        if (play) {
            Neon.label(ui, "Your name", cx, cy, rh);
            go |= player.draw(ui, fx, cy, fw, rh, "Player");
            cy += rh + gap;
        }

        // where players find this computer
        cy += 6;
        int p = parsePort();
        String local = lan.isEmpty() ? null : lan.get(0);
        String pub = internet.isDone() ? internet.getNow(null) : "";
        float bh = 150;
        ui.plate(cx, cy, cw, bh, null);
        float ty = cy + 10;
        ui.text(ui.body, "Where players find you", cx + 12, ty, Theme.TITLE);
        ty += 28;
        row("On your network", local == null ? "no network found" : local + ":" + port.text, cx + 12, ty, cw - 24);
        ty += 22;
        row("Over the internet", pub == null ? "could not be found (no internet?)"
                : pub.isEmpty() ? "finding..." : pub + ":" + port.text, cx + 12, ty, cw - 24);
        ty += 26;
        Neon.note(ui, "For players outside your home, forward port " + (p > 0 ? p : port.text) + " - TCP and UDP both -"
                + " on your router to " + (local == null ? "this computer" : local) + " (look for \"port forwarding\""
                + " in its settings). Players on your own network use the first address and need no forwarding.",
                cx + 12, ty, cw - 24);
        cy += bh + 14;

        if (error != null) {
            cy += ui.paragraph(ui.small, error, cx, cy, cw, Theme.WARNING) + 8;
        }
        float by = y + h - 60;
        go |= ui.button(play ? "Open and play" : "Open the lobby", cx, by, 220, 42);
        if (ui.button("Back", cx + cw - 120, by, 120, 42)) {
            arcade.show(new LaunchScreen(arcade));
            ui.end();
            return;
        }
        if (go) open();
        ui.end();
    }

    private void row(String what, String value, float x, float y, float w) {
        ui.text(ui.small, what, x, y, Theme.HINT);
        ui.text(ui.body, value, x + 150, y - 2, Theme.ITEM_SELECTED);
    }

    private int parsePort() {
        try {
            int p = Integer.parseInt(port.text.trim());
            return Protocol.validPort(p) ? p : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void open() {
        Field.stopTyping();
        int p = parsePort();
        if (p < 0) {
            error = "The port must be a number from " + Protocol.MIN_PORT + " to " + Protocol.MAX_PORT + ".";
            return;
        }
        LobbySettings ls = arcade.lobby();
        ls.serverName = name.text.isBlank() ? "Larson's Arcade" : name.text.strip();
        ls.welcome = welcome.text.strip();
        ls.maxPlayers = maxPlayers;
        ls.hostPort = p;
        if (play) {
            String n = Protocol.cleanName(player.text);
            ls.name = n.isEmpty() ? "Player" : n;
        }
        ls.save();
        String why = arcade.host(new Server.Config(p, ls.serverName, ls.welcome, maxPlayers, 60), false);
        if (why != null) {
            error = why;
            return;
        }
        if (play) {
            arcade.join("127.0.0.1", p);
            arcade.show(new ConnectingScreen(arcade, new ServerScreen(arcade)));
        } else {
            arcade.show(new ServerScreen(arcade));
        }
    }
}
