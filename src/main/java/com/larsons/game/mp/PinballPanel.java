package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.gfx.Font;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.input.Pad;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.pinball.Autoplay;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.pinball.PinballTable;
import com.larsons.game.pinball.Playfield;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.List;
import java.util.Locale;

import static org.lwjgl.glfw.GLFW.*;

/**
 * At a pinball table: the player stands at its front, the flipper buttons under their hands, and plays. A game
 * costs {@value Pinball#PRICE} tokens and is {@value Pinball#BALLS} balls; the score is paid in tickets as it ends
 * (one for every {@value Pinball#TICKET_POINTS} points), and the table keeps its high scores. Over the table
 * ({@link TableArt}'s style, as the other games have it):
 *
 * <ul>
 *   <li><b>At the top right</b>, the table and Step back.</li>
 *   <li><b>At the top, in a game</b>, the score, large, the ball in play, the bonus and its multiplier, the ball
 *       save and the tilt's warnings.</li>
 *   <li><b>In the middle</b>, the big moments as they happen: the skill shot, a ball locked, multiball, the
 *       jackpot, the extra ball, a ball saved, the tilt; the bonus counted at the end of a ball; the game over.</li>
 *   <li><b>Along the foot, between games</b>, the table's high scores, what it pays, the player's tokens and
 *       Play; in a game, what to press.</li>
 * </ul>
 *
 * The flippers are the Shift keys (Z and /, the arrow keys, the mouse buttons; the controller's bumpers and
 * triggers); the plunger is held back with Space (the stick drawn back, the controller's A) and let go to launch;
 * A, D and W (the stick pushed) nudge the table. V (the controller's Y) looks down on the playfield from closer
 * over it, and back. Esc between games steps back; in one it is the lobby's menu, the game going on under it.
 * Stepping back mid-game (asked twice) ends it there, its score paid.
 */
final class PinballPanel {

    /** How long a big moment's words stay up, and the game over's, seconds. */
    private static final double NEWS = 1.8, OVER = 5;
    /** The least and most vertical field of view at the table (the whole playfield in sight). */
    private static final double LEAST_FOV_Y = Math.toRadians(44), MOST_FOV_Y = Math.toRadians(70);
    /** The close view: how far down the screen the playfield's foot is, and how far up the top of its arch (-1..1). */
    private static final double CLOSE_FOOT = 0.92, CLOSE_TOP = 0.70;

    private final Arcade arcade;
    private final Ui ui;
    /** The table: its id, and its name. */
    final String table;
    private final String label;
    private final PinballView view;
    private double opened;
    private float top;
    /** Esc in a game: the lobby's menu ({@link #takeMenu}). */
    private boolean menu;
    /** Looking down on the playfield from closer over it. */
    private boolean close;
    /** When a game was last asked for (and the games counted then); Step back pressed once in a game, when. */
    private double askedAt = -10, backAt = -10;
    private int gamesAsked = -1;
    /** The plunger's key held since a game was asked for (it pulls only once let go and pressed again). */
    private boolean pullHeld;
    /** {@code --open=pinball+play}: it plays by itself (a bot's way), one game after another. */
    private Autoplay auto;
    private double autoAt;
    /** The plaque's place (the mouse's buttons are the flippers anywhere else). */
    private float plaqueX, plaqueY, plaqueW, plaqueH;

    PinballPanel(Arcade arcade, String table, String label, PinballView view) {
        this.arcade = arcade;
        this.ui = arcade.ui();
        this.table = table;
        this.label = label;
        this.view = view;
    }

    /** Plays by itself, as a bot does: a game, the ball launched and flipped at ({@code --open=pinball+play}). */
    void autoPlay() {
        auto = new Autoplay(91, 0.12, 0.08);
        autoAt = 1.5;
    }

    /** Where the toasts go: above what is along the foot. */
    float top() {
        return top;
    }

    /** Whether Esc asked for the lobby's menu since last asked (it does in a game). */
    boolean takeMenu() {
        boolean m = menu;
        menu = false;
        return m;
    }

    /** Whether the close view is on. */
    boolean close() {
        return close;
    }

    /** The close view on, or off (V, the controller's Y). */
    void toggleView() {
        close = !close;
        Sounds.play(SoundKeys.ui("tab"), 0.6);
    }

