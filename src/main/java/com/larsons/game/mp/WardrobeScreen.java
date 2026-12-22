package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.gfx.Window;
import com.larsons.game.input.Input;
import com.larsons.game.input.Pad;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Owned;
import com.larsons.game.tokens.Unlockables;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.List;
import java.util.Random;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;

/**
 * The wardrobe, at the arcade's mirror: the body (feminine or masculine),
 * the skin, and each thing that can be worn - its style and its colour -
 * with the character turning in front of the mirror as it changes. Drag
 * (or the right stick) to turn them, the wheel (or the triggers) to look
 * closer. Done keeps the look and shows it to everyone in the lobby.
 */
final class WardrobeScreen extends Screen {

    private final Screen back;
    private final Appearance before;
    private Appearance look;
    private Avatar avatar;
    private final PlayerState pose = new PlayerState();
    private final Field name;
    private double spin, zoom, zoomShown;
    /** The zoom from before a section of the face brought the camera to the face (-1: none). */
    private double zoomBefore = -1;
    private int section, sectionWas = -1;
    private boolean dragging;
    private final Random random = new Random();

    /** What the list down the side holds: the body's skin, then each slot, then the nameplate. */
    private static final int SKIN = 0, PLATE = Cosmetics.Slot.values().length + 1;
    /**
     * How close the camera comes: 0 is all of the character, 1 the head and shoulders, {@code FACE} the
     * face alone (where a section of the face - the eyes to the facial hair - takes it).
     */
    private static final double FACE = 2;

    WardrobeScreen(Arcade arcade, Screen back) {
        super(arcade);
        this.back = back;
        this.before = arcade.lobby().look;
        this.look = before;
        this.name = Field.text(arcade.lobby().name, Protocol.MAX_NAME);
    }

    /** Open at {@code section} of the list (the command line's {@code --open=wardrobe:N}). */
    WardrobeScreen at(int section) {
        this.section = Math.floorMod(section, PLATE + 1);
        return this;
    }

    /**
     * Start come close: the head and shoulders in view, or the face for a section of the face (the
     * command line's {@code --open=wardrobe:N:close}).
     */
    WardrobeScreen closeUp() {
        sectionWas = section;
        zoom = zoomShown = face(section) ? FACE : 1;
        zoomBefore = face(section) ? 1 : -1;
        return this;
    }

    /** Whether section {@code s} of the list is one of the face's: the eyes, brows, nose, mouth, ears, chin or facial hair. */
    private static boolean face(int s) {
        if (s <= SKIN || s >= PLATE) return false;
        Cosmetics.Slot slot = Cosmetics.Slot.values()[s - 1];
        return slot.shape() || slot == Cosmetics.Slot.FACIALHAIR;
    }

    /** The camera comes to the face for a section of the face, and goes back to where it was after. */
    private void sectionChanged() {
        if (section == sectionWas) return;
        boolean was = sectionWas >= 0 && face(sectionWas), now = face(section);
        if (now && !was) {
            zoomBefore = zoom;
            zoom = FACE;
        } else if (was && !now && zoomBefore >= 0) {
            zoom = Math.min(zoom, zoomBefore);
            zoomBefore = -1;
        }
        sectionWas = section;
    }

    private boolean inLobby() {
        Session s = arcade.session();
        return s != null && s.joined();
    }

    @Override
    public float toastLift() {
        return 60;
    }

    @Override
    public void update(double dt) {
        Input in = ui.input();
        int tab = in.takeTab();
        if (tab != 0) {
            section = Math.floorMod(section + tab, PLATE + 1);
            Sounds.play(SoundKeys.ui("tab"));
        }
        // turning the character: the right stick, or dragging beside the panel
        double rs = in.padValue(Pad.RS_RIGHT) - in.padValue(Pad.RS_LEFT);
        spin += rs * dt * 2.6;
        sectionChanged();
        double zoomPad = in.padValue(Pad.RT) - in.padValue(Pad.LT);
        zoom = Math.max(0, Math.min(FACE, zoom + zoomPad * dt * 1.5));
        zoomShown += (zoom - zoomShown) * Math.min(1, dt * 8);
    }

