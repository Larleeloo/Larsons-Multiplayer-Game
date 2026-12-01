package com.larsons.game.core;

import com.larsons.game.building.BuildingCatalog;
import com.larsons.game.building.BuildingRenderer;
import com.larsons.game.audio.Music;
import com.larsons.game.audio.SoundCategory;
import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.SoundPack;
import com.larsons.game.audio.Sounds;
import com.larsons.game.gfx.Batch;
import com.larsons.game.gfx.GpuInfo;
import com.larsons.game.gfx.Window;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.scene.DemoScene;
import com.larsons.game.scene.MainMenuScene;
import com.larsons.game.cutscene.CloseupLibrary;
import com.larsons.game.sprite.Elevation;
import com.larsons.game.sprite.Facing;
import com.larsons.game.sprite.ItemSprites;
import com.larsons.game.sprite.ObjectSprites;
import com.larsons.game.sprite.SceneryProfile;
import com.larsons.game.sprite.ScenerySprites;
import com.larsons.game.sprite.Slot;
import com.larsons.game.sprite.SpriteLibrary;
import com.larsons.game.sprite.Wardrobe;
import com.larsons.game.ui.ImportPanel;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;
import com.larsons.game.world.GroundTexture;
import com.larsons.game.world.Scenery;
import com.larsons.game.world.SceneryLayout;
import com.larsons.game.world.SceneryRenderer;
import com.larsons.game.world.Terrain;
import com.larsons.game.world.SurroundRenderer;
import com.larsons.game.world.TerrainRenderer;
import com.larsons.game.world.VoidRenderer;
import com.larsons.game.world.WorldRenderer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

/**
 * The game: owns the window, the GPU resources every scene shares, and the
 * loop.
 *
 * <p><b>One thread.</b> Events, simulation and rendering all run on the main
 * thread, one frame at a time: poll events → update the scene → render →
 * swap → wait for the next frame's turn. The {@link FramePacer} holds the
 * frames to a steady 120 a second (vsync where the display allows it, its
 * own precise wait where not) and hands each frame its step: animation stays
 * delta-driven (the engine's rule: the same speed at 60 or 144 Hz), capped
 * at 50 ms so a hitch never turns into a teleport. Sprite sheets decode on
 * worker threads and are uploaded here, a few milliseconds' worth a frame.
 *
 * <p><b>Overlays.</b> Two things sit above whatever scene is running: the
 * sprite importer, which opens whenever files are dropped on the window, and
 * short notifications ("toasts").
 */
public final class Game implements AutoCloseable, Host {

    public static final String TITLE = "Larson's Game";

    private final Settings settings;
    /** What the game is running on, and which graphics suit it ({@link Hardware#verdict}). */
    private final Hardware hardware;
    private final Hardware.Verdict verdict;
    /** Said once the loading screen is gone: the Lite graphics were just chosen for this machine. */
    private String graphicsNote;
    private final Window window;
    private final Batch batch;
    private final Ui ui;
    /** Every setting, over any screen: F10, or a screen's Settings button ({@link #openSettings}). */
    private final com.larsons.game.scene.SettingsMenu settingsMenu;
    /** The colour grade (Pause, Colours) and what puts it on the picture; made when first asked for. */
    private com.larsons.game.grade.Grading grading;
    private com.larsons.game.gfx.GradeFilter gradeFilter;
    private boolean graded;
    /** The mouse pointer: her class's, or the one chosen ({@link Pointers}). */
    private final com.larsons.game.ui.Pointers pointers;
    private final SpriteLibrary sprites;
    private final ObjectSprites objects;
    private final ItemSprites items;
    private final CloseupLibrary closeups;
    private final VoidRenderer voidRenderer;
    private final GroundTexture groundTexture;
    private final ScenerySprites scenerySprites;
    private final Scenery scenery;
    private final SceneryRenderer sceneryRenderer;
    private final Terrain terrain;
    private final TerrainRenderer terrainRenderer;
    private final WorldRenderer worldRenderer;
    private final Wardrobe wardrobe;
    private final ImportPanel importer = new ImportPanel();
    private final Autopilot autopilot;
    private final FramePacer pacer;
    /** What loads as the game starts, and the screen that shows it (null once it has faded away). */
    private final Boot boot;
    private LoadingScreen loading;
    /** Whether everything has loaded (the loading screen may still be fading away). */
    private boolean booted;
    /** How opaque the loading screen still is once everything is in (1 until then). */
    private double fade = 1;
    /** Frames of the first scene drawn under the loading screen, asking for their sprite sheets. */
    private int bootRenders;

    private Scene scene;
    /** Frames the screen has drawn since it opened: its first ones may wait on the driver's shaders (Watchdog). */
    private int framesOfScene;
    /** Seconds the watchdog waits on a screen's first frames before it calls it a hang. */
    private static final int FIRST_FRAMES_PATIENCE = 60;
    private boolean quit;
    private Path pendingShot;
    /** Where dropped files go before the importer ({@link #setDropTarget}), or null. */
    private java.util.function.Predicate<List<Path>> dropTarget;

    private record Toast(String text, float[] color, double[] life) {}

    private final List<Toast> toasts = new ArrayList<>();

