package com.larsons.game.mp;

import com.larsons.game.audio.SoundCategory;
import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.core.FramePacer;
import com.larsons.game.core.Settings;
import com.larsons.game.g3d.world.Quality;
import com.larsons.game.gfx.Window;
import com.larsons.game.input.Action;
import com.larsons.game.scene.ControlsPanel;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.Locale;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * The arcade's settings, over any screen (F10, the menus' Settings, the
 * pause menu's): Display (the window, the frame rate, vsync, smoothing the
 * edges, the picture's resolution, the field of view, the glow), Gameplay
 * (first or third person, the mouse and the controller, head bob, names,
 * the chat), Sound (each kind's volume), Colour (looks to choose from,
 * brightness, contrast, saturation, gamma, help for colour vision) and
 * Controls (every key and button, rebound). LB / RB or Ctrl+Tab change
 * tabs; Esc or B closes it. The lobby carries on underneath.
 */
public final class ArcadeSettings {

    public enum Tab {
        DISPLAY("Display"), GAMEPLAY("Gameplay"), SOUND("Sound"), COLOUR("Colour"), CONTROLS("Controls");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private final Arcade arcade;
    private final ControlsPanel controls;
    private boolean open;
    private Tab tab = Tab.DISPLAY;
    private float scroll;
    /** Whether the looter-shooter's test rooms are here to open. */
    private final boolean testRooms;

    ArcadeSettings(Arcade arcade) {
        this.arcade = arcade;
        this.testRooms = TestRoomScreen.there(arcade);
        this.controls = new ControlsPanel(arcade, Action::arcade);
    }

    public boolean open() {
        return open;
    }

    public void open(Tab t) {
        if (!open) Sounds.play(SoundKeys.ui("open"));
        open = true;
        Field.stopTyping();
        show(t == null ? tab : t);
    }

    public void close() {
        if (!open) return;
        if (tab == Tab.CONTROLS) controls.leave();
        open = false;
        arcade.settings().save();
        arcade.lobby().save();
        Sounds.play(SoundKeys.ui("back"));
    }

    private void show(Tab t) {
        if (t != tab && tab == Tab.CONTROLS) controls.leave();
        tab = t;
        scroll = 0;
    }

    /** Draw and handle it, over everything (the arcade calls it last). */
    public void draw(Ui ui) {
        if (!open) return;
        var in = ui.input();
        boolean capturing = tab == Tab.CONTROLS && controls.capturing();
        if (!capturing && (in.pressed(GLFW_KEY_ESCAPE) || in.pressed(Action.SETTINGS))) {
            in.consumeKey(GLFW_KEY_ESCAPE);
            close();
            return;
        }
        int step = capturing ? 0 : in.takeTab();
        if (step != 0) {
            Tab[] all = Tab.values();
            show(all[Math.floorMod(tab.ordinal() + step, all.length)]);
            Sounds.play(SoundKeys.ui("tab"));
        }
        float w = Math.min(1040, ui.width() - 40), h = Math.min(680, ui.height() - 40);
        float x = (ui.width() - w) / 2, y = (ui.height() - h) / 2;
        if (tab == Tab.COLOUR) {
            // the picture stays in view beside it, to see the colour on
            w = Math.min(560, ui.width() - 40);
            x = 20;
        } else {
            ui.scrim();
        }
        ui.panel(x, y, w, h);
        Neon.text(ui, ui.large, "Settings", x + 24, y + 16, Theme.TITLE);
        if (ui.button("Close", x + w - 112, y + 14, 92, 34)) {
            close();
            return;
        }
        Tab[] all = Tab.values();
        float tx = x + 24, ty = y + 60, tw = Math.min(150, (w - 48 - (all.length - 1) * 6) / all.length);
        for (Tab t : all) {
            if (ui.button(t.label, tx, ty, tw, 34, t == tab, true) && t != tab) show(t);
            tx += tw + 6;
        }
        String keys = in.usingPad() ? "LB / RB: tabs  ·  B: close"
                : "Ctrl+Tab: next tab  ·  " + in.label(Action.SETTINGS) + " or Esc: close";
        ui.text(ui.tiny, keys, x + w - 24 - ui.tiny.width(keys), ty + 42, Theme.ITEM_DISABLED);
        float cx = x + 24, cy = ty + 62, cw = w - 48, ch = h - (cy - y) - 16;
        switch (tab) {
            case DISPLAY -> scrolled(ui, cx, cy, cw, ch, () -> display(ui, cx, cy - scroll, cw));
            case GAMEPLAY -> scrolled(ui, cx, cy, cw, ch, () -> gameplay(ui, cx, cy - scroll, cw));
            case SOUND -> scrolled(ui, cx, cy, cw, ch, () -> sound(ui, cx, cy - scroll, cw));
            case COLOUR -> scrolled(ui, cx, cy, cw, ch, () -> colour(ui, cx, cy - scroll, cw));
            case CONTROLS -> controls.draw(ui, cx, cy, cw, ch);
        }
    }

