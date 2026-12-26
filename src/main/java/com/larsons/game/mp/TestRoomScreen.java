package com.larsons.game.mp;

import com.larsons.game.GameVersion;
import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Kit;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Quality;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Textures;
import com.larsons.game.g3d.world.Walker;
import com.larsons.game.g3d.world.WorldRenderer;
import com.larsons.game.gfx.Texture;
import com.larsons.game.gfx.Window;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.input.Pad;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Site;
import com.larsons.game.ui.Theme;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.lwjgl.glfw.GLFW.*;

/**
 * The looter-shooter's test rooms, to walk round in and look at in peace: its tomb and its graveyard, with the pictures they were
 * made after to hold them against, and two of those that are put together out of the workshop's pieces; and a speed test ({@link
 * SpeedTest}) that says how fast this computer draws them. Opened from the looter-shooter's page and the settings' Display page;
 * the lobby carries on meanwhile.
 *
 * <p>There is nothing to play here: one walks, looks, shoots at the walls, has it rain, has one of the dead stand before
 * them ({@link TestCrowd}), changes the quality. The rooms are drawn by {@link WorldRenderer}, as the game is, not by the
 * arcade's {@link Stage}.
 */
final class TestRoomScreen extends Screen {

    /** The rooms there are. */
    enum Place {
        TOMB("tomb", "The tomb", new Site(Site.Size.TOMB, 0, false), null, null), GRAVEYARD("graveyard", "The graveyard", new Site(Site.Size.GRAVEYARD, 0, false), null, null),
        /** Out of the pieces: a hall of 40 metres with water that mirrors it, and 230 metres under the sky, in rain; the rooms of a run ask as much of a computer. */
        CISTERN("cistern", "A flooded tomb", new Site(Site.Size.HALL, 31, false), new double[]{10.6, -1.0, -4.2, 0.9, -3.6}, null),
        ABBEY("abbey", "A ruined abbey", new Site(Site.Size.STADIUM, 14, false), null, new double[]{1.5, 30.5});

        final String room, label;
        final Site site;
        /** For {@link TestWay}: where one stands at first in a room out of pieces, x and z, and what one looks at from there, x, y and z (null: where the way begins); what the speed test's camera is on its way to, x and z (null: a gate). */
        final double[] first, to;

        Place(String room, String label, Site site, double[] first, double[] to) {
            this.room = room;
            this.label = label;
            this.site = site;
            this.first = first;
            this.to = to;
        }

        /** The one that is next in turn. */
        Place other() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** From the soles to the eyes, standing and crouched; metres a second walking, creeping and running. */
    private static final double EYES = 1.65, EYES_LOW = 0.95, WALK = 3, CREEP = 1.4, RUN = 5.6;
    /** Seconds between shots while the trigger is held. */
    private static final double AGAIN = 0.13;

    private final Screen back;
    private final Path folder;
    private Place place;

    // what is here: the textures, the pieces some rooms are made of, each room visited and the way through it, its target picture, and
    // what draws them at the quality of now
    private Textures textures;
    private Kit kit;
    private final Map<Place, Scene> scenes = new EnumMap<>(Place.class);
    private final Map<Place, TestWay> ways = new EnumMap<>(Place.class);
    private final Map<Place, Texture> pictures = new EnumMap<>(Place.class);
    private WorldRenderer world;
    private Scene entered;

    private record Read(Place place, Scene scene, TestWay way, Kit kit, BufferedImage picture, Model.Data[] dead) {}

    private CompletableFuture<Read> coming;
    private String failed;

    // who walks
    private Walker feet;
    private final Camera camera = new Camera();
    private double yaw, pitch, vx, vz, eyes = EYES, bob, bobbing, stride, across;
    /** Standing where the target picture was taken, until a step or a look away; the picture held up. */
    private boolean posed, held;
    private boolean raining, menu, bare, asked;
    private double time, reload;
    private Lamp flash;
    private double flashing;
    private final Bvh.Hit hit = new Bvh.Hit();

    // the dead: what they are made of (null: not read yet, or not in this copy), and those that are here
    private TestCrowd.Kin kin;
    private TestCrowd crowd;
    /** Which of them stands before the player (null: none of them), and how many have so far; and which did when everything had to be read anew, and is to stand there again. */
    private Monster.Kind before, still;
    private int stood;

    // the speed test: asked about, under way, or read out
    private SpeedTest test;
    private boolean asking, running;
    private boolean wasVsync;
    private int wasTarget;
    private long last;
    private double drawing;
    private String report;

    /** Whether this copy of the game has the test rooms' files. */
    static boolean there(Arcade arcade) {
        return Files.isDirectory(arcade.settings().assets.resolve("shooter").resolve("rooms"));
    }

