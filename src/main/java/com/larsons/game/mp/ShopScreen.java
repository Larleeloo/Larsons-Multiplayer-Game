package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.gfx.Window;
import com.larsons.game.input.Input;
import com.larsons.game.input.Pad;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Owned;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.tokens.Unlockables;
import com.larsons.game.tokens.Unlockables.Item;
import com.larsons.game.tokens.Unlockables.Kind;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;

/**
 * The prize counter: every cosmetic there is to unlock with tickets or to
 * win as a prize ({@link Unlockables}), by kind - pets, nameplates,
 * clothing, emotes, voice lines and room layouts - with what each costs,
 * what the player has, and how near each prize they are. The player's
 * character stands at the counter trying the chosen one on: wearing it, its
 * nameplate over their head, playing the emote or saying the line.
 * Unlocking asks the host, who takes the tickets and keeps what was unlocked
 * with the account; what the player has is worn (or used) from here, and
 * from the wardrobe.
 *
 * <p>Under the host's override (1025 on the number pad, in the lobby they
 * host) everything is open to try on and wear, and nothing is bought.
 */
final class ShopScreen extends Screen {

    /** Whether pets can be adopted yet ({@link Unlockables#PETS_READY}). */
    static final boolean PETS_READY = Unlockables.PETS_READY;

    private final Screen back;
    private Kind tab;
    private final Map<Kind, Integer> picked = new EnumMap<>(Kind.class);
    private Avatar avatar;
    private final PlayerState pose = new PlayerState();
    private double spin, zoom, zoomShown, time, emoteAgain;
    private boolean dragging;
    /** What the player asked the host to unlock (null: nothing), when, and the host's word on it they had then. */
    private String asked;
    private double askedAt;
    private int askedSeen;
    /** The item tried on last frame (a new one restarts its emote and says its line). */
    private Item shown;

    ShopScreen(Arcade arcade, Screen back) {
        this(arcade, back, Kind.PET, 0);
    }

    ShopScreen(Arcade arcade, Screen back, Kind tab, int pick) {
        super(arcade);
        this.back = back;
        this.tab = tab;
        picked.put(tab, Math.max(0, Math.min(Unlockables.of(tab).size() - 1, pick)));
    }

    @Override
    public float toastLift() {
        return 60;
    }

    private Item item() {
        List<Item> list = Unlockables.of(tab);
        if (list.isEmpty()) return null;
        return list.get(Math.max(0, Math.min(list.size() - 1, picked.getOrDefault(tab, 0))));
    }

