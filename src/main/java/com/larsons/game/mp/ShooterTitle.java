package com.larsons.game.mp;

import com.larsons.game.gfx.Texture;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/**
 * Stay Buried's title over the whole window, its fires throwing sparks, and the orchestra playing to it: what the game's page stands
 * on, and the whole way from there until one is in the game. The picture is read when it is first wanted, and stays.
 */
final class ShooterTitle implements AutoCloseable {

    /** How far down the picture its lettering ends, and how much of its width that takes (3D-Modeling's {@code cabinet_art.py}). */
    static final float FOOT = 0.60f, LETTERS = 0.80f;
    private static final float[] PLAIN = {1, 1, 1, 1};

    private final Path file;
    private final ShooterMusic music;
    private double time;
    private CompletableFuture<BufferedImage> reading;
    private Texture picture;
    private final Sparks sparks = new Sparks();
    private boolean missing;

    ShooterTitle(Path file, ShooterMusic music) {
        this.file = file;
        this.music = music;
    }

    /** Fills the window with it, {@code dt} seconds on, darker below the lettering. */
    void draw(Ui ui, double dt) {
        time += dt;
        music.title();
        float w = ui.width(), h = ui.height();
        ui.rect(0, 0, w, h, new float[]{0.012f, 0.012f, 0.016f, 1});
        if (!ready()) return;
        // as large as fills the window, but no larger than its lettering has room; a little nearer and farther all the time
        float k = Math.max(w / picture.width(), Math.min(h / picture.height(), w / (LETTERS * picture.width())));
        float near = (float) (1.015 + 0.015 * Math.sin(time * 0.16)), pw = picture.width() * k * near, ph = picture.height() * k * near;
        float top = Math.max(0, Math.min(Math.max(0, ph - h), (ph - h) * FOOT));
        ui.image(picture, (w - pw) / 2, -top, pw, ph, PLAIN);
        sparks.draw(ui.batch(), time, 40, w, h, 0.66, 0.62, h / 95);
        int n = 40;
        float from = h * (FOOT - 0.04f), step = (h - from) / n;
        for (int i = 0; i < n; i++) ui.rect(0, from + i * step, w, step, Theme.withAlpha(Theme.SOOT, 0.80f * Math.min(1, (i + 1) * 2.4f / n)));
    }

    /** Nothing but the dark instead, {@code dt} seconds on: what lies between two rooms. */
    void dark(Ui ui, double dt) {
        time += dt;
        ui.rect(0, 0, ui.width(), ui.height(), ShooterHud.DARK);
    }

    /** Over either of them, under the lettering: what is being waited for, a light that runs to and fro (how long it takes is not known), and the way {@code back}. */
    void waits(Ui ui, String what, String back) {
        float w = ui.width(), cx = w / 2, y = ui.height() * (FOOT + 0.07f), bw = Math.min(360, w - 80), at = (float) (0.5 - 0.5 * Math.cos(time * 2.4)) * (bw - 60);
        ui.textCentered(ui.body, what, cx, y, ShooterHud.PALE);
        ui.rounded(cx - bw / 2, y + 38, bw, 5, 2.5f, Theme.withAlpha(ShooterHud.PALE, 0.16f));
        ui.rounded(cx - bw / 2 + at, y + 38, 60, 5, 2.5f, ShooterHud.GOLD);
        ui.textCentered(ui.small, back, cx, y + 60, ShooterHud.FAINT);
    }

    private boolean ready() {
        if (picture != null) return true;
        if (missing) return false;
        if (reading == null) {
            reading = CompletableFuture.supplyAsync(() -> {
                try {
                    if (Files.isRegularFile(file)) return ImageIO.read(file.toFile());
                    System.err.println("[shooter] " + file + " is missing");
                } catch (IOException e) {
                    System.err.println("[shooter] cannot read " + file + ": " + e.getMessage());
                }
                return null;
            });
        }
        if (!reading.isDone()) return false;
        BufferedImage read = reading.join();
        reading = null;
        missing = read == null;
        if (!missing) picture = Texture.of(read, false);
        return !missing;
    }

    @Override
    public void close() {
        if (picture != null) picture.close();
        picture = null;
        sparks.close();
    }
}
