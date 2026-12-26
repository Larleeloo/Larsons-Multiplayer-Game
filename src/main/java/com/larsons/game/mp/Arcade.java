package com.larsons.game.mp;

import com.larsons.game.account.PlayerSave;
import com.larsons.game.account.SaveFolder;
import com.larsons.game.account.Vault;
import com.larsons.game.audio.JukeboxPlayer;
import com.larsons.game.audio.Music;
import com.larsons.game.audio.SoundCategory;
import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.SoundPack;
import com.larsons.game.audio.Songs;
import com.larsons.game.audio.Sounds;
import com.larsons.game.core.FramePacer;
import com.larsons.game.core.Host;
import com.larsons.game.core.Screenshot;
import com.larsons.game.core.Settings;
import com.larsons.game.core.Watchdog;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.g3d.world.Quality;
import com.larsons.game.gfx.Batch;
import com.larsons.game.gfx.Font;
import com.larsons.game.gfx.Window;
import com.larsons.game.input.Action;
import com.larsons.game.input.Bindings;
import com.larsons.game.input.Input;
import com.larsons.game.input.Rumble;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.net.Jukebox;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Site;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

/**
 * The multiplayer game: its window, its screens, and the lobby it hosts or
 * has joined.
 *
 * <p>It starts at the launch prompt ({@link LaunchScreen}): host a lobby,
 * connect to one, or host and play. Hosting runs the lobby's {@link Server}
 * in this program, on a port of the player's choosing; playing - whether in
 * one's own lobby or someone else's - is a {@link Session}, which this
 * class moves on every frame whatever screen is up, so a player in the
 * wardrobe or the settings stays in the lobby.
 *
 * <p>Joining a lobby means signing in to an account there ({@link
 * ConnectingScreen}); hosting one keeps everyone's accounts in this
 * computer's encrypted {@link Vault}. The player's own save ({@link
 * PlayerSave}: their name, look, and the lobbies they have accounts in) is
 * kept in the {@link SaveFolder}, outside the game's folder, so every version
 * of the game finds it.
 *
 * <p>Anywhere: F10 the settings ({@link ArcadeSettings}), F11 full screen,
 * F12 a screenshot, F8 the performance numbers (each rebindable).
 */
public final class Arcade implements AutoCloseable, Host {

    public static final String TITLE = "Larson's Arcade";

    private final Settings settings;
    private final LobbySettings lobby;
    private final PlayerSave playerSave;
    private final Options options;
    private final Window window;
    private final Batch batch;
    private final Ui ui;
    private final FramePacer pacer;
    private final Renderer renderer;
    private final Assets assets;
    private final Stage stage;
    /** What Stay Buried has outside its own screen: what plays on its cabinet, its title, and its orchestra. */
    private final CabinetScreen cabinetScreen;
    private final ShooterMusic shooterMusic = new ShooterMusic();
    private final ShooterTitle shooterTitle;
    private final Crowd crowd;
    private final ArcadeSettings settingsMenu;
    private final Rumble rumble = new Rumble();
    private Screen screen;
    private LobbyScreen lobbyScreen;
    private Ui.Letters shooterLetters;
    private float shooterScale;

    private Server server;
    private Session session;
    private String sessionPlace = "";
    private boolean sessionIn;
    private final PlayerInput want = new PlayerInput();
    private boolean steered;
    private int chatHeard;
    private final List<Bot> bots = new ArrayList<>();

    /** The digits last typed on the number pad (for the host's override, {@link #OVERRIDE_CODE}), and how long ago. */
    private final StringBuilder numpad = new StringBuilder();
    private double numpadAge;
    /** Whether the host's override was on, as the lobby last said. */
    private boolean overrideShown;

    /** What the host types on the number pad to see every cosmetic there is (and again to stop). */
    static final String OVERRIDE_CODE = "1025";

    private boolean quit;
    private Path pendingShot;
    private int frames;
    private boolean hideHud;

    private record Toast(String text, float[] color, double[] life) {}

    private final List<Toast> toasts = new ArrayList<>();

