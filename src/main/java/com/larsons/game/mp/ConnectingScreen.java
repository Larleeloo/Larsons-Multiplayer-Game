package com.larsons.game.mp;

import com.larsons.game.net.Session;
import com.larsons.game.ui.Theme;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/** Waiting to be let in: what is happening, and a way back. */
final class ConnectingScreen extends Screen {

    private final Screen back;
    private final Backdrop backdrop;
    private double waited;

    ConnectingScreen(Arcade arcade, Screen back) {
        super(arcade);
        this.back = back;
        this.backdrop = new Backdrop(arcade);
    }

    @Override
    public void update(double dt) {
        waited += dt;
        Session s = arcade.session();
        if (s == null) {
            arcade.show(back);
            return;
        }
        if (s.joined()) arcade.show(arcade.lobbyScreen());
    }

    /** Joining {@code place} came to nothing ({@code why}): back where the player came from, saying so. */
    void failed(String place, String why) {
        String text = why.contains(place) ? why : "Could not join " + place + ". " + why;
        if (back instanceof JoinScreen j) {
            j.error(text);
            arcade.show(j);
        } else if (back instanceof ServerScreen) {
            arcade.toast(text, Theme.WARNING);
            arcade.show(back);
        } else {
            // (a lobby opened here only to be joined goes with it)
            arcade.stopServer();
            arcade.show(new LaunchScreen(arcade, text));
        }
    }

    @Override
    public void render(double dt) {
        backdrop.draw(dt, true);
        ui.begin();
        Session s = arcade.session();
        float w = Math.min(520, ui.width() - 40), h = 190, x = (ui.width() - w) / 2, y = (ui.height() - h) / 2;
        ui.panel(x, y, w, h);
        String what = s == null ? "" : switch (s.status()) {
            case CONNECTING -> "Connecting to " + arcade.sessionPlace() + "...";
            case JOINING -> "Connected. Waiting for the host to let you in...";
            case IN -> "In! Stepping into the arcade...";
            case CLOSED -> "The connection closed.";
        };
        Neon.heading(ui, "Joining", null, x + 24, y + 18, w - 48);
        ui.text(ui.body, what, x + 24, y + 78, Theme.ITEM);
        float dots = (float) (waited % 1.2 / 1.2);
        ui.bar(x + 24, y + 110, w - 48, 6, dots, Theme.ACCENT);
        if (waited > 6) {
            Neon.note(ui, "Taking a while: check the address and port, and that the host's router forwards the port"
                    + " (TCP and UDP).", x + 24, y + 124, w - 48);
        }
        boolean cancel = ui.button("Cancel", x + w - 140, y + h - 52, 116, 36)
                || ui.input().pressed(GLFW_KEY_ESCAPE);
        if (cancel) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            arcade.leaveLobby();
            arcade.show(back);
        }
        ui.end();
    }
}