    /** Whether a game of the player's is on. */
    boolean inGame() {
        PinballView.Shown sh = view.shown(table);
        return sh != null && sh.mine && sh.busy();
    }

    // ------------------------------------------------------------------ the buttons

    /**
     * The flipper buttons, the plunger and the nudges this frame, into {@code want} (the host and this player's own
     * prediction move the table by them). Between games Space (or Play) asks for a game.
     */
    void control(Session s, Input in, double dt, PlayerInput want) {
        PinballView.Shown sh = view.shown(table);
        if (sh == null || !sh.mine) return;
        Pinball p = sh.seen;
        boolean game = p.busy();
        int buttons = 0;
        double sx = 0, sz = 0;
        if (auto != null) {
            if (game) {
                buttons = auto.buttons(p);
            } else if (opened > autoAt) {
                autoAt = opened + 4;
                ask(s, sh);
            }
        } else if (!Field.anyTyping()) {
            boolean mouse = !ui.hover(plaqueX, plaqueY, plaqueW, plaqueH);
            boolean left = in.down(GLFW_KEY_LEFT_SHIFT) || in.down(GLFW_KEY_Z) || in.down(GLFW_KEY_LEFT)
                    || mouse && game && in.mouseDown(GLFW_MOUSE_BUTTON_LEFT) || in.padDown(Pad.LB) || in.padDown(Pad.LT);
            boolean right = in.down(GLFW_KEY_RIGHT_SHIFT) || in.down(GLFW_KEY_SLASH) || in.down(GLFW_KEY_RIGHT)
                    || mouse && game && in.mouseDown(GLFW_MOUSE_BUTTON_RIGHT) || in.padDown(Pad.RB) || in.padDown(Pad.RT);
            boolean pull = in.down(Action.JUMP) || in.down(GLFW_KEY_DOWN);
            if (!pull) pullHeld = false;
            if (game) {
                if (left) buttons |= Pinball.LEFT;
                if (right) buttons |= Pinball.RIGHT;
                if (pull && !pullHeld) buttons |= Pinball.PULL;
                sx = in.value(Action.MOVE_RIGHT) - in.value(Action.MOVE_LEFT);
                sz = in.value(Action.MOVE_FORWARD) - in.value(Action.MOVE_BACK);
            } else if (in.pressed(Action.JUMP) || in.pressed(Action.PLAY)) {
                in.consume(Action.JUMP);
                in.consume(Action.PLAY);
                pullHeld = pull;
                ask(s, sh);
            }
        }
        want.moveX = (float) Math.max(-1, Math.min(1, sx));
        want.moveZ = (float) Math.max(-1, Math.min(1, sz));
        want.buttons = buttons;
    }

    /** A game asked for (once: until the host's word on it comes, or a second has gone by). */
    private void ask(Session s, PinballView.Shown sh) {
        if (sh.host.games() == gamesAsked && opened - askedAt < 1.0) return;
        Protocol.Wallet wallet = s.wallet();
        if (wallet != null && wallet.tokens() < Pinball.PRICE) {
            arcade.toast("A game is " + Tokens.count(Pinball.PRICE, "token") + ": you have "
                    + Tokens.count(wallet.tokens(), "token") + ".", Theme.WARNING);
            Sounds.play(SoundKeys.ui("back"), 0.6);
            askedAt = opened;
            gamesAsked = sh.host.games();
            return;
        }
        s.pinballPlay(table);
        askedAt = opened;
        gamesAsked = sh.host.games();
    }

    // ------------------------------------------------------------------ the camera

