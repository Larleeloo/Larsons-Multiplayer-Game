package com.larsons.game.mp;

import com.larsons.game.casino.Roulette;
import com.larsons.game.casino.Spin;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;

/**
 * How one roulette table's wheel turns and where its ball is, as this game
 * shows it - the same on the screen ({@link RoulettePanel}) and on the table
 * ({@link WheelProps}). The turning part turns slowly all along; when the host
 * spins, the game works the spin out from what the host says of it (its
 * pocket and seed, {@link Spin}) from where the turning part was, so it goes
 * on turning smoothly and the ball lands in the host's pocket. Between spins
 * the ball rides in the last number's pocket.
 */
final class WheelMotion {

    /** The turning part's angle now (radians, clockwise seen from above, as {@link Spin}'s). */
    private double angle;
    /** The spin last seen (its number), seconds into it (-1: none seen yet), and what it is worked out from. */
    private int spin = Integer.MIN_VALUE;
    private double t = -1, rotor0;
    private int pocket = -1, seed;
    private Spin.Ball ball;

    /** Moved on {@code dt} seconds, as table {@code w} now stands. */
    void update(Session.Wheel w, double dt) {
        Protocol.WheelState st = w.state();
        int phase = st.phase();
        boolean spun = phase == Roulette.Phase.SPINNING.ordinal() || phase == Roulette.Phase.RESULTS.ordinal();
        // how far into the spin the host's clock says it is (-1: not spinning)
        double clock = phase == Roulette.Phase.SPINNING.ordinal() ? Roulette.SPIN_TIME - w.left()
                : phase == Roulette.Phase.RESULTS.ordinal() ? Roulette.SPIN_TIME + Roulette.RESULTS - w.left() : -1;
        if (spun && Spin.real(st.result()) && st.spin() != spin) {
            // a spin not seen before: from how far into it the host is, the turning part going on from here
            spin = st.spin();
            t = Math.max(0, clock);
            rotor0 = angle - Spin.rotor(t);
            pocket = st.result();
            seed = st.seed();
        } else if (t >= 0) {
            // on with the frame, kept to the host's clock (a slow frame never leaves the ball behind; a long
            // hold-up catches up at once) - and never back
            double was = t, next = t + dt;
            if (clock >= 0) {
                double gap = clock - next;
                next += gap > 1 ? gap : gap * Math.min(1, dt * 4);
            }
            t = Math.max(was, next);
        }
        if (t >= 0) {
            angle = rotor0 + Spin.rotor(t);
            ball = Spin.ball(t, pocket, rotor0, seed);
        } else {
            angle -= Spin.ROTOR_IDLE * dt;
            // (joined between spins: the ball in the last number's pocket, if there has been one)
            ball = Spin.real(st.result()) ? new Spin.Ball(angle + Spin.pocketAngle(st.result()), Spin.POCKET, 0, true)
                    : null;
        }
        if (Math.abs(angle) > 1e6) {
            // (after a very long time turning: the same angle, nearer 0)
            double turn = Math.IEEEremainder(angle, 2 * Math.PI) - angle;
            angle += turn;
            rotor0 += turn;
        }
    }

    /** The turning part's angle. */
    double angle() {
        return angle;
    }

    /** Where the ball is (null: not on the wheel). */
    Spin.Ball ball() {
        return ball;
    }

    /** Seconds into the spin being shown (-1: none). */
    double into() {
        return t;
    }

    /** The spin being shown (its number), and whether its ball has come to rest in its pocket. */
    int spin() {
        return spin;
    }

    boolean landed() {
        return t >= Spin.LANDS;
    }
}
