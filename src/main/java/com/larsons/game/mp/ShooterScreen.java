package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Quality;
import com.larsons.game.g3d.world.WorldRenderer;
import com.larsons.game.gfx.Window;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Keys;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.PlainRoom;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Trail;
import com.larsons.game.ui.Theme;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.lwjgl.glfw.GLFW.*;

/**
 * The looter-shooter, as far as there is one: its plain room, seen through the player's own eyes. The lobby shows it as
 * soon as the host has the player in there ({@link Session#inArena}) and comes back when they are out again.
 *
 * <p>It gathers what the player asks for ({@link Keys}), hands it to {@link Play}, which moves them at once and tells the
 * host, puts the camera where their eyes are, has everybody and everything put into the room ({@link ShooterCast}), and
 * writes over it ({@link ShooterHud}).
 */
final class ShooterScreen extends Screen {

    private final Screen back;
    private final ShooterHud hud = new ShooterHud(ui);

    // the room: made on another thread, then put on the card
    private Play play;
    private CompletableFuture<ShooterLook> coming;
    private ShooterLook look;
    private ShooterCast cast;
    private WorldRenderer world;
    private boolean entered;
    private String failed;

    // what the player asks for
    private final Keys want = new Keys();
    private double yaw, pitch;
    /** What was pressed since the last tick: asked for until there was one, however short it was. */
    private int tapped;
    private int gun;
    /** On a controller a click on the stick is a sprint until one stops. */
    private boolean runs;
    private boolean placed;
    private long last;

    // the camera
    private final Camera camera = new Camera();
    private final Body was = new Body();
    private double time, field, bobbing, tilt, dip, dipping, bend, stirred;
    /** What the shots still have to push the look up, and what of it they have to give back; seconds since the last one. */
    private double rises, owed, rested = 1;
    private boolean around;
    private double aroundYaw, aroundPitch, aroundIn;
    private static final double AROUND_PITCH = -0.16;

    private boolean paused, chatOpen;
    private final Field chat = Field.text("", Protocol.MAX_CHAT);
    private final Bvh.Hit hit = new Bvh.Hit();
    private String opened;

    ShooterScreen(Arcade arcade, Screen back) {
        super(arcade);
        this.back = back;
        opened = arcade.options().open() == null ? "" : arcade.options().open();
    }

    // ------------------------------------------------------------------ coming and going

    @Override
    public void leave() {
        free();
        hud.close();
        chatOpen = false;
    }

    private void free() {
        CompletableFuture<ShooterLook> c = coming;
        coming = null;
        // (what is still being made has nothing on the card yet: it can be let go of on any thread)
        if (c != null) {
            c.whenComplete((l, e) -> {
                if (l != null) l.close();
            });
        }
        if (look != null) look.close();
        if (world != null) world.close();
        look = null;
        cast = null;
        world = null;
        entered = false;
        play = null;
        placed = false;
        failed = null;
    }

