package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.casino.Blackjack;
import com.larsons.game.casino.Cards;
import com.larsons.game.gfx.Font;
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

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * Sitting at one of the casino's blackjack tables: drawn over the casino while the player sits there, the table
 * itself in sight (the felt's own cards and chips: {@link BlackjackProps}), and everything placed round it the way
 * it would be at a real table, as at the poker and roulette tables ({@link TableArt}):
 *
 * <ul>
 *   <li><b>On the felt, beyond each other player's cards</b>: their name, tokens and how they stand - their bet,
 *       ready, the total of each hand, bust, blackjack; whose turn it is lit, its clock running down; each move
 *       popping up over the one who made it; at the end what they won or lost.</li>
 *   <li><b>At the top, the dealer's hand</b>, large: the card face up and the one face down, turned over when
 *       the dealer plays; over it what the dealer shows or has, and under it what is going on.</li>
 *   <li><b>At the foot, the player's own hands</b>, larger still, each split hand beside the last: the cards as
 *       they come, the bet and the total over them, the hand being played lit; at the end how each came out.</li>
 *   <li><b>Bottom right, the betting</b>: before the deal, the chips to put in the circle (each one adds to the
 *       bet), the amount to type or slide, Clear, the same bet as last round, twice it, and Deal me in (or Sit
 *       this round out); on an ace, insurance; on the player's turn, its clock and Need more time, Hit, Stand,
 *       Double and Split. Same bet each round puts the last bet down by itself and says Deal (off once the
 *       player's time runs out).</li>
 *   <li><b>Top right</b>, the table's name and bets, and Get up.</li>
 * </ul>
 *
 * Tokens are bet straight from the player's own: the bet as it goes down (and back if they take it up), a double
 * or a split's bet as it is made, insurance when it is taken; what a hand wins is paid when the round is over (the
 * host says so in a toast).
 */
final class BlackjackPanel {

    private final Arcade arcade;
    private final Ui ui;
    /** The table: its id, and its name until the host says it. */
    final String table;
    private final String label;
    private double opened, frameDt;
    /** Where the toasts go: above the player's own hands and the betting. */
    private float top;
    /** The bet the player is making in their circle, not yet sent (dirty), and when the last was sent. */
    private long want;
    private boolean dirty;
    private double sentAt = -10;
    private final Field typed = Field.digits("", 7);
    private boolean wasTyping;
    /** More time asked for (the clock's key and how many asks were left then): not asked twice. */
    private String moreFor = "";
    /** A move sent and not yet heard back (its hand's key): the buttons wait. */
    private String sentFor = "";
    /** The round insurance was answered for (the buttons go at once). */
    private int insuredRound = Integer.MIN_VALUE;
    private boolean myTurnBefore;
    private String myTurnKey = "";
    private double keyAt;
    private int lastTick = -1;
    /** Same bet each round: on, the round it last put the bet down for, and when it says Deal. */
    private boolean sameEach;
    private int sameRound = Integer.MIN_VALUE;
    private double sameReady = -1;
    /** Why Same bet each round went off, said in the betting's place. */
    private String note = "";
    /** --open=blackjack+play: its bets and turns played by themselves too (by the book). */
    private boolean autoPlay;
    /** Esc in the middle of a round: the lobby's menu, not up from the table ({@link #takeMenu}). */
    private boolean menu;
    /** When each card was first seen (the panel's clock), and where the player's own were drawn last. */
    private final Map<String, Double> seen = new HashMap<>();
    private final Map<String, float[]> moving = new HashMap<>();
    private int newThisFrame, cardSounds;
    private int phaseWas = -1, roundWas = Integer.MIN_VALUE;
    private double phaseAt;
    /** The table's last news, and when it came; what each stool just did, popping up over them. */
    private String news = "";
    private double newsAt = -10;
    private final Map<Integer, String> popped = new HashMap<>();
    private final Map<Integer, Double> poppedAt = new HashMap<>();
    private final Map<Integer, float[]> poppedTone = new HashMap<>();
    /** The players a badge is drawn for (the lobby leaves the names over their heads to the panel). */
    private final Set<Integer> badged = new HashSet<>();
    /** Where the plaque (top right) and the dealer's hand (top middle) were drawn: the badges keep clear. */
    private float plaqueX = Float.MAX_VALUE, plaqueH, dealerX0, dealerX1, dealerY1, handsY0 = Float.MAX_VALUE;
    private float trayTop = Float.MAX_VALUE;

    /** Seconds a card takes to come out of the shoe, and to turn over once there. */
    private static final double SLIDE = 0.34, TURN = 0.32;

    BlackjackPanel(Arcade arcade, String table, String label) {
        this.arcade = arcade;
        this.ui = arcade.ui();
        this.table = table;
        this.label = label;
    }

    /** Where the toasts go: above the player's own hands and the betting. */
    float top() {
        return top;
    }

    /** Whether the panel draws {@code player}'s name (a badge on the felt): the lobby leaves it out then. */
    boolean drawsName(int player) {
        return badged.contains(player);
    }

    /** Whether Esc asked for the lobby's menu since last asked (it does in the middle of a round). */
    boolean takeMenu() {
        boolean m = menu;
        menu = false;
        return m;
    }

    /** {@code --open=blackjack+play}: a bet each round and Deal, and each turn played by the book. */
    void autoPlay() {
        autoPlay = true;
        sameEach = true;
    }

    /** How wide the lobby's chat box is at a blackjack table: left of the player's own hands. */
    static float chatWidth(Ui ui) {
        return Math.min(360, ui.width() * 0.27f);
    }

    // ------------------------------------------------------------------ where things go

    /** Where everything goes on a screen this size ({@code k}: how much larger than at 1280 x 720). */
    private record Layout(float k, float w, float h, float dealerY, float cardW, float cardH, float handW,
                          float handH, float handsX0, float handsX1, float trayX, float trayW) {

        static Layout of(Ui ui) {
            float w = ui.width(), h = ui.height();
            float k = Math.max(0.8f, Math.min(2f, Math.min(w / 1280f, h / 720f)));
            float cw = 84 * k, ch = cw * TableArt.CARD_ASPECT;
            float trayW = Math.min(400 * k, w * 0.34f), trayX = w - trayW - 16 * k;
            float hw = 108 * k, hh = hw * TableArt.CARD_ASPECT;
            float x0 = 16 + chatWidth(ui) + 14 * k, x1 = trayX - 14 * k;
            return new Layout(k, w, h, 88 * k, cw, ch, hw, hh, x0, x1, trayX, trayW);
        }
    }

    private static Blackjack.Phase phase(Protocol.BlackjackState st) {
        Blackjack.Phase[] all = Blackjack.Phase.values();
        return all[Math.max(0, Math.min(all.length - 1, st.phase()))];
    }

    // ------------------------------------------------------------------ the frame

    /** Draw it, and handle what is pressed; false once the player has got up (or was never sat down). */
    boolean draw(Session s, double dt) {
        opened += dt;
        frameDt = dt;
        newThisFrame = 0;
        cardSounds = 0;
        Session.Blackjack b = s.blackjack(table);
        Protocol.BlackjackState st = b == null ? null : b.state();
        Protocol.BlackjackSeat me = st == null ? null : st.seatOf(s.myId());
        if (me == null && opened > 3) return false;          // (the host never sat them, or stood them up: it says why)
        Blackjack.Phase phase = st == null ? Blackjack.Phase.OPEN : phase(st);
        if (st != null && (st.phase() != phaseWas || st.round() != roundWas)) {
            if (st.round() != roundWas) {
                seen.clear();
                moving.clear();
            }
            boolean mine = me != null && me.in();
            if (phase == Blackjack.Phase.DEALING && phaseWas != st.phase() && mine) {
                Sounds.play(SoundKeys.ui("round_start"), 0.55);
            }
            if (phase == Blackjack.Phase.RESULTS && phaseWas != st.phase() && mine && me.has(Protocol.BJS_WINNER)) {
                Sounds.play(SoundKeys.ui("shop_sell"), 0.8);
            }
            phaseWas = st.phase();
            roundWas = st.round();
            phaseAt = opened;
            lastTick = -1;
        }
        boolean myTurn = st != null && me != null && me.in() && phase == Blackjack.Phase.PLAYING
                && st.actor() == me.index() && st.actorHand() < me.hands().size();
        String turnKey = myTurn ? handKey(st, me) : "";
        if (myTurn && !myTurnBefore) {
            Sounds.play(SoundKeys.ui("open"), 0.8);
            lastTick = -1;
        }
        if (myTurn && !turnKey.equals(myTurnKey)) {
            myTurnKey = turnKey;
            keyAt = opened;
        }
        if (!myTurn && myTurnBefore) turnOver(s, st);
        myTurnBefore = myTurn;
        if (st != null && !st.news().equals(news)) {
            news = st.news();
            newsAt = opened;
            notePops(s, st);
        }
        if (st != null && me != null) betting(s, st, me, phase);

        Layout at = Layout.of(ui);
        badged.clear();
        top = at.h - 60 * at.k;
        if (st != null) {
            dealer(st, phase, at);
            middle(s, b, st, me, phase, myTurn, at);
            hands(st, me, phase, myTurn, at);
        } else {
            TableArt.centred(ui, TableArt.font(ui, Math.round(22 * at.k), true), "Sitting down...", at.w / 2,
                    at.h * 0.3f, Theme.TITLE);
        }
        boolean up = plaque(st, me, phase, at);
        if (st != null && me != null) tray(s, b, st, me, phase, myTurn, turnKey, at);
        if (st != null) seats(s, b, st, me, phase, at);
        if (up) {
            s.leaveTable(table);
            Sounds.play(SoundKeys.ui("back"));
            return false;
        }

        // Esc: up from the table with nothing being played (a bet down before the deal comes back); else the menu
        boolean esc = !Field.anyTyping() && (ui.input().pressed(GLFW_KEY_ESCAPE)
                || ui.input().pressed(com.larsons.game.input.Action.PAUSE));
        if (esc) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            ui.input().consume(com.larsons.game.input.Action.PAUSE);
            if (live(me, phase)) {
                menu = true;
            } else {
                s.leaveTable(table);
                Sounds.play(SoundKeys.ui("back"));
                return false;
            }
        }
        return true;
    }

    /** Whether the player has hands out that are still being played (getting up stands them, and they ride). */
    private static boolean live(Protocol.BlackjackSeat me, Blackjack.Phase phase) {
        return me != null && me.in() && phase != Blackjack.Phase.OPEN && phase != Blackjack.Phase.BETTING
                && phase != Blackjack.Phase.RESULTS;
    }

    /** The hand being played, as it is: the round, which hand, how many cards, how many hands. */
    private static String handKey(Protocol.BlackjackState st, Protocol.BlackjackSeat me) {
        int h = st.actorHand();
        Protocol.BlackjackHand hand = h >= 0 && h < me.hands().size() ? me.hands().get(h) : null;
        return st.round() + "|" + h + "|" + (hand == null ? 0 : hand.size()) + "|" + me.hands().size();
    }

    /** The player's turn has gone: if the clock took it (they sent nothing), Same bet each round goes off. */
    private void turnOver(Session s, Protocol.BlackjackState st) {
        if (st == null || myTurnKey.equals(sentFor)) return;
        Session.Person p = s.person(s.myId());
        if (p != null && st.news().contains(p.name + " ran out of time")) {
            if (sameEach) note = "Your time ran out, so your bet isn't put down by itself any more.";
            sameEach = false;
            sameReady = -1;
        }
    }

    /** When the card at {@code key} was first seen, a moment apart for each new one this frame (the deal's). */
    private double seenAt(String key) {
        Double at = seen.get(key);
        if (at == null) {
            at = opened + 0.12 * newThisFrame++;
            seen.put(key, at);
            if (seen.size() > 600) seen.clear();
        }
        return at;
    }

    /** A card turning over as it comes: a soft tick, a few a frame at most. */
    private void cardSound(double since) {
        if (since >= TURN * 0.5 && since < TURN * 0.5 + frameDt + 1e-6 && cardSounds++ < 2) {
            Sounds.play(SoundKeys.ui("click"), 0.35);
        }
    }

    // ------------------------------------------------------------------ the bet in the player's circle

    /** The most the player can have in their circle: the table's most, or all they have. */
    private static long mostBet(Protocol.BlackjackState st, Protocol.BlackjackSeat me) {
        return Math.min(st.most(), me.bet() + me.tokens());
    }

    /** The bet as it is shown: the one being made, or as the host will have it once it has heard the player. */
    private long shownBet(Session s, Protocol.BlackjackSeat me) {
        return dirty ? want : s.myBlackjackBet(table);
    }

    /** The bet is now {@code amount}: sent a moment from now (a slider dragged is not sent every frame). */
    private void setBet(long amount) {
        want = Math.max(0, amount);
        dirty = true;
    }

    /** Send the bet being made, if there is one and it is time (or {@code now}). */
    private void flush(Session s, boolean now) {
        if (!dirty || (!now && opened - sentAt < 0.2)) return;
        s.blackjackBet(table, want);
        sentAt = opened;
        dirty = false;
    }

    /** Before the deal: the bet sent as it changes; Same bet each round, and the panel's own play, betting. */
    private void betting(Session s, Protocol.BlackjackState st, Protocol.BlackjackSeat me, Blackjack.Phase phase) {
        boolean open = phase == Blackjack.Phase.OPEN || phase == Blackjack.Phase.BETTING;
        if (!open) {
            dirty = false;
            sameReady = -1;
            return;
        }
        if (!dirty) want = s.myBlackjackBet(table);
        flush(s, false);
        long current = shownBet(s, me);
        if (!sameEach) {
            sameReady = -1;
            return;
        }
        if (sameRound != st.round()) {
            sameRound = st.round();
            long last = me.last();
            long put = Math.min(last, mostBet(st, me));
            if (current == 0 && !me.has(Protocol.BJS_DONE)) {
                if (put >= st.least()) {
                    setBet(put);
                    flush(s, true);
                } else if (autoPlay) {
                    long first = Math.min(mostBet(st, me), st.least() * 2);
                    if (first >= st.least()) {
                        setBet(first);
                        flush(s, true);
                    }
                }
            }
            sameReady = opened + (autoPlay ? 1.4 : 0.9);
        }
        if (sameReady >= 0 && opened > sameReady && !dirty) {
            sameReady = -1;
            if (!me.has(Protocol.BJS_DONE) && s.myBlackjackBet(table) > 0) s.blackjackDone(table, true);
        }
    }

    // ------------------------------------------------------------------ the top right: the table, and getting up

    /** The table's name and bets, and Get up; true when Get up was pressed. */
    private boolean plaque(Protocol.BlackjackState st, Protocol.BlackjackSeat me, Blackjack.Phase phase, Layout at) {
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(16 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        String title = st == null ? label : st.label();
        String bets = st == null ? "" : "Bets " + st.least() + " to " + String.format(Locale.ROOT, "%,d", st.most())
                + (st.round() > 0 ? "  ·  round " + st.round() : "");
        boolean betDown = me != null && me.bet() > 0
                && (phase == Blackjack.Phase.OPEN || phase == Blackjack.Phase.BETTING);
        String getUp = live(me, phase) ? "Get up (hands stand)" : betDown ? "Get up (bet back)" : "Get up";
        float bw = Math.max(86 * k, small.width(getUp) + 26 * k), bh = 30 * k;
        float tw = Math.max(name.width(title), small.width(bets));
        float pw = tw + bw + 44 * k, ph = 54 * k;
        float x = at.w - pw - 16 * k, y = 14 * k;
        plaqueX = x;
        plaqueH = y + ph;
        TableArt.shadow(ui, x, y + 3, pw, ph, 10 * k, Theme.withAlpha(Theme.SOOT, 0.5f));
        TableArt.round(ui, x, y, pw, ph, 12 * k, Theme.withAlpha(Theme.PANEL, 0.82f));
        TableArt.round(ui, x + 2, y + 2, pw - 4, ph * 0.4f, 10 * k, Theme.withAlpha(Theme.TITLE, 0.04f));
        TableArt.shadowed(ui, name, title, x + 16 * k, y + 8 * k, TableArt.GOLD);
        ui.text(small, bets, x + 16 * k, y + 10 * k + name.lineHeight(), Theme.HINT);
        return TableArt.button(ui, getUp, small, x + pw - bw - 12 * k, y + (ph - bh) / 2, bw, bh, Theme.BRASS_LIGHT,
                true, false);
    }

    // ------------------------------------------------------------------ the top middle: the dealer's hand

    private void dealer(Protocol.BlackjackState st, Blackjack.Phase phase, Layout at) {
        float k = at.k, cw = at.cardW, ch = at.cardH;
        Path assets = arcade.settings().assets;
        int[] d = st.dealer();
        float step = cw * (d.length <= 5 ? 0.7f : 0.7f * 5 / d.length);
        int n = Math.max(2, d.length);
        float width = cw + (n - 1) * step;
        float x0 = at.w / 2 - width / 2, cy = at.dealerY + ch / 2;
        dealerX0 = at.w / 2 - (cw + 4 * cw * 0.7f) / 2 - 12 * k;
        dealerX1 = at.w - dealerX0;
        boolean shown = st.dealerHas(Protocol.BJD_SHOWN);
        boolean blackjack = shown && st.dealerHas(Protocol.BJD_BLACKJACK);
        String round = st.round() + "|d";
        // (the shoe is on the dealer's left: the cards come from up and to the right)
        float fromX = at.w / 2 + width / 2 + cw * 1.4f, fromY = at.dealerY - ch * 0.3f;
        if (d.length == 0) {
            for (int i = 0; i < 2; i++) TableArt.slot(ui, x0 + i * step, at.dealerY, cw, ch, 0.65f);
        }
        for (int i = 0; i < d.length; i++) {
            double since = opened - seenAt(round + i);
            double in = Math.max(0, Math.min(1, since / SLIDE));
            double e = 1 - Math.pow(1 - in, 3);
            float x = x0 + i * step + cw / 2;
            float px = (float) (fromX + (x - fromX) * e), py = (float) (fromY + (cy - fromY) * e);
            double turned;
            if (i == 1 && !shown) {
                turned = 0;                                   // (face down till the dealer plays)
            } else if (i == 1 && since > SLIDE) {
                double t = opened - seenAt(round + "hole");
                turned = Math.max(0, Math.min(1, t / 0.45));
                cardSound(t / 0.45 * TURN);
            } else {
                turned = Math.max(0, Math.min(1, (since - SLIDE * 0.6) / TURN));
                cardSound(since - SLIDE * 0.6);
            }
            if (since < 0) continue;
            float[] glow = blackjack ? Theme.withAlpha(TableArt.GOLD, 0.8f) : null;
            TableArt.card(ui, assets, d[i], px, py, cw, ch, (1 - e) * 0.3, turned, 1, glow);
        }
        dealerY1 = at.dealerY + ch;
        // over the cards: what the dealer shows, or has
        Font f = TableArt.font(ui, Math.round(16 * k), true);
        Font tag = TableArt.font(ui, Math.round(11 * k), true);
        String say;
        float[] c = Theme.TITLE;
        if (d.length == 0) {
            say = "Blackjack pays 3 to 2  ·  dealer stands on all 17s";
            c = Theme.withAlpha(TableArt.GOLD, 0.85f);
        } else if (!shown) {
            say = Cards.real(d[0]) ? "shows " + aCard(d[0]) : "";
        } else {
            int t = Blackjack.total(d);
            if (blackjack) {
                say = "blackjack";
                c = TableArt.GOLD;
            } else if (t > 21) {
                say = "busts with " + t;
                c = Theme.WARNING;
            } else {
                say = "has " + (Blackjack.soft(d) && t < 21 ? "soft " : "") + t;
            }
        }
        if (say.isEmpty()) return;
        String who = d.length == 0 ? "" : "DEALER";
        float pw = f.width(say) + (who.isEmpty() ? 0 : tag.width(who) + 10 * k) + 30 * k, ph = f.lineHeight() + 10 * k;
        float px = at.w / 2 - pw / 2, py = at.dealerY - ph - 10 * k;
        TableArt.shadow(ui, px, py + 2, pw, ph, 8 * k, Theme.withAlpha(Theme.SOOT, 0.55f));
        TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(Theme.SOOT, 0.8f));
        float tx = px + 15 * k;
        if (!who.isEmpty()) {
            ui.text(tag, who, tx, py + (ph - tag.lineHeight()) / 2 + 1, Theme.withAlpha(TableArt.GOLD, 0.8f));
            tx += tag.width(who) + 10 * k;
        }
        ui.text(f, say, tx, py + 5 * k, c);
    }

    /** A card as said of the dealer's: "a king", "an ace", "an eight". */
    static String aCard(int card) {
        String n = Cards.rankName(Cards.rank(card));
        return (n.startsWith("a") || n.startsWith("e") ? "an " : "a ") + n;
    }

    // ------------------------------------------------------------------ the middle: what is going on

    private void middle(Session s, Session.Blackjack b, Protocol.BlackjackState st, Protocol.BlackjackSeat me,
                        Blackjack.Phase phase, boolean myTurn, Layout at) {
        float k = at.k;
        float sy = at.dealerY + at.cardH + 14 * k;
        Font line = TableArt.font(ui, Math.round(21 * k), true);
        Font sub = TableArt.font(ui, Math.round(15 * k), false);
        if (phase == Blackjack.Phase.RESULTS && !st.news().isEmpty()) {
            String[] two = st.news().split("  ·  ", 2);
            String second = two.length > 1 ? capital(two[1]) : "";
            backdrop(Math.max(line.width(two[0]), sub.width(second)), sy, line.lineHeight() + (second.isEmpty() ? 0
                    : 28 * k), at, 0.55f);
            TableArt.centred(ui, line, two[0], at.w / 2, sy, TableArt.GOLD);
            if (!second.isEmpty()) TableArt.centred(ui, sub, second, at.w / 2, sy + 28 * k, Theme.TITLE);
            return;
        }
        String state = state(s, b, st, me, phase, myTurn);
        double age = opened - newsAt;
        boolean saying = !news.isEmpty() && age < 7 && phase != Blackjack.Phase.OPEN && !news.equals(state);
        float a = saying ? (float) Math.max(0, Math.min(1, (7 - age) / 1.5)) : 0;
        backdrop(Math.max(line.width(state), saying ? sub.width(news) : 0), sy, line.lineHeight()
                + (saying ? 28 * k * a + 4 * k : 0), at, 0.5f);
        TableArt.centred(ui, line, state, at.w / 2, sy, myTurn || state.startsWith("Last") ? Theme.ACCENT : Theme.TITLE);
        if (saying) TableArt.centred(ui, sub, news, at.w / 2, sy + 28 * k, Theme.withAlpha(Theme.HINT, 0.9f * a));
    }

    /** A soft dark band behind words {@code w} wide and {@code h} high in the middle, so they read over the felt. */
    private void backdrop(float w, float y, float h, Layout at, float alpha) {
        float k = at.k;
        TableArt.shadow(ui, at.w / 2 - w / 2 - 10 * k, y + 2 * k, w + 20 * k, h, 22 * k,
                Theme.withAlpha(Theme.SOOT, alpha));
    }

    /** The line saying what is going on. */
    private String state(Session s, Session.Blackjack b, Protocol.BlackjackState st, Protocol.BlackjackSeat me,
                         Blackjack.Phase phase, boolean myTurn) {
        return switch (phase) {
            case OPEN -> "Place your bets";
            case BETTING -> {
                if (b.left() <= Blackjack.LAST_CALL + 0.5 && anyDone(st)) yield "Last bets!";
                List<String> out = new ArrayList<>();
                boolean meToo = false;
                for (Protocol.BlackjackSeat seat : st.seats()) {
                    if (seat.has(Protocol.BJS_LEFT) || seat.has(Protocol.BJS_DONE)) continue;
                    if (me != null && seat.player() == me.player()) {
                        meToo = true;
                        continue;
                    }
                    Session.Person p = s.person(seat.player());
                    out.add(p == null ? "someone" : p.name);
                }
                if (meToo && out.isEmpty()) yield "Place your bet";
                if (out.isEmpty()) yield "Dealing soon...";
                yield out.size() == 1 ? "Waiting for " + out.get(0)
                        : out.size() == 2 ? "Waiting for " + out.get(0) + " and " + out.get(1)
                        : "Waiting for " + out.size() + " players";
            }
            case DEALING -> st.shuffling() ? "The dealer shuffles the shoe..." : "Dealing...";
            case INSURANCE -> me != null && me.in() && me.has(Protocol.BJS_ANSWERED) ? "Insurance?  ·  waiting for the others"
                    : "Insurance?";
            case PLAYING -> {
                if (myTurn) yield me.hands().size() > 1 ? "Your turn  ·  hand " + (st.actorHand() + 1) + " of "
                        + me.hands().size() : "Your turn";
                Protocol.BlackjackSeat actor = st.actor() < 0 ? null : st.seat(st.actor());
                Session.Person p = actor == null ? null : s.person(actor.player());
                yield actor == null ? "The players play" : (p == null ? "Someone" : p.name) + "'s turn";
            }
            case DEALER -> "The dealer plays";
            case RESULTS -> "Round over";
        };
    }

    /** Whether anyone at the table has said they are ready (last bets are called once all who bet have). */
    private static boolean anyDone(Protocol.BlackjackState st) {
        for (Protocol.BlackjackSeat seat : st.seats()) if (seat.has(Protocol.BJS_DONE) && seat.bet() > 0) return true;
        return false;
    }

    // ------------------------------------------------------------------ the foot: the player's own hands

    private void hands(Protocol.BlackjackState st, Protocol.BlackjackSeat me, Blackjack.Phase phase, boolean myTurn,
                       Layout at) {
        float k = at.k;
        handsY0 = Float.MAX_VALUE;
        if (me == null || !me.in()) return;
        Path assets = arcade.settings().assets;
        List<Protocol.BlackjackHand> hs = me.hands();
        int n = hs.size();
        float dxF = 0.34f, dyF = 0.065f, gapF = 0.36f;
        float full = 0;
        for (Protocol.BlackjackHand h : hs) full += at.handW * (1 + Math.max(0, h.size() - 1) * dxF);
        full += (n - 1) * gapF * at.handW;
        float avail = at.handsX1 - at.handsX0;
        float scale = Math.min(1, avail / Math.max(1, full));
        float cw = at.handW * scale, ch = at.handH * scale, width = full * scale;
        float x = Math.max(at.handsX0, Math.min(at.handsX1 - width, at.w / 2 - width / 2));
        float base = at.h - 14 * k;                                // (the first card's foot)
        boolean results = phase == Blackjack.Phase.RESULTS;
        Font f = TableArt.font(ui, Math.round(16 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), true);
        float shoeX = at.w * 0.5f + at.cardW * 2.2f, shoeY = at.dealerY;
        String round = st.round() + "|m";
        // (each card keeps its key when its pair is split, so it glides to its new hand: by what it is, and how many
        // like it come before it)
        Map<Integer, Integer> like = new HashMap<>();
        for (int i = 0; i < n; i++) {
            Protocol.BlackjackHand h = hs.get(i);
            int m = h.size();
            float hw = cw * (1 + Math.max(0, m - 1) * dxF);
            boolean active = myTurn && st.actorHand() == i;
            boolean bust = h.result() == Blackjack.BUST || Blackjack.total(h.cards()) > 21;
            float alpha = bust && !active ? 0.62f : myTurn && !active && n > 1 ? 0.78f : 1;
            float lift = active ? 10 * k : 0;
            float topCard = base - ch - Math.max(0, m - 1) * dyF * ch - lift;
            if (active) {
                float pulse = 0.45f + 0.25f * (float) Math.sin(opened * 4);
                TableArt.halo(ui, x - 4 * k, topCard - 4 * k, hw + 8 * k, base - lift - topCard + 8 * k, 14 * k,
                        Theme.withAlpha(Theme.ACCENT, pulse));
            }
            for (int c = 0; c < m; c++) {
                int card = h.card(c);
                int seenBefore = like.merge(card, 1, Integer::sum) - 1;
                String key = round + card + "|" + seenBefore;
                float tx = x + cw / 2 + c * dxF * cw, ty = base - ch / 2 - c * dyF * ch - lift;
                double since = opened - seenAt(key);
                if (since < 0) continue;
                float[] p = place(key, tx, ty, since, shoeX, shoeY);
                double turned = Math.max(0, Math.min(1, (since - SLIDE * 0.6) / TURN));
                cardSound(since - SLIDE * 0.6);
                boolean won = results && (h.result() == Blackjack.WON || h.result() == Blackjack.BLACKJACK);
                float[] glow = won ? Theme.withAlpha(TableArt.GOLD, 0.85f) : null;
                TableArt.card(ui, assets, card, p[0], p[1], cw, ch, 0, turned, alpha, glow);
            }
            // over it: its bet in chips, and its total (at the end, how it came out)
            String total = total(h);
            String said;
            float[] tc;
            long net = h.won() - h.bet();
            if (results) {
                switch (h.result()) {
                    case Blackjack.BLACKJACK -> {
                        said = "Blackjack!  +" + String.format(Locale.ROOT, "%,d", net);
                        tc = TableArt.GOLD;
                    }
                    case Blackjack.WON -> {
                        said = total + "  ·  win +" + String.format(Locale.ROOT, "%,d", net);
                        tc = TableArt.GOLD;
                    }
                    case Blackjack.PUSH -> {
                        said = total + "  ·  push";
                        tc = Theme.ITEM;
                    }
                    case Blackjack.BUST -> {
                        said = capital(total);
                        tc = Theme.WARNING;
                    }
                    default -> {
                        said = total + "  ·  lose";
                        tc = Theme.ITEM_DISABLED;
                    }
                }
            } else {
                said = total.equals("blackjack") ? "Blackjack!" : capital(total);
                tc = total.equals("blackjack") ? TableArt.GOLD : bust ? Theme.WARNING : active ? Theme.ACCENT
                        : Theme.ITEM_SELECTED;
                if (h.has(Protocol.BJH_DOUBLED)) said += "  ·  doubled";
            }
            long chips = results ? h.won() : bust ? 0 : h.bet();
            float chipsW = chips > 0 ? TableArt.stackWidth(chips, 7 * k) + 6 * k : 0;
            String amount = chips > 0 ? String.format(Locale.ROOT, "%,d", chips) : "";
            float aw = amount.isEmpty() ? 0 : small.width(amount) + 10 * k;
            float pw = f.width(said) + chipsW + aw + 26 * k, ph = f.lineHeight() + 10 * k;
            float px = x + hw / 2 - pw / 2, py = topCard - ph - 8 * k;
            px = Math.max(at.handsX0 - 10 * k, Math.min(at.handsX1 + 10 * k - pw, px));
            TableArt.shadow(ui, px, py + 2, pw, ph, 8 * k, Theme.withAlpha(Theme.SOOT, 0.55f));
            TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(Theme.SOOT, 0.82f));
            if (active) TableArt.halo(ui, px, py, pw, ph, 6 * k, Theme.withAlpha(Theme.ACCENT, 0.5f));
            float cx = px + 13 * k;
            if (chips > 0) {
                TableArt.stack(ui, chips, cx, py + ph - 4 * k, 7 * k, 4, 1);
                cx += chipsW;
                ui.text(small, amount, cx, py + (ph - small.lineHeight()) / 2 + 1, Theme.withAlpha(TableArt.GOLD, 0.9f));
                cx += aw;
            }
            ui.text(f, said, cx, py + 5 * k, tc);
            handsY0 = Math.min(handsY0, py);
            top = Math.min(top, py - 30);
            // (their insurance, over the first hand while it stands)
            if (i == 0 && me.insurance() > 0 && !me.has(Protocol.BJS_INSURANCE_LOST) && !results) {
                String ins = "Insured " + me.insurance();
                float iw = small.width(ins) + 20 * k, ih = small.lineHeight() + 8 * k;
                float ix = px + pw / 2 - iw / 2, iy = py - ih - 6 * k;
                TableArt.pill(ui, ix, iy, iw, ih, Theme.withAlpha(Theme.SOOT, 0.75f));
                ui.text(small, ins, ix + 10 * k, iy + 4 * k, Theme.withAlpha(TableArt.GOLD, 0.9f));
                handsY0 = Math.min(handsY0, iy);
                top = Math.min(top, iy - 30);
            }
            x += hw + gapF * cw;
        }
    }

    /**
     * Where the player's own card {@code key} is drawn this frame, its place (x, y): out of the shoe ({@code fromX},
     * {@code fromY}) the first moments it is seen, then gliding there whenever its place changes (a split).
     */
    private float[] place(String key, float x, float y, double since, float fromX, float fromY) {
        float[] p = moving.get(key);
        if (p == null) {
            p = new float[]{x, y};
            moving.put(key, p);
        }
        if (since < SLIDE) {
            double e = 1 - Math.pow(1 - since / SLIDE, 3);
            p[0] = x;
            p[1] = y;
            return new float[]{(float) (fromX + (x - fromX) * e), (float) (fromY + (y - fromY) * e)};
        }
        float g = (float) (1 - Math.exp(-12 * frameDt));
        p[0] += (x - p[0]) * g;
        p[1] += (y - p[1]) * g;
        return p;
    }

    /** A hand's total as the table says it: "soft 17", "21", "bust 24", "blackjack". */
    static String total(Protocol.BlackjackHand h) {
        int[] c = h.cards();
        int t = Blackjack.total(c);
        if (c.length == 2 && t == 21 && !h.has(Protocol.BJH_SPLIT)) return "blackjack";
        if (t > 21) return "bust " + t;
        return (Blackjack.soft(c) && t < 21 ? "soft " : "") + t;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    // ------------------------------------------------------------------ the others round the table

    /** A player's badge: whose, and where it goes this frame. */
    private static final class Badge {
        final Protocol.BlackjackSeat seat;
        float x, y, w, h;

        Badge(Protocol.BlackjackSeat seat) {
            this.seat = seat;
        }
    }

    /**
     * The others at the table: a badge on the felt beyond each one's cards, toward the dealer (all of it in sight
     * from any stool, unlike their heads, which are off to the sides).
     */
    private void seats(Session s, Session.Blackjack bj, Protocol.BlackjackState st, Protocol.BlackjackSeat me,
                       Blackjack.Phase phase, Layout at) {
        World world = s.world();
        World.Usable u = world == null ? null : world.usable(st.id());
        if (u == null) return;
        Stage stage = arcade.stage();
        BlackjackProps.Axes axes = BlackjackProps.Axes.of(u);
        double ccx = axes.cx(), ccz = axes.cz();
        float k = at.k;
        Font name = TableArt.font(ui, Math.round(14 * k), true);
        Font small = TableArt.font(ui, Math.round(12 * k), false);
        List<Badge> list = new ArrayList<>();
        for (Protocol.BlackjackSeat seat : st.seats()) {
            if (me != null && seat.player() == me.player()) continue;
            if (seat.has(Protocol.BJS_LEFT)) continue;          // (got up: their hands ride without them)
            World.Seat stool = world.seat(st.id(), seat.index());
            if (stool == null) continue;
            double dx = stool.x() - ccx, dz = stool.z() - ccz, d = Math.hypot(dx, dz);
            if (d < 1e-6) continue;
            double r = BlackjackProps.INSURANCE - 0.03;
            double wx = ccx + dx / d * r, wz = ccz + dz / d * r, wy = BlackjackProps.FELT + 0.02;
            double[] there = stage.seen(wx, wy, wz);
            if (there == null) there = new double[]{wx, wy, wz};
            float[] on = stage.camera.project(there[0], there[1], there[2], at.w, at.h);
            Badge b = new Badge(seat);
            Session.Person p = s.person(seat.player());
            String who = p == null ? "Someone" : p.name;
            String plate = p == null ? null : Plates.of(p.look);
            float nameW = plate != null ? Plates.width(name, who) : name.width(who);
            String[] said = new String[1];
            status(st, seat, phase, phase == Blackjack.Phase.PLAYING && st.actor() == seat.index(), bj.left(), said);
            float lineW = small.width(String.format(Locale.ROOT, "%,d", seat.tokens())) + small.width(said[0]) + 42 * k;
            b.w = Math.min(220 * k, Math.max(118 * k, Math.max(nameW + 28 * k, lineW)));
            b.h = 42 * k;
            if (on == null || on[2] > 1) {
                // (looking away from the table: along the bottom of the view, on their side)
                double yaw = stage.camera.yaw;
                double ex = there[0] - stage.camera.x, ez = there[2] - stage.camera.z;
                boolean left = ex * Math.cos(yaw) - ez * Math.sin(yaw) > 0;
                b.x = left ? 26 * k : at.w - b.w - 26 * k;
                b.y = at.h * 0.45f;
            } else {
                b.x = on[0] - b.w / 2;
                b.y = on[1] - b.h - 4 * k;
            }
            list.add(b);
        }
        // apart where they would overlap (the further one up), clear of the dealer's hand, the plaque, the
        // lobby's name, the player's own hands and the betting
        list.sort((a, b) -> Float.compare(b.y, a.y));
        float hud = 330 * Math.min(1, k), hudH = 88;
        float under = 12 * k;                                     // (a clock under the one whose turn it is)
        List<Badge> placed = new ArrayList<>();
        for (Badge b : list) {
            for (int pass = 0; pass < 4; pass++) {
                b.x = Math.max(10 * k, Math.min(at.w - b.w - 10 * k, b.x));
                if (b.y + b.h + under > handsY0 - 6 * k && b.x + b.w > at.handsX0 - 20 * k && b.x < at.handsX1 + 20 * k) {
                    b.y = handsY0 - 6 * k - b.h - under;
                }
                if (b.x + b.w > at.trayX - 6 * k && b.y + b.h + under > trayTop - 6 * k) b.x = at.trayX - 6 * k - b.w;
                if (b.y < dealerY1 + 62 * k && b.x + b.w > dealerX0 && b.x < dealerX1) {
                    b.x = b.x + b.w / 2 < at.w / 2 ? dealerX0 - b.w : dealerX1;
                }
                if (b.x < hud && b.y < hudH) b.y = hudH;
                if (b.x + b.w > plaqueX - 8 && b.y < plaqueH + 34 * k) b.y = plaqueH + 34 * k;
                for (Badge o : placed) {
                    if (b.x < o.x + o.w + 4 && o.x < b.x + b.w + 4 && b.y < o.y + o.h + under + 4
                            && o.y < b.y + b.h + under + 4) {
                        b.y = o.y - b.h - under - 6 * k;
                    }
                }
                b.y = Math.max(10 * k, b.y);
            }
            placed.add(b);
        }
        double left = bj.left();
        for (Badge b : list) {
            badge(s, st, b, phase, left, name, small, k);
            badged.add(b.seat.player());
        }
        for (Badge b : list) pop(b, k);
    }

    /** One player's badge: their name and tokens, how they stand, and their clock when it is their turn. */
    private void badge(Session s, Protocol.BlackjackState st, Badge b, Blackjack.Phase phase, double left, Font name,
                       Font small, float k) {
        Protocol.BlackjackSeat seat = b.seat;
        Session.Person p = s.person(seat.player());
        boolean acting = phase == Blackjack.Phase.PLAYING && st.actor() == seat.index();
        boolean dealtOut = phase != Blackjack.Phase.OPEN && phase != Blackjack.Phase.BETTING && !seat.in();
        boolean winner = phase == Blackjack.Phase.RESULTS && seat.has(Protocol.BJS_WINNER);
        float a = dealtOut ? 0.62f : 1f;
        float x = b.x, y = b.y, w = b.w, h = b.h;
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
        String who = p == null ? "Someone" : p.name;
        String plate = p == null ? null : Plates.of(p.look);
        float nameW = w - 20 * k;
        if (plate != null && !dealtOut) {
            String nm = Ui.fit(name, who, nameW - 16);
            Plates.draw(ui, name, nm, plate, tx - 2, y + 3 * k, Plates.width(name, nm), name.lineHeight() + 4, 1,
                    Theme.TITLE);
        } else {
            ui.text(name, Ui.fit(name, who, nameW), tx, y + 4 * k, dealtOut ? Theme.ITEM_DISABLED : Theme.TITLE);
        }
        float ry = y + h - small.lineHeight() - 5 * k;
        TableArt.chip(ui, 3, tx + 5 * k, ry + small.lineHeight() / 2 - 1, 5 * k, a);
        String tokens = String.format(Locale.ROOT, "%,d", seat.tokens());
        ui.text(small, tokens, tx + 14 * k, ry, dealtOut ? Theme.ITEM_DISABLED : Theme.ITEM);
        String[] what = new String[1];
        float[] c = status(st, seat, phase, acting, left, what);
        float left0 = tx + 14 * k + small.width(tokens) + 8 * k;
        String said = Ui.fit(small, what[0], x + w - 10 * k - left0);
        ui.text(small, said, x + w - 10 * k - small.width(said), ry, c);
        if (acting) {
            double frac = Math.max(0, Math.min(1, left / Math.max(1, st.length())));
            float uy = y + h + 4 * k;
            TableArt.pill(ui, x + 6 * k, uy, w - 12 * k, 5 * k, Theme.withAlpha(Theme.SOOT, 0.7f));
            TableArt.pill(ui, x + 6 * k, uy, (float) ((w - 12 * k) * frac), 5 * k, left < 10 ? Theme.WARNING : Theme.ACCENT);
        }
    }

    /** How a stool stands, in a few words ({@code out[0]}), and the colour to say it in. */
    private static float[] status(Protocol.BlackjackState st, Protocol.BlackjackSeat seat, Blackjack.Phase phase,
                                  boolean acting, double left, String[] out) {
        switch (phase) {
            case OPEN, BETTING -> {
                if (seat.has(Protocol.BJS_DONE)) {
                    out[0] = seat.bet() > 0 ? "ready  ·  " + seat.bet() : "sitting out";
                    return seat.bet() > 0 ? Theme.OK : Theme.ITEM_DISABLED;
                }
                out[0] = seat.bet() > 0 ? "bet " + seat.bet() : "no bet yet";
                return seat.bet() > 0 ? Theme.ITEM_SELECTED : Theme.HINT;
            }
            case RESULTS -> {
                if (!seat.in()) {
                    out[0] = "sat out";
                    return Theme.ITEM_DISABLED;
                }
                long put = seat.insurance();
                for (Protocol.BlackjackHand h : seat.hands()) put += h.bet();
                long net = seat.won() - put;
                out[0] = net > 0 ? "won " + net : net == 0 ? "push" : "lost " + -net;
                return net > 0 ? TableArt.GOLD : net == 0 ? Theme.ITEM : Theme.ITEM_DISABLED;
            }
            default -> {
                if (!seat.in()) {
                    out[0] = "next round";
                    return Theme.ITEM_DISABLED;
                }
                if (phase == Blackjack.Phase.INSURANCE) {
                    if (!seat.has(Protocol.BJS_ANSWERED)) {
                        out[0] = "insurance?";
                        return Theme.ACCENT;
                    }
                    out[0] = seat.insurance() > 0 ? "insured" : "no insurance";
                    return Theme.ITEM;
                }
                StringBuilder sb = new StringBuilder();
                boolean anyLive = false;
                for (Protocol.BlackjackHand h : seat.hands()) {
                    if (!sb.isEmpty()) sb.append(" · ");
                    String t = total(h);
                    sb.append(t.startsWith("bust") ? "bust" : t);
                    anyLive |= !t.startsWith("bust");
                }
                if (acting) {
                    out[0] = String.format(Locale.ROOT, "%.0f s  ·  ", Math.ceil(left)) + sb;
                    return left < 10 ? Theme.WARNING : Theme.ACCENT;
                }
                out[0] = sb.toString();
                return anyLive ? Theme.ITEM_SELECTED : Theme.WARNING;
            }
        }
    }

    /** The news, if it is a player's doing ("Neon hits: soft 15"): it pops up over them ("Hits: soft 15"). */
    private void notePops(Session s, Protocol.BlackjackState st) {
        for (String part : st.news().split("  ·  ")) {
            for (Protocol.BlackjackSeat seat : st.seats()) {
                if (seat.player() == s.myId()) continue;
                Session.Person p = s.person(seat.player());
                if (p == null || !part.startsWith(p.name + " ")) continue;
                String rest = part.substring(p.name.length() + 1);
                if (rest.startsWith("and ") || rest.startsWith(", ")) continue;       // (several names: no one's)
                String said = rest.equals("is ready") ? "Ready" : rest.startsWith("has blackjack") ? "Blackjack!"
                        : rest.startsWith("ran out of time") ? "Out of time: stands" : capital(rest);
                float[] tone = rest.startsWith("busts") || rest.contains("and busts") || rest.startsWith("ran out")
                        ? Theme.rgb(255, 120, 120, 1)
                        : rest.startsWith("is ready") ? Theme.rgb(150, 236, 150, 1)
                        : rest.startsWith("hits") || rest.startsWith("stands") || rest.startsWith("asks")
                        ? Theme.rgb(120, 230, 255, 1) : Theme.rgb(255, 214, 102, 1);
                popped.put(seat.index(), said);
                poppedAt.put(seat.index(), opened);
                poppedTone.put(seat.index(), tone);
            }
        }
    }

    /** What the stool at {@code b} just did, sliding out from beside its badge and fading. */
    private void pop(Badge b, float k) {
        int i = b.seat.index();
        Double when = poppedAt.get(i);
        String said = popped.get(i);
        if (when == null || said == null) return;
        double age = opened - when;
        if (age >= 2.6) return;
        float rise = (float) Math.min(1, age / 0.25);
        float fade = (float) Math.max(0, Math.min(1, (2.6 - age) / 0.6));
        Font f = TableArt.font(ui, Math.round(14 * k), true);
        float pw = f.width(said) + 22 * k, ph = f.lineHeight() + 10 * k;
        // (beside the badge, away from the middle - the badges on the felt gather toward it, one beside another -
        // or toward it where the screen's edge is too near)
        boolean toRight = b.x + b.w / 2 >= ui.width() / 2f;
        float outX = toRight ? b.x + b.w + 16 * k : b.x - pw - 16 * k;
        if (outX < 8 * k || outX + pw > ui.width() - 8 * k) toRight = !toRight;
        float px = toRight ? b.x + b.w + 8 * k + 8 * k * rise : b.x - pw - 8 * k - 8 * k * rise;
        float py = b.y + (b.h - ph) / 2;
        px = Math.max(8 * k, Math.min(ui.width() - pw - 8 * k, px));
        float[] tone = poppedTone.getOrDefault(i, Theme.rgb(220, 220, 240, 1));
        TableArt.shadow(ui, px, py + 2, pw, ph, 8 * k, Theme.withAlpha(Theme.SOOT, 0.5f * fade));
        TableArt.pill(ui, px, py, pw, ph, Theme.withAlpha(tone, 0.95f * fade));
        ui.text(f, said, px + 11 * k, py + 5 * k, Theme.withAlpha(Theme.SOOT, fade));
    }

    // ------------------------------------------------------------------ bottom right: the betting, and the moves

    /** The chips to bet with, as this table has them: those between its least and its most. */
    private static long[] rack(Protocol.BlackjackState st) {
        List<Long> out = new ArrayList<>();
        for (long v : TableProps.CHIP_VALUES) if (v >= st.least() && v <= st.most()) out.add(v);
        if (out.isEmpty()) out.add(st.least());
        long[] a = new long[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    private void tray(Session s, Session.Blackjack b, Protocol.BlackjackState st, Protocol.BlackjackSeat me,
                      Blackjack.Phase phase, boolean myTurn, String turnKey, Layout at) {
        float k = at.k, pad = 14 * k, gap = 10 * k;
        float x = at.trayX, wd = at.trayW, cw = wd - 2 * pad;
        boolean open = phase == Blackjack.Phase.OPEN || phase == Blackjack.Phase.BETTING;
        boolean insuring = phase == Blackjack.Phase.INSURANCE && me.in() && !me.has(Protocol.BJS_ANSWERED)
                && insuredRound != st.round();
        float headH = 44 * k;
        float h;
        if (open) h = k * (14 + 44 + 6 + 20 + 10 + 50 + 8 + 36 + 10 + 34 + 10 + 46 + 14);
        else if (insuring) h = pad + headH + gap + 40 * k + gap + 48 * k + pad;
        else if (myTurn) h = pad + headH + gap + 52 * k + 8 * k + 40 * k + pad;
        else h = pad + headH + gap + 46 * k + pad;
        float y = at.h - h - 16 * k;
        trayTop = y;
        top = Math.min(top, y - 8 * k);
        boolean asked = myTurn || insuring || (open && !me.has(Protocol.BJS_DONE));
        TableArt.shadow(ui, x, y + 4, wd, h, 16 * k, Theme.withAlpha(Theme.SOOT, 0.6f));
        TableArt.round(ui, x, y, wd, h, 18 * k, Theme.withAlpha(Theme.PANEL, 0.86f));
        TableArt.round(ui, x + 2, y + 2, wd - 4, Math.min(h * 0.3f, 60 * k), 16 * k, Theme.withAlpha(Theme.TITLE, 0.035f));
        if (asked) {
            float pulse = (myTurn || insuring ? 0.5f : 0.35f) + 0.18f * (float) Math.sin(opened * 3);
            TableArt.halo(ui, x, y, wd, h, 10 * k, Theme.withAlpha(Theme.ACCENT, pulse));
        }
        float cx = x + pad, cy = y + pad;
        if (open) bets(s, b, st, me, phase, cx, cy, cw, k);
        else if (insuring) insurance(s, b, st, me, cx, cy, cw, headH, gap, k);
        else if (myTurn) turn(s, b, st, me, turnKey, cx, cy, cw, headH, gap, k);
        else between(s, b, st, me, phase, cx, cy, cw, headH, gap, k);
    }

    /**
     * The head of the tray while a clock runs for the player: its ring and seconds (or, with none, a chip), a
     * title and a line under it, and Need more time when it can be had.
     */
    private void clockHead(Session s, Protocol.BlackjackState st, Protocol.BlackjackSeat me, double left,
                           boolean running, double hurryAt, String title, float[] tc, String sub, boolean canMore,
                           String key, float x, float y, float w, float h, float k) {
        float r = h * 0.42f, rcx = x + r + 2 * k, rcy = y + h / 2;
        boolean hurry = running && left < hurryAt;
        TableArt.dot(ui, rcx, rcy, r + 3 * k, Theme.withAlpha(Theme.SOOT, 0.7f));
        if (running) {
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
            TableArt.chip(ui, 1, rcx, rcy - 1 * k, r * 0.55f, 1);
        }
        Font head = TableArt.font(ui, Math.round(19 * k), true);
        Font small = TableArt.font(ui, Math.round(13 * k), false);
        Font tiny = TableArt.font(ui, Math.round(11 * k), false);
        float tx = rcx + r + 12 * k;
        float mw = 150 * k, mh = 32 * k;
        float room = x + w - tx - (canMore || me.more() <= 0 ? mw + 10 * k : 0);
        TableArt.shadowed(ui, head, Ui.fit(head, title, room), tx, y + 1 * k, tc != null ? tc
                : hurry ? Theme.WARNING : Theme.ACCENT);
        ui.text(tiny, Ui.fit(tiny, sub, room), tx, y + head.lineHeight() + 5 * k, Theme.HINT);
        if (!canMore && me.more() > 0) return;
        int more = me.more();
        String moreKey = key + "|" + more;
        String ml = more > 0 ? String.format(Locale.ROOT, "More time +%.0f s", Blackjack.MORE_TIME)
                : "No more time";
        if (TableArt.button(ui, ml, small, x + w - mw, y + (h - mh) / 2, mw, mh, Theme.BRASS_LIGHT,
                canMore && more > 0 && !moreKey.equals(moreFor), false)) {
            s.blackjackMoreTime(table);
            moreFor = moreKey;
            Sounds.play(SoundKeys.ui("select"));
        }
        if (more > 0 && canMore) {
            String times = more == 1 ? "once more this round" : more + " times this round";
            ui.text(tiny, times, x + w - mw + (mw - tiny.width(times)) / 2, y + (h + mh) / 2 + 2 * k,
                    Theme.ITEM_DISABLED);
        }
    }

    /** Before the deal: the clock, the chips to put down, the amount, Clear / Same bet / Double, Deal me in. */
    private void bets(Session s, Session.Blackjack b, Protocol.BlackjackState st, Protocol.BlackjackSeat me,
                      Blackjack.Phase phase, float x, float y, float w, float k) {
        // (Layout's height for it adds these up: change the two together)
        float headH = 44 * k, infoH = 20 * k, rackH = 50 * k, sizerH = 36 * k, actH = 34 * k, dealH = 46 * k;
        float gap = 10 * k;
        boolean betting = phase == Blackjack.Phase.BETTING;
        boolean done = me.has(Protocol.BJS_DONE);
        double left = b.left();
        long bet = shownBet(s, me);
        long least = st.least(), most = mostBet(st, me);
        String title = done ? (bet > 0 ? "You're ready" : "Sitting this round out")
                : betting && left <= Blackjack.LAST_CALL + 0.5 && anyDone(st) ? "Last bets!" : "Place your bet";
        String sub = phase == Blackjack.Phase.OPEN ? "No clock till the first bet goes down"
                : done ? "Waiting for the others" : String.format(Locale.ROOT, "%.0f seconds to bet", Math.ceil(left));
        clockHead(s, st, me, left, betting, Blackjack.LAST_CALL + 0.5, title, done ? Theme.OK : null, sub, betting,
                "b" + st.round(), x, y, w, headH, k);
        float cy = y + headH + 6 * k;
        // --- what is down, and what is left
        Font small = TableArt.font(ui, Math.round(13 * k), false);
        long have = Math.max(0, me.tokens() - (bet - me.bet()));
        String info = bet > 0 ? "Your bet: " + Tokens.count(bet, "token") : !note.isEmpty() ? note : "No bet yet";
        String rest = "you have " + String.format(Locale.ROOT, "%,d", have);
        ui.text(small, Ui.fit(small, info, w - small.width(rest) - 12 * k), x, cy + 1 * k,
                bet > 0 ? Theme.ITEM_SELECTED : Theme.HINT);
        ui.text(small, rest, x + w - small.width(rest), cy + 1 * k, Theme.HINT);
        cy += infoH + gap;
        // --- the chips: each one pressed goes into the circle
        long[] rack = rack(st);
        float slot = w / rack.length;
        Font vf = TableArt.font(ui, Math.round(16 * k), true);
        for (long v : rack) {
            int i = 0;
            while (rack[i] != v) i++;
            float sx = x + i * slot, sw = slot - 8 * k;
            boolean can = bet + v <= most || (bet == 0 && v <= most);
            boolean hot = can && ui.hover(sx, cy, sw, rackH);
            if (hot) TableArt.round(ui, sx, cy, sw, rackH, 12 * k, Theme.withAlpha(Theme.TITLE, 0.06f));
            int kind = 0;
            for (int q = 0; q < TableProps.CHIP_VALUES.length; q++) if (TableProps.CHIP_VALUES[q] == v) kind = q;
            float chipR = 13 * k, lift = hot ? 3 * k : 0;
            TableArt.chip(ui, kind, sx + 20 * k, cy + rackH / 2 - lift, chipR, can ? 1 : 0.4f);
            String vl = String.format(Locale.ROOT, "%,d", v);
            ui.text(vf, Ui.fit(vf, vl, sw - 40 * k), sx + 38 * k, cy + (rackH - vf.lineHeight()) / 2,
                    can ? Theme.TITLE : Theme.ITEM_DISABLED);
            if (can && ui.clicked(sx, cy, sw, rackH)) {
                setBet(Math.min(most, Math.max(least, bet + v)));
                Field.stopTyping();
                Sounds.play(SoundKeys.ui("click"), 0.6);
            }
        }
        cy += rackH + 8 * k;
        // --- the amount (to type), - slider +
        float fieldW = 92 * k, step = 34 * k;
        float sliderW = w - fieldW - 2 * step - 3 * 8 * k;
        boolean any = most >= least;
        if (!typed.typing()) typed.text = String.valueOf(bet);
        boolean entered = typed.draw(ui, x, cy + 2 * k, fieldW, sizerH - 4 * k, "");
        if (typed.typing()) wasTyping = true;
        if (entered || (wasTyping && !typed.typing())) {
            wasTyping = false;
            long n;
            try {
                n = Long.parseLong(typed.text.isEmpty() ? "0" : typed.text);
            } catch (NumberFormatException e) {
                n = most;
            }
            setBet(n <= 0 ? 0 : Betting.clamp(n, least, Math.max(least, most)));
            typed.text = String.valueOf(want);
        }
        float bx = x + fieldW + 8 * k;
        Font sign = TableArt.font(ui, Math.round(19 * k), true);
        if (TableArt.button(ui, "–", sign, bx, cy + 2 * k, step, sizerH - 4 * k, Theme.BRASS, bet > least, false)) {
            setBet(Betting.clamp(bet - least, least, most));
        }
        bx += step + 8 * k;
        if (any) {
            double v = Betting.place(Math.max(least, bet), least, Math.max(least, most));
            double nv = ui.slider(bx, cy + (sizerH - 20 * k) / 2, sliderW, 20 * k, v);
            if (nv != v) setBet(Betting.amountAt(nv, least, Math.max(least, most), least));
            if (ui.hover(x, cy - rackH - 8 * k, w, rackH + sizerH + 8 * k) && ui.input().scroll() != 0) {
                long by = Math.round(ui.input().scroll()) * least;
                setBet(bet + by <= 0 ? 0 : Betting.clamp(bet + by, least, most));
                ui.input().consumeScroll();
            }
        }
        bx += sliderW + 8 * k;
        if (TableArt.button(ui, "+", sign, bx, cy + 2 * k, step, sizerH - 4 * k, Theme.BRASS, any && bet < most, false)) {
            setBet(Betting.clamp(Math.max(least, bet + least), least, most));
        }
        cy += sizerH + gap;
        // --- Clear, the same bet as last round, twice it
        long last = Math.min(me.last(), st.most());
        String[] labels = {"Clear", last > 0 ? "Same bet " + last : "Same bet", bet > 0 ? "Double " + bet * 2 : "Double"};
        boolean[] can = {bet > 0, last >= least && last != bet && last <= most, bet > 0 && bet * 2 <= most};
        float aw = (w - 2 * 8 * k) / 3;
        for (int i = 0; i < 3; i++) {
            if (TableArt.button(ui, labels[i], small, x + i * (aw + 8 * k), cy, aw, actH, Theme.BRASS, can[i], false)) {
                Field.stopTyping();
                switch (i) {
                    case 0 -> {
                        setBet(0);
                        Sounds.play(SoundKeys.ui("undo"), 0.8);
                    }
                    case 1 -> {
                        setBet(last);
                        Sounds.play(SoundKeys.ui("select"), 0.75);
                    }
                    default -> {
                        setBet(bet * 2);
                        Sounds.play(SoundKeys.ui("select"), 0.75);
                    }
                }
            }
        }
        cy += actH + gap;
        // --- Same bet each round, and Deal me in (or sitting this round out)
        Font act = TableArt.font(ui, Math.round(17 * k), true);
        float tw = w * 0.48f;
        if (TableArt.button(ui, sameEach ? "✓ Same bet each round" : "Same bet each round", small, x, cy, tw, dealH,
                TableArt.GOLD, true, sameEach)) {
            sameEach = !sameEach;
            note = "";
            sameRound = sameEach ? Integer.MIN_VALUE : sameRound;
            sameReady = -1;
            Sounds.play(SoundKeys.ui(sameEach ? "select" : "back"));
        }
        long sent = s.myBlackjackBet(table);
        String dl = done ? (sent > 0 ? "✓ Ready  ·  undo" : "✓ Sitting out  ·  undo")
                : bet > 0 ? "Deal me in" : "Sit this round out";
        float dx = x + tw + 8 * k, dw = w - tw - 8 * k;
        if (TableArt.button(ui, dl, act, dx, cy, dw, dealH, done ? Theme.OK : bet > 0 ? TableArt.GOLD : Theme.BRASS_LIGHT,
                true, done)) {
            flush(s, true);
            s.blackjackDone(table, !done);
            Field.stopTyping();
            Sounds.play(SoundKeys.ui(done ? "back" : "select"));
        }
    }

    /** Insurance offered (the dealer shows an ace): what it costs and pays, and yes or no. */
    private void insurance(Session s, Session.Blackjack b, Protocol.BlackjackState st, Protocol.BlackjackSeat me,
                           float x, float y, float w, float headH, float gap, float k) {
        double left = b.left();
        Protocol.BlackjackHand first = me.hands().get(0);
        long cost = Blackjack.insuranceFor(first.bet());
        boolean natural = total(first).equals("blackjack");
        clockHead(s, st, me, left, true, 6, "Insurance?", null, "The dealer shows an ace", true, "i" + st.round(), x,
                y, w, headH, k);
        float cy = y + headH + gap;
        Font small = TableArt.font(ui, Math.round(13 * k), false);
        String say = natural ? "You have blackjack: with insurance it's a win whatever the card face down is."
                : "Insurance costs " + Tokens.count(cost, "token") + " and pays 2 to 1 if the dealer has blackjack.";
        if (me.tokens() < cost) say = "Insurance costs " + Tokens.count(cost, "token") + ": you have only "
                + Tokens.count(me.tokens(), "token") + ".";
        ui.paragraph(small, say, x, cy, w, Theme.HINT);
        cy += 40 * k + gap;
        Font act = TableArt.font(ui, Math.round(17 * k), true);
        float bw = (w - 10 * k) / 2, bh = 48 * k;
        int answer = -1;
        if (TableArt.button(ui, "Insure for " + cost, act, x, cy, bw, bh, TableArt.GOLD, me.tokens() >= cost, false)) {
            answer = 1;
        }
        if (TableArt.button(ui, "No insurance", act, x + bw + 10 * k, cy, bw, bh, Theme.BRASS_LIGHT, true, false)) {
            answer = 0;
        }
        if (autoPlay && answer < 0 && opened - phaseAt > 1.2) answer = 0;
        if (answer >= 0) {
            s.blackjackInsure(table, answer == 1);
            insuredRound = st.round();
            Sounds.play(SoundKeys.ui(answer == 1 ? "select" : "back"), 0.8);
        }
    }

    /** The player's turn: its clock and More time, and Hit, Stand, Double, Split for the hand being played. */
    private void turn(Session s, Session.Blackjack b, Protocol.BlackjackState st, Protocol.BlackjackSeat me,
                      String key, float x, float y, float w, float headH, float gap, float k) {
        int hi = st.actorHand();
        Protocol.BlackjackHand hand = me.hands().get(hi);
        boolean waiting = key.equals(sentFor);
        double left = b.left();
        int[] d = st.dealer();
        String up = d.length > 0 && Cards.real(d[0]) ? aCard(d[0]) : "the dealer's card";
        int n = me.hands().size();
        String sub = (n > 1 ? "Hand " + (hi + 1) + " of " + n + ":  " + total(hand) : capital(total(hand))) + " against "
                + up;
        clockHead(s, st, me, left, true, 10, "Your turn", null, sub, true, "t" + key, x, y, w, headH, k);
        float cy = y + headH + gap;
        Font act = TableArt.font(ui, Math.round(20 * k), true);
        Font small = TableArt.font(ui, Math.round(15 * k), true);
        float bw = (w - 10 * k) / 2, bh = 52 * k, sh = 40 * k;
        int action = -1;
        if (TableArt.button(ui, "Hit", act, x, cy, bw, bh, Theme.OK, !waiting, false)) action = Protocol.BJ_HIT;
        if (TableArt.button(ui, "Stand", act, x + bw + 10 * k, cy, bw, bh, TableArt.GOLD, !waiting, false)) {
            action = Protocol.BJ_STAND;
        }
        cy += bh + 8 * k;
        boolean two = hand.size() == 2 && !hand.has(Protocol.BJH_SPLIT_ACES);
        boolean canDouble = two && me.tokens() >= hand.bet();
        boolean pair = two && Blackjack.value(hand.card(0)) == Blackjack.value(hand.card(1));
        boolean canSplit = pair && n < Protocol.BJ_MOST_HANDS && me.tokens() >= hand.bet();
        String dl = two ? "Double  +" + hand.bet() : "Double";
        String sl = pair ? "Split  +" + hand.bet() : "Split";
        if (TableArt.button(ui, dl, small, x, cy, bw, sh, Theme.BRASS_LIGHT, canDouble && !waiting, false)) {
            action = Protocol.BJ_DOUBLE;
        }
        if (TableArt.button(ui, sl, small, x + bw + 10 * k, cy, bw, sh, Theme.BRASS_LIGHT, canSplit && !waiting, false)) {
            action = Protocol.BJ_SPLIT;
        }
        if (autoPlay && action < 0 && !waiting && opened - keyAt > 1.2) {
            List<Integer> cards = new ArrayList<>();
            for (int c : hand.cards()) cards.add(c);
            int move = Blackjack.advice(cards, d.length > 0 ? d[0] : Cards.of(Cards.TEN, 0), canDouble, canSplit);
            action = switch (move) {
                case Blackjack.STAND -> Protocol.BJ_STAND;
                case Blackjack.DOUBLE -> Protocol.BJ_DOUBLE;
                case Blackjack.SPLIT -> Protocol.BJ_SPLIT;
                default -> Protocol.BJ_HIT;
            };
        }
        if (action >= 0) {
            s.blackjackMove(table, action, hi, hand.size());
            sentFor = key;
            Sounds.play(SoundKeys.ui("select"), action == Protocol.BJ_STAND ? 0.7 : 0.85);
        }
    }

    /** Not the player's move (the deal, the others' turns, the dealer's, the results): how things stand. */
    private void between(Session s, Session.Blackjack b, Protocol.BlackjackState st, Protocol.BlackjackSeat me,
                         Blackjack.Phase phase, float x, float y, float w, float headH, float gap, float k) {
        String right;
        float[] rc = Theme.HINT;
        String say;
        if (!me.in()) {
            right = "Not in this round";
            say = "Bets open again once this round is over.";
        } else if (phase == Blackjack.Phase.RESULTS) {
            long put = me.insurance();
            for (Protocol.BlackjackHand h : me.hands()) put += h.bet();
            long net = me.won() - put;
            right = net > 0 ? "You won " + String.format(Locale.ROOT, "%,d", net)
                    : net == 0 ? "Even: your bet back" : "You lost " + String.format(Locale.ROOT, "%,d", -net);
            rc = net > 0 ? TableArt.GOLD : net == 0 ? Theme.ITEM : Theme.ITEM_DISABLED;
            say = String.format(Locale.ROOT, "The next round opens in %.0f s.", Math.ceil(b.left()));
        } else {
            Protocol.BlackjackSeat actor = phase == Blackjack.Phase.PLAYING && st.actor() >= 0 ? st.seat(st.actor()) : null;
            Session.Person p = actor == null ? null : s.person(actor.player());
            right = switch (phase) {
                case DEALING -> "Dealing...";
                case INSURANCE -> "Waiting for the others";
                case PLAYING -> actor == null ? "" : String.format(Locale.ROOT, "%s's turn  ·  %.0f s",
                        p == null ? "Someone" : p.name, Math.ceil(b.left()));
                default -> "The dealer plays";
            };
            long put = 0;
            for (Protocol.BlackjackHand h : me.hands()) put += h.bet();
            int n = me.hands().size();
            say = "Your bet: " + Tokens.count(put, "token") + (n > 1 ? " on " + n + " hands" : "")
                    + (me.insurance() > 0 && !me.has(Protocol.BJS_INSURANCE_LOST) ? "  ·  insured" : "");
        }
        stackHead(me, right, rc, x, y, w, headH, k);
        float cy = y + headH + gap;
        Font small = TableArt.font(ui, Math.round(13 * k), false);
        float tw = w * 0.48f, bh = 46 * k;
        if (TableArt.button(ui, sameEach ? "✓ Same bet each round" : "Same bet each round", small, x, cy, tw, bh,
                TableArt.GOLD, true, sameEach)) {
            sameEach = !sameEach;
            note = "";
            sameRound = sameEach ? Integer.MIN_VALUE : sameRound;
            sameReady = -1;
            Sounds.play(SoundKeys.ui(sameEach ? "select" : "back"));
        }
        ui.paragraph(small, !note.isEmpty() && !sameEach ? note : say, x + tw + 12 * k, cy + 4 * k, w - tw - 12 * k,
                Theme.HINT);
    }

    /** The head of the tray with nothing asked of the player: their tokens in chips, and a word to its right. */
    private void stackHead(Protocol.BlackjackSeat me, String right, float[] rc, float x, float y, float w, float h,
                           float k) {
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
}
