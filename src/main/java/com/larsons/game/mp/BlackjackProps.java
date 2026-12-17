package com.larsons.game.mp;

import com.larsons.game.casino.Blackjack;
import com.larsons.game.casino.Cards;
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
 * What lies on the casino's blackjack tables as a round is played, drawn from {@code poker_props.glb} (the same
 * cards and chips as the poker tables'): each player's bet in the circle printed in front of their stool
 * ({@code casino_art.felt_blackjack}), their cards just inside it - cascading toward the dealer as they come, each
 * hand of a split side by side - their insurance on the insurance line, and the dealer's cards in front of the
 * dealer's rack, the second face down until it is turned over.
 *
 * <p>A card slides out of the shoe (on the dealer's left) the first time it is seen, and glides to its new place
 * when a pair is split; the dealer's second card turns over in the dealer's hand. Once the round is over, each
 * winning hand's bet lies with what it won, a push's alone, and a lost one's is gone.
 */
final class BlackjackProps {

    /**
     * How the room's tables are made (3D-Modeling's {@code casino_room.py}, {@code blackjack_table}): the curve's
     * centre from the table's middle toward the dealer, the felt's height; from that centre: the betting circles,
     * where a player's cards lie, the insurance line, the dealer's cards; and the shoe, in the table's own axes.
     */
    static final double CURVE = 0.45, FELT = 0.7615, CIRCLE = 0.697, CARDS = 0.592, INSURANCE = 0.515,
            DEALER = 0.235, SHOE_X = 0.59, SHOE_Y = 0.875, SHOE_Z = -0.30;
    /** Between the dealer's cards, and between a player's hands (along the curve); a cascaded card's step. */
    static final double DEALER_GAP = 0.074, HAND_GAP = 0.082, STEP_IN = 0.019, STEP_SIDE = 0.015;
    /** Seconds a card takes to slide out of the shoe; to turn over; how quickly a moved card glides (a second). */
    private static final double DEAL = 0.38, FLIP = 0.42, GLIDE = 10;

    private final Map<String, Predicate<Model.Part>> parts = new HashMap<>();
    private final float[] m = new float[16];
    /** Each card on each table as last drawn: where (x, z, its turn), and when it was first seen (System.nanoTime). */
    private final Map<String, double[]> cards = new HashMap<>();
    /** When the dealer's second card was first seen turned over, by table and round. */
    private final Map<String, Long> turned = new HashMap<>();
    private long last;
    private int sweep;

    /** The table's own axes, worked out from its USE marker (whose facing is the players' way: toward the dealer). */
    record Axes(double ox, double oz, double fx, double fz, double rx, double rz) {
        static Axes of(World.Usable u) {
            double yaw = u.facing() - Math.PI;
            return new Axes(u.x(), u.z(), Math.sin(yaw), Math.cos(yaw), Math.cos(yaw), -Math.sin(yaw));
        }

        /** The point (lx, lz) of the table's own axes (x along the dealer's edge, z toward the players). */
        double x(double lx, double lz) {
            return ox + rx * lx + fx * lz;
        }

        double z(double lx, double lz) {
            return oz + rz * lx + fz * lz;
        }

        /** The curve's centre (in the middle of the dealer's straight edge), where everything is placed from. */
        double cx() {
            return x(0, -CURVE);
        }

        double cz() {
            return z(0, -CURVE);
        }
    }

    /** Draw every blackjack table's cards and chips into {@code r} (the casino's room is being drawn). */
    void draw(Renderer r, Model props, World w, Session s) {
        if (props == null || w == null || s == null) return;
        long now = System.nanoTime();
        double dt = last == 0 ? 0 : Math.min(0.1, (now - last) / 1e9);
        last = now;
        for (Session.Blackjack b : s.blackjacks().values()) {
            Protocol.BlackjackState st = b.state();
            World.Usable u = w.usable(st.id());
            if (u == null) continue;
            table(r, props, w, s, u, st, now, dt);
        }
        // (now and then, forget the cards of rounds long gone)
        if (++sweep % 600 == 0) {
            cards.values().removeIf(c -> now - (long) c[3] > 120_000_000_000L);
            turned.values().removeIf(at -> now - at > 120_000_000_000L);
        }
    }

    private void table(Renderer r, Model props, World w, Session s, World.Usable u, Protocol.BlackjackState st,
                       long now, double dt) {
        Axes a = Axes.of(u);
        Blackjack.Phase phase = Blackjack.Phase.values()[Math.min(Blackjack.Phase.values().length - 1, st.phase())];
        boolean results = phase == Blackjack.Phase.RESULTS;
        String round = st.id() + "|" + st.round() + "|";
        double shoeX = a.x(SHOE_X, SHOE_Z), shoeZ = a.z(SHOE_X, SHOE_Z);
        // the dealer's cards, read from the players' side (their tops toward the dealer: u's facing)
        int[] dealer = st.dealer();
        double dealerYaw = u.facing();
        for (int i = 0; i < dealer.length; i++) {
            double lx = (i - (dealer.length - 1) / 2.0) * dealerSpread(dealer.length);
            double x = a.x(lx, -CURVE + DEALER), z = a.z(lx, -CURVE + DEALER);
            String key = round + "d" + i;
            double flip = 1;
            if (i == 1) {
                if (st.dealerHas(Protocol.BJD_SHOWN)) {
                    Long at = turned.computeIfAbsent(round, k -> now);
                    flip = Math.min(1, (now - at) / 1e9 / FLIP);
                } else {
                    flip = 0;
                }
            }
            card(r, props, i == 1 && flip < 1 ? (flip < 0.5 ? Cards.HIDDEN : dealer[i]) : dealer[i], x,
                    FELT + 0.0006 * i, z, dealerYaw, shoeX, shoeZ, key, now, dt, flip);
        }
        double cx = a.cx(), cz = a.cz();
        for (Protocol.BlackjackSeat seat : st.seats()) {
            World.Seat stool = w.seat(st.id(), seat.index());
            if (stool == null) continue;
            // (from the curve's centre toward the stool: in, and to the player's left)
            double dx = stool.x() - cx, dz = stool.z() - cz, d = Math.hypot(dx, dz);
            if (d < 1e-6) continue;
            double ox = dx / d, oz = dz / d;           // outward, toward the player
            double leftX = -oz, leftZ = ox;            // (the left of someone on the stool, facing the dealer)
            double facing = Math.atan2(-ox, -oz);      // a card's top toward the dealer's side
            int n = seat.hands().size();
            if (n == 0) {
                // before the deal: the bet in their circle (their own as they put it down)
                long bet = seat.player() == s.myId() && !seat.has(Protocol.BJS_LEFT)
                        ? s.myBlackjackBet(st.id()) : seat.bet();
                if (bet > 0 && (phase == Blackjack.Phase.OPEN || phase == Blackjack.Phase.BETTING)) {
                    chips(r, props, bet, cx + ox * CIRCLE, cz + oz * CIRCLE, leftX, leftZ, facing);
                }
                continue;
            }
            for (int h = 0; h < n; h++) {
                Protocol.BlackjackHand hand = seat.hands().get(h);
                double side = (h - (n - 1) / 2.0) * HAND_GAP;
                double bx = cx + ox * CARDS + leftX * side, bz = cz + oz * CARDS + leftZ * side;
                int seen = 0;
                for (int c = 0; c < hand.size(); c++) {
                    int card = hand.card(c);
                    // (a card keeps its key when its pair is split: it glides to its new hand)
                    seen = 0;
                    for (int g = 0; g < h; g++) for (int q = 0; q < seat.hands().get(g).size(); q++) {
                        if (seat.hands().get(g).card(q) == card) seen++;
                    }
                    for (int q = 0; q < c; q++) if (hand.card(q) == card) seen++;
                    String key = round + seat.index() + "|" + card + "|" + seen;
                    double x = bx - ox * STEP_IN * c - leftX * STEP_SIDE * c;
                    double z = bz - oz * STEP_IN * c - leftZ * STEP_SIDE * c;
                    card(r, props, card, x, FELT + 0.0007 * c + 0.0002 * h, z, facing + 0.05 * c, shoeX, shoeZ,
                            key, now, dt, 1);
                }
                // the hand's bet in the circle (a split hand's beside it); at the end, what it gave back
                long chips;
                if (results) chips = hand.won();
                else chips = hand.result() == Blackjack.BUST ? 0 : hand.bet();
                if (chips > 0) {
                    double side2 = (h - (n - 1) / 2.0) * HAND_GAP * 0.92;
                    chips(r, props, chips, cx + ox * CIRCLE + leftX * side2, cz + oz * CIRCLE + leftZ * side2,
                            leftX, leftZ, facing);
                }
            }
            // their insurance on the insurance line (paid three times over when the dealer has blackjack)
            long ins = seat.insurance();
            if (ins > 0 && !seat.has(Protocol.BJS_INSURANCE_LOST)) {
                long show = results ? (st.dealerHas(Protocol.BJD_BLACKJACK) ? ins * 3 : 0) : ins;
                if (show > 0) {
                    chips(r, props, show, cx + ox * INSURANCE - leftX * 0.07, cz + oz * INSURANCE - leftZ * 0.07,
                            leftX, leftZ, facing);
                }
            }
        }
    }

    /** How far apart the dealer's cards lie: closer as there are more of them. */
    static double dealerSpread(int n) {
        return n <= 5 ? DEALER_GAP : DEALER_GAP * 5 / n;
    }

    /**
     * A card lying at (x, y, z), its top toward {@code turn}: slid out of the shoe when it is first seen, gliding to
     * where it lies when that changes (a split), turned over as far as {@code flip} (0: face down, 1: face up).
     */
    private void card(Renderer r, Model props, int card, double x, double y, double z, double turn, double fromX,
                      double fromZ, String key, long now, double dt, double flip) {
        double[] c = cards.get(key);
        if (c == null) {
            c = new double[]{x, z, turn, now};
            cards.put(key, c);
        }
        double t = Math.min(1, (now - (long) c[3]) / 1e9 / DEAL);
        double lift = 0;
        double px, pz, pturn;
        if (t < 1) {
            double e = t * t * (3 - 2 * t);
            px = fromX + (x - fromX) * e;
            pz = fromZ + (z - fromZ) * e;
            pturn = turn + (1 - e) * 1.6;
            lift = Math.sin(Math.PI * t) * 0.05 + (1 - e) * 0.11;
            c[0] = x;
            c[1] = z;
            c[2] = turn;
        } else {
            double g = 1 - Math.exp(-GLIDE * dt);
            c[0] += (x - c[0]) * g;
            c[1] += (z - c[1]) * g;
            c[2] += Math.IEEEremainder(turn - c[2], 2 * Math.PI) * g;
            px = c[0];
            pz = c[1];
            pturn = c[2];
            lift = Math.hypot(x - c[0], z - c[1]) * 0.3;
        }
        String part = Cards.real(card) ? "card_" + card : "card_back";
        if (flip >= 1) {
            M4.placement(px, y + lift, pz, pturn, 1, m, 0);
            r.draw(props, m, null, part(part), null, 1);
            return;
        }
        // turning over: rolled about its own length, the back up for the first half, the face for the second
        double roll = Math.PI * (flip < 0.5 ? flip : flip - 1);
        double up = Math.sin(Math.PI * flip) * TableProps.CARD_W * 0.5;
        rolled(px, y + lift + up, pz, pturn, roll, m);
        r.draw(props, m, null, part(flip < 0.5 ? "card_back" : part), null, 1);
    }

    /** {@link M4#placement} turned {@code yaw}, then rolled {@code roll} about its own length (its z). */
    static void rolled(double x, double y, double z, double yaw, double roll, float[] m) {
        double c = Math.cos(yaw), s = Math.sin(yaw), cr = Math.cos(roll), sr = Math.sin(roll);
        M4.identity(m, 0);
        m[0] = (float) (c * cr);
        m[1] = (float) sr;
        m[2] = (float) (-s * cr);
        m[4] = (float) (-c * sr);
        m[5] = (float) cr;
        m[6] = (float) (s * sr);
        m[8] = (float) s;
        m[9] = 0;
        m[10] = (float) c;
        m[12] = (float) x;
        m[13] = (float) y;
        m[14] = (float) z;
    }

    /** {@code amount} in chips round (x, z): a stack of each kind it takes (the biggest first), along (ax, az). */
    private void chips(Renderer r, Model props, long amount, double x, double z, double ax, double az, double turn) {
        int[] counts = TableProps.breakDown(amount);
        int stacks = 0;
        for (int k : counts) stacks += (k + STACK - 1) / STACK;
        double gap = 0.044;
        int n = 0;
        for (int kind = counts.length - 1; kind >= 0; kind--) {
            int left = counts[kind];
            while (left > 0) {
                int here = Math.min(STACK, left);
                left -= here;
                double along = (n - (stacks - 1) / 2.0) * gap;
                double px = x + ax * along, pz = z + az * along;
                for (int k = 0; k < here; k++) {
                    M4.placement(px, FELT + k * TableProps.CHIP_H, pz, turn + k * 0.7 + n, 1, m, 0);
                    r.draw(props, m, null, part("chip_" + kind), null, 1);
                }
                n++;
            }
        }
    }

    /** The most chips in one stack before another is begun. */
    private static final int STACK = 10;

    private Predicate<Model.Part> part(String name) {
        return parts.computeIfAbsent(name, n -> p -> n.equals(p.name));
    }
}