    public Game(Settings settings) {
        this.settings = settings;
        // dev mode (the main menu's Codes, 1025): every cosmetic stays unlocked from run to run
        if (settings.devUnlocked) com.larsons.game.world.Wearables.setEverything(true);
        // (a colour of one's own - any skin, any dye - is shaded in the art's 128 colours)
        com.larsons.game.sprite.Variants.setPalette(com.larsons.game.sprite.PixelPalette.load(settings.spritesDir()));
        long t0 = System.nanoTime();
        // What this machine is: a low-end one gets the Lite graphics (core/Hardware, GraphicsProfile). Before the
        // window, from the processor and the graphics it had last time - enough to make the window without
        // multisampling on a MacBook Air; after it, from the graphics chip the driver names.
        // a frame not drawn for ten seconds - or a step the loading screen gives up on - writes a report to logs/
        // (from before the window is made: on a Mac that is where a start can stop too)
        Watchdog.start(Path.of("logs"), this::aboutForReport);
        Hardware machine = Hardware.detect(settings.config);
        GraphicsProfile early = settings.profile(machine.verdict().profile());
        if (settings.graphicsForced()) {
            if (!settings.msaaGiven()) settings.msaa = early.msaa;     // (this run's, not saved)
        } else if (settings.autoGraphics() && !early.key().equals(settings.graphicsApplied)
                && !(early == GraphicsProfile.FULL && settings.graphicsApplied.isEmpty())) {
            settings.setMsaa(early.msaa);
        }
        window = new Window(TITLE, 1280, 720, settings.msaa, settings.vsync);
        GpuInfo gpu = window.gpu();
        hardware = machine.withGpu(gpu);
        verdict = hardware.verdict();
        chooseGraphics();
        pacer = new FramePacer(window, settings.fps, settings.vsync);
        pacer.setLog(settings.logFrames);
        System.out.println("[gpu] " + gpu.describe().replace('—', '-'));
        System.out.println("[gpu] machine: " + hardware.describe() + " - " + verdict.describe());
        System.out.println("[gpu] graphics: " + graphicsLine());
        if (hardware.rosetta()) {
            System.out.println("[gpu] Java here is the Intel version, running translated by Rosetta on an Apple "
                    + "Silicon Mac: install the Apple Silicon (aarch64) Java 21 for a much faster game");
        }
        System.out.println("[gpu] frame pacing: " + pacer.describe());
        if (pacer.advice() != null) System.out.println("[gpu] " + pacer.advice());
        if (gpu.software()) {
            String msg = "[gpu] WARNING: OpenGL is running on a software rasteriser, not a GPU. "
                    + "Update or install the graphics driver"
                    + (System.getProperty("os.name", "").toLowerCase().contains("win")
                    ? " and set java.exe to 'High performance' in Windows graphics settings" : "")
                    + ".";
            if (settings.gpuRequired) System.err.println(msg);
            else System.out.println(msg);
        }
        long windowNs = System.nanoTime() - t0;

        long t1 = System.nanoTime();
        batch = new Batch();
        ui = new Ui(window, batch);
        pointers = new com.larsons.game.ui.Pointers(settings.assets);
        settingsMenu = new com.larsons.game.scene.SettingsMenu(this);
        window.input().setBindings(com.larsons.game.input.Bindings.load(settings.config.resolve("controls.json"))
                .scope(a -> !a.arcadeOnly()));
        long uiNs = System.nanoTime() - t1;

        // From here on the loading screen is up, showing each step as it runs.
        boot = new Boot(Boot.load(bootFile()));
        boot.onLate(step -> {
            Path report = Watchdog.report("The loading screen stopped waiting for \"" + step.title()
                    + "\" after " + Math.round(Boot.LATE) + " seconds and started the game without it.", null);
            if (report != null) System.err.println("[boot] what each thread was doing: " + report.toAbsolutePath());
        });
        boot.done(Boot.Step.WINDOW, windowNs, gpu.renderer().split(" \\(")[0] + ", OpenGL "
                + gpu.version().split(" ")[0] + (gpu.software() ? " (software)" : ""));
        boot.done(Boot.Step.INTERFACE, uiNs, String.format("4 fonts at %.2gx", ui.scale()));
        loading = new LoadingScreen(ui, boot, gpu);
        boot.setDisplay(new BootDisplay());
        boot.retitle(Boot.Step.SCENE, "Opening " + startName(settings.start));
        // it draws when there is something new to show, never waiting on the display between steps
        window.swapInterval(0);
        window.show();
        // the way the window was last shown: borderless or full screen as the player left it
        com.larsons.game.gfx.Window.Mode saved = com.larsons.game.gfx.Window.Mode.of(settings.displayMode,
                com.larsons.game.gfx.Window.Mode.WINDOWED);
        if (saved != com.larsons.game.gfx.Window.Mode.WINDOWED) window.setMode(saved);

        sprites = boot.run(Boot.Step.SPRITE_INDEX, r -> indexSprites(r, gpu));
        sprites.warmFallbacks();
        boot.watch(Boot.Step.STAND_IN, r -> {
            int ready = sprites.fallbackReady(), of = SpriteLibrary.fallbackTotal();
            r.progress(ready, of, "views");
            r.detail("32-pixel views to draw while a sheet is missing or loading");
            int views = Elevation.values().length * Facing.values().length;
            r.summary(of + " views: " + of / views + " states, " + views + " ways round");
            return ready >= of;
        });
        objects = boot.run(Boot.Step.OBJECTS, r -> {
            ObjectSprites o = new ObjectSprites(settings.spritesDir());
            r.summary(o.names().isEmpty() ? "none found" : plural(o.names().size(), "object") + ": "
                    + String.join(", ", o.names()).replace('_', ' '));
            return o;
        });
        items = boot.run(Boot.Step.ITEMS, r -> {
            ItemSprites it = new ItemSprites(settings.spritesDir());
            var p = it.pixelPalette();
            r.summary((p == null ? "no palette" : (p.fills().length + p.lines().length) + " colours") + ", "
                    + it.spins().size() + " items, " + it.tiers().tierCount() + " tiers");
            return it;
        });
        closeups = boot.run(Boot.Step.CLOSEUPS, r -> {
            CloseupLibrary c = new CloseupLibrary(settings.assets.resolve("closeups"));
            r.summary(c.isEmpty() ? "none found" : plural(c.clips().size(), "clip"));
            return c;
        });
        scenerySprites = boot.run(Boot.Step.SCENERY, r -> {
            ScenerySprites s = ScenerySprites.scan(settings.sceneryDir());
            com.larsons.game.level.ObjectTypes.useScenery(s);
            r.summary(plural(s.ofKind(SceneryProfile.Kind.TREE).size(), "tree") + ", "
                    + plural(s.ofKind(SceneryProfile.Kind.TUFT).size(), "tuft") + ", "
                    + plural(s.ofKind(SceneryProfile.Kind.ROCK).size(), "rock")
                    + (s.ground() == null ? "" : ", " + plural(1 + s.ground().tiles().size(), "ground")));
            return s;
        });
        terrain = boot.run(Boot.Step.TERRAIN, r -> {
            Terrain t = Terrain.highlands();
            r.summary(plural(t.columns() * t.rows(), "height") + ", " + plural(t.walls().size(), "rock face"));
            return t;
        });
        scenery = boot.run(Boot.Step.PLANTING, r -> {
            Scenery placed = SceneryLayout.demo(scenerySprites, DemoScene.clearings(), terrain);
            int[] kinds = new int[SceneryProfile.Kind.values().length];
            for (Scenery.Placed p : placed.placed()) kinds[p.kind().ordinal()]++;
            r.summary(plural(kinds[SceneryProfile.Kind.TREE.ordinal()], "tree") + ", "
                    + plural(kinds[SceneryProfile.Kind.TUFT.ordinal()], "tuft") + ", "
                    + plural(kinds[SceneryProfile.Kind.ROCK.ordinal()], "rock"));
            return placed;
        });
        sceneryRenderer = boot.run(Boot.Step.SCENERY_SHEETS, r -> {
            int of = scenerySprites.sprites().size();
            SceneryRenderer sr = new SceneryRenderer(scenerySprites, (name, done) -> {
                r.progress(done, of, "sheets");
                r.detail(name.replace('_', ' '));
                r.log("Scenery: " + name.replace('_', ' '));
            });
            r.progress(of, of, "sheets");
            r.summary(plural(of, "sheet"));
            return sr;
        });
        groundTexture = boot.run(Boot.Step.GROUND, r -> {
            ScenerySprites.Ground g = scenerySprites.ground();
            GroundTexture t = new GroundTexture(g, scenery.ground());
            r.summary(g == null ? "none found" : "grass and " + g.tiles().size() + " more: "
                    + String.join(", ", g.tiles().keySet()).replace('_', ' '));
            return t;
        });
        Renderers renderers = boot.run(Boot.Step.RENDERERS, r -> {
            VoidRenderer v = new VoidRenderer(groundTexture);
            r.detail("the hills: " + String.format("%,d", terrain.columns() * terrain.rows()) + " heights");
            TerrainRenderer t = new TerrainRenderer(groundTexture, terrain);
            WorldRenderer w = new WorldRenderer(v, t, sceneryRenderer, batch, sprites, objects, items);
            r.detail("the buildings and their patterns");
            BuildingCatalog catalog = BuildingCatalog.load(settings.assets.resolve("buildings"));
            BuildingCatalog.use(catalog);
            if (items.pixelPalette() != null) w.useBuildings(new BuildingRenderer(catalog, items.pixelPalette()));
            r.detail("what lies round the levels");
            w.useSurroundings(new SurroundRenderer(groundTexture, scenerySprites));
            r.summary(plural(t.triangles(), "triangle") + " of hills, " + plural(catalog.keys().size(), "building")
                    + " and " + plural(catalog.textures().size(), "pattern"));
            return new Renderers(v, t, w);
        });
        voidRenderer = renderers.voidRenderer();
        terrainRenderer = renderers.terrain();
        worldRenderer = renderers.world();
        worldRenderer.setWalls(settings.indoors(), settings.outdoors());
        boot.run(Boot.Step.SOUND_PACK, r -> {
            startSound(r);
            return null;
        });
        watchSoundEffects();
        wardrobe = boot.run(Boot.Step.WARDROBE, r -> {
            Wardrobe wd = Wardrobe.load(settings.wardrobeFile());
            int worn = 0;
            for (Slot slot : Slot.values()) if (slot != Slot.BODY && wd.get(slot) != null) worn++;
            String body = wd.get(Slot.BODY);
            r.summary((body == null ? "the stand-in body" : "the " + Wardrobe.Style.base(body).replace('_', ' ')
                    + " body") + ", " + plural(worn, "thing") + " worn");
            return wd;
        });
        autopilot = new Autopilot(settings.script);

        // (multisampling only where the window has it and the graphics want it: Lite draws without)
        if (gpu.samples() > 0 && settings.msaa > 0) glEnable(GL_MULTISAMPLE);
        else glDisable(GL_MULTISAMPLE);
        boot.run(Boot.Step.SCENE, r -> {
            switchTo(settings.start);
            r.summary(scene.loaded());
            return null;
        });
        watchMusic();
        boot.watch(Boot.Step.SCENE_SHEETS, r -> {
            // what the first frames draw asks for its sheets; done once they are all on the GPU
            if (bootRenders < 2) {
                // (on a Mac the graphics driver builds the world's shaders at this first frame: it can take a while)
                r.detail("drawing the first frame - the graphics driver readies the world's shaders");
                return false;
            }
            int resident = sprites.residentCount(), pending = sprites.pendingCount();
            r.progress(resident, resident + pending, "sheets");
            r.detail(pending == 0 ? "uploading the last of them" : pending + " decoding on "
                    + "the worker threads");
            r.summary(plural(resident, "sheet") + String.format(", %d MB of video memory",
                    sprites.residentBytes() >> 20));
            if (!sprites.busy()) return true;
            if (boot.status(Boot.Step.SCENE_SHEETS).seconds() > SHEETS_WAIT) {
                r.summary(pending + " still on the way (they show as they arrive)");
                return true;
            }
            return false;
        });
        // the game's own pace from here: the frame pacer's vsync and frame rate
        pacer.recheck();
    }

