package com.larsons.game.lobby;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PredictorTest {

    private final World world = World.fallback().quantized();

    private static PlayerInput want(float moveZ, float yaw, int buttons) {
        PlayerInput in = new PlayerInput();
        in.moveZ = moveZ;
        in.yaw = yaw;
        in.buttons = buttons;
        return in;
    }

    @Test
    void whenTheHostAgreesNothingIsPutRight() {
        PlayerState start = new PlayerState();
        Move.place(start, world.spawn(0));
        start.quantize();
        Predictor p = new Predictor(start, 0);
        PlayerState host = new PlayerState(start);
        List<PlayerInput> sent = new ArrayList<>();
        for (int t = 0; t < 300; t++) {
            sent.add(p.step(world, want(t % 100 < 60 ? 1 : -1, t * 0.01f, t % 50 == 0 ? PlayerInput.JUMP : 0)));
            // the host is 6 inputs behind
            if (sent.size() > 6) {
                PlayerInput in = sent.get(sent.size() - 7);
                Move.step(world, host, in);
                host.quantize();
                assertEquals(0, p.reconcile(world, in.seq, host), 0, "tick " + t);
            }
        }
        assertEquals(0, p.corrections());
    }

    @Test
    void aLostInputIsPutRightAndTheRestPlayedAgain() {
        PlayerState start = new PlayerState();
        Move.place(start, new World.Spawn(0, 0, -5, 0));
        Predictor p = new Predictor(start, 0);
        PlayerState host = new PlayerState(start);
        List<PlayerInput> sent = new ArrayList<>();
        for (int t = 0; t < 40; t++) sent.add(p.step(world, want(1, 0, 0)));
        // the host never got input 3
        for (int i = 0; i < 20; i++) {
            if (i == 3) continue;
            Move.step(world, host, sent.get(i));
            host.quantize();
        }
        double moved = p.reconcile(world, 19, host);
        assertTrue(moved > 0.001, "put right by " + moved);
        // now this copy is the host's after input 19 with 20..39 played on top
        PlayerState expect = new PlayerState(host);
        for (int i = 20; i < 40; i++) {
            Move.step(world, expect, sent.get(i));
            expect.quantize();
        }
        assertEquals(expect.z, p.now().z);
        assertEquals(1, p.corrections());
        // and the jump in where it is drawn fades away
        PlayerState drawn = p.drawn(1, new PlayerState());
        assertNotEquals(p.now().z, drawn.z);
        for (int i = 0; i < 60; i++) p.fade(1 / 60.0);
        assertEquals(p.now().z, p.drawn(1, new PlayerState()).z, 1e-4);
    }

    @Test
    void theOthersMoveSmoothlyBetweenSnapshots() {
        Interpolator in = new Interpolator();
        long t0 = 1_000_000_000L;
        double tickNanos = 1e9 / 60;
        double last = Double.NaN, lastStep = Double.NaN;
        int frame = 0;
        double speed = 4.2;
        double delayOnArrival = 0;
        for (int tick = 0; tick <= 240; tick += 2) {      // 30 snapshots a second
            Map<Integer, PlayerState> m = new HashMap<>();
            PlayerState s = new PlayerState();
            s.x = speed * tick / 60.0;
            s.vx = speed;
            m.put(5, s);
            in.add(tick, m, t0 + (long) (tick * tickNanos));
            delayOnArrival = in.delayMs();
            // four frames of 120 fps between two snapshots
            for (int f = 0; f < 4; f++) {
                in.advance(1 / 120.0);
                PlayerState d = in.sample().get(5);
                if (d == null) continue;
                if (!Double.isNaN(last) && tick > 60) {
                    double step = d.x - last;
                    assertTrue(step > 0, "never backwards");
                    if (!Double.isNaN(lastStep)) assertEquals(lastStep, step, 0.004, "even steps");
                    lastStep = step;
                }
                last = d.x;
                frame++;
            }
        }
        assertTrue(frame > 400);
        // drawn a snapshot interval and a little behind the newest when it arrives (about 45 ms at 30 a
        // second), and still a little behind it just before the next comes
        assertEquals(1000.0 * in.target() / 60, delayOnArrival, 3);
        assertTrue(delayOnArrival > 35 && delayOnArrival < 60, "delay " + delayOnArrival);
        assertTrue(in.delayMs() > 5, "delay before the next " + in.delayMs());
    }
}