    @Override
    public void render(double dt) {
        Window win = arcade.window();
        Stage stage = arcade.stage();
        int fw = win.framebufferWidth(), fh = win.framebufferHeight();
        double aspect = fw / (double) Math.max(1, fh);
        Input in = ui.input();
        float panelW = Math.min(620, ui.width() * 0.5f);

        // in front of the mirror: the character facing into the room, the camera a little way off
        double[] spot = spot(stage.world());
        double ax = spot[0], az = spot[1], face = spot[2];
        // all of the character, hat to shoes (zoomed out), or the head and shoulders (in)
        double z = Math.min(1, zoomShown);
        double halfH = 1.15 - 0.69 * z, height = 0.9 + 0.67 * z, eyeY = 1.15 + 0.4 * z;
        double want = 3.4 - 1.8 * z;
        if (zoomShown > 1) {
            // closer still, the face alone, level with the eyes (the head's height is the body's own)
            double f = (zoomShown - 1) / (FACE - 1);
            double[] head = avatar == null ? null : avatar.bone("Head");
            double faceY = head == null ? 1.62 : head[1] + 0.1;
            halfH += (0.2 - halfH) * f;
            height += (faceY - height) * f;
            eyeY += (faceY - eyeY) * f;
            want += (1.0 - want) * f;
        }
        // (no further back than the room allows: a wider lens instead)
        double free = Stage.cast(stage.world(), ax, eyeY, az, Math.sin(face), 0, Math.cos(face), want + 0.3);
        double dist = Math.max(Math.min(1.2, want), Math.min(want, free - 0.3));
        double tanY = halfH / dist;
        double camX = ax + Math.sin(face) * dist, camZ = az + Math.cos(face) * dist;
        double camYaw = face + Math.PI;
        // the character in the middle of the picture right of the panel
        double centre = (18 + panelW + ui.width()) / Math.max(1, ui.width()) - 1;
        double off = centre * dist * tanY * aspect;
        double rx = -Math.cos(camYaw), rz = Math.sin(camYaw);
        stage.look(camX, eyeY, camZ, ax - rx * off, height, az - rz * off);
        stage.camera.fovY = 2 * Math.atan(tanY);
        arcade.crowd().listener(stage.camera.x, stage.camera.y, stage.camera.z, stage.camera.yaw);
        // (the room this player uses, as the host has their look)
        Avatar me = inLobby() ? arcade.crowd().avatar(arcade.session().myId()) : null;
        stage.theme(me == null ? null : me.look().get(Unlockables.ROOM));
        stage.begin(dt, fw, fh);
        if (inLobby()) arcade.crowd().draw(stage, arcade.session().myId(), -1, null);
        Avatar.Body body = arcade.assets().body(look.body());
        if (body != null) {
            if (avatar == null || avatar.body() != body) avatar = new Avatar(body, look);
            avatar.setLook(look);
            pose.x = ax;
            pose.y = 0;
            pose.z = az;
            pose.onGround = true;
            pose.yaw = (float) (face + spin);
            avatar.update(dt, pose);
            stage.portrait(ax, az, face);
            avatar.draw(stage.renderer(), null, 1);
        }
        stage.end(fw, fh);

        ui.begin();
        if (section == PLATE && avatar != null) {
            // the nameplate over the character's head, as the lobby will see it
            double[] head = avatar.bone("Head");
            float[] at = stage.camera.project(ax, head == null ? 1.95 : head[1] + 0.42, az, ui.width(), ui.height());
            if (at != null && at[2] <= 1) {
                String shown = name.text.isBlank() ? "Player" : name.text.strip();
                float nw = Plates.width(ui.large, shown) + 12, nh = ui.large.lineHeight() + 12;
                Plates.draw(ui, ui.large, shown, Plates.of(look), at[0] - nw / 2, at[1] - nh, nw, nh, 1,
                        Theme.ITEM_SELECTED);
            }
        }
        float x = 18, y = 18, h = ui.height() - 36;
        ui.panel(x, y, panelW, h);
        float cx = x + 22, cw = panelW - 44, cy = y + 16;
        Neon.text(ui, ui.large, "Your look", cx, cy, Theme.TITLE);
        cy += ui.large.lineHeight() + 12;

        // the name, and the body
        Neon.label(ui, "Name", cx, cy, 36);
        name.draw(ui, cx + 90, cy, cw - 90, 36, "Player");
        cy += 44;
        String account = inLobby() ? arcade.session().account() : null;
        if (account != null && !name.text.strip().equals(account)) {
            // (an account keeps its name: this one fills in the name for new accounts)
            ui.text(ui.tiny, Neon.fit(ui, "In this lobby you are " + account + ", your account here.", cw - 90),
                    cx + 90, cy - 6, Theme.HINT);
            cy += 12;
        }
        Neon.label(ui, "Body", cx, cy, 36);
        float bw = (cw - 90 - 8) / 2;
        boolean fem = !Appearance.MASCULINE.equals(look.body());
        if (ui.button("Feminine", cx + 90, cy, bw, 36, fem, true) && !fem) setBody(Appearance.FEMININE);
        if (ui.button("Masculine", cx + 90 + bw + 8, cy, bw, 36, !fem, true) && fem) setBody(Appearance.MASCULINE);
        cy += 48;

        // the list of what can be changed, and the chosen one's styles and colours
        float listW = 150, footH = 64, listH = y + h - footH - cy;
        Cosmetics.Slot[] slots = Cosmetics.Slot.values();
        float ly = cy;
        float rowH = Math.min(34, (listH - 6) / (slots.length + 2));
        if (ui.button("Skin", cx, ly, listW, rowH - 4, section == SKIN, true)) section = SKIN;
        ly += rowH;
        for (int i = 0; i < slots.length; i++) {
            Cosmetics.Slot s = slots[i];
            String worn = Cosmetics.worn(look, s);
            String label = s.label + (worn == null ? "" : "");
            if (ui.button(label, cx, ly, listW, rowH - 4, section == i + 1, true)) section = i + 1;
            if (worn != null) ui.disc(cx + listW - 10, ly + (rowH - 4) / 2, 3, Theme.BRASS_LIGHT);
            ly += rowH;
        }
        if (ui.button("Nameplate", cx, ly, listW, rowH - 4, section == PLATE, true)) section = PLATE;
        if (look.get(Unlockables.PLATE) != null) ui.disc(cx + listW - 10, ly + (rowH - 4) / 2, 3, Theme.BRASS_LIGHT);
        float ox = cx + listW + 16, ow = cw - listW - 16;
        options(ox, cy, ow, listH);

        // the foot
        float by = y + h - 52;
        boolean done = ui.button("Done", cx, by, 140, 40);
        if (ui.button("Undo changes", cx + 150, by, 150, 40)) {
            look = before;
            Sounds.play(SoundKeys.ui("undo"));
        }
        if (ui.button("Surprise me", cx + 310, by, Math.min(150, cw - 310), 40)) {
            // (new clothes: the nameplate, the pet and the room stay as they were)
            Appearance was = look;
            look = Cosmetics.random(look.body(), random);
            for (String keep : new String[]{Unlockables.PLATE, Unlockables.PET, Unlockables.ROOM}) {
                look = look.with(keep, was.get(keep));
            }
            Sounds.play(SoundKeys.ui("wear"));
        }

        // turning and zooming with the mouse, beside the panel
        boolean overView = in.mouseX() > x + panelW + 10;
        if (overView && in.mousePressed(GLFW_MOUSE_BUTTON_LEFT)) dragging = true;
        if (!in.mouseDown(GLFW_MOUSE_BUTTON_LEFT)) dragging = false;
        if (dragging) spin += in.mouseDX() * 0.012;
        if (overView && in.scroll() != 0) {
            zoom = Math.max(0, Math.min(FACE, zoom + in.scroll() * 0.12));
            in.consumeScroll();
        }
        String how = in.usingPad() ? "Right stick: turn  ·  triggers: closer / farther  ·  LB / RB: what to change"
                : "Drag to turn  ·  wheel: closer / farther";
        ui.text(ui.tiny, how, x + panelW + 24, ui.height() - 30, Theme.withAlpha(Theme.HINT, 0.85f));

        if (!Field.anyTyping() && in.pressed(GLFW_KEY_ESCAPE)) {
            in.consumeKey(GLFW_KEY_ESCAPE);
            done = true;
        }
        if (done) finish();
        ui.end();
    }

