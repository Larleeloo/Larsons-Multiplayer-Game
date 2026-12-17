package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.g3d.Camera;
import com.larsons.game.gfx.Font;
import com.larsons.game.hockey.Rink;
import com.larsons.game.hockey.Table;
import com.larsons.game.hockey.Tactics;
import com.larsons.game.input.Action;
import com.larsons.game.input.Input;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Reward;
import com.larsons.game.tokens.Rewards;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.Locale;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * At an end of an air hockey table: the player stands there, looking down the table from behind their end,
 * and plays. Their mallet follows the pointer on the table (the mouse), or the left stick (pushed: up the
 * table and across, let go: back home in front of the goal), or W/A/S/D - always in their own half. Over the
 * table ({@link TableArt}'s style, as the casino's tables have it):
 *
 * <ul>
 *   <li><b>At the top</b>, the score - each end's player in their mallet's colour, the player's own on the
 *       left, as the board over the table shows it from their end - and under it how the game stands; at the
 *       top right, the table and Step back.</li>
 *   <li><b>In the middle</b>, a moment: the countdown to a game, GOAL! as one goes in, who won.</li>
 *   <li><b>Along the foot, between games</b>, the wager (none is fine), what a win brings, and Ready. A game
 *       starts once both ends are ready (alone, the player knocks the puck about for practice); it is to
 *       {@value Rink#TO_WIN} goals, and the winner takes what the reward table gives for first of two.</li>
 * </ul>
 *
 * Stepping back mid-game loses it (and the wager): Step back asks twice then. Esc between games steps back;
 * in a game it is the lobby's menu, the game going on under it.
 */
final class HockeyPanel {

    /** Each end's colour, as the interface draws it (its mallet's, its digits'). */
    static final float[][] COLOUR = {rgba(HockeyProps.COLOUR[0]), rgba(HockeyProps.COLOUR[1])};
    /** How fast W/A/S/D move the mallet's aim (metres a second). */
    private static final double KEY_SPEED = 2.4;
    /** How long after a goal its banner stays up, and how long Step back waits for its second press, seconds. */
    private static final double GOAL_BANNER = 1.6, ASK_AGAIN = 3;
    /** The height over the surface the pointer is taken to be at (about a mallet's handle), metres. */
    private static final double POINTER_Y = 0.045;
    /** The least vertical field of view at the table (the table and the far end both in sight). */
    private static final double LEAST_FOV_Y = Math.toRadians(60);

    private final Arcade arcade;
    private final Ui ui;
    /** The table: its id, and its name until the host says it. */
    final String table;
    private final String label;
    private final HockeyView view;
    private double opened;
    private float top;
    /** The wager, as the player has set it, and as last sent. */
    private long wager;
    private long sent = -1;
    private int lastRound = Integer.MIN_VALUE;
    /** Esc in a game: the lobby's menu ({@link #takeMenu}). */
    private boolean menu;
    /** When Step back was pressed in a game (a second press soon after steps back). */
    private double askedAt = -10;
    /** Where the mallet is asked to go (the table's u and v; NaN: not yet), and the pointer when it last moved. */
    private double aimU = Double.NaN, aimV;
    private double pointerX = Double.NaN, pointerY;
    private boolean keysLast;
    /** {@code --open=hockey+play}: it plays by itself (a bot's way), and wagers and is ready by itself. */
    private Tactics auto;
    private double autoAt;
    /** The game last seen (its round), and whether the end of it was heard. */
    private int roundHeard = Integer.MIN_VALUE;
    private boolean overHeard;

    HockeyPanel(Arcade arcade, String table, String label, HockeyView view) {
        this.arcade = arcade;
        this.ui = arcade.ui();
        this.table = table;
        this.label = label;
        this.view = view;
    }

    /** Plays by itself, as a bot does: the mallet, the wager and Ready ({@code --open=hockey+play}). */
    void autoPlay() {
        auto = new Tactics(77, 0.75);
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

    /**
     * Whether a game the player is in is on: the lobby then counts as being played (the gamepad's stick is the
     * mallet's, not the panel's), though the panel is up.
     */
    boolean inGame(Session s) {
        Session.Cabinet c = s == null ? null : s.cabinet(table);
        Protocol.Seat me = c == null ? null : c.seat(s.myId());
        return me != null && me.playing() && c.state().phase() == Match.Phase.PLAYING.ordinal();
    }

    // ------------------------------------------------------------------ the mallet

    /**
     * Where the player's mallet is to go this frame, into {@code want} (the host and this player's own
     * prediction move it there): the pointer on the table, the left stick, the keys - or the bot's way.
     */
    void control(Session s, Input in, double dt, PlayerInput want) {
        HockeyView.Shown sh = view.shown(table);
        if (sh == null || sh.mine < 0 || sh.host == null) return;
        Table t = sh.table;
        int end = sh.mine;
        if (Double.isNaN(aimU)) {
            aimU = Rink.side(end) * Rink.HOME;
            aimV = 0;
        }
        if (auto != null) {
            double[] a = auto.aim(sh.seen, end, dt);
            aimU = a[0];
            aimV = a[1];
        } else if (in.usingPad()) {
            // the stick's push is where the mallet goes in the player's half; let go, it goes home
            double sx = in.value(Action.MOVE_RIGHT) - in.value(Action.MOVE_LEFT);
            double sy = in.value(Action.MOVE_FORWARD) - in.value(Action.MOVE_BACK);
            double m = Math.max(Math.abs(sx), Math.abs(sy)), r = Math.hypot(sx, sy);
            if (m > 1e-3) {
                // (the stick's circle stretched to the half's corners)
                double k = Math.min(1 / m, r / m);
                sx *= k;
                sy *= k;
            }
            double home = Rink.L - Rink.HOME;
            double ahead = sy >= 0 ? home + sy * (Rink.L - Rink.MALLET_R - home)
                    : home + sy * (home - Rink.MALLET_R - 0.005);
            aimU = Rink.side(end) * (Rink.L - ahead);
            aimV = -Rink.side(end) * sx * (Rink.W - Rink.MALLET_R);
            keysLast = false;
        } else {
            double sx = Field.anyTyping() ? 0 : in.value(Action.MOVE_RIGHT) - in.value(Action.MOVE_LEFT);
            double sy = Field.anyTyping() ? 0 : in.value(Action.MOVE_FORWARD) - in.value(Action.MOVE_BACK);
            double px = in.mouseX(), py = in.mouseY();
            boolean moved = Double.isNaN(pointerX) || Math.hypot(px - pointerX, py - pointerY) > 0.5;
            if (sx != 0 || sy != 0) {
                // the keys: the aim moved from where it is, up the table and across
                aimU += -Rink.side(end) * sy * KEY_SPEED * dt;
                aimV += -Rink.side(end) * sx * KEY_SPEED * dt;
                keysLast = true;
                pointerX = px;
                pointerY = py;
            } else if (moved || !keysLast) {
                double[] at = pointer(t, px, py);
                if (at != null) {
                    aimU = at[0];
                    aimV = at[1];
                }
                keysLast = false;
                pointerX = px;
                pointerY = py;
            }
        }
        aimU = Rink.clampU(end, aimU);
        aimV = Rink.clampV(aimV);
        want.buttons |= PlayerInput.AIM;
        want.aimU = Rink.toMm(aimU);
        want.aimV = Rink.toMm(aimV);
    }

    /** Where the pointer at (px, py) on the screen is over the table (u, v), or null when it is not on it at all. */
    private double[] pointer(Table t, double px, double py) {
        Camera cam = arcade.stage().camera;
        double[] d = cam.ray(px, py, ui.width(), ui.height());
        double planeY = t.y() + POINTER_Y;
        double along;
        if (d[1] < -0.02) along = (planeY - cam.y) / d[1];
        else along = 30;              // (over the horizon: as far up the table as it goes)
        if (along <= 0) return null;
        double wx = cam.x + d[0] * along, wz = cam.z + d[2] * along;
        return new double[]{t.u(wx, wz), t.v(wx, wz)};
    }

    // ------------------------------------------------------------------ the camera

    /**
     * The camera for a player at end {@code end} of {@code t} ({x, y, z, yaw, pitch, fovY}): behind their end,
     * at their eyes (or, from behind, higher and further back), looking down the table so that the table's
     * near end is at the screen's foot and the far end and its player are in sight. {@code fovY}: the vertical
     * field of view the player has set (at least {@link #LEAST_FOV_Y} is used).
     */
    static double[] camera(Table t, int end, boolean third, double fovY) {
        World.Seat at = t.ends()[end];
        double yaw = t.yaw(end), fx = Math.sin(yaw), fz = Math.cos(yaw);
        double back = third ? 0.62 : 0.1, up = third ? Move.EYE + 0.32 : Move.EYE;
        double x = at.x() - fx * back, z = at.z() - fz * back, y = at.y() + up;
        double fov = Math.max(fovY, LEAST_FOV_Y);
        // the near end's rail at the foot of the screen (the goal there to be kept), the far end and the other
        // player up the screen
        double nu = Rink.side(end) * (Rink.L + 0.04);
        double nx = t.worldX(nu, 0), nz = t.worldZ(nu, 0);
        double ahead = (nx - x) * fx + (nz - z) * fz;
        double down = Math.atan2(y - t.y(), Math.max(0.05, ahead));
        double pitch = -(down - fov / 2 * 0.93);
        return new double[]{x, y, z, yaw, pitch, fov};
    }

    // ------------------------------------------------------------------ the frame

    /** Draw it, and handle what is pressed; false once the player has stepped back (or was never put there). */
    boolean draw(Session s, double dt) {
        opened += dt;
        Session.Cabinet c = s.cabinet(table);
        Protocol.Seat me = c == null ? null : c.seat(s.myId());
        HockeyView.Shown sh = view.shown(table);
        boolean there = me != null && sh != null && sh.mine >= 0;
        if (!there && opened > 3) return false;    // (the host never put them there, or sent them off: it says why)
        Layout at = Layout.of(ui);
        Match.Phase phase = c == null ? Match.Phase.GATHERING : Match.Phase.values()[Math.min(3, c.state().phase())];
        int end = sh == null ? -1 : sh.mine;
        Protocol.Seat them = null;
        if (c != null) for (Protocol.Seat seat : c.state().seats()) if (seat.id() != s.myId()) them = seat;
        heard(s, c, sh, me, phase);
        boolean playing = me != null && me.playing() && phase == Match.Phase.PLAYING;
        // the score along the top, the table's plaque at the top right
        if (sh != null && sh.host != null && end >= 0) {
            int left = end, right = 1 - end;
            Session.Person mine = s.person(s.myId()), theirs = them == null ? null : s.person(them.id());
            String theirName = theirs != null ? theirs.name : sh.here(right) ? "Someone" : "Nobody yet";
            scoreboard(ui, at.k, at.w / 2, 14 * at.k, mine == null ? "You" : mine.name + " (you)", theirName, left, right,
                    sh, status(s, c, sh, me, them, phase), opened);
        }
        boolean up = plaque(c, playing, at);
        moment(s, c, sh, me, phase, at);
        top = at.h - 52 * at.k;
        if (me != null && !playing) deck(s, c, me, them, phase, at);
        else hints(playing, at);
        if (auto != null && me != null && !playing) autoReady(s, c, me, them, phase);
        if (up) {
            if (playing && opened - askedAt > ASK_AGAIN) {
                askedAt = opened;
                Sounds.play(SoundKeys.ui("hover"));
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

    /** Back from the table (a game on is lost). */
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

    /** What is heard at the table besides the puck: a game starting, and won or lost. */
    private void heard(Session s, Session.Cabinet c, HockeyView.Shown sh, Protocol.Seat me, Match.Phase phase) {
        if (c == null || me == null) return;
        int round = c.state().round();
        if (roundHeard == Integer.MIN_VALUE) roundHeard = round;
        if (round != roundHeard && phase == Match.Phase.PLAYING) {
            roundHeard = round;
            overHeard = false;
            if (me.playing()) Sounds.play(SoundKeys.ui("round_start"), 0.8);
        }
        if (!overHeard && phase == Match.Phase.RESULTS && me.playing()) {
            overHeard = true;
            Sounds.play(SoundKeys.ui(me.place() == 1 ? "shop_sell" : "back"), me.place() == 1 ? 1 : 0.7);
        }
    }

    // ------------------------------------------------------------------ the top

    /**
     * The score, centred on {@code cx} from {@code y} down: {@code leftName}'s end ({@code left}) and its score on
     * the left, {@code rightName}'s on the right, each in its end's colour (the end that just scored lit), and
     * {@code status} under it. Also the watching players' (the lobby's), so it is shared.
     */
    static float scoreboard(Ui ui, float k, float cx, float y, String leftName, String rightName, int left, int right,
                            HockeyView.Shown sh, String status, double time) {
        Font name = TableArt.font(ui, Math.round(15 * k), true);
        Font num = TableArt.font(ui, Math.round(30 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        Rink r = sh.host;
        boolean on = r.scoring() || r.phase() == Rink.Phase.OVER && r.winner() >= 0;
        String a = Neon.fit(ui, leftName, 190 * k), b = Neon.fit(ui, rightName, 190 * k);
        String sa = on ? String.valueOf(r.score(left)) : "–", sb = on ? String.valueOf(r.score(right)) : "–";
        float digits = Math.max(num.width("00"), num.width(sa) + 4 * k);
        float nameW = Math.max(name.width(a), name.width(b));
        float half = 18 * k + nameW + 14 * k + digits, ph = 50 * k;
        float x = cx - half - 8 * k, w = 2 * half + 16 * k;
        TableArt.shadow(ui, x, y + 3, w, ph, 12 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, w, ph, ph / 2, Theme.withAlpha(Theme.PANEL, 0.84f));
        TableArt.round(ui, x + 2, y + 2, w - 4, ph * 0.42f, ph / 2 - 2, Theme.withAlpha(Theme.TITLE, 0.04f));
        // each end's half: its colour along its edge, its name, its score lit (blinking just after a goal)
        for (int side = 0; side < 2; side++) {
            int e = side == 0 ? left : right;
            float[] col = COLOUR[e];
            boolean lit = sh.sinceGoal < GOAL_BANNER && sh.goalBy == e && ((int) (time * 6)) % 2 == 0;
            String nm = side == 0 ? a : b, sc = side == 0 ? sa : sb;
            float nx = side == 0 ? x + 18 * k : x + w - 18 * k - name.width(nm);
            float dx = side == 0 ? cx - 8 * k - num.width(sc) : cx + 8 * k;
            TableArt.dot(ui, side == 0 ? x + 9 * k : x + w - 9 * k, y + ph / 2, 4 * k, col);
            TableArt.shadowed(ui, name, nm, nx, y + (ph - name.lineHeight()) / 2, TableArt.mix(col, Theme.TITLE, 0.55f));
            if (lit) TableArt.halo(ui, dx - 4 * k, y + 6 * k, num.width(sc) + 8 * k, ph - 12 * k, 10 * k,
                    Theme.withAlpha(col, 0.7f));
            TableArt.shadowed(ui, num, sc, dx, y + (ph - num.lineHeight()) / 2, lit ? Theme.TITLE : col);
        }
        ui.rect(cx - 1, y + 12 * k, 2, ph - 24 * k, Theme.withAlpha(Theme.HINT, 0.35f));
        float h = ph;
        if (status != null && !status.isEmpty()) {
            String st = Neon.fit(ui, status, 520 * k);
            float sw = small.width(st) + 26 * k, sy = y + ph + 6 * k, sh2 = small.lineHeight() + 10 * k;
            TableArt.round(ui, cx - sw / 2, sy, sw, sh2, sh2 / 2, Theme.withAlpha(Theme.SOOT, 0.55f));
            ui.text(small, st, cx - small.width(st) / 2, sy + 5 * k, Theme.HINT);
            h += 6 * k + sh2;
        }
        return h;
    }

    /** Whether the score along the top names player {@code id} (at an end of this table): no plate over their head. */
    boolean drawsName(Session s, int id) {
        HockeyView.Shown sh = view.shown(table);
        if (sh == null) return false;
        for (int e = 0; e < 2; e++) if (HockeyView.playerAt(s, sh.table, e) == id) return true;
        return false;
    }

    /** How the game stands, in a line under the score. */
    private String status(Session s, Session.Cabinet c, HockeyView.Shown sh, Protocol.Seat me, Protocol.Seat them,
                          Match.Phase phase) {
        Session.Person other = them == null ? null : s.person(them.id());
        String who = other == null ? "the other player" : other.name;
        Rink r = sh.host;
        return switch (phase) {
            case GATHERING -> them == null ? "Practice: knock the puck about till someone takes the other end"
                    : me != null && me.ready() && !them.ready() ? "Waiting for " + who + " to be ready"
                    : them.ready() && me != null && !me.ready() ? who + " is ready: first to " + Rink.TO_WIN + " goals"
                    : "First to " + Rink.TO_WIN + " goals: ready when you are";
            case COUNTDOWN -> "Get ready...";
            case PLAYING -> me != null && !me.playing() ? "A game is on: you play the next one"
                    : r.phase() == Rink.Phase.OVER ? "Game over"
                    : Math.max(r.score(0), r.score(1)) == Rink.TO_WIN - 1 ? "Game point  ·  first to " + Rink.TO_WIN
                    : "First to " + Rink.TO_WIN + " goals";
            case RESULTS -> String.format(Locale.ROOT, "Next game in %.0f s  ·  ready again for a rematch",
                    Math.ceil(c == null ? 0 : c.left()));
        };
    }

    /** The table's name and its game, and Step back; true when Step back was pressed. */
    private boolean plaque(Session.Cabinet c, boolean playing, Layout at) {
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(16 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String title = c == null ? label : c.state().label();
        String what = "First to " + Rink.TO_WIN + "  ·  2 players";
        boolean asking = playing && opened - askedAt <= ASK_AGAIN;
        String back = asking ? "Again to forfeit" : playing ? "Step back" : "Step back";
        float bw = Math.max(96 * k, small.width(back) + 26 * k), bh = 30 * k;
        float tw = Math.max(name.width(title), small.width(what));
        float pw = tw + bw + 44 * k, ph = 54 * k;
        float x = at.w - pw - 16 * k, y = 14 * k;
        TableArt.shadow(ui, x, y + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, pw, ph, 12 * k, Theme.withAlpha(Theme.PANEL, 0.82f));
        TableArt.round(ui, x + 2, y + 2, pw - 4, ph * 0.4f, 10 * k, Theme.withAlpha(Theme.TITLE, 0.04f));
        TableArt.shadowed(ui, name, title, x + 16 * k, y + 8 * k, TableArt.GOLD);
        ui.text(small, what, x + 16 * k, y + 10 * k + name.lineHeight(), Theme.HINT);
        return TableArt.button(ui, back, small, x + pw - bw - 12 * k, y + (ph - bh) / 2, bw, bh,
                asking ? Theme.WARNING : Theme.BRASS_LIGHT, true, asking);
    }

    // ------------------------------------------------------------------ the middle

    /** The countdown, a goal, who won: large in the middle, a moment. */
    private void moment(Session s, Session.Cabinet c, HockeyView.Shown sh, Protocol.Seat me, Match.Phase phase,
                        Layout at) {
        if (sh == null || sh.host == null || c == null) return;
        float k = at.k, cx = at.w / 2, cy = at.h * 0.3f;
        Font huge = TableArt.font(ui, Math.round(64 * k), true);
        Font mid = TableArt.font(ui, Math.round(20 * k), true);
        Rink r = sh.host;
        if (phase == Match.Phase.COUNTDOWN) {
            double left = c.left();
            int n = (int) Math.ceil(left);
            if (n >= 1 && n <= 5) {
                float pop = (float) (left - Math.floor(left));
                Font f = TableArt.font(ui, Math.round(64 * k * (0.8f + 0.35f * pop)), true);
                TableArt.centred(ui, f, String.valueOf(n), cx, cy - f.lineHeight() / 2, TableArt.GOLD);
                TableArt.centred(ui, mid, "Get ready!", cx, cy + 44 * k, Theme.TITLE);
            }
            return;
        }
        boolean mine = me != null && me.playing();
        if ((phase == Match.Phase.RESULTS || r.phase() == Rink.Phase.OVER) && r.winner() >= 0 && mine) {
            boolean won = r.winner() == sh.mine;
            Session.Person other = null;
            for (Protocol.Seat seat : c.state().seats()) if (seat.id() != s.myId()) other = s.person(seat.id());
            String title = won ? "You win!" : (other == null ? "They win" : other.name + " wins");
            String score = r.score(sh.mine) + " – " + r.score(1 - sh.mine);
            float[] col = won ? TableArt.GOLD : Theme.HINT;
            banner(title, score, rewardLine(me, phase), col, at, huge, mid);
            return;
        }
        if (sh.sinceGoal < GOAL_BANNER && sh.goalBy >= 0 && r.scoring()) {
            float pop = (float) Math.min(1, sh.sinceGoal / 0.18);
            Font f = TableArt.font(ui, Math.round(64 * k * (0.7f + 0.3f * pop)), true);
            float[] col = COLOUR[sh.goalBy];
            String who = sh.goalBy == sh.mine ? "You scored!" : "Into your goal";
            float a = (float) Math.min(1, (GOAL_BANNER - sh.sinceGoal) / 0.3);
            TableArt.centred(ui, f, "GOAL!", cx, cy - f.lineHeight() / 2, Theme.withAlpha(TableArt.mix(col, Theme.TITLE, 0.25f), a));
            TableArt.centred(ui, mid, who, cx, cy + 42 * k, Theme.withAlpha(Theme.TITLE, a));
        }
    }

    /** A result's banner: its title large, the score under it, then what it won. */
    private void banner(String title, String score, String reward, float[] col, Layout at, Font huge, Font mid) {
        float k = at.k, cx = at.w / 2;
        Font small = TableArt.font(ui, Math.round(14 * k), false);
        float bw = Math.max(huge.width(title), small.width(reward)) + 70 * k;
        float bh = huge.lineHeight() + mid.lineHeight() + small.lineHeight() + 30 * k;
        float bx = cx - bw / 2, by = at.h * 0.3f - huge.lineHeight() / 2 - 8 * k;
        TableArt.shadow(ui, bx, by + 4, bw, bh, 18 * k, Theme.withAlpha(Theme.SOOT, 0.55f));
        TableArt.roundEdged(ui, bx, by, bw, bh, 22 * k, 2 * k, Theme.withAlpha(col, 0.9f), Theme.withAlpha(Theme.PANEL, 0.9f));
        TableArt.centred(ui, huge, title, cx, by + 8 * k, col);
        TableArt.centred(ui, mid, score, cx, by + 10 * k + huge.lineHeight(), Theme.TITLE);
        TableArt.centred(ui, small, reward, cx, by + 16 * k + huge.lineHeight() + mid.lineHeight(), Theme.HINT);
    }

    /** What the game won the player, in a line ("+10 tokens, +100 tickets"; or what was lost). */
    private static String rewardLine(Protocol.Seat me, Match.Phase phase) {
        if (phase != Match.Phase.RESULTS) return " ";
        Reward r = new Reward(me.tokens(), me.tickets(), me.prizes());
        if (r.any()) {
            StringBuilder b = new StringBuilder();
            if (r.tokens() > 0) b.append("+").append(Tokens.count(r.tokens(), "token"));
            if (r.tickets() > 0) b.append(b.isEmpty() ? "+" : ",  +").append(Tokens.count(r.tickets(), "ticket"));
            if (r.prizes() > 0) b.append(b.isEmpty() ? "+" : ",  +").append(r.prizes() == 1 ? "1 prize" : r.prizes() + " prizes");
            return b.toString();
        }
        return me.staked() > 0 ? "Your wager of " + Tokens.count(me.staked(), "token") + " is lost"
                : "No wager, no reward";
    }

    // ------------------------------------------------------------------ the foot

    /** Between games: the wager, what a win would bring, Ready (and how the other end stands). */
    private void deck(Session s, Session.Cabinet c, Protocol.Seat me, Protocol.Seat them, Match.Phase phase, Layout at) {
        float k = at.k;
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        Font tiny = TableArt.font(ui, Math.round(10 * k), true);
        Font sign = TableArt.font(ui, Math.round(17 * k), true);
        Font val = TableArt.font(ui, Math.round(19 * k), true);
        Font big = TableArt.font(ui, Math.round(17 * k), true);
        Protocol.Wallet wallet = s.wallet();
        long tokens = wallet == null ? 0 : wallet.tokens();
        int round = c == null ? -1 : c.state().round();
        if (lastRound == Integer.MIN_VALUE || round != lastRound) {
            // (from the host's word on it: when the panel opens, and after each game)
            wager = me.wager();
            lastRound = round;
        }
        float w = Math.min(at.w - 24 * k, 760 * k), h = 112 * k;
        float x = (at.w - w) / 2, y = at.h - h - 12 * k;
        top = y;
        TableArt.shadow(ui, x, y + 4, w, h, 16 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.roundEdged(ui, x, y, w, h, 18 * k, 1.5f * k, Theme.withAlpha(TableArt.GOLD, 0.5f),
                Theme.withAlpha(Theme.PANEL, 0.9f));
        TableArt.round(ui, x + 3, y + 3, w - 6, Math.min(h * 0.3f, 32 * k), 15 * k, Theme.withAlpha(Theme.TITLE, 0.035f));
        boolean can = phase != Match.Phase.PLAYING && phase != Match.Phase.COUNTDOWN || !me.ready();
        // --- the wager
        float cx = x + 18 * k, ry = y + 14 * k, rowH = 32 * k;
        ui.text(tiny, "WAGER", cx, ry + (rowH - tiny.lineHeight()) / 2, Theme.HINT);
        float px = cx + 64 * k;
        boolean edit = can && !me.ready();
        if (TableArt.button(ui, "–5", sign, px, ry, 42 * k, rowH, Theme.BRASS, edit && wager > 0, false)) wager -= 5;
        if (TableArt.button(ui, "–1", sign, px + 46 * k, ry, 38 * k, rowH, Theme.BRASS, edit && wager > 0, false)) wager -= 1;
        float vx = px + 90 * k, vw = 84 * k;
        TableArt.roundEdged(ui, vx, ry, vw, rowH, 8 * k, 1.5f, Theme.withAlpha(TableArt.GOLD, 0.5f), Theme.rgb(14, 8, 18, 0.94f));
        String shown = wager == 0 ? "none" : String.format(Locale.ROOT, "%,d", wager);
        TableArt.shadowed(ui, val, shown, vx + (vw - val.width(shown)) / 2, ry + (rowH - val.lineHeight()) / 2,
                wager == 0 ? Theme.ITEM_DISABLED : TableArt.GOLD);
        if (TableArt.button(ui, "+1", sign, vx + vw + 6 * k, ry, 38 * k, rowH, Theme.BRASS, edit && wager < tokens, false)) wager += 1;
        if (TableArt.button(ui, "+5", sign, vx + vw + 48 * k, ry, 42 * k, rowH, Theme.BRASS, edit && wager < tokens, false)) wager += 5;
        if (TableArt.button(ui, "None", small, vx + vw + 96 * k, ry, 58 * k, rowH, Theme.BRASS, edit && wager > 0, false)) wager = 0;
        if (edit && ui.hover(px, ry, vx + vw + 154 * k - px, rowH) && ui.input().scroll() != 0) {
            wager += Math.round(ui.input().scroll());
            ui.input().consumeScroll();
        }
        wager = Math.max(0, Math.min(Math.min(tokens, Tokens.MAX_WAGER), wager));
        if (edit && me.wager() != wager && sent != wager) {
            s.wager(wager);
            sent = wager;
        }
        // --- what it brings, and the other end
        float ly = ry + rowH + 10 * k;
        Reward win = Rewards.STANDARD.reward(1, 2, wager);
        String brings = them == null ? "You have " + Tokens.count(tokens, "token") + ".  Wagers are for a game with"
                + " someone at the other end."
                : (win.any() ? "Win: " + Tokens.count(win.tokens(), "token") + " and " + Tokens.count(win.tickets(), "ticket")
                + "  ·  lose: the wager" : "No wager, no reward: a game for fun") + "  ·  you have "
                + Tokens.count(tokens, "token");
        ui.text(small, Neon.fit(ui, brings, w - 300 * k), cx, ly, Theme.HINT);
        if (them != null) {
            Session.Person p = s.person(them.id());
            String other = (p == null ? "The other end" : p.name) + (them.wager() > 0 ? " wagers "
                    + Tokens.count(them.wager(), "token") : " wagers nothing") + "  ·  "
                    + (them.ready() ? "ready" : "not ready yet");
            ui.text(small, Neon.fit(ui, other, w - 300 * k), cx, ly + small.lineHeight() + 4 * k,
                    them.ready() ? Theme.OK : Theme.ITEM_DISABLED);
        }
        // --- Ready
        float bw = 230 * k, bh = 50 * k, bx = x + w - bw - 18 * k, by = y + (h - bh) / 2;
        boolean ready = me.ready();
        String r = ready ? "Not ready" : phase == Match.Phase.RESULTS ? "Rematch" : them == null ? "Ready" : "Ready";
        boolean pressed = TableArt.button(ui, r, big, bx, by, bw, bh, ready ? Theme.BRASS_LIGHT : TableArt.GOLD,
                phase != Match.Phase.PLAYING, !ready && them != null);
        if (!ready && them == null) {
            ui.text(tiny, "A game starts with both ends ready", bx + (bw - tiny.width("A game starts with both ends ready")) / 2,
                    by + bh + 3 * k, Theme.withAlpha(Theme.HINT, 0.7f));
        }
        if (pressed || !Field.anyTyping() && ui.input().pressed(Action.JUMP) && phase != Match.Phase.PLAYING) {
            ui.input().consume(Action.JUMP);
            s.ready(!ready);
            Sounds.play(SoundKeys.ui(ready ? "back" : "select"));
        }
    }

    /** In a game: what to press, quietly along the foot. */
    private void hints(boolean playing, Layout at) {
        Input in = ui.input();
        Font tiny = TableArt.font(ui, Math.round(11 * at.k), false);
        String h = in.usingPad()
                ? "Left stick: your mallet (let go: back in front of your goal)  ·  " + in.label(Action.PAUSE) + " menu"
                : "Move the mouse: your mallet  ·  " + in.labels(Action.MOVE_FORWARD, Action.MOVE_LEFT, Action.MOVE_BACK,
                Action.MOVE_RIGHT) + " move it too  ·  Esc menu";
        h = Neon.fit(ui, h, at.w - 40);
        float hw = tiny.width(h), hy = at.h - 26 * at.k;
        TableArt.round(ui, (at.w - hw) / 2 - 12 * at.k, hy - 4 * at.k, hw + 24 * at.k, tiny.lineHeight() + 8 * at.k,
                9 * at.k, Theme.withAlpha(Theme.SOOT, 0.45f));
        ui.text(tiny, h, (at.w - hw) / 2, hy, Theme.withAlpha(Theme.HINT, 0.85f));
        top = hy - 8 * at.k;
    }

    /** {@code --open=hockey+play}: a wager of ten and ready, once someone is at the other end. */
    private void autoReady(Session s, Session.Cabinet c, Protocol.Seat me, Protocol.Seat them, Match.Phase phase) {
        if (them == null || me.ready() || phase == Match.Phase.PLAYING || phase == Match.Phase.COUNTDOWN) return;
        if (opened < autoAt) return;
        autoAt = opened + 1.5;
        long tokens = s.wallet() == null ? 0 : s.wallet().tokens();
        wager = Math.min(10, tokens);
        s.wager(wager);
        sent = wager;
        s.ready(true);
    }

    private static float[] rgba(float[] c) {
        return new float[]{c[0], c[1], c[2], 1};
    }
}