    /**
     * What the command line asks for (mostly for trying things out and taking
     * the README's pictures): {@code --screen=launch|host|join|lobby|wardrobe|shooter|tomb|graveyard|speedtest}
     * (shooter: a lobby with the looter-shooter open, and straight into it; the last three: its test
     * rooms, and their speed test begun at once),
     * {@code --port=7777}, {@code --look=<appearance>}, {@code --name=...},
     * {@code --view=first|third}, {@code --camera=x,y,z,yaw,pitch} (degrees:
     * the camera put there, the scene still running), {@code --bots=N}
     * (players run by the program, to fill a lobby), {@code
     * --open=pause|chat|wheel|players|orbit|crouch|down|settings[:tab]} (a menu
     * opened at the start, or the player held looking at themselves, crouching,
     * looking down: several joined by {@code +}; {@code cabinet}: sat at the nearest cabinet), {@code
     * --pin=NNNNNN} (sign in as {@code --name} with it by itself, making the account if there is none),
     * {@code --room=tomb} (or any other size of {@link Site.Size}: every door of the looter-shooter leads to a room of that kind),
     * {@code --shot=<png>} and {@code --frames=N} (a picture after N frames, then close).
     */
    public record Options(String screen, int port, String look, String name, String view, double[] camera,
                          int bots, String shot, int frames, String join, String open, String pin, Site.Size room) {

        public static Options parse(String[] args) {
            String screen = "launch", look = null, name = null, view = null, shot = null, join = null, open = null,
                    pin = null;
            int port = -1, bots = 0, frames = 150;
            double[] camera = null;
            Site.Size room = null;
            for (String a : args) {
                String v = a.contains("=") ? a.substring(a.indexOf('=') + 1) : "";
                if (a.startsWith("--screen=")) screen = v;
                else if (a.startsWith("--port=")) port = parseInt(v, -1);
                else if (a.startsWith("--look=")) look = v;
                else if (a.startsWith("--name=")) name = v;
                else if (a.startsWith("--view=")) view = v;
                else if (a.startsWith("--bots=")) bots = Math.max(0, Math.min(15, parseInt(v, 0)));
                else if (a.startsWith("--shot=")) shot = v;
                else if (a.startsWith("--frames=")) frames = Math.max(2, parseInt(v, 150));
                else if (a.startsWith("--join=")) join = v;
                else if (a.startsWith("--open=")) open = v;
                else if (a.startsWith("--pin=")) pin = v.strip();
                else if (a.startsWith("--room=")) {
                    for (Site.Size s : Site.Size.values()) if (s != Site.Size.GATEHOUSE && s.name().equalsIgnoreCase(v.strip())) room = s;
                }
                else if (a.startsWith("--camera=")) {
                    String[] p = v.split(",");
                    if (p.length == 5) {
                        camera = new double[5];
                        for (int i = 0; i < 5; i++) camera[i] = Double.parseDouble(p[i].trim());
                    }
                }
            }
            return new Options(screen, port, look, name, view, camera, bots, shot, frames, join, open, pin, room);
        }

        private static int parseInt(String s, int fallback) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
    }

    public Arcade(Settings settings, Options options) {
        this.settings = settings;
        this.options = options;
        this.lobby = LobbySettings.load(settings.config.resolve("lobby.json"));
        this.playerSave = PlayerSave.load(SaveFolder.playerFile());
        if (playerSave.existed()) {
            // the save is the player's, whichever version of the game (and its config folder) they play
            if (playerSave.name != null && !playerSave.name.isBlank()) lobby.name = Protocol.cleanName(playerSave.name);
            if (playerSave.look != null) lobby.look = Cosmetics.clean(Appearance.parse(playerSave.look));
        }
        if (options.look() != null) lobby.look = Cosmetics.clean(Appearance.parse(options.look()));
        if (options.name() != null) lobby.name = Protocol.cleanName(options.name());
        System.out.println("[save] " + TITLE + " " + com.larsons.game.GameVersion.NUMBER + ", saves in "
                + SaveFolder.folder().toAbsolutePath());
        Watchdog.start(Path.of("logs"), this::about);
        Theme.arcade();
        // (the 3D is drawn multisampled into its own picture: the window itself needs none)
        window = new Window(TITLE, 1280, 720, 0, settings.vsync);
        pacer = new FramePacer(window, settings.fps, settings.vsync);
        System.out.println("[gpu] " + window.gpu().describe().replace('—', '-'));
        if (window.gpu().software()) {
            (settings.gpuRequired ? System.err : System.out).println("[gpu] WARNING: OpenGL is running on a software"
                    + " rasteriser, not a GPU. Update or install the graphics driver.");
        }
        System.out.println("[gpu] frame pacing: " + pacer.describe());
        batch = new Batch();
        ui = new Ui(window, batch, true);
        window.input().setBindings(Bindings.load(settings.config.resolve("controls.json")).scope(Action::arcade));
        renderer = new Renderer();
        assets = new Assets(settings.assets.resolve("models"));
        stage = new Stage(renderer, assets);
        Path pictures = settings.assets.resolve("shooter").resolve("pictures");
        cabinetScreen = new CabinetScreen(batch, assets, pictures);
        shooterTitle = new ShooterTitle(pictures.resolve("title.jpg"), shooterMusic);
        crowd = new Crowd(assets);
        settingsMenu = new ArcadeSettings(this);
        startSound();
        Window.Mode mode = Window.Mode.of(settings.displayMode, Window.Mode.WINDOWED);
        window.show();
        if (mode != Window.Mode.WINDOWED) {
            window.setMode(mode);
            pacer.recheck();
        }
        show(new BootScreen(this));
    }

