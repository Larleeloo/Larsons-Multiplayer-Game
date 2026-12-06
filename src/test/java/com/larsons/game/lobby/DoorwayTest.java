package com.larsons.game.lobby;

import com.larsons.game.net.Wire;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Two rooms and a doorway between them, as the arcade and the casino are: walking through the
 * doorway from in front comes out of the other room's doorway, going on the same way; from the side
 * or from behind it is only a door frame.
 */
class DoorwayTest {

    /**
     * A room 20 x 20 with a free-standing door frame in it (its opening 1.7 wide at x = 0, z = -4, its
     * front toward +z), and a second room 100 m away whose doorway (in its wall at z = 8, its front
     * toward -z, into the room) is the other side of it.
     */
    static World twoRooms() {
        List<World.Box> b = new ArrayList<>();
        // the first room's walls
        b.add(new World.Box(-10.4, 0, -10.4, 10.4, 4, -10));
        b.add(new World.Box(-10.4, 0, 10, 10.4, 4, 10.4));
        b.add(new World.Box(-10.4, 0, -10, -10, 4, 10));
        b.add(new World.Box(10, 0, -10, 10.4, 4, 10));
        // the door frame's posts
        b.add(new World.Box(-1.31, 0, -4.18, -0.85, 3.6, -3.82));
        b.add(new World.Box(0.85, 0, -4.18, 1.31, 3.6, -3.82));
        // the second room (x -8..8, z -108..-92), its front wall with the doorway's opening in it
        b.add(new World.Box(-8.4, 0, -108.4, 8.4, 6, -108));
        b.add(new World.Box(-8.4, 0, -108, -8, 6, -91.4));
        b.add(new World.Box(8, 0, -108, 8.4, 6, -91.4));
        b.add(new World.Box(-8.4, 0, -92.18, -0.85, 6, -91.4));
        b.add(new World.Box(0.85, 0, -92.18, 8.4, 6, -91.4));
        b.add(new World.Box(-0.85, 2.7, -92.18, 0.85, 6, -91.4));
        List<World.Room> rooms = List.of(new World.Room("arcade", -10.4, -10.4, 10.4, 10.4),
                new World.Room("casino", -8.4, -108.4, 8.4, -91.4));
        // the casino's doorway at (0, 0, -92), the arcade's at (0, 0, -4)
        List<World.Portal> doors = List.of(
                new World.Portal(0, 1, 0, 0, -4, 0, 1.7, 2.7, 0, 0, -88),
                new World.Portal(1, 0, 0, 0, -92, Math.PI, 1.7, 2.7, 0, 0, 88));
        List<World.Spawn> spawns = List.of(new World.Spawn(0, 0, 4, Math.PI));
        return new World(b, spawns, List.of(), rooms, doors);
    }

    private final World world = twoRooms().quantized();

    private static PlayerState at(double x, double z, double yaw) {
        PlayerState s = new PlayerState();
        Move.place(s, new World.Spawn(x, 0, z, yaw));
        return s;
    }

    private static PlayerInput forward(double yaw) {
        PlayerInput in = new PlayerInput();
        in.moveZ = 1;
        in.yaw = (float) yaw;
        return in.quantize();
    }

    private void play(World w, PlayerState s, PlayerInput in, double seconds) {
        int ticks = (int) Math.round(seconds * Move.TICK_RATE);
        for (int i = 0; i < ticks; i++) {
            Move.step(w, s, in);
            s.quantize();
        }
    }

    @Test
    void walkingThroughFromInFrontComesOutOfTheOtherRoomsDoorway() {
        // in front of the door frame, walking toward -z (yaw pi) through its opening
        PlayerState s = at(0.2, -2, Math.PI);
        play(world, s, forward(Math.PI), 1.0);
        assertEquals(1, world.roomAt(s.x, s.z), "in the casino: " + s.x + ", " + s.z);
        // as far into the casino as it went past the doorway: from -2, 4.2 m in a second (less a moment
        // getting up to speed)
        double past = -92 - s.z;
        assertTrue(past > 1.5 && past < 2.3, "went " + past + " m into the casino");
        assertEquals(0.2, s.x, 0.02, "the same way on, not turned");
        assertTrue(s.vz < -4, "still going the same way: " + s.vz);
        assertTrue(s.onGround);
    }

    @Test
    void andBackOutAgain() {
        PlayerState s = at(0, -96, 0);
        play(world, s, forward(0), 1.5);
        assertEquals(0, world.roomAt(s.x, s.z), "back in the arcade: " + s.z);
        assertTrue(s.z > -4 && s.z < 0, "in front of the door frame: " + s.z);
    }