    /** What the player has unlocked in the lobby they are in (nothing, outside one). */
    private Owned owned() {
        return inLobby() ? arcade.session().owned() : Owned.NOTHING;
    }

    /** The styles and colours of what is chosen in the list. */
    private void options(float x, float y, float w, float h) {
        float cy = y;
        if (section == PLATE) {
            plates(x, cy, w);
            return;
        }
        if (section == SKIN) {
            ui.text(ui.body, "Skin", x, cy, Theme.TITLE);
            cy += 30;
            int now = Cosmetics.color(look, "skin");
            for (int c : swatches(Cosmetics.SKIN, now, x, cy, w)) look = look.with("skin", hex(c));
            return;
        }
        Cosmetics.Slot slot = Cosmetics.Slot.values()[section - 1];
        String worn = Cosmetics.worn(look, slot);
        Owned owned = owned();
        ui.text(ui.body, slot == Cosmetics.Slot.EYES ? "Eye shape" : slot.label, x, cy, Theme.TITLE);
        cy += 30;
        List<Cosmetics.Style> styles = slot.styles(look.body());
        boolean none = !slot.required(look.body());
        int n = styles.size() + (none ? 1 : 0);
        float sw = (w - 8) / 2, sh = 34;
        for (int i = 0; i < n; i++) {
            float bx = x + (i % 2) * (sw + 8), by = cy + (i / 2) * (sh + 6);
            boolean isNone = none && i == 0;
            Cosmetics.Style st = isNone ? null : styles.get(i - (none ? 1 : 0));
            String label = isNone ? (slot.none == null ? "None" : slot.none) : st.label();
            boolean on = isNone ? worn == null : st.key().equals(worn);
            Unlockables.Item locked = isNone ? null : Unlockables.style(slot.key, st.key());
            boolean have = locked == null || owned.has(locked.id());
            if (ui.button(label, bx, by, sw, sh, on, true) && !on) {
                if (have) {
                    look = Cosmetics.clean(look.with(slot.key, isNone ? null : st.key()));
                    Sounds.play(SoundKeys.ui("wear"));
                } else {
                    notYours(locked);
                }
            }
            if (!have) lock(ui, bx + sw - 16, by + 9, Theme.ITEM_DISABLED);
        }
        cy += ((n + 1) / 2) * (sh + 6) + 16;
        if (slot == Cosmetics.Slot.EYES) {
            // the eyes' colour, with their shape
            String key = Cosmetics.eyes(look);
            Cosmetics.EyeColour now = Cosmetics.eyeColour(key);
            ui.text(ui.body, "Eye colour", x, cy, Theme.TITLE);
            ui.text(ui.small, now.label(), x + ui.body.width("Eye colour") + 12, cy + 4, Theme.HINT);
            cy += 30;
            List<Cosmetics.Swatch> list = new java.util.ArrayList<>();
            for (Cosmetics.EyeColour c : Cosmetics.EYE_COLOURS) list.add(new Cosmetics.Swatch(c.rgb(), c.label()));
            for (int c : swatches(list, now.rgb(), x, cy, w)) {
                for (Cosmetics.EyeColour e : Cosmetics.EYE_COLOURS) {
                    if (e.rgb() == c) look = look.with(Cosmetics.EYE_COLOUR, e.key());
                }
            }
            return;
        }
        String tint = slot.tint;
        if (tint == null) {
            Neon.note(ui, "The same colour as your skin (pick it under Skin).", x, cy, w);
            return;
        }
        if (!slot.shape() && worn == null && Cosmetics.worn(look, slot) == null) {
            Neon.note(ui, "Choose a style to pick its colour.", x, cy, w);
            return;
        }
        ui.text(ui.body, Cosmetics.tintLabel(tint), x, cy, Theme.TITLE);
        cy += 30;
        // what was made in a colour of its own is worn in that until another is picked, and again when none is
        int own = Cosmetics.original(look, tint);
        boolean original = own >= 0 && look.get(tint + ".color") == null;
        if (own >= 0) {
            if (ui.button("Original", x, cy, sw, sh, original, true) && !original) {
                look = look.with(tint + ".color", null);
                Sounds.play(SoundKeys.ui("brush"));
            }
            ui.rect(x + 8, cy + 8, sh - 16, sh - 16, rgb(own));
            ui.outline(x + 8, cy + 8, sh - 16, sh - 16, 1, Theme.withAlpha(Theme.SOOT, 0.8f));
            cy += sh + 10;
        }
        int now = original ? -1 : Cosmetics.color(look, tint);
        for (int c : swatches(Cosmetics.swatches(tint), now, x, cy, w)) look = look.withColor(tint, c);
    }