    /**
     * The graphics for this machine: with "auto", the profile it suits is put
     * into the settings the first time it is found to be that kind of machine
     * (on a machine already set up with the full graphics, nothing is
     * changed); then the sprites' video memory as the profile has it.
     */
    private void chooseGraphics() {
        GraphicsProfile profile = settings.profile(verdict.profile());
        if (settings.graphicsForced()) {
            settings.force(profile, window.scale());        // -Dlarsons.graphics=full or lite: this run only
        } else if (settings.autoGraphics() && !profile.key().equals(settings.graphicsApplied)) {
            boolean first = settings.graphicsApplied.isEmpty();
            // (a machine that has been playing with the full graphics keeps its own settings as they are)
            if (!(first && profile == GraphicsProfile.FULL)) {
                profile.apply(settings, window.scale());
                if (profile == GraphicsProfile.LITE) {
                    graphicsNote = "Lite graphics for this machine (" + String.join("; ", verdict.reasons())
                            + "). Settings, Display to change them.";
                }
            }
            settings.graphicsApplied = profile.key();
            settings.save();
        }
        if (!settings.vramGiven) settings.vramBytes = profile.vramBytes();
        hardware.remember(settings.config);
    }

    /** "Lite (auto) - world at 50 %, ...": the graphics in one line, for the console and a report. */
    public String graphicsLine() {
        GraphicsProfile p = settings.profile(verdict.profile());
        boolean custom = !p.matches(settings, window.scale());
        return p.label + (settings.autoGraphics() ? " (auto)" : "") + (custom ? ", changed by hand" : "")
                + String.format(java.util.Locale.ROOT, " - world at %d%%, view %d%%, wildlife %d%%, shadows %s, "
                        + "vibrant %s, light rays %s, %s fps, MSAA %dx, sprite memory %d MB",
                Math.round(settings.renderScale * 100), Math.round(settings.viewDistance * 100),
                Math.round(settings.wildlife * 100), settings.shadows.toLowerCase(java.util.Locale.ROOT),
                settings.vibrant ? "on" : "off", settings.lightRays && settings.vibrant ? "on" : "off",
                settings.fps == 0 ? "uncapped" : String.valueOf(settings.fps), settings.msaa,
                settings.vramBytes >> 20);
    }