    private void startSound() {
        try {
            SoundPack.useDir(settings.soundsDir());
            try {
                SoundPack.scaffold(settings.soundsDir());
            } catch (IOException | RuntimeException e) {
                System.err.println("[sound] cannot set up " + settings.soundsDir() + ": " + e.getMessage());
            }
            Sounds.useStore(settings.config);
            Sounds.load();
            Sounds.setMasterVolume(settings.masterVolume);
            for (SoundCategory c : SoundCategory.values()) {
                Sounds.setCategoryVolume(c, settings.soundVolumes.getOrDefault(c.key(), 1.0));
            }
            Sounds.preload();
            Music.shuffle(Songs.keys(), LOBBY_MUSIC);
        } catch (RuntimeException e) {
            System.err.println("[sound] no sound: " + e.getMessage());
        }
    }

    /** How loud the arcade's own songs play, shuffled, everywhere but under a song paid for on the jukebox. */
    static final double LOBBY_MUSIC = 0.5;

    /** The jukebox's songs (playing, and next) as this game's files, looked up when they change. */
    private String jukeboxId, jukeboxNextId;
    private Path jukeboxFile, jukeboxNextFile;

    /**
     * While the jukebox plays a song in the lobby the player is in (and this
     * game has its file), that song, from the moment the host's clock is at;
     * otherwise the arcade's own songs, shuffled.
     */
    private void jukeboxMusic() {
        if (screen.quiet()) {
            JukeboxPlayer.stop();
            if (!Music.wanted().isEmpty()) Music.stop();
            return;
        }
        Session s = session;
        Session.Playing now = s != null && s.joined() ? s.jukeboxPlaying() : null;
        Path file = null;
        if (now != null) {
            if (!now.entry().id().equals(jukeboxId)) {
                jukeboxId = now.entry().id();
                jukeboxFile = Jukebox.local(SoundPack.root(), jukeboxId);
            }
            file = jukeboxFile;
        }
        if (file != null) {
            JukeboxPlayer.play(now.entry().number(), file, now.start());
            List<Protocol.JukeboxEntry> waiting = s.jukebox().queue();
            Protocol.JukeboxEntry next = waiting.isEmpty() ? null : waiting.get(0);
            if (next != null && !next.id().equals(jukeboxNextId)) {
                jukeboxNextId = next.id();
                jukeboxNextFile = Jukebox.local(SoundPack.root(), jukeboxNextId);
            }
            JukeboxPlayer.next(next == null ? 0 : next.number(), next == null ? null : jukeboxNextFile);
            if (!Music.wanted().isEmpty()) Music.stop();
        } else {
            JukeboxPlayer.stop();
            if (Music.wanted().isEmpty()) Music.shuffle(Songs.keys(), LOBBY_MUSIC);
        }
    }

    /** What the watchdog's report says about the game. */
    private String about() {
        return TITLE + " - screen " + (screen == null ? "none" : screen.getClass().getSimpleName())
                + (server != null ? ", hosting on port " + server.port() : "")
                + (session != null ? ", in a lobby (" + sessionPlace + ")" : "");
    }

    /** The first screen once the models are in, as the command line asks. */
    void booted() {
        if (window.gpu().software() && settings.gpuRequired) {
            toast("Drawn without the graphics card (slow): update the graphics driver. Settings, Display says more.",
                    Theme.WARNING);
        }
        if (options.bots() > 0 && !List.of("lobby", "server", "shooter").contains(options.screen())) {
            System.out.println("[arcade] --bots needs --screen=lobby, --screen=shooter or --screen=server");
        }
        String open = options.open() == null ? "" : options.open();
        if (open.startsWith("settings")) {
            String tab = open.contains(":") ? open.substring(open.indexOf(':') + 1) : "";
            ArcadeSettings.Tab t = null;
            for (ArcadeSettings.Tab x : ArcadeSettings.Tab.values()) if (x.label.equalsIgnoreCase(tab)) t = x;
            settingsMenu.open(t);
        }
        switch (options.screen()) {
            case "host" -> show(new HostScreen(this, false));
            case "server" -> {
                String err = host(serverConfig(), false);
                if (err != null) toast(err, Theme.WARNING);
                show(err == null ? new ServerScreen(this) : new HostScreen(this, false));
                if (err == null) bots(options.bots());
            }
            case "join" -> show(new JoinScreen(this));
            case "wardrobe" -> show(new WardrobeScreen(this, new LaunchScreen(this)));
            case "looter" -> show(new ShooterPage(this, new LaunchScreen(this)));
            case "tomb" -> TestRoomScreen.open(this, TestRoomScreen.Place.TOMB, false);
            case "graveyard" -> TestRoomScreen.open(this, TestRoomScreen.Place.GRAVEYARD, false);
            case "flooded" -> TestRoomScreen.open(this, TestRoomScreen.Place.CISTERN, false);
            case "abbey" -> TestRoomScreen.open(this, TestRoomScreen.Place.ABBEY, false);
            case "speedtest" -> {
                TestRoomScreen.open(this, TestRoomScreen.Place.TOMB, true);
                if (screen instanceof TestRoomScreen t) t.startTest();
            }
            case "lobby", "shooter" -> {
                String err = options.join() != null ? null : host(serverConfig(), true);
                if (err != null) {
                    toast(err, Theme.WARNING);
                    show(new LaunchScreen(this));
                    return;
                }
                if (options.join() != null) {
                    var t = com.larsons.game.net.Addresses.parse(options.join(), Protocol.DEFAULT_PORT);
                    join(t.host(), t.port());
                } else {
                    join("127.0.0.1", server.port());
                    bots(options.bots());
                }
                show(new ConnectingScreen(this, new LaunchScreen(this)));
            }
            default -> show(new LaunchScreen(this));
        }
    }

