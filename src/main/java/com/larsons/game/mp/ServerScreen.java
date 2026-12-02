package com.larsons.game.mp;

import com.larsons.game.net.Addresses;
import com.larsons.game.net.Server;
import com.larsons.game.ui.Theme;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * The host's dashboard while a lobby is open here: who is in it (their
 * tokens, ping, how long they have been in, and buttons to remove or ban
 * them), what has happened, the accounts kept here (with a way to reset a
 * forgotten PIN) and the bans, a line to say to everyone, where players find
 * this computer - and the way into the lobby, or to close it. Players'
 * addresses are not shown: the host never keeps them, except in a ban.
 */
final class ServerScreen extends Screen {

    private final Backdrop backdrop;
    private final Field say = Field.text("", 160);
    private final List<String> lan = Addresses.lan();
    private final CompletableFuture<String> internet = Addresses.publicAddress();
    private float logScroll;
    private boolean confirmClose;
    /** The lower list: what has happened, the accounts, or the bans. */
    private int tab;
    /** A button waiting to be pressed again to be sure ("ban:3", "pin:Larson"), and until when. */
    private String sure;
    private double sureUntil, time;

    ServerScreen(Arcade arcade) {
        super(arcade);
        this.backdrop = new Backdrop(arcade);
        // (--open=accounts or bans: that list showing, as the README's pictures were taken)
        String open = arcade.options().open();
        if ("accounts".equals(open)) tab = 1;
        else if ("bans".equals(open)) tab = 2;
    }

