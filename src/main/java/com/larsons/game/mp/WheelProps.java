package com.larsons.game.mp;

import com.larsons.game.casino.Roulette;
import com.larsons.game.casino.Spin;
import com.larsons.game.casino.Wheel;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What moves on the casino's roulette tables, drawn from {@code poker_props.glb}
 * (3D-Modeling's {@code casino_props.py}): the wheel's turning part, turning in
 * its bowl, and the ball - round the track as the host spins, down over the
 * diamonds and into the pocket the host drew ({@link WheelMotion}); each
 * player's chips on the layout in their stool's colour, where they put them;
 * and at the end the dolly on the winning number, the losing chips gone.
 */
final class WheelProps {

    /**
     * Where things are on a roulette table, in its own axes (casino_room.py's roulette_table: x along it, z toward
     * its players, metres): the wheel's middle, the turning part's top, the felt; and how the felt's picture lies
     * on it (casino_room's layout: across its 2.15 m from -0.55, and its 0.98 m deep, each stretched 4%).
     */
    static final double WHEEL_X = -1.05, ROTOR_Y = 0.835, FELT = 0.768;
    static final double LAYOUT_MID = 0.525, LAYOUT_W = 2.15 * 1.04, LAYOUT_H = 0.98 * 1.04;
    /**
     * A chip's height (casino_props.py's), and how far apart the chips of two stools on one spot stand; the chips
     * drawn half as large again (the layout's numbers are larger than life, so the chips are too).
     */
    private static final double CHIP_SCALE = 1.5, CHIP_H = 0.0042 * CHIP_SCALE, APART = 0.017 * CHIP_SCALE;

    private final Map<String, WheelMotion> motions = new HashMap<>();
    private final Map<String, Predicate<Model.Part>> parts = new HashMap<>();
    private final float[] m = new float[16];

    /** Every table's wheel moved on a frame ({@code dt} seconds): called once a frame, before drawing. */
    void update(Session s, double dt) {
        if (s == null) return;
        for (Session.Wheel w : s.wheels().values()) {
            motions.computeIfAbsent(w.state().id(), k -> new WheelMotion()).update(w, dt);
        }
    }

    /** How table {@code id}'s wheel turns, as shown (null: not heard of). */
    WheelMotion motion(String id) {
        return motions.get(id);
    }

    /** Draw every roulette table's wheel, ball and chips into {@code r} (the casino's room is being drawn). */
    void draw(Renderer r, Model props, World w, Session s) {
        if (props == null || w == null || s == null) return;
        for (Session.Wheel wh : s.wheels().values()) {
            Protocol.WheelState st = wh.state();
            World.Usable u = w.usable(st.id());
            WheelMotion motion = motions.get(st.id());
            if (u == null || motion == null) continue;
            table(r, props, s, u, wh, motion);
        }
    }

    private void table(Renderer r, Model props, Session s, World.Usable u, Session.Wheel wh, WheelMotion motion) {
        Protocol.WheelState st = wh.state();
        // the table's own axes: along it (x), and toward its players (z) - its front turned round, as the poker tables'
        double yaw = u.facing() - Math.PI;
        double rx = Math.cos(yaw), rz = -Math.sin(yaw), fx = Math.sin(yaw), fz = Math.cos(yaw);
        double cx = u.x() + rx * WHEEL_X, cz = u.z() + rz * WHEEL_X;
        // the turning part (turned as the picture turns: clockwise seen from above is the yaw's other way)
        M4.placement(cx, ROTOR_Y, cz, yaw - motion.angle(), 1, m, 0);
        r.draw(props, m, null, part("roulette_rotor"), null, 1);
        Spin.Ball b = motion.ball();
        if (b != null) {
            double out = b.out() * Spin.RADIUS;
            double lx = Math.cos(b.angle()) * out, lz = Math.sin(b.angle()) * out;
            M4.placement(cx + rx * lx + fx * lz, Spin.rest(b.out()) + b.hop(), cz + rz * lx + fz * lz, 0, 1, m, 0);
            r.draw(props, m, null, part("roulette_ball"), null, 1);
        }
        // the chips: each stool's bets where they lie (the player's own as they put them down)
        boolean results = st.phase() == Roulette.Phase.RESULTS.ordinal();
        Map<Integer, List<int[]>> bySpot = new HashMap<>();
        List<Protocol.WheelSeat> seats = st.seats();
        Map<Integer, Map<Integer, Long>> bets = new HashMap<>();
        for (Protocol.WheelSeat seat : seats) {
            Map<Integer, Long> mine;
            if (seat.player() == s.myId() && !seat.has(Protocol.WSEAT_LEFT)) {
                mine = s.myBets(st.id());
            } else {
                mine = new HashMap<>();
                for (Protocol.WheelBet bet : seat.bets()) mine.put(bet.spot(), bet.amount());
            }
            bets.put(seat.index(), mine);
            for (int spot : mine.keySet()) bySpot.computeIfAbsent(spot, k -> new ArrayList<>()).add(new int[]{seat.index()});
        }
        for (Map.Entry<Integer, List<int[]>> e : bySpot.entrySet()) {
            Wheel.Spot spot = Wheel.spot(e.getKey());
            if (spot == null) continue;
            // (the dealer sweeps the losing bets away as the ball lands)
            if (results && !spot.wins(st.result())) continue;
            List<int[]> here = e.getValue();
            double lx = LAYOUT_MID + (spot.u() - 0.5) * LAYOUT_W, lz = (spot.v() - 0.5) * LAYOUT_H;
            for (int i = 0; i < here.size(); i++) {
                int stool = here.get(i)[0];
                long amount = bets.get(stool).getOrDefault(spot.id(), 0L);
                if (amount <= 0) continue;
                double ox = 0, oz = 0;
                if (here.size() > 1) {
                    double a = 2 * Math.PI * i / here.size() + 0.4;
                    ox = Math.cos(a) * APART;
                    oz = Math.sin(a) * APART;
                }
                double px = lx + ox, pz = lz + oz;
                double wx = u.x() + rx * px + fx * pz, wz = u.z() + rz * px + fz * pz;
                int n = RouletteArt.chipsFor(amount, st.least());
                // (a winner's chips: the bet, and beside it what it won, as the dealer pays it)
                if (results) n = Math.min(12, n + 2);
                for (int k = 0; k < n; k++) {
                    M4.placement(wx, FELT + k * CHIP_H, wz, yaw + k * 0.9 + stool, CHIP_SCALE, m, 0);
                    r.draw(props, m, null, part("wheel_chip_" + stool), null, 1);
                }
            }
        }
        // the dolly on the winning number
        if (results && Wheel.real(st.result())) {
            Wheel.Spot win = Wheel.spot(st.result());
            double lx = LAYOUT_MID + (win.u() - 0.5) * LAYOUT_W, lz = (win.v() - 0.5) * LAYOUT_H - 0.035;
            M4.placement(u.x() + rx * lx + fx * lz, FELT, u.z() + rz * lx + fz * lz, yaw, 1, m, 0);
            r.draw(props, m, null, part("roulette_dolly"), null, 1);
        }
    }

    private Predicate<Model.Part> part(String name) {
        return parts.computeIfAbsent(name, n -> p -> n.equals(p.name));
    }
}