    /** So many players the program can run at most. */
    static final int MOST_BOTS = 15;
    /** How many of them the host has asked for last, and when (0: they are all there, or gone). */
    private int botsWanted = 7;
    private long botsAsked;

    /** The most of them there is room for in the lobby hosted here (or that would be), next to the player. */
    int mostBots() {
        return Math.min(MOST_BOTS, (server != null ? server.config().maxPlayers() : lobby.maxPlayers) - 1);
    }

    /** How many of them there are, or are to be. */
    int botsWanted() {
        return server != null && botsAsked == 0 ? bots.size() : Math.min(mostBots(), botsWanted);
    }

    /** Have {@code n} of them, once the number has stood still for a moment (it is turned past others on the way). */
    void wantBots(int n) {
        if (n == botsWanted()) return;
        botsWanted = n;
        botsAsked = server == null ? 0 : System.nanoTime();
    }

    /** Have {@code n} of them there: more come in, or the last ones go. */
    void bots(int n) {
        if (server == null) return;
        botsAsked = 0;
        int wanted = Math.max(0, Math.min(MOST_BOTS, n)), coming = 0;
        while (bots.size() > wanted) bots.remove(bots.size() - 1).close();
        // (one after another: a lobby lets only a few in at once from one address)
        for (int i = 0; bots.size() < wanted; i++) {
            int number = i;
            if (bots.stream().anyMatch(b -> b.number == number)) continue;
            bots.add(new Bot("127.0.0.1", server.port(), i, stage.world(), 0.6 + coming++ * 0.5, server::botPin));
        }
    }

    /** The lobby as the host screen would open it, from the saved settings. */
    Server.Config serverConfig() {
        int port = options.port() > 0 && Protocol.validPort(options.port()) ? options.port() : lobby.hostPort;
        return new Server.Config(port, lobby.serverName, lobby.welcome, lobby.maxPlayers, 60);
    }

    // ------------------------------------------------------------------ the loop

    public void run() {
        while (!window.shouldClose() && !quit) {
            Watchdog.beat();
            window.pollEvents();
            double dt = pacer.beginFrame();
            Input in = window.input();
            boolean overlay = settingsMenu.open();
            in.setUiMode(overlay || !screen.playing());
            if (in.pressed(GLFW_KEY_F12)) {
                pendingShot = Screenshot.defaultPath();
                Sounds.play(SoundKeys.ui("screenshot"));
            }
            if (in.pressed(Action.FULLSCREEN) || in.pressed(GLFW_KEY_F11)
                    || (in.pressed(GLFW_KEY_ENTER) && (in.down(GLFW_KEY_LEFT_ALT) || in.down(GLFW_KEY_RIGHT_ALT)))) {
                in.consumeKey(GLFW_KEY_F11);
                in.consumeKey(GLFW_KEY_ENTER);
                toggleFullscreen();
            }
            if (in.pressed(Action.PERF)) {
                settings.perfOverlay = !settings.perfOverlay;
                settings.save();
            }
            if (!overlay) numpad(in, dt);
            ui.newFrame();
            Music.update(dt);
            jukeboxMusic();
            JukeboxPlayer.update(dt);
            assets.pump();
            stage.options(settings, lobby);
            rumble.strength(lobby.rumble);
            if (!window.focused()) rumble.still();
            if (!overlay && in.pressed(Action.SETTINGS) && !Field.anyTyping()) {
                in.consume(Action.SETTINGS);
                settingsMenu.open(null);
                overlay = true;
            }

            long t0 = System.nanoTime();
            in.setMuted(overlay);
            screen.update(dt);
            in.setMuted(false);
            network(dt);
            // (one that has made room for a friend is gone for good)
            bots.removeIf(b -> {
                if (b.over()) b.close();
                return b.over();
            });
            if (botsAsked != 0 && System.nanoTime() - botsAsked > 500_000_000L && !in.mouseDown(GLFW_MOUSE_BUTTON_LEFT)) bots(botsWanted);
            for (Bot b : bots) {
                b.update(dt);
                if (server != null && b.id() > 0 && b.overridden != botsOverride) {
                    server.override(b.id(), botsOverride);
                    b.overridden = botsOverride;
                }
            }
            window.setMouseLook(!overlay && screen.mouseLook() && window.focused());
            long t1 = System.nanoTime();

            glViewport(0, 0, window.framebufferWidth(), window.framebufferHeight());
            glClearColor(Theme.BACKGROUND[0], Theme.BACKGROUND[1], Theme.BACKGROUND[2], 1);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            in.setMuted(overlay);
            screen.render(dt);
            in.setMuted(false);
            shooterMusic.rests();
            overlays(dt);
            ui.drawFocus();
            if (screen.ready()) frames++;                           // (--frames counts from the first real screen)
            if (options.shot() != null && frames == options.frames()) pendingShot = Path.of(options.shot());
            takeShot();
            if (options.shot() != null && frames > options.frames()) quit = true;
            com.larsons.game.core.Perf.endFrame(t1 - t0, System.nanoTime() - t1, dt, settings.logPerf);
            window.swapBuffers();
            in.endFrame();
            pacer.endFrame();
        }
    }

