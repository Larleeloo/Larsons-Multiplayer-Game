package com.larsons.game.mp;

import com.larsons.game.casino.Cards;
import com.larsons.game.casino.Holdem;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What lies on the casino's poker tables as a hand is played, drawn from
 * {@code poker_props.glb} (3D-Modeling's {@code casino_props.py}): the cards
 * in the middle of the felt, each player's two in front of their chair, the
 * bets and the pot in chips, and the dealer's button.
 *
 * <p>Every player's two cards lie face down in front of them - their own too:
 * they see those big in their hand on the screen ({@link HoldemPanel}) - until
 * the showdown turns them up. A folded hand is gone (into the
 * muck). The pot sits between the cards and the dealer's tray; when the hand is
 * over, what each winner won sits in front of them instead. A card slides in
 * from the dealer's spot the first time it is seen.
 */
final class TableProps {

    /** The props' file in {@code assets/models}. */
    static final String FILE = "poker_props.glb";
    /** How high the felt is, and the card's and chip's sizes (as {@code casino_props.py} makes them), metres. */
    static final double FELT = 0.7625, CARD_W = 0.063 * 1.35, CARD_H = 0.088 * 1.35, CHIP_H = 0.0042;
    /**
     * Along the table and across it from its middle: the gap between the cards in the middle, how far they are
     * toward the players' side, and how far the pot is toward the dealer's (beyond the felt's name).
     */
    static final double BOARD_GAP = 0.1366, BOARD_Z = 0.023, POT_Z = -0.32;
    /** From a chair's middle toward the table: where its cards lie, its bet, and the button (beside the cards). */
    static final double CARDS_IN = 0.84, BET_IN = 0.99, BUTTON_SIDE = 0.15;
    /** What each chip is worth, by its kind (casino_art's CHIPS: white, red, green, black, purple, gold). */
    static final long[] CHIP_VALUES = {1, 5, 25, 100, 500, 1000};
    /** The most chips in one stack before another stack of the same is begun. */
    private static final int STACK = 10;
    /** Seconds a card takes to slide from the dealer to where it lies. */
    private static final double DEAL = 0.35;

    private final Map<String, Predicate<Model.Part>> parts = new HashMap<>();
    private final float[] m = new float[16];
    /** When each card on each table was first seen (System.nanoTime), by table, hand and place. */
    private final Map<String, Long> dealt = new HashMap<>();
    private int sweep;

    /** Draw every table's cards and chips into {@code r} (the casino's room is being drawn). */
    void draw(Renderer r, Model props, World w, Session s) {
        if (props == null || w == null || s == null) return;
        long now = System.nanoTime();
        for (Session.Table t : s.tables().values()) {
            Protocol.TableState st = t.state();
            World.Usable u = w.usable(st.id());
            if (u == null) continue;
            table(r, props, w, s.myId(), u, st, now);
        }
        // (now and then, forget the cards of hands long gone)
        if (++sweep % 600 == 0) dealt.values().removeIf(at -> now - at > 120_000_000_000L);
    }

    private void table(Renderer r, Model props, World w, int me, World.Usable u, Protocol.TableState st, long now) {
        // the table's own axes: its front (z) the dealer's side turned round, its x along its length
        double yaw = u.facing() - Math.PI;
        double fx = Math.sin(yaw), fz = Math.cos(yaw), rx = Math.cos(yaw), rz = -Math.sin(yaw);
        double dealerX = u.x() - fx * 0.55, dealerZ = u.z() - fz * 0.55;
        boolean live = st.phase() == Holdem.Phase.PLAYING.ordinal() || st.phase() == Holdem.Phase.RESULTS.ordinal();
        String hand = st.id() + "|" + st.hand() + "|";
        // the cards in the middle, on the places printed for them on the felt (casino_art's felt_poker), read from
        // the players across from the dealer (the table's front turned round: u's facing)
        int[] board = live ? st.board() : new int[0];
        for (int i = 0; i < board.length; i++) {
            double x = u.x() + rx * (i - 2) * BOARD_GAP + fx * BOARD_Z, z = u.z() + rz * (i - 2) * BOARD_GAP + fz * BOARD_Z;
            card(r, props, board[i], x, FELT, z, u.facing(), dealerX, dealerZ, hand + "b" + i, now);
        }
        long bets = 0;
        for (Protocol.TableSeat seat : st.seats()) {
            World.Seat chair = w.seat(st.id(), seat.index());
            if (chair == null) continue;
            double sx = Math.sin(chair.yaw()), sz = Math.cos(chair.yaw());
            // (the left of someone in the chair, facing the table)
            double lx = Math.cos(chair.yaw()), lz = -Math.sin(chair.yaw());
            bets += seat.bet();
            if (live && seat.has(Protocol.SEAT_IN_HAND) && !seat.has(Protocol.SEAT_FOLDED)) {
                double cx = chair.x() + sx * CARDS_IN, cz = chair.z() + sz * CARDS_IN;
                // (the player's own face down too, as at a real table, until shown)
                boolean down = seat.player() == me && !seat.has(Protocol.SEAT_SHOWN);
                int[] two = {down && Cards.real(seat.card0()) ? Cards.HIDDEN : seat.card0(),
                        down && Cards.real(seat.card1()) ? Cards.HIDDEN : seat.card1()};
                for (int k = 0; k < 2; k++) {
                    if (two[k] == Cards.NONE) continue;
                    double side = k == 0 ? 0.034 : -0.034;
                    card(r, props, two[k], cx + lx * side, FELT + 0.0008 * k, cz + lz * side,
                            chair.yaw() + (k == 0 ? 0.13 : -0.13), dealerX, dealerZ, hand + seat.index() + "c" + k, now);
                }
            }
            if (seat.index() == st.button() && live) {
                double bx = chair.x() + sx * CARDS_IN - lx * BUTTON_SIDE, bz = chair.z() + sz * CARDS_IN - lz * BUTTON_SIDE;
                M4.placement(bx, FELT, bz, chair.yaw(), 1, m, 0);
                r.draw(props, m, null, part("dealer_button"), null, 1);
            }
            // in front of each: their bet this round, or at the end what they won
            long chips = st.phase() == Holdem.Phase.RESULTS.ordinal() ? seat.won()
                    : st.phase() == Holdem.Phase.PLAYING.ordinal() ? seat.bet() : 0;
            if (chips > 0) {
                chips(r, props, chips, chair.x() + sx * BET_IN, chair.z() + sz * BET_IN, lx, lz, 1, chair.yaw());
            }
        }
        // the pot: all put in but the bets still in front of the players
        if (st.phase() == Holdem.Phase.PLAYING.ordinal()) {
            long pot = st.pot() - bets;
            if (pot > 0) chips(r, props, pot, u.x() + fx * POT_Z, u.z() + fz * POT_Z, rx, rz, 2, yaw);
        }
    }

    /** A card lying at (x, y, z), its top toward {@code turn}, slid in from the dealer when it is first seen. */
    private void card(Renderer r, Model props, int card, double x, double y, double z, double turn, double fromX,
                      double fromZ, String key, long now) {
        Long at = dealt.get(key);
        if (at == null) {
            at = now;
            dealt.put(key, at);
        }
        double t = Math.min(1, (now - at) / 1e9 / DEAL);
        if (t < 1) {
            double e = t * t * (3 - 2 * t);
            x = fromX + (x - fromX) * e;
            z = fromZ + (z - fromZ) * e;
            y += Math.sin(Math.PI * t) * 0.04;
            turn += (1 - e) * 2.4;
        }
        M4.placement(x, y, z, turn, 1, m, 0);
        r.draw(props, m, null, part(Cards.real(card) ? "card_" + card : "card_back"), null, 1);
    }

    /**
     * {@code amount} in chips round (x, z): a stack of each kind it takes (the biggest first), side by
     * side along (ax, az); {@code rows} rows of them (the pot's heap).
     */
    private void chips(Renderer r, Model props, long amount, double x, double z, double ax, double az, int rows,
                       double turn) {
        int[] counts = breakDown(amount);
        int stacks = 0;
        for (int c : counts) stacks += (c + STACK - 1) / STACK;
        int perRow = (stacks + rows - 1) / rows;
        double gap = 0.046;
        int n = 0;
        for (int kind = counts.length - 1; kind >= 0; kind--) {
            int left = counts[kind];
            while (left > 0) {
                int here = Math.min(STACK, left);
                left -= here;
                int row = n / perRow, col = n % perRow;
                int inRow = Math.min(perRow, stacks - row * perRow);
                double along = (col - (inRow - 1) / 2.0) * gap;
                double back = (row - (rows - 1) / 2.0) * gap;
                // (the second row a little across from the first: a heap, not a grid)
                double px = x + ax * (along + (row % 2) * gap / 2) + az * back;
                double pz = z + az * (along + (row % 2) * gap / 2) - ax * back;
                for (int k = 0; k < here; k++) {
                    M4.placement(px, FELT + k * CHIP_H, pz, turn + k * 0.7 + n, 1, m, 0);
                    r.draw(props, m, null, part("chip_" + kind), null, 1);
                }
                n++;
            }
        }
    }

    /** How many chips of each kind make {@code amount} (the fewest: the biggest first). */
    static int[] breakDown(long amount) {
        int[] out = new int[CHIP_VALUES.length];
        for (int k = CHIP_VALUES.length - 1; k >= 0 && amount > 0; k--) {
            long n = amount / CHIP_VALUES[k];
            // (a great heap of gold is drawn as three stacks of it)
            out[k] = (int) Math.min(n, k == CHIP_VALUES.length - 1 ? STACK * 3 : Integer.MAX_VALUE);
            amount -= n * CHIP_VALUES[k];
        }
        return out;
    }

    private Predicate<Model.Part> part(String name) {
        return parts.computeIfAbsent(name, n -> p -> n.equals(p.name));
    }
}
