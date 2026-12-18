package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.crane.Aim;
import com.larsons.game.crane.Crane;
import com.larsons.game.crane.Machine;
import com.larsons.game.crane.Plush;
import com.larsons.game.gfx.Font;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * At a claw machine's controls: the player stands at its desk, looking in through the glass, and plays. A play
 * costs {@value Crane#PRICE} tokens; then the joystick (W/A/S/D, the left stick) moves the claw about over the
 * pit for {@value Crane#AIM_SECONDS} seconds and the button (Space, E, the controller's A) drops it - or it drops
 * by itself when the time is up. What it brings back over the chute and lets go is won: the plush's tickets and a
 * prize. Over the machine ({@link TableArt}'s style, as the other games have it):
 *
 * <ul>
 *   <li><b>At the top right</b>, the machine and Step back.</li>
 *   <li><b>At the top, in a play</b>, the seconds left to aim, large, and how the claw is doing: going down,
 *       closing, holding a plush (which), empty, or the plush slipping out.</li>
 *   <li><b>In the middle</b>, a win: the plush, its tickets and a prize.</li>
 *   <li><b>Along the foot, between plays</b>, what is in the machine and what each brings, the player's tokens,
 *       and Play; in a play, what to press.</li>
 * </ul>
 *
 * V (the controller's Y) looks at the pit from its side - to see how far in the claw is - and back; in the side
 * view the stick moves the claw as the screen shows it. Esc between plays steps back; in a play it is the lobby's
 * menu, the play going on under it. Stepping back mid-play drops the claw where it is and the play goes on by
 * itself: what it wins is still the player's.
 */
final class CranePanel {

    /** How long a win's banner stays up, and how long the line about a slip or a miss does, seconds. */
    private static final double WIN_BANNER = 5, NEWS = 2.2;
    /** The least vertical field of view at the controls (the pit and the claw over it in sight). */
    private static final double LEAST_FOV_Y = Math.toRadians(64);
    /** How long the drop button is held down in the inputs after a press (so the host surely has it), seconds. */
    private static final double DROP_HELD = 0.12;

    private final Arcade arcade;
    private final Ui ui;
    /** The machine: its id, and its name. */
    final String machine;
    private final String label;
    private final CraneView view;
    private double opened;
    private float top;
    /** Esc in a play: the lobby's menu ({@link #takeMenu}). */
    private boolean menu;
    /** Looking from the pit's side (the player's right). */
    private boolean side;
    /** When a play was last asked for, and until when the drop button is held. */
    private double askedAt = -10, dropUntil = -10;
    private int playsAsked = -1;
    /** {@code --open=crane+play}: it plays by itself (a bot's way), one play after another. */
    private Aim auto;
    private double autoAt;
    /** The counters last seen; whether a play of the player's is on, whether it has won, whether it ended with nothing. */
    private int playsSeen = -1, winsSeen = -1;
    private boolean myPlay, wonThis, lost;
    private double lostAt = -10;

    CranePanel(Arcade arcade, String machine, String label, CraneView view) {
        this.arcade = arcade;
        this.ui = arcade.ui();
        this.machine = machine;
        this.label = label;
        this.view = view;
    }

    /** Plays by itself, as a bot does: a play, the claw steered over a plush that lies clear, dropped ({@code --open=crane+play}). */
    void autoPlay() {
        auto = new Aim(91, 0.012);
        autoAt = 1.5;
    }

    /** Where the toasts go: above what is along the foot. */
    float top() {
        return top;
    }

    /** Whether Esc asked for the lobby's menu since last asked (it does in a play). */
    boolean takeMenu() {
        boolean m = menu;
        menu = false;
        return m;
    }

    /** Whether the side view is on. */
    boolean side() {
        return side;
    }

    /** The side view on, or off (V, the controller's Y). */
    void toggleSide() {
        side = !side;
        Sounds.play(SoundKeys.ui("tab"), 0.6);
    }

    /** Whether a play of the player's is on (the claw out on its way). */
    boolean inPlay() {
        CraneView.Shown sh = view.shown(machine);
        return sh != null && sh.mine && sh.busy();
    }

    // ------------------------------------------------------------------ the joystick and the button

    /**
     * The joystick and the button this frame, into {@code want} (the host and this player's own prediction move
     * the claw by them): the stick's push, and the button held a moment after a press. Between plays the same
     * button (or Play) asks for a play.
     */
    void control(Session s, Input in, double dt, PlayerInput want) {
        CraneView.Shown sh = view.shown(machine);
        if (sh == null || !sh.mine) return;
        Crane.Phase phase = sh.seen.phase();
        boolean aiming = phase == Crane.Phase.AIM;
        double su = 0, sw = 0;
        boolean press = false;
        if (auto != null) {
            if (aiming) {
                double[] a = auto.steer(sh.seen);
                su = a[0];
                sw = a[1];
                if (a[2] > 0) dropUntil = opened + DROP_HELD;
            } else if (phase == Crane.Phase.IDLE && opened > autoAt) {
                autoAt = opened + 2.5;
                press = true;
            }
        } else if (!Field.anyTyping()) {
            double sx = in.value(Action.MOVE_RIGHT) - in.value(Action.MOVE_LEFT);
            double sy = in.value(Action.MOVE_FORWARD) - in.value(Action.MOVE_BACK);
            if (side) {
                // (from the player's right: the screen's right is into the machine, up the screen is to the left)
                su = -sy;
                sw = sx;
            } else {
                su = sx;
                sw = sy;
            }
            press = in.pressed(Action.JUMP) || in.pressed(Action.PLAY);
            if (press) {
                in.consume(Action.JUMP);
                in.consume(Action.PLAY);
            }
        }
        if (press && aiming) dropUntil = opened + DROP_HELD;
        else if (press && phase == Crane.Phase.IDLE) ask(s, sh);
        want.moveX = (float) Math.max(-1, Math.min(1, su));
        want.moveZ = (float) Math.max(-1, Math.min(1, sw));
        // (the button only while the claw is aimed: the press that paid for a play is never its drop)
        if (aiming && opened < dropUntil) want.buttons |= Crane.DROP_BUTTON;
    }

    /** A play asked for (once: until the host's word on it comes, or a second has gone by). */
    private void ask(Session s, CraneView.Shown sh) {
        if (sh.host.plays() == playsAsked && opened - askedAt < 1.0) return;
        Protocol.Wallet wallet = s.wallet();
        if (wallet != null && wallet.tokens() < Crane.PRICE) {
            arcade.toast("A play is " + Tokens.count(Crane.PRICE, "token") + ": you have "
                    + Tokens.count(wallet.tokens(), "token") + ".", Theme.WARNING);
            Sounds.play(SoundKeys.ui("back"), 0.6);
            askedAt = opened;
            playsAsked = sh.host.plays();
            return;
        }
        s.cranePlay(machine);
        askedAt = opened;
        playsAsked = sh.host.plays();
    }

    // ------------------------------------------------------------------ the camera

    /**
     * The camera at the controls of {@code m} ({x, y, z, yaw, pitch, fovY}): through the eyes (a little behind and
     * over them), looking in at the pit with the front of its floor at the screen's foot; from behind ({@code
     * third}: higher and further back, over the player's head); or from the pit's side ({@code side}: the player's
     * right). {@code fovY}: the vertical field of view the player has set (at least {@link #LEAST_FOV_Y} is used).
     */
    static double[] camera(Machine m, boolean third, boolean side, double fovY, World world) {
        double fov = Math.max(fovY, LEAST_FOV_Y);
        if (side) return sideCamera(m, 1, fov, world);
        World.Seat at = m.stand();
        double back = third ? 0.85 : 0.15, up = third ? Move.EYE + 0.42 : Move.EYE + 0.05;
        double x = at.x() - m.fx() * back, z = at.z() - m.fz() * back, y = at.y() + up;
        double yaw = m.yaw();
        double pitch;
        if (third) {
            pitch = Math.atan2(m.worldY(0.3) - y, Math.max(0.05, ahead(m, x, z, 0)));
        } else {
            // the front of the pit's floor at the foot of the screen, the claw over it up the screen
            double down = Math.atan2(y - m.worldY(0), Math.max(0.05, ahead(m, x, z, -Crane.PIT_W)));
            pitch = -(down - fov / 2 * 0.93);
        }
        return new double[]{x, y, z, yaw, pitch, fov};
    }

    /** How far into the machine from (x, z) the point at w is (along the way the player faces). */
    private static double ahead(Machine m, double x, double z, double w) {
        return m.w(m.worldX(0, w), m.worldZ(0, w)) - m.w(x, z);
    }

    /**
     * The camera beside machine {@code m}'s pit, on its {@code sign} side (1: the player's right; -1: their left),
     * level with the claw's travel, looking across the pit: how far in the claw is, as no one at the controls can
     * see. Pulled in short of a wall.
     */
    static double[] sideCamera(Machine m, int sign, double fov, World world) {
        double out = 1.55;
        double ux = -m.fz() * sign, uz = m.fx() * sign;
        if (world != null) {
            // (from just outside the machine's side, so its own box is not what is met)
            double ox = m.worldX(0.66 * sign, 0), oz = m.worldZ(0.66 * sign, 0);
            double free = Stage.castThrough(world, ox, m.worldY(0.6), oz, ux, 0, uz, out);
            out = Math.max(0.95, Math.min(out, 0.66 + free - 0.25));
        }
        double x = m.worldX(out * sign, -0.04), z = m.worldZ(out * sign, -0.04), y = m.worldY(0.62);
        double tx = m.worldX(0, -0.04), tz = m.worldZ(0, -0.04), ty = m.worldY(0.36);
        double yaw = Math.atan2(tx - x, tz - z), pitch = Math.atan2(ty - y, Math.hypot(tx - x, tz - z));
        return new double[]{x, y, z, yaw, pitch, fov};
    }

    /** The camera for someone watching {@code m}: beside its pit, on the side they stand nearer. */
    static double[] watchCamera(Machine m, PlayerState me, double fov, World world) {
        int sign = me == null || m.u(me.x, me.z) >= 0 ? 1 : -1;
        return sideCamera(m, sign, fov, world);
    }

    // ------------------------------------------------------------------ the frame

    /** Draw it, and handle what is pressed; false once the player has stepped back (or was never put there). */
    boolean draw(Session s, double dt) {
        opened += dt;
        CraneView.Shown sh = view.shown(machine);
        boolean there = sh != null && sh.mine;
        if (!there && opened > 3) return false;    // (the host never put them there, or sent them off: it says why)
        Layout at = Layout.of(ui);
        if (sh != null) heard(s, sh);
        boolean playing = sh != null && sh.mine && sh.busy();
        boolean up = plaque(at, playing);
        if (sh != null && sh.mine) {
            if (playing) status(s, sh, at);
            win(s, sh, at);
        }
        top = at.h - 52 * at.k;
        if (sh != null && sh.mine && !playing) deck(s, sh, at);
        else hints(at);
        if (up) {
            stepBack(s);
            return false;
        }
        // Esc: between plays, back from the machine; in one, the lobby's menu (the play goes on under it)
        boolean esc = !Field.anyTyping() && (ui.input().pressed(GLFW_KEY_ESCAPE) || ui.input().pressed(Action.PAUSE));
        if (esc) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            ui.input().consume(Action.PAUSE);
            if (playing) {
                menu = true;
            } else {
                stepBack(s);
                return false;
            }
        }
        return true;
    }

    /** Back from the machine (a play on drops where the claw is and goes on by itself). */
    void stepBack(Session s) {
        s.getUp();
        Sounds.play(SoundKeys.ui("back"));
    }

    /** Where things go on a screen this size ({@code k}: how much larger than at 1280 x 720). */
    private record Layout(float k, float w, float h) {
        static Layout of(Ui ui) {
            float w = ui.width(), h = ui.height();
            float k = Math.max(0.8f, Math.min(2f, Math.min(w / 1280f, h / 720f)));
            return new Layout(k, w, h);
        }
    }

    /** The end of each of the player's plays: won (the view's banner) or not (a line saying so, a moment). */
    private void heard(Session s, CraneView.Shown sh) {
        Crane host = sh.host;
        if (playsSeen < 0) {
            playsSeen = host.plays();
            winsSeen = host.wins();
        }
        if (host.plays() != playsSeen) {
            playsSeen = host.plays();
            myPlay = sh.mine;
            wonThis = false;
            lost = false;
        }
        if (host.wins() != winsSeen) {
            winsSeen = host.wins();
            if (sh.wonBy == s.myId()) wonThis = true;
        }
        if (myPlay && !sh.busy() && host.phase() == Crane.Phase.IDLE && sh.sincePlay > 1) {
            myPlay = false;
            if (!wonThis) {
                lost = true;
                lostAt = opened;
            }
        }
    }

    // ------------------------------------------------------------------ the top

    /** The machine's name and what a play is, and Step back; true when Step back was pressed. */
    private boolean plaque(Layout at, boolean playing) {
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(16 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String what = Tokens.count(Crane.PRICE, "token") + " a play  ·  " + Crane.AIM_SECONDS + " s to aim";
        String back = playing ? "Step back (it drops)" : "Step back";
        float bw = Math.max(96 * k, small.width(back) + 26 * k), bh = 30 * k;
        float tw = Math.max(name.width(label), small.width(what));
        float pw = tw + bw + 44 * k, ph = 54 * k;
        float x = at.w - pw - 16 * k, y = 14 * k;
        TableArt.shadow(ui, x, y + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, pw, ph, 12 * k, Theme.withAlpha(Theme.PANEL, 0.82f));
        TableArt.round(ui, x + 2, y + 2, pw - 4, ph * 0.4f, 10 * k, Theme.withAlpha(Theme.TITLE, 0.04f));
        TableArt.shadowed(ui, name, label, x + 16 * k, y + 8 * k, TableArt.GOLD);
        ui.text(small, what, x + 16 * k, y + 10 * k + name.lineHeight(), Theme.HINT);
        return TableArt.button(ui, back, small, x + pw - bw - 12 * k, y + (ph - bh) / 2, bw, bh, Theme.BRASS_LIGHT,
                true, false);
    }

    /** In a play: the seconds left to aim (large), and under them how the claw is doing. */
    private void status(Session s, CraneView.Shown sh, Layout at) {
        float k = at.k, cx = at.w / 2;
        Crane c = sh.seen;
        Font huge = TableArt.font(ui, Math.round(52 * k), true);
        Font mid = TableArt.font(ui, Math.round(17 * k), true);
        String line;
        float[] col = Theme.TITLE;
        if (c.phase() == Crane.Phase.AIM) {
            double left = c.secondsLeft();
            int n = (int) Math.ceil(left);
            boolean hurry = left < 5;
            float pop = hurry ? (float) (left - Math.floor(left)) : 0;
            Font f = TableArt.font(ui, Math.round(52 * k * (1 + 0.18f * pop)), true);
            float[] nc = hurry ? Theme.WARNING : TableArt.GOLD;
            float y = 16 * k + (huge.lineHeight() - f.lineHeight()) / 2;
            TableArt.halo(ui, cx - f.width("00") / 2 - 10 * k, y + 4 * k, f.width("00") + 20 * k, f.lineHeight() - 8 * k,
                    14 * k, Theme.withAlpha(Theme.SOOT, 0.55f));
            TableArt.centred(ui, f, String.valueOf(n), cx, y, nc);
            line = "Steer the claw, then drop it";
        } else {
            Plush held = sh.host.plush(sh.host.held());
            boolean holding = held != null && held.state() == Plush.State.HELD;
            switch (c.phase()) {
                case OPEN, DROP -> line = "Down it goes...";
                case GRAB -> line = "Grab!";
                default -> {
                    if (holding) {
                        line = "Got the " + held.kind().label.toLowerCase(Locale.ROOT) + "!  Hang on...";
                        col = TableArt.GOLD;
                    } else if (sh.sinceSlip < NEWS) {
                        line = "It slipped!";
                        col = Theme.WARNING;
                    } else if (sh.sinceMiss < NEWS) {
                        line = "Nothing in the claw";
                        col = Theme.HINT;
                    } else {
                        line = c.phase() == Crane.Phase.RELEASE ? "Over the chute..." : "Back to the chute...";
                    }
                }
            }
            TableArt.centred(ui, huge, " ", cx, 16 * k, Theme.TITLE);
        }
        float lw = mid.width(line) + 34 * k, lh = mid.lineHeight() + 12 * k, ly = 16 * k + huge.lineHeight() + 2 * k;
        if (c.phase() != Crane.Phase.AIM) ly = 18 * k;
        TableArt.round(ui, cx - lw / 2, ly, lw, lh, lh / 2, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.shadowed(ui, mid, line, cx - mid.width(line) / 2, ly + 6 * k, col);
    }

    // ------------------------------------------------------------------ the middle

    /** A win of the player's: the plush, its tickets and a prize, large in the middle a few seconds; a play lost, a line. */
    private void win(Session s, CraneView.Shown sh, Layout at) {
        float k = at.k, cx = at.w / 2;
        if (sh.sinceWin < WIN_BANNER && sh.wonBy == s.myId() && sh.wonKind != null) {
            Plush.Kind kind = sh.wonKind;
            boolean big = kind.tickets >= 500;
            float pop = (float) Math.min(1, sh.sinceWin / 0.2);
            float a = (float) Math.min(1, (WIN_BANNER - sh.sinceWin) / 0.4);
            Font huge = TableArt.font(ui, Math.round(56 * k * (0.75f + 0.25f * pop)), true);
            Font mid = TableArt.font(ui, Math.round(22 * k), true);
            Font small = TableArt.font(ui, Math.round(15 * k), false);
            String title = big ? "BIG WIN!" : "You won!";
            String what = kind.withArticle().substring(0, 1).toUpperCase(Locale.ROOT) + kind.withArticle().substring(1);
            String brings = "+" + Tokens.count(kind.tickets, "ticket") + ",  +1 prize";
            float[] col = big ? TableArt.GOLD : Theme.OK;
            float bw = Math.max(huge.width(title), Math.max(mid.width(what), small.width(brings))) + 80 * k;
            float bh = huge.lineHeight() + mid.lineHeight() + small.lineHeight() + 34 * k;
            float bx = cx - bw / 2, by = at.h * 0.3f - huge.lineHeight() / 2 - 8 * k;
            TableArt.shadow(ui, bx, by + 4, bw, bh, 18 * k, Theme.withAlpha(Theme.SOOT, 0.55f * a));
            TableArt.roundEdged(ui, bx, by, bw, bh, 22 * k, 2 * k, Theme.withAlpha(col, 0.9f * a),
                    Theme.withAlpha(Theme.PANEL, 0.9f * a));
            if (big) TableArt.halo(ui, bx, by, bw, bh, 26 * k, Theme.withAlpha(TableArt.GOLD, 0.35f * a));
            TableArt.centred(ui, huge, title, cx, by + 8 * k, Theme.withAlpha(col, a));
            TableArt.centred(ui, mid, what, cx, by + 12 * k + huge.lineHeight(), Theme.withAlpha(Theme.TITLE, a));
            TableArt.centred(ui, small, brings, cx, by + 20 * k + huge.lineHeight() + mid.lineHeight(),
                    Theme.withAlpha(Theme.HINT, a));
            return;
        }
        if (lost && opened - lostAt < 3 && !sh.busy()) {
            Font mid = TableArt.font(ui, Math.round(20 * k), true);
            String line = "So close! Another go?";
            float a = (float) Math.min(1, (3 - (opened - lostAt)) / 0.5);
            float lw = mid.width(line) + 40 * k, lh = mid.lineHeight() + 16 * k, ly = at.h * 0.3f;
            TableArt.round(ui, cx - lw / 2, ly, lw, lh, lh / 2, Theme.withAlpha(Theme.SOOT, 0.6f * a));
            TableArt.shadowed(ui, mid, line, cx - mid.width(line) / 2, ly + 8 * k, Theme.withAlpha(Theme.HINT, a));
        }
    }

    // ------------------------------------------------------------------ the foot

    /** Between plays: what is in the machine and what each brings, the player's tokens, Play. */
    private void deck(Session s, CraneView.Shown sh, Layout at) {
        float k = at.k;
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        Font tiny = TableArt.font(ui, Math.round(10 * k), true);
        Font big = TableArt.font(ui, Math.round(17 * k), true);
        Protocol.Wallet wallet = s.wallet();
        long tokens = wallet == null ? 0 : wallet.tokens();
        float w = Math.min(at.w - 24 * k, 820 * k), h = 112 * k;
        float x = (at.w - w) / 2, y = at.h - h - 12 * k;
        top = y;
        TableArt.shadow(ui, x, y + 4, w, h, 16 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.roundEdged(ui, x, y, w, h, 18 * k, 1.5f * k, Theme.withAlpha(TableArt.GOLD, 0.5f),
                Theme.withAlpha(Theme.PANEL, 0.9f));
        TableArt.round(ui, x + 3, y + 3, w - 6, Math.min(h * 0.3f, 32 * k), 15 * k, Theme.withAlpha(Theme.TITLE, 0.035f));
        // --- what is in it: each kind there, what it brings, how many
        float bw = 230 * k, bh = 50 * k, bx = x + w - bw - 18 * k, by = y + (h - bh) / 2;
        float cx = x + 18 * k, ry = y + 12 * k, room = bx - cx - 16 * k;
        ui.text(tiny, "IN THE MACHINE  ·  TICKETS EACH, AND A PRIZE", cx, ry, Theme.HINT);
        List<String> kinds = inside(sh.host);
        float px = cx, py = ry + tiny.lineHeight() + 6 * k, pillH = small.lineHeight() + 8 * k;
        for (String p : kinds) {
            float pw = small.width(p) + 16 * k;
            if (px + pw > cx + room) {
                px = cx;
                py += pillH + 5 * k;
                if (py + pillH > y + h - small.lineHeight() - 14 * k) break;
            }
            boolean golden = p.startsWith(Plush.Kind.GOLDEN.label);
            TableArt.round(ui, px, py, pw, pillH, pillH / 2, Theme.withAlpha(golden ? TableArt.GOLD : Theme.SOOT,
                    golden ? 0.28f : 0.5f));
            ui.text(small, p, px + 8 * k, py + 4 * k, golden ? TableArt.GOLD : Theme.ITEM);
            px += pw + 6 * k;
        }
        String purse = "You have " + Tokens.count(tokens, "token") + "  ·  " + Tokens.count(Crane.PRICE, "token")
                + " a play";
        ui.text(small, Neon.fit(ui, purse, room), cx, y + h - small.lineHeight() - 10 * k,
                tokens >= Crane.PRICE ? Theme.HINT : Theme.WARNING);
        // --- Play
        boolean can = tokens >= Crane.PRICE && sh.mine && !sh.busy();
        String key = ui.input().label(Action.JUMP);
        boolean pressed = TableArt.button(ui, "Play  ·  " + Tokens.count(Crane.PRICE, "token"), big, bx, by, bw, bh,
                TableArt.GOLD, can, false);
        String sub = key + " to play  ·  " + ui.input().label(Action.VIEW_TOGGLE) + " side view";
        ui.text(tiny, sub, bx + (bw - tiny.width(sub)) / 2, by + bh + 3 * k, Theme.withAlpha(Theme.HINT, 0.7f));
        if (pressed) ask(s, sh);
    }

    /** What is in the pit now, each kind once ("Teddy bear 100 ×6"), the best first. */
    private static List<String> inside(Crane c) {
        int[] n = new int[Plush.Kind.values().length];
        for (int i = 0; i < Crane.SLOTS; i++) {
            Plush p = c.plush(i);
            if (p != null && p.inPit()) n[p.kind().ordinal()]++;
        }
        List<String> out = new ArrayList<>();
        Plush.Kind[] all = Plush.Kind.values();
        for (int i = all.length - 1; i >= 0; i--) {
            if (n[i] == 0) continue;
            out.add(all[i].label + "  " + String.format(Locale.ROOT, "%,d", all[i].tickets)
                    + (n[i] > 1 ? "  \u00D7" + n[i] : ""));
        }
        return out;
    }

    /** In a play: what to press, quietly along the foot. */
    private void hints(Layout at) {
        Input in = ui.input();
        Font tiny = TableArt.font(ui, Math.round(11 * at.k), false);
        String h = in.usingPad()
                ? "Left stick: move the claw  ·  " + in.label(Action.JUMP) + " drop it  ·  " + in.label(Action.VIEW_TOGGLE)
                + (side ? " front view" : " side view") + "  ·  " + in.label(Action.PAUSE) + " menu"
                : in.labels(Action.MOVE_FORWARD, Action.MOVE_LEFT, Action.MOVE_BACK, Action.MOVE_RIGHT)
                + " move the claw  ·  " + in.label(Action.JUMP) + " drop it  ·  " + in.label(Action.VIEW_TOGGLE)
                + (side ? " front view" : " side view") + "  ·  Esc menu";
        h = Neon.fit(ui, h, at.w - 40);
        float hw = tiny.width(h), hy = at.h - 26 * at.k;
        TableArt.round(ui, (at.w - hw) / 2 - 12 * at.k, hy - 4 * at.k, hw + 24 * at.k, tiny.lineHeight() + 8 * at.k,
                9 * at.k, Theme.withAlpha(Theme.SOOT, 0.45f));
        ui.text(tiny, h, (at.w - hw) / 2, hy, Theme.withAlpha(Theme.HINT, 0.85f));
        top = hy - 8 * at.k;
    }

    // ------------------------------------------------------------------ for those watching

    /**
     * The claw machine nearest someone standing round it (or watching it from its side), for the lobby: who is
     * playing and how the play goes, or what they have just won - along the top. {@code playing}: the line naming
     * who plays; {@code winner}: who won the last plush ("You" for the player's own; null: nobody's play).
     */
    static void banner(Ui ui, float k, float cx, float y, CraneView.Shown sh, String playing, String winner) {
        Font name = TableArt.font(ui, Math.round(15 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String title, sub;
        float[] col = TableArt.GOLD;
        if (sh.sinceWin < WIN_BANNER && sh.wonKind != null) {
            title = (winner == null ? "Someone" : winner) + " won " + sh.wonKind.withArticle() + "!";
            sub = sh.wonKind.brings();
            col = sh.wonKind.tickets >= 500 ? TableArt.GOLD : Theme.OK;
        } else {
            Crane c = sh.seen;
            title = playing;
            sub = switch (c.phase()) {
                case AIM -> String.format(Locale.ROOT, "%.0f s to aim", Math.ceil(c.secondsLeft()));
                case OPEN, DROP -> "The claw goes down...";
                case GRAB -> "Grab!";
                default -> {
                    Plush held = sh.host.plush(sh.host.held());
                    yield held != null && held.state() == Plush.State.HELD ? "The claw has the "
                            + held.kind().label.toLowerCase(Locale.ROOT) + "!" : sh.sinceSlip < NEWS ? "It slipped!"
                            : "Back to the chute...";
                }
            };
        }
        title = Neon.fit(ui, title, 520 * k);
        float tw = Math.max(name.width(title), small.width(sub)) + 40 * k;
        float th = name.lineHeight() + small.lineHeight() + 16 * k;
        float x = cx - tw / 2;
        TableArt.shadow(ui, x, y + 3, tw, th, 12 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, tw, th, th / 2, Theme.withAlpha(Theme.PANEL, 0.84f));
        TableArt.round(ui, x + 2, y + 2, tw - 4, th * 0.42f, th / 2 - 2, Theme.withAlpha(Theme.TITLE, 0.04f));
        TableArt.shadowed(ui, name, title, cx - name.width(title) / 2, y + 7 * k, col);
        ui.text(small, sub, cx - small.width(sub) / 2, y + 9 * k + name.lineHeight(), Theme.HINT);
    }
}