    @Override
    public void update(double dt) {
        time += dt;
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
        float[] col = {0, leftW * 0.30f, leftW * 0.47f, leftW * 0.59f, leftW * 0.70f, leftW * 0.85f};
        String[] head = {"Name", "Tokens", "Ping", "In for", "", ""};
        for (int i = 0; i < head.length; i++) ui.text(ui.tiny, head[i], cx + col[i], ty, Theme.HINT);
        ty += 20;
        if (players.isEmpty()) {
            ui.text(ui.small, "No one yet. Give players your address and port (right).", cx, ty, Theme.ITEM_DISABLED);
            ty += 26;
        }
        int shown = 0;
        for (Server.PlayerInfo p : players) {
            if (shown++ >= 8) {
                ui.text(ui.small, "and " + (players.size() - 8) + " more", cx, ty, Theme.ITEM_DISABLED);
                ty += 24;
                break;
            }
            ui.rect(cx, ty - 2, leftW, 30, Theme.withAlpha(Theme.BUTTON, shown % 2 == 0 ? 0.5f : 0.25f));
            String name = p.name() + (p.cabinet() == null ? "" : "  (at " + p.cabinet() + ")");
            ui.text(ui.small, Neon.fit(ui, name, col[1] - 8), cx + col[0] + 4, ty + 5, Theme.ITEM);
            ui.text(ui.small, String.format(Locale.ROOT, "%,d", p.tokens()), cx + col[1], ty + 5, Theme.ITEM);
            ui.text(ui.small, p.pingMs() < 0 ? "-" : p.pingMs() + " ms" + (p.udp() ? "" : " (TCP)"), cx + col[2],
                    ty + 5, p.pingMs() > 150 ? Theme.WARNING : Theme.ITEM);
            ui.text(ui.small, time(p.seconds()), cx + col[3], ty + 5, Theme.ITEM);
            if (ui.button("Remove", cx + col[4], ty, col[5] - col[4] - 6, 26)) s.kick(p.id(), "");
            if (sureButton("ban:" + p.id(), "Ban", cx + col[5], ty, leftW - col[5], 26)) {
                s.ban(p.id(), "");
            }
            ty += 32;
        }

        // --- what has happened, the accounts, the bans
        ty += 10;
        List<Server.AccountInfo> accounts = s.accounts();
        List<Server.BanInfo> bans = s.bans();
        String[] tabs = {"What has happened", "Accounts (" + accounts.size() + ")", "Bans (" + bans.size() + ")"};
        float tx = cx;
        for (int i = 0; i < tabs.length; i++) {
            float tw = ui.body.width(tabs[i]) + 18;
            if (ui.button(tabs[i], tx, ty - 4, tw, 28, tab == i, true)) tab = i;
            tx += tw + 6;
        }
        ty += 32;
        float logH = y + h - 80 - ty;
        ui.rect(cx, ty, leftW, logH, Theme.withAlpha(Theme.SOOT, 0.6f));
        if (tab == 0) {
            List<String> log = s.log();
            float line = ui.small.lineHeight() + 2;
            float total = log.size() * line;
            if (ui.hover(cx, ty, leftW, logH)) logScroll -= (float) in.scroll() * 3 * line;
            logScroll = Math.max(0, Math.min(Math.max(0, total - logH), logScroll));
            ui.clip(cx, ty, leftW, logH);
            // the newest at the foot, scrolled up from there
            float ly = ty + logH - 6 - total + logScroll;
            for (String l : log) {
                if (ly > ty - line && ly < ty + logH) ui.text(ui.small, Neon.fit(ui, l, leftW - 16), cx + 8, ly, Theme.ITEM);
                ly += line;
            }
            ui.unclip();
        } else if (tab == 1) {
            accounts(s, accounts, cx, ty, leftW, logH);
        } else {
            bans(s, bans, cx, ty, leftW, logH);
        }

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

    /** The accounts kept here: what each has, when it was last seen, and resetting a forgotten PIN. */
    private void accounts(Server s, List<Server.AccountInfo> list, float x, float y, float w, float h) {
        float[] col = {8, w * 0.27f, w * 0.39f, w * 0.51f, w * 0.60f, w * 0.80f};
        String[] head = {"Account", "Tokens", "Tickets", "Prizes", "Last seen", ""};
        for (int i = 0; i < head.length; i++) ui.text(ui.tiny, head[i], x + col[i], y + 4, Theme.HINT);
        Path folder = s.vaultFolder();
        float top = y + 24, bottom = y + h - (folder != null ? 22 : 4), row = 28;
        if (list.isEmpty()) {
            ui.text(ui.small, "No accounts yet: each player makes one the first time they join.", x + 8, top,
                    Theme.ITEM_DISABLED);
        }
        // as many rows as fit; the last says how many more there are when they do not all fit
        int fit = Math.max(1, (int) ((bottom - top) / row));
        int shown = list.size() <= fit ? list.size() : fit - 1;
        float ry = top;
        for (int i = 0; i < shown; i++) {
            Server.AccountInfo a = list.get(i);
            String name = a.name() + (a.online() ? "  (in)" : "") + (a.banned() ? "  (banned)" : "");
            ui.text(ui.small, Neon.fit(ui, name, col[1] - col[0] - 6), x + col[0], ry + 4,
                    a.banned() ? Theme.WARNING : a.online() ? Theme.OK : Theme.ITEM);
            ui.text(ui.small, String.format(Locale.ROOT, "%,d", a.tokens()), x + col[1], ry + 4, Theme.ITEM);
            ui.text(ui.small, String.format(Locale.ROOT, "%,d", a.tickets()), x + col[2], ry + 4, Theme.ITEM);
            ui.text(ui.small, String.valueOf(a.prizes()), x + col[3], ry + 4, Theme.ITEM);
            ui.text(ui.small, seen(a.lastSeen()), x + col[4], ry + 4, Theme.ITEM);
            if (a.pinReset()) {
                ui.text(ui.tiny, "PIN reset", x + col[5], ry + 6, Theme.HINT);
            } else if (sureButton("pin:" + a.name(), "Reset PIN", x + col[5], ry, w - col[5] - 8, 24)) {
                s.resetPin(a.name());
            }
            ry += row;
        }
        if (shown < list.size()) {
            ui.text(ui.small, "and " + (list.size() - shown) + " more (the dedicated server's accounts command lists"
                    + " them all)", x + 8, ry + 4, Theme.ITEM_DISABLED);
        }
        if (folder != null) {
            ui.text(ui.tiny, Neon.fit(ui, "Kept encrypted in " + folder, w - 16), x + 8, y + h - 18, Theme.ITEM_DISABLED);
        }
    }

    /** The bans: whose, why, when, and lifting one. */
    private void bans(Server s, List<Server.BanInfo> list, float x, float y, float w, float h) {
        float ry = y + 8;
        if (list.isEmpty()) {
            ui.paragraph(ui.small, "No bans. Ban a player while they are in the lobby (Ban, above): their account, and"
                    + " the internet address they are on, are kept out. That address is the only one this lobby ever"
                    + " keeps.", x + 8, ry, w - 16, Theme.ITEM_DISABLED);
            return;
        }
        for (Server.BanInfo b : list) {
            if (ry > y + h - 30) break;
            String what = (b.account() == null ? "An address" : b.account()) + (b.address() ? " and their address" : "")
                    + (b.why() == null || b.why().isBlank() ? "" : ": " + b.why());
            ui.text(ui.small, Neon.fit(ui, what, w - 150), x + 8, ry + 5, Theme.ITEM);
            if (sureButton("unban:" + b.index() + ":" + b.when(), "Lift the ban", x + w - 136, ry, 128, 26)) {
                s.unban(b.index());
            }
            ry += 32;
        }
    }

    /** A button pressed twice to be sure: the first press asks "Sure?" for a few seconds. */
    private boolean sureButton(String key, String label, float x, float y, float w, float h) {
        boolean asking = key.equals(sure) && time < sureUntil;
        if (ui.button(asking ? "Sure?" : label, x, y, w, h, asking, true)) {
            if (asking) {
                sure = null;
                return true;
            }
            sure = key;
            sureUntil = time + 3;
        }
        return false;
    }

    /** When an account was last seen ({@code Instant} text), in this computer's time: "2026-12-02 09:30". */
    static String seen(String instant) {
        if (instant == null || instant.isBlank()) return "-";
        try {
            return java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
                    .format(java.time.Instant.parse(instant).atZone(java.time.ZoneId.systemDefault()));
        } catch (RuntimeException e) {
            return instant;
        }
    }

    /** "45 s", "12 min", "2 h 5 min". */
    static String time(double seconds) {
        long s = (long) seconds;
        if (s < 60) return s + " s";
        if (s < 3600) return (s / 60) + " min";
        return (s / 3600) + " h " + (s % 3600 / 60) + " min";
    }
}
