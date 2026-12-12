package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.casino.Roulette;
import com.larsons.game.casino.Spin;
import com.larsons.game.casino.Wheel;
import com.larsons.game.gfx.Font;
import com.larsons.game.lobby.PlayerState;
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
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT;

/**
 * Sitting at one of the casino's roulette tables: drawn over the casino while
 * the player sits there, the table itself in sight (its wheel turning, the
 * chips on its felt: {@link WheelProps}), and everything placed round it as it
 * would be at a real table ({@link TableArt}, {@link RouletteArt}):
 *
 * <ul>
 *   <li><b>The layout</b>, large along the foot of the screen: the felt's own
 *       layout to bet on. The pointer over it shows the bet it is on (a
 *       number, a split on a line, a corner, a street, red...), the numbers it
 *       covers lit and what it pays; a click puts the chosen amount down there,
 *       a right click takes it back up. Every player's chips lie on it in their
 *       stool's colour, as they do on the table.</li>
 *   <li><b>Over each other player's head</b>, where they sit (at the screen's
 *       edge while they are out of sight): their name in their chips' colour,
 *       their tokens, what they have down, done or not; each bet popping up over
 *       them as they make it, and at the end what they won.</li>
 *   <li><b>Bottom right, the betting.</b> The clock - which starts with the
 *       first chip down - and Need more time; the chip to bet with (a click on
 *       one, the slider or the amount typed in); Undo, Clear, the same bets
 *       again, Double; and Done (or Sit this spin out).</li>
 *   <li><b>The spin.</b> No more bets: the wheel comes up large where the
 *       betting was, the ball going round, dropping and settling in its
 *       pocket; then the number, large, and what the player won. The losing
 *       chips are swept away, the winners lit and paid.</li>
 *   <li><b>Along the top</b>, the last numbers, the newest first; at the top
 *       right, the table's name and its bets, and Get up.</li>
 * </ul>
 *
 * Tokens are bet straight from the player's own: each chip is taken as it
 * goes down and given back if it is taken up again (or the player gets up)
 * before the ball is spun; a winning bet is paid back with what it won as the
 * ball lands (the host says so in a toast).
 */
final class RoulettePanel {

    private final Arcade arcade;
    private final Ui ui;
    /** The table: its id, and its name until the host says it. */
    final String table;
    private final String label;
    private final WheelProps props;
    private double opened;
    /** Where the toasts go: above the layout and the betting. */
    private float top;
    /** The chip being bet with, the amount typed in, and whether it was being typed last frame. */
    private long amount = -1;
    private final Field typed = Field.digits("", 7);
    private boolean wasTyping;
    /** The player's chips put down this spin, in order (what Undo takes back), and which spin they are for. */
    private final List<long[]> placed = new ArrayList<>();
    private int placedSpin = Integer.MIN_VALUE;
    /** More time asked for (the spin and how many asks were left then): not asked twice. */
    private String moreFor = "";
    private int lastTick = -1;
    /** --open=roulette+play: bets put down by themselves each spin (a few of the usual ones), then Done. */
    private boolean autoPlay;
    private int autoSpin = Integer.MIN_VALUE, autoPut;
    private double autoAt = -1;
    /** Esc while bets ride: the lobby's menu, not up from the table ({@link #takeMenu}). */
    private boolean menu;
    /** The phase last frame and when it began (the panel's clock); the spin it was for. */
    private int phaseWas = -1, spinWas = Integer.MIN_VALUE;
    private double phaseAt;
    /** What each stool had down last frame, done or not, its asks for more time: what popped up over them. */
    private final Map<Integer, Map<Integer, Long>> lastBets = new HashMap<>();
    private final Map<Integer, Boolean> lastDone = new HashMap<>();
    private final Map<Integer, Integer> lastMore = new HashMap<>();
    private final Map<Integer, Integer> lastPlayer = new HashMap<>();
    private final Map<Integer, String> popped = new HashMap<>();
    private final Map<Integer, Double> poppedAt = new HashMap<>();
    private final Map<Integer, float[]> poppedTone = new HashMap<>();
    /** When each of the player's chips went down (the panel's clock), by spot: they drop in. */
    private final Map<Integer, Double> dropped = new HashMap<>();
    /** The players a badge is drawn for (the lobby leaves the names over their heads to the panel). */
    private final Set<Integer> badged = new HashSet<>();
    /** Where the plaque (top right) and the last numbers (top middle) were drawn: the badges keep clear of them. */
    private float plaqueX = Float.MAX_VALUE, plaqueH, boardX0, boardX1, boardH;
    /** The newest number last frame, and when it came. */
    private int newestWas = -2;
    private double newestAt = -10;
    /** How far up the big wheel has come (0: away, 1: up), for it to rise as the ball is spun. */
    private double wheelUp;

    RoulettePanel(Arcade arcade, String table, String label, WheelProps props) {
        this.arcade = arcade;
        this.ui = arcade.ui();
        this.table = table;
        this.label = label;
        this.props = props;
    }

    /** Where the toasts go: above the layout and the betting. */
    float top() {
        return top;
    }

    /** Whether the panel draws {@code player}'s name (a badge over their head): the lobby leaves it out then. */
    boolean drawsName(int player) {
        return badged.contains(player);
    }

    /** Whether Esc asked for the lobby's menu since last asked (it does while the player's bets ride a spin). */
    boolean takeMenu() {
        boolean m = menu;
        menu = false;
        return m;
    }

    /** Bets put down by themselves each spin, then Done ({@code --open=roulette+play}). */
    void autoPlay() {
        autoPlay = true;
    }

    /** Where the layout's top is (the lobby's chat stands on it). */
    float layoutTop() {
        return Layout.of(ui).layY;
    }

    // ------------------------------------------------------------------ where things go

    /** Where everything goes on a screen this size ({@code k}: how much larger than at 1280 x 720). */
    private record Layout(float k, float w, float h, float layX, float layY, float layW, float layH, float trayX,
                          float trayW, float wheelCX, float wheelCY, float wheelR) {

        static Layout of(Ui ui) {
            float w = ui.width(), h = ui.height();
            float k = Math.max(0.8f, Math.min(2f, Math.min(w / 1280f, h / 720f)));
            float trayW = Math.min(440 * k, w * 0.36f), trayX = w - trayW - 16 * k;
            float layW = Math.min(trayX - 32 * k, h * 0.5f * RouletteArt.LAYOUT_ASPECT);
            float layH = layW / RouletteArt.LAYOUT_ASPECT;
            float layX = 16 * k, layY = h - layH - 16 * k;
            // the wheel, while it spins: where the betting was, as large as it goes there
            float br = Math.min(trayW / 2, (h - 16 * k - 150 * k) / 2);
            float wheelR = br / RouletteArt.BOWL;
            return new Layout(k, w, h, layX, layY, layW, layH, trayX, trayW, trayX + trayW / 2, h - 16 * k - br,
                    wheelR);
        }

        /** Where (u, v) on the felt's picture is on the screen. */
        float x(double u) {
            return layX + (float) ((u - RouletteArt.U0) / (RouletteArt.U1 - RouletteArt.U0)) * layW;
        }

        float y(double v) {
            return layY + (float) ((v - RouletteArt.V0) / (RouletteArt.V1 - RouletteArt.V0)) * layH;
        }

        /** A number's box across, on the screen. */
        float cellW() {
            return (float) (Wheel.CW / (RouletteArt.U1 - RouletteArt.U0)) * layW;
        }

        /** The betting's height: its rows as {@link #tray} lays them out, top to bottom. */
        float trayH() {
            // pad, clock, gap, tokens down, gap, chips, gap, amount, gap, Undo..., gap, Done, pad
            return k * (14 + 44 + 6 + 20 + 10 + 50 + 8 + 36 + 10 + 34 + 10 + 46 + 14);
        }

        /** The betting's top, when it is all the way up. */
        float trayTop() {
            return h - trayH() - 16 * k;
        }
    }

    // ------------------------------------------------------------------ the frame

