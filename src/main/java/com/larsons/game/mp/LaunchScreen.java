package com.larsons.game.mp;

import com.larsons.game.GameVersion;
import com.larsons.game.input.Action;
import com.larsons.game.ui.Theme;

/**
 * The launch prompt: host a lobby, connect to a host, or host and play -
 * and the player's look, the settings, what there is of the looter-shooter
 * so far, quitting - over the arcade seen from its doors, the player's
 * character standing in front.
 */
final class LaunchScreen extends Screen {

    private final Backdrop backdrop;
    private String notice;
    private double time;

    LaunchScreen(Arcade arcade) {
        this(arcade, null);
    }

    /** With {@code notice} shown (why the player is back here: the lobby closed, the line dropped). */
    LaunchScreen(Arcade arcade, String notice) {
        super(arcade);
        this.backdrop = new Backdrop(arcade);
        this.notice = notice;
    }

    @Override
    public void update(double dt) {
        time += dt;
    }

    @Override
    public void render(double dt) {
        backdrop.draw(dt, true);
        ui.begin();
        float w = ui.width(), h = ui.height();
        // a dark band down the left, for the words to stand on
        float bandW = Math.min(520, w * 0.44f);
        for (int i = 0; i < 16; i++) {
            float a = 0.78f * (1 - i / 16f);
            ui.rect(bandW * i / 16f, 0, bandW / 16f + 1, h, Theme.withAlpha(Theme.SOOT, a));
        }
        float x = Math.max(28, w * 0.045f), y = Math.max(30, h * 0.07f);
        Neon.logo(ui, x, y, (float) Math.min(1, time * 2.5));
        y += ui.title.lineHeight() + 4;
        ui.text(ui.body, "A multiplayer arcade lobby", x + 2, y, Theme.HINT);
        ui.text(ui.small, GameVersion.label(), x + 10 + ui.body.width("A multiplayer arcade lobby"), y + 4,
                Theme.ITEM_DISABLED);
        y += 46;

        float bw = Math.min(360, bandW - x - 20), bh = 50, gap = 12;
        if (big("Host a lobby", "Run a lobby on this computer for others to join", x, y, bw, bh)) {
            arcade.show(new HostScreen(arcade, false));
        }
        y += bh + gap;
        if (big("Connect to a host", "Join a lobby someone else is hosting", x, y, bw, bh)) {
            arcade.show(new JoinScreen(arcade));
        }
        y += bh + gap;
        if (big("Host and play", "Host a lobby and step into it yourself", x, y, bw, bh)) {
            arcade.show(new HostScreen(arcade, true));
        }
        y += bh + gap + 10;
        float half = (bw - gap) / 2;
        if (ui.button("Your look", x, y, half, 42)) arcade.show(new WardrobeScreen(arcade, this));
        if (ui.button("Settings", x + half + gap, y, half, 42)) arcade.settingsMenu().open(null);
        y += 42 + gap;
        if (ui.button("Looter-shooter", x, y, half, 42)) arcade.show(new ShooterPage(arcade, this));
        if (ui.button("Quit", x + half + gap, y, half, 42)) arcade.quit();
        y += 42 + 22;
        LobbySettings ls = arcade.lobby();
        ui.text(ui.small, "Playing as " + ls.name + (arcade.server() != null
                ? "  ·  hosting on port " + arcade.server().port() : ""), x, y, Theme.ITEM);
        y += 22;
        if (notice != null) {
            float nw = bw;
            float nh = ui.paragraphHeight(ui.small, notice, nw - 24) + 20;
            ui.plate(x, y, nw, nh, Theme.WARNING);
            ui.paragraph(ui.small, notice, x + 12, y + 10, nw - 24, Theme.WARNING);
            if (ui.clicked(x, y, nw, nh)) notice = null;
        }
        var in = ui.input();
        String keys = in.usingPad() ? "A: choose  ·  B: back" : in.label(Action.SETTINGS) + ": settings  ·  "
                + in.label(Action.FULLSCREEN) + ": full screen  ·  F12: screenshot";
        ui.text(ui.tiny, keys, x, h - 26, Theme.ITEM_DISABLED);
        ui.end();
    }

    /** A big button with a line under its name; whether it was pressed. */
    private boolean big(String label, String line, float x, float y, float w, float h) {
        boolean hot = ui.hover(x, y, w, h);
        boolean pressed = ui.button("", x, y, w, h);
        ui.text(ui.large, label, x + 16, y + 4, hot ? Theme.ITEM_SELECTED : Theme.TITLE);
        ui.text(ui.tiny, line, x + 17, y + h - ui.tiny.lineHeight() - 5, Theme.HINT);
        return pressed;
    }
}