    /** Go to {@code place}'s test room, or ({@code test}) to the speed test, from whatever screen is up. */
    static void open(Arcade arcade, Place place, boolean test) {
        TestRoomScreen s;
        if (arcade.screen() instanceof TestRoomScreen here) {
            s = here;
            s.stopTest();
            s.go(place);
        } else {
            s = new TestRoomScreen(arcade, arcade.screen(), place);
        }
        if (test) s.ask();
        arcade.show(s);
    }

    TestRoomScreen(Arcade arcade, Screen back, Place place) {
        super(arcade);
        this.back = back;
        this.place = place;
        folder = arcade.settings().assets.resolve("shooter");
    }

    /** The quality to draw at: the speed test's while it runs, else the player's. */
    private Quality quality() {
        return running && test.now() != null ? test.now().quality() : arcade.worldQuality();
    }

    // ------------------------------------------------------------------ coming and going

    @Override
    public void leave() {
        stopTest();
        CompletableFuture<Read> c = coming;
        coming = null;
        // (what is still being read has nothing on the card yet: it can be let go of on any thread; but the pieces may be there already)
        if (c != null) {
            Kit there = kit;
            c.whenComplete((r, e) -> {
                if (r == null) return;
                r.scene.close();
                if (r.kit != null && r.kit != there) r.kit.close();
            });
        }
        free();
        for (Texture t : pictures.values()) t.close();
        pictures.clear();
    }

    private void free() {
        alone();
        if (kin != null) kin.close();
        kin = null;
        for (Scene s : scenes.values()) s.close();
        scenes.clear();
        ways.clear();
        if (kit != null) kit.close();
        kit = null;
        if (world != null) world.close();
        if (textures != null) textures.close();
        world = null;
        textures = null;
        entered = null;
        feet = null;
    }

    private void go(Place p) {
        menu = false;
        failed = null;
        if (p == place) return;
        alone();
        place = p;
        feet = null;
    }

    /** The dead go. */
    private void alone() {
        if (crowd != null) crowd.leave();
        crowd = null;
        before = null;
    }

    private void leaveRoom() {
        Sounds.play(SoundKeys.ui("back"));
        // (the lobby may have closed meanwhile, but then the arcade has already gone elsewhere)
        arcade.show(back == null || back instanceof BootScreen ? new LaunchScreen(arcade) : back);
    }

    /** Whether the room wanted is here, on the card, and there is something to draw it with; for the speed test all of the dead, too. */
    private boolean here() {
        return world != null && world.quality == quality() && scenes.containsKey(place) && (!running || kin == null || kin.ready());
    }