    /** The lobby moved on a frame: what the player asks for sent, everyone moved, the end of it noticed. */
    private void network(double dt) {
        if (session == null) {
            crowd.clear();
            return;
        }
        if (!steered) {
            // nobody is steering (a menu is up): stand still, looking where the player was
            want.moveX = 0;
            want.moveZ = 0;
            want.buttons = 0;
            want.emote = 0;
        }
        steered = false;
        boolean was = session.joined();
        session.update(dt, want);
        if (!was && session.joined()) {
            // in: look the way the host stood the player
            want.yaw = session.spawnYaw();
            want.pitch = 0;
            sessionIn = true;
            remember();
        }
        for (Protocol.Wallet w : session.takeWalletNews()) {
            boolean got = w.kind() == Protocol.WALLET_UNLOCK || w.kind() == Protocol.WALLET_PRIZE;
            toast(w.why(), got ? Theme.ACCENT : w.kind() == Protocol.WALLET_STAKE || w.tokensChange() < 0 ? Theme.HINT
                    : w.tokensChange() > 0 || w.ticketsChange() > 0 ? Theme.OK : Theme.BRASS_LIGHT);
            if (w.kind() == Protocol.WALLET_DAILY || w.kind() == Protocol.WALLET_REWARD
                    || w.kind() == Protocol.WALLET_GIFT) {
                Sounds.play(SoundKeys.ui(w.tokensChange() > 0 || w.ticketsChange() > 0 ? "shop_sell" : "select"), 0.8);
            } else if (got) {
                Sounds.play(SoundKeys.ui("shop_sell"), 0.9);
            }
            remember();
        }
        Protocol.Unlocks unlocks = session.unlocks();
        if (unlocks != null && unlocks.override() != overrideShown) {
            overrideShown = unlocks.override();
            toast(overrideShown ? "Host override on: every cosmetic is open to look at and wear. " + OVERRIDE_CODE
                    + " again turns it off." : "Host override off: back to what your account has.", Theme.ACCENT);
        }
        List<Protocol.PetAction> petted = session.takePetNews();
        // (in the looter-shooter's room the lobby is somewhere else: nobody in it is seen, heard or moved on)
        if (!session.inArena()) {
            crowd.hear(!settingsMenu.open());
            crowd.update(dt, session);
            // pets petted and fed (the host tells everyone): each turns to whoever it was, happy or eating
            for (var acted : petted) crowd.petActed(acted);
        }
        if (session.chatCount() > chatHeard) {
            List<Session.Line> lines = session.chat();
            Session.Line last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
            if (last != null && last.from() != session.myId() && chatHeard > 0) Sounds.play(SoundKeys.ui("talk"), 0.6);
            chatHeard = session.chatCount();
        }
        String ended = session.ended();
        if (ended != null) {
            String place = sessionPlace;
            closeSession();
            if (screen instanceof ConnectingScreen c) {
                c.failed(place, ended);
            } else if (server != null && server.running()) {
                toast("You left the lobby: " + ended, Theme.WARNING);
                show(new ServerScreen(this));
            } else {
                stopServer();
                show(new LaunchScreen(this, "Left " + place + ": " + ended));
            }
        }
    }

    // ------------------------------------------------------------------ hosting and joining