    /**
     * Draw with {@code p}'s graphics from now on (Settings, Display): its
     * settings put in, the frame rate and the sprites' memory passed on, and
     * saved. {@code auto}: the machine's own profile, left to "auto".
     */
    public void useGraphics(GraphicsProfile p, boolean auto) {
        GraphicsProfile profile = auto ? verdict.profile() : p;
        settings.graphics = auto ? "auto" : profile.key();
        settings.keepGraphics();
        profile.apply(settings, window.scale());
        if (auto) settings.graphicsApplied = profile.key();
        pacer.setTarget(settings.fps);
        if (!settings.vramGiven) sprites.setBudgetBytes(settings.vramBytes);
        useMultisampling();
        settings.save();
        System.out.println("[gpu] graphics: " + graphicsLine());
    }

    /** Multisampling on or off as the settings have it - where the window was made with it (else from the next start). */
    public void useMultisampling() {
        if (window.gpu().samples() > 0 && settings.msaa > 0) glEnable(GL_MULTISAMPLE);
        else glDisable(GL_MULTISAMPLE);
    }

    /** What the game runs on. */
    public Hardware hardware() { return hardware; }

    /** Which graphics suit this machine, and why. */
    public Hardware.Verdict verdict() { return verdict; }

    /** What a hang or crash report says the game is: the machine, its graphics, what was loading, the screen. */
    private String aboutForReport() {
        StringBuilder sb = new StringBuilder();
        if (window == null || hardware == null || verdict == null) {
            // (still making the window)
            sb.append("Machine: ").append(Hardware.detect(settings.config).describe()).append('\n');
            sb.append("Opening the window and OpenGL").append('\n');
            return sb.toString();
        }
        sb.append("Machine: ").append(hardware.describe()).append('\n');
        sb.append("Graphics: ").append(window.gpu().describe().replace('—', '-')).append(", OpenGL ")
                .append(window.gpu().version()).append('\n');
        sb.append("Suits: ").append(verdict.describe()).append('\n');
        sb.append("Drawing with: ").append(graphicsLine()).append('\n');
        sb.append(String.format("Window: %dx%d points, %dx%d pixels%n", window.width(), window.height(),
                window.framebufferWidth(), window.framebufferHeight()));
        if (boot != null && !booted) {
            Boot.Status at = boot.current();
            sb.append("Loading: ").append(at == null ? "(between steps)" : at.step.group.label + " - " + at.title()
                    + String.format(" (%.1f s)", at.seconds())).append('\n');
            for (Boot.Status st : boot.steps()) {
                if (st.phase() == Boot.Phase.RUNNING) {
                    sb.append("  still going: ").append(st.title()).append(String.format(" (%.1f s) ", st.seconds()))
                            .append(st.detail().replace('\n', ' ')).append('\n');
                }
            }
        } else if (scene != null) {
            sb.append("Screen: ").append(scene.name()).append(" (frame ").append(framesOfScene + 1).append(")\n");
        }
        String slow = com.larsons.game.gfx.Shader.slowBuilds();
        if (!slow.isEmpty()) sb.append("Slow to build: ").append(slow).append('\n');
        return sb.toString();
    }

    /** The voids, the hills and the world renderer that draws on them, made together. */
    private record Renderers(VoidRenderer voidRenderer, TerrainRenderer terrain, WorldRenderer world) {}

    /** Seconds the loading screen waits for the first scene's sprite sheets before letting them pop in. */
    static final double SHEETS_WAIT = 20;
    /** What sheets may spend a frame uploading while the loading screen is up (nothing else needs the frame). */
    private static final long BOOT_UPLOAD_NS = 12_000_000L;
    /** Seconds the loading screen takes to fade away once everything is in. */
    private static final double BOOT_FADE = 0.45;

    /** Where how long each loading step took is kept, to weigh the next start's bar by. */
    private Path bootFile() {
        return settings.config.resolve("boot.json");
    }

    /** "1 tree", "1,204 trees". */
    static String plural(long n, String word) {
        return String.format("%,d ", n) + word + (n == 1 ? "" : word.endsWith("s") ? "es" : "s");
    }

    /** What the loading screen calls the scene the game starts in. */
    static String startName(String start) {
        String n = start == null ? "" : start.trim();
        String lower = n.toLowerCase();
        if (lower.startsWith("hordeedit:")) return "the horde map " + n.substring(10).trim() + " in the horde editor";
        if (lower.startsWith("horde:")) return "the horde map " + n.substring(6).trim();
        if (lower.startsWith("edit:")) return "the level " + n.substring(5).trim() + " in Creative Mode";
        if (lower.startsWith("play:")) return "the level " + n.substring(5).trim();
        return switch (lower) {
            case "demo" -> "the demo";
            case "cutscene" -> "the cutscene";
            case "creative" -> "Creative Mode";
            default -> "the main menu";
        };
    }

    /**
     * Index every sprites folder (the longest step: hundreds of folders of
     * thousands of sheets), reporting each folder as it is done.
     */
    private SpriteLibrary indexSprites(Boot.Report r, GpuInfo gpu) {
        Path assets = settings.spritesDir().toAbsolutePath().getParent();
        String own = settings.spritesDir().getFileName() + "/", bodies = settings.spritesDir().getFileName() + "_";
        int[] before = {0};
        SpriteLibrary lib = new SpriteLibrary(settings.spritesDir(), settings.vramBytes, settings.spriteScale,
                settings.classicAnimations, (done, of, folder, sheets) -> {
            String where = assets == null ? folder.toString()
                    : assets.relativize(folder.toAbsolutePath()).toString().replace('\\', '/');
            r.progress(done, of, "folders");
            r.detail(where + "\n" + String.format("%,d sheets so far", sheets));
            // "gloves/black_leather_px64", "masculine/gloves/black_leather_px64"
            String item = where.startsWith(own) ? where.substring(own.length())
                    : where.startsWith(bodies) ? where.substring(bodies.length()) : where;
            r.log(String.format("%,d sheets  %s", sheets - before[0], item));
            before[0] = sheets;
        });
        lib.setMaxTexture(Math.min(gpu.maxTexture(), 16384));
        SpriteLibrary.Census c = lib.census();
        r.summary(plural(c.sheets(), "sheet") + ", " + plural(c.items(), "item")
                + (settings.classicAnimations ? ", first animations too" : ""));
        return lib;
    }