    /** Bring in the room that is wanted and what draws it, on other threads where it can be. */
    private void bring() {
        Quality want = quality();
        if (coming != null) {
            if (!coming.isDone()) return;
            CompletableFuture<Read> c = coming;
            coming = null;
            try {
                Read r = c.join();
                if (r.kit != null) {
                    kit = r.kit;
                    kit.upload();
                }
                r.scene.upload();
                textures.upload();
                scenes.put(r.place, r.scene);
                ways.put(r.place, r.way);
                if (r.picture != null && !pictures.containsKey(r.place)) pictures.put(r.place, Texture.of(r.picture, false));
                if (r.dead != null) kin = TestCrowd.Kin.of(r.dead, folder, textures);
                if (world != null) textures.show(world.quality);
            } catch (CompletionException e) {
                failed = !there(arcade) ? "Stay Buried's test rooms are not in this copy of the game."
                        : "Could not read " + place.label.toLowerCase(Locale.ROOT) + ": " + (e.getCause() == null ? e : e.getCause()).getMessage();
                System.err.println("[world] " + failed);
                return;
            }
        }
        if (textures != null && !textures.serves(want)) {                   // finer pictures are wanted than were read
            Monster.Kind k = before;
            free();
            still = k;
        }
        if (textures == null) textures = new Textures(folder.resolve("surfaces"), want);
        if (!scenes.containsKey(place)) {
            Place p = place;
            Textures t = textures;
            Kit k0 = kit;
            boolean first = kin == null;
            coming = CompletableFuture.supplyAsync(() -> {
                try {
                    BufferedImage picture = null;
                    Path file = folder.resolve("pictures").resolve(p.room + ".jpg");
                    if (Files.isRegularFile(file)) picture = ImageIO.read(file.toFile());
                    Model.Data[] dead = first ? TestCrowd.Kin.read(folder, t) : null;
                    if (p.site.size().finished()) {
                        Scene s = Scene.load(folder.resolve("rooms"), p.room, folder.resolve("things"), t);
                        return new Read(p, s, new TestWay(s.room.file), null, picture, dead);
                    }
                    Path pieces = folder.resolve("kit");
                    if (k0 == null && Kit.names(pieces).isEmpty()) throw new NoSuchFileException(pieces.toString());
                    Kit k = k0 != null ? k0 : Kit.load(pieces, t);
                    Layout l = Layout.of(p.site);
                    return new Read(p, ShooterLook.of(l, folder, t, k).scene, new TestWay(l, p.first, p.to), k, picture, dead);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            return;
        }
        if (world == null || world.quality != want) {
            if (world != null) world.close();
            world = new WorldRenderer(want);
            textures.show(want);
            entered = null;
        }
    }

    /** Stand where the target picture was taken, looking where it looks. */
    private void pose() {
        TestWay w = ways.get(place);
        if (place.site.size().finished()) {
            feet = new Walker(scenes.get(place).room);
        } else {
            Ground g = Layout.of(place.site).ground();
            feet = new Walker(g.rays, g.places, g.triangles, new double[]{g.minX, g.minZ}, new double[]{g.maxX, g.maxZ});
        }
        if (!feet.stand(w.stand[0], w.stand[2], w.stand[1] + 0.5)) {
            feet.x = w.stand[0];
            feet.z = w.stand[2];
            feet.y = feet.ride = w.stand[1] - EYES;
        }
        double dx = w.look[0] - w.stand[0], dy = w.look[1] - w.stand[1], dz = w.look[2] - w.stand[2];
        yaw = Math.atan2(dx, dz);
        pitch = Math.atan2(dy, Math.hypot(dx, dz));
        across = w.across;
        vx = vz = bobbing = 0;
        eyes = EYES;
        posed = true;
        if (world != null) world.cut();
    }

    // ------------------------------------------------------------------ a frame

    @Override
    public void update(double dt) {
        time += dt;
        if (failed != null) return;
        bring();
        if (!here()) {
            last = 0;
            return;
        }
        Scene s = scenes.get(place);
        if (feet == null) pose();
        if (still != null) {
            see();
            stood--;
            stand(still);
            still = null;
        }
        if (!asked) asAsked();
        s.update(dt);
        if (running) {
            if (crowd == null && kin != null) {
                crowd = new TestCrowd(kin, s, place);
                crowd.gather(ways.get(place).tour);
            }
            if (crowd != null) crowd.update(dt, camera);
            count();
            return;
        }
        Input in = ui.input();
        if (in.pressed(Action.PAUSE) && !asking && report == null) {
            in.consume(Action.PAUSE);
            menu = !menu;
            Sounds.play(SoundKeys.ui(menu ? "open" : "back"));
        }
        if (playing()) {
            if (!keys(in)) return;
            look(dt, in);
            walk(dt, in);
            shoot(dt, in);
        } else {
            vx = vz = 0;
            held = false;
        }
        if (flash != null && (flashing -= dt) <= 0) {
            s.lamps.remove(flash);
            flash = null;
        }
        if (!posed) across += (arcade.lobby().fov - across) * Math.min(1, dt * 5);
        see();
        if (crowd != null) crowd.update(dt, camera);
    }

    /** The camera to the player's eyes. */
    private void see() {
        if (posed) {
            double[] at = ways.get(place).stand;
            camera.x = at[0];
            camera.y = at[1];
            camera.z = at[2];
        } else {
            camera.x = feet.x;
            camera.y = feet.ride + eyes + Math.sin(bob * 2) * 0.016 * bobbing;
            camera.z = feet.z;
        }
        camera.yaw = yaw;
        camera.pitch = pitch;
    }

    /** The next of the dead comes to stand before the player; after the last of them nobody does, and then the first again. */
    private void another() {
        int next = TestCrowd.KINDS.indexOf(before) + 1;
        stand(next < TestCrowd.KINDS.size() ? TestCrowd.KINDS.get(next) : null);
        Sounds.play(SoundKeys.ui("tab"));
    }

    /** One of {@code kind} stands before the player; null: nobody does. */
    private void stand(Monster.Kind kind) {
        if (kin == null) return;
        before = kind;
        if (crowd == null) crowd = new TestCrowd(kin, scenes.get(place), place);
        if (kind == null) {
            crowd.leave();
        } else {
            crowd.stand(kind, ++stood, camera);
        }
    }

    /**
     * What the command line opens ({@code --open=}, {@code --camera=}): the menu, the speed test's question, the target picture,
     * rain, one of the dead before the player, by its name.
     */
    private void asAsked() {
        asked = true;
        String open = arcade.options().open() == null || running ? "" : arcade.options().open();
        Monster.Kind comes = null;
        for (String o : open.split("\\+")) {
            switch (o) {
                case "pause" -> menu = true;
                case "speedtest" -> ask();
                case "rain" -> raining = true;
                case "bare" -> bare = true;
                case "picture" -> held = true;
                default -> {
                    for (Monster.Kind k : TestCrowd.KINDS) if (o.equalsIgnoreCase(k.name())) comes = k;
                }
            }
        }
        double[] c = arcade.options().camera();
        if (c != null && !running) {
            posed = false;
            across = arcade.lobby().fov;
            feet.x = c[0];
            feet.z = c[2];
            feet.y = feet.ride = c[1] - EYES;
            yaw = Math.toRadians(c[3]);
            pitch = Math.toRadians(c[4]);
        }
        if (comes == null) return;
        see();
        stand(comes);
    }

    /** The keys of these rooms alone. False: off to the other room. */
    private boolean keys(Input in) {
        if (in.pressed(Action.HIDE_HUD)) bare = !bare;
        if (in.pressed(GLFW_KEY_R) || in.padPressed(Pad.X)) raining = !raining;
        if (in.pressed(GLFW_KEY_E) || in.padPressed(Pad.LB)) another();
        if (in.pressed(GLFW_KEY_G) || in.padPressed(Pad.Y)) {
            go(place.other());
            return false;
        }
        for (int i = 0; i < Quality.values().length; i++) if (in.pressed(GLFW_KEY_1 + i)) pick(Quality.values()[i]);
        if (in.padPressed(Pad.DPAD_LEFT)) pick(Quality.values()[Math.max(0, quality().ordinal() - 1)]);
        if (in.padPressed(Pad.DPAD_RIGHT)) pick(Quality.values()[Math.min(Quality.values().length - 1, quality().ordinal() + 1)]);
        boolean up = in.down(Action.PLAYERS) && pictures.containsKey(place);
        if (up && !held) pose();
        held = up;
        return true;
    }

    private void pick(Quality q) {
        if (q == arcade.worldQuality()) return;
        arcade.lobby().worldQuality = q.name().toLowerCase(Locale.ROOT);
        arcade.lobby().save();
        Sounds.play(SoundKeys.ui("tab"));
    }

    private void look(double dt, Input in) {
        LobbySettings ls = arcade.lobby();
        boolean mouse = arcade.window().mouseLook();
        double k = ls.mouseRadiansPerPixel(), inv = ls.invertY ? -1 : 1, rate = ls.padRadiansPerSecond() * dt;
        double left = (mouse ? in.mouseDX() * k : 0) + LobbyScreen.curve(in.value(Action.CAMERA_RIGHT) - in.value(Action.CAMERA_LEFT)) * rate;
        double up = (mouse ? -in.mouseDY() * k : 0) + LobbyScreen.curve(in.value(Action.CAMERA_UP) - in.value(Action.CAMERA_DOWN)) * rate * 0.7;
        if (held || left == 0 && up == 0) return;
        posed = false;
        yaw = Math.IEEEremainder(yaw - left, 2 * Math.PI);
        pitch = Math.max(-1.45, Math.min(1.45, pitch + up * inv));
    }

    private void walk(double dt, Input in) {
        double ahead = in.value(Action.MOVE_FORWARD) - in.value(Action.MOVE_BACK), side = in.value(Action.MOVE_RIGHT) - in.value(Action.MOVE_LEFT);
        double l = Math.hypot(ahead, side);
        if (held) ahead = side = l = 0;
        if (l > 1) {
            ahead /= l;
            side /= l;
        }
        boolean low = in.down(Action.LOBBY_CROUCH);
        if (l > 0.1 || low) posed = false;
        double v = low || in.down(Action.LOBBY_WALK) ? CREEP : in.down(Action.LOBBY_SPRINT) ? RUN : WALK, k = 1 - Math.exp(-dt * 11);
        vx += ((Math.sin(yaw) * ahead - Math.cos(yaw) * side) * v - vx) * k;
        vz += ((Math.cos(yaw) * ahead + Math.sin(yaw) * side) * v - vz) * k;
        double x = feet.x, z = feet.z;
        feet.walk(vx * dt, vz * dt);
        feet.update(dt);
        eyes += ((low ? EYES_LOW : EYES) - eyes) * (1 - Math.exp(-dt * 12));
        double gone = Math.hypot(feet.x - x, feet.z - z), speed = dt > 0 ? gone / dt : 0;
        bobbing += ((arcade.lobby().headBob ? Math.min(1, speed / RUN) : 0) - bobbing) * Math.min(1, dt * 8);
        bob += gone / 0.62;
        stride += gone;
        if (speed < 0.3) stride = 0.4;
        if (stride > 0.55 + Math.min(0.5, speed * 0.07)) {
            stride = 0;
            Sounds.play(SoundKeys.player(arcade.lobby().look.body(), "footstep_stone"), low ? 0.12 : 0.3);
        }
    }

    /** The trigger: a mark where the shot lands, sparks and chips, and the light of the muzzle for a moment. */
    private void shoot(double dt, Input in) {
        reload -= dt;
        boolean now = in.mousePressed(GLFW_MOUSE_BUTTON_LEFT) || in.padPressed(Pad.RT);
        if (!now && !(in.mouseDown(GLFW_MOUSE_BUTTON_LEFT) || in.padDown(Pad.RT)) || reload > 0 || held) return;
        reload = AGAIN;
        double spread = now ? 0 : 0.022, a = yaw + (Math.random() - 0.5) * spread, b = pitch + (Math.random() - 0.5) * spread;
        double fx = Math.sin(a) * Math.cos(b), fy = Math.sin(b), fz = Math.cos(a) * Math.cos(b);
        world.shot(camera.x, camera.y, camera.z, fx, fy, fz, 200, hit, time);
        Scene s = scenes.get(place);
        if (flash != null) s.lamps.remove(flash);
        flash = new Lamp().set((float) (camera.x + fx * 0.7 - Math.cos(yaw) * 0.12), (float) (camera.y + fy * 0.7 - 0.12), (float) (camera.z + fz * 0.7 + Math.sin(yaw) * 0.12),
                new float[]{1, 0.62f, 0.28f}, 90);
        flash.shadow = false;
        flashing = 0.045;
        s.lamps.add(flash);
    }

    @Override
    public void render(double dt) {
        if (failed != null || !here()) {
            waiting();
            return;
        }
        Window win = arcade.window();
        LobbySettings ls = arcade.lobby();
        Scene s = scenes.get(place);
        double wide = win.framebufferWidth() / (double) Math.max(1, win.framebufferHeight());
        if (running) ways.get(place).tour.at(test.along(), camera);
        camera.horizontalFov(running ? 90 : across, wide);
        if (entered != s) world.enter(s);
        entered = s;
        world.rain = raining && s.room.file.moon != null && !running ? 1 : s.room.file.rain;
        world.scale = (float) ls.renderScale;
        // (the arcade's own look, as it comes, is a little more colourful than plain: here that is plain)
        world.look = running ? WorldRenderer.Look.PLAIN : new WorldRenderer.Look((float) ls.brightness, (float) ls.contrast, (float) (ls.saturation / 1.08), (float) ls.gamma,
                ls.bloom ? (float) (ls.bloomStrength / 0.08) : 0, ls.colorFilter);
        long t = System.nanoTime();
        world.draw(s, camera, time, win.framebufferWidth(), win.framebufferHeight(), 0);
        drawing = (System.nanoTime() - t) / 1e9;
        ui.begin();
        if (running) progress();
        else if (asking) question();
        else if (report != null) results();
        else if (menu) menu();
        else if (held) picture();
        else if (!bare) words();
        ui.end();
    }

    // ------------------------------------------------------------------ the speed test

    /** Say what the speed test does and ask whether to begin. */
    private void ask() {
        asking = true;
        menu = false;
        report = null;
    }

    /** Begin the speed test: vsync off and no limit while it runs. */
    void startTest() {
        asking = false;
        report = null;
        test = new SpeedTest();
        test.begin();
        running = true;
        wasVsync = arcade.pacer().vsync();
        wasTarget = arcade.pacer().target();
        arcade.pacer().setVsync(false);
        arcade.pacer().setTarget(0);
        next();
    }

    /** To where the next walk begins. */
    private void next() {
        last = 0;
        if (test.now() == null) {
            finish();
            return;
        }
        alone();
        place = test.now().place();
        feet = null;
        test.begin();
    }

    /** A frame of the test is over: how long it took, and whether the walk is. */
    private void count() {
        if (ui.input().pressed(GLFW_KEY_ESCAPE) || ui.input().pressed(Action.PAUSE)) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            if (test.results.isEmpty()) {
                stopTest();
            } else {
                finish();
            }
            return;
        }
        long now = System.nanoTime();
        boolean counting = test.counting();
        if (last != 0) test.frame((now - last) / 1e9, drawing);
        last = now;
        if (!counting && test.counting()) world.measure();
        if (test.over()) {
            test.end(world.width(), world.height(), world.triangles(), world.measured());
            next();
        }
    }

    /** Off the clock: the pace is the player's again. */
    private void stopTest() {
        if (!running) return;
        running = false;
        arcade.pacer().setVsync(wasVsync);
        arcade.pacer().setTarget(wasTarget);
        alone();
        feet = null;
    }

    private void finish() {
        stopTest();
        Window win = arcade.window();
        report = test.report(List.of(
                "Larson's Arcade " + GameVersion.NUMBER + ", Stay Buried speed test, "
                        + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)),
                "Graphics: " + win.gpu().describe().replace('\u2014', '-'),
                "Computer: " + System.getProperty("os.name", "?") + " " + System.getProperty("os.version", "") + ", " + Runtime.getRuntime().availableProcessors()
                        + " processors, Java " + System.getProperty("java.version", "?"),
                "Window: " + win.framebufferWidth() + " x " + win.framebufferHeight() + (win.fullscreen() ? ", full screen" : ""),
                "On the way: " + (kin == null ? "nobody" : TestCrowd.ON_FOOT.size() + TestCrowd.FLOATING.size() + " of the dead in each room, all twelve kinds")));
        Path file = Path.of("logs", "speed-test.txt");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, report, StandardCharsets.UTF_8);
            System.out.println("[world] speed test: " + file.toAbsolutePath());
        } catch (IOException e) {
            System.err.println("[world] cannot write " + file + ": " + e.getMessage());
        }
        Sounds.play(SoundKeys.ui("round_start"));
    }

    // ------------------------------------------------------------------ what is written over it

    /** While a room is read: its name, and how far along. */
    private void waiting() {
        ui.begin();
        float w = ui.width(), h = ui.height(), cx = w / 2;
        Texture t = pictures.get(place);
        ui.rect(0, 0, w, h, Theme.SOOT);
        if (t != null) {
            fitted(t, 0.35f);
        }
        Neon.centred(ui, ui.title, place.label, cx, h * 0.34f, Theme.TITLE);
        if (failed != null) {
            float wide = Math.min(700, w - 80);
            ui.paragraphCentered(ui.body, failed, cx - wide / 2, h * 0.34f + 74, wide, Theme.WARNING);
            if (ui.button("Back", cx - 80, h * 0.34f + 150, 160, 42) || ui.input().pressed(GLFW_KEY_ESCAPE)) {
                ui.input().consumeKey(GLFW_KEY_ESCAPE);
                leaveRoom();
            }
            ui.end();
            return;
        }
        double share = textures == null ? 0 : scenes.containsKey(place) ? 1 : 0.9 * textures.progress();
        float bw = Math.min(420, w - 80);
        ui.bar(cx - bw / 2, h * 0.34f + 84, bw, 10, share, Theme.BRASS);
        String line = running ? "Speed test, walk " + (test.results.size() + 1) + " of " + SpeedTest.LEGS.size() + ": " + quality().label
                : "Hewing the stone, lighting the candles";
        Neon.centred(ui, ui.small, line, cx, h * 0.34f + 104, Theme.HINT);
        if (!running && ui.input().pressed(GLFW_KEY_ESCAPE)) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            ui.end();
            leaveRoom();
            return;
        }
        ui.end();
    }

    /** {@code t} as large as it fits the window's width, as the camera that took it stood. */
    private void fitted(Texture t, float bright) {
        float w = ui.width(), h = w * t.height() / t.width();
        ui.image(t, 0, (ui.height() - h) / 2, w, h, new float[]{bright, bright, bright, 1});
    }

    /** The target picture over the game's own. */
    private void picture() {
        Texture t = pictures.get(place);
        if (t == null) return;
        fitted(t, 1);
        tag("The picture it is made after (" + (ui.input().usingPad() ? "let go" : "let go of " + ui.input().label(Action.PLAYERS)) + " for the game's own)", 20, 20);
    }

    private float tag(String s, float x, float y) {
        float w = ui.small.width(s) + 22;
        ui.rect(x, y, w, 26, Theme.withAlpha(Theme.SOOT, 0.66f));
        ui.text(ui.small, s, x + 11, y + (26 - ui.small.lineHeight()) / 2, Theme.HINT);
        return w;
    }

    private void words() {
        Input in = ui.input();
        double fps = arcade.pacer().fps();
        String who = before == null ? "" : "  \u00b7  " + before.label + (crowd != null && crowd.waits() ? " is on the way" : ", " + (TestCrowd.KINDS.indexOf(before) + 1) + " of " + TestCrowd.KINDS.size());
        tag(String.format(Locale.ROOT, "%s  \u00b7  %s  \u00b7  %." + (fps < 9.5 ? 1 : 0) + "f frames a second", place.label, quality().label, fps) + who, 20, 20);
        boolean open = scenes.get(place).room.file.moon != null, target = pictures.containsKey(place);
        List<String> lines = new ArrayList<>();
        if (in.usingPad()) {
            lines.add((target ? "View (hold): the picture it is made after  \u00b7  " : "") + "RT: shoot  \u00b7  B (hold): crouch  \u00b7  LB: the next of the dead" + (open ? "  \u00b7  X: rain" : ""));
            lines.add("D-pad left / right: quality  \u00b7  Y: " + place.other().label.toLowerCase(Locale.ROOT) + "  \u00b7  Menu: speed test, leave");
        } else {
            lines.add((target ? in.label(Action.PLAYERS) + " (hold): the picture it is made after  \u00b7  " : "") + "Click: shoot  \u00b7  " + in.label(Action.LOBBY_SPRINT) + ": run  \u00b7  "
                    + in.label(Action.LOBBY_CROUCH) + ": crouch  \u00b7  E: the next of the dead" + (open ? "  \u00b7  R: rain" : ""));
            lines.add("1 to 4: Low to Ultra  \u00b7  G: " + place.other().label.toLowerCase(Locale.ROOT) + "  \u00b7  " + in.label(Action.HIDE_HUD) + ": hide this  \u00b7  "
                    + in.label(Action.PAUSE) + ": speed test, leave");
        }
        float y = ui.height() - 20 - 30 * lines.size();
        for (String l : lines) {
            tag(l, 20, y);
            y += 30;
        }
    }

    private void menu() {
        ui.scrim();
        float w = 440, bh = 44, gap = 10, h = 408, x = (ui.width() - w) / 2, y = Math.max(10, (ui.height() - h) / 2);
        ui.panel(x, y, w, h);
        Neon.centred(ui, ui.large, place.label, x + w / 2, y + 16, Theme.TITLE);
        String line = place.site.size().finished() ? "To look round in; Stay Buried itself is played in it too" : "One of the rooms of a run, to look round in: no two of them are alike";
        ui.text(ui.tiny, line, x + (w - ui.tiny.width(line)) / 2, y + 52, Theme.HINT);
        float bx = x + 30, by = y + 80, bw = w - 60;
        if (ui.button("Carry on", bx, by, bw, bh)) menu = false;
        by += bh + gap;
        if (ui.button("Go to " + place.other().label.toLowerCase(Locale.ROOT), bx, by, bw, bh)) go(place.other());
        by += bh + gap;
        Quality[] all = Quality.values();
        float qw = (bw - 8 * (all.length - 1)) / all.length;
        for (int i = 0; i < all.length; i++) {
            if (ui.button(all[i].label, bx + i * (qw + 8), by, qw, 34, all[i] == quality(), true)) pick(all[i]);
        }
        by += 34 + gap;
        if (ui.button("Speed test", bx, by, bw, bh)) ask();
        by += bh + gap;
        if (ui.button("Settings", bx, by, bw, bh)) arcade.settingsMenu().open(ArcadeSettings.Tab.DISPLAY);
        by += bh + gap;
        if (ui.button("Leave", bx, by, bw, bh)) leaveRoom();
        if (ui.input().pressed(GLFW_KEY_ESCAPE)) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            menu = false;
        }
    }

    private void question() {
        ui.scrim();
        Window win = arcade.window();
        float w = Math.min(620, ui.width() - 40), x = (ui.width() - w) / 2, bw = w - 60, bx = x + 30;
        String what = "The camera walks through four rooms, with the dead coming toward it, at every quality, and counts the frames. It takes about "
                + (int) Math.round(SpeedTest.LEGS.size() * (SpeedTest.SETTLE + SpeedTest.WALK) / 10 + 0.5) * 10 + " seconds, with nothing to do but watch.";
        String size = "The picture is as large as the window: now " + win.framebufferWidth() + " x " + win.framebufferHeight()
                + (win.fullscreen() ? ", full screen." : ". Full screen tells more.");
        float h1 = ui.paragraphHeight(ui.body, what, bw), h2 = ui.paragraphHeight(ui.body, size, bw), h = 76 + h1 + 12 + h2 + 20 + 46 + 26;
        float y = Math.max(10, (ui.height() - h) / 2);
        ui.panel(x, y, w, h);
        Neon.text(ui, ui.large, "Speed test", bx, y + 18, Theme.TITLE);
        float by = y + 68;
        by += ui.paragraph(ui.body, what, bx, by, bw, Theme.ITEM) + 12;
        by += ui.paragraph(ui.body, size, bx, by, bw, Theme.HINT) + 20;
        float third = (bw - 20) / 3;
        if (ui.button("Start", bx, by, third, 46)) startTest();
        if (ui.button(win.fullscreen() ? "Use the window" : "Full screen", bx + third + 10, by, third, 46)) arcade.toggleFullscreen();
        if (ui.button("Not now", bx + 2 * (third + 10), by, third, 46) || ui.input().pressed(GLFW_KEY_ESCAPE)) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            asking = false;
        }
    }

    private void progress() {
        SpeedTest.Leg leg = test.now();
        if (leg == null) return;
        String s = String.format(Locale.ROOT, "Speed test  \u00b7  %d of %d  \u00b7  %s, %s  \u00b7  Esc: stop", test.results.size() + 1, SpeedTest.LEGS.size(),
                leg.place().label, leg.quality().label);
        float w = tag(s, 20, 20);
        ui.rect(20, 48, w * (float) test.share(), 3, Theme.BRASS_LIGHT);
    }

    private void results() {
        ui.scrim();
        Place[] places = Place.values();
        Quality[] all = Quality.values();
        float w = Math.min(960, ui.width() - 40), x = (ui.width() - w) / 2, bx = x + 30, bw = w - 60;
        Quality best = test.best();
        boolean whole = test.now() == null;
        String says = best != null ? best.label + " is smooth on this computer: sixty frames a second or more in every room." : whole
                ? "None of them stayed at sixty frames a second here. Low is the fastest; a lower Resolution in the settings helps too."
                : "Stopped early: the walks that were not made are left out.";
        float row = 36, h = 96 + 30 + row * all.length + 16 + ui.paragraphHeight(ui.body, says, bw) + 12 + 22 + 16 + 46 + 24, y = Math.max(10, (ui.height() - h) / 2);
        ui.panel(x, y, w, h);
        Neon.text(ui, ui.large, "Speed test", bx, y + 18, Theme.TITLE);
        ui.text(ui.small, "Frames a second, and in the slowest hundredth of them. The window: " + arcade.window().framebufferWidth() + " x " + arcade.window().framebufferHeight(), bx, y + 58,
                Theme.HINT);
        float by = y + 92, name = 130, col = (bw - name) / places.length;
        for (int i = 0; i < places.length; i++) ui.text(ui.body, places[i].label, bx + name + i * col, by, Theme.TITLE);
        by += 30;
        for (Quality q : all) {
            ui.text(ui.body, q.label, bx, by + 6, q == best ? Theme.ITEM_SELECTED : Theme.ITEM);
            for (int i = 0; i < places.length; i++) {
                SpeedTest.Result r = test.of(places[i], q);
                if (r == null) {
                    ui.text(ui.body, "not measured", bx + name + i * col, by + 6, Theme.ITEM_DISABLED);
                    continue;
                }
                String many = String.format(Locale.ROOT, r.average() < 10 ? "%.1f" : "%.0f", r.average());
                float at = bx + name + i * col;
                ui.text(ui.large, many, at, by, r.smooth() ? Theme.OK : r.average() >= 45 ? Theme.ACCENT : Theme.WARNING);
                ui.text(ui.small, String.format(Locale.ROOT, r.slowest() < 10 ? "slowest %.1f" : "slowest %.0f", r.slowest()), at + ui.large.width(many) + 12, by + 9, Theme.HINT);
            }
            by += row;
        }
        by += 16;
        by += ui.paragraph(ui.body, says, bx, by, bw, best != null ? Theme.OK : Theme.ITEM) + 12;
        ui.text(ui.small, "All the numbers are in logs/speed-test.txt too.", bx, by, Theme.ITEM_DISABLED);
        by += 22 + 16;
        List<String> labels = new ArrayList<>(List.of("Copy the numbers", "Again", "Done"));
        if (best != null && best != arcade.worldQuality()) labels.add(1, "Use " + best.label);
        float b = (bw - 10 * (labels.size() - 1)) / labels.size();
        for (int i = 0; i < labels.size(); i++) {
            if (!ui.button(labels.get(i), bx + i * (b + 10), by, b, 46)) continue;
            switch (labels.get(i)) {
                case "Copy the numbers" -> {
                    glfwSetClipboardString(MemoryUtil.NULL, report);
                    arcade.toast("Copied: paste them wherever you like.", Theme.OK);
                }
                case "Again" -> ask();
                case "Done" -> report = null;
                default -> pick(best);
            }
            return;
        }
        if (ui.input().pressed(GLFW_KEY_ESCAPE)) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            report = null;
        }
    }

    // ------------------------------------------------------------------ what the arcade asks

    @Override
    public boolean playing() {
        return failed == null && here() && !menu && !asking && !running && report == null;
    }

    @Override
    public boolean mouseLook() {
        return playing();
    }

    @Override
    public boolean ready() {
        return failed != null || here();
    }

    @Override
    public float toastLift() {
        return 126;             // (above the two lines of keys)
    }

    @Override
    public boolean quiet() {
        return true;
    }

    @Override
    public List<String> perf() {
        if (world == null || !here()) return List.of();
        List<String> out = new ArrayList<>();
        out.add(String.format(Locale.ROOT, "%s, %s: %,d triangles, %d lamps, %d x %d", place.label, world.quality.label, world.triangles(), world.lamps(), world.width(), world.height()));
        StringBuilder s = new StringBuilder();
        double all = 0;
        for (Map.Entry<String, Double> e : world.times()) {
            all += e.getValue();
            s.append(String.format(Locale.ROOT, "  \u00b7  %s %.1f", e.getKey(), e.getValue()));
        }
        out.add(String.format(Locale.ROOT, "Card: %.1f ms", all) + s);
        return out;
    }
}