    /** A page taller than the panel scrolls (the wheel, the right stick, the triggers). */
    private void scrolled(Ui ui, float x, float y, float w, float h, Runnable page) {
        ui.clip(x - 8, y - 4, w + 16, h + 4);
        ui.measure();
        page.run();
        float content = ui.lowest() + scroll - y;
        ui.unclip();
        float most = Math.max(0, content - h + 12);
        if (ui.hover(x - 8, y - 4, w + 16, h + 4)) scroll -= (float) ui.input().scroll() * 40;
        scroll = Math.max(0, Math.min(most, scroll));
        if (most > 0) {
            float bar = h * h / (h + most), at = y + (h - bar) * scroll / most;
            ui.rect(x + w + 2, at, 4, bar, Theme.withAlpha(Theme.BRASS, 0.7f));
        }
    }

    /** A row of choices; the one picked this frame, or -1. */
    private static int choices(Ui ui, String[] labels, int chosen, float x, float y, float bw) {
        int picked = -1;
        for (int i = 0; i < labels.length; i++) {
            if (ui.button(labels[i], x + i * (bw + 8), y, bw, 34, i == chosen, true)) picked = i;
        }
        return picked;
    }

    /** A slider from {@code lo} to {@code hi} showing {@code value}, its value written beside it; the value now. */
    private static double slider(Ui ui, double value, double lo, double hi, float x, float y, float w, String shown) {
        double v = ui.slider(x, y + 6, w, 22, (value - lo) / (hi - lo));
        ui.text(ui.small, shown, x + w + 14, y + 9, Theme.ITEM);
        return lo + v * (hi - lo);
    }

    private static boolean toggle(Ui ui, boolean on, float x, float y) {
        return ui.button(on ? "On" : "Off", x, y, 110, 34, on, true) ? !on : on;
    }

    // --- Display -----------------------------------------------------------------------

