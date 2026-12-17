package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.casino.Reels;
import com.larsons.game.casino.Slots;
import com.larsons.game.gfx.Font;
import com.larsons.game.input.Action;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * Sitting at one of the casino's slot machines: drawn over the casino while
 * the player sits there, the machine itself in sight - its reels turning and
 * landing on it ({@link SlotProps}) - and everything else round it, as at a
 * real machine ({@link TableArt}, {@link SlotArt}):
 *
 * <ul>
 *   <li><b>Over the reels</b>, the lines played, a moment, as they are picked
 *       (each in its colour, as the tabs on the bezel have them); once the
 *       reels land, each line that pays lit through its symbols with what it
 *       won at its end, and under the window the win - large, and larger
 *       still for a big one. A big win waiting on the last reel lights it up
 *       as it turns on.</li>
 *   <li><b>Along the foot, the machine's deck.</b> Its meters - TOKENS, BET
 *       (a line's bet times the lines) and WIN; the line's bet (from the
 *       machine's least to its most) and the lines (one to five); Max bet,
 *       Auto (ten spins by themselves) and the pays; and the big Spin button
 *       (or the jump key).</li>
 *   <li><b>Along the top</b>, the last spins, the newest first, and how the
 *       sitting has gone; at the top right, the machine's name and its bets,
 *       and Get up.</li>
 *   <li><b>At the screen's edges</b>, whoever plays the machines beside it:
 *       their name, and what they win popping up beside it.</li>
 * </ul>
 *
 * A spin's tokens are taken as the handle is pulled; what it pays comes back
 * as the reels land: every line played that pays, its pay times the line's
 * bet (the host's, the same as worked out here from where the reels stop).
 */
final class SlotPanel {

    /** A line paying at least this many times its bet is a big win (the last reel turns longer for it). */
    private static final int BIG = Reels.TEASE_PAYS, JACKPOT = 500;
    /** How many spins Auto plays; how long it waits after a spin (longer after a win). */
    private static final int AUTO = 10;
    private static final double AUTO_GAP = 0.9, AUTO_WIN = 2.2;
    /** How long a big win's banner stays over the reels (seconds) before it goes down under them. */
    private static final double BIG_TIME = 3.4;

    private final Arcade arcade;
    private final Ui ui;
    /** The machine: its id, and its name until the host says it. */
    final String machine;
    private final String label;
    private final SlotProps props;
    private double opened;
    /** Where the toasts go: above the deck (and the win under the reels). */
    private float top;
    /** The line's bet and the lines picked (-1: not yet known: what the machine says to start with). */
    private long lineBet = -1;
    private int lines = Reels.LINES;
    /** When the lines or the bet last changed (the panel's clock): the lines show over the reels a moment. */
    private double linesAt = -10;
    private int linesHover = -1;
    /** The pays up over the reels. */
    private boolean paysUp;
    /** Auto: spins left (0: off; -1: on till stopped, for --open=slots+play), and when the next may go. */
    private int auto;
    private double autoAt;
    /** Esc while the reels turn: the lobby's menu, not up from the machine ({@link #takeMenu}). */
    private boolean menu;
    /** The spin last seen; whether its landing has been taken in; the reels heard stopping. */
    private int spinSeen = Integer.MIN_VALUE, stopsHeard;
    private boolean landedSeen = true;
    /** The last spin: when it landed (the panel's clock), its bet, what paid, what it won, its best line's times. */
    private double landedAt = -10;
    private long lastStaked, lastWon;
    private List<Reels.Win> lastWins = List.of();
    private int lastBest;
    /** This sitting: its spins, what they took and what came back; each spin's result, the newest first. */
    private int spins;
    private long staked, won;
    private final List<long[]> history = new ArrayList<>();
    /** Coins flying up off a big win: x, y, speed across and up, turn, size. */
    private final List<double[]> coins = new ArrayList<>();
    private final Random scatter = new Random(7);
    /** The players a badge is drawn for (the lobby leaves the names over their heads to the panel). */
    private final Set<Integer> badged = new HashSet<>();
    /** The neighbours' machines: the spin last seen there, and what popped up beside them (and when). */
    private final Map<String, Integer> nearSpin = new HashMap<>();
    private final Map<String, String> popped = new HashMap<>();
    private final Map<String, Double> poppedAt = new HashMap<>();
    /** Where the plaque (top right) and the last spins (top middle) were drawn: the badges keep clear of them. */
    private float plaqueX = Float.MAX_VALUE, plaqueH;

    SlotPanel(Arcade arcade, String machine, String label, SlotProps props) {
        this.arcade = arcade;
        this.ui = arcade.ui();
        this.machine = machine;
        this.label = label;
        this.props = props;
    }

    /** Where the toasts go: above the deck. */
    float top() {
        return top;
    }

    /** Where the deck's top is (the lobby's chat stands on it). */
    float deckTop() {
        return Layout.of(ui).deckY;
    }

    /** Whether the panel draws {@code player}'s name (a badge at the screen's edge): the lobby leaves it out then. */
    boolean drawsName(int player) {
        return badged.contains(player);
    }

    /** Whether Esc asked for the lobby's menu since last asked (it does while the player's reels turn). */
    boolean takeMenu() {
        boolean m = menu;
        menu = false;
        return m;
    }

    /** Spins by themselves, one after another, till the player stops them ({@code --open=slots+play}). */
    void autoPlay() {
        auto = -1;
        autoAt = 1.5;
    }

    // ------------------------------------------------------------------ where things go

    /** Where the deck goes on a screen this size ({@code k}: how much larger than at 1280 x 720). */
    private record Layout(float k, float w, float h, float deckX, float deckY, float deckW, float deckH) {

        /** The deck's width and height at 1280 x 720 (its parts, as {@link #deck} lays them out). */
        static final float WIDE = 14 + 380 + 18 + 244 + 18 + 104 + 16 + 98 + 14, HIGH = 122;

        static Layout of(Ui ui) {
            float w = ui.width(), h = ui.height();
            float k = Math.max(0.8f, Math.min(2f, Math.min(w / 1280f, h / 720f)));
            k = Math.min(k, (w - 24) / WIDE);
            float dw = WIDE * k, dh = HIGH * k;
            return new Layout(k, w, h, (w - dw) / 2, h - dh - 12 * k, dw, dh);
        }
    }

    // ------------------------------------------------------------------ the frame

    /** Draw it, and handle what is pressed; false once the player has got up (or was never sat down). */
    boolean draw(Session s, double dt) {
        opened += dt;
        Session.Slot slot = s.slot(machine);
        Protocol.SlotState st = slot == null ? null : slot.state();
        boolean mine = st != null && st.playedBy(s.myId());
        if (!mine && opened > 3) return false;     // (the host never sat them, or stood them up: it says why)
        Layout at = Layout.of(ui);
        top = at.deckY;
        badged.clear();
        ReelMotion motion = props.motion(machine);
        World world = s.world();
        World.Usable u = world == null ? null : world.usable(machine);
        if (mine) {
            if (lineBet < 0) {
                lineBet = Betting.clamp(st.lineBet(), st.least(), st.most());
                lines = Math.max(1, Math.min(Reels.LINES, st.lines()));
            }
            follow(st, motion);
        }
        if (mine && u != null && motion != null) overReels(st, u, motion, at);
        if (st != null && u != null) neighbours(s, st, u, at);
        boolean up = plaque(st, mine, at);
        board(at);
        if (mine) {
            deck(s, slot, st, motion, at);
            if (paysUp) pays(st, at);
        } else {
            TableArt.centred(ui, TableArt.font(ui, Math.round(22 * at.k), true), "Sitting down...", at.w / 2,
                    at.h * 0.45f, Theme.TITLE);
        }
        coins(dt, at);
        boolean turning = st != null && (st.phase() == Slots.Phase.SPINNING.ordinal()
                || motion != null && motion.spin() == st.spin() && !motion.landed());
        if (up) {
            s.leaveTable(machine);
            Sounds.play(SoundKeys.ui("back"));
            return false;
        }
        // Esc: the pays put away; up from the machine; while the reels turn, the lobby's menu (they land all the same)
        boolean esc = !Field.anyTyping() && (ui.input().pressed(GLFW_KEY_ESCAPE) || ui.input().pressed(Action.PAUSE));
        if (esc) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            ui.input().consume(Action.PAUSE);
            if (paysUp) {
                paysUp = false;
                Sounds.play(SoundKeys.ui("close"), 0.7);
            } else if (turning) {
                menu = true;
            } else {
                s.leaveTable(machine);
                Sounds.play(SoundKeys.ui("back"));
                return false;
            }
        }
        return true;
    }

    /** A new spin seen, each reel heard stopping, and the spin taken in as its reels land: what it won. */
    private void follow(Protocol.SlotState st, ReelMotion motion) {
        if (spinSeen == Integer.MIN_VALUE) {
            spinSeen = st.spin();             // (a spin from before the player sat down: not theirs)
            stopsHeard = Reels.REELS;
        }
        if (st.spin() != spinSeen) {
            spinSeen = st.spin();
            landedSeen = false;
            stopsHeard = 0;
            lastStaked = st.lineBet() * st.lines();
            lastWins = List.of();
            lastWon = 0;
            lastBest = 0;
            paysUp = false;
            linesAt = -10;
            Sounds.play(SoundKeys.ui("round_start"), 0.55);
        }
        if (motion == null || motion.spin() != st.spin()) return;
        for (int r = stopsHeard; r < Reels.REELS && motion.stopped(r); r++) {
            Sounds.play(SoundKeys.ui("click"), 0.75);
            stopsHeard = r + 1;
        }
        if (!landedSeen && motion.landed()) {
            landedSeen = true;
            landedAt = opened;
            lastWins = Reels.wins(motion.theme(), motion.stops(), motion.lines());
            lastWon = Reels.paid(lastWins, motion.lineBet());
            lastBest = 0;
            for (Reels.Win w : lastWins) lastBest = Math.max(lastBest, w.times());
            spins++;
            staked += lastStaked;
            won += lastWon;
            history.add(0, new long[]{lastWon - lastStaked, lastWon});
            if (history.size() > 12) history.remove(history.size() - 1);
            if (lastWon > 0) Sounds.play(SoundKeys.ui("shop_sell"), lastBest >= BIG ? 1 : 0.8);
            if (lastBest >= BIG) {
                Layout at = Layout.of(ui);
                burst(at.w / 2, at.h * 0.62f, lastBest >= JACKPOT ? 90 : 45, at.k);
                if (auto > 0) auto = 0;            // (a big win stops Auto: there to be seen)
            }
            autoAt = opened + (lastWon > 0 ? AUTO_WIN : AUTO_GAP);
        }
    }

    // ------------------------------------------------------------------ over the reels

    /** Where {@code p} (in the casino) is on the screen (null: out of sight). */
    private float[] screen(double[] p, Layout at) {
        Stage stage = arcade.stage();
        double[] seen = stage.seen(p[0], p[1], p[2]);
        if (seen == null) return null;
        float[] q = stage.camera.project(seen[0], seen[1], seen[2], at.w, at.h);
        return q == null || q[2] > 1 ? null : q;
    }

    /**
     * The lines over the reels: those played, as they are picked; once the reels land, those that pay, lit
     * through their symbols, and the win under the window; the last reel lit while a big win waits on it.
     */
    private void overReels(Protocol.SlotState st, World.Usable u, ReelMotion motion, Layout at) {
        float k = at.k;
        // each symbol's middle in the window, and the box it fills, on the screen
        float[][][] mid = new float[Reels.REELS][Reels.ROWS][];
        float[][][] box = new float[Reels.REELS][Reels.ROWS][];
        SlotProps.Place place = SlotProps.place(u);
        for (int r = 0; r < Reels.REELS; r++) {
            for (int row = 0; row < Reels.ROWS; row++) {
                mid[r][row] = screen(SlotProps.cell(u, r, row), at);
                if (mid[r][row] == null) return;
                float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
                for (int c = 0; c < 4; c++) {
                    double a = (1 - row) * SlotProps.STEP + (c < 2 ? 0.5 : -0.5) * SlotProps.STEP * 0.94;
                    double x = SlotProps.REEL_X[r] + (c % 2 == 0 ? -0.5 : 0.5) * SlotProps.OPEN_W * 0.94;
                    float[] q = screen(place.at(x, SlotProps.AXIS_Y + SlotProps.DRUM * Math.sin(a),
                            SlotProps.AXIS_Z + SlotProps.DRUM * Math.cos(a)), at);
                    if (q == null) return;
                    x0 = Math.min(x0, q[0]);
                    y0 = Math.min(y0, q[1]);
                    x1 = Math.max(x1, q[0]);
                    y1 = Math.max(y1, q[1]);
                }
                box[r][row] = new float[]{x0, y0, x1 - x0, y1 - y0};
            }
        }
        float[] foot = screen(place.at(0, SlotProps.OPEN_Y0, SlotProps.BEZEL_Z), at);
        float[] head = screen(place.at(0, SlotProps.OPEN_Y1, SlotProps.BEZEL_Z), at);
        // each line's number tabs on the bezel, either side
        float[][][] tabs = new float[Reels.LINES][2][];
        for (int l = 0; l < Reels.LINES; l++) {
            for (int side = 0; side < 2; side++) {
                tabs[l][side] = screen(SlotProps.tab(u, l, side == 0 ? -1 : 1), at);
                if (tabs[l][side] == null) return;
            }
        }
        boolean ours = motion.spin() == st.spin() && motion.spin() == spinSeen;
        // a big win waiting on the last reel: its opening lit up as it turns on
        if (ours && motion.teased() && motion.stopped(1) && !motion.stopped(2)) {
            float[] a = screen(SlotProps.opening(u, 2, -1, true), at), b = screen(SlotProps.opening(u, 2, 1, false), at);
            if (a != null && b != null) {
                float pulse = 0.55f + 0.45f * (float) Math.abs(Math.sin(opened * 7));
                float x = a[0] - 3 * k, y = a[1] - 3 * k, w = b[0] - a[0] + 6 * k, h = b[1] - a[1] + 6 * k;
                TableArt.halo(ui, x - 6 * k, y - 6 * k, w + 12 * k, h + 12 * k, 16 * k,
                        Theme.withAlpha(TableArt.GOLD, 0.75f * pulse));
                ui.outline(x, y, w, h, Math.max(3, 4 * k), Theme.withAlpha(TableArt.GOLD, pulse));
            }
        }
        boolean landed = ours && motion.landed() && landedSeen;
        boolean turning = ours && !motion.landed();
        // the lines played, a moment, as they are picked (or while the pointer is on the lines' buttons)
        double since = opened - linesAt;
        int show = linesHover > 0 ? linesHover : lines;
        float fade = linesHover > 0 || paysUp ? 1 : (float) Math.max(0, Math.min(1, (1.9 - since) / 0.5));
        if (!turning && fade > 0 && !(landed && !lastWins.isEmpty() && opened - landedAt < 5)) {
            for (int l = show - 1; l >= 0; l--) lineOver(l, mid, tabs, 4 * k, 9 * k, 0.9f * fade, k);
        }
        if (landed && !lastWins.isEmpty()) {
            // the lines that pay: each lit through its symbols (those it counts lit round), what it won at its end
            double age = opened - landedAt;
            float pulse = 0.78f + 0.22f * (float) Math.sin(opened * 5);
            float a = (float) Math.min(1, age / 0.2) * (age < 6 ? 1 : 0.55f);
            Reels.Theme theme = motion.theme();
            for (Reels.Win w : lastWins) {
                Reels.Pay pay = theme.pays().get(w.pay());
                float[] c = SlotArt.line(w.line());
                for (int r = 0; r < pay.count(); r++) {
                    float[] b = box[r][Reels.row(w.line(), r)];
                    TableArt.halo(ui, b[0] - 3 * k, b[1] - 3 * k, b[2] + 6 * k, b[3] + 6 * k, 9 * k,
                            Theme.withAlpha(c, 0.4f * a * pulse));
                    ui.outline(b[0], b[1], b[2], b[3], Math.max(2, 3 * k), Theme.withAlpha(c, a));
                }
            }
            for (Reels.Win w : lastWins) {
                float[] end = lineOver(w.line(), mid, tabs, 5 * k, 14 * k, a * pulse, k);
                String t = "+" + String.format(Locale.ROOT, "%,d", w.times() * motion.lineBet());
                Font f = TableArt.font(ui, Math.round(14 * k), true);
                float pw = f.width(t) + 16 * k, ph = f.lineHeight() + 6 * k;
                float px = end[0] + 16 * k, py = end[1] - ph / 2;
                float[] c = SlotArt.line(w.line());
                TableArt.shadow(ui, px, py + 2, pw, ph, 6 * k, Theme.withAlpha(Theme.SOOT, 0.55f * a));
                TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(c, 0.95f * a));
                ui.text(f, t, px + 8 * k, py + 3 * k, Theme.withAlpha(c[0] + c[1] + c[2] > 1.7f ? Theme.SOOT : Theme.TITLE, a));
            }
        }
        if (landed && foot != null) banner(motion, foot, head, at);
    }

    /**
     * Line {@code line} over the reels, from its number tab on the bezel's left through its symbols' middles to
     * its tab on the right: {@code t} thick in its colour, a glow {@code glow} round it, its tabs lit. Where it
     * ends on the right.
     */
    private float[] lineOver(int line, float[][][] mid, float[][][] tabs, float t, float glow, float alpha, float k) {
        float[] pts = new float[2 * (Reels.REELS + 2)];
        for (int r = 0; r < Reels.REELS; r++) {
            float[] p = mid[r][Reels.row(line, r)];
            pts[2 * (r + 1)] = p[0];
            pts[2 * (r + 1) + 1] = p[1];
        }
        int n = pts.length;
        float[] left = tabs[line][0], right = tabs[line][1];
        pts[0] = left[0];
        pts[1] = left[1];
        pts[n - 2] = right[0];
        pts[n - 1] = right[1];
        float[] c = SlotArt.line(line);
        // (its tabs lit, the line itself starting at their inner edges)
        float r = 11 * k;
        for (float[] tab : tabs[line]) {
            TableArt.halo(ui, tab[0] - r, tab[1] - r * 0.8f, 2 * r, r * 1.6f, 9 * k, Theme.withAlpha(c, 0.8f * alpha));
        }
        pts[0] += r * 0.9f;
        pts[n - 2] -= r * 0.9f;
        SlotArt.line(ui, pts, t, glow, c, alpha);
        return new float[]{right[0], right[1]};
    }

    /** Under the window, once the reels land with a win: the win, counting up, and what made it; a big one larger. */
    private void banner(ReelMotion motion, float[] foot, float[] head, Layout at) {
        if (lastWon <= 0) return;
        float k = at.k;
        double age = opened - landedAt;
        long shown = counted(age);
        Reels.Theme theme = motion.theme();
        Reels.Win best = null;
        for (Reels.Win w : lastWins) if (best == null || w.times() > best.times()) best = w;
        String what = lastWins.size() == 1 && best != null ? theme.pays().get(best.pay()).says() + "  ·  line "
                + (best.line() + 1) : lastWins.size() + " lines pay";
        String amount = String.format(Locale.ROOT, "%,d", shown);
        boolean big = lastBest >= BIG && age < BIG_TIME;
        float pop = (float) Math.min(1, age / 0.25);
        float pulse = 0.5f + 0.5f * (float) Math.sin(opened * 5);
        if (big) {
            // (a few seconds over the reels, then down under them, as any win, the lines it lit to be seen)
            float gone = (float) Math.max(0, Math.min(1, (BIG_TIME - age) / 0.4));
            if (gone < 1) {
                ui.turn(at.w / 2, (foot[1] + (head == null ? foot[1] : head[1])) / 2, 0, 0.6f + 0.4f * gone);
            }
            // the big one: over the reels themselves, its name large, the amount under it
            String title = lastBest >= JACKPOT ? "JACKPOT!" : "BIG WIN!";
            Font huge = TableArt.font(ui, Math.round(58 * k * (0.8f + 0.2f * pop)), true);
            Font mid = TableArt.font(ui, Math.round(40 * k), true);
            Font small = TableArt.font(ui, Math.round(15 * k), true);
            float cy = (foot[1] + (head == null ? foot[1] - 200 * k : head[1])) / 2;
            float bw = Math.max(huge.width(title), mid.width(amount)) + 70 * k;
            float bh = huge.lineHeight() + mid.lineHeight() + small.lineHeight() + 24 * k;
            float bx = at.w / 2 - bw / 2, by = cy - bh / 2;
            TableArt.shadow(ui, bx, by, bw, bh, 30 * k, Theme.withAlpha(TableArt.GOLD, 0.25f + 0.25f * pulse));
            TableArt.roundEdged(ui, bx, by, bw, bh, 22 * k, 2.5f * k, Theme.withAlpha(TableArt.GOLD, 0.95f),
                    Theme.rgb(40, 10, 30, 0.9f));
            TableArt.centred(ui, huge, title, at.w / 2, by + 8 * k, TableArt.mix(TableArt.GOLD, Theme.TITLE, 0.3f * pulse));
            TableArt.centred(ui, mid, amount, at.w / 2, by + 8 * k + huge.lineHeight(), TableArt.GOLD);
            TableArt.centred(ui, small, what, at.w / 2, by + 12 * k + huge.lineHeight() + mid.lineHeight(), Theme.HINT);
            ui.straight();
            return;
        }
        Font f = TableArt.font(ui, Math.round(30 * k * (0.85f + 0.15f * pop)), true);
        Font small = TableArt.font(ui, Math.round(13 * k), false);
        String t = "WIN  " + amount;
        float bw = Math.max(f.width(t), small.width(what)) + 44 * k, bh = f.lineHeight() + small.lineHeight() + 12 * k;
        float bx = at.w / 2 - bw / 2, by = Math.min(foot[1] + 10 * k, at.deckY - bh - 8 * k);
        TableArt.shadow(ui, bx, by + 3, bw, bh, 16 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.shadow(ui, bx, by, bw, bh, 14 * k, Theme.withAlpha(TableArt.GOLD, 0.18f + 0.12f * pulse));
        TableArt.roundEdged(ui, bx, by, bw, bh, bh / 2.6f, 2 * k, Theme.withAlpha(TableArt.GOLD, 0.85f),
                Theme.withAlpha(Theme.PANEL, 0.92f));
        TableArt.centred(ui, f, t, at.w / 2, by + 4 * k, TableArt.GOLD);
        TableArt.centred(ui, small, what, at.w / 2, by + 4 * k + f.lineHeight(), Theme.HINT);
    }

    /** The last spin's win as counted up {@code age} seconds after it landed (a big one takes longer). */
    private long counted(double age) {
        if (lastWon <= 0) return 0;
        double length = Math.min(2.6, 0.45 + Math.log10(Math.max(1, lastWon / (double) Math.max(1, lastStaked))) * 0.8);
        double f = Math.max(0, Math.min(1, age / length));
        return Math.round(lastWon * (1 - Math.pow(1 - f, 2)));
    }

    // ------------------------------------------------------------------ the top: the machine, the last spins

    /** The machine's name and bets, and Get up; true when Get up was pressed. */
    private boolean plaque(Protocol.SlotState st, boolean mine, Layout at) {
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(16 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String title = st == null ? label : st.label();
        String bets = st == null ? "" : st.least() + " to " + st.most() + " a line  ·  " + Reels.LINES + " lines";
        boolean turning = st != null && st.phase() == Slots.Phase.SPINNING.ordinal();
        String getUp = turning ? "Get up (reels land)" : "Get up";
        float bw = Math.max(86 * k, small.width(getUp) + 26 * k), bh = 30 * k;
        float icon = 26 * k;
        float tw = Math.max(name.width(title) + icon + 8 * k, small.width(bets));
        float pw = tw + bw + 44 * k, ph = 54 * k;
        float x = at.w - pw - 16 * k, y = 14 * k;
        plaqueX = x;
        plaqueH = y + ph;
        TableArt.shadow(ui, x, y + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, pw, ph, 12 * k, Theme.withAlpha(Theme.PANEL, 0.82f));
        TableArt.round(ui, x + 2, y + 2, pw - 4, ph * 0.4f, 10 * k, Theme.withAlpha(Theme.TITLE, 0.04f));
        float tx = x + 16 * k;
        if (st != null) {
            // (its theme's top symbol, in its colour's ring)
            Reels.Theme theme = Reels.theme(st.theme());
            float cx = tx + icon / 2, cy = y + 8 * k + name.lineHeight() / 2;
            TableArt.dot(ui, cx, cy, icon / 2 + 2 * k, SlotArt.theme(st.theme()));
            TableArt.dot(ui, cx, cy, icon / 2, SlotArt.IVORY);
            SlotArt.icon(ui, arcade.settings().assets, theme.headline(), cx, cy, icon * 0.7f, 1);
            tx += icon + 8 * k;
        }
        TableArt.shadowed(ui, name, title, tx, y + 8 * k, TableArt.GOLD);
        ui.text(small, bets, x + 16 * k, y + 10 * k + name.lineHeight(), Theme.HINT);
        return TableArt.button(ui, getUp, small, x + pw - bw - 12 * k, y + (ph - bh) / 2, bw, bh, Theme.BRASS_LIGHT,
                mine, false);
    }

    /** The last spins along the top, the newest first and largest, and how the sitting has gone. */
    private void board(Layout at) {
        float k = at.k;
        float x0 = Math.max(340 * Math.min(1, k), at.w * 0.27f), x1 = Math.min(plaqueX - 16 * k, at.w * 0.73f);
        Font small = TableArt.font(ui, Math.round(11 * k), false);
        Font num = TableArt.font(ui, Math.round(12 * k), true);
        Font big = TableArt.font(ui, Math.round(15 * k), true);
        long net = won - staked;
        String head = spins == 0 ? "No spins yet" : spins + (spins == 1 ? " spin" : " spins") + "  ·  "
                + (net > 0 ? "up " + String.format(Locale.ROOT, "%,d", net) : net < 0 ? "down "
                + String.format(Locale.ROOT, "%,d", -net) : "even");
        float gap = 6 * k, ph = 34 * k;
        List<String> texts = new ArrayList<>();
        List<Float> widths = new ArrayList<>();
        float room = x1 - x0 - small.width(head) - 44 * k;
        float used = 0;
        for (int i = 0; i < history.size(); i++) {
            long[] h = history.get(i);
            String t = h[1] > 0 ? "+" + String.format(Locale.ROOT, "%,d", h[1]) : "–";
            float tw = (i == 0 ? big : num).width(t) + (i == 0 ? 20 : 14) * k;
            if (used + tw + gap > room) break;
            texts.add(t);
            widths.add(tw);
            used += tw + gap;
        }
        float pw = 16 * k + small.width(head) + (texts.isEmpty() ? 0 : 12 * k + used - gap) + 16 * k;
        float x = Math.max(x0, (at.w - pw) / 2), y = 14 * k + (54 * k - ph) / 2;
        if (x + pw > x1) x = Math.max(x0, x1 - pw);
        TableArt.shadow(ui, x, y + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.45f));
        TableArt.round(ui, x, y, pw, ph, ph / 2, Theme.withAlpha(Theme.PANEL, 0.8f));
        float[] headColour = net > 0 ? TableArt.GOLD : Theme.HINT;
        ui.text(small, head, x + 16 * k, y + (ph - small.lineHeight()) / 2, spins == 0 ? Theme.HINT : headColour);
        float cx = x + 16 * k + small.width(head) + 12 * k;
        for (int i = 0; i < texts.size(); i++) {
            long[] h = history.get(i);
            float tw = widths.get(i), th = (i == 0 ? 24 : 20) * k;
            float py = y + (ph - th) / 2;
            boolean win = h[1] > 0;
            float[] fill = win ? (h[0] >= 0 ? TableArt.GOLD : Theme.rgb(150, 132, 98, 1)) : Theme.withAlpha(Theme.SOOT, 0.65f);
            if (i == 0) {
                float pulse = (float) Math.max(0, 1 - (opened - landedAt) / 2.5);
                if (win) TableArt.shadow(ui, cx, py, tw, th, 8 * k, Theme.withAlpha(TableArt.GOLD, 0.2f + 0.5f * pulse));
            }
            TableArt.pill(ui, cx, py, tw, th, fill);
            Font f = i == 0 ? big : num;
            ui.text(f, texts.get(i), cx + (tw - f.width(texts.get(i))) / 2, py + (th - f.lineHeight()) / 2,
                    win ? Theme.SOOT : Theme.ITEM_DISABLED);
            cx += tw + gap;
        }
    }

    // ------------------------------------------------------------------ the machines beside it

    /** Whoever plays the machines beside it: a badge at the screen's edge on their side, their wins popping up. */
    private void neighbours(Session s, Protocol.SlotState st, World.Usable u, Layout at) {
        float k = at.k;
        SlotProps.Place me = SlotProps.place(u);
        World world = s.world();
        List<Object[]> left = new ArrayList<>(), right = new ArrayList<>();
        for (Session.Slot other : s.slots().values()) {
            Protocol.SlotState o = other.state();
            if (o.id().equals(st.id())) continue;
            World.Usable ou = world.usable(o.id());
            if (ou == null) continue;
            SlotProps.Place p = SlotProps.place(ou);
            double dx = p.x() - me.x(), dz = p.z() - me.z();
            // (the machines either side in its row: facing as it does, a step or two along)
            if (Math.hypot(dx, dz) > 1.4 || Math.cos(p.yaw() - me.yaw()) < 0.9) continue;
            // a win there since last seen: it pops up
            Integer was = nearSpin.put(o.id(), o.spin());
            if (was != null && o.phase() == Slots.Phase.IDLE.ordinal() && o.won() > 0 && !popped.containsKey(o.id() + "#" + o.spin())) {
                popped.put(o.id() + "#" + o.spin(), "");
                popped.put(o.id(), "+" + String.format(Locale.ROOT, "%,d", o.won()));
                poppedAt.put(o.id(), opened);
            }
            if (o.player() == 0 || o.gone() || o.player() == s.myId()) continue;
            double side = dx * me.rx() + dz * me.rz();
            (side > 0 ? right : left).add(new Object[]{o, Math.abs(side)});
        }
        Font name = TableArt.font(ui, Math.round(14 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        for (int side = -1; side <= 1; side += 2) {
            List<Object[]> col = side < 0 ? left : right;
            col.sort((a, b) -> Double.compare((double) a[1], (double) b[1]));
            float y = side < 0 ? Math.max(96, at.h * 0.14f) : plaqueH + 14 * k;
            for (Object[] e : col) {
                Protocol.SlotState o = (Protocol.SlotState) e[0];
                Session.Person p = s.person(o.player());
                String who = p == null ? "Someone" : p.name;
                String plate = p == null ? null : Plates.of(p.look);
                float nameW = plate != null ? Plates.width(name, who) : name.width(who);
                float bw = Math.min(200 * k, Math.max(150 * k, nameW + 50 * k)), bh = 44 * k;
                float bx = side < 0 ? 26 * k : at.w - bw - 26 * k;
                badge(o, who, plate, bx, y, bw, bh, side, name, small, k);
                badged.add(o.player());
                pop(o.id(), bx, y, bw, bh, side, k);
                y += bh + 10 * k;
            }
        }
    }

    /** A neighbour's badge: their name, their machine's colour, what they are doing; an arrow toward them. */
    private void badge(Protocol.SlotState o, String who, String plate, float x, float y, float w, float h, int side,
                       Font name, Font small, float k) {
        boolean spinning = o.phase() == Slots.Phase.SPINNING.ordinal();
        boolean winner = !spinning && o.won() > 0 && o.played() > 0;
        TableArt.shadow(ui, x, y + 3, w, h, 9 * k, Theme.withAlpha(Theme.SOOT, 0.55f));
        if (winner) TableArt.shadow(ui, x - 2, y - 2, w + 4, h + 4, 14 * k, Theme.withAlpha(TableArt.GOLD, 0.45f));
        float[] colour = SlotArt.theme(o.theme());
        TableArt.roundEdged(ui, x, y, w, h, 11 * k, 1.5f, winner ? TableArt.GOLD : Theme.withAlpha(colour, 0.85f),
                Theme.withAlpha(Theme.PANEL, 0.86f));
        float cx = x + 17 * k, cy = y + h / 2;
        TableArt.dot(ui, cx, cy, 10 * k, colour);
        TableArt.dot(ui, cx, cy, 8 * k, SlotArt.IVORY);
        SlotArt.icon(ui, arcade.settings().assets, Reels.theme(o.theme()).headline(), cx, cy, 11 * k, 1);
        float tx = x + 32 * k, nameW = w - (tx - x) - 10 * k;
        if (plate != null) {
            String n = Ui.fit(name, who, nameW - 16);
            Plates.draw(ui, name, n, plate, tx - 2, y + 4 * k, Plates.width(name, n), name.lineHeight() + 4, 1, Theme.TITLE);
        } else {
            ui.text(name, Ui.fit(name, who, nameW), tx, y + 5 * k, Theme.TITLE);
        }
        String what = spinning ? "spinning..." : winner ? "won " + String.format(Locale.ROOT, "%,d", o.won())
                : o.played() > 0 ? "playing" : "sitting down";
        ui.text(small, Ui.fit(small, what, nameW), tx, y + h - small.lineHeight() - 5 * k,
                spinning ? Theme.ITEM_SELECTED : winner ? TableArt.GOLD : Theme.HINT);
        String arrow = side < 0 ? "◀" : "▶";
        float r = 9 * k, ax = side < 0 ? x - r - 4 * k : x + w + r + 4 * k;
        TableArt.dot(ui, ax, cy, r, Theme.withAlpha(Theme.PANEL, 0.85f));
        ui.text(small, arrow, ax - small.width(arrow) / 2 + (side < 0 ? -1 : 1), cy - small.lineHeight() / 2,
                Theme.withAlpha(Theme.HINT, 0.9f));
    }

    /** What a neighbour just won, rising and fading beside their badge. */
    private void pop(String id, float x, float y, float w, float h, int side, float k) {
        Double when = poppedAt.get(id);
        String said = popped.get(id);
        if (when == null || said == null || said.isEmpty()) return;
        double age = opened - when;
        if (age >= 2.6) return;
        float rise = (float) Math.min(1, age / 0.25);
        float fade = (float) Math.max(0, Math.min(1, (2.6 - age) / 0.6));
        Font f = TableArt.font(ui, Math.round(15 * k), true);
        float pw = f.width(said) + 22 * k, ph = f.lineHeight() + 10 * k;
        float px = side < 0 ? x + w + 12 * k + 8 * k * rise : x - pw - 12 * k - 8 * k * rise;
        float py = y + (h - ph) / 2;
        TableArt.shadow(ui, px, py + 2, pw, ph, 8 * k, Theme.withAlpha(Theme.SOOT, 0.5f * fade));
        TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(TableArt.GOLD, 0.95f * fade));
        ui.text(f, said, px + 11 * k, py + 5 * k, Theme.withAlpha(Theme.SOOT, fade));
    }

    // ------------------------------------------------------------------ the deck

    /** The machine's deck along the foot: its meters, the bet and the lines, Max bet, Auto, the pays, Spin. */
    private void deck(Session s, Session.Slot slot, Protocol.SlotState st, ReelMotion motion, Layout at) {
        float k = at.k;
        float x = at.deckX, y = at.deckY, w = at.deckW, h = at.deckH;
        Path assets = arcade.settings().assets;
        lineBet = Betting.clamp(lineBet, st.least(), st.most());
        long cost = lineBet * lines;
        boolean hostIdle = st.phase() == Slots.Phase.IDLE.ordinal();
        boolean ours = motion != null && motion.spin() == st.spin();
        boolean settled = motion == null || !ours || motion.landed();
        boolean asking = s.slotAsking(machine);
        boolean ready = hostIdle && settled && !asking;
        // (the tokens: as the host has them, the last win counting up into them)
        double age = opened - landedAt;
        long shownWin = landedSeen && ours ? counted(age) : 0;
        long tokens = st.tokens();
        if (landedSeen && ours && lastWon > 0) tokens = hostIdle ? tokens - (lastWon - shownWin) : tokens + shownWin;
        boolean afford = st.tokens() >= cost;
        // the deck itself: lacquer, gilt along its edge, lit along its top
        TableArt.shadow(ui, x, y + 4, w, h, 16 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.roundEdged(ui, x, y, w, h, 18 * k, 1.5f * k, Theme.withAlpha(TableArt.GOLD, 0.55f),
                Theme.withAlpha(Theme.PANEL, 0.9f));
        TableArt.round(ui, x + 3, y + 3, w - 6, Math.min(h * 0.3f, 34 * k), 15 * k, Theme.withAlpha(Theme.TITLE, 0.035f));
        float cx = x + 14 * k, cy = y + 12 * k;
        // --- the meters: TOKENS, BET, WIN
        float mh = 60 * k;
        float[] win = lastWon > 0 && landedSeen && ours ? TableArt.GOLD : Theme.ITEM_SELECTED;
        float winLit = lastWon > 0 && landedSeen && ours ? (float) Math.max(0.25, 1 - age / 3) : 0;
        SlotArt.meter(ui, "TOKENS", String.format(Locale.ROOT, "%,d", Math.max(0, tokens)), cx, cy, 138 * k, mh, k,
                afford ? Theme.ITEM_SELECTED : Theme.WARNING, 0);
        SlotArt.meter(ui, "BET", String.format(Locale.ROOT, "%,d", cost), cx + 146 * k, cy, 96 * k, mh, k,
                Theme.ITEM_SELECTED, 0);
        SlotArt.meter(ui, "WIN", landedSeen && ours ? String.format(Locale.ROOT, "%,d", shownWin) : "",
                cx + 250 * k, cy, 130 * k, mh, k, win, winLit);
        // --- under them, how it stands
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String status;
        float[] sc;
        if (!ours || !settled || asking) {
            status = ours && motion.teased() && motion.stopped(1) && !settled ? "Come on, come on..."
                    : asking || !hostIdle || ours && !settled ? (auto != 0 ? "Auto: good luck!" : "Good luck!")
                    : "Pick a bet and spin";
            sc = ours && motion.teased() && !settled ? TableArt.GOLD : Theme.HINT;
        } else if (!afford) {
            status = st.tokens() < st.least() ? "You're out of tokens" : "This spin takes " + cost + ": you have "
                    + st.tokens();
            sc = Theme.WARNING;
        } else if (spins > 0 && landedSeen && lastWon > 0) {
            status = lastWon > lastStaked ? "You won " + Tokens.count(lastWon - lastStaked, "token") + "!"
                    : Tokens.count(lastWon, "token") + " back of " + lastStaked;
            sc = lastWon > lastStaked ? TableArt.GOLD : Theme.ITEM_SELECTED;
        } else if (spins > 0) {
            status = "Not this time";
            sc = Theme.HINT;
        } else {
            status = lines + (lines == 1 ? " line" : " lines") + " × " + lineBet + " = " + cost + " a spin";
            sc = Theme.HINT;
        }
        ui.text(small, Ui.fit(small, status, 380 * k), cx + (380 * k - Math.min(380 * k, small.width(status))) / 2,
                cy + mh + 10 * k, sc);
        // --- the line's bet, and the lines
        float bx = cx + 380 * k + 18 * k;
        Font tiny = TableArt.font(ui, Math.round(10 * k), true);
        Font sign = TableArt.font(ui, Math.round(19 * k), true);
        Font val = TableArt.font(ui, Math.round(20 * k), true);
        float rowH = 32 * k, lw = 62 * k;
        float ry = y + 16 * k;
        ui.text(tiny, "LINE BET", bx, ry + (rowH - tiny.lineHeight()) / 2, Theme.HINT);
        float px = bx + lw + 8 * k;
        long step = st.least();
        boolean can = ready && auto == 0;
        if (TableArt.button(ui, "–", sign, px, ry, 32 * k, rowH, Theme.BRASS, can && lineBet > st.least(), false)) {
            lineBet = Betting.clamp(lineBet - step, st.least(), st.most());
            linesAt = opened;
            Sounds.play(SoundKeys.ui("click"), 0.6);
        }
        float vx = px + 38 * k, vw = 70 * k;
        TableArt.roundEdged(ui, vx, ry, vw, rowH, 8 * k, 1.5f, Theme.withAlpha(TableArt.GOLD, 0.5f),
                Theme.rgb(14, 8, 18, 0.94f));
        String bet = String.format(Locale.ROOT, "%,d", lineBet);
        TableArt.shadowed(ui, val, bet, vx + (vw - val.width(bet)) / 2, ry + (rowH - val.lineHeight()) / 2, TableArt.GOLD);
        if (TableArt.button(ui, "+", sign, vx + vw + 6 * k, ry, 32 * k, rowH, Theme.BRASS, can && lineBet < st.most(),
                false)) {
            lineBet = Betting.clamp(lineBet + step, st.least(), st.most());
            linesAt = opened;
            Sounds.play(SoundKeys.ui("click"), 0.6);
        }
        if (can && ui.hover(bx, ry, 244 * k, rowH) && ui.input().scroll() != 0) {
            lineBet = Betting.clamp(lineBet + Math.round(ui.input().scroll()) * step, st.least(), st.most());
            linesAt = opened;
            ui.input().consumeScroll();
        }
        ry += rowH + 14 * k;
        ui.text(tiny, "LINES", bx, ry + (rowH - tiny.lineHeight()) / 2, Theme.HINT);
        linesHover = -1;
        float d = 30 * k, dg = 6 * k;
        Font lf = TableArt.font(ui, Math.round(14 * k), true);
        for (int i = 0; i < Reels.LINES; i++) {
            float lx = bx + lw + 8 * k + i * (d + dg), ccx = lx + d / 2, ccy = ry + rowH / 2;
            boolean on = i < lines;
            boolean hot = can && ui.hover(lx, ry + (rowH - d) / 2, d, d);
            if (hot) linesHover = i + 1;
            float[] c = SlotArt.line(i);
            TableArt.dot(ui, ccx, ccy + 1.5f * k, d / 2, Theme.withAlpha(Theme.SOOT, 0.6f));
            TableArt.dot(ui, ccx, ccy, d / 2, on ? Theme.withAlpha(c, can ? 1 : 0.6f) : Theme.withAlpha(c, hot ? 0.45f : 0.2f));
            if (on) TableArt.dot(ui, ccx - d * 0.12f, ccy - d * 0.16f, d * 0.22f, Theme.withAlpha(Theme.TITLE, 0.25f));
            if (hot) TableArt.halo(ui, lx, ry + (rowH - d) / 2, d, d, 8 * k, Theme.withAlpha(c, 0.6f));
            String n = String.valueOf(i + 1);
            ui.text(lf, n, ccx - lf.width(n) / 2, ccy - lf.lineHeight() / 2, on ? Theme.SOOT : Theme.ITEM_DISABLED);
            if (hot && ui.clicked(lx, ry + (rowH - d) / 2, d, d)) {
                lines = i + 1;
                linesAt = opened;
                Sounds.play(SoundKeys.ui("click"), 0.6);
            }
        }
        String reach = step + " to " + st.most() + " a line";
        ui.text(small, reach, bx + lw + 8 * k, ry + rowH + 7 * k, Theme.withAlpha(Theme.HINT, 0.8f));
        // --- Max bet, Auto, the pays
        float colX = bx + 244 * k + 18 * k, colW = 104 * k, bh = 30 * k, gap = (h - 20 * k - 3 * bh) / 2;
        float by = y + 10 * k;
        if (TableArt.button(ui, "Max bet", small, colX, by, colW, bh, Theme.BRASS_LIGHT,
                can && (lineBet < st.most() || lines < Reels.LINES), false)) {
            lineBet = st.most();
            lines = Reels.LINES;
            linesAt = opened;
            Sounds.play(SoundKeys.ui("select"), 0.7);
        }
        by += bh + gap;
        String autoLabel = auto > 0 ? "Stop (" + auto + ")" : auto < 0 ? "Stop auto" : "Auto ×" + AUTO;
        if (TableArt.button(ui, autoLabel, small, colX, by, colW, bh, auto != 0 ? Theme.OK : Theme.BRASS_LIGHT,
                auto != 0 || afford, auto != 0)) {
            if (auto != 0) {
                auto = 0;
                Sounds.play(SoundKeys.ui("back"), 0.7);
            } else {
                auto = AUTO;
                autoAt = opened;
                Sounds.play(SoundKeys.ui("select"), 0.7);
            }
        }
        by += bh + gap;
        if (TableArt.button(ui, paysUp ? "Hide pays" : "Pays", small, colX, by, colW, bh, Theme.BRASS_LIGHT, true, paysUp)) {
            paysUp = !paysUp;
            Sounds.play(SoundKeys.ui(paysUp ? "open" : "close"), 0.7);
        }
        // --- Spin: the big button (or the jump key)
        float sd = 98 * k, sx = colX + colW + 16 * k, sy = y + (h - sd) / 2;
        boolean spinOk = ready && afford;
        boolean stop = auto != 0;
        boolean pressed = spinButton(sx, sy, sd, stop ? "STOP" : "SPIN", spinOk || stop, stop, k);
        boolean key = !Field.anyTyping() && !paysUp && (ui.input().pressed(Action.JUMP));
        if (key) ui.input().consume(Action.JUMP);
        if (pressed || key && (spinOk || stop)) {
            if (stop) {
                auto = 0;
                Sounds.play(SoundKeys.ui("back"), 0.7);
            } else {
                spin(s);
            }
        } else if (key && !spinOk && ready && !afford) {
            arcade.toast("This spin takes " + Tokens.count(cost, "token") + ": lower the bet or the lines.",
                    Theme.BRASS_LIGHT);
        }
        // --- Auto: the next spin once the last has landed (and a moment to see it), while the tokens last
        if (auto != 0 && ready && opened >= autoAt) {
            if (!afford) {
                auto = 0;
                arcade.toast("Auto stopped: too few tokens for another spin.", Theme.BRASS_LIGHT);
            } else {
                spin(s);
                if (auto > 0) auto--;
            }
        }
    }

    /** Pull the handle: this line bet on these lines. */
    private void spin(Session s) {
        paysUp = false;
        s.slotSpin(machine, lineBet, lines);
        Sounds.play(SoundKeys.ui("select"), 0.8);
        autoAt = opened + 10;      // (till this spin has landed)
    }

    /** The big round Spin button, {@code d} across; true the frame it is clicked. */
    private boolean spinButton(float x, float y, float d, String text, boolean enabled, boolean stop, float k) {
        boolean hot = enabled && ui.hover(x, y, d, d);
        float cx = x + d / 2, cy = y + d / 2, r = d / 2;
        float pulse = enabled && !stop ? 0.45f + 0.35f * (float) Math.abs(Math.sin(opened * 2.6)) : 0;
        float[] rim = stop ? Theme.rgb(120, 20, 24, 1) : Theme.rgb(150, 96, 20, 1);
        float[] face = stop ? Theme.rgb(214, 46, 40, 1) : Theme.rgb(236, 176, 40, 1);
        float[] lit = stop ? Theme.rgb(255, 120, 96, 1) : Theme.rgb(255, 226, 120, 1);
        if (pulse > 0) TableArt.shadow(ui, x, y, d, d, 16 * k, Theme.withAlpha(TableArt.GOLD, pulse * 0.6f));
        TableArt.dot(ui, cx, cy + 3 * k, r, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.dot(ui, cx, cy, r, enabled ? rim : Theme.rgb(70, 56, 40, 1));
        float in = r - 5 * k;
        float press = hot && ui.input().mouseDown(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT) ? 1.5f * k : 0;
        TableArt.dot(ui, cx, cy + press, in, enabled ? (hot ? lit : face) : Theme.rgb(110, 96, 78, 1));
        TableArt.ellipse(ui, cx, cy - in * 0.42f + press, in * 0.7f, in * 0.38f, Theme.withAlpha(Theme.TITLE, enabled ? 0.22f : 0.08f));
        Font f = TableArt.font(ui, Math.round(24 * k), true);
        Font tiny = TableArt.font(ui, Math.round(10 * k), true);
        float[] tc = enabled ? (stop ? Theme.TITLE : Theme.rgb(70, 30, 6, 1)) : Theme.rgb(60, 50, 40, 1);
        ui.text(f, text, cx - f.width(text) / 2, cy - f.lineHeight() / 2 - 4 * k + press, tc);
        String keyName = ui.input().label(Action.JUMP);
        ui.text(tiny, keyName, cx - tiny.width(keyName) / 2, cy + f.lineHeight() / 2 - 2 * k + press,
                Theme.withAlpha(tc, 0.75f));
        return enabled && ui.clicked(x, y, d, d);
    }

    // ------------------------------------------------------------------ the pays

    /** The machine's pays, over the reels: each with its symbols and what it pays; the five lines; the return. */
    private void pays(Protocol.SlotState st, Layout at) {
        float k = at.k;
        Path assets = arcade.settings().assets;
        Reels.Theme theme = Reels.theme(st.theme());
        Font head = TableArt.font(ui, Math.round(20 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        Font times = TableArt.font(ui, Math.round(17 * k), true);
        Font tiny = TableArt.font(ui, Math.round(10 * k), true);
        int rows = (theme.pays().size() + 1) / 2;
        float rowH = 44 * k, pad = 18 * k;
        float w = Math.min(at.w - 40 * k, 700 * k);
        float linesH = 62 * k;
        float h = pad + head.lineHeight() + small.lineHeight() + 10 * k + rows * rowH + 12 * k + linesH + 10 * k
                + small.lineHeight() * 2 + pad;
        float x = (at.w - w) / 2, y = Math.max(plaqueH + 10 * k, (at.deckY - h) / 2);
        if (y + h > at.deckY - 8 * k) y = Math.max(8 * k, at.deckY - 8 * k - h);
        TableArt.shadow(ui, x, y + 5, w, h, 20 * k, Theme.withAlpha(Theme.SOOT, 0.7f));
        TableArt.roundEdged(ui, x, y, w, h, 18 * k, 2 * k, Theme.withAlpha(SlotArt.theme(st.theme()), 0.95f),
                Theme.rgb(22, 12, 26, 0.96f));
        float ty = y + pad;
        String title = theme.name() + "  ·  what pays";
        TableArt.shadowed(ui, head, title, x + pad, ty, TableArt.GOLD);
        String at1 = "times the line's bet  ·  at " + lineBet + " a line";
        ui.text(small, at1, x + w - pad - small.width(at1), ty + head.lineHeight() - small.lineHeight(), Theme.HINT);
        ty += head.lineHeight() + small.lineHeight() + 10 * k - small.lineHeight();
        ty += small.lineHeight();
        float colW = (w - 2 * pad - 14 * k) / 2, icon = 30 * k;
        List<Reels.Pay> list = theme.pays();
        for (int i = 0; i < list.size(); i++) {
            Reels.Pay p = list.get(i);
            float cx = x + pad + (i / rows) * (colW + 14 * k), cy = ty + (i % rows) * rowH;
            TableArt.round(ui, cx, cy + 2 * k, colW, rowH - 4 * k, 10 * k, Theme.withAlpha(Theme.TITLE, i % 2 == 0 ? 0.045f : 0.025f));
            float ix = cx + 8 * k;
            for (int r = 0; r < Reels.REELS; r++) {
                float bx = ix + r * (icon * 1.12f + 4 * k), bw = icon * 1.12f, by = cy + (rowH - icon) / 2;
                if (r < p.count()) {
                    TableArt.round(ui, bx, by, bw, icon, 5 * k, SlotArt.IVORY);
                    int sym = p.symbols()[p.symbols().length == 1 ? 0 : r % p.symbols().length];
                    SlotArt.icon(ui, assets, sym, bx + bw / 2, by + icon / 2, icon * 0.86f, 1);
                } else {
                    TableArt.round(ui, bx, by, bw, icon, 5 * k, Theme.withAlpha(Theme.TITLE, 0.08f));
                    ui.text(tiny, "ANY", bx + (bw - tiny.width("ANY")) / 2, by + (icon - tiny.lineHeight()) / 2,
                            Theme.ITEM_DISABLED);
                }
            }
            float tx = ix + 3 * (icon * 1.12f + 4 * k) + 6 * k;
            String says = p.symbols().length > 1 ? "any three bars" : p.says();
            ui.text(small, Ui.fit(small, says, cx + colW - tx - 66 * k), tx, cy + (rowH - small.lineHeight()) / 2, Theme.ITEM);
            String t = String.format(Locale.ROOT, "%,d×", p.times());
            float big = p.times() >= BIG ? 1 : 0;
            ui.text(times, t, cx + colW - 10 * k - times.width(t), cy + 5 * k, big > 0 ? TableArt.GOLD : Theme.TITLE);
            String now = "= " + String.format(Locale.ROOT, "%,d", p.times() * lineBet);
            ui.text(tiny, now, cx + colW - 10 * k - tiny.width(now), cy + rowH - tiny.lineHeight() - 6 * k, Theme.HINT);
        }
        ty += rows * rowH + 12 * k;
        // the five lines, each across a little window of three by three
        float gw = 13 * k, gx = x + pad, slotW = (w - 2 * pad) / Reels.LINES;
        for (int l = 0; l < Reels.LINES; l++) {
            float ox = gx + l * slotW + (slotW - 3 * gw - 34 * k) / 2, oy = ty + (linesH - 3 * gw) / 2;
            boolean played = l < lines;
            for (int r = 0; r < 3; r++) {
                for (int row = 0; row < 3; row++) {
                    ui.rect(ox + r * gw + 1, oy + row * gw + 1, gw - 2, gw - 2, Theme.withAlpha(SlotArt.IVORY, played ? 0.85f : 0.3f));
                }
            }
            float[] pts = new float[6];
            for (int r = 0; r < 3; r++) {
                pts[2 * r] = ox + r * gw + gw / 2;
                pts[2 * r + 1] = oy + Reels.row(l, r) * gw + gw / 2;
            }
            SlotArt.line(ui, pts, 3 * k, 0, SlotArt.line(l), played ? 1 : 0.35f);
            Font nf = TableArt.font(ui, Math.round(13 * k), true);
            String n = "Line " + (l + 1);
            ui.text(nf, n, ox + 3 * gw + 8 * k, oy + (3 * gw - nf.lineHeight()) / 2, played ? SlotArt.line(l) : Theme.ITEM_DISABLED);
        }
        ty += linesH + 10 * k;
        String a = "Wins count from the left reel, on the lines played; each line pays its best.";
        String b = String.format(Locale.ROOT, "Every stop is as likely as any other: about %.0f%% of what is bet comes back.",
                Reels.rtp(theme) * 100);
        TableArt.centred(ui, small, a, at.w / 2, ty, Theme.HINT);
        TableArt.centred(ui, small, b, at.w / 2, ty + small.lineHeight(), Theme.withAlpha(Theme.HINT, 0.8f));
        // (a click outside it puts it away)
        if (ui.input().mousePressed(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT) && !ui.hover(x, y, w, h)
                && !ui.hover(at.deckX, at.deckY, at.deckW, at.deckH)) {
            ui.input().consumeMouse(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT);
            paysUp = false;
        }
    }

    // ------------------------------------------------------------------ coins

    /** {@code n} coins flying up from {@code (x, y)} (a big win). */
    private void burst(float x, float y, int n, float k) {
        for (int i = 0; i < n; i++) {
            double a = -Math.PI / 2 + (scatter.nextDouble() - 0.5) * 2.2;
            double v = (380 + scatter.nextDouble() * 520) * k;
            coins.add(new double[]{x + (scatter.nextDouble() - 0.5) * 160 * k, y, Math.cos(a) * v, Math.sin(a) * v,
                    scatter.nextDouble() * 6, (7 + scatter.nextDouble() * 6) * k, scatter.nextDouble() * 0.5});
        }
    }

    /** The coins flying: up, over and down, turning as they go, gone off the foot of the screen. */
    private void coins(double dt, Layout at) {
        for (int i = coins.size() - 1; i >= 0; i--) {
            double[] c = coins.get(i);
            if (c[6] > 0) {
                c[6] -= dt;      // (a moment before it goes)
                continue;
            }
            c[0] += c[2] * dt;
            c[1] += c[3] * dt;
            c[3] += 1100 * at.k * dt;
            c[4] += dt * 9;
            if (c[1] > at.h + 30) {
                coins.remove(i);
                continue;
            }
            float r = (float) c[5], across = (float) Math.abs(Math.cos(c[4]));
            float x = (float) c[0], y = (float) c[1];
            TableArt.ellipse(ui, x, y, r * Math.max(0.12f, across), r, Theme.rgb(170, 110, 20, 1));
            TableArt.ellipse(ui, x, y, (r - 1.5f) * Math.max(0.1f, across), r - 1.5f, TableArt.GOLD);
            if (across > 0.5f) TableArt.dot(ui, x - r * 0.25f * across, y - r * 0.3f, r * 0.3f, Theme.withAlpha(Theme.TITLE, 0.5f));
        }
    }
}