    @Override
    public void update(double dt) {
        time += dt;
        Session s = arcade.session();
        if (s == null || !s.joined()) {
            arcade.show(back);
            return;
        }
        Input in = ui.input();
        int step = in.takeTab();
        if (step != 0) {
            Kind[] kinds = Kind.values();
            tab = kinds[Math.floorMod(tab.ordinal() + step, kinds.length)];
            Sounds.play(SoundKeys.ui("tab"));
        }
        double rs = in.padValue(Pad.RS_RIGHT) - in.padValue(Pad.RS_LEFT);
        spin += rs * dt * 2.6;
        double zoomPad = in.padValue(Pad.RT) - in.padValue(Pad.LT);
        zoom = Math.max(0, Math.min(1, zoom + zoomPad * dt * 1.5));
        zoomShown += (zoom - zoomShown) * Math.min(1, dt * 8);
        // the host's answer to an unlock: what was unlocked is put on at once
        if (asked != null && (s.unlocksCount() != askedSeen || time - askedAt > 4)) {
            Item got = Unlockables.of(asked);
            if (s.unlocksCount() != askedSeen && got != null && really(got, s.owned()) && wearable(got)
                    && !wearing(got)) {
                toggle(got);
            }
            asked = null;
        }
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(double dt) {
        Session s = arcade.session();
        if (s == null || !s.joined()) return;
        Window win = arcade.window();
        Stage stage = arcade.stage();
        int fw = win.framebufferWidth(), fh = win.framebufferHeight();
        double aspect = fw / (double) Math.max(1, fh);
        Input in = ui.input();
        Owned owned = s.owned();
        Item item = item();
        float panelW = Math.min(720, ui.width() * 0.56f);

        // the player at the counter, turned to face the room, trying the chosen thing on
        Appearance base = Unlockables.strip(arcade.lobby().look, owned);
        Appearance look = tryOn(item, base);
        double[] spot = spot(stage.world());
        double ax = spot[0], az = spot[1], face = spot[2];
        double z = zoomShown;
        double halfH = 1.2 - 0.6 * z, height = 0.95 + 0.6 * z, eyeY = 1.2 + 0.35 * z;
        double want = 3.5 - 1.7 * z;
        double free = Stage.cast(stage.world(), ax, eyeY, az, Math.sin(face), 0, Math.cos(face), want + 0.3);
        double dist = Math.max(1.2, Math.min(want, free - 0.3));
        double tanY = halfH / dist;
        double camX = ax + Math.sin(face) * dist, camZ = az + Math.cos(face) * dist;
        double camYaw = face + Math.PI;
        double centre = (18 + panelW + ui.width()) / Math.max(1, ui.width()) - 1;
        double off = centre * dist * tanY * aspect;
        double rx = -Math.cos(camYaw), rz = Math.sin(camYaw);
        stage.look(camX, eyeY, camZ, ax - rx * off, height, az - rz * off);
        stage.camera.fovY = 2 * Math.atan(tanY);
        arcade.crowd().listener(stage.camera.x, stage.camera.y, stage.camera.z, stage.camera.yaw);
        // a room picked in the list is tried here as the rest are: shown round the counter
        stage.theme(look.get(Unlockables.ROOM));
        stage.begin(dt, fw, fh);
        arcade.crowd().draw(stage.renderer(), s.myId(), -1, null);
        Avatar.Body body = arcade.assets().body(look.body());
        if (body != null) {
            if (avatar == null || avatar.body() != body) avatar = new Avatar(body, look);
            avatar.setLook(look);
            pose.x = ax;
            pose.y = 0;
            pose.z = az;
            pose.onGround = true;
            pose.yaw = (float) (face + spin);
            emote(item, look, dt);
            avatar.update(dt, pose);
            avatar.draw(stage.renderer(), null, 1);
        }
        stage.end(fw, fh);
        shown = item;

        ui.begin();
        // the nameplate over the character's head: the chosen one, or what they use
        if (avatar != null) {
            double[] head = avatar.bone("Head");
            double hy = head == null ? 1.95 : head[1] + 0.42;
            float[] at = stage.camera.project(ax, hy, az, ui.width(), ui.height());
            if (at != null && at[2] <= 1) {
                String name = s.account() != null ? s.account() : arcade.lobby().name;
                float nw = Plates.width(ui.large, name) + 12, nh = ui.large.lineHeight() + 12;
                Plates.draw(ui, ui.large, name, Plates.of(look), at[0] - nw / 2, at[1] - nh, nw, nh, 1,
                        Theme.ITEM_SELECTED);
            }
        }
        float x = 18, y = 18, h = ui.height() - 36;
        ui.panel(x, y, panelW, h);
        float cx = x + 22, cw = panelW - 44, cy = y + 16;
        Neon.text(ui, ui.large, "Prize counter", cx, cy, Theme.TITLE);
        Protocol.Wallet wallet = s.wallet();
        long tickets = wallet == null ? 0 : wallet.tickets();
        String have = Tokens.count(tickets, "ticket");
        ui.text(ui.body, have, cx + cw - ui.body.width(have), cy + 10, Theme.ITEM_SELECTED);
        cy += ui.large.lineHeight() + 10;
        Protocol.Unlocks u = s.unlocks();
        if (u != null && u.override()) {
            String line = "Host override (1025): everything is open to try on and wear, and nothing is bought."
                    + " 1025 again turns it off.";
            float bh = ui.paragraphHeight(ui.small, line, cw - 20) + 12;
            ui.plate(cx, cy, cw, bh, Theme.ACCENT);
            ui.paragraph(ui.small, line, cx + 10, cy + 6, cw - 20, Theme.ACCENT);
            cy += bh + 10;
        }

        // the kinds of thing, as tabs
        Kind[] kinds = Kind.values();
        float gap = 6, tw = (cw - gap * (kinds.length - 1)) / kinds.length;
        for (int i = 0; i < kinds.length; i++) {
            if (ui.button(kinds[i].label, cx + i * (tw + gap), cy, tw, 34, kinds[i] == tab, true) && kinds[i] != tab) {
                tab = kinds[i];
                Sounds.play(SoundKeys.ui("tab"));
            }
        }
        cy += 46;

        // what there is of that kind, and the one chosen
        float footH = 64, listW = Math.min(330, cw * 0.47f), listH = y + h - footH - cy;
        List<Item> list = Unlockables.of(tab);
        float rowH = Math.min(54, (listH - 4) / Math.max(1, list.size()));
        int pick = picked.getOrDefault(tab, 0);
        for (int i = 0; i < list.size(); i++) {
            if (row(list.get(i), cx, cy + i * rowH, listW, rowH - 6, i == pick, owned, u) && i != pick) {
                picked.put(tab, i);
                Sounds.play(SoundKeys.ui("hover"));
            }
        }
        if (item != null) details(item, cx + listW + 18, cy, cw - listW - 18, listH, owned, u, tickets);

        // the foot
        float by = y + h - 52;
        boolean done = ui.button("Done", cx, by, 140, 40);
        String note = "Tickets come from the cabinets' games. Unlocked things are kept with your account here.";
        ui.paragraph(ui.tiny, note, cx + 156, by + 4, cw - 156, Theme.HINT);

        boolean overView = in.mouseX() > x + panelW + 10;
        if (overView && in.mousePressed(GLFW_MOUSE_BUTTON_LEFT)) dragging = true;
        if (!in.mouseDown(GLFW_MOUSE_BUTTON_LEFT)) dragging = false;
        if (dragging) spin += in.mouseDX() * 0.012;
        if (overView && in.scroll() != 0) {
            zoom = Math.max(0, Math.min(1, zoom + in.scroll() * 0.12));
            in.consumeScroll();
        }
        String how = in.usingPad() ? "LB / RB: another kind  ·  right stick: turn  ·  triggers: closer / farther"
                : "Drag to turn  ·  wheel: closer / farther";
        ui.text(ui.tiny, how, x + panelW + 24, ui.height() - 30, Theme.withAlpha(Theme.HINT, 0.85f));

        if (!Field.anyTyping() && in.pressed(GLFW_KEY_ESCAPE)) {
            in.consumeKey(GLFW_KEY_ESCAPE);
            done = true;
        }
        if (done) {
            Sounds.play(SoundKeys.ui("close"));
            arcade.show(back);
        }
        ui.end();
    }

    /** One line of the list: the thing's name, what it costs or how far along it is, and whether it is the player's. */
    private boolean row(Item item, float x, float y, float w, float h, boolean on, Owned owned, Protocol.Unlocks u) {
        boolean hot = ui.hover(x, y, w, h);
        ui.rect(x, y, w, h, on ? Theme.BUTTON_HOVER : hot ? Theme.withAlpha(Theme.BUTTON_HOVER, 0.75f) : Theme.BUTTON);
        if (on) ui.glow(x, y, w, h, Theme.ACCENT, 1);
        else ui.outline(x, y, w, h, 1, Theme.withAlpha(Theme.BRASS, hot ? 0.9f : 0.4f));
        float tx = x + 12;
        if (item.kind() == Kind.PLATE) {
            Plates.draw(ui, ui.tiny, "Aa", item.style(), x + 10, y + (h - 22) / 2, 38, 22, 1, Theme.TITLE);
            tx = x + 58;
        }
        String tag = tag(item, owned, u);
        float[] tagColour = tag.equals("Yours") || tag.equals("Won") ? Theme.OK
                : tag.equals("Shown") ? Theme.ACCENT : Theme.ITEM_DISABLED;
        float tagW = ui.tiny.width(tag);
        ui.text(ui.tiny, tag, x + w - 10 - tagW, y + 7, tagColour);
        boolean big = h >= 40;
        com.larsons.game.gfx.Font f = big && ui.body.width(item.name()) <= x + w - 16 - tagW - tx ? ui.body : ui.small;
        ui.text(f, Ui.fit(f, item.name(), x + w - 16 - tagW - tx), tx, y + (big ? (f == ui.body ? 5 : 8) : 3),
                on ? Theme.ITEM_SELECTED : Theme.ITEM);
        if (big) ui.text(ui.tiny, Ui.fit(ui.tiny, status(item, owned, u), x + w - 10 - tx), tx, y + h - 19, Theme.HINT);
        return ui.clicked(x, y, w, h);
    }

    /** The word at a line's right: the player's own, won, shown by the override, or nothing yet. */
    private static String tag(Item item, Owned owned, Protocol.Unlocks u) {
        if (really(item, owned)) return item.prize() ? "Won" : "Yours";
        if (owned.override()) return "Shown";
        return "";
    }

    /** What a line says under the name: its price, the breeds the player has of it, how near the prize is. */
    private static String status(Item item, Owned owned, Protocol.Unlocks u) {
        if (item.prize()) {
            int n = done(item, u);
            return really(item, owned) ? "Won: " + Tokens.place(item.prizePlace()) + " " + item.prizeTimes() + " times"
                    : String.format(Locale.ROOT, "%,d / %,d %s places", Math.min(n, item.prizeTimes()), item.prizeTimes(),
                    Tokens.place(item.prizePlace()));
        }
        if (item.pet()) {
            int n = realVariants(item, owned);
            if (n > 0) return n + " of " + item.variants().size() + " " + noun(item) + "  ·  " + item.priceText();
        }
        return item.priceText();
    }

    /** The chosen thing: what it is, what it costs, and unlocking, wearing or playing it. */
    private void details(Item item, float x, float y, float w, float h, Owned owned, Protocol.Unlocks u, long tickets) {
        float cy = y;
        com.larsons.game.gfx.Font title = ui.large.width(item.name()) <= w ? ui.large : ui.body;
        Neon.text(ui, title, item.name(), x, cy, Theme.TITLE);
        cy += title.lineHeight() + 4;
        ui.text(ui.tiny, item.kind().label.toUpperCase(Locale.ROOT), x, cy, Theme.ACCENT);
        cy += 22;
        cy += ui.paragraph(ui.small, item.blurb(), x, cy, w, Theme.HINT) + 12;
        boolean really = really(item, owned);
        boolean open = owned.has(item.id());
        boolean waiting = asked != null;
        float bh = 42;

        if (item.prize()) {
            int n = Math.min(done(item, u), item.prizeTimes());
            String what = "Finish " + Tokens.place(item.prizePlace()) + " in " + String.format(Locale.ROOT, "%,d",
                    item.prizeTimes()) + " games with a wager";
            cy += ui.paragraph(ui.small, what, x, cy, w, Theme.ITEM) + 8;
            ui.bar(x, cy, w, 20, really ? 1 : n / (double) item.prizeTimes(), really ? Theme.OK : Theme.BRASS_LIGHT);
            String count = really ? "Won!" : String.format(Locale.ROOT, "%,d / %,d", n, item.prizeTimes());
            ui.text(ui.small, count, x + (w - ui.small.width(count)) / 2, cy + 1, Theme.TITLE);
            cy += 32;
        } else if (item.pet() && !PETS_READY) {
            ui.text(ui.body, item.priceText(), x, cy, Theme.ITEM_SELECTED);
            cy += 32;
            ui.button("Adopt", x, cy, w, bh, false, false);
            cy += bh + 8;
            cy += Neon.note(ui, "Pets arrive in the next update: then they can be adopted here.", x, cy, w) + 8;
        } else if (!really) {
            long price = item.price();
            ui.text(ui.body, item.priceText(), x, cy, Theme.ITEM_SELECTED);
            cy += 32;
            boolean afford = price <= 0 || tickets >= price;
            String verb = item.pet() ? "Adopt" : "Unlock";
            String label = waiting ? "Asking the host..." : price < 0 ? verb + " (+" + Tokens.count(-price, "ticket") + ")"
                    : verb + " for " + Tokens.count(price, "ticket");
            if (ui.button(label, x, cy, w, bh, false, afford && !waiting)) ask(item);
            cy += bh + 6;
            if (!afford) {
                ui.text(ui.small, "You need " + String.format(Locale.ROOT, "%,d", price - tickets) + " more tickets.",
                        x, cy, Theme.WARNING);
                cy += 24;
            }
        } else if (item.pet()) {
            // (another breed or colour, while there is one the player has not got)
            int n = realVariants(item, owned);
            cy += ui.paragraph(ui.small, "Yours: " + n + " of " + item.variants().size() + " " + noun(item) + ".",
                    x, cy, w, Theme.OK) + 6;
            boolean more = owned.canAdopt(item);
            boolean afford = tickets >= item.price();
            if (more && ui.button(waiting ? "Asking the host..." : "Adopt another for "
                    + Tokens.count(item.price(), "ticket"), x, cy, w, bh, false, afford && !waiting)) {
                ask(item);
            }
            if (more) cy += bh + 6;
        } else {
            ui.text(ui.body, "Yours", x, cy, Theme.OK);
            cy += 32;
        }

        // wearing it, using it, playing it
        if (wearable(item) && (open || really)) {
            boolean on = wearing(item);
            if (ui.button(wearLabel(item, on), x, cy, w, bh, false, true)) toggle(item);
            cy += bh + 6;
        }
        Emote e = emoteFor(item);
        if (e != null) {
            if (ui.button(e.voice != null ? "Hear it again" : "Play it again", x, cy, w, bh, false, true)) {
                emoteAgain = 0;
                shown = null;
            }
            cy += bh + 6;
            String where = open ? "On your emote wheel: hold " + ui.input().label(com.larsons.game.input.Action.EMOTE_WHEEL)
                    + "." : "Unlocked, it goes on your emote wheel.";
            cy += Neon.note(ui, where, x, cy, w) + 6;
        }
        if (owned.override() && !really && !item.prize() && open) {
            Neon.note(ui, "Shown by the host's override: it goes when the override does.", x, cy, w);
        }
    }

    private static String noun(Item pet) {
        return pet.variants().size() == 1 ? "" : pet.id().equals("pet_puppy") || pet.id().equals("pet_kitten")
                ? "breeds" : pet.id().equals("pet_alien") ? "patterns" : "colours";
    }

    private static String wearLabel(Item item, boolean on) {
        return switch (item.kind()) {
            case CLOTHES -> on ? "Take it off" : "Wear it";
            case PLATE -> on ? "Back to the plain nameplate" : "Use this nameplate";
            case ROOM -> on ? "Back to the arcade's own room" : "Use this room";
            case PET -> on ? "Leave it at home" : "Take it with you";
            default -> "";
        };
    }

    // ------------------------------------------------------------------ trying on, wearing

    /** {@code base} with {@code item} tried on (what does not show on the character: as it is). */
    private static Appearance tryOn(Item item, Appearance base) {
        if (item == null) return base;
        return switch (item.kind()) {
            case CLOTHES -> Cosmetics.clean(base.with(item.slot(), item.style()));
            case PLATE -> base.with(Unlockables.PLATE, item.style());
            case ROOM -> base.with(Unlockables.ROOM, item.style());
            default -> base;
        };
    }

    /** Whether {@code item} is something worn or used (rather than played). */
    private static boolean wearable(Item item) {
        return switch (item.kind()) {
            case CLOTHES, PLATE, ROOM -> true;
            case PET -> PETS_READY;
            default -> false;
        };
    }

    /** Whether the player wears (or uses) {@code item} now. */
    private boolean wearing(Item item) {
        Appearance look = arcade.lobby().look;
        return switch (item.kind()) {
            case CLOTHES -> item.style().equals(look.get(item.slot()));
            case PLATE -> item.style().equals(look.get(Unlockables.PLATE));
            case ROOM -> item.style().equals(look.get(Unlockables.ROOM));
            case PET -> {
                Unlockables.PetPick p = Unlockables.pet(look.get(Unlockables.PET));
                yield p != null && p.kind() == item;
            }
            default -> false;
        };
    }

    /** Put {@code item} on, or take it off. */
    private void toggle(Item item) {
        Appearance look = arcade.lobby().look;
        boolean on = wearing(item);
        Appearance next = switch (item.kind()) {
            case CLOTHES -> look.with(item.slot(), on ? null : item.style());
            case PLATE -> look.with(Unlockables.PLATE, on ? null : item.style());
            case ROOM -> look.with(Unlockables.ROOM, on ? null : item.style());
            case PET -> {
                List<Integer> mine = arcade.session().owned().variants(item);
                yield look.with(Unlockables.PET, on || mine.isEmpty() ? null
                        : new Unlockables.PetPick(item, mine.get(mine.size() - 1)).value());
            }
            default -> look;
        };
        arcade.wear(Cosmetics.clean(next));
        Sounds.play(SoundKeys.ui("wear"));
    }

    /** Ask the host to unlock {@code item}. */
    private void ask(Item item) {
        Session s = arcade.session();
        if (s == null) return;
        asked = item.id();
        askedAt = time;
        askedSeen = s.unlocksCount();
        s.unlock(item.id());
        Sounds.play(SoundKeys.ui("select"));
    }

    /** The emote (or voice line) {@code item} unlocks, or null. */
    static Emote emoteFor(Item item) {
        if (item == null) return null;
        for (Emote e : Emote.values()) if (item.id().equals(e.unlock)) return e;
        return null;
    }

    /** The character playing the chosen emote over and over (its line said when it is chosen). */
    private void emote(Item item, Appearance look, double dt) {
        Emote e = emoteFor(item);
        if (e == null) {
            pose.emote = 0;
            pose.emoteLeft = 0;
            return;
        }
        emoteAgain -= dt;
        boolean fresh = item != shown;
        if (pose.emote != e.id || emoteAgain <= 0 || fresh) {
            pose.emote = e.id;
            pose.emoteSeq = (pose.emoteSeq + 1) & 0xFF;
            pose.emoteLeft = e.seconds;
            emoteAgain = e.seconds + 1.4;
            if (e.voice != null && (fresh || shown == null)) Sounds.play(SoundKeys.player(look.body(), e.voice), 0.9);
        }
        pose.emoteLeft = Math.max(0, pose.emoteLeft - dt);
    }

    // ------------------------------------------------------------------ what the player has

    /** Whether the player's account has {@code item} (the override aside): a pet, any of its breeds. */
    static boolean really(Item item, Owned owned) {
        if (item.pet()) return realVariants(item, owned) > 0;
        return owned.ids().contains(item.id());
    }

    /** How many of {@code pet}'s breeds or colours the account has. */
    static int realVariants(Item pet, Owned owned) {
        int n = 0;
        for (int v = 0; v < pet.variants().size(); v++) if (owned.ids().contains(pet.id() + ":" + v)) n++;
        return n;
    }

    /** How many times the player has finished in {@code prize}'s place (in rounds that count). */
    private static int done(Item prize, Protocol.Unlocks u) {
        if (u == null) return 0;
        return prize.prizePlace() == 1 ? u.firsts() : prize.prizePlace() == 2 ? u.seconds() : 0;
    }

    /** Where the character stands at the counter (in front of it), and the way it faces (the room). */
    private static double[] spot(World w) {
        for (World.Usable u : w.usables()) {
            if ("prizes".equals(u.id())) return new double[]{u.x(), u.z(), u.facing() + Math.PI};
        }
        return new double[]{Backdrop.AT_X, Backdrop.AT_Z, 0};
    }
}