    private void display(Ui ui, float x, float y, float w) {
        Settings s = arcade.settings();
        LobbySettings ls = arcade.lobby();
        Window window = arcade.window();
        FramePacer pacer = arcade.pacer();
        float c = x + 220;
        Neon.label(ui, "Window", x, y, 34);
        Window.Mode[] modes = Window.Mode.values();
        int picked = choices(ui, new String[]{"Windowed", "Borderless full screen", "Exclusive full screen"},
                window.mode().ordinal(), c, y, 210);
        if (picked >= 0) arcade.setDisplayMode(modes[picked]);
        y += 42;
        y += Neon.note(ui, in(ui, Action.FULLSCREEN) + " or Alt+Enter switches between the window and full screen"
                + " anywhere.", x, y, w) + 14;

        Neon.label(ui, "Frame rate", x, y, 34);
        int[] rates = {30, 60, 120, 144, 0};
        int at = -1;
        for (int i = 0; i < rates.length; i++) if (pacer.target() == rates[i]) at = i;
        int r = choices(ui, new String[]{"30", "60", "120", "144", "Uncapped"}, at, c, y, 100);
        if (r >= 0) {
            s.setFps(rates[r]);
            pacer.setTarget(rates[r]);
        }
        y += 42;
        y += Neon.note(ui, String.format(Locale.ROOT, "Now %.0f fps, %.1f ms a frame  ·  %s", pacer.fps(),
                pacer.averageMs(), pacer.describe()), x, y, w) + 14;
        Neon.label(ui, "Vsync", x, y, 34);
        int v = choices(ui, new String[]{"On", "Off"}, pacer.vsync() ? 0 : 1, c, y, 100);
        if (v >= 0) {
            s.setVsync(v == 0);
            pacer.setVsync(v == 0);
        }
        y += 42;
        y += Neon.note(ui, "On: each frame waits for the display (no tearing). Off: the frame rate above holds it.",
                x, y, w) + 14;

        Neon.label(ui, "Smooth edges", x, y, 34);
        int[] ms = {0, 2, 4, 8};
        int ma = -1;
        for (int i = 0; i < ms.length; i++) if (s.msaa == ms[i]) ma = i;
        int mp = choices(ui, new String[]{"Off", "2x", "4x", "8x"}, ma, c, y, 100);
        if (mp >= 0) s.setMsaa(ms[mp]);
        y += 42;
        y += Neon.note(ui, "Multisampling: smoother edges on everything 3D, for a little more work each frame.", x, y,
                w) + 14;

        Neon.label(ui, "Resolution", x, y, 34);
        double[] rs = {1.25, 1.0, 0.75, 0.5};
        int ra = -1;
        for (int i = 0; i < rs.length; i++) if (Math.abs(ls.renderScale - rs[i]) < 1e-3) ra = i;
        int rp = choices(ui, new String[]{"Sharper", "Full", "3/4", "Half"}, ra, c, y, 100);
        if (rp >= 0) ls.renderScale = rs[rp];
        y += 42;
        y += Neon.note(ui, String.format(Locale.ROOT, "The arcade is drawn at %d x %d and fitted to the window; the"
                        + " menus stay sharp. Lower is faster on a slow computer.",
                Math.round(window.framebufferWidth() * ls.renderScale),
                Math.round(window.framebufferHeight() * ls.renderScale)), x, y, w) + 14;

        Neon.label(ui, "Field of view", x, y, 34);
        ls.fov = Math.round(slider(ui, ls.fov, 60, 110, c, y, 320, Math.round(ls.fov) + " degrees"));
        y += 42;
        Neon.label(ui, "Neon glow", x, y, 34);
        ls.bloom = toggle(ui, ls.bloom, c, y);
        if (ls.bloom) {
            ls.bloomStrength = Math.round(slider(ui, ls.bloomStrength, 0, 0.3, c + 130, y, 190,
                    Math.round(ls.bloomStrength / 0.3 * 100) + "%") * 100) / 100.0;
        }
        y += 42;
        y += Neon.note(ui, "The glow round the neon signs, the screens and the lamps.", x, y, w) + 14;

        if (testRooms) {
            Neon.label(ui, "Looter-shooter", x, y, 34);
            Quality[] qs = Quality.values();
            String[] names = new String[qs.length];
            for (int i = 0; i < qs.length; i++) names[i] = qs[i].label;
            int q = choices(ui, names, arcade.worldQuality().ordinal(), c, y, 100);
            if (q >= 0) ls.worldQuality = qs[q].name().toLowerCase(Locale.ROOT);
            y += 42;
            y += Neon.note(ui, "How well the new game's rooms are drawn; it is still being made. High is what they are made"
                    + " for, Low is for graphics built into the processor.", x, y, w) + 14;
            Neon.label(ui, "Its test rooms", x, y, 34);
            int go = choices(ui, new String[]{"The tomb", "The graveyard", "Speed test"}, -1, c, y, 150);
            if (go >= 0) {
                close();
                TestRoomScreen.open(arcade, TestRoomScreen.Place.values()[go % 2], go == 2);
                return;
            }
            y += 42;
            y += Neon.note(ui, "Walk round the first two rooms, or measure how fast this computer draws them. The lobby"
                    + " carries on meanwhile.", x, y, w) + 14;
        }

        var gpu = window.gpu();
        Neon.label(ui, "Graphics", x, y, 34);
        ui.text(ui.small, Neon.fit(ui, gpu.describe(), w - 220), c, y + 9, gpu.software() ? Theme.WARNING : Theme.OK);
        if (gpu.software()) {
            y += 42;
            Neon.note(ui, "Drawn without the graphics card: update the graphics driver"
                    + (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
                    ? ", and set java.exe to High performance in Windows' graphics settings." : "."), x, y, w);
        }
    }

