package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.casino.Cards;
import com.larsons.game.casino.HandRank;
import com.larsons.game.casino.Holdem;
import com.larsons.game.gfx.Texture;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Sitting at one of the casino's Texas hold'em tables: drawn over the lobby
 * (the table stays in sight - the cards and chips lie on it, {@link
 * TableProps}) while the player sits there.
 *
 * <ul>
 *   <li>Top right, who sits round the table: the button, each player's
 *       tokens, and what they did last (or are ready, or won); and getting up.</li>
 *   <li>Bottom right, the player's own two cards and the cards in the middle,
 *       the pot, what their hand is so far, whose turn it is - and on their
 *       turn Fold, Check or Call, Bet or Raise (the amount on a slider, or
 *       the least raise, half the pot, the pot), All in. Between hands, Ready.</li>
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
    private float top;
    /** The raise on the slider, and what it was set for (a new turn starts it at the least raise again). */
    private long raiseTo = -1;
    private String raiseFor = "";
    /** A move sent and not yet heard back (its turn's key): the buttons wait. */
    private String sentFor = "";
    private boolean myTurnBefore;
    /** --open=poker+ready / +play: ready for every hand by itself, and (play) checking or calling on its turn. */
    private boolean autoReady, autoPlay;
    private double autoAt = -1, turnAt;
    /** Esc in the middle of a hand: the lobby's menu, not up from the table ({@link #takeMenu}). */
    private boolean menu;

    private static Texture deck;
    private static boolean deckTried;
    /** The deck's picture (casino_art.py's poker_cards.png): 13 ranks across, the four suits down, then the back. */
    private static final int DECK_COLS = 13, DECK_ROWS = 5;

    HoldemPanel(Arcade arcade, String table, String label) {
        this.arcade = arcade;
        this.ui = arcade.ui();
        this.table = table;
        this.label = label;
    }

    /** Where the panel at the foot of the screen begins (the toasts go above it). */
    float top() {
        return top;
    }

    /** Whether Esc asked for the lobby's menu since last asked (it does in the middle of a hand). */
    boolean takeMenu() {
        boolean m = menu;
        menu = false;
        return m;
    }

    /** Ready for every hand by itself ({@code --open=poker+ready}); with {@code play}, its turns played too. */
    void autoReady(boolean play) {
        autoReady = true;
        autoPlay = play;
    }

    /** Draw it, and handle what is pressed; false once the player has got up (or was never sat down). */
    boolean draw(Session s, double dt) {
        opened += dt;
        Session.Table t = s.table(table);
        Protocol.TableState st = t == null ? null : t.state();
        Protocol.TableSeat me = st == null ? null : st.seatOf(s.myId());
        if (me == null && opened > 3) return false;         // (the host never sat them, or stood them up: it says why)
        Holdem.Phase phase = st == null ? Holdem.Phase.WAITING : Holdem.Phase.values()[Math.min(3, st.phase())];
        boolean inHand = me != null && me.has(Protocol.SEAT_IN_HAND) && phase == Holdem.Phase.PLAYING;
        boolean myTurn = inHand && st.actor() == me.index() && !st.dealing();
        if (myTurn && !myTurnBefore) {
            Sounds.play(SoundKeys.ui("open"), 0.8);
            turnAt = opened;
        }
        myTurnBefore = myTurn;

        boolean up = seats(s, t, st, me, phase);
        if (up) {
            s.leaveTable(table);
            Sounds.play(SoundKeys.ui("back"));
            return false;
        }
        foot(s, t, st, me, phase, inHand, myTurn);

        // Esc: up from the table between hands; in one, the lobby's menu (folding is Get up's, on purpose)
        boolean esc = !Field.anyTyping() && (ui.input().pressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE)
                || ui.input().pressed(com.larsons.game.input.Action.PAUSE));
        if (esc) {
            ui.input().consumeKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
            ui.input().consume(com.larsons.game.input.Action.PAUSE);
            if (inHand && !me.has(Protocol.SEAT_FOLDED)) {
                menu = true;
            } else {
                s.leaveTable(table);
                Sounds.play(SoundKeys.ui("back"));
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ who sits round the table

    /** The list of who sits here, top right; true when Get up was pressed. */
    private boolean seats(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me,
                          Holdem.Phase phase) {
        float w = Math.min(360, ui.width() * 0.34f), x = ui.width() - w - 14, y = 14;
        List<Protocol.TableSeat> list = st == null ? List.of() : st.seats();
        float rh = 27, h = 96 + Math.max(1, list.size()) * rh + 8;
        ui.panel(x, y, w, h);
        float cx = x + 16, cw = w - 32;
        String title = st == null ? label : st.label();
        Neon.text(ui, ui.body, Neon.fit(ui, title, cw - 96), cx, y + 12, Theme.TITLE);
        boolean up = ui.button(inHandNow(me, phase) ? "Get up (fold)" : "Get up", x + w - 106, y + 10, 92, 28);
        String blinds = st == null ? "Sitting down..." : "Blinds " + st.small() + " / " + Tokens.count(st.big(), "token")
                + (st.hand() > 0 ? "  ·  hand " + st.hand() : "");
        ui.text(ui.tiny, blinds, cx, y + 42, Theme.HINT);
        ui.rect(cx, y + 62, cw, 1, Theme.withAlpha(Theme.ACCENT, 0.7f));
        ui.text(ui.tiny, "Player", cx + 26, y + 68, Theme.HINT);
        ui.text(ui.tiny, "Tokens", cx + cw * 0.50f, y + 68, Theme.HINT);
        float ry = y + 90;
        if (st == null) return up;
        double left = t.left();
        for (Protocol.TableSeat seat : list) {
            Session.Person p = s.person(seat.player());
            boolean mine = me != null && seat.player() == me.player();
            boolean acting = phase == Holdem.Phase.PLAYING && st.actor() == seat.index() && !st.dealing();
            if (acting) {
                // whose turn: lit, its clock running down under it
                ui.rect(x + 6, ry - 3, w - 12, rh - 2, Theme.withAlpha(Theme.ACCENT, 0.16f));
                double frac = Math.max(0, Math.min(1, left / Holdem.TURN_TIME));
                ui.rect(x + 6, ry + rh - 6, (float) ((w - 12) * frac), 2, left < 8 ? Theme.WARNING : Theme.ACCENT);
            }
            if (seat.index() == st.button() && st.hand() > 0) {
                ui.disc(cx + 8, ry + 9, 9, Theme.withAlpha(Theme.TITLE, 0.92f));
                ui.text(ui.tiny, "D", cx + 8 - ui.tiny.width("D") / 2, ry + 9 - ui.tiny.lineHeight() / 2, Theme.SOOT);
            }
            String name = (p == null ? "Someone" : p.name) + (mine ? " (you)" : "");
            float nameW = cw * 0.50f - 30;
            String plate = p == null ? null : Plates.of(p.look);
            boolean out = seat.has(Protocol.SEAT_FOLDED) || seat.has(Protocol.SEAT_LEFT);
            if (plate != null && !out) {
                String n = Neon.fit(ui, p.name, nameW - 26);
                float pw = Plates.width(ui.small, n);
                Plates.draw(ui, ui.small, n, plate, cx + 22, ry - 2, pw, 22, 1, Theme.ITEM);
            } else {
                ui.text(ui.small, Neon.fit(ui, name, nameW), cx + 26, ry, out ? Theme.ITEM_DISABLED
                        : mine ? Theme.BRASS_LIGHT : Theme.ITEM);
            }
            ui.text(ui.small, String.format(Locale.ROOT, "%,d", seat.tokens()), cx + cw * 0.50f, ry,
                    out ? Theme.ITEM_DISABLED : Theme.ITEM);
            String what;
            float[] c;
            switch (phase) {
                case WAITING, COUNTDOWN -> {
                    what = seat.has(Protocol.SEAT_READY) ? "ready" : "not ready";
                    c = seat.has(Protocol.SEAT_READY) ? Theme.OK : Theme.ITEM_DISABLED;
                }
                case PLAYING -> {
                    if (!seat.has(Protocol.SEAT_IN_HAND)) {
                        what = seat.has(Protocol.SEAT_READY) ? "next hand" : "sitting out";
                        c = Theme.ITEM_DISABLED;
                    } else if (seat.has(Protocol.SEAT_LEFT)) {
                        what = "got up";
                        c = Theme.ITEM_DISABLED;
                    } else if (seat.has(Protocol.SEAT_FOLDED)) {
                        what = "folded";
                        c = Theme.ITEM_DISABLED;
                    } else if (acting) {
                        what = String.format(Locale.ROOT, "thinking  %.0f s", Math.ceil(left));
                        c = Theme.ACCENT;
                    } else {
                        what = lastMove(seat);
                        c = seat.has(Protocol.SEAT_ALL_IN) ? Theme.WARNING : Theme.ITEM_SELECTED;
                    }
                }
                default -> {
                    if (seat.won() > 0) {
                        what = "won " + String.format(Locale.ROOT, "%,d", seat.won());
                        c = Theme.OK;
                    } else if (seat.has(Protocol.SEAT_SHOWN) && seat.hand() >= 0) {
                        what = HandRank.kindName(HandRank.kind(seat.hand()));
                        c = Theme.ITEM;
                    } else {
                        what = seat.has(Protocol.SEAT_READY) ? "ready" : seat.has(Protocol.SEAT_FOLDED) ? "folded" : "";
                        c = seat.has(Protocol.SEAT_READY) ? Theme.OK : Theme.ITEM_DISABLED;
                    }
                }
            }
            what = Neon.fit(ui, what, cw * 0.36f);
            ui.text(ui.small, what, cx + cw - ui.small.width(what), ry, c);
            ry += rh;
        }
        return up;
    }

    private static boolean inHandNow(Protocol.TableSeat me, Holdem.Phase phase) {
        return me != null && phase == Holdem.Phase.PLAYING && me.has(Protocol.SEAT_IN_HAND)
                && !me.has(Protocol.SEAT_FOLDED);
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

    // ------------------------------------------------------------------ the cards, and what to do

    private void foot(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me, Holdem.Phase phase,
                      boolean inHand, boolean myTurn) {
        float w = Math.min(700, ui.width() * 0.56f), h = 214;
        float x = ui.width() - w - 14, y = ui.height() - h - 14;
        top = y;
        ui.panel(x, y, w, h);
        float cx = x + 16;
        // --- the player's cards, and the board
        float cw0 = 74, ch0 = 104, cy = y + 12;
        boolean live = phase == Holdem.Phase.PLAYING || phase == Holdem.Phase.RESULTS;
        int[] mine = me != null && live && me.has(Protocol.SEAT_IN_HAND) ? new int[]{me.card0(), me.card1()} : null;
        for (int k = 0; k < 2; k++) {
            float px = cx + k * (cw0 + 6);
            if (mine != null && mine[k] != Cards.NONE) {
                card(mine[k], px, cy, cw0, ch0, me.has(Protocol.SEAT_FOLDED) ? 0.45f : 1f);
            } else {
                slot(px, cy, cw0, ch0);
            }
        }
        float bx = cx + 2 * (cw0 + 6) + 18, bw = 60, bh = 84, by = cy + (ch0 - bh);
        int[] board = live && st != null ? st.board() : new int[0];
        for (int i = 0; i < 5; i++) {
            float px = bx + i * (bw + 5);
            if (i < board.length) card(board[i], px, by, bw, bh, 1);
            else slot(px, by, bw, bh);
        }
        // --- the pot, and the player's hand so far
        float ix = bx + 5 * (bw + 5) + 12, iw = x + w - 14 - ix;
        if (st != null && phase == Holdem.Phase.PLAYING) {
            ui.text(ui.tiny, "Pot", ix, cy + 2, Theme.HINT);
            Neon.text(ui, ui.body, Neon.fit(ui, Tokens.count(st.pot(), "token"), iw), ix, cy + 18, Theme.BRASS_LIGHT);
        } else if (st != null && phase == Holdem.Phase.RESULTS && !st.pots().isEmpty()) {
            long total = 0;
            for (Protocol.TablePot p : st.pots()) total += p.amount();
            ui.text(ui.tiny, st.pots().size() > 1 ? st.pots().size() + " pots" : "Pot", ix, cy + 2, Theme.HINT);
            Neon.text(ui, ui.body, Neon.fit(ui, Tokens.count(total, "token"), iw), ix, cy + 18, Theme.BRASS_LIGHT);
        }
        if (mine != null && Cards.real(mine[0]) && Cards.real(mine[1])) {
            String hand = handSoFar(mine, board);
            ui.text(ui.tiny, me.has(Protocol.SEAT_FOLDED) ? "You folded" : "You have", ix, cy + 52, Theme.HINT);
            ui.paragraph(ui.small, hand, ix, cy + 68, iw, me.has(Protocol.SEAT_FOLDED) ? Theme.ITEM_DISABLED
                    : Theme.ITEM_SELECTED);
        }

        // --- what is going on
        float sy = y + 126;
        String state = state(s, t, st, me, phase, inHand, myTurn);
        float[] sc = myTurn ? Theme.ACCENT : Theme.BRASS_LIGHT;
        float stateW = ui.body.width(state);
        ui.text(ui.body, Neon.fit(ui, state, w - 32), cx, sy, sc);
        String news = st == null ? "" : st.news();
        if (!news.isEmpty() && !myTurn && stateW + 40 < w - 32) {
            ui.text(ui.small, Neon.fit(ui, news, w - 48 - stateW), cx + stateW + 16, sy + 3, Theme.ITEM);
        }

        // --- the buttons
        float rowY = y + h - 54, rowH = 42;
        if (myTurn) {
            turn(s, st, me, cx, rowY, w - 32, rowH, sy);
        } else if (me != null && !inHand) {
            boolean ready = me.has(Protocol.SEAT_READY);
            String r = ready ? "Not ready" : phase == Holdem.Phase.RESULTS || phase == Holdem.Phase.PLAYING
                    ? "Ready for the next hand" : "Ready";
            boolean can = me.tokens() >= (st == null ? 1 : st.big());
            if (ui.button(r, cx, rowY, 280, rowH, !ready && can, can || ready)) {
                s.tableReady(table, !ready);
                Sounds.play(SoundKeys.ui(ready ? "back" : "select"));
            }
            String have = "You have " + Tokens.count(me.tokens(), "token") + (can ? "." : ": the big blind is "
                    + Tokens.count(st.big(), "token") + ".");
            ui.paragraph(ui.small, have + " Bets come straight out of your tokens, and a pot you win goes"
                    + " straight back in.", cx + 296, rowY - 2, w - 32 - 296, Theme.HINT);
            if (autoReady && !ready && can && opened - autoAt > 1.0 && (phase != Holdem.Phase.RESULTS || t.left() < 3.5)) {
                autoAt = opened;
                s.tableReady(table, true);
            }
        } else if (me != null) {
            String have = "You have " + Tokens.count(me.tokens(), "token") + " left to bet"
                    + (me.has(Protocol.SEAT_ALL_IN) ? ": you're all in." : ".");
            ui.text(ui.small, have, cx, rowY + 12, Theme.HINT);
        }
    }

    /** The line saying what is going on. */
    private String state(Session s, Session.Table t, Protocol.TableState st, Protocol.TableSeat me, Holdem.Phase phase,
                         boolean inHand, boolean myTurn) {
        if (st == null) return "Sitting down...";
        int seated = 0, ready = 0;
        for (Protocol.TableSeat seat : st.seats()) {
            if (seat.has(Protocol.SEAT_LEFT)) continue;
            seated++;
            if (seat.has(Protocol.SEAT_READY)) ready++;
        }
        return switch (phase) {
            case WAITING -> seated < 2 ? "Waiting for someone else to sit down"
                    : "Waiting for everyone to be ready (" + ready + " of " + seated + ")";
            case COUNTDOWN -> String.format(Locale.ROOT, "Dealing in %.0f...", Math.max(1, Math.ceil(t.left())));
            case PLAYING -> {
                if (st.dealing()) yield st.street() == Holdem.PREFLOP ? "Dealing..." : "The " + street(st.street() + 1)
                        + "...";
                if (myTurn) {
                    long toCall = Math.max(0, st.currentBet() - me.bet());
                    yield String.format(Locale.ROOT, "Your turn  ·  %.0f s", Math.ceil(t.left()))
                            + (toCall > 0 ? "  ·  " + Tokens.count(toCall, "token") + " to call" : "");
                }
                Protocol.TableSeat actor = st.seat(st.actor());
                Session.Person p = actor == null ? null : s.person(actor.player());
                String who = p == null ? "Someone" : p.name;
                yield street(st.street()).substring(0, 1).toUpperCase(Locale.ROOT) + street(st.street()).substring(1)
                        + "  ·  " + (actor == null ? "" : who + "'s turn")
                        + (inHand || me == null ? "" : "  ·  you're in the next hand");
            }
            case RESULTS -> "Hand over";
        };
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

    /** Fold, Check / Call, Bet / Raise (with its amount), All in: the player's turn. */
    private void turn(Session s, Protocol.TableState st, Protocol.TableSeat me, float x, float y, float w, float h,
                      float sy) {
        long toCall = Math.max(0, st.currentBet() - me.bet());
        long most = me.bet() + me.tokens();
        boolean canRaise = me.has(Protocol.SEAT_CAN_RAISE) && most > st.currentBet();
        long least = Math.min(st.minRaiseTo(), most);
        String key = st.hand() + "|" + st.street() + "|" + st.currentBet() + "|" + st.actor();
        if (!key.equals(raiseFor)) {
            raiseFor = key;
            raiseTo = least;
        }
        raiseTo = Math.max(least, Math.min(most, raiseTo));
        boolean waiting = key.equals(sentFor);
        float gap = 6;
        float fold = 92, call = 138, raise = 156, step = 34, all = 104;
        float slider = Math.max(60, w - fold - call - raise - 2 * step - all - 6 * gap);
        float bx = x;
        int action = -1;
        long amount = 0;
        if (ui.button("Fold", bx, y, fold, h, false, !waiting)) action = Holdem.FOLD;
        bx += fold + gap;
        String callLabel = toCall == 0 ? "Check" : toCall >= me.tokens() ? "Call all in " + me.tokens()
                : "Call " + toCall;
        if (ui.button(callLabel, bx, y, call, h, false, !waiting)) action = toCall == 0 ? Holdem.CHECK : Holdem.CALL;
        bx += call + gap;
        if (canRaise) {
            boolean allIn = raiseTo >= most;
            String rl = allIn ? "All in " + most : (st.currentBet() == 0 ? "Bet " : "Raise to ") + raiseTo;
            if (ui.button(rl, bx, y, raise, h, false, !waiting)) {
                action = allIn ? Holdem.ALL_IN : Holdem.RAISE;
                amount = raiseTo;
            }
            bx += raise + gap;
            if (ui.button("-", bx, y + 4, step, h - 8, false, raiseTo > least)) raiseTo -= st.big();
            bx += step + gap;
            double v = most > least ? (raiseTo - least) / (double) (most - least) : 1;
            double nv = ui.slider(bx, y + (h - 18) / 2, slider, 18, v);
            if (nv != v) raiseTo = least + Math.round((most - least) * nv / st.big()) * st.big();
            bx += slider + gap;
            if (ui.button("+", bx, y + 4, step, h - 8, false, raiseTo < most)) raiseTo += st.big();
            bx += step + gap;
            if (ui.button("All in", bx, y, all, h, false, !waiting)) {
                action = Holdem.ALL_IN;
                amount = most;
            }
            raiseTo = Math.max(least, Math.min(most, raiseTo));
            // quick amounts: the least raise, half the pot, the pot (all after calling)
            long pot = st.pot() + toCall;
            long[] quick = {least, st.currentBet() + pot / 2, st.currentBet() + pot};
            String[] names = {"Least", "½ pot", "Pot"};
            float qx = x + w;
            for (int i = quick.length - 1; i >= 0; i--) {
                float qw = 62;
                qx -= qw;
                long to = Math.max(least, Math.min(most, quick[i]));
                if (ui.button(names[i], qx, sy - 4, qw, 26, false, true)) raiseTo = to;
                qx -= 6;
            }
        }
        if (autoPlay && action < 0 && !waiting && opened - turnAt > 1.2) {
            // (trying it out: checks, calls what is small, folds the rest)
            action = toCall == 0 ? Holdem.CHECK : toCall <= Math.max(st.big() * 4, me.tokens() / 4) ? Holdem.CALL
                    : Holdem.FOLD;
        }
        if (action >= 0) {
            s.tableAct(table, action, amount);
            sentFor = key;
            Sounds.play(SoundKeys.ui(action == Holdem.FOLD ? "back" : "select"));
        }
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

    // ------------------------------------------------------------------ cards on the screen

    /** A card at (x, y), {@code w} x {@code h}: its face, or its back for one hidden. */
    private void card(int card, float x, float y, float w, float h, float alpha) {
        Texture tex = deck();
        ui.rect(x - 1, y + 2, w + 2, h + 1, Theme.withAlpha(Theme.SOOT, 0.45f * alpha));
        if (tex != null) {
            int col = Cards.real(card) ? Cards.rank(card) : 0, row = Cards.real(card) ? Cards.suit(card) : 4;
            float u0 = col / (float) DECK_COLS, u1 = (col + 1) / (float) DECK_COLS;
            float v0 = row / (float) DECK_ROWS, v1 = (row + 1) / (float) DECK_ROWS;
            ui.image(tex, x, y, w, h, u0 + 0.0008f, v0 + 0.001f, u1 - 0.0008f, v1 - 0.001f,
                    new float[]{alpha, alpha, alpha, 1});
            return;
        }
        // (no picture: a plain card)
        ui.rect(x, y, w, h, Cards.real(card) ? new float[]{0.96f * alpha, 0.94f * alpha, 0.9f * alpha, 1}
                : Theme.withAlpha(Theme.ACCENT, 0.8f));
        if (Cards.real(card)) {
            String c = Cards.corner(card) + "shdc".charAt(Cards.suit(card));
            ui.text(ui.body, c, x + 6, y + 4, Cards.red(card) ? new float[]{0.75f, 0.1f, 0.12f, 1} : Theme.SOOT);
        }
    }

    /** Where a card will be: an outline on the felt. */
    private void slot(float x, float y, float w, float h) {
        ui.rect(x, y, w, h, Theme.withAlpha(Theme.SOOT, 0.35f));
        ui.outline(x, y, w, h, 1, Theme.withAlpha(Theme.BRASS_DARK, 0.6f));
    }

    /** The deck's picture ({@code assets/casino/poker_cards.png}), read the first time; null when it is missing. */
    private Texture deck() {
        if (deckTried) return deck;
        deckTried = true;
        Path p = arcade.settings().assets.resolve("casino").resolve("poker_cards.png");
        try {
            if (Files.isRegularFile(p)) {
                BufferedImage img = ImageIO.read(p.toFile());
                if (img != null) deck = Texture.of(img, false);
            }
        } catch (Exception e) {
            System.err.println("[arcade] cannot read " + p + ": " + e);
        }
        if (deck == null) System.err.println("[arcade] no cards' picture at " + p + ": plain cards instead");
        return deck;
    }
}