    /**
     * Open a lobby with {@code config} in this program (the room from the
     * arcade's model). Null when it opened, else why not (fit to show).
     */
    String host(Server.Config config, boolean quietly) {
        stopServer();
        try {
            // everyone's accounts here, encrypted: read (or begun) before the lobby opens, never written over unread
            Vault vault = Vault.open(SaveFolder.hostFolder());
            server = Server.start(config, stage.world(), vault);
            server.jukeboxFolder(SoundPack.root());
            server.arenaChallenge(lobby.challenge);
            server.arenaOnly(options.room());
            server.arena(true);
            lobby.hostPort = config.port();
            lobby.save();
            if (!quietly) Sounds.play(SoundKeys.ui("round_start"));
            window.setTitle(TITLE + " - hosting \"" + config.name() + "\" on port " + config.port());
            return null;
        } catch (IOException | RuntimeException e) {
            server = null;
            return e.getMessage();
        }
    }

    /** Start joining {@code host}:{@code port} as the player is (their name, their look). */
    void join(String host, int port) {
        closeSession();
        sessionPlace = place(host, port);
        if (options.pin() != null && !options.pin().isBlank()) {
            session = Session.join(host, port, lobby.look, new Session.Credentials(lobby.name, options.pin()));
        } else {
            session = Session.join(host, port, lobby.name, lobby.look);
        }
        sessionIn = false;
        chatHeard = 0;
        saveProfile();
        if (!"127.0.0.1".equals(host)) {
            lobby.joined(host, port);
            lobby.save();
        }
    }

    /** Leave the lobby the player is in (the lobby hosted here stays open). */
    void leaveLobby() {
        closeSession();
        lobbyScreen = null;
        Sounds.play(SoundKeys.ui("back"));
    }

    /** Close the lobby hosted here (everyone in it is told). */
    void stopServer() {
        if (server != null) {
            for (Bot b : bots) b.close();
            bots.clear();
            botsAsked = 0;
            server.close();
            server = null;
            window.setTitle(TITLE);
        }
    }

    // ------------------------------------------------------------------ the host's override

    /** Digits typed on the number pad: {@link #OVERRIDE_CODE} turns the host's override on or off. */
    private void numpad(Input in, double dt) {
        numpadAge += dt;
        if (Field.anyTyping()) return;
        for (int k = 0; k <= 9; k++) {
            if (!in.pressed(GLFW_KEY_KP_0 + k)) continue;
            if (numpadAge > 3) numpad.setLength(0);          // (the code is typed in one go)
            numpadAge = 0;
            numpad.append((char) ('0' + k));
            if (numpad.length() > OVERRIDE_CODE.length()) numpad.deleteCharAt(0);
            if (numpad.toString().equals(OVERRIDE_CODE)) {
                numpad.setLength(0);
                overrideCode();
            }
        }
    }

    /** {@link #OVERRIDE_CODE} typed: the override on (or off again) - in the lobby hosted here only. */
    private void overrideCode() {
        if (session == null || !session.joined()) return;
        if (server == null) {
            toast("That code is the host's: it works in a lobby you host.", Theme.HINT);
            return;
        }
        Protocol.Unlocks u = session.unlocks();
        boolean on = u == null || !u.override();
        override(on, false);
        Sounds.play(SoundKeys.ui(on ? "select" : "back"));
    }

    /**
     * The host's override on or off for the host's own player (and, with
     * {@code alsoBots}, the program's bots, for pictures): every cosmetic
     * shown, none bought. Only in the lobby hosted here.
     */
    void override(boolean on, boolean alsoBots) {
        if (server == null || session == null || !session.joined()) return;
        server.override(session.myId(), on);
        if (alsoBots) botsOverride = on;
    }

    /** The bots under the host's override too (each as it comes in), for pictures of what can be unlocked. */
    private boolean botsOverride;

    private void closeSession() {
        if (session != null) {
            if (sessionIn) remember();
            session.close();
            session = null;
        }
        sessionIn = false;
        overrideShown = false;
        crowd.clear();
    }

    /** The player's save notes the lobby they are signed in to, its account and what it has. */
    private void remember() {
        if (session == null || session.account() == null) return;
        Protocol.Wallet w = session.wallet();
        String lobbyName = session.welcome() == null ? "" : session.welcome().serverName();
        playerSave.signedIn(sessionPlace, lobbyName, session.account(), w == null ? 0 : w.tokens(),
                w == null ? 0 : w.tickets(), w == null ? 0 : w.prizes());
        // (a player with no name of their own yet goes by their first account's, for the next lobby's form)
        if (lobby.name == null || lobby.name.isBlank() || lobby.name.equals(LobbySettings.DEFAULT_NAME)) {
            lobby.name = session.account();
        }
        saveProfile();
    }

    /** The player's name and look into their save, and the save written. */
    void saveProfile() {
        playerSave.name = lobby.name;
        playerSave.look = lobby.look.toLine();
        playerSave.save();
    }

    /** The player's input this frame, for the lobby to fill in (it is sent as the player steers). */
    PlayerInput steer() {
        steered = true;
        return want;
    }