    private static String in(Ui ui, Action a) {
        return ui.input().label(a);
    }

    // --- Gameplay ----------------------------------------------------------------------

    private void gameplay(Ui ui, float x, float y, float w) {
        LobbySettings ls = arcade.lobby();
        float c = x + 240;
        Neon.label(ui, "View", x, y, 34);
        int view = choices(ui, new String[]{"First person", "Third person"}, ls.thirdPerson() ? 1 : 0, c, y, 160);
        if (view >= 0) ls.view = view == 1 ? "third" : "first";
        y += 42;
        y += Neon.note(ui, in(ui, Action.VIEW_TOGGLE) + " switches between them in the lobby.", x, y, w) + 14;
        Neon.label(ui, "Mouse sensitivity", x, y, 34);
        ls.mouseSensitivity = slider(ui, ls.mouseSensitivity, 0, 1, c, y, 320,
                Math.round(ls.mouseSensitivity * 100) + "%");
        y += 42;
        Neon.label(ui, "Controller look speed", x, y, 34);
        ls.padLookSpeed = slider(ui, ls.padLookSpeed, 0, 1, c, y, 320, Math.round(ls.padLookSpeed * 100) + "%");
        y += 42;
        if (arcade.rumble().there()) {
            Neon.label(ui, "Controller rumble", x, y, 34);
            double was = ls.rumble;
            ls.rumble = slider(ui, ls.rumble, 0, 1, c, y, 320, ls.rumble < 0.005 ? "off" : Math.round(ls.rumble * 100) + "%");
            if (ls.rumble != was) {
                arcade.rumble().strength(ls.rumble);
                arcade.rumble().shake(0.6, 0.4, 0.15);
            }
            y += 42;
        }
        Neon.label(ui, "Invert looking up and down", x, y, 34);
        ls.invertY = toggle(ui, ls.invertY, c, y);
        y += 42;
        Neon.label(ui, "Head bob", x, y, 34);
        ls.headBob = toggle(ui, ls.headBob, c, y);
        y += 42;
        y += Neon.note(ui, "The view rocks a little with each step in first person.", x, y, w) + 14;
        Neon.label(ui, "Names over heads", x, y, 34);
        ls.showNames = toggle(ui, ls.showNames, c, y);
        y += 42;
        Neon.label(ui, "Chat stays for", x, y, 34);
        ls.chatSeconds = Math.round(slider(ui, ls.chatSeconds, 3, 60, c, y, 320,
                Math.round(ls.chatSeconds) + " seconds"));
        y += 42;
        Neon.note(ui, "How long a line of the chat stays on screen while the chat is closed.", x, y, w);
    }

    // --- Sound -------------------------------------------------------------------------