    /**
     * The camera at table {@code t} ({x, y, z, yaw, pitch, fovY}): through the player's eyes, looking down the
     * playfield from its foot to the backbox's score; closer over the playfield ({@code close}: the playfield from
     * end to end filling the screen); or from behind ({@code third}: higher and further back, over the player's
     * head). {@code fovY}: the vertical field of view the player has set (the playfield is fitted to the screen,
     * within {@link #LEAST_FOV_Y} and {@link #MOST_FOV_Y}).
     */
    static double[] camera(PinballTable t, boolean third, boolean close, double fovY) {
        double ex, ey, ez;
        if (close) {
            double w = -0.30, h = 0.46;
            ex = t.worldX(PinballProps.CAB_MID, w, h);
            ey = t.worldY(w, h);
            ez = t.worldZ(PinballProps.CAB_MID, w, h);
        } else {
            double back = third ? 0.8 : 0.06, up = third ? Move.EYE + 0.4 : Move.EYE + 0.02;
            ex = t.stand().x() - t.fx() * back;
            ez = t.stand().z() - t.fz() * back;
            ey = t.stand().y() + up;
        }
        // the playfield's foot and, past its top, the score on the backbox: both in sight
        double[] foot = {t.worldX(PinballProps.CAB_MID, -0.11, 0), t.worldY(-0.11, 0), t.worldZ(PinballProps.CAB_MID, -0.11, 0)};
        double ax = t.x() - t.fz() * PinballProps.CAB_MID + t.fx() * PinballProps.HEAD_ALONG;
        double az = t.z() + t.fx() * PinballProps.CAB_MID + t.fz() * PinballProps.HEAD_ALONG;
        double[] head = close
                ? new double[]{t.worldX(PinballProps.CAB_MID, Playfield.LENGTH, 0), t.worldY(Playfield.LENGTH, 0),
                        t.worldZ(PinballProps.CAB_MID, Playfield.LENGTH, 0)}
                : new double[]{ax, t.y() + PinballProps.SCORE_RISE + 0.05, az};
        double down0 = Math.atan2(ey - foot[1], Math.hypot(foot[0] - ex, foot[2] - ez));
        double down1 = Math.atan2(ey - head[1], Math.hypot(head[0] - ex, head[2] - ez));
        double fov = Math.max(LEAST_FOV_Y, Math.min(MOST_FOV_Y, (down0 - down1) * 1.12));
        if (third) fov = Math.max(fov, Math.min(fovY, MOST_FOV_Y));
        double pitch = -(down0 + down1) / 2;
        if (close) {
            // closer: the foot near the bottom of the screen and the top of the arch clear of the score over it
            // (how far down to look: where both fit the same field of view, found by halving)
            double lo = down1, hi = down0;
            for (int i = 0; i < 40; i++) {
                double d = (lo + hi) / 2;
                double t0 = Math.tan(down0 - d) / CLOSE_FOOT, t1 = Math.tan(d - down1) / CLOSE_TOP;
                if (t0 > t1) lo = d;
                else hi = d;
            }
            double d = (lo + hi) / 2;
            pitch = -d;
            fov = Math.max(LEAST_FOV_Y, Math.min(MOST_FOV_Y, 2 * Math.atan(Math.tan(down0 - d) / CLOSE_FOOT)));
        }
        double mx = (foot[0] + head[0]) / 2, mz = (foot[2] + head[2]) / 2;
        double yaw = Math.atan2(mx - ex, mz - ez);
        return new double[]{ex, ey, ez, yaw, pitch, fov};
    }

    /** The camera for someone watching table {@code t}: over the player's shoulder, on the side they stand nearer. */
    static double[] watchCamera(PinballTable t, PlayerState me, double fovY) {
        int sign = me == null || t.u(me.x, me.z) >= PinballProps.CAB_MID ? 1 : -1;
        double u = PinballProps.CAB_MID + sign * 0.42, w = -0.42;
        double ex = t.worldX(u, w, 0), ez = t.worldZ(u, w, 0), ey = t.stand().y() + Move.EYE + 0.2;
        double tx = t.worldX(PinballProps.CAB_MID, 0.5, 0), tz = t.worldZ(PinballProps.CAB_MID, 0.5, 0);
        double ty = t.worldY(0.5, 0);
        double yaw = Math.atan2(tx - ex, tz - ez), pitch = Math.atan2(ty - ey, Math.hypot(tx - ex, tz - ez));
        return new double[]{ex, ey, ez, yaw, pitch, Math.max(Math.toRadians(55), Math.min(fovY, MOST_FOV_Y))};
    }

    // ------------------------------------------------------------------ the frame