    /** The input last sent: where the player looks while nobody steers. */
    PlayerInput lastInput() {
        return want;
    }

    // ------------------------------------------------------------------ screens

    /** Show {@code next} in place of the screen up now. */
    public void show(Screen next) {
        if (next == screen) return;
        if (screen != null) screen.leave();
        Field.stopTyping();
        screen = next;
        if (next instanceof LobbyScreen l) lobbyScreen = l;
        next.enter();
    }

    /** The lobby's screen (made once a lobby is joined, kept while the player is in it). */
    LobbyScreen lobbyScreen() {
        if (lobbyScreen == null) lobbyScreen = new LobbyScreen(this);
        return lobbyScreen;
    }

    public Screen screen() {
        return screen;
    }

    public void quit() {
        quit = true;
    }

    // ------------------------------------------------------------------ overlays

    private void overlays(double dt) {
        ui.begin();
        float y = ui.height() - screen.toastLift();
        int room = screen.toastRoom(), shown = 0;
        for (int i = toasts.size() - 1; i >= 0; i--) {
            Toast t = toasts.get(i);
            t.life()[0] -= dt;
            if (t.life()[0] <= 0) {
                toasts.remove(i);
                continue;
            }
            if (shown++ >= room) continue;      // (the newest are the ones shown)
            float a = (float) Math.min(1, t.life()[0] / 0.4);
            String text = Ui.fit(ui.body, t.text(), ui.width() - 80);
            float w = ui.body.width(text) + 32;
            float x = (ui.width() - w) / 2;
            ui.rect(x, y, w, 34, Theme.withAlpha(Theme.PANEL, 0.9f * a));
            ui.glow(x, y, w, 34, Theme.withAlpha(t.color(), a), 0.8f);
            ui.text(ui.body, text, x + 16, y + (34 - ui.body.lineHeight()) / 2, Theme.withAlpha(t.color(), a));
            y -= 42;
        }
        if (settings.perfOverlay) drawPerf();
        settingsMenu.draw(ui);
        ui.end();
    }

