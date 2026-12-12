package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.casino.Cards;
import com.larsons.game.casino.HandRank;
import com.larsons.game.casino.Holdem;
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
import java.util.Set;

/**
 * Sitting at one of the casino's Texas hold'em tables: drawn over the casino
 * while the player sits there, the table itself in sight (the felt's own cards
 * and chips: {@link TableProps}), and everything placed round it the way it
 * would be at a real table rather than in boxes ({@link TableArt}):
 *
 * <ul>
 *   <li><b>Over each other player's head</b>, where they sit (at the screen's
 *       edge while they are out of sight): their name, tokens and what they
 *       last did, the dealer's button, their cards while they are still in;
 *       whose turn it is lit, its clock running down; each move popping up
 *       over the one who made it; at the showdown their cards face up, the
 *       winners' in gold.</li>
 *   <li><b>In the middle</b>, large: the five cards on the table, turning over
 *       as they come, the pot over them in chips, and under them what is going
 *       on; at the end who won, the five cards that won it lifted and lit.</li>
 *   <li><b>At the foot</b>, larger still: the player's own two cards, fanned as
 *       if held, and what they make so far.</li>
 *   <li><b>Bottom right, the betting.</b> On the player's turn: its clock and
 *       Need more time; quick amounts (the least raise, half, three quarters
 *       and the whole pot, all in), a slider with - and +, the amount to type
 *       and the chips it makes; Fold, Check or Call, Bet or Raise. While others
 *       play, a move to choose in advance (check or fold, check, call, call
 *       any). Between hands, Deal me in each hand (on unless the player's time
 *       ran out, or they turn it off).</li>
 *   <li><b>Top right</b>, the table's name and blinds, and Get up.</li>
 * </ul>
 *
 * Tokens are bet straight from the player's own: each blind, call and raise is
 * taken as it is made, and a pot won is paid in when the hand ends (the host
 * says so in a toast). A hand starts once everyone sitting is ready.
 */
final class HoldemPanel {

    private final Arcade arcade;
    private final Ui ui;
    /** The table: its id, and its name until the host says it. */
    final String table;
    private final String label;
    private double opened;
    /** Where the toasts go, above the cards at the foot. */
    private float top;
    /** The raise on the slider, and the turn it was set for (a new turn starts it at the least raise again). */
    private long raiseTo = -1;
    private String raiseFor = "";
    /** The amount typed in, and whether it was being typed last frame. */
    private final Field typed = Field.digits("", 9);
    private boolean wasTyping;
    /** A move sent and not yet heard back (its turn's key): the buttons wait. */
    private String sentFor = "";
    /** More time asked for (the turn's key and how many asks were left then): not asked twice. */
    private String moreFor = "";
    private boolean myTurnBefore;
    private String myTurnKey = "";
    private int lastTick = -1;
    /** A move chosen in advance, what calling cost when it was chosen, and the betting round it is for. */
    private Betting.Ahead ahead;
    private long aheadAmount;
    private String aheadRound = "";
    private double aheadAt = -1;
    /** Ready for each hand by itself; off once the player's time ran out (they sit out till they turn it on). */
    private boolean dealMeIn = true;
    private double readySent = -10;
    /** Why the player sits out, said in the betting's place. */
    private String note = "";
    /** --open=poker+play: its turns played by themselves too (checking, calling small bets, folding). */
    private boolean autoPlay;
    private double turnAt;
    /** Esc in the middle of a hand: the lobby's menu, not up from the table ({@link #takeMenu}). */
    private boolean menu;
    /** When each card was first seen (the panel's clock), by table, hand and place: they come in from then. */
    private final Map<String, Double> seen = new HashMap<>();
    private int newThisFrame;
    /** What each seat last did, and the move popping up over them: its words and when. */
    private final Map<Integer, String> lastMoves = new HashMap<>();
    private final Map<Integer, String> popped = new HashMap<>();
    private final Map<Integer, Double> poppedAt = new HashMap<>();
    /** The table's last news, and when it came. */
    private String news = "";
    private double newsAt = -10;
    /** The players a badge is drawn for (the lobby leaves the names over their heads to the panel). */
    private final Set<Integer> badged = new HashSet<>();
    /** Where the table's plaque was drawn last (top right): the badges keep clear of it. */
    private float plaqueX = Float.MAX_VALUE, plaqueH;

    HoldemPanel(Arcade arcade, String table, String label) {
        this.arcade = arcade;
        this.ui = arcade.ui();
        this.table = table;
        this.label = label;
    }

    /** Where the toasts go: above the player's cards at the foot of the screen. */
    float top() {
        return top;
    }

    /** Whether the panel draws {@code player}'s name (a badge over their head): the lobby leaves it out then. */
    boolean drawsName(int player) {
        return badged.contains(player);
    }

    /** Whether Esc asked for the lobby's menu since last asked (it does in the middle of a hand). */
    boolean takeMenu() {
        boolean m = menu;
        menu = false;
        return m;
    }

    /** Ready for every hand by itself ({@code --open=poker+ready}); with {@code play}, its turns played too. */
    void autoReady(boolean play) {
        dealMeIn = true;
        autoPlay = play;
    }

    // ------------------------------------------------------------------ where things go

    /** Where everything goes on a screen this size ({@code k}: how much larger than at 1280 x 720). */
    private record Layout(float k, float w, float h,
                          float boardX, float boardY, float boardW, float cardW, float cardH, float gap,
                          float holeX, float holeY, float holeW, float holeH,
                          float trayX, float trayW) {

        static Layout of(Ui ui) {
            float w = ui.width(), h = ui.height();
            float k = Math.max(0.8f, Math.min(2f, Math.min(w / 1280f, h / 720f)));
            float cw = 104 * k, ch = cw * TableArt.CARD_ASPECT, gap = 12 * k;
            float bw = 5 * cw + 4 * gap;
            float trayW = Math.min(480 * k, w * 0.40f), trayX = w - trayW - 16 * k;
            float hw = 150 * k, hh = hw * TableArt.CARD_ASPECT;
            float holeX = Math.min(w * 0.47f, trayX - hw * 0.9f - 20 * k);
            float holeY = h - hh * 0.42f;
            return new Layout(k, w, h, (w - bw) / 2, h * 0.27f, bw, cw, ch, gap, holeX, holeY, hw, hh, trayX, trayW);
        }
    }

    // ------------------------------------------------------------------ the frame

