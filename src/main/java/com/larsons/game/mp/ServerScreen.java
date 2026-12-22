package com.larsons.game.mp;

import com.larsons.game.net.Addresses;
import com.larsons.game.input.Input;
import com.larsons.game.net.Server;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * The host's dashboard while a lobby is open here: who is in it (their
 * tokens, ping, how long they have been in, and buttons to give them tokens
 * and tickets, remove or ban them), what has happened, the accounts kept here
 * (with a way to give each tokens and tickets, and to reset a forgotten PIN)
 * and the bans, a line to say to everyone, where players find this computer,
 * the looter-shooter's switch - and the way into the lobby, or to close it. Players' addresses are not
 * shown: the host never keeps them, except in a ban.
 *
 * <p>Giving opens a little window over the rest ({@link #giveWindow}): how
 * many tokens and tickets, typed or added ten, a hundred or a thousand at a
 * press, then Give - or Take back, for a slip.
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
    /** The give window: open, for whom (an account's name; null: everyone in the lobby), how many of each. */
    private boolean giving;
    private String giveTo;
    private final Field giveTokens = Field.digits("", 7), giveTickets = Field.digits("", 7);
    /** --open=give: the window to open for the first account in the lobby, once there is one; with these amounts. */
    private boolean giveFirst;
    private String giveAsked = "";
    /** What the host gave last, said on the right for a few seconds. */
    private String notice;
    private double noticeUntil;

    ServerScreen(Arcade arcade) {
        super(arcade);
        this.backdrop = new Backdrop(arcade);
        // (--open=accounts or bans: that list showing, as the README's pictures were taken)
        String open = arcade.options().open();
        if ("accounts".equals(open)) tab = 1;
        else if ("bans".equals(open)) tab = 2;
        // (--open=give[:tokens[:tickets]]: the give window for the first player in; give-all: for everyone)
        if (open != null && open.startsWith("give")) {
            giveAsked = open.contains(":") ? open.substring(open.indexOf(':') + 1) : "";
            if (open.startsWith("give-all")) openGive(null);
            else giveFirst = true;
        }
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
        if (giveFirst) {
            for (Server.AccountInfo a : s.accounts()) {
                if (!a.online()) continue;
                giveFirst = false;
                openGive(a.name());
                break;
            }
        }
        // the give window takes the keys and the pointer: the screen beneath reads none
        boolean wasMuted = in.muted();
        if (giving) in.setMuted(true);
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
        if (ui.button("Give everyone...", cx + leftW - 170, cy - 4, 170, 28, false, !players.isEmpty())) openGive(null);
        float ty = cy + 30;
        float[] col = {0, leftW * 0.27f, leftW * 0.40f, leftW * 0.51f, leftW * 0.62f, leftW * 0.74f, leftW * 0.87f};
        String[] head = {"Name", "Tokens", "Ping", "In for", "", "", ""};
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
            if (ui.button("Give...", cx + col[4], ty, col[5] - col[4] - 6, 26)) openGive(p.name());
            if (ui.button("Remove", cx + col[5], ty, col[6] - col[5] - 6, 26)) s.kick(p.id(), "");
            if (sureButton("ban:" + p.id(), "Ban", cx + col[6], ty, leftW - col[6], 26)) {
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
        if (notice != null && time < noticeUntil) ui.paragraph(ui.small, notice, rightX, ry, rightW, Theme.OK);

        float by = y + h - 62;
        looterShooter(s, rightX, Math.max(ry + 44, by - 194), rightW);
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
        in.setMuted(wasMuted);
        if (giving) giveWindow(s, in);
        ui.end();
    }

    /** The looter-shooter's switch: whether cabinet 3 opens its room or plays its old game. */
    private void looterShooter(Server s, float x, float y, float w) {
        boolean open = s.arenaWanted();
        double[] load = s.arenaLoad();
        ui.text(ui.body, "The looter-shooter", x, y, Theme.TITLE);
        ui.text(ui.small, load != null ? String.format(Locale.ROOT, "Open at cabinet 3  \u00b7  %.0f in it  \u00b7  a tick takes %.2f ms", load[2], load[0])
                : open ? "Opening..." : "Closed: cabinet 3 plays Lucky Draw", x, y + 26, open ? Theme.OK : Theme.HINT);
        if (ui.button(open ? "Close it" : "Open it", x, y + 50, w / 2 - 6, 36)) s.arena(!open);
        if (ui.button("Its page", x + w / 2 + 6, y + 50, w / 2 - 6, 36)) arcade.show(new ShooterPage(arcade, this));
    }

    /** The give window, for {@code to} (an account's name; null: everyone in the lobby), its amounts empty. */
    private void openGive(String to) {
        giving = true;
        giveTo = to;
        String[] asked = giveAsked.split(":");
        giveTokens.text = asked.length > 0 ? asked[0].replaceAll("\\D", "") : "";
        giveTickets.text = asked.length > 1 ? asked[1].replaceAll("\\D", "") : "";
        giveAsked = "";
        Field.stopTyping();
    }

    /**
     * The give window over the screen: whom it is for and what they have, how
     * many tokens and tickets (typed, or added ten, a hundred or a thousand at
     * a press), and Give, Take back (for a slip: never below none) or Cancel.
     */
    private void giveWindow(Server s, Input in) {
        List<Server.PlayerInfo> players = s.players();
        Server.AccountInfo account = null;
        if (giveTo != null) for (Server.AccountInfo a : s.accounts()) if (a.name().equals(giveTo)) account = a;
        float w = Math.min(600, ui.width() - 40), h = Math.min(330, ui.height() - 40);
        float x = (ui.width() - w) / 2, y = (ui.height() - h) / 2;
        ui.scrim();
        ui.panel(x, y, w, h);
        float cx = x + 24, cy = y + 18, cw = w - 48;
        String title, sub;
        if (giveTo == null) {
            title = "Give everyone in the lobby";
            sub = players.isEmpty() ? "No one is in the lobby now." : "Each of the " + Tokens.count(players.size(),
                    "player") + " in it gets the same, and is told at once.";
        } else {
            title = "Give " + giveTo;
            sub = account == null ? "" : giveTo + " has " + Tokens.count(account.tokens(), "token") + " and "
                    + Tokens.count(account.tickets(), "ticket") + (account.online() ? ", and is in the lobby: told"
                    + " at once." : ", and is not in the lobby: told when they next join.");
        }
        cy += Neon.heading(ui, Ui.fit(ui.large, title, cw), sub, cx, cy, cw) + 6;

        float labelW = 96, fieldW = 160, qx = cx + labelW + fieldW + 14;
        boolean enter = false;
        Neon.label(ui, "Tokens", cx, cy, 38);
        enter |= giveTokens.draw(ui, cx + labelW, cy, fieldW, 38, "0");
        more(giveTokens, qx, cy, cx + cw - qx);
        cy += 50;
        Neon.label(ui, "Tickets", cx, cy, 38);
        enter |= giveTickets.draw(ui, cx + labelW, cy, fieldW, 38, "0");
        more(giveTickets, qx, cy, cx + cw - qx);
        cy += 54;

        long tokens = amount(giveTokens), tickets = amount(giveTickets);
        boolean tooMany = tokens > Server.MAX_GIFT || tickets > Server.MAX_GIFT;
        boolean ok = (tokens > 0 || tickets > 0) && !tooMany && (giveTo != null ? account != null : !players.isEmpty());
        if (tooMany) {
            ui.paragraph(ui.small, "At most " + String.format(Locale.ROOT, "%,d", Server.MAX_GIFT) + " of each at a"
                    + " time.", cx, cy, cw, Theme.WARNING);
        } else {
            Neon.note(ui, "Take back takes them away again, for a slip (never below none).", cx, cy, cw);
        }

        float by = y + h - 62, bw = (cw - 24) / 3;
        if (ui.button("Give", cx, by, bw, 42, false, ok) || (enter && ok)) give(s, tokens, tickets, players.size());
        else if (ui.button("Take back", cx + bw + 12, by, bw, 42, false, ok)) give(s, -tokens, -tickets, players.size());
        if (ui.button("Cancel", cx + 2 * (bw + 12), by, bw, 42)) giving = false;
        if (!Field.anyTyping() && in.pressed(GLFW_KEY_ESCAPE)) {
            in.consumeKey(GLFW_KEY_ESCAPE);
            giving = false;
        }
        if (!giving) Field.stopTyping();
    }

    /** +10, +100, +1,000: added to what {@code f} says (no more than the most at a time). */
    private void more(Field f, float x, float y, float w) {
        long[] adds = {10, 100, 1000};
        float bw = Math.min(84, (w - 12) / 3);
        for (long a : adds) {
            if (ui.button(String.format(Locale.ROOT, "+%,d", a), x, y, bw, 38)) {
                f.text = String.valueOf(Math.min(Server.MAX_GIFT, Math.max(0, amount(f)) + a));
            }
            x += bw + 6;
        }
    }

    /** The number a field says (none: 0). */
    private static long amount(Field f) {
        String t = f.text.strip();
        if (t.isEmpty()) return 0;
        try {
            return Long.parseLong(t);
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }

    /** Give (or, below none, take back) and say so on the right; the window closes. */
    private void give(Server s, long tokens, long tickets, int inLobby) {
        s.give(giveTo, tokens, tickets);
        notice = "You " + Tokens.gift(tokens, tickets, giveTo == null ? "everyone in the lobby" : giveTo)
                + (giveTo == null && inLobby > 1 ? ", each." : ".");
        noticeUntil = time + 8;
        giving = false;
    }

    /**
     * The accounts kept here: what each has, when it was last seen, giving it
     * tokens and tickets, and resetting a forgotten PIN.
     */
    private void accounts(Server s, List<Server.AccountInfo> list, float x, float y, float w, float h) {
        float[] col = {8, w * 0.25f, w * 0.36f, w * 0.46f, w * 0.53f, w * 0.73f, w * 0.85f};
        String[] head = {"Account", "Tokens", "Tickets", "Prizes", "Last seen", "", ""};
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
            if (ui.button("Give...", x + col[5], ry, col[6] - col[5] - 6, 24)) openGive(a.name());
            if (a.pinReset()) {
                ui.text(ui.tiny, "PIN reset", x + col[6], ry + 6, Theme.HINT);
            } else if (sureButton("pin:" + a.name(), "Reset PIN", x + col[6], ry, w - col[6] - 8, 24)) {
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
