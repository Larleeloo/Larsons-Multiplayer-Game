package com.larsons.game.mp;

import com.larsons.game.net.Addresses;
import com.larsons.game.net.Protocol;
import com.larsons.game.ui.Theme;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * Connecting to a host: their address (an IP address like 203.0.113.7, or a
 * name, with {@code :port} or without), the port, the player's name - and
 * the places joined before, one click away.
 */
final class JoinScreen extends Screen {

    private final Backdrop backdrop;
    private final Field address, port, name;
    private String error;

    JoinScreen(Arcade arcade) {
        super(arcade);
        this.backdrop = new Backdrop(arcade);
        LobbySettings ls = arcade.lobby();
        address = Field.text(ls.lastAddress, 120);
        port = Field.digits(String.valueOf(ls.lastPort), 5);
        name = Field.text(ls.name, Protocol.MAX_NAME);
    }

    /** What went wrong the last time, to show under the fields. */
    void error(String why) {
        error = why;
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
        LobbySettings ls = arcade.lobby();
        float w = Math.min(620, ui.width() - 40), h = Math.min(ui.height() - 40, 560);
        float x = Math.max(20, ui.width() * 0.045f), y = (ui.height() - h) / 2;
        ui.panel(x, y, w, h);
        float cx = x + 26, cw = w - 52, cy = y + 20;
        cy += Neon.heading(ui, "Connect to a host", "Type the address the host gives you - on the same network the"
                + " host's local one (like 192.168.1.20), otherwise their internet one.", cx, cy, cw);
        cy += 8;
        float lw = 150, fx = cx + lw, fw = cw - lw, rh = 38, gap = 10;
        Neon.label(ui, "Address", cx, cy, rh);
        boolean go = address.draw(ui, fx, cy, fw, rh, "203.0.113.7 or 203.0.113.7:7777");
        cy += rh + gap;
        Neon.label(ui, "Port", cx, cy, rh);
        go |= port.draw(ui, fx, cy, 110, rh, String.valueOf(Protocol.DEFAULT_PORT));
        ui.text(ui.small, "unless the address has one", fx + 124, cy + 11, Theme.ITEM_DISABLED);
        cy += rh + gap;
        Neon.label(ui, "Your name", cx, cy, rh);
        go |= name.draw(ui, fx, cy, fw, rh, "Player");
        cy += rh + gap + 8;

        if (!ls.recent.isEmpty()) {
            ui.text(ui.body, "Joined before", cx, cy, Theme.TITLE);
            cy += 30;
            float bx = cx;
            for (String r : ls.recent) {
                float bw = Math.min(cw, ui.small.width(r) + 30);
                if (bx + bw > cx + cw) {
                    bx = cx;
                    cy += 40;
                }
                if (cy > y + h - 120) break;
                if (ui.button(r, bx, cy, bw, 34)) {
                    int colon = r.lastIndexOf(':');
                    if (colon > 0) {
                        address.text = r.substring(0, colon).replace("[", "").replace("]", "");
                        port.text = r.substring(colon + 1);
                    }
                }
                bx += bw + 8;
            }
            cy += 44;
        }
        if (error != null) ui.paragraph(ui.small, error, cx, cy, cw, Theme.WARNING);
        float by = y + h - 60;
        go |= ui.button("Connect", cx, by, 200, 42);
        if (ui.button("Back", cx + cw - 120, by, 120, 42)) {
            arcade.show(new LaunchScreen(arcade));
            ui.end();
            return;
        }
        if (go) connect();
        ui.end();
    }

    private void connect() {
        Field.stopTyping();
        int p;
        try {
            p = port.text.isBlank() ? Protocol.DEFAULT_PORT : Integer.parseInt(port.text.trim());
        } catch (NumberFormatException e) {
            error = "The port must be a number.";
            return;
        }
        Addresses.Target t;
        try {
            t = Addresses.parse(address.text, p);
        } catch (IllegalArgumentException e) {
            error = e.getMessage();
            return;
        }
        LobbySettings ls = arcade.lobby();
        String n = Protocol.cleanName(name.text);
        ls.name = n.isEmpty() ? "Player" : n;
        ls.save();
        error = null;
        arcade.join(t.host(), t.port());
        arcade.show(new ConnectingScreen(arcade, this));
    }
}