    /** Draw it, and handle what is pressed; false once the player has got up (or was never sat down). */
    boolean draw(Session s, double dt) {
        opened += dt;
        newThisFrame = 0;
        Session.Table t = s.table(table);
        Protocol.TableState st = t == null ? null : t.state();
        Protocol.TableSeat me = st == null ? null : st.seatOf(s.myId());
        if (me == null && opened > 3) return false;         // (the host never sat them, or stood them up: it says why)
        Holdem.Phase phase = st == null ? Holdem.Phase.WAITING : Holdem.Phase.values()[Math.min(3, st.phase())];
        boolean inHand = me != null && me.has(Protocol.SEAT_IN_HAND) && phase == Holdem.Phase.PLAYING;
        boolean folded = inHand && me.has(Protocol.SEAT_FOLDED);
        boolean myTurn = inHand && !folded && st.actor() == me.index() && !st.dealing();
        String turnKey = st == null ? "" : st.hand() + "|" + st.street() + "|" + st.currentBet() + "|" + st.actor();
        if (myTurn && !myTurnBefore) {
            Sounds.play(SoundKeys.ui("open"), 0.8);
            turnAt = opened;
            myTurnKey = turnKey;
            lastTick = -1;
        }
        if (!myTurn && myTurnBefore) turnOver(s, st);
        myTurnBefore = myTurn;
        if (st != null && !st.news().equals(news)) {
            news = st.news();
            newsAt = opened;
        }

        Layout at = Layout.of(ui);
        badged.clear();
        if (st != null) {
            seats(s, t, st, me, phase, at);
            middle(s, t, st, me, phase, inHand, myTurn, at);
            hand(st, me, phase, at);
        } else {
            TableArt.centred(ui, TableArt.font(ui, Math.round(22 * at.k), true), "Sitting down...", at.w / 2,
                    at.boardY + at.cardH / 2, Theme.TITLE);
        }
        boolean up = plaque(st, me, phase, at);
        tray(s, t, st, me, phase, inHand, folded, myTurn, turnKey, at);
        if (up) {
            s.leaveTable(table);
            Sounds.play(SoundKeys.ui("back"));
            return false;
        }

        // Esc: up from the table between hands; in one, the lobby's menu (folding is Get up's, on purpose)
        boolean esc = !Field.anyTyping() && (ui.input().pressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE)
                || ui.input().pressed(com.larsons.game.input.Action.PAUSE));
        if (esc) {
            ui.input().consumeKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
            ui.input().consume(com.larsons.game.input.Action.PAUSE);
            if (inHand && !folded) {
                menu = true;
            } else {
                s.leaveTable(table);
                Sounds.play(SoundKeys.ui("back"));
                return false;
            }
        }
        return true;
    }

    /** The player's turn has gone: if the clock took it (they sent nothing), they sit out the next hand. */
    private void turnOver(Session s, Protocol.TableState st) {
        ahead = null;
        if (st == null || myTurnKey.equals(sentFor)) return;
        Session.Person p = s.person(s.myId());
        if (p != null && st.news().startsWith(p.name + " ran out of time")) {
            dealMeIn = false;
            note = "Your time ran out, so you sit out the next hand.";
        }
    }

    /** When the card at {@code key} was first seen, a moment apart for each new one this frame (the flop's three). */
    private double seenAt(String key) {
        Double at = seen.get(key);
        if (at == null) {
            at = opened + 0.13 * newThisFrame++;
            seen.put(key, at);
            if (seen.size() > 400) seen.clear();
        }
        return at;
    }

    // ------------------------------------------------------------------ the top right: the table, and getting up

    /** The table's name, blinds and hand, and Get up; true when Get up was pressed. */
    private boolean plaque(Protocol.TableState st, Protocol.TableSeat me, Holdem.Phase phase, Layout at) {
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(16 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String title = st == null ? label : st.label();
        String blinds = st == null ? "" : "Blinds " + st.small() + " / " + Tokens.count(st.big(), "token")
                + (st.hand() > 0 ? "  ·  hand " + st.hand() : "");
        boolean folding = me != null && phase == Holdem.Phase.PLAYING && me.has(Protocol.SEAT_IN_HAND)
                && !me.has(Protocol.SEAT_FOLDED);
        String getUp = folding ? "Get up (fold)" : "Get up";
        float bw = Math.max(86 * k, small.width(getUp) + 26 * k), bh = 30 * k;
        float tw = Math.max(name.width(title), small.width(blinds));
        float pw = tw + bw + 44 * k, ph = 54 * k;
        float x = at.w - pw - 16 * k, y = 14 * k;
        plaqueX = x;
        plaqueH = y + ph;
        TableArt.shadow(ui, x, y + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, pw, ph, 12 * k, Theme.withAlpha(Theme.PANEL, 0.82f));
        TableArt.round(ui, x + 2, y + 2, pw - 4, ph * 0.4f, 10 * k, Theme.withAlpha(Theme.TITLE, 0.04f));
        TableArt.shadowed(ui, name, title, x + 16 * k, y + 8 * k, TableArt.GOLD);
        ui.text(small, blinds, x + 16 * k, y + 10 * k + name.lineHeight(), Theme.HINT);
        return TableArt.button(ui, getUp, small, x + pw - bw - 12 * k, y + (ph - bh) / 2, bw, bh, Theme.BRASS_LIGHT,
                true, false);
    }

    // ------------------------------------------------------------------ the others round the table

    /** A player's badge: whose, and where it goes this frame. */
    private static final class Badge {
        final Protocol.TableSeat seat;
        float x, y, w, h;
        /** Off the screen's left (-1) or right (1) edge, where it is shown; 0: in sight. */
        int off;

        Badge(Protocol.TableSeat seat) {
            this.seat = seat;
        }
    }

    /** The others at the table: a badge over each one's head (or at the screen's edge when out of sight). */
    private void seats(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me, Holdem.Phase phase,
                       Layout at) {
        World world = s.world();
        Stage stage = arcade.stage();
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(14 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        List<Badge> list = new ArrayList<>();
        for (Protocol.TableSeat seat : st.seats()) {
            if (me != null && seat.player() == me.player()) continue;
            if (seat.has(Protocol.SEAT_LEFT)) continue;         // (got up: their chair is empty now)
            notePop(seat, phase);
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
            b.w = Math.max(124 * k, nameW + 52 * k);
            b.h = 44 * k;
            double[] there = stage.seen(px, py + 1.45, pz);
            if (there == null) there = new double[]{px, py + 1.45, pz};
            float[] on = stage.camera.project(there[0], there[1], there[2], at.w, at.h);
            float cx, by;
            if (on == null || on[2] > 1 || on[0] < 0 || on[0] > at.w) {
                // out of sight: at the edge on its side, level with where its head would be
                boolean left;
                if (on != null && on[2] <= 1) {
                    left = on[0] < 0;
                } else {
                    double yaw = stage.camera.yaw;
                    double dx = there[0] - stage.camera.x, dz = there[2] - stage.camera.z;
                    left = dx * Math.cos(yaw) - dz * Math.sin(yaw) > 0;
                }
                b.off = left ? -1 : 1;
                cx = left ? 0 : at.w;
                by = on != null && on[2] <= 1 ? on[1] : at.h * 0.3f;
            } else {
                cx = on[0];
                by = on[1];
            }
            float edge = b.off != 0 ? 26 * k : 10 * k;
            b.x = Math.max(edge, Math.min(at.w - b.w - edge, cx - b.w / 2));
            b.y = Math.max(10 * k, Math.min(at.h * 0.5f, by - b.h - 6 * k));
            list.add(b);
        }
        // apart where they would overlap, and clear of what is at the top (the lobby's name, the table's plaque)
        list.sort((a, b) -> Float.compare(a.x, b.x));
        float hud = 330 * Math.min(1, k), hudH = 88;
        for (int i = 0; i < list.size(); i++) {
            Badge b = list.get(i);
            float extra = extraBelow(b.seat, st, phase, k);
            for (int pass = 0; pass < 3; pass++) {
                if (b.x < hud && b.y < hudH) b.y = hudH;
                // (and its move popping up over it clear of the plaque too)
                if (b.x + b.w > plaqueX - 8 && b.y < plaqueH + 40 * k) b.y = plaqueH + 40 * k;
                for (int j = 0; j < i; j++) {
                    Badge o = list.get(j);
                    float oh = o.h + extraBelow(o.seat, st, phase, k);
                    if (b.x < o.x + o.w + 4 && o.x < b.x + b.w + 4 && b.y < o.y + oh + 4 && o.y < b.y + b.h + extra + 4) {
                        b.y = o.y + oh + 6 * k;
                    }
                }
            }
        }
        double left = t.left();
        for (Badge b : list) {
            badge(s, st, b, phase, left, name, small, k);
            badged.add(b.seat.player());
        }
        // (the moves popping up over them last, over every badge)
        if (phase == Holdem.Phase.PLAYING) for (Badge b : list) pop(b, k);
    }

    /**
     * What the seat at {@code b} just did, rising and fading: over its badge, or beside it (toward the
     * middle) when it is at the screen's edge, where the badges stand one over another.
     */
    private void pop(Badge b, float k) {
        Protocol.TableSeat seat = b.seat;
        Double when = poppedAt.get(seat.index());
        String said = popped.get(seat.index());
        if (when == null || said == null) return;
        double age = opened - when;
        if (age >= 2.4) return;
        float rise = (float) Math.min(1, age / 0.25);
        float fade = (float) Math.max(0, Math.min(1, (2.4 - age) / 0.6));
        Font f = TableArt.font(ui, Math.round(14 * k), true);
        float pw = f.width(said) + 22 * k, ph = f.lineHeight() + 10 * k;
        float px, py;
        if (b.off != 0) {
            px = b.off < 0 ? b.x + b.w + 10 * k + 8 * k * rise : b.x - pw - 10 * k - 8 * k * rise;
            py = b.y + (b.h - ph) / 2;
        } else {
            px = b.x + (b.w - pw) / 2;
            py = b.y - ph - 4 * k - 8 * k * rise;
        }
        float[] tone = moveColour(seat.last());
        TableArt.shadow(ui, px, py + 2, pw, ph, 8 * k, Theme.withAlpha(Theme.SOOT, 0.5f * fade));
        TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(tone, 0.95f * fade));
        ui.text(f, said, px + 11 * k, py + 5 * k, Theme.withAlpha(Theme.SOOT, fade));
    }

    /** How much is drawn under a badge: its clock, its bet in chips, or its cards shown at the end. */
    private float extraBelow(Protocol.TableSeat seat, Protocol.TableState st, Holdem.Phase phase, float k) {
        if (phase == Holdem.Phase.RESULTS && Cards.real(seat.card0())) return 66 * k;
        if (phase == Holdem.Phase.RESULTS && seat.won() > 0) return 30 * k;
        if (phase == Holdem.Phase.PLAYING && seat.bet() > 0) return 32 * k;
        return 8 * k;
    }

    /** A seat's move, when it has just made one: it pops up over them. */
    private void notePop(Protocol.TableSeat seat, Holdem.Phase phase) {
        String move = phase == Holdem.Phase.PLAYING ? lastMove(seat) : "";
        String before = lastMoves.put(seat.index(), move);
        if (!move.isEmpty() && !move.equals(before)) {
            popped.put(seat.index(), capital(move));
            poppedAt.put(seat.index(), opened);
        }
    }

    /** One player's badge, and what goes with it: their move popping up, their clock, bet, winnings and cards. */
    private void badge(Session s, Protocol.TableState st, Badge b, Holdem.Phase phase, double left, Font name,
                       Font small, float k) {
        Protocol.TableSeat seat = b.seat;
        Session.Person p = s.person(seat.player());
        boolean acting = phase == Holdem.Phase.PLAYING && st.actor() == seat.index() && !st.dealing();
        boolean out = seat.has(Protocol.SEAT_FOLDED) || (phase == Holdem.Phase.PLAYING && !seat.has(Protocol.SEAT_IN_HAND));
        boolean winner = phase == Holdem.Phase.RESULTS && seat.won() > 0;
        float a = out ? 0.62f : 1f;
        float x = b.x, y = b.y, w = b.w, h = b.h;
        // the badge: soft and dark, lit pink while it is their turn, gold when they won
        TableArt.shadow(ui, x, y + 3, w, h, 9 * k, Theme.withAlpha(Theme.SOOT, 0.55f * a));
        if (acting) {
            float pulse = 0.55f + 0.25f * (float) Math.sin(opened * 5);
            TableArt.shadow(ui, x - 2, y - 2, w + 4, h + 4, 12 * k, Theme.withAlpha(Theme.ACCENT, pulse));
        }
        if (winner) TableArt.shadow(ui, x - 2, y - 2, w + 4, h + 4, 14 * k, Theme.withAlpha(TableArt.GOLD, 0.7f));
        float[] edge = acting ? Theme.ACCENT : winner ? TableArt.GOLD : Theme.withAlpha(Theme.BRASS, 0.35f);
        TableArt.roundEdged(ui, x, y, w, h, 11 * k, acting || winner ? 2 : 1, Theme.withAlpha(edge, edge[3] * a),
                Theme.withAlpha(Theme.PANEL, 0.86f));
        float tx = x + 10 * k;
        if (seat.index() == st.button() && st.hand() > 0) {
            dealerButton(x + 2 * k, y + 2 * k, 9 * k);
            tx += 10 * k;
        }
        String who = p == null ? "Someone" : p.name;
        String plate = p == null ? null : Plates.of(p.look);
        float nameW = w - (tx - x) - 34 * k;
        if (plate != null && !out) {
            String n = Ui.fit(name, who, nameW - 16);
            Plates.draw(ui, name, n, plate, tx - 2, y + 4 * k, Plates.width(name, n), name.lineHeight() + 4, 1,
                    Theme.TITLE);
        } else {
            ui.text(name, Ui.fit(name, who, nameW), tx, y + 5 * k, out ? Theme.ITEM_DISABLED : Theme.TITLE);
        }
        // their cards while they are in (face down: two small backs at the right)
        boolean holding = (phase == Holdem.Phase.PLAYING || phase == Holdem.Phase.RESULTS)
                && seat.has(Protocol.SEAT_IN_HAND) && !seat.has(Protocol.SEAT_FOLDED) && seat.card0() != Cards.NONE;
        if (holding && !Cards.real(seat.card0())) {
            Path assets = arcade.settings().assets;
            float cw = 13 * k, ch = cw * TableArt.CARD_ASPECT;
            float cx = x + w - 18 * k, cy = y + 4 * k + ch / 2;
            TableArt.card(ui, assets, Cards.HIDDEN, cx - 3 * k, cy, cw, ch, -0.18, 0, 1, null);
            TableArt.card(ui, assets, Cards.HIDDEN, cx + 3 * k, cy + 1, cw, ch, 0.16, 0, 1, null);
        }
        // their tokens, and how they stand
        float ry = y + h - small.lineHeight() - 5 * k;
        TableArt.chip(ui, 3, tx + 5 * k, ry + small.lineHeight() / 2 - 1, 5 * k, a);
        String tokens = String.format(Locale.ROOT, "%,d", seat.tokens());
        ui.text(small, tokens, tx + 14 * k, ry, out ? Theme.ITEM_DISABLED : Theme.ITEM);
        String what;
        float[] c;
        switch (phase) {
            case WAITING, COUNTDOWN -> {
                what = seat.has(Protocol.SEAT_READY) ? "dealt in" : "sitting out";
                c = seat.has(Protocol.SEAT_READY) ? Theme.OK : Theme.ITEM_DISABLED;
            }
            case PLAYING -> {
                if (!seat.has(Protocol.SEAT_IN_HAND)) {
                    what = seat.has(Protocol.SEAT_READY) ? "next hand" : "sitting out";
                    c = Theme.ITEM_DISABLED;
                } else if (seat.has(Protocol.SEAT_FOLDED)) {
                    what = "folded";
                    c = Theme.ITEM_DISABLED;
                } else if (acting) {
                    what = String.format(Locale.ROOT, "%.0f s", Math.ceil(left));
                    c = left < 10 ? Theme.WARNING : Theme.ACCENT;
                } else if (seat.has(Protocol.SEAT_ALL_IN)) {
                    what = "all in";
                    c = Theme.WARNING;
                } else {
                    what = moveWord(seat.last());
                    c = Theme.ITEM_SELECTED;
                }
            }
            default -> {
                if (seat.won() > 0) {
                    what = "won";
                    c = TableArt.GOLD;
                } else if (seat.has(Protocol.SEAT_SHOWN) && seat.hand() >= 0) {
                    what = HandRank.kindName(HandRank.kind(seat.hand()));
                    c = Theme.ITEM;
                } else {
                    what = seat.has(Protocol.SEAT_READY) ? "dealt in" : seat.has(Protocol.SEAT_FOLDED) ? "folded" : "";
                    c = seat.has(Protocol.SEAT_READY) ? Theme.OK : Theme.ITEM_DISABLED;
                }
            }
        }
        float left0 = tx + 14 * k + small.width(tokens) + 8 * k;
        what = Ui.fit(small, what, x + w - 10 * k - left0);
        ui.text(small, what, x + w - 10 * k - small.width(what), ry, c);
        if (b.off != 0) {
            // (out of sight: which way to look for them)
            String arrow = b.off < 0 ? "◀" : "▶";
            float r = 9 * k, ax = b.off < 0 ? x - r - 4 * k : x + w + r + 4 * k, ay = y + h / 2;
            TableArt.dot(ui, ax, ay, r, Theme.withAlpha(Theme.PANEL, 0.85f));
            ui.text(small, arrow, ax - small.width(arrow) / 2 + (b.off < 0 ? -1 : 1), ay - small.lineHeight() / 2,
                    Theme.withAlpha(Theme.HINT, 0.9f));
        }

        // under it: their clock, their bet, what they won, their cards shown
        float uy = y + h + 4 * k;
        if (acting) {
            double frac = Math.max(0, Math.min(1, left / Math.max(1, st.turn())));
            TableArt.pill(ui, x + 6 * k, uy, w - 12 * k, 5 * k, Theme.withAlpha(Theme.SOOT, 0.7f));
            TableArt.pill(ui, x + 6 * k, uy, (float) ((w - 12 * k) * frac), 5 * k, left < 10 ? Theme.WARNING : Theme.ACCENT);
            uy += 9 * k;
        }
        if (phase == Holdem.Phase.PLAYING && seat.bet() > 0) {
            chipsPill(seat.bet(), x + w / 2, uy, small, k, Theme.ITEM_SELECTED, "");
        } else if (winner) {
            chipsPill(seat.won(), x + w / 2, uy, small, k, TableArt.GOLD, "+");
        }
        if (phase == Holdem.Phase.RESULTS && Cards.real(seat.card0())) {
            Path assets = arcade.settings().assets;
            float cw = 36 * k, ch = cw * TableArt.CARD_ASPECT;
            float cy = uy + (winner ? 26 * k : 2 * k) + ch / 2;
            float[] glow = winner ? Theme.withAlpha(TableArt.GOLD, 0.8f) : null;
            double since = opened - seenAt(st.id() + "|" + st.hand() + "|s" + seat.index());
            double shown = Math.min(1, since / 0.45);
            TableArt.card(ui, assets, seat.card0(), x + w / 2 - cw * 0.36f, cy, cw, ch, -0.09, shown, 1, glow);
            TableArt.card(ui, assets, seat.card1(), x + w / 2 + cw * 0.36f, cy, cw, ch, 0.09, shown, 1, glow);
        }
    }

    /** A move's colour: a fold grey, a check or call cool, a bet or raise warm, all in hot. */
    private static float[] moveColour(int last) {
        return switch (last) {
            case Holdem.FOLD -> Theme.rgb(170, 172, 196, 1);
            case Holdem.CHECK, Holdem.CALL -> Theme.rgb(120, 230, 255, 1);
            case Holdem.ALL_IN -> Theme.rgb(255, 120, 120, 1);
            case Holdem.BET, Holdem.RAISE -> Theme.rgb(255, 214, 102, 1);
            default -> Theme.rgb(220, 220, 240, 1);
        };
    }

    /** {@code amount} on a small pill with a chip at its left, its middle at {@code cx}. */
    private void chipsPill(long amount, float cx, float y, Font f, float k, float[] c, String sign) {
        String n = sign + String.format(Locale.ROOT, "%,d", amount);
        float chipsW = TableArt.stackWidth(amount, 6 * k);
        float pw = f.width(n) + chipsW + 22 * k, ph = f.lineHeight() + 8 * k;
        float px = cx - pw / 2;
        TableArt.shadow(ui, px, y + 2, pw, ph, 6 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.pill(ui, px, y, pw, ph, Theme.withAlpha(Theme.SOOT, 0.78f));
        TableArt.stack(ui, amount, px + 7 * k, y + ph - 3 * k, 6 * k, 3, 1);
        ui.text(f, n, px + 7 * k + chipsW + 6 * k, y + 4 * k, c);
    }

    /** The dealer's button: an ivory disc with a D, {@code r} in radius, its top-left corner at (x, y). */
    private void dealerButton(float x, float y, float r) {
        float cx = x + r, cy = y + r;
        TableArt.dot(ui, cx + 1, cy + 2, r + 1, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.dot(ui, cx, cy, r, TableArt.IVORY);
        TableArt.dot(ui, cx, cy, r * 0.78f, Theme.rgb(220, 196, 140, 1));
        TableArt.dot(ui, cx, cy, r * 0.66f, TableArt.IVORY);
        Font f = TableArt.font(ui, Math.max(8, Math.round(r * 1.1f)), true);
        ui.text(f, "D", cx - f.width("D") / 2, cy - f.lineHeight() / 2, Theme.rgb(30, 26, 24, 1));
    }

    /** What a seat did last this betting round, shortly ("call 4", "raise to 12", "big blind 2"). */
    static String lastMove(Protocol.TableSeat seat) {
        long a = seat.lastAmount();
        return switch (seat.last()) {
            case Holdem.CHECK -> "check";
            case Holdem.CALL -> "call " + a;
            case Holdem.RAISE -> "raise to " + a;
            case Holdem.BET -> "bet " + a;
            case Holdem.ALL_IN -> "all in " + a;
            case Holdem.SMALL_BLIND -> "small blind " + a;
            case Holdem.BIG_BLIND -> "big blind " + a;
            case Holdem.FOLD -> "folded";
            default -> "";
        };
    }

    /** A move in a word, for a badge (its amount is on the chips under it, and popped up when it was made). */
    static String moveWord(int last) {
        return switch (last) {
            case Holdem.CHECK -> "check";
            case Holdem.CALL -> "call";
            case Holdem.RAISE -> "raise";
            case Holdem.BET -> "bet";
            case Holdem.ALL_IN -> "all in";
            case Holdem.SMALL_BLIND -> "small blind";
            case Holdem.BIG_BLIND -> "big blind";
            case Holdem.FOLD -> "folded";
            default -> "";
        };
    }

    // ------------------------------------------------------------------ the middle: the board, the pot, the news

    private void middle(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me, Holdem.Phase phase,
                        boolean inHand, boolean myTurn, Layout at) {
        float k = at.k;
        Path assets = arcade.settings().assets;
        boolean live = phase == Holdem.Phase.PLAYING || phase == Holdem.Phase.RESULTS;
        int[] board = live ? st.board() : new int[0];
        Set<Integer> winning = phase == Holdem.Phase.RESULTS ? winningFive(st) : Set.of();
        boolean showdown = !winning.isEmpty();
        for (int i = 0; i < 5; i++) {
            float x = at.boardX + i * (at.cardW + at.gap), y = at.boardY;
            if (i >= board.length) {
                if (board.length >= 3) TableArt.slot(ui, x, y, at.cardW, at.cardH, 0.8f);
                continue;
            }
            double since = opened - seenAt(st.id() + "|" + st.hand() + "|b" + i);
            double shown = Math.max(0, Math.min(1, since / 0.5));
            boolean wins = winning.contains(board[i]);
            float lift = wins ? 10 * k : 0;
            float alpha = showdown && !wins ? 0.55f : 1;
            float[] glow = wins ? Theme.withAlpha(TableArt.GOLD, 0.85f) : null;
            // (a new card drops onto its place as it turns over)
            float drop = (float) Math.max(0, 1 - since / 0.3) * 14 * k;
            TableArt.card(ui, assets, board[i], x + at.cardW / 2, y + at.cardH / 2 - lift - drop, at.cardW, at.cardH,
                    0, shown, alpha, glow);
        }

        // the pot, over the cards: in chips and in words
        Font big = TableArt.font(ui, Math.round(24 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), true);
        long pot = 0;
        if (phase == Holdem.Phase.PLAYING) pot = st.pot();
        else if (phase == Holdem.Phase.RESULTS) for (Protocol.TablePot p : st.pots()) pot += p.amount();
        if (pot > 0) {
            String n = String.format(Locale.ROOT, "%,d", pot);
            String what = phase == Holdem.Phase.RESULTS && st.pots().size() > 1 ? st.pots().size() + " POTS" : "POT";
            float chipsW = TableArt.stackWidth(pot, 10 * k);
            float pw = chipsW + small.width(what) + big.width(n) + 50 * k, ph = big.lineHeight() + 12 * k;
            float px = at.w / 2 - pw / 2, py = at.boardY - ph - 14 * k;
            TableArt.shadow(ui, px, py + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.55f));
            TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(Theme.SOOT, 0.8f));
            TableArt.stack(ui, pot, px + 14 * k, py + ph - 6 * k, 10 * k, 6, 1);
            float wx = px + 22 * k + chipsW;
            ui.text(small, what, wx, py + (ph - small.lineHeight()) / 2 + 1, Theme.withAlpha(TableArt.GOLD, 0.85f));
            TableArt.shadowed(ui, big, n, wx + small.width(what) + 8 * k, py + 6 * k, TableArt.GOLD);
        }

        // under the cards: what is going on, and what just happened (at the end: who won)
        float sy = at.boardY + at.cardH + 16 * k;
        Font line = TableArt.font(ui, Math.round(22 * k), true);
        Font sub = TableArt.font(ui, Math.round(16 * k), false);
        if (phase == Holdem.Phase.RESULTS && !st.news().isEmpty()) {
            String[] two = winnerLines(st.news());
            Font won = TableArt.font(ui, Math.round(26 * k), true);
            backdrop(Math.max(won.width(two[0]), sub.width(two[1])), sy, won.lineHeight() + (two[1].isEmpty() ? 0
                    : 34 * k), at, 0.6f);
            TableArt.centred(ui, won, two[0], at.w / 2, sy, TableArt.GOLD);
            if (!two[1].isEmpty()) {
                TableArt.centred(ui, sub, two[1], at.w / 2, sy + 34 * k, Theme.TITLE);
            }
            return;
        }
        String state = state(s, t, st, me, phase, inHand, myTurn);
        double age = opened - newsAt;
        boolean saying = !news.isEmpty() && age < 7 && phase == Holdem.Phase.PLAYING;
        float a = saying ? (float) Math.max(0, Math.min(1, (7 - age) / 1.5)) : 0;
        backdrop(Math.max(line.width(state), saying ? sub.width(news) : 0), sy, line.lineHeight()
                + (saying ? 30 * k * a + 4 * k : 0), at, 0.5f);
        TableArt.centred(ui, line, state, at.w / 2, sy, myTurn ? Theme.ACCENT : Theme.TITLE);
        if (saying) TableArt.centred(ui, sub, news, at.w / 2, sy + 30 * k, Theme.withAlpha(Theme.HINT, 0.9f * a));
    }

    /** A soft dark band behind words {@code w} wide and {@code h} high in the middle, so they read over the felt. */
    private void backdrop(float w, float y, float h, Layout at, float alpha) {
        float k = at.k;
        TableArt.shadow(ui, at.w / 2 - w / 2 - 10 * k, y + 2 * k, w + 20 * k, h, 22 * k,
                Theme.withAlpha(Theme.SOOT, alpha));
    }

    /** "Neon wins 175 tokens with full house, threes over eights" as two lines: who won, and with what. */
    static String[] winnerLines(String news) {
        int at = news.indexOf(", each with ");
        int skip = ", each with ".length();
        if (at < 0) {
            at = news.indexOf(" with ");
            skip = " with ".length();
        }
        if (at < 0) return new String[]{news, ""};
        String hand = news.substring(at + skip);
        return new String[]{news.substring(0, at), (at == news.indexOf(", each with ") ? "Each with " + hand
                : capital(hand))};
    }

    /**
     * The cards on the table that are in the best winner's five at a showdown (empty when nobody showed: the
     * hand was folded to someone).
     */
    private static Set<Integer> winningFive(Protocol.TableState st) {
        int[] board = st.board();
        if (board.length < 5) return Set.of();
        int best = -1;
        int[] five = null;
        for (Protocol.TableSeat seat : st.seats()) {
            if (!seat.has(Protocol.SEAT_WINNER) || !Cards.real(seat.card0()) || !Cards.real(seat.card1())) continue;
            HandRank.Best b = HandRank.of(new int[]{seat.card0(), seat.card1()}, board);
            if (b.value() > best) {
                best = b.value();
                five = b.five();
            }
        }
        if (five == null) return Set.of();
        Set<Integer> out = new HashSet<>();
        for (int c : five) out.add(c);
        return out;
    }

    /** The line saying what is going on. */
    private String state(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me, Holdem.Phase phase,
                         boolean inHand, boolean myTurn) {
        int seated = 0, ready = 0;
        List<String> out = new ArrayList<>();
        for (Protocol.TableSeat seat : st.seats()) {
            if (seat.has(Protocol.SEAT_LEFT)) continue;
            seated++;
            if (seat.has(Protocol.SEAT_READY)) {
                ready++;
            } else {
                Session.Person p = s.person(seat.player());
                out.add(seat.player() == s.myId() ? "you" : p == null ? "someone" : p.name);
            }
        }
        return switch (phase) {
            case WAITING -> seated < 2 ? "Waiting for someone else to sit down"
                    : waitingFor(out, ready, seated);
            case COUNTDOWN -> String.format(Locale.ROOT, "Dealing in %.0f...", Math.max(1, Math.ceil(t.left())));
            case PLAYING -> {
                if (st.dealing()) yield st.street() == Holdem.PREFLOP ? "The flop..." : "The " + street(st.street() + 1)
                        + "...";
                if (myTurn) yield "Your turn";
                Protocol.TableSeat actor = st.seat(st.actor());
                Session.Person p = actor == null ? null : s.person(actor.player());
                String who = p == null ? "Someone" : p.name;
                yield capital(street(st.street())) + "  ·  " + (actor == null ? "" : who + "'s turn")
                        + (inHand || me == null ? "" : "  ·  you're in the next hand");
            }
            case RESULTS -> "Hand over";
        };
    }

    /** "Waiting for Neon to be dealt in": who the next hand waits on, by name while they are few. */
    static String waitingFor(List<String> out, int ready, int seated) {
        if (out.isEmpty()) return "Dealing soon...";
        if (out.size() == 1) return "Waiting for " + out.get(0) + " to be dealt in";
        if (out.size() == 2) return "Waiting for " + out.get(0) + " and " + out.get(1) + " to be dealt in";
        return "Waiting for everyone to be dealt in (" + ready + " of " + seated + ")";
    }

    private static String street(int street) {
        return switch (street) {
            case Holdem.PREFLOP -> "before the flop";
            case Holdem.FLOP -> "flop";
            case Holdem.TURN -> "turn";
            case Holdem.RIVER -> "river";
            default -> "showdown";
        };
    }

    // ------------------------------------------------------------------ the foot: the player's own two cards

    private void hand(Protocol.TableState st, Protocol.TableSeat me, Holdem.Phase phase, Layout at) {
        float k = at.k;
        float hw = at.holeW, hh = at.holeH;
        // (the toasts go just over where the words over the cards go: H - lift = top - 12, 34 high)
        Font f = TableArt.font(ui, Math.round(17 * k), true);
        float ph = f.lineHeight() + 10 * k, py = at.holeY - hh * 0.5f - ph - 16 * k;
        top = py - 30;
        boolean live = phase == Holdem.Phase.PLAYING || phase == Holdem.Phase.RESULTS;
        if (me == null || !live || !me.has(Protocol.SEAT_IN_HAND) || me.card0() == Cards.NONE) return;
        int[] mine = {me.card0(), me.card1()};
        if (!Cards.real(mine[0]) || !Cards.real(mine[1])) return;
        Path assets = arcade.settings().assets;
        boolean folded = me.has(Protocol.SEAT_FOLDED);
        Set<Integer> winning = phase == Holdem.Phase.RESULTS && me.has(Protocol.SEAT_WINNER) ? winningFive(st) : Set.of();
        boolean won = me.has(Protocol.SEAT_WINNER) && phase == Holdem.Phase.RESULTS;
        // (the pointer over them: they lift, as cards are peeked at)
        boolean peek = ui.hover(at.holeX - hw, at.holeY - hh / 2, 2 * hw, hh);
        double[] turns = {-0.11, 0.09};
        float[] offs = {-0.31f, 0.31f};
        for (int i = 0; i < 2; i++) {
            double since = opened - seenAt(st.id() + "|" + st.hand() + "|h" + i);
            double in = Math.max(0, Math.min(1, since / 0.42));
            double e = 1 - Math.pow(1 - in, 3);
            double shown = Math.max(0, Math.min(1, (since - 0.3) / 0.4));
            float cx = at.holeX + offs[i] * hw, cy = at.holeY;
            cy += (float) (1 - e) * hh * 0.9f;
            if (folded) cy += hh * 0.22f;
            if (peek && !folded) cy -= 12 * k;
            boolean lit = won && (winning.isEmpty() || winning.contains(mine[i]));
            float[] glow = lit ? Theme.withAlpha(TableArt.GOLD, 0.9f) : null;
            TableArt.card(ui, assets, mine[i], cx, cy, hw, hh, turns[i] * e, shown, folded ? 0.5f : 1, glow);
        }
        if (st.button() == me.index() && st.hand() > 0) {
            dealerButton(at.holeX + hw * 0.86f, at.holeY - hh * 0.5f - 4 * k, 13 * k);
        }
        // what they make so far, over them
        String what = handSoFar(mine, live ? st.board() : new int[0]);
        if (folded) what = "Folded  ·  " + what;
        float pw = f.width(what) + 30 * k, px = at.holeX - pw / 2;
        TableArt.shadow(ui, px, py + 2, pw, ph, 8 * k, Theme.withAlpha(Theme.SOOT, 0.55f));
        TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(Theme.SOOT, 0.8f));
        ui.text(f, what, px + 15 * k, py + 5 * k, folded ? Theme.ITEM_DISABLED : won ? TableArt.GOLD : Theme.ITEM_SELECTED);
    }

    /** What the player's two cards make with the board so far ("Pair of jacks", "Flush, ace high"). */
    static String handSoFar(int[] hole, int[] board) {
        if (board.length >= 3) return HandRank.of(hole, board).describe();
        if (Cards.rank(hole[0]) == Cards.rank(hole[1])) return "Pair of " + Cards.rankPlural(Cards.rank(hole[0]));
        int hi = Math.max(Cards.rank(hole[0]), Cards.rank(hole[1])), lo = Math.min(Cards.rank(hole[0]), Cards.rank(hole[1]));
        return capital(Cards.rankName(hi)) + "-" + Cards.rankName(lo)
                + (Cards.suit(hole[0]) == Cards.suit(hole[1]) ? ", suited" : "");
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    // ------------------------------------------------------------------ bottom right: the betting

    private void tray(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me, Holdem.Phase phase,
                      boolean inHand, boolean folded, boolean myTurn, String turnKey, Layout at) {
        if (me == null || st == null) return;
        float k = at.k, pad = 14 * k, gap = 10 * k;
        float x = at.trayX, w = at.trayW, cw = w - 2 * pad;
        boolean allIn = inHand && !folded && me.has(Protocol.SEAT_ALL_IN);
        long toCall = Math.max(0, st.currentBet() - me.bet());
        long most = me.bet() + me.tokens();
        boolean canRaise = myTurn && me.has(Protocol.SEAT_CAN_RAISE) && most > st.currentBet();
        float headH = 42 * k, rowH = 52 * k, presetH = 30 * k, sizerH = 40 * k;
        float h;
        if (myTurn) h = pad + headH + gap + (canRaise ? presetH + gap + sizerH + 12 * k : 0) + rowH + pad;
        else if (inHand && !folded && !allIn) h = pad + headH + gap + 44 * k + pad;
        else h = pad + headH + gap + rowH + pad;
        float y = at.h - h - 16 * k;
        TableArt.shadow(ui, x, y + 4, w, h, 16 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.round(ui, x, y, w, h, 18 * k, Theme.withAlpha(Theme.PANEL, 0.84f));
        TableArt.round(ui, x + 2, y + 2, w - 4, Math.min(h * 0.3f, 60 * k), 16 * k, Theme.withAlpha(Theme.TITLE, 0.035f));
        if (myTurn) {
            float pulse = 0.5f + 0.2f * (float) Math.sin(opened * 3);
            TableArt.halo(ui, x, y, w, h, 10 * k, Theme.withAlpha(Theme.ACCENT, pulse));
        }
        float cx = x + pad, cy = y + pad;
        if (myTurn) {
            turn(s, t, st, me, toCall, most, canRaise, turnKey, cx, cy, cw, headH, presetH, sizerH, rowH, gap, k);
        } else if (inHand && !folded && !allIn) {
            waiting(s, t, st, me, toCall, cx, cy, cw, headH, gap, k);
        } else {
            between(s, t, st, me, phase, inHand, folded, allIn, cx, cy, cw, headH, rowH, gap, k);
        }
    }

    /** The head of the tray when it is not the player's turn: their tokens in chips, and a word to its right. */
    private void stackHead(Protocol.TableSeat me, String right, float[] rc, float x, float y, float w, float h, float k) {
        Font big = TableArt.font(ui, Math.round(22 * k), true);
        Font small = TableArt.font(ui, Math.round(13 * k), false);
        float chipsW = Math.max(26 * k, TableArt.stackWidth(Math.max(1, me.tokens()), 9 * k));
        TableArt.stack(ui, Math.max(1, me.tokens()), x, y + h - 6 * k, 9 * k, 5, me.tokens() > 0 ? 1 : 0.4f);
        String n = String.format(Locale.ROOT, "%,d", me.tokens());
        float nx = x + chipsW + 10 * k;
        TableArt.shadowed(ui, big, n, nx, y + (h - big.lineHeight()) / 2 - 2 * k, TableArt.GOLD);
        ui.text(small, me.tokens() == 1 ? "token" : "tokens", nx + big.width(n) + 6 * k,
                y + (h - small.lineHeight()) / 2 + 1, Theme.HINT);
        if (right != null && !right.isEmpty()) {
            float rx = nx + big.width(n) + small.width("tokens") + 24 * k;
            String r = Ui.fit(small, right, x + w - rx);
            ui.text(small, r, x + w - small.width(r), y + (h - small.lineHeight()) / 2 + 1, rc);
        }
    }

    /** The player's turn: its clock and More time, the quick amounts, the slider, and Fold, Call, Raise. */
    private void turn(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me, long toCall, long most,
                      boolean canRaise, String key, float x, float y, float w, float headH, float presetH,
                      float sizerH, float rowH, float gap, float k) {
        long least = Math.min(st.minRaiseTo(), most);
        if (!key.equals(raiseFor)) {
            raiseFor = key;
            raiseTo = least;
            Field.stopTyping();
        }
        raiseTo = Betting.clamp(raiseTo, least, most);
        boolean waiting = key.equals(sentFor);
        double left = t.left();
        // --- the clock, and asking for more time
        float r = headH * 0.42f, rcx = x + r + 2 * k, rcy = y + headH / 2;
        double frac = left / Math.max(1, st.turn());
        boolean hurry = left < 10;
        float[] clock = hurry ? Theme.WARNING : Theme.ACCENT;
        if (hurry) {
            float pulse = 0.35f + 0.3f * (float) Math.abs(Math.sin(opened * 4));
            TableArt.shadow(ui, rcx - r, rcy - r, 2 * r, 2 * r, 10 * k, Theme.withAlpha(Theme.WARNING, pulse));
            int tick = (int) Math.ceil(left);
            if (tick != lastTick && tick <= 5 && tick > 0) Sounds.play(SoundKeys.ui("hover"), 0.6);
            lastTick = tick;
        }
        TableArt.dot(ui, rcx, rcy, r + 3 * k, Theme.withAlpha(Theme.SOOT, 0.7f));
        TableArt.dotRing(ui, rcx, rcy, r - 1 * k, 30, frac, 1.9f * k, clock);
        Font num = TableArt.font(ui, Math.round(15 * k), true);
        String secs = String.format(Locale.ROOT, "%.0f", Math.ceil(left));
        ui.text(num, secs, rcx - num.width(secs) / 2, rcy - num.lineHeight() / 2, hurry ? Theme.WARNING : Theme.TITLE);
        Font head = TableArt.font(ui, Math.round(19 * k), true);
        Font small = TableArt.font(ui, Math.round(13 * k), false);
        float tx = rcx + r + 12 * k;
        TableArt.shadowed(ui, head, "Your turn", tx, y + 1 * k, Theme.ACCENT);
        String owe = (toCall > 0 ? Tokens.count(Math.min(toCall, me.tokens()), "token") + " to call" : "Nothing to call")
                + "  ·  you have " + String.format(Locale.ROOT, "%,d", me.tokens());
        ui.text(small, owe, tx, y + head.lineHeight() + 4 * k, Theme.HINT);
        int more = me.more();
        String moreKey = key + "|" + more;
        float mw = 172 * k, mh = 32 * k;
        String ml = more > 0 ? String.format(Locale.ROOT, "Need more time +%.0f s", Holdem.MORE_TIME)
                : "No more time this hand";
        if (TableArt.button(ui, ml, small, x + w - mw, y + (headH - mh) / 2, mw, mh, Theme.BRASS_LIGHT,
                more > 0 && !moreKey.equals(moreFor) && !waiting, false)) {
            s.tableMoreTime(table);
            moreFor = moreKey;
            Sounds.play(SoundKeys.ui("select"));
        }
        if (more > 0) {
            String times = more == 1 ? "once more this hand" : more + " times this hand";
            ui.text(TableArt.font(ui, Math.round(11 * k), false), times, x + w - mw + (mw - TableArt.font(ui,
                    Math.round(11 * k), false).width(times)) / 2, y + (headH + mh) / 2 + 2 * k, Theme.ITEM_DISABLED);
        }
        float cy = y + headH + gap;

        int action = -1;
        long amount = 0;
        // --- the quick amounts, and the slider (only when a raise is open to the player)
        if (canRaise) {
            long pot = st.pot();
            List<Betting.Preset> presets = Betting.presets(st.currentBet(), pot, toCall, least, most);
            float pw = (w - (presets.size() - 1) * 8 * k) / presets.size();
            for (int i = 0; i < presets.size(); i++) {
                Betting.Preset p = presets.get(i);
                float px = x + i * (pw + 8 * k);
                boolean on = raiseTo == p.to();
                if (TableArt.button(ui, p.label(), small, px, cy, pw, presetH, Theme.BRASS, !waiting, on)) {
                    raiseTo = p.to();
                    Field.stopTyping();
                    Sounds.play(SoundKeys.ui("hover"), 0.7);
                }
            }
            cy += presetH + gap;
            // the chips it makes, the amount (to type in), then - slider +
            float chipsW = 70 * k, fieldW = 92 * k, step = 34 * k;
            float sliderW = w - chipsW - fieldW - 2 * step - 4 * 8 * k;
            float baseY = cy + sizerH - 4 * k;
            TableArt.stack(ui, raiseTo, x, baseY, 9 * k, 8, 1);
            float fx = x + chipsW + 8 * k;
            if (!typed.typing()) typed.text = String.valueOf(raiseTo);
            boolean entered = typed.draw(ui, fx, cy + 4 * k, fieldW, sizerH - 8 * k, "");
            if (typed.typing()) wasTyping = true;
            if ((entered || (wasTyping && !typed.typing()))) {
                wasTyping = false;
                try {
                    raiseTo = Betting.clamp(Long.parseLong(typed.text.isEmpty() ? "0" : typed.text), least, most);
                } catch (NumberFormatException e) {
                    raiseTo = most;
                }
                typed.text = String.valueOf(raiseTo);
            }
            float bx = fx + fieldW + 8 * k;
            if (TableArt.button(ui, "–", head, bx, cy + 3 * k, step, sizerH - 6 * k, Theme.BRASS, raiseTo > least && !waiting,
                    false)) {
                raiseTo = Betting.clamp(raiseTo - st.big(), least, most);
            }
            bx += step + 8 * k;
            double v = Betting.place(raiseTo, least, most);
            double nv = ui.slider(bx, cy + (sizerH - 20 * k) / 2, sliderW, 20 * k, v);
            if (nv != v) raiseTo = Betting.amountAt(nv, least, most, st.big());
            // (the wheel over the slider moves it a big blind a notch)
            if (ui.hover(x, cy, w, sizerH) && ui.input().scroll() != 0) {
                raiseTo = Betting.clamp(raiseTo + Math.round(ui.input().scroll()) * st.big(), least, most);
                ui.input().consumeScroll();
            }
            bx += sliderW + 8 * k;
            if (TableArt.button(ui, "+", head, bx, cy + 3 * k, step, sizerH - 6 * k, Theme.BRASS, raiseTo < most && !waiting,
                    false)) {
                raiseTo = Betting.clamp(raiseTo + st.big(), least, most);
            }
            cy += sizerH + 12 * k;
        }
        // --- Fold, Check or Call, Bet or Raise
        Font act = TableArt.font(ui, Math.round(18 * k), true);
        float gapB = 10 * k;
        float foldW = canRaise ? w * 0.25f : w * 0.38f;
        float callW = canRaise ? w * 0.34f : w - foldW - gapB;
        float raiseW = w - foldW - callW - 2 * gapB;
        if (TableArt.button(ui, "Fold", act, x, cy, foldW, rowH, Theme.WARNING, !waiting, false)) action = Holdem.FOLD;
        String callLabel = toCall == 0 ? "Check" : toCall >= me.tokens() ? "Call all in " + me.tokens()
                : "Call " + toCall;
        if (TableArt.button(ui, callLabel, act, x + foldW + gapB, cy, callW, rowH, Theme.OK, !waiting, false)) {
            action = toCall == 0 ? Holdem.CHECK : Holdem.CALL;
        }
        if (canRaise) {
            boolean all = raiseTo >= most;
            String rl = all ? "All in " + most : (st.currentBet() == 0 ? "Bet " : "Raise to ") + raiseTo;
            if (TableArt.button(ui, rl, act, x + foldW + callW + 2 * gapB, cy, raiseW, rowH, all ? Theme.ACCENT
                    : TableArt.GOLD, !waiting, false)) {
                action = all ? Holdem.ALL_IN : Holdem.RAISE;
                amount = all ? most : raiseTo;
            }
        }
        // a move chosen in advance, made now (after a moment, so the turn is seen to come round)
        if (ahead != null && action < 0 && !waiting && aheadAt < 0) aheadAt = opened;
        if (ahead != null && action < 0 && !waiting && opened - aheadAt > 0.35) {
            action = Betting.resolve(ahead, aheadAmount, toCall);
            ahead = null;
            aheadAt = -1;
        }
        if (autoPlay && action < 0 && !waiting && opened - turnAt > 1.2) {
            // (trying it out: checks, calls what is small, folds the rest)
            action = toCall == 0 ? Holdem.CHECK : toCall <= Math.max(st.big() * 4, me.tokens() / 4) ? Holdem.CALL
                    : Holdem.FOLD;
        }
        if (action >= 0) {
            s.tableAct(table, action, amount);
            sentFor = key;
            Field.stopTyping();
            Sounds.play(SoundKeys.ui(action == Holdem.FOLD ? "back" : "select"));
        }
    }

    /** In the hand, someone else's turn: who, and a move to choose in advance. */
    private void waiting(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me, long toCall, float x,
                         float y, float w, float headH, float gap, float k) {
        String round = st.hand() + "|" + st.street();
        if (ahead != null && (!round.equals(aheadRound) || !Betting.stillGood(ahead, aheadAmount, toCall))) ahead = null;
        aheadAt = -1;
        Protocol.TableSeat actor = st.seat(st.actor());
        Session.Person p = actor == null ? null : s.person(actor.player());
        String right = st.dealing() || actor == null ? "Act in advance:"
                : String.format(Locale.ROOT, "%s's turn  ·  %.0f s", p == null ? "Someone" : p.name, Math.ceil(t.left()));
        stackHead(me, right, Theme.HINT, x, y, w, headH, k);
        float cy = y + headH + gap, bh = 44 * k;
        Font f = TableArt.font(ui, Math.round(15 * k), true);
        List<Betting.Ahead> choices = Betting.aheadChoices(toCall);
        float bw = (w - (choices.size() - 1) * 8 * k) / choices.size();
        for (int i = 0; i < choices.size(); i++) {
            Betting.Ahead a = choices.get(i);
            float[] c = a == Betting.Ahead.FOLD || a == Betting.Ahead.CHECK_FOLD ? Theme.WARNING : Theme.OK;
            boolean on = a == ahead;
            String l = Betting.aheadLabel(a, toCall, me.tokens());
            if (TableArt.button(ui, (on ? "✓ " : "") + l, f, x + i * (bw + 8 * k), cy, bw, bh, c, true, on)) {
                if (on) {
                    ahead = null;
                } else {
                    ahead = a;
                    aheadAmount = toCall;
                    aheadRound = round;
                }
                Sounds.play(SoundKeys.ui(on ? "back" : "select"), 0.8);
            }
        }
    }

    /** Not in a hand (between hands, folded, all in, or sitting out): Deal me in each hand, and how things stand. */
    private void between(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me, Holdem.Phase phase,
                         boolean inHand, boolean folded, boolean allIn, float x, float y, float w, float headH,
                         float rowH, float gap, float k) {
        boolean ready = me.has(Protocol.SEAT_READY);
        boolean can = me.tokens() >= st.big();
        String right = allIn ? "You're all in" : folded ? "You folded this hand"
                : ready ? "Dealt in for the next hand" : !can ? "The big blind is " + Tokens.count(st.big(), "token")
                : "Sitting out";
        stackHead(me, right, allIn ? Theme.WARNING : ready ? Theme.OK : Theme.HINT, x, y, w, headH, k);
        float cy = y + headH + gap;
        Font f = TableArt.font(ui, Math.round(17 * k), true);
        float bw = w * 0.5f;
        String l = dealMeIn ? "✓ Deal me in each hand" : "Deal me in";
        if (TableArt.button(ui, l, f, x, cy, bw, rowH, TableArt.GOLD, can || dealMeIn, dealMeIn)) {
            dealMeIn = !dealMeIn;
            note = "";
            if (!dealMeIn && ready) s.tableReady(table, false);
            readySent = -10;
            Sounds.play(SoundKeys.ui(dealMeIn ? "select" : "back"));
        }
        Font small = TableArt.font(ui, Math.round(13 * k), false);
        String say = !note.isEmpty() && !dealMeIn ? note
                : !can ? "You need at least the big blind, " + Tokens.count(st.big(), "token") + ", to play here."
                : dealMeIn ? "You're dealt into every hand as it starts. Turn it off to sit out."
                : "You sit out until you're dealt in again.";
        ui.paragraph(small, say, x + bw + 14 * k, cy + 2 * k, w - bw - 14 * k, Theme.HINT);
        // dealt in: ready whenever the host would take it (not in the middle of a hand the player is in)
        boolean handOn = phase == Holdem.Phase.PLAYING && me.has(Protocol.SEAT_IN_HAND);
        if (dealMeIn && can && !ready && !handOn && opened - readySent > 1.0) {
            readySent = opened;
            s.tableReady(table, true);
        }
    }
}
