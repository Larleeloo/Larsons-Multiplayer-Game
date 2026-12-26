package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.gfx.Batch;
import com.larsons.game.gfx.Font;
import com.larsons.game.gfx.PixelData;
import com.larsons.game.gfx.Texture;
import com.larsons.game.math.Mat4;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.ui.Ui;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.opengl.GL33C.*;

/**
 * What plays on the screen of Stay Buried's cabinet, for whoever walks past: its title, pictures out of the game with a few words,
 * the high scores of this lobby, and, while a party is out, which room it is in and how everyone stands.
 *
 * <p>It is drawn into a picture of its own, which the cabinet's model wears on its screen ({@link Model.Material#playing}), a few
 * times a second and only while the cabinet is in sight. As long as its pictures are not read, the model shows the title it came with.
 */
final class CabinetScreen implements AutoCloseable {

    /** What the cabinet's model calls the material its picture is seen in. */
    static final String GLASS = "cabinet_screen";
    /** The picture's size: the same shape as the cabinet's window (3D-Modeling's {@code cabinet.py}). */
    static final int WIDE = 1024, HIGH = 832;

    /** What it shows, one after another, and for how many seconds. */
    enum Show {
        TITLE(9), PICTURE(6), SCORES(8), PARTY(9);

        final double lasts;

        Show(double lasts) {
            this.lasts = lasts;
        }
    }

    /** One of the party: their name, and their points so far. */
    record Stands(String name, int points) {}

    /** A picture out of the game ({@code assets/shooter/pictures}), and what is said to it. */
    private record Scene(String picture, String says, String more) {}

    private static final String TITLE = "cabinet_title";
    private static final List<Scene> SCENES = List.of(
            new Scene("cabinet_crowd", "The dead are up", "Clear a room, choose a door, go deeper"),
            new Scene("cabinet_guns", "No two guns alike", "The best of what you find goes home with you"),
            new Scene("cabinet_boss", "Something big wakes", "Every tenth room belongs to a boss"),
            new Scene("cabinet_party", "Better together", "Up to 16 players. The best score wins the most"));

    /** The pictures it is made of, by file name. */
    static List<String> pictures() {
        List<String> all = new ArrayList<>(List.of(TITLE));
        for (Scene each : SCENES) all.add(each.picture);
        return all;
    }

    private static final float[] GOLD = {1, 0.76f, 0.30f}, PALE = {0.93f, 0.90f, 0.84f}, DUSK = {0.66f, 0.68f, 0.76f}, WHITE = {1, 1, 1};
    /** Seconds one thing takes to come out of the dark, and to go back into it. */
    private static final double FADE = 0.4;
    /** Lines on the lists: high scores, and players of a party. */
    private static final int LINES = 5, PLAYERS = 7;

    private final Batch batch;
    private final Assets assets;
    private final Path folder;
    private CompletableFuture<BufferedImage[]> reading;
    /** The title's picture, then each scene's (null: it is missing). */
    private Texture[] pictures;
    private Texture white, dark;
    private final Sparks sparks = new Sparks();
    private Font huge, big, middle, plain, small;
    private int fbo, picture;

    private Show show = Show.TITLE;
    private double since, wait, time;
    /** How many things it has shown, and how many of them were not the party. */
    private int turn, alone, scene;

    /** {@code folder}: where the game's pictures are. */
    CabinetScreen(Batch batch, Assets assets, Path folder) {
        this.batch = batch;
        this.assets = assets;
        this.folder = folder;
    }

    /**
     * The next moment of it, {@code dt} seconds on, for the picture seen through {@code stage}'s camera: before the stage begins.
     * {@code s}: the lobby whose scores and party it shows (null: none). {@code key}: what one presses to play.
     */
    void play(double dt, Stage stage, Session s, String key) {
        time += dt;
        since += dt;
        Protocol.ArenaState a = s == null || !s.joined() ? null : s.arena();
        if (since > show.lasts) next(a != null && a.count() > 0);
        if ((wait -= dt) > 0) return;
        Model.Material on = worn();
        double far = far(stage);
        if (on == null || far > 24 || !ready()) {
            wait = 0.2;
            return;
        }
        wait = far < 7 ? 1 / 30.0 : 0.1;
        draw(s == null ? List.of() : s.highScores(Server.ARENA_CABINET), a, show == Show.PARTY && a != null ? party(s, a) : List.of(), key);
        on.playing = picture;
    }

