package com.larsons.game.casino;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** A spin's look: the ball lands in the pocket the host drew, on every screen alike, without jumping on the way. */
class SpinTest {

    private static double gap(double a, double b) {
        return Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI));
    }

    @Test
    void theBallSettlesInThePocketTheHostDrew() {
        for (int pocket = 0; pocket < Wheel.POCKETS; pocket++) {
            for (int seed : new int[]{0, 1, -7, 123456789, Integer.MIN_VALUE}) {
                double rotor0 = pocket * 0.37 - seed % 5;
                for (double t : new double[]{Spin.LANDS, Spin.LANDS + 0.4, Roulette.SPIN_TIME, Roulette.SPIN_TIME + 5}) {
                    Spin.Ball b = Spin.ball(t, pocket, rotor0, seed);
                    assertTrue(b.settled());
                    assertEquals(Spin.POCKET, b.out(), 1e-12);
                    // where the pocket is on the turning part, as it has turned by then
                    double wheel = rotor0 + Spin.rotor(t);
                    assertEquals(0, gap(b.angle(), wheel + Spin.pocketAngle(pocket)), 1e-9, "pocket " + pocket);
                    // and so: the pocket at that place round the wheel
                    double place = Math.floorMod(Math.round((b.angle() - wheel) / (2 * Math.PI / Wheel.POCKETS)),
                            Wheel.POCKETS);
                    assertEquals(pocket, Wheel.pocketAt((int) place));
                }
            }
        }
    }

    @Test
    void theBallNeverJumps() {
        for (int seed = 0; seed < 40; seed++) {
            int pocket = (seed * 7) % Wheel.POCKETS;
            double rotor0 = seed * 0.9;
            Spin.Ball was = Spin.ball(0, pocket, rotor0, seed);
            assertFalse(was.settled());
            assertEquals(Spin.TRACK, was.out(), 1e-12, "let go on the track");
            double dt = 1 / 240.0;
            for (double t = dt; t <= Spin.LANDS + 1; t += dt) {
                Spin.Ball b = Spin.ball(t, pocket, rotor0, seed);
                // (the fastest it goes: the ball as it is let go, round the track)
                assertTrue(gap(b.angle(), was.angle()) < Spin.BALL_SPEED * 1.1 * dt + 1e-6,
                        "seed " + seed + " at " + t + ": " + was.angle() + " -> " + b.angle());
                assertTrue(Math.abs(b.out() - was.out()) < 0.02, "seed " + seed + " at " + t);
                assertTrue(b.out() >= Spin.POCKET - 1e-9 && b.out() <= Spin.TRACK + 1e-9);
                assertTrue(b.hop() >= 0 && b.hop() < 0.05);
                was = b;
            }
        }
    }

    @Test
    void theWheelTurnsOneWayTheBallTheOther() {
        for (double t = 0.25; t < 10; t += 0.25) {
            assertTrue(Spin.rotorSpeed(t) < 0, "the turning part goes anticlockwise");
            assertEquals(Spin.rotorSpeed(t), (Spin.rotor(t + 1e-5) - Spin.rotor(t - 1e-5)) / 2e-5, 1e-4);
        }
        assertEquals(0, Spin.rotor(0), 1e-12);
        assertEquals(-Spin.ROTOR_IDLE, Spin.rotorSpeed(-1), 1e-12, "turning slowly before a spin");
        // the ball, clockwise, fast round the track before it drops
        double a = Spin.ball(1, 5, 0, 3).angle(), b = Spin.ball(1.1, 5, 0, 3).angle();
        assertTrue(b - a > 0.5, a + " -> " + b);
    }

    @Test
    void theBallRestsOnTheBowlAndTheWheel() {
        assertEquals(0.866 + Spin.BALL, Spin.rest(Spin.TRACK), 1e-9, "on the track");
        assertEquals(0.833 + Spin.BALL, Spin.rest(Spin.POCKET), 1e-9, "in a pocket");
        double last = Spin.rest(Spin.TRACK);
        for (double out = Spin.TRACK; out >= Spin.POCKET; out -= 0.005) {
            double h = Spin.rest(out);
            assertTrue(h <= last + 1e-9, "downhill all the way in: " + out);
            last = h;
        }
    }
}