    @Test
    void fromBehindItIsOnlyADoorFrame() {
        // behind the frame, walking toward +z through its opening: on through it, in the same room
        PlayerState s = at(0, -7, 0);
        play(world, s, forward(0), 1.0);
        assertEquals(0, world.roomAt(s.x, s.z));
        assertTrue(s.z > -4, "through the frame: " + s.z);
        // and walking back through it from in front does go to the casino
        play(world, s, forward(Math.PI), 1.2);
        assertEquals(1, world.roomAt(s.x, s.z));
    }

    @Test
    void besideTheFrameIsTheSameRoom() {
        // past the frame's side, crossing its plane outside the opening
        PlayerState s = at(2.2, -2, Math.PI);
        play(world, s, forward(Math.PI), 1.2);
        assertEquals(0, world.roomAt(s.x, s.z));
        assertTrue(s.z < -4.5, "walked on past it: " + s.z);
    }

    @Test
    void thePostsAreSolid() {
        // straight at a post: stopped in front of it
        PlayerState s = at(1.1, -2, Math.PI);
        play(world, s, forward(Math.PI), 1.0);
        assertEquals(0, world.roomAt(s.x, s.z));
        assertTrue(s.z > -3.82, "stopped at the post: " + s.z);
    }

    @Test
    void aPlayerIsKeptInTheRoomTheyAreIn() {
        PlayerState s = at(0, -100, 0);
        // pushed far out by a long tick: still in the casino's walls
        Move.slide(world, s, 30, 0, Move.HEIGHT, Move.STEP);
        World.Room r = world.rooms().get(1);
        assertTrue(s.x <= r.maxX() - Move.RADIUS + 1e-9, "x " + s.x);
        assertEquals(1, world.roomAt(s.x, s.z));
    }

    @Test
    void theHostAndAPlayerAgreeThroughTheDoorway() {
        // the same inputs, played twice, give the same bits (the casino on the wire, rounded alike)
        Wire.Writer w = new Wire.Writer(1024);
        world.write(w);
        World read = World.read(new Wire.Reader(w.toBytes()));
        assertEquals(2, read.rooms().size());
        assertEquals(2, read.portals().size());
        assertEquals("casino", read.rooms().get(1).name());
        PlayerState a = at(0.3, -1, Math.PI), b = at(0.3, -1, Math.PI);
        play(world, a, forward(Math.PI), 1.5);
        play(read, b, forward(Math.PI), 1.5);
        assertEquals(a.x, b.x);
        assertEquals(a.z, b.z);
        assertEquals(a.vz, b.vz);
    }

    @Test
    void theDoorwaysAreEachOthersOtherSide() {
        World.Portal out = world.portal(0, 1), in = world.portal(1, 0);
        assertNotNull(out);
        assertNotNull(in);
        assertEquals(-out.tx(), in.tx(), 1e-4);
        assertEquals(-out.tz(), in.tz(), 1e-4);
        assertEquals(in.x(), out.x() + out.tx(), 1e-4);
        assertEquals(in.z(), out.z() + out.tz(), 1e-4);
        // their fronts face opposite ways: through one is coming out of the front of the other
        assertEquals(-1, out.nx() * in.nx() + out.nz() * in.nz(), 1e-4);
        assertSame(out, world.portalIn(0));
    }

    @Test
    void aStepThroughTheDoorwayIsDrawnComingOutOfIt() {
        PlayerState start = at(0.1, -2.5, Math.PI);
        start.quantize();
        Predictor p = new Predictor(start, 0);
        PlayerState drawn = new PlayerState();
        boolean through = false;
        for (int t = 0; t < 60; t++) {
            p.step(world, forward(Math.PI));
            boolean there = world.roomAt(p.now().x, p.now().z) == 1;
            if (there && !through) {
                through = true;
                // halfway between the last tick and this one: just out of the casino's doorway, nowhere between
                p.drawn(0.5, drawn);
                assertEquals(1, world.roomAt(drawn.x, drawn.z), "drawn in the casino: " + drawn.z);
                assertTrue(Math.abs(drawn.z - -92) < 0.2, "by its doorway: " + drawn.z);
            }
        }
        assertTrue(through);
    }

    @Test
    void oneRoomWorldsHaveNoDoorways() {
        World one = World.fallback();
        assertEquals(1, one.rooms().size());
        assertTrue(one.portals().isEmpty());
        assertNull(one.crossing(0, 0, 0, -1, 0));
        assertEquals(0, one.roomAt(1e6, 0), "anywhere is its one room");
    }
}