    /** The nameplates: the plain one, and those the player has won or unlocked (the rest shown locked). */
    private void plates(float x, float y, float w) {
        float cy = y;
        ui.text(ui.body, "Nameplate", x, cy, Theme.TITLE);
        cy += 30;
        Owned owned = owned();
        String now = look.get(Unlockables.PLATE);
        String shown = this.name.text.isBlank() ? "Player" : this.name.text.strip();
        java.util.List<Unlockables.Item> plates = Unlockables.of(Unlockables.Kind.PLATE);
        float bh = 40;
        for (int i = -1; i < plates.size(); i++) {
            Unlockables.Item p = i < 0 ? null : plates.get(i);
            boolean on = p == null ? now == null : p.style().equals(now);
            boolean have = p == null || owned.has(p.id());
            boolean hot = ui.hover(x, cy, w, bh);
            ui.rect(x, cy, w, bh, on || hot ? Theme.BUTTON_HOVER : Theme.BUTTON);
            if (on) ui.glow(x, cy, w, bh, Theme.ACCENT, 1);
            else ui.outline(x, cy, w, bh, 1, Theme.withAlpha(Theme.BRASS, hot ? 0.9f : 0.45f));
            float pw = Math.min(w * 0.5f, Plates.width(ui.small, shown));
            Plates.draw(ui, ui.small, Ui.fit(ui.small, shown, pw - 16), p == null ? null : p.style(), x + 8, cy + 8, pw,
                    bh - 16, have ? 1 : 0.45f, Theme.ITEM_SELECTED);
            String label = p == null ? "Plain" : p.name().replace(" nameplate", "").replace("shimmering", "");
            ui.text(ui.small, label.strip(), x + pw + 18, cy + 4, have ? Theme.ITEM : Theme.ITEM_DISABLED);
            String whose = p == null ? "Everyone's" : owned.ids().contains(p.id()) ? (p.prize() ? "Won" : "Yours")
                    : have ? "Open to you under the host's override" : p.priceText();
            ui.text(ui.tiny, whose, x + pw + 18, cy + 22, have ? Theme.HINT : Theme.ITEM_DISABLED);
            if (!have) lock(ui, x + w - 18, cy + 13, Theme.ITEM_DISABLED);
            if (ui.clicked(x, cy, w, bh) && !on) {
                if (have) {
                    look = look.with(Unlockables.PLATE, p == null ? null : p.style());
                    Sounds.play(SoundKeys.ui("wear"));
                } else {
                    notYours(p);
                }
            }
            cy += bh + 6;
        }
        Neon.note(ui, "Your name is shown on it over your head, in the list of who is here and at the cabinets.", x,
                cy + 6, w);
    }