    /** Draw it, and handle what is pressed; false once the player has stepped back (or was never put there). */
    boolean draw(Session s, double dt) {
        opened += dt;
        PinballView.Shown sh = view.shown(table);
        boolean there = sh != null && sh.mine;
        if (!there && opened > 3) return false;    // (the host never put them there, or sent them off: it says why)
        Layout at = Layout.of(ui);
        boolean playing = there && sh.busy();
        boolean up = plaque(at, playing);
        if (there) {
            if (playing) scoreboard(sh, at);
            middle(s, sh, at);
        }
        top = at.h - 52 * at.k;
        if (there && !playing) deck(s, sh, at);
        else hints(at);
        if (up) {
            if (playing && opened - backAt > 3) {
                backAt = opened;
                arcade.toast("Step back again to end the game here (its score is paid).", Theme.WARNING);
                Sounds.play(SoundKeys.ui("back"), 0.5);
            } else {
                stepBack(s);
                return false;
            }
        }
        // Esc: between games, back from the table; in one, the lobby's menu (the game goes on under it)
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

    /** Back from the table (a game on ends there, its score paid). */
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

    // ------------------------------------------------------------------ the top

    /** The table's name and what a game is, and Step back; true when Step back was pressed. */
    private boolean plaque(Layout at, boolean playing) {
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(16 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String what = Tokens.count(Pinball.PRICE, "token") + " a game  ·  " + Pinball.BALLS + " balls";
        String back = playing ? (opened - backAt < 3 ? "Sure? End it" : "Step back (ends it)") : "Step back";
        float bw = Math.max(96 * k, small.width(back) + 26 * k), bh = 30 * k;
        float tw = Math.max(name.width(label), small.width(what));
        float pw = tw + bw + 44 * k, ph = 54 * k;
        float x = at.w - pw - 16 * k, y = 14 * k;
        plaqueX = x;
        plaqueY = y;
        plaqueW = pw;
        plaqueH = ph;
        TableArt.shadow(ui, x, y + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, pw, ph, 12 * k, Theme.withAlpha(Theme.PANEL, 0.82f));
        TableArt.round(ui, x + 2, y + 2, pw - 4, ph * 0.4f, 10 * k, Theme.withAlpha(Theme.TITLE, 0.04f));
        TableArt.shadowed(ui, name, label, x + 16 * k, y + 8 * k, TableArt.GOLD);
        ui.text(small, what, x + 16 * k, y + 10 * k + name.lineHeight(), Theme.HINT);
        return TableArt.button(ui, back, small, x + pw - bw - 12 * k, y + (ph - bh) / 2, bw, bh,
                playing && opened - backAt < 3 ? Theme.WARNING : Theme.BRASS_LIGHT, true, false);
    }

    /** In a game: the score (large), and under it the ball in play, the bonus and its multiplier, the ball save. */
    private void scoreboard(PinballView.Shown sh, Layout at) {
        float k = at.k, cx = Math.min(at.w / 2, plaqueX - 200 * k);
        Pinball p = sh.seen;
        Font huge = TableArt.font(ui, Math.round(40 * k), true);
        Font small = TableArt.font(ui, Math.round(13 * k), true);
        String score = String.format(Locale.ROOT, "%,d", p.score());
        String ball = p.phase() == Pinball.Phase.BONUS ? "Ball " + Math.min(p.ball(), Pinball.BALLS) + " over"
                : "Ball " + Math.min(p.ball(), Pinball.BALLS) + " of " + Pinball.BALLS;
        StringBuilder line = new StringBuilder(ball);
        if (p.extraBalls() > 0) line.append("  ·  shoot again");
        line.append("  ·  bonus ").append(String.format(Locale.ROOT, "%,d", p.bonus()));
        if (p.multiplier() > 1) line.append(" \u00D7").append(p.multiplier());
        if (p.multiball()) line.append("  ·  multiball");
        if (p.saveLeft() > 0) line.append("  ·  ball save");
        if (p.warnings() > 0 && !p.tilted()) line.append("  ·  warning ").append(p.warnings());
        String sub = line.toString();
        float w = Math.max(huge.width(score), small.width(sub)) + 48 * k;
        float h = huge.lineHeight() + small.lineHeight() + 16 * k, x = cx - w / 2, y = 14 * k;
        TableArt.shadow(ui, x, y + 3, w, h, 12 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, w, h, 16 * k, Theme.withAlpha(Theme.PANEL, 0.8f));
        float[] col = colour(sh.table.theme(), 1);
        TableArt.centred(ui, huge, score, cx, y + 4 * k, col);
        TableArt.centred(ui, small, sub, cx, y + 6 * k + huge.lineHeight(), p.warnings() > 0 ? Theme.WARNING : Theme.HINT);
    }

    /** The table's colour, readable on the panel. */
    private static float[] colour(Playfield.Theme t, float a) {
        float[] c = t.main;
        return new float[]{0.35f + 0.65f * c[0], 0.35f + 0.65f * c[1], 0.35f + 0.65f * c[2], a};
    }

    // ------------------------------------------------------------------ the middle

    /** The big moments, the bonus counted at the end of a ball, the tilt, the game over. */
    private void middle(Session s, PinballView.Shown sh, Layout at) {
        float k = at.k, cx = at.w / 2, cy = at.h * 0.34f;
        Pinball p = sh.seen;
        String title = null, sub = null;
        float[] col = colour(sh.table.theme(), 1);
        double age = 0, life = NEWS;
        if (sh.sinceOver < OVER && sh.overBy == s.myId()) {
            title = "GAME OVER";
            long tickets = Pinball.tickets(sh.overScore);
            sub = String.format(Locale.ROOT, "%,d points  ·  ", sh.overScore) + Tokens.count(tickets, "ticket");
            age = sh.sinceOver;
            life = OVER;
        } else if (p.tilted()) {
            title = "TILT";
            sub = "The flippers are dead: the ball is lost, and its bonus";
            col = Theme.WARNING;
        } else if (p.phase() == Pinball.Phase.BONUS) {
            title = "BONUS";
            sub = String.format(Locale.ROOT, "%,d", p.bonus()) + (p.multiplier() > 1 ? " \u00D7 " + p.multiplier() : "")
                    + (p.counting() > 0 ? String.format(Locale.ROOT, "  ·  %,d to count", p.counting()) : "");
        } else if (sh.sinceNews < NEWS && p.phase() == Pinball.Phase.PLAY) {
            age = sh.sinceNews;
            switch (sh.news) {
                case Pinball.EV_JACKPOT -> {
                    title = "JACKPOT!";
                    sub = String.format(Locale.ROOT, "%,d", sh.newsPoints);
                    col = TableArt.GOLD;
                }
                case Pinball.EV_MULTIBALL -> {
                    title = "MULTIBALL!";
                    sub = "Shoot the saucer for the jackpot";
                }
                case Pinball.EV_EXTRA, Pinball.EV_SHOOT_AGAIN -> {
                    title = sh.news == Pinball.EV_EXTRA ? "EXTRA BALL!" : "SHOOT AGAIN";
                    sub = sh.news == Pinball.EV_EXTRA ? "Another ball when this one is over" : "The same ball, again";
                    col = Theme.OK;
                }
                case Pinball.EV_SKILL -> {
                    title = "SKILL SHOT!";
                    sub = String.format(Locale.ROOT, "%,d", Pinball.SKILL);
                    col = TableArt.GOLD;
                }
                case Pinball.EV_LOCKED -> {
                    title = "BALL LOCKED";
                    sub = "Knock the drop targets down again for multiball";
                }
                case Pinball.EV_SAVED -> {
                    title = "BALL SAVED";
                    sub = "Here it comes again";
                    col = Theme.OK;
                }
                case Pinball.EV_LOCK_LIT -> {
                    title = "LOCK IS LIT";
                    sub = "Shoot the saucer";
                }
                case Pinball.EV_EXTRA_LIT -> {
                    title = "EXTRA BALL IS LIT";
                    sub = "Shoot the saucer";
                }
                case Pinball.EV_MULTIPLIER -> {
                    title = "BONUS \u00D7" + p.multiplier();
                    sub = "All three lanes";
                }
                case Pinball.EV_WARNING -> {
                    title = "WARNING";
                    sub = "Easy on the table: once more and it tilts";
                    col = Theme.WARNING;
                }
                default -> { }
            }
        }
        if (title == null) return;
        float a = (float) Math.max(0, Math.min(1, (life - age) / 0.35));
        float pop = (float) Math.min(1, age / 0.15);
        Font huge = TableArt.font(ui, Math.round(48 * k * (0.8f + 0.2f * pop)), true);
        Font small = TableArt.font(ui, Math.round(15 * k), false);
        float bw = Math.max(huge.width(title), sub == null ? 0 : small.width(sub)) + 64 * k;
        float bh = huge.lineHeight() + (sub == null ? 0 : small.lineHeight()) + 24 * k;
        float bx = cx - bw / 2, by = cy - bh / 2;
        TableArt.shadow(ui, bx, by + 4, bw, bh, 18 * k, Theme.withAlpha(Theme.SOOT, 0.5f * a));
        TableArt.roundEdged(ui, bx, by, bw, bh, 20 * k, 2 * k, Theme.withAlpha(col, 0.85f * a),
                Theme.withAlpha(Theme.PANEL, 0.78f * a));
        TableArt.centred(ui, huge, title, cx, by + 8 * k, Theme.withAlpha(col, a));
        if (sub != null) TableArt.centred(ui, small, sub, cx, by + 12 * k + huge.lineHeight(), Theme.withAlpha(Theme.HINT, a));
    }

    // ------------------------------------------------------------------ the foot

    /** Between games: the table's high scores, what it pays, the player's tokens, Play. */
    private void deck(Session s, PinballView.Shown sh, Layout at) {
        float k = at.k;
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        Font tiny = TableArt.font(ui, Math.round(10 * k), true);
        Font big = TableArt.font(ui, Math.round(17 * k), true);
        Protocol.Wallet wallet = s.wallet();
        long tokens = wallet == null ? 0 : wallet.tokens();
        float w = Math.min(at.w - 24 * k, 820 * k), h = 124 * k;
        float x = (at.w - w) / 2, y = at.h - h - 12 * k;
        top = y;
        TableArt.shadow(ui, x, y + 4, w, h, 16 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.roundEdged(ui, x, y, w, h, 18 * k, 1.5f * k, Theme.withAlpha(TableArt.GOLD, 0.5f),
                Theme.withAlpha(Theme.PANEL, 0.9f));
        TableArt.round(ui, x + 3, y + 3, w - 6, Math.min(h * 0.3f, 32 * k), 15 * k, Theme.withAlpha(Theme.TITLE, 0.035f));
        // --- the high scores
        float bw = 230 * k, bh = 50 * k, bx = x + w - bw - 18 * k, by = y + (h - bh) / 2 - 6 * k;
        float cx = x + 18 * k, ry = y + 12 * k, room = bx - cx - 16 * k;
        float half = room * 0.55f;
        ui.text(tiny, "HIGH SCORES", cx, ry, Theme.HINT);
        List<Protocol.HighScore> best = s.highScores(table);
        float ly = ry + tiny.lineHeight() + 4 * k;
        if (best.isEmpty()) {
            ui.text(small, "None yet: the first game sets one.", cx, ly, Theme.ITEM);
        }
        Session.Person self = s.person(s.myId());
        String me = self == null ? null : self.name;
        for (int i = 0; i < best.size(); i++) {
            Protocol.HighScore hs = best.get(i);
            boolean mine = me != null && me.equalsIgnoreCase(hs.name());
            float[] c = i == 0 ? TableArt.GOLD : mine ? Theme.OK : Theme.ITEM;
            String n = (i + 1) + ".  " + hs.name();
            ui.text(small, Neon.fit(ui, n, half - 90 * k), cx, ly, c);
            String sc = String.format(Locale.ROOT, "%,d", hs.score());
            ui.text(small, sc, cx + half - small.width(sc) - 12 * k, ly, c);
            ly += small.lineHeight() + 1 * k;
        }
        // --- what it pays, and the last game
        float px = cx + half + 8 * k, pr = bx - 12 * k - px;
        ui.text(tiny, "EACH GAME", px, ry, Theme.HINT);
        float py = ry + tiny.lineHeight() + 4 * k;
        String[] lines = {Pinball.BALLS + " balls  ·  " + Tokens.count(Pinball.PRICE, "token"),
                "1 ticket every " + String.format(Locale.ROOT, "%,d", Pinball.TICKET_POINTS) + " points",
                sh.host.lastPlayer() == s.myId() && sh.host.lastScore() > 0
                        ? String.format(Locale.ROOT, "Your last game: %,d", sh.host.lastScore()) : ""};
        for (String l : lines) {
            if (l.isEmpty()) continue;
            ui.text(small, Neon.fit(ui, l, pr), px, py, Theme.ITEM);
            py += small.lineHeight() + 2 * k;
        }
        String purse = "You have " + Tokens.count(tokens, "token");
        ui.text(small, Neon.fit(ui, purse, pr), px, y + h - small.lineHeight() - 10 * k,
                tokens >= Pinball.PRICE ? Theme.HINT : Theme.WARNING);
        // --- Play
        boolean can = tokens >= Pinball.PRICE && sh.mine && !sh.busy();
        String key = ui.input().label(Action.JUMP);
        boolean pressed = TableArt.button(ui, "Play  ·  " + Tokens.count(Pinball.PRICE, "token"), big, bx, by, bw, bh,
                TableArt.GOLD, can, false);
        String sub = key + " to play  ·  " + ui.input().label(Action.VIEW_TOGGLE) + (close ? " standing view" : " close view");
        ui.text(tiny, sub, bx + (bw - tiny.width(sub)) / 2, by + bh + 4 * k, Theme.withAlpha(Theme.HINT, 0.7f));
        if (pressed) {
            pullHeld = true;
            ask(s, sh);
        }
    }

    /** In a game: what to press, quietly along the foot. */
    private void hints(Layout at) {
        Input in = ui.input();
        Font tiny = TableArt.font(ui, Math.round(11 * at.k), false);
        String h = in.usingPad()
                ? "LB / LT left flipper  ·  RB / RT right flipper  ·  " + in.label(Action.JUMP)
                + " (hold, let go) plunger  ·  left stick: nudge  ·  " + in.label(Action.VIEW_TOGGLE)
                + (close ? " standing view" : " close view") + "  ·  " + in.label(Action.PAUSE) + " menu"
                : "Left Shift / Z  left flipper  ·  Right Shift / slash  right flipper  ·  " + in.label(Action.JUMP)
                + " (hold, let go) plunger  ·  " + in.labels(Action.MOVE_LEFT, Action.MOVE_RIGHT, Action.MOVE_FORWARD)
                + " nudge  ·  " + in.label(Action.VIEW_TOGGLE) + (close ? " standing view" : " close view") + "  ·  Esc menu";
        h = Neon.fit(ui, h, at.w - 40);
        float hw = tiny.width(h), hy = at.h - 26 * at.k;
        TableArt.round(ui, (at.w - hw) / 2 - 12 * at.k, hy - 4 * at.k, hw + 24 * at.k, tiny.lineHeight() + 8 * at.k,
                9 * at.k, Theme.withAlpha(Theme.SOOT, 0.45f));
        ui.text(tiny, h, (at.w - hw) / 2, hy, Theme.withAlpha(Theme.HINT, 0.85f));
        top = hy - 8 * at.k;
    }

    // ------------------------------------------------------------------ for those watching

    /**
     * The pinball table nearest someone standing round it (or watching it), for the lobby: who is playing, their
     * score and ball, or the big moment just now - along the top. {@code playing}: the line naming who plays.
     */
    static void banner(Ui ui, float k, float cx, float y, PinballView.Shown sh, String playing) {
        Font name = TableArt.font(ui, Math.round(15 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        Pinball p = sh.seen;
        String title = playing, sub;
        float[] col = colour(sh.table.theme(), 1);
        if (sh.sinceNews < NEWS && (sh.news == Pinball.EV_JACKPOT || sh.news == Pinball.EV_MULTIBALL
                || sh.news == Pinball.EV_EXTRA || sh.news == Pinball.EV_SKILL || sh.news == Pinball.EV_TILT)) {
            sub = switch (sh.news) {
                case Pinball.EV_JACKPOT -> String.format(Locale.ROOT, "JACKPOT! %,d", sh.newsPoints);
                case Pinball.EV_MULTIBALL -> "MULTIBALL!";
                case Pinball.EV_EXTRA -> "EXTRA BALL!";
                case Pinball.EV_SKILL -> "SKILL SHOT!";
                default -> "TILT";
            };
        } else if (p.busy()) {
            sub = String.format(Locale.ROOT, "%,d  ·  ball %d of %d", p.score(), Math.min(p.ball(), Pinball.BALLS),
                    Pinball.BALLS);
        } else {
            sub = String.format(Locale.ROOT, "Game over: %,d", p.lastScore());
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
