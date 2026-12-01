package com.larsons.game.lobby;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class MoveTest {

    private final World world = World.fallback().quantized();

    private static PlayerState at(double x, double z, double yaw) {
        PlayerState s = new PlayerState();
        Move.place(s, new World.Spawn(x, 0, z, yaw));
        return s;
    }

    private static PlayerInput input(float moveX, float moveZ, float yaw, int buttons) {
        PlayerInput in = new PlayerInput();
        in.moveX = moveX;
        in.moveZ = moveZ;
        in.yaw = yaw;
        in.buttons = buttons;
        return in.quantize();
    }

    private void play(PlayerState s, PlayerInput in, double seconds) {
        int ticks = (int) Math.round(seconds * Move.TICK_RATE);
        for (int i = 0; i < ticks; i++) {
            Move.step(world, s, in);
            s.quantize();
        }
    }

    @Test
    void runningForwardGoesTheModelsRunSpeed() {
        PlayerState s = at(0, -2, 0);
        play(s, input(0, 1, 0, 0), 1.0);
        assertEquals(Move.RUN_SPEED, s.speed(), 1e-3);
        assertEquals(0, s.x, 1e-3);
        // a tenth of a second or so getting up to speed, then 4.2 m/s
        assertTrue(s.z - -2 > 3.8 && s.z - -2 < Move.RUN_SPEED, "ran " + (s.z + 2));
        assertTrue(s.onGround);
    }

    @Test
    void sprintWalkCrouchAndBackwardsEachHaveTheirSpeed() {
        double[] speeds = new double[5];
        int[] buttons = {0, PlayerInput.SPRINT, PlayerInput.WALK, PlayerInput.CROUCH, 0};
        for (int i = 0; i < 5; i++) {
            PlayerState s = at(-10, i == 4 ? 5 : -5, 0);
            play(s, input(0, i == 4 ? -1 : 1, 0, buttons[i]), 0.5);
            speeds[i] = s.speed();
        }
        assertEquals(Move.RUN_SPEED, speeds[0], 1e-3);
        assertEquals(Move.SPRINT_SPEED, speeds[1], 1e-3);
        assertEquals(Move.WALK_SPEED, speeds[2], 1e-3);
        assertEquals(Move.CROUCH_SPEED, speeds[3], 1e-3);
        assertEquals(Move.RUN_SPEED * Move.BACK_FACTOR, speeds[4], 1e-3);
    }

    @Test
    void wallsAndCabinetsStopThePlayer() {
        PlayerState s = at(0, 8, 0);
        play(s, input(0, 1, 0, 0), 2);
        assertEquals(10 - Move.RADIUS, s.z, 1e-3);
        // the first cabinet is at x -7.5, its front at z -8.15
        PlayerState c = at(-7.5, -5, (float) Math.PI);
        play(c, input(0, 1, (float) Math.PI, 0), 2);
        assertEquals(-8.15 + Move.RADIUS, c.z, 1e-3);
        assertEquals(-7.5, c.x, 1e-3);
    }

    @Test
    void slidingAlongAWallKeepsTheSpeedAlongIt() {
        PlayerState s = at(0, 9.5, 0);
        // pushing forward-and-right into the wall at +Z: slides along -X
        play(s, input(1, 1, 0, 0), 1);
        assertEquals(10 - Move.RADIUS, s.z, 1e-3);
        assertTrue(s.x < -2, "slid to " + s.x);
    }

    @Test
    void theStageIsSteppedUpOntoAndDownFrom() {
        PlayerState s = at(10, 2, 0);
        play(s, input(0, 1, 0, 0), 1.2);
        assertEquals(0.3, s.y, 1e-6);
        assertTrue(s.onGround);
        play(s, input(0, 1, 0, 0), 1.5);       // off the far edge at z 9
        assertEquals(0, s.y, 1e-6);
        assertTrue(s.onGround);
    }

    @Test
    void aJumpIsTheAnimationsOwnFlight() {
        PlayerState s = at(0, 0, 0);
        PlayerInput jump = input(0, 0, 0, PlayerInput.JUMP), none = input(0, 0, 0, 0);
        Move.step(world, s, jump);
        s.quantize();
        double top = 0;
        int air = 1;
        while (!s.onGround && air < 200) {
            Move.step(world, s, jump);          // held all the way
            s.quantize();
            top = Math.max(top, s.y);
            air++;
        }
        assertEquals(Move.JUMP_SPEED * Move.JUMP_SPEED / (2 * Move.GRAVITY), top, 0.06);
        assertEquals(2 * Move.JUMP_SPEED / Move.GRAVITY, air * Move.TICK, 0.04);
        // still held on landing: no second jump until it is let go and pressed again
        Move.step(world, s, jump);
        assertTrue(s.onGround);
        Move.step(world, s, none);
        Move.step(world, s, jump);
        assertFalse(s.onGround);
    }

    @Test
    void crouchingStaysDownUntilReleased() {
        PlayerState s = at(0, 0, 0);
        play(s, input(0, 0, 0, PlayerInput.CROUCH), 0.1);
        assertTrue(s.crouching);
        play(s, input(0, 0, 0, 0), 0.1);
        assertFalse(s.crouching);
    }

    @Test
    void anEmotePlaysWhileStandingAndStopsOnMoving() {
        PlayerState s = at(0, 0, 0);
        PlayerInput wave = input(0, 0, 0, 0);
        wave.emote = Emote.WAVE.id;
        Move.step(world, s, wave);
        s.quantize();
        assertEquals(Emote.WAVE.id, s.emote);
        play(s, input(0, 0, 0, 0), 1.0);
        assertEquals(Emote.WAVE.id, s.emote);
        play(s, input(0, 1, 0, 0), 0.1);
        assertEquals(0, s.emote);
    }

    @Test
    void theSameInputsGiveTheSameBits() {
        Random r = new Random(7);
        PlayerInput[] ins = new PlayerInput[2000];
        for (int i = 0; i < ins.length; i++) {
            ins[i] = input(r.nextFloat() * 2 - 1, r.nextFloat() * 2 - 1, r.nextFloat() * 7,
                    r.nextInt(16));
        }
        PlayerState a = at(0, 0, 0), b = at(0, 0, 0);
        for (PlayerInput in : ins) {
            Move.step(world, a, in);
            a.quantize();
        }
        for (PlayerInput in : ins) {
            Move.step(world, b, in);
            b.quantize();
        }
        assertEquals(a.x, b.x);
        assertEquals(a.y, b.y);
        assertEquals(a.z, b.z);
        assertEquals(a.vx, b.vx);
        // and nowhere outside the room
        assertTrue(a.x >= world.minX && a.x <= world.maxX && a.z >= world.minZ && a.z <= world.maxZ);
    }

    @Test
    void theUsableThingInFrontIsFound() {
        // in front of the second cabinet, facing it
        var u = world.usableAt(-4.5, -7.2, (float) Math.PI);
        assertNotNull(u);
        assertEquals("cabinet_2", u.id());
        assertNull(world.usableAt(-4.5, -7.2, 0));          // back turned
        assertNull(world.usableAt(0, 5, (float) Math.PI));     // nowhere near
    }
}