    /** Draw it, and handle what is pressed; false once the player has got up (or was never sat down). */
    boolean draw(Session s, double dt) {
        opened += dt;
        Session.Wheel w = s.wheel(table);
        Protocol.WheelState st = w == null ? null : w.state();
        Protocol.WheelSeat me = st == null ? null : st.seatOf(s.myId());
        if (me == null && opened > 3) return false;          // (the host never sat them, or stood them up: it says why)
        Roulette.Phase phase = st == null ? Roulette.Phase.OPEN : Roulette.Phase.values()[Math.min(3, st.phase())];
        if (st != null && (st.phase() != phaseWas || st.spin() != spinWas)) {
            if (phase == Roulette.Phase.SPINNING && phaseWas != st.phase()) Sounds.play(SoundKeys.ui("round_start"), 0.7);
            phaseWas = st.phase();
            spinWas = st.spin();
            phaseAt = opened;
            lastTick = -1;
        }
        if (st != null && st.spin() != placedSpin && (phase == Roulette.Phase.OPEN || phase == Roulette.Phase.BETTING)) {
            placedSpin = st.spin();
            placed.clear();
        }
        boolean spinning = phase == Roulette.Phase.SPINNING || phase == Roulette.Phase.RESULTS;
        wheelUp = Math.max(0, Math.min(1, wheelUp + (spinning ? dt : -dt) / 0.4));

        Layout at = Layout.of(ui);
        top = at.layY;
        badged.clear();
        Map<Integer, Long> mine = s.myBets(table);
        if (st != null) {
            board(st, at);
            seats(s, w, st, me, phase, at);
        }
        boolean up = plaque(st, me, phase, mine, at);
        if (st != null && me != null) {
            layout(s, st, me, phase, mine, at);
            if (wheelUp < 1) tray(s, w, st, me, phase, mine, at, (float) wheelUp);
            if (wheelUp > 0) bigWheel(s, st, me, phase, mine, at, (float) wheelUp);
        } else {
            TableArt.centred(ui, TableArt.font(ui, Math.round(22 * at.k), true), "Sitting down...", at.w / 2,
                    at.h * 0.45f, Theme.TITLE);
        }
        if (up) {
            s.leaveTable(table);
            Sounds.play(SoundKeys.ui("back"));
            return false;
        }
        // Esc: up from the table with nothing riding (bets down before the spin come back); else the lobby's menu
        boolean esc = !Field.anyTyping() && (ui.input().pressed(GLFW_KEY_ESCAPE)
                || ui.input().pressed(com.larsons.game.input.Action.PAUSE));
        if (esc) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            ui.input().consume(com.larsons.game.input.Action.PAUSE);
            if (spinning && !mine.isEmpty()) {
                menu = true;
            } else {
                s.leaveTable(table);
                Sounds.play(SoundKeys.ui("back"));
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ the top: the table, the last numbers

    /** The table's name and bets, and Get up; true when Get up was pressed. */
    private boolean plaque(Protocol.WheelState st, Protocol.WheelSeat me, Roulette.Phase phase, Map<Integer, Long> mine,
                           Layout at) {
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(16 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String title = st == null ? label : st.label();
        String bets = st == null ? "" : "Bets " + st.least() + " to " + st.most() + " a spot"
                + (st.spin() > 0 ? "  ·  spin " + st.spin() : "");
        String getUp = mine.isEmpty() || phase == Roulette.Phase.RESULTS ? "Get up"
                : phase == Roulette.Phase.SPINNING ? "Get up (bets ride)" : "Get up (bets back)";
        float bw = Math.max(86 * k, small.width(getUp) + 26 * k), bh = 30 * k;
        float tw = Math.max(name.width(title) + (me != null ? 20 * k : 0), small.width(bets));
        float pw = tw + bw + 44 * k, ph = 54 * k;
        float x = at.w - pw - 16 * k, y = 14 * k;
        plaqueX = x;
        plaqueH = y + ph;
        TableArt.shadow(ui, x, y + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, pw, ph, 12 * k, Theme.withAlpha(Theme.PANEL, 0.82f));
        TableArt.round(ui, x + 2, y + 2, pw - 4, ph * 0.4f, 10 * k, Theme.withAlpha(Theme.TITLE, 0.04f));
        float tx = x + 16 * k;
        if (me != null) {
            // (the player's own chips' colour)
            RouletteArt.chip(ui, arcade.settings().assets, me.index(), tx + 7 * k, y + 8 * k + name.lineHeight() / 2,
                    7 * k, 1);
            tx += 20 * k;
        }
        TableArt.shadowed(ui, name, title, tx, y + 8 * k, TableArt.GOLD);
        ui.text(small, bets, x + 16 * k, y + 10 * k + name.lineHeight(), Theme.HINT);
        return TableArt.button(ui, getUp, small, x + pw - bw - 12 * k, y + (ph - bh) / 2, bw, bh, Theme.BRASS_LIGHT,
                true, false);
    }

    /** The last numbers along the top, the newest first and largest, as the board over a real wheel shows them. */
    private void board(Protocol.WheelState st, Layout at) {
        float k = at.k;
        int[] last = st.history();
        int newest = last.length > 0 ? last[0] : -1;
        if (newest != newestWas || last.length == 0) {
            if (newestWas != -2 && newest != newestWas) newestAt = opened;
            newestWas = newest;
        }
        // (the newest appears once the ball has landed in it: before, during the spin, it is still to come)
        float x0 = Math.max(340 * Math.min(1, k), at.w * 0.27f), x1 = Math.min(plaqueX - 16 * k, at.w * 0.73f);
        Font small = TableArt.font(ui, Math.round(11 * k), false);
        Font num = TableArt.font(ui, Math.round(14 * k), true);
        Font big = TableArt.font(ui, Math.round(19 * k), true);
        String head = last.length == 0 ? "No numbers yet" : "Last numbers";
        float r = 15 * k, rBig = 20 * k, gap = 7 * k;
        int fit = (int) Math.max(0, (x1 - x0 - small.width(head) - 3 * 16 * k - 2 * rBig) / (2 * r + gap)) + 1;
        int n = Math.min(Math.min(last.length, fit), 12);
        float pw = 16 * k + small.width(head) + 12 * k + (n == 0 ? 0 : 2 * rBig + (n - 1) * (2 * r + gap)) + 16 * k;
        float ph = 2 * rBig + 16 * k;
        float x = Math.max(x0, (at.w - pw) / 2), y = 14 * k;
        if (x + pw > x1) x = Math.max(x0, x1 - pw);
        boardX0 = x;
        boardX1 = x + pw;
        boardH = y + ph;
        TableArt.shadow(ui, x, y + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.45f));
        TableArt.round(ui, x, y, pw, ph, ph / 2, Theme.withAlpha(Theme.PANEL, 0.8f));
        ui.text(small, head, x + 16 * k, y + (ph - small.lineHeight()) / 2, Theme.HINT);
        float cx = x + 16 * k + small.width(head) + 12 * k;
        for (int i = 0; i < n; i++) {
            float rr = i == 0 ? rBig : r;
            float mx = cx + rr, my = y + ph / 2;
            float[] c = RouletteArt.numberColour(Wheel.colour(last[i]));
            if (i == 0) {
                float pulse = (float) Math.max(0, 1 - (opened - newestAt) / 2.5);
                TableArt.shadow(ui, mx - rr, my - rr, 2 * rr, 2 * rr, 8 * k, Theme.withAlpha(TableArt.GOLD, 0.25f + 0.6f * pulse));
                TableArt.dot(ui, mx, my, rr + 2 * k, TableArt.GOLD);
            } else {
                TableArt.dot(ui, mx, my, rr + 1, Theme.withAlpha(Theme.SOOT, 0.6f));
            }
            TableArt.dot(ui, mx, my, rr, c);
            String t = Wheel.name(last[i]);
            Font f = i == 0 ? big : num;
            ui.text(f, t, mx - f.width(t) / 2, my - f.lineHeight() / 2, Theme.rgb(250, 248, 240, 1));
            cx += 2 * rr + gap;
        }
    }

    // ------------------------------------------------------------------ the others round the table

    /** A player's badge: whose, and where it goes this frame. */
    private static final class Badge {
        final Protocol.WheelSeat seat;
        float x, y, w, h;
        /** Off the screen's left (-1) or right (1) edge, where it is shown; 0: in sight. */
        int off;
        /** How far to the right of the view they are (metres across it; less than 0: to the left). */
        double right;
        /** Down an edge or along the row under the plaque: what they have down goes in its line, not under it. */
        boolean compact;
        /** In the row under the plaque, while the wheel is up: what they do pops up under it. */
        boolean row;
        /** With an arrow beside it, toward where they are. */
        boolean arrow;

        Badge(Protocol.WheelSeat seat) {
            this.seat = seat;
        }
    }

    /** The top of what is said over the big wheel once it is up: the number, and how the player did. */
    private float bannerTop(Layout at) {
        float k = at.k;
        Font big = TableArt.font(ui, Math.round(30 * k), true);
        Font mid = TableArt.font(ui, Math.round(17 * k), true);
        return at.wheelCY - at.wheelR * RouletteArt.BOWL - 16 * k - big.lineHeight() - mid.lineHeight() - 10 * k;
    }

    /** The others at the table: a badge over each one's head (or at the screen's edge when out of sight). */
    private void seats(Session s, Session.Wheel w, Protocol.WheelState st, Protocol.WheelSeat me, Roulette.Phase phase,
                       Layout at) {
        World world = s.world();
        Stage stage = arcade.stage();
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(14 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        List<Badge> list = new ArrayList<>();
        for (Protocol.WheelSeat seat : st.seats()) {
            notePop(st, seat, phase);
            if (me != null && seat.player() == me.player()) continue;
            if (seat.has(Protocol.WSEAT_LEFT)) continue;         // (got up: their bets ride without them)
            World.Seat chair = world == null ? null : world.seat(st.id(), seat.index());
            PlayerState ps = arcade.crowd().state(seat.player());
            double px, py, pz;
            if (ps != null && ps.seated) {
                px = ps.x;
                py = ps.y;
                pz = ps.z;
            } else if (chair != null) {
                px = chair.x();
                py = chair.y();
                pz = chair.z();
            } else {
                continue;
            }
            Badge b = new Badge(seat);
            Session.Person p = s.person(seat.player());
            String who = p == null ? "Someone" : p.name;
            String plate = p == null ? null : Plates.of(p.look);
            float nameW = plate != null ? Plates.width(name, who) : name.width(who);
            b.w = Math.max(132 * k, nameW + 60 * k);
            b.h = 44 * k;
            double[] there = stage.seen(px, py + 1.45, pz);
            if (there == null) there = new double[]{px, py + 1.45, pz};
            float[] on = stage.camera.project(there[0], there[1], there[2], at.w, at.h);
            double yaw = stage.camera.yaw;
            double dx = there[0] - stage.camera.x, dz = there[2] - stage.camera.z;
            b.right = -(dx * Math.cos(yaw) - dz * Math.sin(yaw));
            if (on == null || on[2] > 1 || on[0] < 0 || on[0] > at.w) {
                b.off = (on != null && on[2] <= 1 ? on[0] < 0 : b.right < 0) ? -1 : 1;
                b.compact = true;
                b.arrow = true;
                b.w = Math.min(b.w, 190 * k);
            } else {
                b.x = Math.max(10 * k, Math.min(at.w - b.w - 10 * k, on[0] - b.w / 2));
                b.y = Math.max(10 * k, Math.min(at.h * 0.42f, on[1] - b.h - 6 * k));
            }
            list.add(b);
        }
        float pill = small.lineHeight() + 12 * k;                  // (what an in-sight one has down, under it)
        float hud = 330 * Math.min(1, k), hudH = 88;
        // while the wheel is up, those it would cover (and those off to the right) go in a row under the plaque,
        // the one furthest round to the right at the edge
        List<Badge> row = new ArrayList<>();
        if (wheelUp > 0) {
            float zoneX = at.trayX - 8 * k, zoneY = bannerTop(at) - 8 * k;
            for (Badge b : list) {
                if (b.off > 0 || (b.off == 0 && b.x + b.w > zoneX && b.y + b.h + pill > zoneY)) row.add(b);
            }
            row.sort((a, b) -> Double.compare(b.right, a.right));
            float rx = at.w - 26 * k, ry = plaqueH + 8 * k;
            for (Badge b : row) {
                b.w = Math.min(b.w, 190 * k);
                if (rx - b.w < hud + 8 * k && ry < hudH && rx < at.w - 26 * k) {   // (no room left: a row under it)
                    rx = at.w - 26 * k;
                    ry += b.h + 40 * k;
                }
                b.arrow = b.off > 0 && rx == at.w - 26 * k;
                b.row = true;
                b.compact = true;
                b.x = rx - b.w;
                b.y = ry;
                rx = b.x - 10 * k;
            }
        }
        // the others out of sight: down their edge, the nearest the view at the top, clear of the layout and
        // the betting under them
        for (int side = -1; side <= 1; side += 2) {
            List<Badge> col = new ArrayList<>();
            for (Badge b : list) if (b.off == side && !b.row) col.add(b);
            if (col.isEmpty()) continue;
            col.sort((a, b) -> Double.compare(Math.abs(a.right), Math.abs(b.right)));
            float y0 = side < 0 ? Math.max(hudH + 6 * k, at.h * 0.13f) : plaqueH + 10 * k;
            float floor = (side < 0 ? at.layY : at.trayTop()) - 8 * k;
            float bh = col.get(0).h, step = bh + 6 * k;
            if (y0 + (col.size() - 1) * step + bh > floor && col.size() > 1) {      // (a small window: closer)
                step = Math.max(bh * 0.6f, (floor - y0 - bh) / (col.size() - 1));
            }
            for (int i = 0; i < col.size(); i++) {
                Badge b = col.get(i);
                b.x = side < 0 ? 26 * k : at.w - b.w - 26 * k;
                b.y = y0 + i * step;
            }
        }
        // the ones in sight: over their heads, apart where they would overlap, clear of what is along the top
        List<Badge> placed = new ArrayList<>();
        List<Badge> free = new ArrayList<>();
        for (Badge b : list) (b.row || b.off != 0 ? placed : free).add(b);
        free.sort((a, b) -> Float.compare(a.x, b.x));
        for (Badge b : free) {
            for (int pass = 0; pass < 3; pass++) {
                if (b.x < hud && b.y < hudH) b.y = hudH;
                if (b.x + b.w > plaqueX - 8 && b.y < plaqueH + 40 * k) b.y = plaqueH + 40 * k;
                if (b.x < boardX1 + 8 && b.x + b.w > boardX0 - 8 && b.y < boardH + 40 * k) b.y = boardH + 40 * k;
                for (Badge o : placed) {
                    float oh = o.h + (o.row ? 36 * k : o.compact ? 0 : pill);   // (and what goes under it)
                    if (b.x < o.x + o.w + 4 && o.x < b.x + b.w + 4 && b.y < o.y + oh + 4 && o.y < b.y + b.h + pill) {
                        b.y = o.y + oh + 6 * k;
                    }
                }
            }
            placed.add(b);
        }
        double left = w.left();
        for (Badge b : list) {
            badge(s, st, b, phase, left, name, small, k);
            badged.add(b.seat.player());
        }
        for (Badge b : list) pop(b, at);
    }

    /** What a stool just did, when it has: a bet put down or taken up, done, more time, a win - it pops up over them. */
    private void notePop(Protocol.WheelState st, Protocol.WheelSeat seat, Roulette.Phase phase) {
        int i = seat.index();
        Map<Integer, Long> now = new HashMap<>();
        for (Protocol.WheelBet b : seat.bets()) now.put(b.spot(), b.amount());
        Integer was = lastPlayer.put(i, seat.player());
        Map<Integer, Long> before = lastBets.put(i, now);
        Boolean doneBefore = lastDone.put(i, seat.has(Protocol.WSEAT_DONE));
        Integer moreBefore = lastMore.put(i, seat.more());
        if (was == null || was != seat.player() || before == null) return;      // (just seen: nothing to pop)
        float[] tone = RouletteArt.colour(i);
        if (phase == Roulette.Phase.OPEN || phase == Roulette.Phase.BETTING) {
            long added = 0, took = 0;
            int changed = 0, spot = -1;
            for (Map.Entry<Integer, Long> e : now.entrySet()) {
                long d = e.getValue() - before.getOrDefault(e.getKey(), 0L);
                if (d > 0) {
                    added += d;
                    changed++;
                    spot = e.getKey();
                }
            }
            for (Map.Entry<Integer, Long> e : before.entrySet()) {
                long d = e.getValue() - now.getOrDefault(e.getKey(), 0L);
                if (d > 0) took += d;
            }
            if (added > 0) {
                Wheel.Spot sp = Wheel.spot(spot);
                pop(i, changed == 1 && sp != null ? "+" + added + " on " + sp.brief() : "+" + added + " on " + changed
                        + " bets", tone);
            } else if (took > 0) {
                pop(i, now.isEmpty() ? "takes them back" : "takes " + took + " back", Theme.rgb(200, 200, 216, 1));
            } else if (seat.has(Protocol.WSEAT_DONE) && !Boolean.TRUE.equals(doneBefore)) {
                pop(i, now.isEmpty() ? "sits this one out" : "done ✓", Theme.rgb(150, 230, 180, 1));
            } else if (moreBefore != null && seat.more() < moreBefore) {
                pop(i, "more time!", Theme.rgb(120, 230, 255, 1));
            }
        } else if (phase == Roulette.Phase.RESULTS && seat.won() > 0 && !Boolean.TRUE.equals(lastWon.put(i, true))) {
            pop(i, "wins " + String.format(Locale.ROOT, "%,d", seat.won()) + "!", TableArt.GOLD);
        }
        if (phase != Roulette.Phase.RESULTS) lastWon.remove(i);
    }

    private final Map<Integer, Boolean> lastWon = new HashMap<>();

    private void pop(int stool, String said, float[] tone) {
        popped.put(stool, said);
        poppedAt.put(stool, opened);
        poppedTone.put(stool, tone);
    }

    /**
     * What the stool at {@code b} just did, rising and fading over its badge (beside it down the screen's edge,
     * under it in the row under the plaque).
     */
    private void pop(Badge b, Layout at) {
        float k = at.k;
        int i = b.seat.index();
        Double when = poppedAt.get(i);
        String said = popped.get(i);
        if (when == null || said == null) return;
        double age = opened - when;
        if (age >= 2.4) return;
        float rise = (float) Math.min(1, age / 0.25);
        float fade = (float) Math.max(0, Math.min(1, (2.4 - age) / 0.6));
        Font f = TableArt.font(ui, Math.round(14 * k), true);
        float pw = f.width(said) + 22 * k, ph = f.lineHeight() + 10 * k;
        float px, py;
        if (b.row) {
            px = Math.max(10 * k, Math.min(at.w - pw - 10 * k, b.x + (b.w - pw) / 2));
            py = b.y + b.h + 4 * k + 6 * k * rise;
        } else if (b.off != 0) {
            px = b.off < 0 ? b.x + b.w + 10 * k + 8 * k * rise : b.x - pw - 10 * k - 8 * k * rise;
            py = b.y + (b.h - ph) / 2;
        } else {
            px = b.x + (b.w - pw) / 2;
            py = b.y - ph - 4 * k - 8 * k * rise;
        }
        float[] tone = poppedTone.getOrDefault(i, TableArt.GOLD);
        TableArt.shadow(ui, px, py + 2, pw, ph, 8 * k, Theme.withAlpha(Theme.SOOT, 0.5f * fade));
        TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(tone, 0.95f * fade));
        boolean dark = tone[0] + tone[1] + tone[2] > 1.6f;
        ui.text(f, said, px + 11 * k, py + 5 * k, dark ? Theme.withAlpha(Theme.SOOT, fade) : Theme.withAlpha(Theme.TITLE, fade));
    }

    /** One player's badge: their name in their colour, tokens and how they stand; under it what they have down. */
    private void badge(Session s, Protocol.WheelState st, Badge b, Roulette.Phase phase, double left, Font name,
                       Font small, float k) {
        Protocol.WheelSeat seat = b.seat;
        Session.Person p = s.person(seat.player());
        boolean winner = phase == Roulette.Phase.RESULTS && seat.won() > 0;
        boolean done = seat.has(Protocol.WSEAT_DONE);
        float x = b.x, y = b.y, w = b.w, h = b.h;
        float[] colour = RouletteArt.colour(seat.index());
        TableArt.shadow(ui, x, y + 3, w, h, 9 * k, Theme.withAlpha(Theme.SOOT, 0.55f));
        if (winner) TableArt.shadow(ui, x - 2, y - 2, w + 4, h + 4, 14 * k, Theme.withAlpha(TableArt.GOLD, 0.7f));
        float[] edge = winner ? TableArt.GOLD : Theme.withAlpha(colour, 0.75f);
        TableArt.roundEdged(ui, x, y, w, h, 11 * k, winner ? 2 : 1.5f, edge, Theme.withAlpha(Theme.PANEL, 0.86f));
        // their chip, in their stool's colour
        Path assets = arcade.settings().assets;
        RouletteArt.chip(ui, assets, seat.index(), x + 16 * k, y + h / 2 - 1 * k, 9 * k, 1);
        float tx = x + 30 * k;
        String who = p == null ? "Someone" : p.name;
        String plate = p == null ? null : Plates.of(p.look);
        float nameW = w - (tx - x) - 10 * k;
        if (plate != null) {
            String n = Ui.fit(name, who, nameW - 16);
            Plates.draw(ui, name, n, plate, tx - 2, y + 4 * k, Plates.width(name, n), name.lineHeight() + 4, 1,
                    Theme.TITLE);
        } else {
            ui.text(name, Ui.fit(name, who, nameW), tx, y + 5 * k, Theme.TITLE);
        }
        float ry = y + h - small.lineHeight() - 5 * k;
        String tokens = String.format(Locale.ROOT, "%,d", seat.tokens());
        ui.text(small, tokens, tx, ry, Theme.ITEM);
        long staked = seat.staked();
        String down = String.format(Locale.ROOT, "%,d", staked);
        // (a compact badge has no chips under it: what they have down is in its line instead)
        boolean in = b.compact;
        String what;
        float[] c;
        switch (phase) {
            case OPEN, BETTING -> {
                if (done) {
                    what = staked > 0 ? (in ? "done ✓  " + down : "done ✓") : "sitting out";
                    c = staked > 0 ? Theme.OK : Theme.ITEM_DISABLED;
                } else if (staked > 0) {
                    what = in ? down + " down" : "betting";
                    c = Theme.ITEM_SELECTED;
                } else {
                    what = "no bets yet";
                    c = Theme.ITEM_DISABLED;
                }
            }
            case SPINNING -> {
                what = staked > 0 ? (in ? down + " riding" : "in this spin") : "watching";
                c = staked > 0 ? Theme.ITEM_SELECTED : Theme.ITEM_DISABLED;
            }
            default -> {
                long net = seat.won() - staked;
                what = seat.won() > 0 ? (net >= 0 ? "won " + String.format(Locale.ROOT, "%,d", net)
                        : in ? String.format(Locale.ROOT, "%,d", seat.won()) + " back" : "some back")
                        : staked > 0 ? "lost " + down : "watching";
                c = seat.won() > 0 ? TableArt.GOLD : Theme.ITEM_DISABLED;
            }
        }
        float left0 = tx + small.width(tokens) + 8 * k;
        what = Ui.fit(small, what, x + w - 10 * k - left0);
        ui.text(small, what, x + w - 10 * k - small.width(what), ry, c);
        if (b.arrow) {
            String arrow = b.off < 0 ? "◀" : "▶";
            float r = 9 * k, ax = b.off < 0 ? x - r - 4 * k : x + w + r + 4 * k, ay = y + h / 2;
            TableArt.dot(ui, ax, ay, r, Theme.withAlpha(Theme.PANEL, 0.85f));
            ui.text(small, arrow, ax - small.width(arrow) / 2 + (b.off < 0 ? -1 : 1), ay - small.lineHeight() / 2,
                    Theme.withAlpha(Theme.HINT, 0.9f));
        }
        // under it: what they have down, in their chips (and at the end what came back)
        long show = phase == Roulette.Phase.RESULTS ? seat.won() : staked;
        if (show > 0 && !b.compact) {
            String n = (phase == Roulette.Phase.RESULTS ? "+" : "") + String.format(Locale.ROOT, "%,d", show);
            float pw = small.width(n) + 34 * k, ph = small.lineHeight() + 8 * k;
            float px = x + (w - pw) / 2, py = y + h + 4 * k;
            TableArt.shadow(ui, px, py + 2, pw, ph, 6 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
            TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(Theme.SOOT, 0.78f));
            RouletteArt.stack(ui, assets, seat.index(), show, Math.min(4, RouletteArt.chipsFor(show, st.least())),
                    px + 13 * k, py + ph - 4 * k, 7 * k, null, 1, null);
            ui.text(small, n, px + 24 * k, py + 4 * k, phase == Roulette.Phase.RESULTS ? TableArt.GOLD : Theme.ITEM_SELECTED);
        }
    }

    // ------------------------------------------------------------------ the layout

    /** The layout along the foot: every bet on it in its stool's chips, the one under the pointer lit, a click to bet. */
    private void layout(Session s, Protocol.WheelState st, Protocol.WheelSeat me, Roulette.Phase phase,
                        Map<Integer, Long> mine, Layout at) {
        float k = at.k;
        Path assets = arcade.settings().assets;
        float x = at.layX, y = at.layY, w = at.layW, h = at.layH;
        boolean open = phase == Roulette.Phase.OPEN || phase == Roulette.Phase.BETTING;
        boolean results = phase == Roulette.Phase.RESULTS;
        double since = opened - phaseAt;
        // the felt
        TableArt.shadow(ui, x, y + 5, w, h, 18 * k, Theme.withAlpha(Theme.SOOT, 0.65f));
        com.larsons.game.gfx.Texture felt = RouletteArt.layout(assets);
        float r = 12 * k;
        TableArt.round(ui, x - 6 * k, y - 6 * k, w + 12 * k, h + 12 * k, r + 6 * k, Theme.rgb(70, 26, 14, 1));
        TableArt.round(ui, x - 3 * k, y - 3 * k, w + 6 * k, h + 6 * k, r + 3 * k, Theme.withAlpha(TableArt.GOLD, 0.75f));
        if (felt != null) {
            ui.image(felt, x, y, w, h, new float[]{1, 1, 1, 1});
        } else {
            ui.rect(x, y, w, h, Theme.rgb(22, 98, 56, 1));
        }
        // the spot under the pointer, while bets may go down
        int hover = -1;
        if (open && !Field.anyTyping() && ui.hover(x, y, w, h)) {
            double u = RouletteArt.U0 + (ui.input().mouseX() - x) / w * (RouletteArt.U1 - RouletteArt.U0);
            double v = RouletteArt.V0 + (ui.input().mouseY() - y) / h * (RouletteArt.V1 - RouletteArt.V0);
            hover = Wheel.spotAt(u, v);
        }
        if (hover >= 0) light(Wheel.spot(hover), at, Theme.withAlpha(TableArt.GOLD, 0.3f), Theme.withAlpha(TableArt.GOLD, 0.85f));
        // the winning number, once the ball is in it
        WheelMotion motion = props.motion(table);
        boolean landed = results || (phase == Roulette.Phase.SPINNING && motion != null && motion.landed()
                && motion.spin() == st.spin());
        if (landed && Wheel.real(st.result())) {
            float pulse = 0.55f + 0.3f * (float) Math.sin(opened * 4);
            light(Wheel.spot(st.result()), at, Theme.withAlpha(TableArt.GOLD, 0.25f * pulse + 0.1f),
                    Theme.withAlpha(TableArt.GOLD, pulse));
        }
        // the chips, each stool's on each spot (the player's own as they put them down)
        Font f = TableArt.font(ui, Math.round(11 * k), true);
        float cr = Math.min(at.cellW() * 0.27f, 16 * k);
        Map<Integer, List<Integer>> bySpot = new HashMap<>();
        Map<Integer, Map<Integer, Long>> bets = new HashMap<>();
        for (Protocol.WheelSeat seat : st.seats()) {
            Map<Integer, Long> b;
            if (seat.index() == me.index()) {
                b = mine;
            } else {
                b = new HashMap<>();
                for (Protocol.WheelBet bet : seat.bets()) b.put(bet.spot(), bet.amount());
            }
            bets.put(seat.index(), b);
            for (int spot : b.keySet()) bySpot.computeIfAbsent(spot, q -> new ArrayList<>()).add(seat.index());
        }
        if (!bets.containsKey(me.index())) {
            bets.put(me.index(), mine);
            for (int spot : mine.keySet()) bySpot.computeIfAbsent(spot, q -> new ArrayList<>()).add(me.index());
        }
        List<float[]> pays = new ArrayList<>();
        for (Map.Entry<Integer, List<Integer>> e : bySpot.entrySet()) {
            Wheel.Spot spot = Wheel.spot(e.getKey());
            if (spot == null) continue;
            boolean wins = landed && spot.wins(st.result());
            // (the losing bets swept away as the results come)
            float alpha = landed && !wins ? (float) Math.max(0, 1 - (results ? since + 0.3 : 0) / 0.7) : 1;
            if (alpha <= 0) continue;
            List<Integer> here = e.getValue();
            float sx = at.x(spot.u()), sy = at.y(spot.v());
            for (int i = 0; i < here.size(); i++) {
                int stool = here.get(i);
                long amount = bets.get(stool).getOrDefault(spot.id(), 0L);
                if (amount <= 0) continue;
                float ox = 0, oy = 0;
                if (here.size() > 1) {
                    double a = 2 * Math.PI * i / here.size() - Math.PI / 2;
                    ox = (float) Math.cos(a) * cr * 0.95f;
                    oy = (float) Math.sin(a) * cr * 0.6f;
                }
                float drop = 0;
                if (stool == me.index()) {
                    Double at0 = dropped.get(spot.id());
                    if (at0 != null && opened - at0 < 0.18) drop = (float) (1 - (opened - at0) / 0.18);
                }
                int chips = RouletteArt.chipsFor(amount, st.least());
                float[] glow = wins ? Theme.withAlpha(TableArt.GOLD, 0.75f) : null;
                float topY = RouletteArt.stack(ui, assets, stool, amount, chips, sx + ox, sy + oy + cr * 0.4f - drop * 10 * k,
                        cr * (1 + 0.25f * drop), f, alpha, glow);
                if (wins && results) pays.add(new float[]{sx + ox, topY, amount * spot.pays(), stool});
            }
        }
        // the dolly on the winning number, and what each winning bet won, rising off it
        if (landed && Wheel.real(st.result())) {
            Wheel.Spot win = Wheel.spot(st.result());
            dolly(at.x(win.u()) + at.cellW() * 0.3f, at.y(win.v()) - at.cellW() * 0.25f, 9 * k);
        }
        if (results) {
            Font pf = TableArt.font(ui, Math.round(14 * k), true);
            double age = since;
            float rise = (float) Math.min(1, age / 0.6), fade = (float) Math.max(0, Math.min(1, (4.5 - age) / 0.8));
            for (float[] p : pays) {
                String t = "+" + String.format(Locale.ROOT, "%,d", (long) p[2]);
                float tw = pf.width(t) + 14 * k, th = pf.lineHeight() + 6 * k;
                float px = p[0] - tw / 2, py = p[1] - th - 6 * k - 16 * k * rise;
                TableArt.shadow(ui, px, py + 2, tw, th, 6 * k, Theme.withAlpha(Theme.SOOT, 0.5f * fade));
                TableArt.pill(ui, px, py, tw, th, Theme.withAlpha(TableArt.GOLD, 0.95f * fade));
                ui.text(pf, t, px + 7 * k, py + 3 * k, Theme.withAlpha(Theme.SOOT, fade));
            }
        }
        // a click puts the chip down; a right click takes it up again
        if (hover >= 0) {
            Wheel.Spot spot = Wheel.spot(hover);
            long on = mine.getOrDefault(hover, 0L);
            long bet = chip(st, me);
            tooltip(spot, on, bet, st, at);
            if (ui.input().mousePressed(GLFW_MOUSE_BUTTON_LEFT)) {
                ui.input().consumeMouse(GLFW_MOUSE_BUTTON_LEFT);
                put(s, st, me, mine, hover, bet);
            } else if (ui.input().mousePressed(GLFW_MOUSE_BUTTON_RIGHT)) {
                ui.input().consumeMouse(GLFW_MOUSE_BUTTON_RIGHT);
                if (on > 0) {
                    s.wheelTake(table, hover, Math.min(on, bet));
                    for (int i = placed.size() - 1; i >= 0; i--) {
                        if (placed.get(i)[0] == hover) {
                            placed.remove(i);
                            break;
                        }
                    }
                    Sounds.play(SoundKeys.ui("undo"), 0.8);
                }
            }
        }
    }

    /** Put {@code bet} on {@code spot} (kept to the table's most there, and to what the player has). */
    private void put(Session s, Protocol.WheelState st, Protocol.WheelSeat me, Map<Integer, Long> mine, int spot, long bet) {
        long on = mine.getOrDefault(spot, 0L);
        long room = st.most() - on;
        long have = me.tokens() - pendingCost(st, me, mine);
        long put = Math.min(bet, Math.min(room, have));
        if (room <= 0) {
            arcade.toast("That's the most on one bet here: " + st.most() + ".", Theme.BRASS_LIGHT);
            return;
        }
        if (put < st.least()) {
            arcade.toast(have < st.least() ? "You're out of tokens for another bet." : "The smallest bet here is "
                    + st.least() + ".", Theme.BRASS_LIGHT);
            return;
        }
        s.wheelBet(table, spot, put);
        placed.add(new long[]{spot, put});
        dropped.put(spot, opened);
        Sounds.play(SoundKeys.ui("select"), 0.75);
    }

    /** What the player has put down that the host has not taken yet (so the tokens shown are what is left). */
    private long pendingCost(Protocol.WheelState st, Protocol.WheelSeat me, Map<Integer, Long> mine) {
        long shown = 0;
        for (long a : mine.values()) shown += a;
        return Math.max(0, shown - me.staked());
    }

    /** The bet under the pointer: its name, what it pays, what the player has on it; how to put chips down. */
    private void tooltip(Wheel.Spot spot, long on, long bet, Protocol.WheelState st, Layout at) {
        float k = at.k;
        Font head = TableArt.font(ui, Math.round(14 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String a = spot.name(), pays = "pays " + spot.pays() + " to 1";
        String b = on > 0 ? "Yours: " + String.format(Locale.ROOT, "%,d", on) + "  ·  wins "
                + String.format(Locale.ROOT, "%,d", on * spot.pays()) : spot.kind() == Wheel.Kind.STRAIGHT
                || spot.kind() == Wheel.Kind.EVEN_MONEY || spot.kind() == Wheel.Kind.DOZEN
                || spot.kind() == Wheel.Kind.COLUMN ? "" : Wheel.numbers(spot);
        String c = "Click: +" + bet + (on > 0 ? "   ·   right click: take back " + Math.min(on, bet) : "");
        float tw = Math.max(head.width(a) + 12 * k + small.width(pays), Math.max(small.width(b), small.width(c)));
        float pw = tw + 24 * k;
        float ph = 10 * k + head.lineHeight() + (b.isEmpty() ? 0 : small.lineHeight() + 2 * k) + small.lineHeight() + 10 * k;
        float mx = (float) ui.input().mouseX(), my = (float) ui.input().mouseY();
        float px = Math.max(8 * k, Math.min(at.w - pw - 8 * k, mx - pw / 2));
        float py = my - ph - 26 * k;
        if (py < 8 * k) py = my + 30 * k;
        TableArt.shadow(ui, px, py + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.roundEdged(ui, px, py, pw, ph, 10 * k, 1.5f, Theme.withAlpha(TableArt.GOLD, 0.8f),
                Theme.withAlpha(Theme.PANEL, 0.94f));
        float ty = py + 8 * k;
        TableArt.shadowed(ui, head, a, px + 12 * k, ty, TableArt.GOLD);
        ui.text(small, pays, px + 12 * k + head.width(a) + 12 * k, ty + (head.lineHeight() - small.lineHeight()) / 2,
                Theme.OK);
        ty += head.lineHeight() + 2 * k;
        if (!b.isEmpty()) {
            ui.text(small, b, px + 12 * k, ty, on > 0 ? Theme.ITEM_SELECTED : Theme.ITEM);
            ty += small.lineHeight() + 2 * k;
        }
        ui.text(small, c, px + 12 * k, ty, Theme.HINT);
    }

    /** Light the numbers {@code spot} covers (and an outside bet's own box): {@code fill} over them, {@code edge} round. */
    private void light(Wheel.Spot spot, Layout at, float[] fill, float[] edge) {
        if (spot == null) return;
        double[] box = Wheel.box(spot);
        if (box != null) lightBox(box, at, fill, edge);
        for (int p : spot.pockets()) lightBox(Wheel.cell(p), at, fill, edge);
    }

    private void lightBox(double[] b, Layout at, float[] fill, float[] edge) {
        float x0 = at.x(b[0]), y0 = at.y(b[1]), x1 = at.x(b[2]), y1 = at.y(b[3]);
        float t = Math.max(2, 2 * at.k);
        ui.rect(x0, y0, x1 - x0, y1 - y0, fill);
        ui.outline(x0, y0, x1 - x0, y1 - y0, t, edge);
    }

    /** The dolly: the brass marker set on the winning number, its foot at {@code (cx, cy)}. */
    private void dolly(float cx, float cy, float r) {
        TableArt.ellipse(ui, cx + 2, cy + r * 0.3f + 2, r * 1.1f, r * 0.5f, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.ellipse(ui, cx, cy, r, r * 0.45f, Theme.rgb(150, 110, 40, 1));
        ui.rect(cx - r * 0.3f, cy - r * 1.6f, r * 0.6f, r * 1.6f, Theme.rgb(200, 156, 70, 1));
        TableArt.dot(ui, cx, cy - r * 1.75f, r * 0.55f, Theme.rgb(226, 186, 96, 1));
        TableArt.dot(ui, cx - r * 0.15f, cy - r * 1.9f, r * 0.2f, Theme.rgb(255, 240, 190, 1));
    }

    // ------------------------------------------------------------------ the betting, bottom right

    /** The chips to bet with, as this table has them: those between its least and its most. */
    private static long[] rack(Protocol.WheelState st) {
        List<Long> out = new ArrayList<>();
        for (long v : TableProps.CHIP_VALUES) if (v >= st.least() && v <= st.most()) out.add(v);
        if (out.isEmpty()) out.add(st.least());
        long[] a = new long[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    /** The chip being bet with (the table's least to start with; never more than its most). */
    private long chip(Protocol.WheelState st, Protocol.WheelSeat me) {
        if (amount < 0) amount = st.least();
        amount = Betting.clamp(amount, st.least(), st.most());
        return amount;
    }

    private void tray(Session s, Session.Wheel w, Protocol.WheelState st, Protocol.WheelSeat me, Roulette.Phase phase,
                      Map<Integer, Long> mine, Layout at, float away) {
        float k = at.k, pad = 14 * k, gap = 10 * k;
        float x = at.trayX, wd = at.trayW, cw = wd - 2 * pad;
        // (Layout.trayH adds these up: change the two together)
        float headH = 44 * k, infoH = 20 * k, rackH = 50 * k, sizerH = 36 * k, actH = 34 * k, doneH = 46 * k;
        float h = at.trayH();
        float y = at.trayTop() + away * (h + 30 * k);
        top = Math.min(top, y);
        boolean betting = phase == Roulette.Phase.BETTING;
        boolean open = phase == Roulette.Phase.OPEN || betting;
        double left = w.left();
        boolean hurry = betting && left < Roulette.LAST_CALL + 0.5;
        TableArt.shadow(ui, x, y + 4, wd, h, 16 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.round(ui, x, y, wd, h, 18 * k, Theme.withAlpha(Theme.PANEL, 0.86f));
        TableArt.round(ui, x + 2, y + 2, wd - 4, Math.min(h * 0.3f, 60 * k), 16 * k, Theme.withAlpha(Theme.TITLE, 0.035f));
        if (open && !me.has(Protocol.WSEAT_DONE)) {
            float pulse = 0.35f + 0.15f * (float) Math.sin(opened * 3);
            TableArt.halo(ui, x, y, wd, h, 10 * k, Theme.withAlpha(hurry ? Theme.WARNING : Theme.ACCENT, pulse));
        }
        float cx = x + pad, cy = y + pad;
        Font head = TableArt.font(ui, Math.round(19 * k), true);
        Font small = TableArt.font(ui, Math.round(13 * k), false);
        Font tiny = TableArt.font(ui, Math.round(11 * k), false);
        // --- the clock (from the first chip down), and asking for more time
        float r = headH * 0.42f, rcx = cx + r + 2 * k, rcy = cy + headH / 2;
        TableArt.dot(ui, rcx, rcy, r + 3 * k, Theme.withAlpha(Theme.SOOT, 0.7f));
        if (betting) {
            if (hurry) {
                float pulse = 0.35f + 0.3f * (float) Math.abs(Math.sin(opened * 4));
                TableArt.shadow(ui, rcx - r, rcy - r, 2 * r, 2 * r, 10 * k, Theme.withAlpha(Theme.WARNING, pulse));
                int tick = (int) Math.ceil(left);
                if (tick != lastTick && tick <= 5 && tick > 0) Sounds.play(SoundKeys.ui("hover"), 0.6);
                lastTick = tick;
            }
            TableArt.dotRing(ui, rcx, rcy, r - 1 * k, 30, left / Math.max(1, st.length()), 1.9f * k,
                    hurry ? Theme.WARNING : Theme.ACCENT);
            Font num = TableArt.font(ui, Math.round(15 * k), true);
            String secs = String.format(Locale.ROOT, "%.0f", Math.ceil(left));
            ui.text(num, secs, rcx - num.width(secs) / 2, rcy - num.lineHeight() / 2, hurry ? Theme.WARNING : Theme.TITLE);
        } else {
            TableArt.dotRing(ui, rcx, rcy, r - 1 * k, 30, 1, 1.9f * k, Theme.withAlpha(Theme.ACCENT, 0.35f));
            RouletteArt.chip(ui, arcade.settings().assets, me.index(), rcx, rcy + 2 * k, r * 0.5f, 1);
        }
        float tx = rcx + r + 12 * k;
        String title = !open ? "No more bets" : hurry ? "Last bets!" : "Place your bets";
        TableArt.shadowed(ui, head, title, tx, cy + 1 * k, hurry ? Theme.WARNING : Theme.ACCENT);
        String sub = phase == Roulette.Phase.OPEN ? "No clock till the first chip"
                : me.has(Protocol.WSEAT_DONE) ? "Waiting for the others"
                : betting ? String.format(Locale.ROOT, "%.0f seconds to bet", Math.ceil(left)) : "";
        ui.text(tiny, Ui.fit(tiny, sub, wd - (tx - x) - 190 * k), tx, cy + head.lineHeight() + 4 * k, Theme.HINT);
        int more = me.more();
        String moreKey = st.spin() + "|" + more;
        float mw = 172 * k, mh = 32 * k;
        String ml = more > 0 ? String.format(Locale.ROOT, "Need more time +%.0f s", Roulette.MORE_TIME)
                : "No more time this spin";
        if (TableArt.button(ui, ml, small, x + wd - pad - mw, cy + (headH - mh) / 2, mw, mh, Theme.BRASS_LIGHT,
                betting && more > 0 && !moreKey.equals(moreFor), false)) {
            s.wheelMoreTime(table);
            moreFor = moreKey;
            Sounds.play(SoundKeys.ui("select"));
        }
        if (betting && more > 0) {
            String times = more == 1 ? "once more this spin" : more + " times this spin";
            ui.text(tiny, times, x + wd - pad - mw + (mw - tiny.width(times)) / 2, cy + (headH + mh) / 2 + 2 * k,
                    Theme.ITEM_DISABLED);
        }
        cy += headH + 6 * k;
        // --- what the player has down, and has left
        long staked = 0;
        for (long a : mine.values()) staked += a;
        long have = me.tokens() - pendingCost(st, me, mine);
        String info = staked > 0 ? Tokens.count(staked, "token") + " down on " + mine.size()
                + (mine.size() == 1 ? " bet" : " bets") : "Nothing down yet";
        String rest = "you have " + String.format(Locale.ROOT, "%,d", Math.max(0, have));
        ui.text(small, info, cx, cy + 1 * k, staked > 0 ? Theme.ITEM_SELECTED : Theme.HINT);
        ui.text(small, rest, x + wd - pad - small.width(rest), cy + 1 * k, Theme.HINT);
        cy += infoH + gap;
        // --- the chip to bet with: the rack, then the amount (to type), - slider +
        long bet = chip(st, me);
        long[] rack = rack(st);
        float slot = cw / rack.length;
        for (int i = 0; i < rack.length; i++) {
            long v = rack[i];
            float sx = cx + i * slot, sw = slot - 8 * k;
            boolean on = bet == v;
            boolean hot = open && ui.hover(sx, cy, sw, rackH);
            if (on) {
                TableArt.roundEdged(ui, sx, cy, sw, rackH, 12 * k, 1.5f * k, Theme.withAlpha(TableArt.GOLD, 0.85f),
                        Theme.withAlpha(Theme.PANEL, 1));
                TableArt.round(ui, sx, cy, sw, rackH, 12 * k, Theme.withAlpha(TableArt.GOLD, 0.12f));
            } else if (hot) {
                TableArt.round(ui, sx, cy, sw, rackH, 12 * k, Theme.withAlpha(Theme.TITLE, 0.06f));
            }
            int kind = 0;
            for (int q = 0; q < TableProps.CHIP_VALUES.length; q++) if (TableProps.CHIP_VALUES[q] == v) kind = q;
            float chipR = 13 * k, lift = on ? 3 * k : 0;
            TableArt.chip(ui, kind, sx + 20 * k, cy + rackH / 2 - lift, chipR, open ? 1 : 0.5f);
            Font vf = TableArt.font(ui, Math.round(16 * k), true);
            String label = String.format(Locale.ROOT, "%,d", v);
            ui.text(vf, label, sx + 40 * k, cy + (rackH - vf.lineHeight()) / 2, on ? TableArt.GOLD : open ? Theme.TITLE
                    : Theme.ITEM_DISABLED);
            if (open && ui.clicked(sx, cy, sw, rackH)) {
                amount = v;
                Field.stopTyping();
            }
        }
        cy += rackH + 8 * k;
        float fieldW = 92 * k, step = 34 * k;
        float sliderW = cw - fieldW - 2 * step - 3 * 8 * k;
        long most = Math.max(st.least(), Math.min(st.most(), Math.max(st.least(), have)));
        if (!typed.typing()) typed.text = String.valueOf(bet);
        boolean entered = typed.draw(ui, cx, cy + 2 * k, fieldW, sizerH - 4 * k, "");
        if (typed.typing()) wasTyping = true;
        if (entered || (wasTyping && !typed.typing())) {
            wasTyping = false;
            try {
                amount = Betting.clamp(Long.parseLong(typed.text.isEmpty() ? "0" : typed.text), st.least(), st.most());
            } catch (NumberFormatException e) {
                amount = st.most();
            }
            typed.text = String.valueOf(amount);
        }
        float bx = cx + fieldW + 8 * k;
        Font sign = TableArt.font(ui, Math.round(19 * k), true);
        if (TableArt.button(ui, "–", sign, bx, cy + 2 * k, step, sizerH - 4 * k, Theme.BRASS, open && bet > st.least(), false)) {
            amount = Betting.clamp(bet - st.least(), st.least(), st.most());
        }
        bx += step + 8 * k;
        double v = Betting.place(bet, st.least(), most);
        double nv = ui.slider(bx, cy + (sizerH - 20 * k) / 2, sliderW, 20 * k, v);
        if (nv != v && open) amount = Betting.amountAt(nv, st.least(), most, st.least());
        if (open && ui.hover(cx, cy - rackH - 8 * k, cw, rackH + sizerH + 8 * k) && ui.input().scroll() != 0) {
            amount = Betting.clamp(bet + Math.round(ui.input().scroll()) * st.least(), st.least(), st.most());
            ui.input().consumeScroll();
        }
        bx += sliderW + 8 * k;
        if (TableArt.button(ui, "+", sign, bx, cy + 2 * k, step, sizerH - 4 * k, Theme.BRASS, open && bet < st.most(), false)) {
            amount = Betting.clamp(bet + st.least(), st.least(), st.most());
        }
        cy += sizerH + gap;
        // --- Undo, Clear, the same again, Double
        long again = me.again();
        String[] labels = {"Undo", "Clear", again > 0 ? "Same again " + again : "Same again",
                staked > 0 ? "Double +" + staked : "Double"};
        boolean[] can = {open && !placed.isEmpty(), open && staked > 0, open && again > 0 && have >= again,
                open && staked > 0 && have >= staked};
        float aw = (cw - 3 * 8 * k) / 4;
        for (int i = 0; i < 4; i++) {
            if (TableArt.button(ui, labels[i], small, cx + i * (aw + 8 * k), cy, aw, actH, Theme.BRASS, can[i], false)) {
                switch (i) {
                    case 0 -> {
                        long[] last = placed.remove(placed.size() - 1);
                        s.wheelTake(table, (int) last[0], last[1]);
                        Sounds.play(SoundKeys.ui("undo"), 0.8);
                    }
                    case 1 -> {
                        s.wheelClear(table);
                        placed.clear();
                        Sounds.play(SoundKeys.ui("undo"), 0.8);
                    }
                    case 2 -> {
                        s.wheelSameAgain(table);
                        Sounds.play(SoundKeys.ui("select"), 0.75);
                    }
                    default -> {
                        s.wheelDouble(table);
                        Sounds.play(SoundKeys.ui("select"), 0.75);
                    }
                }
            }
        }
        cy += actH + gap;
        // --- done (or sitting this spin out), and not after all
        boolean done = me.has(Protocol.WSEAT_DONE);
        Font act = TableArt.font(ui, Math.round(18 * k), true);
        String dl = done ? (staked > 0 ? "✓ Done  ·  back to betting" : "✓ Sitting out  ·  bet after all")
                : staked > 0 ? "Done betting" : "Sit this spin out";
        if (TableArt.button(ui, dl, act, cx, cy, cw, doneH, done ? Theme.OK : staked > 0 ? TableArt.GOLD : Theme.BRASS_LIGHT,
                open, done)) {
            s.wheelDone(table, !done);
            Sounds.play(SoundKeys.ui(done ? "back" : "select"));
        }
        autoPlay(s, st, me, phase, mine, left);
    }

    /**
     * {@code --open=roulette+play}: a few of the usual bets each spin, a moment apart, then Done once the clock
     * is down to its last 15 seconds (time for the others to bet too).
     */
    private void autoPlay(Session s, Protocol.WheelState st, Protocol.WheelSeat me, Roulette.Phase phase,
                          Map<Integer, Long> mine, double left) {
        if (!autoPlay || (phase != Roulette.Phase.OPEN && phase != Roulette.Phase.BETTING)) return;
        if (st.spin() != autoSpin) {
            autoSpin = st.spin();
            autoPut = 0;
            autoAt = opened + 1.2;
        }
        if (opened < autoAt || me.has(Protocol.WSEAT_DONE)) return;
        Random r = new Random(st.spin() * 31L + me.index());
        int[][] picks = {{Wheel.covering(17), 1}, {Wheel.FIRST_OUTSIDE + 8, 5}, {Wheel.covering(17, 20), 2},
                {Wheel.FIRST_OUTSIDE + 4, 3}, {Wheel.covering(14, 15, 17, 18), 1}, {Wheel.covering(32), 1},
                {Wheel.FIRST_OUTSIDE + 10, 5}, {Wheel.covering(0, Wheel.DOUBLE_ZERO), 1}};
        int bets = 3 + r.nextInt(2);
        if (autoPut < bets) {
            int[] pick = picks[(autoPut * 3 + r.nextInt(picks.length)) % picks.length];
            if (pick[0] >= 0 && !mine.containsKey(pick[0])) put(s, st, me, mine, pick[0], pick[1] * st.least());
            autoPut++;
            autoAt = opened + 0.45;
        } else if (phase == Roulette.Phase.BETTING && left < 15) {
            s.wheelDone(table, true);
            autoAt = opened + 1e9;
        }
    }

    // ------------------------------------------------------------------ the spin

    /** The wheel, large where the betting was: the ball going round and landing; then the number, and the player's win. */
    private void bigWheel(Session s, Protocol.WheelState st, Protocol.WheelSeat me, Roulette.Phase phase,
                          Map<Integer, Long> mine, Layout at, float up) {
        float k = at.k;
        WheelMotion motion = props.motion(table);
        if (motion == null) return;
        float e = up * up * (3 - 2 * up);
        float cx = at.wheelCX, cy = at.wheelCY + (1 - e) * (at.wheelR * RouletteArt.BOWL * 2 + 40 * k);
        float r = at.wheelR;
        top = Math.min(top, cy - r * RouletteArt.BOWL - 70 * k);
        Path assets = arcade.settings().assets;
        RouletteArt.wheel(ui, assets, cx, cy, r, motion.angle(), motion.ball(), 1);
        boolean landed = phase == Roulette.Phase.RESULTS || (motion.landed() && motion.spin() == st.spin());
        // over the wheel: what is happening, then the number and how the player did
        float hy = cy - r * RouletteArt.BOWL - 16 * k;
        Font big = TableArt.font(ui, Math.round(30 * k), true);
        Font mid = TableArt.font(ui, Math.round(17 * k), true);
        if (!landed || !Wheel.real(st.result())) {
            String t = "No more bets";
            float tw = big.width(t);
            TableArt.shadow(ui, cx - tw / 2 - 16 * k, hy - big.lineHeight() - 4 * k, tw + 32 * k, big.lineHeight() + 8 * k,
                    18 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
            TableArt.centred(ui, big, t, cx, hy - big.lineHeight(), Theme.HINT);
            return;
        }
        int pocket = st.result();
        float[] c = RouletteArt.numberColour(Wheel.colour(pocket));
        // the number on a disc in the wheel's middle, large
        double since = phase == Roulette.Phase.RESULTS ? opened - phaseAt + 0.8 : Math.max(0, motion.into() - Spin.LANDS);
        float pop = (float) Math.min(1, since / 0.3);
        float dr = r * 0.36f * (0.7f + 0.3f * pop);
        TableArt.shadow(ui, cx - dr, cy - dr + 4 * k, 2 * dr, 2 * dr, 14 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.dot(ui, cx, cy, dr + 4 * k, TableArt.GOLD);
        TableArt.dot(ui, cx, cy, dr, c);
        Font huge = TableArt.font(ui, Math.round(r * 0.36f), true);
        String n = Wheel.name(pocket);
        ui.text(huge, n, cx - huge.width(n) / 2, cy - huge.lineHeight() / 2, Theme.rgb(250, 248, 240, 1));
        // over the wheel: "17 Red · Odd · 19 to 36", and what the player won
        String what = Wheel.name(pocket) + "  " + switch (Wheel.colour(pocket)) {
            case Wheel.RED -> "Red";
            case Wheel.BLACK -> "Black";
            default -> "Green";
        } + (pocket >= 1 && pocket <= 36 ? "  ·  " + (pocket % 2 == 0 ? "Even" : "Odd") + "  ·  "
                + (pocket <= 18 ? "1 to 18" : "19 to 36") : "");
        long staked = 0;
        for (long a : mine.values()) staked += a;
        long won = me.won();
        String you;
        float[] yc;
        if (phase != Roulette.Phase.RESULTS) {
            you = "";
            yc = Theme.HINT;
        } else if (won > staked) {
            you = "You win " + Tokens.count(won - staked, "token") + "!";
            yc = TableArt.GOLD;
        } else if (won > 0) {
            you = won == staked ? "Your " + staked + " back" : Tokens.count(won, "token") + " back of " + staked;
            yc = Theme.ITEM_SELECTED;
        } else if (staked > 0) {
            you = "Not this time";
            yc = Theme.HINT;
        } else {
            you = "";
            yc = Theme.HINT;
        }
        float lines = big.lineHeight() + (you.isEmpty() ? 0 : mid.lineHeight() + 4 * k);
        float bw = Math.max(big.width(what), mid.width(you)) + 40 * k;
        TableArt.shadow(ui, cx - bw / 2, hy - lines - 6 * k, bw, lines + 10 * k, 20 * k, Theme.withAlpha(Theme.SOOT, 0.55f));
        TableArt.centred(ui, big, what, cx, hy - lines, Theme.withAlpha(Wheel.colour(pocket) == Wheel.BLACK
                ? Theme.TITLE : TableArt.mix(c, Theme.TITLE, 0.45f), 1));
        if (!you.isEmpty()) {
            if (yc == TableArt.GOLD) {
                float pulse = 0.4f + 0.3f * (float) Math.sin(opened * 4);
                float yw = mid.width(you);
                TableArt.shadow(ui, cx - yw / 2 - 10 * k, hy - mid.lineHeight() - 2 * k, yw + 20 * k, mid.lineHeight() + 4 * k,
                        14 * k, Theme.withAlpha(TableArt.GOLD, 0.25f * pulse));
            }
            TableArt.centred(ui, mid, you, cx, hy - mid.lineHeight(), yc);
        }
    }
}
