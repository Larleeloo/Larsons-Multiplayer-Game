package com.larsons.game.mp;

import com.larsons.game.lobby.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The ray that keeps the camera out of the walls. */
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
}