    /**
     * The sound pack in {@code assets/sounds}: its folders and key list kept
     * up to date (a read-only assets folder is fine - there is just nothing
     * to scaffold), decoded ahead in the background; the player's own sounds
     * ({@code config/sounds.json}) loaded, and their volumes set. Nothing
     * here needs an audio device; without one every sound is a no-op.
     */
    private void startSound(Boot.Report r) {
        SoundPack.useDir(settings.soundsDir());
        r.detail(relative(settings.soundsDir()));
        try {
            SoundPack.scaffold(settings.soundsDir());
        } catch (java.io.IOException | RuntimeException e) {
            System.err.println("[sound] cannot set up " + settings.soundsDir() + ": " + e.getMessage());
        }
        Sounds.useStore(settings.config);
        com.larsons.game.save.Saves.useFolder(settings.config.resolve("saves"));
        com.larsons.game.overworld.MapView.useAssets(settings.assets);
        com.larsons.game.overworld.MapView.useAssets(settings.assets);
        Sounds.load();
        Sounds.setMasterVolume(settings.masterVolume);
        for (SoundCategory c : SoundCategory.values()) {
            Sounds.setCategoryVolume(c, settings.soundVolumes.getOrDefault(c.key(), 1.0));
        }
        int own = Sounds.all().size();
        r.summary(plural(SoundKeys.all().size(), "sound") + (own > 0 ? ", " + own + " of your own" : ""));
        Sounds.preload();
    }

    /** The sound effects decoding in the background ({@link Sounds#preload}), on the loading screen. */
    private void watchSoundEffects() {
        Path root = settings.soundsDir();
        Path[] seen = {null};
        boot.watch(Boot.Step.SOUND_EFFECTS, r -> {
            Sounds.Preload p = Sounds.preloadProgress();
            if (p.total() < 0) {
                r.detail("finding the files in " + relative(root));
                return false;
            }
            r.progress(p.done(), p.total(), "files");
            if (p.current() != null && !p.current().equals(seen[0])) {
                seen[0] = p.current();
                String file = root.relativize(p.current()).toString().replace('\\', '/');
                r.detail(file);
                r.log("Sound: " + file);
            }
            r.summary(plural(p.total(), "file"));
            return p.finished();
        });
    }

    /** The first scene's song decoding ({@link Music}), on the loading screen. */
    private void watchMusic() {
        String[] file = {null};
        boot.watch(Boot.Step.MUSIC, r -> {
            String song = Music.wanted();
            if (song.isEmpty()) {
                r.summary("none here");
                return true;
            }
            if (file[0] == null) {
                Path f = Sounds.describe(song).file();
                file[0] = f == null ? song + " (no file)" : f.getFileName().toString();
            }
            r.detail(file[0]);
            if (!Music.settled()) return false;
            r.summary(Music.current().equals(song) ? file[0] + ", playing" : file[0] + ", silent");
            r.log("Music: " + file[0]);
            return true;
        });
    }

    /**
     * How the loading screen is drawn while a step runs on the main thread:
     * a frame of it alone (the window's events handled, so it can be moved,
     * and closed), and a failure held on screen.
     */
    private final class BootDisplay implements Boot.Display {

        @Override
        public void frame() {
            Watchdog.beat();
            Input in = window.input();
            window.pollEvents();
            if (window.shouldClose()) throw new Boot.Closed();
            if (in.pressed(GLFW_KEY_F12)) pendingShot = Screenshot.defaultPath();
            drawBoot();
            in.endFrame();
        }

