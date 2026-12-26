package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Kit;
import com.larsons.game.g3d.world.Quality;
import com.larsons.game.g3d.world.Textures;
import com.larsons.game.g3d.world.WorldRenderer;
import com.larsons.game.gfx.Window;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Keys;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Loot;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.Over;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Site;
import com.larsons.game.shooter.Slot;
import com.larsons.game.shooter.Trail;
import com.larsons.game.shooter.Trip;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Theme;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.lwjgl.glfw.GLFW.*;

/**
 * The looter-shooter, seen through the player's own eyes, room after room. The lobby shows it as soon as the host has the
 * player in there ({@link Session#inArena}) and comes back when they are out again.
 *
 * <p>It gathers what the player asks for ({@link Keys}), hands it to the {@link Play} of the room they are in, which moves
 * them at once and tells the host, puts the camera where their eyes are, has everybody and everything put into the room
 * ({@link ShooterCast}), and writes over it ({@link ShooterHud}, {@link ShooterPanels}). How the rooms behind the doors ahead
 * look is worked out while the last one is still being played, so that a door opens at once.
 */
final class ShooterScreen extends Screen {

    /** Works out how rooms look, one after another, in nobody's way. */
    private static final ExecutorService PAINTER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "how rooms look");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private final Screen back;
    private final ShooterIcons icons = new ShooterIcons();
    private final ShooterHud hud = new ShooterHud(ui, icons);
    private final ShooterPanels panels = new ShooterPanels(ui, icons, hud.pockets);
    private final ShooterMusic music;

    /** How a room looks: first it is worked out on another thread, then put on the card. */
    private static final class Look {
        final CompletableFuture<ShooterLook> coming;
        ShooterLook ready;

        Look(CompletableFuture<ShooterLook> coming) {
            this.coming = coming;
        }

        void close() {
            if (ready != null) ready.close();
            // (what is still being worked out has nothing on the card yet: it can be let go of on any thread)
            else coming.thenAccept(ShooterLook::close);
        }
    }

    /** By {@link Site#same}: a finished room looks the same whichever gate one comes in by. */
    private final Map<Site, Look> looks = new HashMap<>();
    /** What the finished ones are made of, and where all of that is; so many of them go on the card in one frame, when it matters and when it does not. */
    private Textures textures;
    private CompletableFuture<Kit> kit;
    private final Path folder;
    private static final int AT_ONCE = 12, ONE_BY_ONE = 1;
    /** What stands about in all of them. */
    private CompletableFuture<ShooterProps> making;
    private ShooterProps props;
    private WorldRenderer world;
    /** What is seen through the doors. */
    private ShooterGlimpses glimpses;

    // the room they are in
    private Play play;
    private ShooterLook look;
    private ShooterCast cast;
    private boolean entered;
    private String failed;
    /** What there is more of in it ({@link Door#more}), or -1. */
    private int more = -1;
    /** What was so when they were last asked after: how far the room is, which wave it is, how each of them is. */
    private int phase = -1, waves;
    private final int[] states = new int[Arena.SEATS];
    private int counted;
    private double lost;

    // what the player asks for
    private final Keys want = new Keys();
    private double yaw, pitch;
    /** What was pressed since the last tick: asked for until there was one, however short it was. */
    private int tapped;
    private int gun;
    /**
     * What is to be asked of the pockets next ({@link Keys#ask}), one after another, and what is being asked now: until there was a
     * tick with it. Between two of them there is one that asks for nothing.
     */
    private final java.util.ArrayDeque<Integer> asks = new java.util.ArrayDeque<>();
    private int asking;
    private boolean quietly = true;
    /** The slot of the bag that is used next; the empty hand a spare gun is on its way to, and for how much longer that is waited for. */
    private int chosen, drawing = -1;
    private double waits;
    /** On a controller a click on the stick is a sprint until one stops. */
    private boolean runs;
    /** How long the controller's one button for reloading and taking has been down, and whether it has been taken for one of them. */
    private double pressed;
    private boolean spent;
    private static final double HOLDS = 0.25;
    private boolean placed;
    private long last;

    // the camera
    private final Camera camera = new Camera();
    private final Body was = new Body();
    private double time, field, bobbing, tilt, dip, dipping, bend, stirred;
    /** How much a blast near by still shakes the picture, 0 to 1. */
    private double quake;
    /** What the shots still have to push the look up, and what of it they have to give back; seconds since the last one. */
    private double rises, owed, rested = 1;
    private boolean around;
    private double aroundYaw, aroundPitch, aroundIn;
    private static final double AROUND_PITCH = -0.16;
    /** Whom one watches while one is out (-1: nobody). */
    private int watched = -1;
    /** How dark it is between two rooms: 1 black. */
    private double dark = 1;

    private boolean paused, chatOpen;
    /** The bag is open, and with a controller, whose button for it need not be held; what they stand before and have opened (null: nothing). */
    private boolean bag, bagged;
    private Stand trading;

    /** What can be opened: the chest, or a shrine on the way; the shop; and the bookmaker's stand. */
    private enum Stand { CHEST, SHOP, BETS }

    /** What they staked the last time, and what the last run's places won (null: there is none, or nobody staked anything): the host says so for a few seconds only. */
    private long staked;
    private Protocol.MatchState paid;

    /** The end of a run they have read. */
    private Over read;
    private final Field chat = Field.text("", Protocol.MAX_CHAT);
    private final Bvh.Hit hit = new Bvh.Hit();
    private String opened;

    ShooterScreen(Arcade arcade, Screen back) {
        super(arcade);
        this.back = back;
        music = arcade.shooterMusic();
        folder = arcade.settings().assets.resolve("shooter");
        opened = arcade.options().open() == null ? "" : arcade.options().open();
    }

    // ------------------------------------------------------------------ coming and going

    @Override
    public void leave() {
        putAway();
        Sounds.room(null);
        hud.close();
        icons.close();
        play = null;
        failed = null;
        placed = chatOpen = bag = false;
        trading = null;
        dark = 1;
    }

    /** Let go of all that is on the card. */
    private void putAway() {
        for (Look l : looks.values()) l.close();
        looks.clear();
        icons.of(null);
        if (props != null) props.close();
        else if (making != null) making.thenAccept(ShooterProps::close);
        if (world != null) world.close();
        if (glimpses != null) glimpses.close();
        if (kit != null) kit.thenAccept(k -> {
            if (k != null) k.close();
        });
        if (textures != null) textures.close();
        kit = null;
        making = null;
        props = null;
        world = null;
        glimpses = null;
        textures = null;
        look = null;
        noCast();
    }

    private void noCast() {
        if (cast != null) cast.ears.leaves();
        cast = null;
    }

    /** They have come into another room. */
    private void another(Play now) {
        more = -1;
        if (play != null) for (Door d : play.doors()) if (d.to().equals(now.place.site())) more = d.more();
        play = now;
        look = null;
        noCast();
        if (glimpses != null) glimpses.moved();
        entered = placed = around = bag = false;
        trading = null;
        asks.clear();
        asking = 0;
        quietly = true;
        drawing = -1;
        phase = -1;
        waves = 0;
        lost = 0;
        watched = -1;
        dark = 1;
        rises = owed = 0;
        java.util.Arrays.fill(states, -1);
        hud.enter(now.place.number() > 0);
    }

    private static <T> CompletableFuture<T> paint(java.util.concurrent.Callable<T> what) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return what.call();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, PAINTER);
    }

    /** Have all that is to be seen now and next, on other threads where it can be. */
    private void bring(Session s) {
        Trip trip = s.trip();
        Play now = trip == null ? null : trip.play();
        if (now == null) return;
        if (now != play) another(now);
        if (failed != null) return;
        Quality wanted = arcade.worldQuality();
        // (finer pictures are wanted than were read: all of it once more)
        if (textures != null && !textures.serves(wanted)) putAway();
        try {
            if (textures == null) textures = new Textures(folder.resolve("surfaces"), wanted);
            if (kit == null) kit = kit();
            if (making == null) making = props();
            Site here = play.place.site().same();
            Set<Site> keep = new HashSet<>(List.of(here, Site.GATEHOUSE));
            see(here);
            for (Door d : play.doors()) {
                keep.add(d.to().same());
                see(d.to().same());
            }
            see(Site.GATEHOUSE);
            // (a finished room is large, and one comes back to it: it stays once it is here)
            looks.entrySet().removeIf(e -> {
                if (keep.contains(e.getKey()) || e.getKey().size().finished()) return false;
                e.getValue().close();
                return true;
            });
            if (props == null && making.isDone()) {
                props = making.join();
                props.upload();
                icons.of(props);
                textures.upload();
            }
            // onto the card with one of them at a time: this one at once, the others when there is no fight that would stumble over it
            Look l = looks.get(here);
            if (l.ready == null && l.coming.isDone()) put(l, AT_ONCE);
            else if (l.ready != null && play.phase() != Arena.FIGHT) for (Look o : looks.values()) if (o.ready == null && o.coming.isDone()) {
                put(o, ONE_BY_ONE);
                break;
            }
            // (in the gatehouse nobody meets a monster: those can still be on their way)
            boolean all = props != null && props.monsters();
            if (look == null && l.ready != null && props != null && (all || here.equals(Site.GATEHOUSE))) {
                look = l.ready;
                cast = new ShooterCast(arcade, play, look, props);
            }
        } catch (CompletionException | IllegalStateException e) {
            Throwable t = e.getCause() == null ? e : e.getCause();
            failed = "Could not draw the room: " + t.getMessage();
            System.err.println("[shooter] " + failed);
            return;
        }
        if (world == null || world.quality != wanted) {
            if (world != null) world.close();
            if (glimpses != null) glimpses.close();
            world = new WorldRenderer(wanted);
            glimpses = new ShooterGlimpses(wanted);
            textures.show(wanted);
            entered = false;
        }
    }

    /** The pieces the rooms are put together from: one set of them for all; null comes of it if this copy of the game has none. */
    private CompletableFuture<Kit> kit() {
        Textures t = textures;
        Path in = folder.resolve("kit");
        return paint(() -> Kit.names(in).isEmpty() ? null : Kit.load(in, t));
    }

    private CompletableFuture<ShooterProps> props() {
        Textures t = textures;
        return paint(() -> new ShooterProps(folder, t));
    }

    /** How {@code site} looks, if that is on the card already. */
    private ShooterLook seen(Site site) {
        Look l = looks.get(site);
        return l == null ? null : l.ready;
    }

    /** {@code site}: one that stands for all that are the same ({@link Site#same}). */
    private void see(Site site) {
        Textures t = textures;
        CompletableFuture<Kit> k0 = kit;
        // (the pieces are read before any room is: all of it on one thread, one after the other)
        looks.computeIfAbsent(site, k -> new Look(paint(() -> ShooterLook.of(Layout.of(k), folder, t, k0.join()))));
    }

    /** ... once all that it is made of is there, {@code most} textures a frame. */
    private void put(Look l, int most) {
        ShooterLook made = l.coming.join();
        if (!textures.upload(most)) return;
        if (kit.join() != null) kit.join().upload();
        made.upload();
        l.ready = made;
        if (world != null) textures.show(world.quality);
    }

    /** Whether the room is there to be seen, and the host has said where the player is. */
    private boolean here() {
        return world != null && cast != null && play != null && play.started() && placed;
    }

    @Override
    public boolean ready() {
        return here();
    }

    /** Whether something covers the picture that is to be read or pressed. */
    private boolean covered() {
        return paused || chatOpen || bag || trading != null || ended() != null;
    }

    /** How the last run ended, as long as it has not been read; null: it has. */
    private Over ended() {
        Session s = arcade.session();
        Trip t = s == null ? null : s.trip();
        Over o = t == null ? null : t.over();
        // (it is let sink in for a moment)
        return o == null || o == read || play != null && play.phase() == Arena.LOST && lost < 2.2 ? null : o;
    }

    @Override
    public boolean playing() {
        return !covered();
    }

    @Override
    public boolean mouseLook() {
        return playing() && here();
    }

    @Override
    public float toastLift() {
        return 150;
    }

    /** (The arcade's songs belong to the arcade: here an orchestra plays, {@link ShooterMusic}.) */
    @Override
    public boolean quiet() {
        return true;
    }

    // ------------------------------------------------------------------ a frame

    @Override
    public void update(double dt) {
        time += dt;
        Session s = arcade.session();
        if (s == null) return;
        if (!s.inArena()) {
            String why = s.takeArenaTrouble();
            if (why != null) arcade.toast(why, Theme.WARNING);
            arcade.show(back);
            return;
        }
        music.goesOn();
        bring(s);
        Input in = ui.input();
        if (!Field.anyTyping() && in.pressed(Action.PAUSE)) {
            in.consume(Action.PAUSE);
            if (trading != null) trading = null;
            else if (bag) bag = false;
            else if (ended() != null) read = ended();
            else paused = !paused;
            Sounds.play(SoundKeys.ui(paused ? "pause" : "resume"));
        }
        if (world == null || cast == null) {
            last = 0;
            return;
        }
        boolean plays = playing() && !Field.anyTyping();
        if (plays) {
            if (in.pressed(Action.CHAT)) {
                in.consume(Action.CHAT);
                chatOpen = true;
                chat.text = "";
                chat.focus(ui);
                plays = false;
            }
            if (in.pressed(Action.HIDE_HUD)) arcade.setHideHud(!arcade.hideHud());
            if (in.pressed(Action.PLAYERS) && placed) {
                bagged = in.usingPad();
                in.consume(Action.PLAYERS);
                bag = true;
                panels.open();
                plays = false;
                Sounds.play(SoundKeys.ui("open"));
            }
        } else if (trading != null && !Field.anyTyping() && in.pressed(Action.SHOOTER_USE)) {
            in.consume(Action.SHOOTER_USE);
            trading = null;
        } else if (bag && (bagged ? in.padPressed(Action.PLAYERS) : !in.down(Action.PLAYERS) && !opened.contains("bag"))) {
            in.consume(Action.PLAYERS);
            bag = false;
        }
        if (plays && placed) look(dt, in);
        kick(dt);
        asked(in, plays && placed, dt);
        // (true time, not the frame's: that is held back when one takes long, and the host's world does not wait)
        long t = System.nanoTime();
        double gone = last == 0 ? dt : Math.min(0.5, (t - last) / 1e9);
        last = t;
        if (play.update(gone, t / 1e9, want) > 0) {
            tapped = 0;
            quietly = asking == 0;
            asking = 0;
        }
        if (!play.started()) return;
        if (!placed) {
            placed = true;
            yaw = play.now().yaw;
            pitch = 0;
            gun = play.now().gun;
            field = arcade.lobby().fov;
            was.set(play.now());
            world.cut();
            openAsAsked();
        }
        moves(play.now());
        camera(dt);
        lens();
        double[] eye = around || watched >= 0 ? null : new double[]{camera.x, camera.y, camera.z, yaw, pitch, ahead(), Math.tan(camera.fovY / 2) / near()};
        cast.offers = s.trip().stash().offers;
        cast.update(dt, eye, new double[]{camera.x, camera.y, camera.z, camera.yaw});
        quake = Math.max(quake, cast.shaken);
        if (cast.shaken > 0.1) shake(cast.shaken, cast.shaken * 0.6, 0.25);
        cast.shaken = 0;
        for (Play.Event e; (e = play.event()) != null; ) happened(e);
        goes(s, dt);
        music.update(dt, play, camera.x, camera.y, camera.z, play.now().down);
        look.scene.update(dt);
        hud.update(dt);
        // dark as a door takes them along, and light again on the other side
        boolean leaves = play.goingTo() >= 0 && play.going() <= 0.5;
        dark = leaves ? Math.min(1, dark + dt / 0.40) : Math.max(0, dark - dt / 0.55);
    }

    /** {@code --open=pause|around|trade|shop|bets|bag}, for pictures. */
    private void openAsAsked() {
        for (String o : opened.split("\\+")) {
            switch (o) {
                case "pause" -> paused = true;
                case "around" -> aroundIn = 1;
                case "trade" -> trading = Stand.CHEST;
                case "shop" -> trading = Stand.SHOP;
                case "bets" -> trading = Stand.BETS;
                case "bag" -> bag = true;
                default -> {}
            }
        }
    }

    // ------------------------------------------------------------------ what the player asks for

    /** How much larger things look now than with the bare eye. */
    private double zoom() {
        Body b = play.drawn();
        return 1 + (b.held().kind.zoom - 1) * smooth(b.aim());
    }

    private static double smooth(double t) {
        double k = Math.max(0, Math.min(1, t));
        return k * k * (3 - 2 * k);
    }

    private void look(double dt, Input in) {
        LobbySettings ls = arcade.lobby();
        boolean mouse = arcade.window().mouseLook();
        double k = ls.mouseRadiansPerPixel(), inv = ls.invertY ? -1 : 1, rate = ls.padRadiansPerSecond() * dt;
        double sx = LobbyScreen.curve(in.value(Action.CAMERA_RIGHT) - in.value(Action.CAMERA_LEFT)), sy = LobbyScreen.curve(in.value(Action.CAMERA_UP) - in.value(Action.CAMERA_DOWN));
        boolean was = around;
        around = watched < 0 && (in.down(Action.SHOOTER_ORBIT) && (was || !stows(in)) || opened.contains("around"));
        if (around != was) {
            if (around) {
                aroundYaw = opened.contains("around") ? 2.4 : 0;
                aroundPitch = AROUND_PITCH;
                aroundIn = 0;
            }
            world.cut();
        }
        if (around) {
            // round the player, not where they look
            aroundYaw = Math.IEEEremainder(aroundYaw - (mouse ? in.mouseDX() * k : 0) - sx * rate, 2 * Math.PI);
            aroundPitch = Math.max(-1.2, Math.min(0.5, aroundPitch + ((mouse ? -in.mouseDY() * k : 0) + sy * rate * 0.7) * inv));
            return;
        }
        // as slowly as things are large: a target stays as easy to follow
        double slow = 1 / zoom(), stick = slow * (in.usingPad() ? held() : 1);
        double left = (mouse ? in.mouseDX() * k * slow : 0) + sx * rate * stick, up = ((mouse ? -in.mouseDY() * k * slow : 0) + sy * rate * 0.7 * stick) * inv;
        yaw = Math.IEEEremainder(yaw - left, 2 * Math.PI);
        double before = pitch;
        pitch = Math.max(-1.45, Math.min(1.45, pitch + up));
        // what the player has pulled down again themselves is not given back a second time
        if (up < 0) owed = Math.max(0, owed + pitch - before);
    }

    private final Trail.Spot spot = new Trail.Spot();

    /** A stick is coarse next to a mouse: it turns at half its speed while the middle of the picture is on a monster. */
    private double held() {
        Body b = play.now();
        double fx = Math.sin(yaw) * Math.cos(pitch), fy = Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch), slow = 1;
        for (int i = 0; i < Arena.MONSTERS; i++) {
            if (!play.monster(i, spot) || Monster.state(spot.is) == Monster.DOWN) continue;
            Monster.Kind k = Monster.kind(spot.is);
            double dx = spot.x - b.x, dy = spot.y + k.tall * 0.55 - b.eyes(), dz = spot.z - b.z, along = dx * fx + dy * fy + dz * fz;
            if (along < 1.5 || along > 60) continue;
            double off = Math.sqrt(Math.max(0, dx * dx + dy * dy + dz * dz - along * along)), wide = k.wide + 0.25 + along * 0.02;
            if (off < wide) slow = Math.min(slow, 0.5 + 0.5 * smooth((off / wide - 0.5) * 2));
        }
        return slow;
    }

    /** A gun kicks the look up, quickly, and lets it sink back when it is quiet. */
    private void kick(double dt) {
        rested += dt;
        double step = rises * (1 - Math.exp(-dt * 34));
        rises -= step;
        owed += step;
        pitch = Math.min(1.45, pitch + step);
        if (rested > 0.09 && owed > 0) {
            double sinks = owed * (1 - Math.exp(-dt * 7.5));
            owed -= sinks;
            pitch -= sinks;
        }
    }

    private void press(Input in, Action a, int button) {
        if (in.pressed(a)) tapped |= button;
        if (in.down(a)) want.buttons |= button;
    }

    private void asked(Input in, boolean plays, double dt) {
        Body b = play.now();
        want.buttons = 0;
        want.side = want.ahead = 0;
        want.on = 0;
        if (asking == 0 && quietly && !asks.isEmpty()) asking = asks.poll();
        want.ask = asking;
        want.yaw = (float) yaw;
        want.pitch = (float) pitch;
        // (a gun that has been sent home is not in anybody's hand; a spare one that has filled an empty hand is what they wanted)
        if (gun >= Hands.GUNS || b.guns[gun] == null) gun = b.gun;
        if (drawing >= 0) {
            waits -= dt;
            if (b.guns[drawing] != null) gun = drawing;
            if (b.guns[drawing] != null || waits < 0) drawing = -1;
        }
        // (what was the last of its kind is not what is used next)
        for (int i = 0; i < Hands.SLOTS && b.bag[chosen] == null; i++) chosen = (chosen + 1) % Hands.SLOTS;
        // (with the bag open one can still walk, as long as it is not the controller that does both)
        boolean walks = plays || bag && placed && !in.usingPad() && !Field.anyTyping();
        if (!walks || out()) {
            tapped = 0;
            runs = false;
            pressed = 0;
            want.gun = gun;
            if (plays && in.pressed(Action.SHOOTER_FIRE)) watch(1);
            return;
        }
        double ahead = in.value(Action.MOVE_FORWARD) - in.value(Action.MOVE_BACK), side = in.value(Action.MOVE_RIGHT) - in.value(Action.MOVE_LEFT), l = Math.hypot(ahead, side);
        if (l > 1) {
            ahead /= l;
            side /= l;
        }
        want.ahead = (float) ahead;
        want.side = (float) side;
        press(in, Action.SHOOTER_JUMP, Keys.JUMP);
        press(in, Action.SHOOTER_CROUCH, Keys.CROUCH);
        if (!plays) {
            if (in.down(Action.SHOOTER_SPRINT)) want.buttons |= Keys.SPRINT;
            want.buttons |= tapped;
            want.gun = gun;
            pressed = 0;
            return;
        }
        press(in, Action.SHOOTER_FIRE, Keys.FIRE);
        press(in, Action.SHOOTER_AIM, Keys.AIM);
        press(in, Action.SHOOTER_SHOVE, Keys.SHOVE);
        // (a key is held; the stick, once clicked, need not be)
        if (in.padPressed(Action.SHOOTER_SPRINT)) runs = true;
        if (l < 0.5 || ahead < 0.2 || in.down(Action.SHOOTER_AIM) || !in.usingPad()) runs = false;
        if (runs || in.down(Action.SHOOTER_SPRINT)) want.buttons |= Keys.SPRINT;
        hands(in, dt);
        want.buttons |= tapped;
        if (in.pressed(Action.SHOOTER_GUN_1)) change(0);
        if (in.pressed(Action.SHOOTER_GUN_2)) change(1);
        if (in.pressed(Action.SHOOTER_GUN_3)) change(2);
        if (in.pressed(Action.SHOOTER_NEXT)) for (int i = 1; i < Hands.GUNS; i++) if (change((gun + i) % Hands.GUNS)) break;
        want.gun = gun;
        if (in.pressed(Action.SHOOTER_ITEM_NEXT)) choose(1);
        if (in.pressed(Action.SHOOTER_ITEM_BACK)) choose(-1);
        if (in.pressed(Action.SHOOTER_ITEM)) use(chosen);
        if (in.pressed(Action.SHOOTER_LOAD)) load();
        if (in.pressed(Action.SHOOTER_FIRE) && b.loaded[b.gun] == 0 && b.pouch() < b.held().kind.ammo && !b.down) sound("empty");
    }

    private boolean change(int to) {
        if (play.now().guns[to] == null) return false;
        gun = to;
        return true;
    }

    /** ... that they do {@code what} with what they carry ({@link Keys#ask}). */
    private void ask(int what) {
        if (asks.size() < 4) asks.add(what);
    }

    /** Another filled slot of the bag is the one that is used next. */
    private void choose(int by) {
        Body b = play.now();
        for (int i = 1; i <= Hands.SLOTS; i++) {
            int k = Math.floorMod(chosen + by * i, Hands.SLOTS);
            if (b.bag[k] == null) continue;
            if (k != chosen) Sounds.play(SoundKeys.ui("hover"));
            chosen = k;
            hud.pockets.tell(b.bag[k]);
            return;
        }
    }

    /** What is in slot {@code i} of the bag is taken, thrown or drawn, if there is any use in it. */
    private void use(int i) {
        Body b = play.now();
        Slot l = b.bag[i];
        Pack.Stat me = play.stat(play.number);
        if (b.down) return;
        String no = l == null ? "" : l.item() == Item.HEALTH && me.there && me.health >= 100 ? "you are at full health" : l.item() == Item.SHIELD && me.there && me.shield >= Item.SHIELDS ? "yours is still full" : null;
        if (no != null) {
            if (l != null) hud.pockets.say(l, no);
            sound("empty");
            return;
        }
        if (l.gun() != null && b.hand() >= 0) {
            drawing = b.hand();
            waits = 1;
        }
        ask(Keys.USE_SLOT + i);
    }

    /** The gun in hand is given the next kind of ammo there is enough of. */
    private void load() {
        Body b = play.now();
        if (b.down) return;
        for (int i = 1; i < Ammo.KINDS; i++) {
            int k = (b.loads().ordinal() + i) % Ammo.KINDS;
            if (b.ammo[k] < b.held().kind.ammo) continue;
            ask(Keys.LOAD + k);
            return;
        }
        hud.pockets.none();
        sound("empty");
    }

    /** Whether the controller's button for looking at oneself puts a gun into the bag instead: while there is one to take. */
    private boolean stows(Input in) {
        return oneButton(in) && play.meant() >= Arena.LOOT;
    }

    /** Whether one and the same button reloads when it is tapped, and takes, opens and helps when it is held. */
    static boolean oneButton(Input in) {
        return in.usingPad() && in.bindings().of(Action.SHOOTER_USE, true).isEmpty();
    }

    /** Reload; take, open or help. */
    private void hands(Input in, double dt) {
        int on = play.meant();
        boolean opens = on == 0 && stand() != null;
        if (on >= Arena.LOOT) {
            press(in, oneButton(in) ? Action.SHOOTER_ORBIT : Action.SHOOTER_STOW, Keys.STOW);
            if (((want.buttons | tapped) & Keys.STOW) != 0) want.on = on;
        }
        if (!oneButton(in)) {
            press(in, Action.SHOOTER_RELOAD, Keys.RELOAD);
            press(in, Action.SHOOTER_USE, Keys.USE);
            want.on = on;
            if (opens && in.pressed(Action.SHOOTER_USE)) open(in);
            return;
        }
        if (!in.down(Action.SHOOTER_RELOAD)) {
            if (pressed > 0 && !spent) tapped |= Keys.RELOAD;
            pressed = 0;
            spent = false;
            return;
        }
        pressed += Math.max(1e-3, dt);
        if (on == 0 && !opens && !spent) {
            // nothing here to take: there is no need to wait and see
            tapped |= Keys.RELOAD;
            spent = true;
        } else if (pressed >= HOLDS && (on != 0 || opens && !spent)) {
            spent = true;
            if (opens) {
                open(in);
            } else {
                want.buttons |= Keys.USE;
                want.on = on;
            }
        }
    }

    /** What they stand before that can be opened: the nearest, for the chest and the shop stand side by side; null: nothing. */
    private Stand stand() {
        boolean gate = play.phase() == Arena.GATE;
        double chest = off(gate ? play.room.chest : play.shrine()), shop = gate ? off(play.room.shop) : 1e9, bets = gate ? off(play.room.bets) : 1e9;
        double least = Math.min(chest, Math.min(shop, bets));
        return least >= Run.CHEST_REACH ? null : least == chest ? Stand.CHEST : least == shop ? Stand.SHOP : Stand.BETS;
    }

    /** How far they are from it, if they can reach it at all. */
    private double off(double[] at) {
        Body b = play.now();
        return at != null && play.stands() && Math.abs(at[1] - b.y) < 2 ? Math.hypot(at[0] - b.x, at[2] - b.z) : 1e9;
    }

    private void open(Input in) {
        in.consume(Action.SHOOTER_USE);
        trading = stand();
        panels.open();
        tapped = 0;
        Sounds.play(SoundKeys.ui("open"));
    }

    // ------------------------------------------------------------------ out until the next room

    private boolean out() {
        Pack.Stat me = play.stat(play.number);
        return me.there && me.state == Arena.OUT;
    }

    /** Watch the next of the others who is still in it, {@code by} places on; the same one if there is no other. */
    private void watch(int by) {
        for (int i = Math.max(0, watched) + by, n = 0; n < Arena.SEATS; i++, n++) {
            int k = Math.floorMod(i, Arena.SEATS);
            if (k == play.number || cast.other(k) == null || !play.stat(k).there || play.stat(k).state > Arena.DOWN) continue;
            if (k != watched) world.cut();
            watched = k;
            return;
        }
        watched = -1;
    }

    // ------------------------------------------------------------------ what happens

    /** One's own moves: heard, and felt in the camera. */
    private void moves(Body b) {
        double y = b.y + 0.5;
        if (b.dash > 0 && was.dash == 0) {
            cast.hear("dash", b.x, y, b.z, 1);
            shake(0.30, 0.45, 0.16);
        }
        if (b.slide > 0 && was.slide == 0) cast.hear("slide", b.x, y, b.z, 1);
        if (b.slide > 0) shake(0.14, 0.10, 0.07);
        if (b.climb > 0 && was.climb == 0) {
            cast.hear("climb", b.x, y, b.z, 1);
            shake(0.25, 0.10, 0.15);
        }
        // (what their gun is heard to do is told by whoever holds it: Fighter)
        if (!b.ground && was.ground && b.vy > 2 && b.climb == 0) {
            cast.step(cast.me, 0.7);
            cast.hear("jump", b.x, y, b.z, 1);
        }
        if (b.ground && !was.ground && was.vy < -3 && was.climb == 0) {
            double hard = Math.min(1, -was.vy / 11);
            cast.step(cast.me, 0.6 + 0.8 * hard);
            cast.hear("land", b.x, b.y + 0.2, b.z, 0.4 + 0.8 * hard);
            shake(0.12 + 0.6 * hard, 0.08 + 0.2 * hard, 0.10 + 0.12 * hard);
            dipping -= 0.5 + 1.9 * hard;
        }
        was.set(b);
    }

    /** Shake the controller, if one is what they play with. */
    private void shake(double heavy, double light, double seconds) {
        if (ui.input().usingPad()) arcade.rumble().shake(heavy, light, seconds);
    }

    /** One of the shooter's sounds that comes from nowhere in the room. */
    private void sound(String name) {
        cast.ears.own(name, 1);
    }

    private void happened(Play.Event e) {
        cast.happened(e, world, time);
        music.happened(e, play.number);
        switch (e) {
            case Play.Fired f -> {
                if (f.who() != play.number) return;
                Gun g = play.now().held();
                rises += Math.toRadians(g.kick) * (1 - 0.25 * play.now().aim());
                yaw += Math.toRadians(g.kick) * 0.35 * (Math.random() - 0.5);
                rested = 0;
                hud.fired();
                switch (f.gun()) {
                    case ROCKET -> shake(1, 1, 0.42);
                    case SHOTGUN, SNIPER -> shake(1, 0.6, 0.24);
                    case LMG, MACHINE_GUN -> shake(0.35, 0.55, 0.09);
                    default -> shake(0.25, 0.5, 0.08);
                }
            }
            case Play.Hit h -> {
                Monster.Kind k = cast.kind(h.monster());
                hud.hit(h, cast.monster(h.monster()), k == null ? 1.7 : k.tall);
                sound(h.down() ? "down" : h.head() ? "hit_head" : "hit");
            }
            case Play.Hurt h -> {
                boolean shielded = play.stat(play.number).shield > 0;
                hud.hurt(h.x(), h.z(), shielded);
                if (!shielded) sound("hurt");
                stirred = 1;
                shake(0.75, 0.75, 0.28);
            }
            case Play.Shoved o -> {
                if (o.who() == play.number) shake(0.6, 0.35, 0.18);
            }
            case Play.Gained g -> {
                hud.pockets.gained(g.kind(), g.ammo(), g.coins());
                sound("coins");
            }
            case Play.Opened o -> {
                if (o.ammo() > 0) hud.pockets.gained(o.kind(), o.ammo(), 0);
                if (o.who() == play.number) {
                    sound("ammo");
                    shake(0.15, 0.25, 0.08);
                } else if (o.ammo() > 0) {
                    sound("coins");
                    hud.note(name(arcade.session(), o.who()) + " found ammo for everyone", ShooterHud.PALE);
                }
            }
            case Play.Launched l -> {}
            case Play.Burst x -> {
                double far = Math.sqrt(Math.pow(x.charge().x - camera.x, 2) + Math.pow(x.charge().y - camera.y, 2) + Math.pow(x.charge().z - camera.z, 2)), near = Math.max(0, 1 - far / 26);
                quake = Math.max(quake, near * near);
                shake(near, near * 0.8, 0.35);
            }
            case Play.Used u -> {
                if (u.who() != play.number) return;
                shake(0.2, 0.45, 0.22);
                hud.uses(ShooterPowers.light(u.item()));
            }
            case Play.Took t -> {
                Slot l = t.slot() < 0 ? null : t.item() != null ? Slot.of(t.item(), 1) : play.now().bag[t.slot()];
                if (t.hand() >= 0) gun = t.hand();
                else if (l != null) hud.pockets.came(t.slot(), l);
                sound(t.item() == null ? "take" : "pick");
                shake(0.2, 0.3, 0.10);
            }
            case Play.Quarter q -> hud.note("+60 health for everyone", ShooterHud.GREEN);
        }
    }

    private String name(Session s, int seat) {
        Session.Person p = s.inPlace(seat);
        return p == null ? "Somebody" : p.name;
    }

    /** How the room goes on, and everyone in it: said and heard as it changes. */
    private void goes(Session s, double dt) {
        int now = play.phase(), number = play.place.number();
        if (now != phase) {
            if (phase >= 0 && now == Arena.CLEAR) {
                hud.note("Room " + number + " is cleared: +" + ShooterHud.count(Math.round(100 * number * (play.place.challenge() ? Arena.CHALLENGE : 1))) + " for everyone", ShooterHud.GREEN);
                if (play.shrine() != null) hud.note("A save point has risen: send home what you want to keep", ShooterHud.BLESSED);
                sound("clear");
            }
            if (phase >= 0 && now == Arena.LOST) sound("over");
            phase = now;
        }
        if (now == Arena.LOST) lost += dt;
        if (play.waves() > waves) {
            waves = play.waves();
            if (waves > 1 && now == Arena.FIGHT) {
                hud.note("More of them are coming", ShooterHud.AMBER);
                sound("wave");
            }
        }
        for (int i = 0; i < states.length; i++) {
            Pack.Stat t = play.stat(i);
            int is = t.there ? t.state : -1, before = states[i];
            states[i] = is;
            if (before < 0 || is < 0 || is == before || now == Arena.LOST) continue;
            boolean me = i == play.number;
            if (is == Arena.DOWN) {
                if (!me) hud.note(name(s, i) + " is down", ShooterHud.RED);
                sound(me ? "fall" : "friend_down");
                if (me) shake(1, 1, 0.5);
            } else if (is == Arena.UP && before == Arena.DOWN) {
                hud.note((me ? "You are" : name(s, i) + " is") + " up again", ShooterHud.GREEN);
                sound("up");
            } else if (is == Arena.OUT && !me) {
                hud.note(name(s, i) + " is out until the next room", ShooterHud.FAINT);
            }
        }
        if (out()) {
            if (watched < 0 || cast.other(watched) == null || play.stat(watched).state > Arena.DOWN) watch(0);
        } else {
            watched = -1;
        }
        int count = play.goingTo() < 0 ? 0 : (int) Math.ceil(play.going());
        if (count != counted && count > 0 && count <= 3) sound(count == 1 ? "go" : "tick");
        counted = count;
        if (trading != null && trading != stand() && !opened.contains("trade") && !opened.contains("shop") && !opened.contains("bets")) trading = null;
        if (trading != Stand.BETS && !chatOpen) Field.stopTyping();
        wagers(s);
    }

    /** What the host says of the wagers: kept, for it says what was won for a few seconds only, and one reads it after that. */
    private void wagers(Session s) {
        Session.Cabinet c = s.cabinet(Server.ARENA_CABINET);
        Protocol.Seat me = c == null ? null : c.seat(s.myId());
        if (me == null) return;
        if (me.staked() > 0) staked = me.staked();
        if (c.state().phase() == Match.Phase.PLAYING.ordinal()) {
            paid = null;
        } else if (c.state().phase() == Match.Phase.RESULTS.ordinal() && c.state().players() > 1) {
            for (Protocol.Seat t : c.state().seats()) if (t.staked() > 0) paid = c.state();
        }
    }

    /** How far ahead of the eye the nearest wall is, up to a metre and a half. */
    private double ahead() {
        double cp = Math.cos(pitch);
        return play.room.ground().rays.hit((float) camera.x, (float) camera.y, (float) camera.z, (float) (Math.sin(yaw) * cp), (float) Math.sin(pitch), (float) (Math.cos(yaw) * cp), 1.5f, hit)
                ? hit.t : 1.5;
    }

    private void camera(double dt) {
        Body b = play.drawn();
        LobbySettings ls = arcade.lobby();
        double speed = b.speed(), calm = 1 - 0.85 * b.aim();
        // up and down with each step, and side to side once in two
        bobbing += ((ls.headBob && b.ground && b.slide == 0 ? Math.min(1.2, speed / Motion.RUN) : 0) - bobbing) * Math.min(1, dt * 8);
        double step = cast.me.phase() * 2 * Math.PI, up = -Math.cos(2 * step) * 0.020 * bobbing * calm, side = Math.sin(step) * 0.014 * bobbing * calm;
        // a hard landing goes into the knees and out again
        dipping += (-dip * 190 - dipping * 21) * Math.min(0.03, dt);
        dip += dipping * Math.min(0.03, dt);
        // the head leans into a slide, a little with a step aside, over the edge in a climb, and to one side when one is down
        double strafe = b.ground ? (b.vx * -Math.cos(yaw) + b.vz * Math.sin(yaw)) / Motion.SPRINT : 0;
        double lean = b.down ? 0.13 : b.slide > 0 ? -0.075 : b.climb > 0 ? 0.045 : 0.018 * strafe * calm;
        tilt += (lean - tilt) * Math.min(1, dt * (b.down ? 4 : 9));
        double bends = b.climb > 0 ? -0.16 * Math.sin(Math.PI * Math.min(1, b.climb / (double) Math.max(1, b.climbs))) : 0;
        bend += (bends - bend) * Math.min(1, dt * 12);
        stirred = Math.max(0, stirred - dt * 4);
        quake = Math.max(0, quake - dt * 2.2);
        double wide = ls.fov + (b.sprinting ? 5 : 0) + (b.dash > 0 ? 8 : 0) + (b.slide > 0 ? 4 : 0);
        field += (wide - field) * Math.min(1, dt * 9);
        camera.x = b.x - Math.cos(yaw) * side;
        camera.y = b.eyes() + up + dip;
        camera.z = b.z + Math.sin(yaw) * side;
        camera.yaw = yaw;
        camera.pitch = Math.max(-1.5, Math.min(1.5, pitch + bend + dip * 0.25));
        camera.roll = tilt + 0.03 * stirred * stirred * Math.sin(stirred * 9) + 0.022 * quake * quake * Math.sin(time * 61);
        camera.pitch += 0.018 * quake * quake * Math.sin(time * 47);
        camera.yaw += 0.012 * quake * quake * Math.sin(time * 53 + 1);
        if (watched >= 0 && cast.other(watched) != null) {
            Fighter f = cast.other(watched);
            outside(f.x, f.y + (f.down ? 0.7 : 1.45), f.z, yaw, Math.min(0.6, pitch) - 0.12, 3.4);
        } else if (around) {
            // from outside: round the player, as far back as there is room
            aroundIn = Math.min(1, aroundIn + dt / 0.22);
            outside(b.x, b.y + b.lift + (b.down ? 0.6 : b.slide > 0 ? 0.8 : b.crouching ? 1.05 : 1.35), b.z, yaw + aroundYaw, aroundPitch, 1.1 + 2.0 * smooth(aroundIn));
        }
    }

    /** How wide the camera looks: as wide as the player likes it, wider as they rush along, and narrower over the sights of a gun. */
    private void lens() {
        boolean own = !around && watched < 0;
        camera.horizontalFov(own ? field : arcade.lobby().fov, wide());
        if (own) camera.fovY = 2 * Math.atan(Math.tan(camera.fovY / 2) / zoom());
    }

    /** How much wider the picture is than high. */
    private double wide() {
        Window win = arcade.window();
        return win.framebufferWidth() / (double) Math.max(1, win.framebufferHeight());
    }

    /** One's own hands and gun are seen through a longer lens than the room, always the same one: the tangent of half its height (58 degrees across a picture 16 to 9). */
    private double near() {
        double across = Math.tan(Math.toRadians(29));
        return Math.max(across * 9 / 16, across / wide());
    }

    /** Look at (x, y, z) from {@code far} metres off, or from as far as there is room. */
    private void outside(double x, double y, double z, double yaw, double pitch, double far) {
        double cp = Math.cos(pitch), dx = -Math.sin(yaw) * cp, dy = -Math.sin(pitch), dz = -Math.cos(yaw) * cp;
        if (play.room.ground().rays.hit((float) x, (float) y, (float) z, (float) dx, (float) dy, (float) dz, (float) far + 0.25f, hit)) far = Math.max(0.35, hit.t - 0.25);
        camera.x = x + dx * far;
        camera.y = y + dy * far;
        camera.z = z + dz * far;
        camera.yaw = yaw;
        camera.pitch = pitch;
        camera.roll = 0;
    }

    @Override
    public void render(double dt) {
        if (!here()) {
            waiting(dt);
            return;
        }
        Window win = arcade.window();
        LobbySettings ls = arcade.lobby();
        boolean own = !around && watched < 0;
        lens();
        double[] c = arcade.options().camera();
        if (c != null) {
            camera.x = c[0];
            camera.y = c[1];
            camera.z = c[2];
            camera.yaw = Math.toRadians(c[3]);
            camera.pitch = Math.toRadians(c[4]);
            camera.roll = 0;
        }
        if (!entered) world.enter(look.scene);
        entered = true;
        // (there is time for the rooms behind the doors when there is no fight that would stumble over it)
        cast.behind = glimpses::of;
        if (play.phase() != Arena.FIGHT) glimpses.update(play, this::seen, camera.x, camera.z, camera.yaw, time, dt);
        world.scale = (float) ls.renderScale;
        // (the arcade's own look, as it comes, is a little more colourful than plain: here that is plain)
        world.look = new WorldRenderer.Look((float) ls.brightness, (float) ls.contrast, (float) (ls.saturation / 1.08), (float) ls.gamma,
                ls.bloom ? (float) (ls.bloomStrength / 0.08) : 0, ls.colorFilter);
        world.draw(look.scene, camera, time, win.framebufferWidth(), win.framebufferHeight(), 0);

        Session s = arcade.session();
        if (s == null) return;
        ui.begin();
        arcade.shooterLook();
        boolean bare = arcade.hideHud();
        if (!bare) over(s, own);
        if (dark > 0) ui.rect(0, 0, ui.width(), ui.height(), new float[]{0, 0, 0, (float) smooth(dark)});
        if (!bare && play.stat(play.number).state == Arena.UP) hud.title(play, more);
        if (!bare || chatOpen) {
            chatOpen = LobbyScreen.chatBox(ui, s, s.chat(), System.currentTimeMillis(), ls.chatSeconds, chat, chatOpen, ShooterPockets.EDGE, ui.height() - 142, Math.min(480, ui.width() * 0.32f));
        }
        Over o = ended();
        if (paused) menu(s);
        else if (trading != null) trade(s);
        else if (bag) bag(s);
        else if (o != null && panels.over(o, play.number, s.trip().stash(), s, paid)) read = o;
        ui.letters(null);
        ui.end();
    }

    /** What is written over the picture while one plays. */
    private void over(Session s, boolean own) {
        Input in = ui.input();
        Pack.Stat me = play.stat(play.number);
        Body b = play.now();
        boolean covered = covered(), gate = play.phase() == Arena.GATE;
        if (own) hud.edge(me.there ? me.health : 100, b.down);
        hud.world(play, cast, camera, s, arcade.lobby().showNames);
        hud.scope(own && cast.me.scoped(), b.held(), yaw, pitch);
        if (own && !covered) hud.middle(play.drawn(), yaw, Math.tan(camera.fovY / 2));
        int out = gate && s.arena() != null && s.arena().playing() > 0 ? s.arena().room() : 0;
        hud.corners(play, s, out);
        if (watched < 0) {
            hud.pockets.health(me, b);
            hud.pockets.slots(b, in, b.down ? -1 : chosen);
            hud.pockets.guns(b, in, gate && !covered);
            if (!b.down) hud.pockets.ready(b, in);
        }
        float y = 18 + hud.leaving(play);
        y += hud.boss(play);
        if (gate && out == 0 && play.goingTo() < 0 && !covered) y += hud.top("Stand before a door to set out. Everyone here goes along.", y);
        else if (out > 0) y += 44;
        if (gate && !covered && s.arena() != null && s.arena().challenge()) y += hud.top("Challenge: ammo does not come back by itself. Look for the boxes: one opened is ammo for everyone.", y);
        hud.notes(Math.max(y, 26));
        if (gate && !covered) hud.keys(in);
        if (!covered) now(s, in, me, b);
    }

    /** What there is to do, or to wait for, just now. */
    private void now(Session s, Input in, Pack.Stat me, Body b) {
        if (play.phase() == Arena.LOST) {
            hud.say("Everyone is down", "The run is over", ShooterHud.RED, -1);
            return;
        }
        if (out()) {
            hud.say("You are out until the next room", watched < 0 ? "" : "You are watching " + name(s, watched) + "  \u00b7  " + in.label(Action.SHOOTER_FIRE) + ": somebody else", ShooterHud.PALE, -1);
            return;
        }
        if (b.down && me.there) {
            int left = (int) Math.ceil(me.left), others = 0;
            for (int i = 0; i < Arena.SEATS; i++) if (i != play.number && play.stat(i).there && play.stat(i).state == Arena.UP) others++;
            String how = me.helped > 0 ? "Somebody is helping you up" : others > 0 ? "A friend can get you up: stay where they find you, or crawl to them" : me.second ? "You get up by yourself, once a run" : "";
            hud.say(me.helped > 0 ? "Hold on" : "You are down: " + left + " s", how, me.helped > 0 ? ShooterHud.GREEN : ShooterHud.RED, me.helped > 0 ? me.helped : -1);
            return;
        }
        int on = play.meant();
        if (on >= Arena.LOOT) {
            Loot l = play.loot(on - Arena.LOOT);
            if (l != null && l.gun() != null) hud.found(play, camera, l, in);
        } else if (on >= Arena.FRIEND) {
            int i = on - Arena.FRIEND;
            hud.prompt(in, "help " + name(s, i) + " up", true, play.stat(i).helped, ShooterHud.WHITE);
        } else {
            Stand stand = stand();
            if (stand != null) hud.prompt(in, switch (stand) {
                case CHEST -> play.phase() == Arena.GATE ? "open your chest" : "send things home";
                case SHOP -> "buy guns and ammo";
                case BETS -> "wager on the run, and see the high scores";
            }, false, -1, ShooterHud.WHITE);
        }
    }

    private void trade(Session s) {
        if (trading == Stand.BETS) {
            if (panels.bets(s, staked)) trading = null;
            return;
        }
        ShooterPanels.Asked a = trading == Stand.SHOP ? panels.shop(play, s.trip().stash()) : panels.trade(play, s.trip().stash(), play.phase() == Arena.GATE);
        if (a == null) return;
        if (a == ShooterPanels.ENOUGH) {
            trading = null;
            return;
        }
        s.askArena(a.what(), a.which());
        sound(a.what() == Run.BUY_GUN || a.what() == Run.BUY_AMMO ? "buys" : "sends");
    }

    private void bag(Session s) {
        ShooterPanels.Asked a = panels.bag(play, s);
        if (a == null) return;
        int slot = a.which() - Keys.USE_SLOT;
        if (slot >= 0 && slot < Hands.SLOTS) use(slot);
        else ask(a.which());
    }

    // ------------------------------------------------------------------ what is written instead of it

    /** The game's title, until the gatehouse is there; from one room to the next it is only dark for a moment. */
    private void waiting(double dt) {
        ui.begin();
        arcade.shooterLook();
        ShooterTitle title = arcade.shooterTitle();
        boolean between = play != null && props != null && failed == null && !paused;
        if (between) title.dark(ui, dt);
        else title.draw(ui, dt);
        float cx = ui.width() / 2f, y = ui.height() * (ShooterTitle.FOOT + 0.07f);
        if (failed != null) {
            float wide = Math.min(760, ui.width() - 80);
            y += ui.paragraphCentered(ui.body, failed, cx - wide / 2, y, wide, ShooterHud.RED) + 18;
        } else if (!between || look == null) {
            title.waits(ui, play == null ? "Building the gatehouse" : look == null ? "Raising the walls, hanging the lamps" : "Stepping in",
                    paused ? "" : ui.input().label(Action.PAUSE) + ": back");
            y += 64;
        }
        if ((paused || failed != null) && ui.button("Back to the arcade", cx - 120, y, 240, 44, true, true)) out(arcade.session());
        ui.letters(null);
        ui.end();
    }

    /** Leave the game: the host stands the player by the cabinet again. */
    private void out(Session s) {
        if (s != null) s.getUp();
        Sounds.play(SoundKeys.ui("back"));
        paused = false;
    }

    private void menu(Session s) {
        ui.scrim();
        boolean host = arcade.server() != null, gate = play.phase() == Arena.GATE;
        Session.Cabinet c = s.cabinet(Server.ARENA_CABINET);
        Protocol.Seat seat = c == null ? null : c.seat(s.myId());
        String wager = gate || seat == null || seat.staked() == 0 ? null : seat.staked() == 1 ? "So is the token you wagered." : "So are the " + Tokens.count(seat.staked(), "token") + " you wagered.";
        float more = wager == null ? 0 : 18, w = 430, bh = 42, gap = 9, h = 122 + more + 4 * (bh + gap) + (host ? 38 : 0), x = (ui.width() - w) / 2, y = (ui.height() - h) / 2;
        ui.panel(x, y, w, h);
        String title = gate ? "The gatehouse" : "Room " + play.place.number(), line = "It goes on around you.";
        String what = gate ? "What you have on you goes back into your chest if you leave now." : "If you leave now, half of your coins come home. The rest is lost.";
        ui.textCentered(ui.large, title, x + w / 2, y + 16, ShooterHud.WHITE);
        ui.textCentered(ui.small, line, x + w / 2, y + 50, ShooterHud.PALE);
        ui.textCentered(ui.tiny, what, x + w / 2, y + 74, gate ? ShooterHud.FAINT : ShooterHud.RED);
        if (wager != null) ui.textCentered(ui.tiny, wager, x + w / 2, y + 74 + more, ShooterHud.RED);
        float bx = x + 26, by = y + 104 + more, bw = w - 52;
        if (ui.button("Carry on", bx, by, bw, bh, true, true)) {
            paused = false;
            Sounds.play(SoundKeys.ui("resume"));
        }
        by += bh + gap;
        if (ui.button("Settings", bx, by, bw, bh)) arcade.settingsMenu().open(null);
        by += bh + gap;
        if (ui.button("Its keys and buttons", bx, by, bw, bh)) arcade.settingsMenu().open(ArcadeSettings.Tab.CONTROLS);
        by += bh + gap;
        if (ui.button("Back to the arcade", bx, by, bw, bh)) out(s);
        by += bh + gap;
        if (host) ShooterPage.bots(arcade, ui, bx, by, bw);
        if (ui.input().pressed(GLFW_KEY_ESCAPE)) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            paused = false;
        }
    }

    @Override
    public List<String> perf() {
        if (!here()) return List.of();
        List<String> out = new ArrayList<>();
        out.add(String.format(Locale.ROOT, "%s, %s: %,d triangles, %d lamps, %d x %d", play.place.number() == 0 ? "The gatehouse" : "Room " + play.place.number() + " (" + play.place.site() + ")",
                world.quality.label, world.triangles(), world.lamps(), world.width(), world.height()));
        StringBuilder s = new StringBuilder();
        double all = 0;
        for (Map.Entry<String, Double> e : world.times()) {
            all += e.getValue();
            s.append(String.format(Locale.ROOT, "  \u00b7  %s %.1f", e.getKey(), e.getValue()));
        }
        out.add(String.format(Locale.ROOT, "Card: %.1f ms", all) + s);
        Body b = play.now();
        out.add(String.format(Locale.ROOT, "You: %.1f m/s at (%.1f, %.1f, %.1f)  \u00b7  the others %.0f ms ago  \u00b7  put right %d times, by %.2f m at most  \u00b7  %.0f kB in %d packets", b.speed(), b.x, b.y, b.z,
                play.behind() * 1000 / Motion.RATE, play.corrections(), play.worst(), play.bytes() / 1000.0, play.packets()));
        if (arcade.server() != null) {
            double[] load = arcade.server().arenaLoad();
            if (load != null) out.add(String.format(Locale.ROOT, "Its world on this host: a tick %.2f ms (worst %.2f), %.0f players", load[0], load[1], load[2]));
        }
        return out;
    }
}
