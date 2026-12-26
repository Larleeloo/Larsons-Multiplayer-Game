package com.larsons.game.mp;

import com.larsons.game.GameVersion;
import com.larsons.game.gfx.Texture;
import com.larsons.game.input.Action;
import com.larsons.game.ui.Theme;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/**
 * The launch prompt: host a lobby, connect to a host, or host and play -
 * and straight to Stay Buried, the game at cabinet 3; the player's look,
 * the settings, quitting - over the arcade seen from its doors, the
 * player's character standing in front.
 */
final class LaunchScreen extends Screen {

    private final Backdrop backdrop;
    /** The sign on Stay Buried's cabinet (null: not read yet, or not in this copy). */
    private CompletableFuture<BufferedImage> reading;
    private Texture sign;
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
    public void enter() {
        Path file = arcade.settings().assets.resolve("shooter").resolve("pictures").resolve("sign.jpg");
        reading = CompletableFuture.supplyAsync(() -> {
            try {
                return Files.isRegularFile(file) ? ImageIO.read(file.toFile()) : null;
            } catch (IOException e) {
                System.err.println("[shooter] cannot read " + file + ": " + e.getMessage());
                return null;
            }
        });
    }

    @Override
    public void leave() {
        if (sign != null) sign.close();
        sign = null;
        reading = null;
    }

    @Override
    public void update(double dt) {
        time += dt;
        if (reading == null || !reading.isDone()) return;
        BufferedImage read = reading.join();
        reading = null;
        if (read != null) sign = Texture.of(read, false);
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
        y += bh + gap;
        float sh = Math.round(bw * 0.374f);
        if (stayBuried(x, y, bw, sh)) {
            arcade.show(new ShooterPage(arcade, this));
        }
        y += sh + gap;
        float third = (bw - 2 * gap) / 3;
        if (ui.button("Your look", x, y, third, 42)) arcade.show(new WardrobeScreen(arcade, this));
        if (ui.button("Settings", x + third + gap, y, third, 42)) arcade.settingsMenu().open(null);
        if (ui.button("Quit", x + 2 * (third + gap), y, third, 42)) arcade.quit();
        y += 42 + 20;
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

    /** The game at cabinet 3, straight from here: its sign to press; whether it was. */
    private boolean stayBuried(float x, float y, float w, float h) {
        boolean hot = ui.hover(x, y, w, h);
        if (sign == null) return ui.button("Stay Buried", x, y, w, h);
        float l = hot ? 1 : 0.84f;
        ui.image(sign, x, y, w, h, new float[]{l, l, l, 1});
        String line = "The game at cabinet 3";
        ui.textShadowed(ui.tiny, line, x + 12, y + 8, hot ? Theme.TITLE : Theme.ITEM);
        if (hot) ui.glow(x, y, w, h, Theme.BRASS_LIGHT, 1);
        else ui.outline(x, y, w, h, 1, Theme.withAlpha(Theme.BRASS, 0.8f));
        return ui.clicked(x, y, w, h);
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