    private void sound(Ui ui, float x, float y, float w) {
        Settings s = arcade.settings();
        float c = x + 240;
        Neon.label(ui, "Everything", x, y, 34);
        double m = slider(ui, s.masterVolume, 0, 1, c, y, 360, Math.round(s.masterVolume * 100) + "%");
        if (Math.abs(m - s.masterVolume) > 1e-4) {
            s.masterVolume = m;
            Sounds.setMasterVolume(m);
        }
        y += 50;
        SoundCategory[] kinds = {SoundCategory.MUSIC, SoundCategory.MOVEMENT, SoundCategory.VOICES,
                SoundCategory.WORLD, SoundCategory.INTERFACE};
        String[] names = {"Music", "Footsteps", "Voices (emotes)", "Games in the room", "Menus and the chat"};
        for (int i = 0; i < kinds.length; i++) {
            SoundCategory k = kinds[i];
            double now = s.soundVolumes.getOrDefault(k.key(), 1.0);
            Neon.label(ui, names[i], x, y, 34);
            double nv = slider(ui, now, 0, 1, c, y, 360, Math.round(now * 100) + "%");
            if (Math.abs(nv - now) > 1e-4) {
                s.soundVolumes.put(k.key(), nv);
                Sounds.setCategoryVolume(k, nv);
            }
            y += 42;
        }
        y += 10;
        Neon.note(ui, "Music is the lobby's songs and the jukebox's. Drop MP3s into assets/sounds/jukebox to play"
                + " them on the jukebox, a token a song.", x, y, w);
    }

    // --- Colour ------------------------------------------------------------------------

    private void colour(Ui ui, float x, float y, float w) {
        LobbySettings ls = arcade.lobby();
        Neon.label(ui, "Looks", x, y, 34);
        y += 40;
        float bw = (w - 16) / 3;
        int i = 0;
        for (LobbySettings.ColorPreset p : LobbySettings.PRESETS) {
            float bx = x + (i % 3) * (bw + 8), by = y + (i / 3) * 42;
            if (ui.button(p.name(), bx, by, bw, 34, p.name().equals(ls.colorPreset), true)) ls.use(p);
            i++;
        }
        y += ((LobbySettings.PRESETS.size() + 2) / 3) * 42 + 14;
        float c = x + 150, sw = w - 150 - 70;
        Neon.label(ui, "Brightness", x, y, 34);
        double b = slider(ui, ls.brightness, -0.3, 0.3, c, y, sw, String.format(Locale.ROOT, "%+.2f", ls.brightness));
        y += 42;
        Neon.label(ui, "Contrast", x, y, 34);
        double ct = slider(ui, ls.contrast, 0.6, 1.5, c, y, sw, String.format(Locale.ROOT, "%.2f", ls.contrast));
        y += 42;
        Neon.label(ui, "Saturation", x, y, 34);
        double sa = slider(ui, ls.saturation, 0, 2, c, y, sw, String.format(Locale.ROOT, "%.2f", ls.saturation));
        y += 42;
        Neon.label(ui, "Gamma", x, y, 34);
        double g = slider(ui, ls.gamma, 1.6, 2.8, c, y, sw, String.format(Locale.ROOT, "%.2f", ls.gamma));
        y += 42;
        if (Math.abs(b - ls.brightness) > 1e-6 || Math.abs(ct - ls.contrast) > 1e-6
                || Math.abs(sa - ls.saturation) > 1e-6 || Math.abs(g - ls.gamma) > 1e-6) {
            ls.brightness = Math.round(b * 100) / 100.0;
            ls.contrast = Math.round(ct * 100) / 100.0;
            ls.saturation = Math.round(sa * 100) / 100.0;
            ls.gamma = Math.round(g * 100) / 100.0;
            ls.colorPreset = "Custom";
        }
        y += 8;
        Neon.label(ui, "Colour vision", x, y, 34);
        y += 40;
        String[] filters = {"Normal", "Red-weak", "Green-weak", "Blue-weak"};
        float fw = (w - 24) / 4;
        for (int f = 0; f < filters.length; f++) {
            if (ui.button(filters[f], x + f * (fw + 8), y, fw, 34, ls.colorFilter == f, true)) ls.colorFilter = f;
        }
        y += 42;
        Neon.note(ui, "Shifts the colours that are hard to tell apart with protanopia (red-weak), deuteranopia"
                + " (green-weak) or tritanopia (blue-weak) toward ones that are easier.", x, y, w);
    }
}