    /** Those on their way, best first, or those who wait at the gates. */
    private static List<Stands> party(Session s, Protocol.ArenaState a) {
        List<Stands> out = new ArrayList<>();
        Session.Cabinet at = s.cabinet(Server.ARENA_CABINET);
        if (at == null) return out;
        for (Protocol.Seat seat : at.state().seats()) {
            if (seat.forfeited() || a.playing() > 0 && !seat.playing()) continue;
            Session.Person p = s.person(seat.id());
            out.add(new Stands(p == null ? "Someone" : p.name, seat.shown()));
        }
        if (a.playing() > 0) out.sort(Comparator.comparingInt(Stands::points).reversed());
        return out;
    }

    /** What of the cabinet's model is its screen; null: the model is not there. */
    private Model.Material worn() {
        Model m = assets.cabinet(Server.ARENA_CABINET);
        if (m == null) return null;
        for (Model.Material each : m.materials) if (GLASS.equals(each.src.name)) return each;
        return null;
    }

    /** How far the camera is from the cabinet, in metres; far away if it does not see it. */
    private static double far(Stage stage) {
        for (RoomLayout.Cabinet c : stage.layout().cabinets) {
            if (!Server.ARENA_CABINET.equals(c.id())) continue;
            return stage.camera.sees(c.x(), 1.4, c.z(), 0.8) ? Math.hypot(c.x() - stage.camera.x, c.z() - stage.camera.z) : 1e9;
        }
        return 1e9;
    }

    /** On to what comes next: with somebody in the game every other time how they stand. */
    private void next(boolean party) {
        since = 0;
        if (party && ++turn % 2 == 1) {
            show = Show.PARTY;
            return;
        }
        show = switch (++alone % 4) {
            case 0 -> Show.TITLE;
            case 2 -> Show.SCORES;
            default -> Show.PICTURE;
        };
        if (show == Show.PICTURE) scene = (scene + 1) % SCENES.size();
    }