    private void drawPerf() {
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT, "%.0f fps  ·  %.1f ms  ·  longest %.1f ms", pacer.fps(), pacer.averageMs(),
                pacer.worstMs()));
        List<String> own = screen.perf();
        if (own != null) {
            lines.addAll(own);
        } else {
            lines.add(String.format(Locale.ROOT, "3D: %d draws, %,d triangles, %d x %d", renderer.drawCalls(),
                    renderer.triangles(), renderer.width(), renderer.height()));
        }
        if (session != null && session.joined()) {
            var me = session.person(session.myId());
            lines.add("Lobby: " + session.people().size() + " here" + (me != null && me.pingMs >= 0
                    ? ", ping " + me.pingMs + " ms" : "") + (session.client() != null ? ", " + session.status() : ""));
        }
        if (server != null) {
            lines.add(String.format(Locale.ROOT, "Hosting: tick %.2f ms (worst %.2f), %d players, %s",
                    server.tickMs(), server.worstTickMs(), server.players().size(), server.udpOpen() ? "UDP" : "TCP"));
        }
        float w = 0;
        for (String l : lines) w = Math.max(w, ui.small.width(l));
        w += 24;
        float h = 12 + 18 * lines.size(), x = ui.width() - w - 12, y = 12;
        ui.plate(x, y, w, h, null);
        double budget = 1000.0 / Math.max(30, pacer.target() > 0 ? pacer.target() : pacer.refresh());
        float[] first = pacer.averageMs() > budget ? Theme.WARNING : Theme.OK;
        for (int i = 0; i < lines.size(); i++) {
            ui.text(ui.small, lines.get(i), x + 12, y + 6 + 18 * i, i == 0 ? first : Theme.HINT);
        }
    }

    private void takeShot() {
        if (pendingShot == null) return;
        Path saved = Screenshot.capture(window.framebufferWidth(), window.framebufferHeight(), pendingShot);
        if (saved != null) {
            System.out.println("[screenshot] " + saved.toAbsolutePath());
            if (options.shot() == null) toast("Screenshot saved: " + relative(saved), Theme.HINT);
        }
        pendingShot = null;
    }

    /** F11: full screen and back. */
    public void toggleFullscreen() {
        Window.Mode full = Window.Mode.of(settings.fullscreenKind, Window.Mode.BORDERLESS);
        if (full == Window.Mode.WINDOWED) full = Window.Mode.BORDERLESS;
        setDisplayMode(window.fullscreen() ? Window.Mode.WINDOWED : full);
    }

    /** Show the window as {@code mode}, and keep it so for the next start. */
    public void setDisplayMode(Window.Mode mode) {
        int hz = window.setMode(mode);
        pacer.recheck();
        Window.Mode now = window.mode();
        settings.displayMode = now.name().toLowerCase(Locale.ROOT);
        if (now != Window.Mode.WINDOWED) settings.fullscreenKind = settings.displayMode;
        settings.save();
        String key = window.input().label(Action.FULLSCREEN);
        if (now != mode) {
            toast("The display would not switch to " + mode.label.toLowerCase(Locale.ROOT), Theme.WARNING);
        } else {
            toast(now == Window.Mode.WINDOWED ? "Windowed (" + key + ": full screen)"
                    : now.label + (hz > 0 ? ", " + hz + " Hz" : "") + " (" + key + ": back to the window)", Theme.HINT);
        }
    }

    // ------------------------------------------------------------------ what the screens share

    @Override
    public Settings settings() {
        return settings;
    }

    public LobbySettings lobby() {
        return lobby;
    }

    /** How well the looter-shooter's rooms are drawn: as the player picked, or as suits the graphics card. */
    Quality worldQuality() {
        return Quality.of(lobby.worldQuality, Quality.suits(window.gpu().renderer(), window.gpu().software()));
    }

    /** The player's own save: name, look, and the lobbies they have accounts in. */
    public PlayerSave playerSave() {
        return playerSave;
    }

    @Override
    public Window window() {
        return window;
    }

    public Ui ui() {
        return ui;
    }

    /**
     * What is drawn from here on, until the {@link #ui()} ends its picture, looks as in Stay Buried: its own typeface on dark glass, as
     * large as in a window of 1536 x 864, which is how it looks best, whatever the window is; never smaller than it is drawn.
     */
    void shooterLook() {
        ui.zoom((float) Math.max(1, Math.floor(Math.min(window.width() / 1536.0, window.height() / 864.0) * 8) / 8));
        ui.smooth();
        ui.glass();
        ui.letters(shooterLetters());
    }

    /** What the looter-shooter is written in, as large as things are drawn just now: the game's own typeface, which looks the same on every computer. */
    private Ui.Letters shooterLetters() {
        float s = ui.scale();
        if (shooterLetters == null || shooterScale != s) {
            if (shooterLetters != null) shooterLetters.close();
            shooterScale = s;
            shooterLetters = new Ui.Letters(Font.own("Inter-Medium", 12, s), Font.own("Inter-Medium", 14, s), Font.own("Inter-SemiBold", 15, s),
                    Font.own("Inter-Medium", 17, s), Font.own("Inter-SemiBold", 23, s), Font.own("InterDisplay-SemiBold", 44, s));
        }
        return shooterLetters;
    }

    public FramePacer pacer() {
        return pacer;
    }

    public Assets assets() {
        return assets;
    }

    public Stage stage() {
        return stage;
    }

    /** What plays on Stay Buried's cabinet, a moment on: before the {@link #stage()} begins a picture of the room. */
    void playCabinet(double dt) {
        cabinetScreen.play(dt, stage, session, ui.input().label(Action.PLAY));
    }

    /** Stay Buried's title: whoever draws it hears its music, too. */
    ShooterTitle shooterTitle() {
        return shooterTitle;
    }

    ShooterMusic shooterMusic() {
        return shooterMusic;
    }

    public Crowd crowd() {
        return crowd;
    }

    public Server server() {
        return server;
    }

    public Session session() {
        return session;
    }

    /** "the lobby at 192.168.1.20:7777", as the player typed it. */
    public String sessionPlace() {
        return sessionPlace;
    }

    public ArcadeSettings settingsMenu() {
        return settingsMenu;
    }

    /** The controller's shaking. */
    Rumble rumble() {
        return rumble;
    }

    public Options options() {
        return options;
    }

    public boolean hideHud() {
        return hideHud;
    }

    public void setHideHud(boolean on) {
        hideHud = on;
    }

    @Override
    public void toast(String text, float[] color) {
        toasts.add(new Toast(text, color, new double[]{3.6}));
        if (toasts.size() > 4) toasts.remove(0);
    }

    /** The player's look changed (the wardrobe): kept, and shown to the lobby. */
    public void wear(Appearance look) {
        lobby.look = Cosmetics.clean(look);
        lobby.save();
        saveProfile();
        if (session != null && session.joined()) session.wear(lobby.look);
    }

    @Override
    public void close() {
        rumble.close();
        for (Bot b : bots) b.close();
        bots.clear();
        closeSession();
        stopServer();
        lobby.save();
        saveProfile();
        settings.save();
        Music.stop();
        JukeboxPlayer.reset();
        Sounds.dispose();
        cabinetScreen.close();
        shooterTitle.close();
        assets.close();
        renderer.close();
        ui.close();
        if (shooterLetters != null) shooterLetters.close();
        batch.close();
        window.close();
    }

    /** {@code host:port} as the player reads it ({@code [::1]:7777} for an IPv6 address). */
    static String place(String host, int port) {
        return (host.contains(":") ? "[" + host + "]" : host) + ":" + port;
    }
}
