package com.larsons.game.mp;

import com.larsons.game.net.Addresses;
import com.larsons.game.net.Server;
import com.larsons.game.ui.Theme;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * The host's dashboard while a lobby is open here: who is in it (their
 * address, ping, how long they have been in, and a button to remove them),
 * what has happened, a line to say to everyone, where players find this
 * computer - and the way into the lobby, or to close it.
 */
final class ServerScreen extends Screen {

    private final Backdrop backdrop;
    private final Field say = Field.text("", 160);
    private final List<String> lan = Addresses.lan();
    private final CompletableFuture<String> internet = Addresses.publicAddress();
    private float logScroll;
    private boolean confirmClose;

    ServerScreen(Arcade arcade) {
        super(arcade);
        this.backdrop = new Backdrop(arcade);
    }

    @Override
    public void update(double dt) {
        Server s = arcade.server();
        if (s == null || !s.running()) {
            arcade.stopServer();
            arcade.show(new LaunchScreen(arcade, "The lobby closed."));
        }
    }

    @Override
    public void render(double dt) {
        backdrop.draw(dt, true);
        Server s = arcade.server();
        if (s == null) return;
        ui.begin();
        var in = ui.input();
        boolean inLobby = arcade.session() != null && arcade.session().joined();
        if (!Field.anyTyping() && in.pressed(GLFW_KEY_ESCAPE)) {
            in.consumeKey(GLFW_KEY_ESCAPE);
            if (confirmClose) confirmClose = false;
            else if (inLobby) arcade.show(arcade.lobbyScreen());
            else confirmClose = true;
        }
        float w = Math.min(1120, ui.width() - 40), h = Math.min(700, ui.height() - 40);
        float x = (ui.width() - w) / 2, y = (ui.height() - h) / 2;
        ui.scrim();
        ui.panel(x, y, w, h);
        float cx = x + 24, cy = y + 18, cw = w - 48;
        String sub = String.format(Locale.ROOT, "Open on port %d (%s)  ·  up %s  ·  a tick takes %.2f ms (worst %.2f)",
                s.port(), s.udpOpen() ? "TCP and UDP" : "TCP only", time(s.uptime()), s.tickMs(), s.worstTickMs());
        cy += Neon.heading(ui, s.config().name(), sub, cx, cy, cw);
        float leftW = cw * 0.6f, rightX = cx + leftW + 24, rightW = cw - leftW - 24;

        // --- who is here
        List<Server.PlayerInfo> players = s.players();
        ui.text(ui.body, "Players  " + players.size() + " / " + s.config().maxPlayers(), cx, cy, Theme.TITLE);
        float ty = cy + 30;
        float[] col = {0, leftW * 0.30f, leftW * 0.60f, leftW * 0.72f, leftW * 0.85f};
        String[] head = {"Name", "Address", "Ping", "In for", ""};
        for (int i = 0; i < head.length; i++) ui.text(ui.tiny, head[i], cx + col[i], ty, Theme.HINT);
        ty += 20;
        if (players.isEmpty()) {
            ui.text(ui.small, "No one yet. Give players your address and port (right).", cx, ty, Theme.ITEM_DISABLED);
            ty += 26;
        }
        int shown = 0;
        for (Server.PlayerInfo p : players) {
            if (shown++ >= 10) {
                ui.text(ui.small, "and " + (players.size() - 10) + " more", cx, ty, Theme.ITEM_DISABLED);
                ty += 24;
                break;
            }
            ui.rect(cx, ty - 2, leftW, 30, Theme.withAlpha(Theme.BUTTON, shown % 2 == 0 ? 0.5f : 0.25f));
            ui.text(ui.small, Neon.fit(ui, p.name(), col[1] - 8), cx + col[0] + 4, ty + 5, Theme.ITEM);
            ui.text(ui.small, Neon.fit(ui, p.address(), col[2] - col[1] - 8), cx + col[1], ty + 5, Theme.ITEM);
            ui.text(ui.small, p.pingMs() < 0 ? "-" : p.pingMs() + " ms" + (p.udp() ? "" : " (TCP)"), cx + col[2],
                    ty + 5, p.pingMs() > 150 ? Theme.WARNING : Theme.ITEM);
            ui.text(ui.small, time(p.seconds()), cx + col[3], ty + 5, Theme.ITEM);
            if (ui.button("Remove", cx + col[4], ty, leftW - col[4], 26)) s.kick(p.id(), "");
            ty += 32;
        }

        // --- what has happened
        ty += 10;
        ui.text(ui.body, "What has happened", cx, ty, Theme.TITLE);
        ty += 28;
        float logH = y + h - 80 - ty;
        List<String> log = s.log();
        float line = ui.small.lineHeight() + 2;
        float total = log.size() * line;
        if (ui.hover(cx, ty, leftW, logH)) logScroll -= (float) in.scroll() * 3 * line;
        logScroll = Math.max(0, Math.min(Math.max(0, total - logH), logScroll));
        ui.rect(cx, ty, leftW, logH, Theme.withAlpha(Theme.SOOT, 0.6f));
        ui.clip(cx, ty, leftW, logH);
        // the newest at the foot, scrolled up from there
        float ly = ty + logH - 6 - total + logScroll;
        for (String l : log) {
            if (ly > ty - line && ly < ty + logH) ui.text(ui.small, Neon.fit(ui, l, leftW - 16), cx + 8, ly, Theme.ITEM);
            ly += line;
        }
        ui.unclip();

        // --- the right: where players find this computer, saying something, the way in and out
        float ry = cy;
        ui.text(ui.body, "Where players find you", rightX, ry, Theme.TITLE);
        ry += 30;
        String local = lan.isEmpty() ? null : lan.get(0);
        String pub = internet.isDone() ? internet.getNow(null) : "";
        ui.text(ui.small, "On your network", rightX, ry, Theme.HINT);
        ui.text(ui.body, local == null ? "none found" : local + ":" + s.port(), rightX + 140, ry - 2,
                Theme.ITEM_SELECTED);
        ry += 24;
        ui.text(ui.small, "Over the internet", rightX, ry, Theme.HINT);
        ui.text(ui.body, pub == null ? "not found" : pub.isEmpty() ? "finding..." : pub + ":" + s.port(),
                rightX + 140, ry - 2, Theme.ITEM_SELECTED);
        ry += 28;
        ry += Neon.note(ui, "Players outside your home need port " + s.port() + " (TCP and UDP) forwarded on your"
                + " router to " + (local == null ? "this computer" : local) + ".", rightX, ry, rightW) + 18;

        ui.text(ui.body, "Say to everyone", rightX, ry, Theme.TITLE);
        ry += 30;
        boolean send = say.draw(ui, rightX, ry, rightW - 90, 36, "A message from the host");
        send |= ui.button("Send", rightX + rightW - 80, ry, 80, 36);
        if (send && !say.text.isBlank()) {
            s.say(say.text);
            say.text = "";
        }
        ry += 56;

        float by = y + h - 62;
        if (ui.button(inLobby ? "Back into the lobby" : "Join the lobby", rightX, by - 52, rightW, 42)) {
            if (inLobby) {
                arcade.show(arcade.lobbyScreen());
            } else {
                arcade.join("127.0.0.1", s.port());
                arcade.show(new ConnectingScreen(arcade, this));
            }
        }
        if (confirmClose) {
            ui.text(ui.small, "Close it? Everyone in it is sent home.", rightX, by - 80, Theme.WARNING);
            if (ui.button("Yes, close it", rightX, by, rightW / 2 - 6, 42)) {
                arcade.leaveLobby();
                arcade.stopServer();
                arcade.show(new LaunchScreen(arcade, "You closed the lobby."));
            }
            if (ui.button("Keep it open", rightX + rightW / 2 + 6, by, rightW / 2 - 6, 42)) confirmClose = false;
        } else if (ui.button("Close the lobby", rightX, by, rightW, 42)) {
            confirmClose = true;
        }
        ui.end();
    }

    /** "45 s", "12 min", "2 h 5 min". */
    static String time(double seconds) {
        long s = (long) seconds;
        if (s < 60) return s + " s";
        if (s < 3600) return (s / 60) + " min";
        return (s / 3600) + " h " + (s % 3600 / 60) + " min";
    }
}
