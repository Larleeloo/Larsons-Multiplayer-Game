package com.larsons.game.mp;

import com.larsons.game.lobby.World;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The ray that keeps the camera out of the walls, and the camera seen through the casino's doorway. */
class StageTest {

    private static final World.Box BOX = new World.Box(2, 0, -1, 3, 2, 1);
    private static final World ROOM = new World(List.of(BOX), List.of(), List.of(), -10, -10, 10, 10);

    @Test
    void aRayStopsWhereItMeetsABox() {
        assertEquals(2, Stage.hit(BOX, 0, 1, 0, 1, 0, 0), 1e-9);
        assertEquals(2, Stage.cast(ROOM, 0, 1, 0, 1, 0, 0, 5), 1e-9);
    }

    @Test
    void aRayThatMissesGoesAllTheWay() {
        assertEquals(-1, Stage.hit(BOX, 0, 1, 0, -1, 0, 0), 1e-9);
        assertEquals(5, Stage.cast(ROOM, 0, 1, 0, -1, 0, 0, 5), 1e-9);
        // over the top of it
        assertEquals(5, Stage.cast(ROOM, 0, 2.5, 0, 1, 0, 0, 5), 1e-9);
        // short of it
        assertEquals(1.5, Stage.cast(ROOM, 0, 1, 0, 1, 0, 0, 1.5), 1e-9);
    }

    @Test
    void aRayFromInsideIsStoppedAtOnce() {
        assertEquals(0, Stage.hit(BOX, 2.5, 1, 0, 0, 0, 1), 1e-9);
    }

    @Test
    void aSlantedRayMeetsTheNearFace() {
        double d = 1 / Math.sqrt(2);
        // from (0, 1, -2) toward +x+z: x reaches 2 when z is 0, inside the box's depth
        assertEquals(2 * Math.sqrt(2), Stage.cast(ROOM, 0, 1, -2, d, 0, d, 6), 1e-9);
    }

    /**
     * Two rooms as the arcade and the casino are (as in the lobby's DoorwayTest): a room 20 x 20 with a door
     * frame in it (its opening 1.7 wide at x = 0, z = -4, its front toward +z), and a second room 100 m away
     * whose doorway (in its wall at z = -92, its front toward -z, into it) is the other side of it.
     */
    private static World twoRooms() {
        List<World.Box> b = new ArrayList<>();
        b.add(new World.Box(-10.4, 0, -10.4, 10.4, 4, -10));
        b.add(new World.Box(-10.4, 0, 10, 10.4, 4, 10.4));
        b.add(new World.Box(-10.4, 0, -10, -10, 4, 10));
        b.add(new World.Box(10, 0, -10, 10.4, 4, 10));
        b.add(new World.Box(-1.31, 0, -4.18, -0.85, 3.6, -3.82));
        b.add(new World.Box(0.85, 0, -4.18, 1.31, 3.6, -3.82));
        b.add(new World.Box(-8.4, 0, -108.4, 8.4, 6, -108));
        b.add(new World.Box(-8.4, 0, -108, -8, 6, -91.4));
        b.add(new World.Box(8, 0, -108, 8.4, 6, -91.4));
        b.add(new World.Box(-8.4, 0, -92.18, -0.85, 6, -91.4));
        b.add(new World.Box(0.85, 0, -92.18, 8.4, 6, -91.4));
        b.add(new World.Box(-0.85, 2.7, -92.18, 0.85, 6, -91.4));
        return new World(b, List.of(new World.Spawn(0, 0, 4, Math.PI)), List.of(),
                List.of(new World.Room("arcade", -10.4, -10.4, 10.4, 10.4), new World.Room("casino", -8.4, -108.4, 8.4, -91.4)),
                List.of(new World.Portal(0, 1, 0, 0, -4, 0, 1.7, 2.7, 0, 0, -88),
                        new World.Portal(1, 0, 0, 0, -92, Math.PI, 1.7, 2.7, 0, 0, 88)));
    }

    private static final World TWO = twoRooms();

    @Test
    void aRayThroughTheDoorwayGoesOnInTheOtherRoom() {
        // 4 m to the doorway, then on from the casino's doorway to its back wall, 16 m
        assertEquals(20, Stage.castThrough(TWO, 0, 1.5, 0, 0, 0, -1, 30), 1e-9);
        // short of the far wall: as far as asked
        assertEquals(12, Stage.castThrough(TWO, 0, 1.5, 0, 0, 0, -1, 12), 1e-9);
        // (without the doorway, the frame's opening is empty: on to the arcade's own back wall)
        assertEquals(10, Stage.cast(TWO, 0, 1.5, 0, 0, 0, -1, 30), 1e-9);
    }

    @Test
    void aRayBesideOrBehindTheDoorwayStaysInTheRoom() {
        // beside the frame: the arcade's back wall
        assertEquals(10, Stage.castThrough(TWO, 3, 1.5, 0, 0, 0, -1, 30), 1e-9);
        // over the opening, through the frame's head: the arcade's back wall too (the head is no box here)
        assertEquals(10, Stage.castThrough(TWO, 0, 3.2, 0, 0, 0, -1, 30), 1e-9);
        // from behind the frame, through its opening the wrong way: only a frame, the arcade's front wall
        assertEquals(16, Stage.castThrough(TWO, 0, 1.5, -6, 0, 0, 1, 30), 1e-9);
    }

    @Test
    void aCameraBehindAPlayerJustThroughTheDoorwayIsInTheRoomTheyCameFrom() {
        // the player half a metre into the casino, the camera 2 m behind them: through the casino's doorway,
        // so 1.5 m in front of the arcade's
        assertArrayEquals(new double[]{0, 1.55, -2.5}, Stage.carry(TWO, 0, 1.55, -92.5, 0, 1.55, -90.5), 1e-9);
        // the way back the other way: a camera ahead of a player in the arcade, through its doorway, is in the casino
        assertArrayEquals(new double[]{0.2, 1.55, -93}, Stage.carry(TWO, 0.2, 1.55, -3, 0.2, 1.55, -5), 1e-9);
        // not through the opening (through the casino's wall beside it), or within a room: where it is
        assertArrayEquals(new double[]{2, 1.55, -90.5}, Stage.carry(TWO, 2, 1.55, -92.5, 2, 1.55, -90.5), 1e-9);
        assertArrayEquals(new double[]{1, 1.55, 3}, Stage.carry(TWO, 0, 1.55, 1, 1, 1.55, 3), 1e-9);
        // from behind the arcade's door frame, through it: only a frame
        assertArrayEquals(new double[]{0, 1.55, -2}, Stage.carry(TWO, 0, 1.55, -6, 0, 1.55, -2), 1e-9);
    }
}