    /** {@code item} is not the player's: where to get it. */
    private void notYours(Unlockables.Item item) {
        String how = item.prize() ? item.priceText().replace("Prize: f", "F") + " to win it."
                : "It is unlocked at the prize counter: " + item.priceText() + ".";
        arcade.toast(item.name() + " is locked. " + how, Theme.BRASS_LIGHT);
        Sounds.play(SoundKeys.ui("back"));
    }

    /** A small padlock, {@code (x, y)} its top-left corner (about 10 by 13). */
    static void lock(Ui ui, float x, float y, float[] c) {
        ui.outline(x + 2, y, 6, 7, 1.5f, c);
        ui.rect(x, y + 5, 10, 8, c);
        ui.rect(x + 4, y + 8, 2, 3, Theme.withAlpha(Theme.SOOT, 0.9f));
    }

    /** A grid of colours, {@code now} marked (-1: none); the one clicked this frame (none: empty). */
    private int[] swatches(List<Cosmetics.Swatch> list, int now, float x, float y, float w) {
        float size = 38, gap = 8;
        int per = Math.max(1, (int) ((w + gap) / (size + gap)));
        int[] picked = new int[0];
        for (int i = 0; i < list.size(); i++) {
            Cosmetics.Swatch s = list.get(i);
            float sx = x + (i % per) * (size + gap), sy = y + (i / per) * (size + gap);
            boolean on = s.rgb() == now;
            boolean hot = ui.hover(sx, sy, size, size);
            ui.rect(sx, sy, size, size, rgb(s.rgb()));
            if (on) ui.glow(sx - 2, sy - 2, size + 4, size + 4, Theme.ACCENT, 1);
            else ui.outline(sx, sy, size, size, 1, hot ? Theme.BRASS_LIGHT : Theme.withAlpha(Theme.SOOT, 0.8f));
            if (hot) ui.text(ui.tiny, s.name(), x, y + ((list.size() - 1) / per + 1) * (size + gap) + 2, Theme.HINT);
            if (ui.clicked(sx, sy, size, size) && !on) {
                picked = new int[]{s.rgb()};
                Sounds.play(SoundKeys.ui("brush"));
            }
        }
        return picked;
    }

    private void setBody(String body) {
        look = Cosmetics.clean(look.with("body", body));
        Sounds.play(SoundKeys.ui("wear"));
    }

    private static String hex(int rgb) {
        return String.format("%06x", rgb & 0xffffff);
    }

    /** 0xRRGGBB as the interface draws it. */
    private static float[] rgb(int c) {
        return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 1};
    }

    /** Where the character stands to be dressed (before the mirror), and the way it faces. */
    private double[] spot(World w) {
        for (World.Usable u : w.usables()) {
            if ("wardrobe".equals(u.kind())) {
                // the mirror is ahead of whoever uses it: stand there, turned round to face the room
                return new double[]{u.x(), u.z(), u.facing() + Math.PI};
            }
        }
        return new double[]{Backdrop.AT_X, Backdrop.AT_Z, 0};
    }

    private void finish() {
        Field.stopTyping();
        String n = Protocol.cleanName(name.text);
        if (!n.isEmpty()) arcade.lobby().name = n;
        if (!look.equals(before)) {
            arcade.wear(look);
            arcade.toast("Looking good!", Theme.OK);
        } else {
            arcade.lobby().save();
        }
        Sounds.play(SoundKeys.ui("close"));
        arcade.show(back);
    }
}