    /** Make the room that the player is in, on other threads where it can be. */
    private void bring(Session s) {
        Play now = s.play();
        if (now != play) {
            free();
            play = now;
        }
        if (play == null || failed != null) return;
        if (look == null) {
            if (coming == null) {
                PlainRoom room = play.room;
                coming = CompletableFuture.supplyAsync(() -> {
                    try {
                        return new ShooterLook(room);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
            }
            if (!coming.isDone()) return;
            CompletableFuture<ShooterLook> c = coming;
            coming = null;
            try {
                look = c.join();
                look.upload();
                cast = new ShooterCast(arcade, play, look);
            } catch (CompletionException | IllegalStateException e) {
                Throwable t = e.getCause() == null ? e : e.getCause();
                failed = "Could not draw the room: " + t.getMessage();
                System.err.println("[shooter] " + failed);
                return;
            }
        }
        Quality wanted = arcade.worldQuality();
        if (world == null || world.quality != wanted) {
            if (world != null) world.close();
            world = new WorldRenderer(wanted);
            entered = false;
        }
    }

    /** Whether the room is there to be seen, and the host has said where the player is. */
    private boolean here() {
        return world != null && cast != null && play != null && play.started() && placed;
    }

    @Override
    public boolean ready() {
        return here();
    }

    @Override
    public boolean playing() {
        return !paused && !chatOpen;
    }

    @Override
    public boolean mouseLook() {
        return playing() && here();
    }

    @Override
    public float toastLift() {
        return 150;
    }

    /** (The arcade's songs belong to the arcade.) */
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
        bring(s);
        Input in = ui.input();
        if (!Field.anyTyping() && in.pressed(Action.PAUSE)) {
            in.consume(Action.PAUSE);
            paused = !paused;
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
        }
        if (plays && placed) look(dt, in);
        kick(dt);
        asked(in, plays && placed);
        // (true time, not the frame's: that is held back when one takes long, and the host's world does not wait)
        long t = System.nanoTime();
        double gone = last == 0 ? dt : Math.min(0.5, (t - last) / 1e9);
        last = t;
        if (play.update(gone, t / 1e9, want) > 0) tapped = 0;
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
        double[] eye = around ? null : new double[]{camera.x, camera.y, camera.z, yaw, pitch, ahead()};
        cast.scoped = scope() > 0.5 && !around;
        cast.update(dt, eye, new double[]{camera.x, camera.y, camera.z, camera.yaw});
        if (cast.scoped) cast.me.unseen();
        for (Play.Event e; (e = play.event()) != null; ) happened(e);
        look.scene.update(dt);
        hud.update(dt);
    }

    /** {@code --open=pause|chat|around}, for pictures. */
    private void openAsAsked() {
        for (String o : opened.split("\\+")) {
            switch (o) {
                case "pause" -> paused = true;
                case "around" -> aroundIn = 1;
                default -> {}
            }
        }
    }

    // ------------------------------------------------------------------ what the player asks for

    /** How much larger things look now than with the bare eye, and how far the eye is in the scope (0 to 1). */
    private double zoom() {
        Body b = play.drawn();
        Hands.Gun g = Hands.Gun.of(b.gun);
        double a = b.aim();
        if (g != Hands.Gun.SCOPED) return 1 + (g.zoom - 1) * smooth(a);
        return Math.exp(Math.log(1.25) * smooth(a / 0.85) * (1 - scope()) + Math.log(g.zoom) * scope());
    }

    private double scope() {
        Body b = play.drawn();
        return Hands.Gun.of(b.gun) == Hands.Gun.SCOPED && b.climb == 0 ? smooth((b.aim() - 0.84) / 0.14) : 0;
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
        around = in.down(Action.SHOOTER_ORBIT) || opened.contains("around");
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
            if (!play.monster(i, spot) || com.larsons.game.shooter.Monster.state(spot.is) == com.larsons.game.shooter.Monster.DOWN) continue;
            com.larsons.game.shooter.Monster.Kind k = com.larsons.game.shooter.Monster.kind(spot.is);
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

    private void asked(Input in, boolean plays) {
        want.buttons = 0;
        want.side = want.ahead = 0;
        want.yaw = (float) yaw;
        want.pitch = (float) pitch;
        if (!plays) {
            tapped = 0;
            runs = false;
            want.gun = gun;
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
        press(in, Action.SHOOTER_FIRE, Keys.FIRE);
        press(in, Action.SHOOTER_AIM, Keys.AIM);
        press(in, Action.SHOOTER_SHOVE, Keys.SHOVE);
        // (a key is held; the stick, once clicked, need not be)
        if (in.padPressed(Action.SHOOTER_SPRINT)) runs = true;
        if (l < 0.5 || ahead < 0.2 || in.down(Action.SHOOTER_AIM) || !in.usingPad()) runs = false;
        if (runs || in.down(Action.SHOOTER_SPRINT)) want.buttons |= Keys.SPRINT;
        want.buttons |= tapped;
        int all = Hands.Gun.values().length;
        if (in.pressed(Action.SHOOTER_GUN_1)) gun = 0;
        if (in.pressed(Action.SHOOTER_GUN_2)) gun = 1;
        if (in.pressed(Action.SHOOTER_NEXT)) gun = (gun + 1) % all;
        want.gun = gun;
    }

    // ------------------------------------------------------------------ what happens

    /** One's own moves: heard, and felt in the camera. */
    private void moves(Body b) {
        String body = arcade.lobby().look.body();
        double y = b.y + 0.5;
        if (b.dash > 0 && was.dash == 0) {
            cast.hear("dash", b.x, y, b.z, 0.7);
            shake(0.30, 0.45, 0.16);
        }
        if (b.slide > 0 && was.slide == 0) cast.hear("slide", b.x, y, b.z, 0.6);
        if (b.slide > 0) shake(0.14, 0.10, 0.07);
        if (b.climb > 0 && was.climb == 0) {
            cast.hear("climb", b.x, y, b.z, 0.6);
            shake(0.25, 0.10, 0.15);
        }
        if (b.gun != was.gun) cast.hear("change", b.x, y, b.z, 0.6);
        if (!b.ground && was.ground && b.vy > 2 && b.climb == 0) Sounds.play(SoundKeys.player(body, "jump"), 0.35);
        if (b.ground && !was.ground && was.vy < -3 && was.climb == 0) {
            double hard = Math.min(1, -was.vy / 11);
            Sounds.play(SoundKeys.player(body, "land"), 0.2 + 0.5 * hard);
            shake(0.12 + 0.6 * hard, 0.08 + 0.2 * hard, 0.10 + 0.12 * hard);
            dipping -= 0.5 + 1.9 * hard;
        }
        was.set(b);
    }

    /** Shake the controller, if one is what they play with. */
    private void shake(double heavy, double light, double seconds) {
        if (ui.input().usingPad()) arcade.rumble().shake(heavy, light, seconds);
    }

    private void happened(Play.Event e) {
        cast.happened(e, world, time);
        switch (e) {
            case Play.Fired f -> {
                if (f.who() != play.number) return;
                Hands.Gun g = Hands.Gun.of(f.gun());
                rises += Math.toRadians(g.kick) * (1 - 0.25 * play.now().aim());
                yaw += Math.toRadians(g.kick) * 0.35 * (Math.random() - 0.5);
                rested = 0;
                if (g == Hands.Gun.SCOPED) shake(1, 0.6, 0.28);
                else shake(0.10, 0.45, 0.07);
            }
            case Play.Hit h -> {
                hud.hit(h.head(), h.down());
                Sounds.play(SoundKeys.shooter(h.down() ? "down" : h.head() ? "hit_head" : "hit"), h.down() ? 0.5 : 0.45);
            }
            case Play.Hurt h -> {
                hud.hurt(h.x(), h.z());
                Sounds.play(SoundKeys.shooter("hurt"), 0.6);
                stirred = 1;
                shake(0.75, 0.75, 0.28);
            }
            case Play.Shoved o -> {
                if (o.who() == play.number) shake(0.6, 0.35, 0.18);
            }
        }
    }

    /** How far ahead of the eye the nearest wall is, up to a metre and a half. */
    private double ahead() {
        double cp = Math.cos(pitch);
        return play.room.ground.rays.hit((float) camera.x, (float) camera.y, (float) camera.z, (float) (Math.sin(yaw) * cp), (float) Math.sin(pitch), (float) (Math.cos(yaw) * cp), 1.5f, hit)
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
        // the head leans into a slide, a little with a step aside, and over the edge in a climb
        double strafe = b.ground ? (b.vx * -Math.cos(yaw) + b.vz * Math.sin(yaw)) / Motion.SPRINT : 0;
        double lean = b.slide > 0 ? -0.075 : b.climb > 0 ? 0.045 : 0.018 * strafe * calm;
        tilt += (lean - tilt) * Math.min(1, dt * 9);
        double bends = b.climb > 0 ? -0.16 * Math.sin(Math.PI * Math.min(1, b.climb / (double) Math.max(1, b.climbs))) : 0;
        bend += (bends - bend) * Math.min(1, dt * 12);
        stirred = Math.max(0, stirred - dt * 4);
        double wide = ls.fov + (b.sprinting ? 5 : 0) + (b.dash > 0 ? 8 : 0) + (b.slide > 0 ? 4 : 0);
        field += (wide - field) * Math.min(1, dt * 9);
        camera.x = b.x - Math.cos(yaw) * side;
        camera.y = b.eyes() + up + dip;
        camera.z = b.z + Math.sin(yaw) * side;
        camera.yaw = yaw;
        camera.pitch = Math.max(-1.5, Math.min(1.5, pitch + bend + dip * 0.25));
        camera.roll = tilt + 0.03 * stirred * stirred * Math.sin(stirred * 9);
        if (!around) return;
        // from outside: round the player, as far back as there is room
        aroundIn = Math.min(1, aroundIn + dt / 0.22);
        double y = b.y + b.lift + (b.slide > 0 ? 0.8 : b.crouching ? 1.05 : 1.35), a = yaw + aroundYaw, cp = Math.cos(aroundPitch);
        double dx = -Math.sin(a) * cp, dy = -Math.sin(aroundPitch), dz = -Math.cos(a) * cp, far = 1.1 + 2.0 * smooth(aroundIn);
        if (play.room.ground.rays.hit((float) b.x, (float) y, (float) b.z, (float) dx, (float) dy, (float) dz, (float) far + 0.25f, hit)) far = Math.max(0.35, hit.t - 0.25);
        camera.x = b.x + dx * far;
        camera.y = y + dy * far;
        camera.z = b.z + dz * far;
        camera.yaw = a;
        camera.pitch = aroundPitch;
        camera.roll = 0;
    }

    @Override
    public void render(double dt) {
        if (!here()) {
            waiting();
            return;
        }
        Window win = arcade.window();
        LobbySettings ls = arcade.lobby();
        double wide = win.framebufferWidth() / (double) Math.max(1, win.framebufferHeight());
        camera.horizontalFov(around ? ls.fov : field, wide);
        if (!around) camera.fovY = 2 * Math.atan(Math.tan(camera.fovY / 2) / zoom());
        double[] c = arcade.options().camera();
        if (c != null) {
            camera.x = c[0];
            camera.y = c[1];
            camera.z = c[2];
            camera.yaw = Math.toRadians(c[3]);
            camera.pitch = Math.toRadians(c[4]);
        }
        if (!entered) world.enter(look.scene);
        entered = true;
        world.scale = (float) ls.renderScale;
        // (the arcade's own look, as it comes, is a little more colourful than plain: here that is plain)
        world.look = new WorldRenderer.Look((float) ls.brightness, (float) ls.contrast, (float) (ls.saturation / 1.08), (float) ls.gamma,
                ls.bloom ? (float) (ls.bloomStrength / 0.08) : 0, ls.colorFilter);
        world.draw(look.scene, camera, time, win.framebufferWidth(), win.framebufferHeight(), 0);

        Session s = arcade.session();
        if (s == null) return;
        Input in = ui.input();
        ui.begin();
        boolean bare = arcade.hideHud();
        if (!bare) {
            hud.world(play, cast, camera, s, ls.showNames);
            if (!around) hud.middle(play.drawn(), yaw, scope(), Math.tan(camera.fovY / 2));
            int here = 0;
            for (int id : s.arena() == null ? new int[0] : s.arena().in()) if (id > 0) here++;
            hud.corners(play, s, here, monsters());
            hud.guns(play.now(), in);
            hud.ready(play.now(), in);
            if (!chatOpen && !paused) hud.keys(in);
        }
        if (!bare || chatOpen) {
            chatOpen = LobbyScreen.chatBox(ui, s, s.chat(), System.currentTimeMillis(), ls.chatSeconds, chat, chatOpen, 16, ui.height() - 96, Math.min(480, ui.width() * 0.32f));
        }
        if (in.down(Action.PLAYERS) && playing()) LobbyScreen.players(ui, s);
        if (paused) menu(s);
        ui.end();
    }

    private int monsters() {
        int n = 0;
        for (int i = 0; i < Arena.MONSTERS; i++) if (play.monster(i, spot)) n++;
        return n;
    }

    // ------------------------------------------------------------------ what is written over it

    private void waiting() {
        ui.begin();
        float w = ui.width(), h = ui.height(), cx = w / 2;
        ui.rect(0, 0, w, h, Theme.SOOT);
        Neon.centred(ui, ui.title, "The plain room", cx, h * 0.34f, Theme.TITLE);
        if (failed != null) {
            float wide = Math.min(700, w - 80);
            ui.paragraphCentered(ui.body, failed, cx - wide / 2, h * 0.34f + 84, wide, Theme.WARNING);
        } else {
            String line = play == null ? "Laying out the hills" : look == null ? "Raising the walls, hanging the lamps" : "Stepping in";
            Neon.centred(ui, ui.small, line, cx, h * 0.34f + 90, Theme.HINT);
            // (a light that runs to and fro: how long it takes is not known)
            float bw = Math.min(360, w - 80), at = (float) (0.5 - 0.5 * Math.cos(time * 2.4)) * (bw - 60);
            ui.rounded(cx - bw / 2, h * 0.34f + 122, bw, 6, 3, Theme.withAlpha(Theme.BRASS, 0.2f));
            ui.rounded(cx - bw / 2 + at, h * 0.34f + 122, 60, 6, 3, Theme.BRASS);
        }
        if (paused || failed != null) {
            if (ui.button("Back to the arcade", cx - 110, h * 0.34f + 160, 220, 44)) out();
        } else {
            String esc = ui.input().label(Action.PAUSE) + ": back";
            ui.text(ui.tiny, esc, cx - ui.tiny.width(esc) / 2, h * 0.34f + 150, Theme.ITEM_DISABLED);
        }
        ui.end();
    }

    /** Leave the room: the host stands the player by the cabinet again. */
    private void out() {
        Session s = arcade.session();
        if (s != null) s.getUp();
        Sounds.play(SoundKeys.ui("back"));
        paused = false;
    }

    private void menu(Session s) {
        ui.scrim();
        boolean host = arcade.server() != null;
        float w = 400, bh = 46, gap = 10, h = 96 + 4 * (bh + gap) + (host ? 48 : 0), x = (ui.width() - w) / 2, y = (ui.height() - h) / 2;
        ui.panel(x, y, w, h);
        Neon.centred(ui, ui.large, "The plain room", x + w / 2, y + 18, Theme.TITLE);
        String line = "A first piece of the looter-shooter. It goes on around you.";
        ui.text(ui.tiny, line, x + (w - ui.tiny.width(line)) / 2, y + 54, Theme.HINT);
        float bx = x + 30, by = y + 82, bw = w - 60;
        if (ui.button("Carry on", bx, by, bw, bh)) {
            paused = false;
            Sounds.play(SoundKeys.ui("resume"));
        }
        by += bh + gap;
        if (ui.button("Back to the arcade", bx, by, bw, bh)) out();
        by += bh + gap;
        if (ui.button("Settings", bx, by, bw, bh)) arcade.settingsMenu().open(null);
        by += bh + gap;
        if (ui.button("Its keys and buttons", bx, by, bw, bh)) arcade.settingsMenu().open(ArcadeSettings.Tab.CONTROLS);
        by += bh + gap + 2;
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
        out.add(String.format(Locale.ROOT, "The plain room, %s: %,d triangles, %d lamps, %d x %d", world.quality.label, world.triangles(), world.lamps(), world.width(), world.height()));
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