        @Override
        public void failed(Boot.Status step, Throwable error) {
            error.printStackTrace();
            Input in = window.input();
            in.endFrame();
            while (!window.shouldClose()) {
                Watchdog.beat();
                window.pollEvents();
                if (in.anyPressed()) break;
                boot.poll();   // what was already going on in the background still finishes on screen
                drawBoot();
                in.endFrame();
                try {
                    Thread.sleep(16);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }

        private void drawBoot() {
            glViewport(0, 0, window.framebufferWidth(), window.framebufferHeight());
            glClearColor(Theme.BACKGROUND[0], Theme.BACKGROUND[1], Theme.BACKGROUND[2], 1);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            ui.begin();
            loading.draw(1);
            ui.end();
            takeShot(false);
            window.swapBuffers();
        }
    }

    /** The loop. Returns when the window closes or a scene quits. */
    public void run() {
        while (!window.shouldClose() && !quit) {
            Watchdog.beat();
            window.pollEvents();
            double dt = pacer.beginFrame();

            Input in = window.input();
            // while the loading screen covers the scene, the scene stands still and hears nothing
            boolean booting = !booted;
            if (!booting) for (List<String> drop : in.takeDrops()) drop(drop.stream().map(Path::of).toList());
            if (in.pressed(GLFW_KEY_F12)) {
                pendingShot = Screenshot.defaultPath();
                Sounds.play(SoundKeys.ui("screenshot"));
            }
            if (!booting) autopilot.step(dt, this);
            // F11 (or what it is rebound to) and Alt+Enter: full screen and back, on any screen
            if (in.pressed(com.larsons.game.input.Action.FULLSCREEN) || in.pressed(GLFW_KEY_F11)
                    || (in.pressed(GLFW_KEY_ENTER) && (in.down(GLFW_KEY_LEFT_ALT) || in.down(GLFW_KEY_RIGHT_ALT)))) {
                in.consumeKey(GLFW_KEY_F11);
                in.consumeKey(GLFW_KEY_ENTER);
                toggleFullscreen();
            }
            if (!booting) ui.newFrame();
            Music.update(dt);

            long t0 = System.nanoTime();
            sprites.beginFrame();
            if (booting) {
                sprites.pump(BOOT_UPLOAD_NS);
                in.endFrame();
            } else {
                if (in.pressed(Action.PERF)) {
                    settings.perfOverlay = !settings.perfOverlay;
                    settings.save();
                }
                sprites.pump();
                if (!settingsMenu.open() && in.pressed(com.larsons.game.input.Action.SETTINGS)
                        && !importer.visible()) {
                    in.consume(com.larsons.game.input.Action.SETTINGS);
                    settingsMenu.open(null);
                }
                // (the gamepad drives the settings as a menu, whatever the screen under them was doing)
                if (settingsMenu.open()) in.setUiMode(true);
                // (under the settings the screen stands still: a game paused, an editor waiting)
                if (!importer.visible() && !settingsMenu.open()) scene.update(dt);
            }
            long t1 = System.nanoTime();

            glViewport(0, 0, window.framebufferWidth(), window.framebufferHeight());
            glClearColor(Theme.BACKGROUND[0], Theme.BACKGROUND[1], Theme.BACKGROUND[2], 1);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            graded = false;
            com.larsons.game.gfx.Visuals.now = settings.visuals();
            com.larsons.game.gfx.Quality.now = settings.quality();
            pointers.clearHint();
            // under the settings the screen is drawn, but hears nothing
            in.setMuted(settingsMenu.open());
            if (framesOfScene < 2) {
                // (a screen's first frame: Apple's OpenGL builds the shaders it draws with now - slow, not stuck)
                Watchdog.patience(FIRST_FRAMES_PATIENCE, "the first frame of " + scene.name()
                        + " (the graphics driver builds the shaders a screen draws with at its first frame)");
            }
            scene.render();
            framesOfScene++;
            in.setMuted(false);
            if (!booting) applyGrade();
            if (booting) bootRenders++;
            if (loading != null) drawLoading(dt);
            drawOverlays(dt);

            if (!booting) {
                ui.drawFocus();
                // (a story's own class; outside a story - the menus, the demo, the editor - the gear arrow)
                com.larsons.game.save.SaveGame playing = com.larsons.game.save.Saves.active();
                pointers.apply(window, settings.pointer, playing != null ? playing.heroClass() : "",
                        settings.dynamicPointer ? ui.pointerHint() : "", in.mouseDown(0), in.padFocusing() && !in.padPointer());
            }
            takeShot(!autopilot.active());
            // (the drawing's time is to here: the swap after it waits for the display, which is no work of ours)
            Perf.endFrame(t1 - t0, System.nanoTime() - t1, dt, settings.logPerf);
            window.swapBuffers();
            in.endFrame();
            pacer.endFrame();
        }
    }

    /**
     * The loading screen over the first scene while its last background work
     * finishes, then fading away to show it.
     */
    private void drawLoading(double dt) {
        if (!booted && boot.poll()) {
            booted = true;
            System.out.println("[boot] " + boot.report());
            Boot.save(bootFile(), boot.timings());
            if (graphicsNote != null) {
                toast(graphicsNote, Theme.HINT);
                graphicsNote = null;
            }
        }
        if (booted) fade -= dt / BOOT_FADE;
        if (fade <= 0) {
            loading = null;
            return;
        }
        ui.begin();
        loading.draw((float) Math.min(1, fade));
        ui.end();
    }

    private void takeShot(boolean toast) {
        if (pendingShot == null) return;
        Path saved = Screenshot.capture(window.framebufferWidth(), window.framebufferHeight(), pendingShot);
        if (saved != null) {
            System.out.println("[screenshot] " + saved.toAbsolutePath());
            if (toast) toast("Screenshot saved: " + saved, Theme.HINT);
        }
        pendingShot = null;
    }

    /**
     * F11: full screen on the monitor the window is on, switched to its
     * fastest refresh rate ({@link Window#setFullscreen}) - or back into the
     * window.
     */
    public void toggleFullscreen() {
        var full = com.larsons.game.gfx.Window.Mode.of(settings.fullscreenKind,
                com.larsons.game.gfx.Window.Mode.BORDERLESS);
        if (full == com.larsons.game.gfx.Window.Mode.WINDOWED) full = com.larsons.game.gfx.Window.Mode.BORDERLESS;
        setDisplayMode(window.fullscreen() ? com.larsons.game.gfx.Window.Mode.WINDOWED : full);
    }

    /**
     * Show the window as {@code mode} - windowed, borderless over the
     * monitor, or with the monitor to itself - and keep it so for the next
     * start (and, for a full screen, as the one F11 goes to).
     */
    public void setDisplayMode(com.larsons.game.gfx.Window.Mode mode) {
        int hz = window.setMode(mode);
        pacer.recheck();
        var now = window.mode();
        settings.displayMode = now.name().toLowerCase(java.util.Locale.ROOT);
        if (now != com.larsons.game.gfx.Window.Mode.WINDOWED) settings.fullscreenKind = settings.displayMode;
        settings.save();
        System.out.println("[gpu] " + now.label + (hz > 0 ? " at " + hz + " Hz" : "")
                + " - frame pacing: " + pacer.describe());
        String key = window.input().label(com.larsons.game.input.Action.FULLSCREEN);
        if (now != mode) {
            toast("The display would not switch to " + mode.label.toLowerCase(java.util.Locale.ROOT), Theme.WARNING);
        } else {
            toast(now == com.larsons.game.gfx.Window.Mode.WINDOWED ? "Windowed (" + key + ": full screen)"
                    : now.label + (hz > 0 ? ", " + hz + " Hz" : "") + " (" + key + ": back to the window)", Theme.HINT);
        }
    }

    /** Open the settings over whatever screen is up (at {@code tab}, or the one last open). */
    public void openSettings(com.larsons.game.scene.SettingsMenu.Tab tab) {
        settingsMenu.open(tab);
    }

    public void openSettings() {
        settingsMenu.open(null);
    }

    /** Whether the settings are up over the screen. */
    public boolean settingsOpen() { return settingsMenu.open(); }

    private void drawOverlays(double dt) {
        ui.begin();
        // Bottom centre, stacking upward, clear of the HUD and the help bar.
        float y = ui.height() - 84;
        for (int i = toasts.size() - 1; i >= 0; i--) {
            Toast t = toasts.get(i);
            t.life()[0] -= dt;
            if (t.life()[0] <= 0) {
                toasts.remove(i);
                continue;
            }
            float a = (float) Math.min(1, t.life()[0] / 0.4);
            float w = ui.body.width(t.text()) + 28;
            float x = (ui.width() - w) / 2;
            ui.rect(x, y, w, 32, Theme.withAlpha(Theme.rgb(26, 19, 14, 1f), 0.92f * a));
            ui.outline(x, y, w, 32, 1, Theme.withAlpha(Theme.SOOT, a));
            ui.outline(x + 1, y + 1, w - 2, 30, 1, Theme.withAlpha(Theme.BRASS, 0.8f * a));
            ui.text(ui.body, t.text(), x + 14, y + 5, Theme.withAlpha(t.color(), a));
            y -= 38;
        }
        if (settings.perfOverlay && booted) drawPerf();
        if (booted) settingsMenu.draw(ui);
        // The importer is modal: it draws over everything, toasts included.
        importer.draw(ui, this);
        ui.end();
    }

    /**
     * The performance overlay (F8): a brass plate in the top right corner
     * with the frame rate, what the update and the drawing take, the draw
     * calls, and what the scene is running - in the game and the editors.
     */
    private void drawPerf() {
        List<String> lines = new java.util.ArrayList<>();
        lines.add(String.format("%.0f fps  ·  %.1f ms  ·  longest %.1f ms", pacer.fps(), pacer.averageMs(),
                pacer.worstMs()));
        lines.addAll(Perf.lines());
        float w = 0;
        for (String l : lines) w = Math.max(w, ui.small.width(l));
        w += 24;
        float[] inset = scene.perfInset();
        float h = 12 + 18 * lines.size(), x = ui.width() - w - inset[0], y = inset[1];
        ui.rect(x, y, w, h, Theme.withAlpha(Theme.rgb(26, 19, 14, 1f), 0.88f));
        ui.outline(x, y, w, h, 1, Theme.SOOT);
        ui.outline(x + 1, y + 1, w - 2, h - 2, 1, Theme.withAlpha(Theme.BRASS, 0.8f));
        // the frame's time against the display's: green with room to spare, amber near it, red over
        double budget = 1000.0 / Math.max(30, pacer.target() > 0 ? pacer.target() : pacer.refresh());
        double spent = Perf.updateMs() + Perf.renderMs();
        float[] first = spent > budget ? Theme.WARNING : spent > budget * 0.7 ? Theme.ACCENT : Theme.OK;
        for (int i = 0; i < lines.size(); i++) {
            ui.text(ui.small, lines.get(i), x + 12, y + 6 + 18 * i, i == 0 ? first : i < 4 ? Theme.ITEM : Theme.HINT);
        }
    }

    // --- scenes ----------------------------------------------------------------------

    /**
     * Switch to "menu", "demo", "cutscene", "mapedit" (the overworld map
     * editor), "newgame" (the character creator), "creative" (Creative Mode on a
     * new level), "edit:&lt;level&gt;" or "play:&lt;level&gt;" (a level's folder
     * in {@code assets/levels}).
     */
    public void switchTo(String name) {
        String n = name.trim();
        String lower = n.toLowerCase();
        Scene next;
        if (lower.startsWith("horde:") || lower.startsWith("hordeedit:")) {
            boolean edit = lower.startsWith("hordeedit:");
            String id = n.substring(n.indexOf(':') + 1).trim();
            Path folder = settings.hordeDir().resolve(id);
            try {
                com.larsons.game.level.Level level = com.larsons.game.level.LevelIO.load(folder);
                next = edit ? com.larsons.game.editor.CreativeScene.horde(this, level, folder)
                        : DemoScene.horde(this, level, id, null);
            } catch (java.io.IOException | RuntimeException e) {
                System.err.println("[horde] cannot open " + folder + ": " + e.getMessage());
                toast("Cannot open " + relative(folder) + ": " + e.getMessage(), Theme.WARNING);
                next = new MainMenuScene(this);
            }
        } else if (lower.startsWith("edit:") || lower.startsWith("play:")) {
            Path folder = settings.levelsDir().resolve(n.substring(5).trim());
            try {
                com.larsons.game.level.Level level = com.larsons.game.level.LevelIO.load(folder);
                next = lower.startsWith("edit:") ? new com.larsons.game.editor.CreativeScene(this, level, folder)
                        : new DemoScene(this, level, null, 0, null);
            } catch (java.io.IOException | RuntimeException e) {
                System.err.println("[levels] cannot open " + folder + ": " + e.getMessage());
                toast("Cannot open " + relative(folder) + ": " + e.getMessage(), Theme.WARNING);
                next = new MainMenuScene(this);
            }
        } else {
            next = switch (lower) {
                case "demo" -> new DemoScene(this);
                case "mapedit" -> new com.larsons.game.editor.OverworldEditor(this, null);
                case "newgame" -> new com.larsons.game.scene.CreatorScene(this,
                        Math.max(0, com.larsons.game.save.Saves.free()));
                case "cutscene" -> new com.larsons.game.scene.CutsceneScene(this);
                case "creative" -> new com.larsons.game.editor.CreativeScene(this,
                        com.larsons.game.level.Level.blank("New level", com.larsons.game.level.Level.DEFAULT_SIZE),
                        null);
                default -> new MainMenuScene(this);
            };
        }
        switchTo(next);
    }

    /** Switch to {@code next}, as it is (the level editor coming back from its play-test keeps its state). */
    public void switchTo(Scene next) {
        if (scene != null) scene.exit();
        scene = next;
        framesOfScene = 0;
        scene.enter();
        window.setTitle(TITLE + " — " + scene.name());
    }

    public Scene scene() { return scene; }

    public void quit() {
        quit = true;
    }

    // --- shared services -------------------------------------------------------------

    @Override
    public void toast(String text, float[] color) {
        toasts.add(new Toast(text, color, new double[]{3.2}));
        if (toasts.size() > 4) toasts.remove(0);
    }

    /**
     * Files dropped on the window go to {@code target} first while it is set
     * (the Sounds menu takes an MP3 dropped on a row): it says whether it
     * took them; what it does not take goes to the sprite importer. Null:
     * everything goes to the importer.
     */
    @Override
    public void setDropTarget(java.util.function.Predicate<List<Path>> target) {
        dropTarget = target;
    }

    /** Files dropped on the window (or by a script): the drop target's if it takes them, else the importer's. */
    public void drop(List<Path> files) {
        if (dropTarget != null && dropTarget.test(files)) return;
        // (not on the main menu or the new game screens: sheets are imported from Pause → Import sprite sheets)
        if (scene instanceof MainMenuScene || scene instanceof com.larsons.game.scene.CreatorScene) return;
        if (SpritePack.isPacked(settings.spritesDir())) {
            // a shared copy reads its sheets out of assets/sprites.pack, which is not written to
            toast("This copy of the game keeps its sprite sheets in " + SpritePack.FILE
                    + " - sprite sheets can only be imported into an assets/sprites folder", Theme.WARNING);
            return;
        }
        importer.open(files);
    }

    public void requestScreenshot(Path file) {
        pendingShot = file;
    }

    /** A path relative to the working directory (the repository), for messages. */
    @Override
    public String relative(Path p) {
        if (SpritePack.isPacked(p)) return "assets/" + SpritePack.FILE + p.toAbsolutePath();
        Path abs = p.toAbsolutePath().normalize();
        Path cwd = Path.of("").toAbsolutePath();
        return abs.startsWith(cwd) ? cwd.relativize(abs).toString().replace('\\', '/') : abs.toString();
    }

    public void saveWardrobe() {
        wardrobe.save(settings.wardrobeFile());
    }

    @Override
    public Settings settings() { return settings; }

    @Override
    public Window window() { return window; }

    public Ui ui() { return ui; }

    /**
     * The colour grade: what the art's 128 colours are shown as (Pause,
     * Colours). Read from {@code config/colours.json} the first time.
     */
    public com.larsons.game.grade.Grading grading() {
        if (grading == null) {
            com.larsons.game.sprite.PixelPalette p = com.larsons.game.sprite.PixelPalette.load(settings.spritesDir());
            int[] colours;
            if (p == null) {
                // (no palette with the art: a plain spread of 128 colours to grade by)
                colours = new int[128];
                for (int i = 0; i < 128; i++) {
                    colours[i] = i < 16 ? 0x111111 * i : com.larsons.game.grade.Colours.rgb((i % 16) * 22.5,
                            0.35 + 0.6 * ((i / 16) % 2), 0.25 + 0.107 * (i / 16));
                }
            } else {
                int[] f = p.fills(), l = p.lines();
                colours = new int[f.length + l.length];
                System.arraycopy(f, 0, colours, 0, f.length);
                System.arraycopy(l, 0, colours, f.length, l.length);
            }
            grading = new com.larsons.game.grade.Grading(colours);
            grading.load(gradingFile());
        }
        return grading;
    }

    /** {@code config/colours.json}. */
    public Path gradingFile() {
        return settings.config.resolve("colours.json");
    }

    public void saveGrading() {
        if (grading != null) grading.save(gradingFile());
    }

    /**
     * Put the colour grade on what has been drawn this frame so far. A scene
     * calls it before drawing what is not to be graded (a menu over the
     * game); whatever has not been graded by the frame's end is graded then.
     * Once a frame; never in the middle of a batch.
     */
    public void applyGrade() {
        if (graded) return;
        graded = true;
        com.larsons.game.grade.Grading g = grading();
        if (g.identity()) return;
        if (gradeFilter == null) gradeFilter = new com.larsons.game.gfx.GradeFilter();
        gradeFilter.apply(g, window.framebufferWidth(), window.framebufferHeight());
    }

    public com.larsons.game.ui.Pointers pointers() { return pointers; }

    public Batch batch() { return batch; }

    public SpriteLibrary sprites() { return sprites; }

    /** The sprite sheets of things in the world that are not characters (assets/sprites/objects/). */
    public ObjectSprites objects() { return objects; }

    /** The items' turning sprites, their weapon tiers' colours and their inventory icons (assets/sprites/items/). */
    public ItemSprites items() { return items; }

    /** The cutscene close-ups (assets/closeups/), drawn through {@link #sprites()}. */
    public CloseupLibrary closeups() { return closeups; }

    private CloseupLibrary wardrobeCloseups;

    /**
     * The wardrobe's close-ups (assets/wardrobe_closeups/): every item waist
     * up, at rest, from all eight sides - read the first time the wardrobe's
     * close-up is shown.
     */
    public CloseupLibrary wardrobeCloseups() {
        if (wardrobeCloseups == null) {
            wardrobeCloseups = new CloseupLibrary(settings.assets.resolve("wardrobe_closeups"), true);
        }
        return wardrobeCloseups;
    }

    /** The main menu's cutscene script. */
    public java.nio.file.Path menuCutscene() { return settings.assets.resolve("cutscenes").resolve("menu.cut"); }

    public WorldRenderer worldRenderer() { return worldRenderer; }

    /**
     * The scenery the demo and the menu stand in - the trees, grass and rocks
     * of {@code assets/scenery/}, planted by {@link SceneryLayout} - or none
     * while it is hidden (P, Pause → Settings → Scenery): hidden, it is not
     * in her way either.
     */
    public Scenery scenery() { return settings.showProps ? scenery : Scenery.NONE; }

    /** The demo's scenery and the ground it lays out, shown or not. */
    public Scenery demoScenery() { return scenery; }

    /** The ground the demo and the menu stand on: the highlands north of the spawn ({@link Terrain#highlands}). */
    public Terrain terrain() { return terrain; }

    /** The scenery's sprites and the ground's grass, as found in {@code assets/scenery/}. */
    public ScenerySprites scenerySprites() { return scenerySprites; }

    public Wardrobe wardrobe() { return wardrobe; }

    /**
     * A new playthrough is beginning: nothing left on from any other. What a
     * playthrough is - who she is, what she carries, the day and the hour,
     * her missions, the map, what she has seen of each place, the tips she
     * has been given - is all in its save, which starts empty; this puts
     * back what is kept outside it: the debug code (every cosmetic unlocked)
     * goes off - unless dev mode is on (the main menu's Codes), which keeps
     * every cosmetic unlocked until it is turned off.
     */
    public void freshPlaythrough() {
        if (settings.devUnlocked) return;           // (dev mode keeps everything unlocked, on purpose)
        if (settings.debugTools || com.larsons.game.world.Wearables.everything()) {
            settings.debugTools = false;
            com.larsons.game.world.Wearables.setEverything(false);
            settings.save();
        }
    }

    public ImportPanel importer() { return importer; }

    public double fps() { return pacer.fps(); }

    /** What holds the frame rate steady, and its numbers (frame times, the worst of them). */
    public FramePacer pacer() { return pacer; }

    @Override
    public void close() {
        if (scene != null) scene.exit();
        saveWardrobe();
        settings.save();
        Music.reset();
        Sounds.dispose();
        worldRenderer.close();
        items.close();
        sceneryRenderer.close();
        terrainRenderer.close();
        voidRenderer.close();
        groundTexture.close();
        sprites.close();
        pointers.close();
        settingsMenu.dispose();
        if (gradeFilter != null) gradeFilter.close();
        com.larsons.game.ui.CardArt.dispose();
        ui.close();
        batch.close();
        window.close();
    }
}