    /** Whether everything it draws with is there: read in the background when it is first wanted, and put on the graphics card once it is. */
    boolean ready() {
        if (pictures != null) return true;
        if (reading == null) {
            reading = CompletableFuture.supplyAsync(() -> {
                BufferedImage[] read = new BufferedImage[SCENES.size() + 1];
                for (int i = 0; i < read.length; i++) read[i] = read(i == 0 ? TITLE : SCENES.get(i - 1).picture);
                return read;
            });
        }
        if (!reading.isDone()) return false;
        BufferedImage[] read = reading.join();
        pictures = new Texture[read.length];
        for (int i = 0; i < read.length; i++) if (read[i] != null) pictures[i] = Texture.of(read[i], false);
        white = Texture.white();
        dark = Texture.upload(PixelData.of(corners(64), 64, 64), false);
        huge = Font.own("NewRocker-Regular", 104, 1);
        big = Font.own("NewRocker-Regular", 62, 1);
        middle = Font.own("Inter-SemiBold", 44, 1);
        plain = Font.own("Inter-SemiBold", 34, 1);
        small = Font.own("Inter-Medium", 26, 1);

        picture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, picture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_SRGB8_ALPHA8, WIDE, HIGH, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_2D, 0);
        fbo = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, picture, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        return true;
    }

    private BufferedImage read(String name) {
        Path file = folder.resolve(name + ".jpg");
        try {
            if (Files.isRegularFile(file)) return ImageIO.read(file.toFile());
            System.err.println("[arcade] " + file + " is missing");
        } catch (IOException e) {
            System.err.println("[arcade] cannot read " + file + ": " + e.getMessage());
        }
        return null;
    }

    /** Black that is there only toward the corners, {@code n} across. */
    private static int[] corners(int n) {
        int[] argb = new int[n * n];
        for (int i = 0; i < argb.length; i++) {
            double x = (i % n + 0.5) / n * 2 - 1, y = (i / n + 0.5) / n * 2 - 1;
            argb[i] = (int) Math.round(255 * 0.72 * Math.pow((x * x + y * y) / 2, 2.2)) << 24;
        }
        return argb;
    }

    // ------------------------------------------------------------------ the picture

    /** What it shows now: with the scores {@code best}, the game's room as it is ({@code a}; null: not known), and in it {@code party}. */
    void draw(List<Protocol.HighScore> best, Protocol.ArenaState a, List<Stands> party, String key) {
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glViewport(0, 0, WIDE, HIGH);
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        // (its first row is the picture's uppermost, as in a picture that is read)
        batch.begin(Mat4.orthographic(0, WIDE, 0, HIGH, -1, 1));
        switch (show) {
            case TITLE -> title();
            case PICTURE -> picture(scene);
            case SCORES -> scores(best);
            case PARTY -> party(a, party);
        }
        // what never goes away: how one gets in
        boolean in = a != null && a.count() > 0, opening = a != null && !a.open();
        float beat = (float) (0.62 + 0.38 * Math.sin(time * 3.6));
        words(plain, opening ? "OPENING..." : "PRESS " + key.toUpperCase(Locale.ROOT) + (in ? " TO JOIN THEM" : " TO PLAY"), WIDE / 2f, 768, PALE, beat, 0);

        double lit = Math.min(1, Math.min(since, show.lasts - since) / FADE);
        fill(0, 0, WIDE, HIGH, (float) (1 - Math.max(0, lit)));
        // the glass: its lines, and darker toward the corners
        for (int y = 2; y < HIGH; y += 4) fill(0, y, WIDE, 2, 0.13f);
        batch.rect(dark, 0, 0, WIDE, HIGH, 0, 0, 1, 1, 1, 1, 1, 1);
        batch.end();
        glDepthMask(true);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glBindTexture(GL_TEXTURE_2D, picture);
        glGenerateMipmap(GL_TEXTURE_2D);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    /** The title, with sparks rising out of its fires. */
    private void title() {
        still(0, 1 + 0.05 * since / show.lasts, 0.62f, 1);
        sparks.draw(batch, time, 34, WIDE, HIGH, 0.91, 0.77, 9);
        shade(120);
    }

    /** Scene {@code i}: its picture, slowly nearer, and what is said to it. */
    private void picture(int i) {
        still(i + 1, 1.02 + 0.07 * since / show.lasts, 0.45f, 1);
        shade(400);
        Scene of = SCENES.get(i);
        words(huge, of.says, WIDE / 2f, 560, GOLD, (float) Math.min(1, since / 0.7), 0);
        words(plain, of.more, WIDE / 2f, 690, PALE, (float) Math.max(0, Math.min(1, (since - 0.6) / 0.7)), 0);
    }

    /** The best of this lobby, each a little later than the one above it. */
    private void scores(List<Protocol.HighScore> best) {
        still(1, 1.12, 0.5f, 0.2f);
        words(huge, "High scores", WIDE / 2f, 34, GOLD, 1, 0);
        if (best.isEmpty()) {
            words(big, "Nobody yet", WIDE / 2f, 330, PALE, 1, 0);
            words(plain, "The first name here could be yours", WIDE / 2f, 430, DUSK, 1, 0);
            return;
        }
        for (int i = 0; i < Math.min(LINES, best.size()); i++) {
            Protocol.HighScore h = best.get(i);
            float a = (float) Math.max(0, Math.min(1, (since - 0.25 * i) / 0.4)), y = 186 + 112 * i;
            words(big, String.valueOf(i + 1), 96, y, GOLD, a, 0);
            words(middle, Ui.fit(middle, h.name(), 440), 160, y + 8, i == 0 ? GOLD : PALE, a, -1);
            words(middle, String.format(Locale.US, "%,d", h.score()), WIDE - 70, y + 8, i == 0 ? GOLD : PALE, a, 1);
            words(small, h.rooms() == 1 ? "1 room" : h.rooms() + " rooms", WIDE - 70, y + 58, DUSK, a, 1);
        }
    }

    /** Who is in the game now, {@code who}: with their points, if they are on their way. */
    private void party(Protocol.ArenaState a, List<Stands> who) {
        still(4, 1.12, 0.5f, 0.2f);
        if (a == null) return;
        boolean out = a.playing() > 0;
        words(huge, out ? "Room " + a.room() : "At the gates", WIDE / 2f, 34, GOLD, 1, 0);
        int others = a.count() - a.playing();
        String how = !out ? (a.count() == 1 ? "One is about to set out" : a.count() + " are about to set out")
                : (a.playing() == 1 ? "One player out there" : a.playing() + " players out there") + (others > 0 ? ", " + others + " more at the gates" : "");
        words(plain, how, WIDE / 2f, 158, DUSK, 1, 0);
        for (int i = 0; i < Math.min(PLAYERS, who.size()); i++) {
            float y = 232 + 70 * i;
            if (i == PLAYERS - 1 && who.size() > PLAYERS) {
                words(plain, "and " + (who.size() - PLAYERS + 1) + " more", WIDE / 2f, y + 6, DUSK, 1, 0);
                break;
            }
            float[] c = out && i == 0 ? GOLD : PALE;
            words(middle, Ui.fit(middle, who.get(i).name, out ? 520 : 760), out ? 90 : WIDE / 2f, y, c, 1, out ? -1 : 0);
            if (out) words(middle, String.format(Locale.US, "%,d", who.get(i).points), WIDE - 90, y, c, 1, 1);
        }
    }

    // ------------------------------------------------------------------ what it is drawn with

    /** Picture {@code i} over all of it, {@code near} times as large about its middle and {@code height} of its height, in {@code light}. */
    private void still(int i, double near, float height, float light) {
        Texture t = pictures[i];
        if (t == null) return;
        // (what of it is seen: as wide or as high as goes in, whatever its own shape)
        double shape = t.width() / (double) t.height(), want = WIDE / (double) HIGH;
        double w = Math.min(1, want / shape) / near, h = Math.min(1, shape / want) / near;
        float u = (float) ((1 - w) / 2), v = (float) ((1 - h) * height);
        batch.rect(t, 0, 0, WIDE, HIGH, u, v, u + (float) w, v + (float) h, light, light, light, 1);
    }

    /** Darker toward the foot, over the lowest {@code high} of it, for words to stand on. */
    private void shade(float high) {
        int n = 32;
        for (int i = 0; i < n; i++) fill(0, HIGH - high + high * i / n, WIDE, high / n, 0.8f * (float) Math.pow((i + 1.0) / n, 0.8));
    }

    /** Black, {@code a} of it. */
    private void fill(float x, float y, float w, float h, float a) {
        if (a > 0) batch.rect(white, x, y, w, h, 0, 0, 1, 1, 0, 0, 0, a);
    }

    /** {@code t} with its shadow, at {@code x}: from there on (-1), about it (0) or up to it (1). */
    private void words(Font f, String t, float x, float y, float[] c, float a, int side) {
        if (a <= 0) return;
        float at = x - f.width(t) * (side + 1) / 2, off = f.lineHeight() / 22;
        f.draw(batch, t, at + off, y + off, 0, 0, 0, 0.8f * a);
        f.draw(batch, t, at, y, c[0], c[1], c[2], a);
    }

    @Override
    public void close() {
        if (pictures == null) return;
        for (Texture t : pictures) if (t != null) t.close();
        white.close();
        dark.close();
        sparks.close();
        for (Font f : new Font[]{huge, big, middle, plain, small}) f.close();
        glDeleteFramebuffers(fbo);
        glDeleteTextures(picture);
        pictures = null;
    }
}
