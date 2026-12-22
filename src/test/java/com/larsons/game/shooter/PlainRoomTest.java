package com.larsons.game.shooter;

import com.larsons.game.g3d.world.Bvh;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The plain gray room: the same everywhere, whole, and as large as the game's largest. */
class PlainRoomTest {

    @Test
    void itIsTheSameEverywhere() {
        PlainRoom a = new PlainRoom(PlainRoom.LARGEST, 1), b = new PlainRoom(PlainRoom.LARGEST, 1);
        assertEquals(a.ground.sum(), b.ground.sum());
        assertNotEquals(a.ground.sum(), new PlainRoom(PlainRoom.LARGEST, 2).ground.sum());
        // (a host and its players run on different systems: this must come out alike on all of them. It changes when the room does.)
        assertEquals(SUM, a.ground.sum(), () -> "the room has changed: its number is now " + a.ground.sum());
        assertTrue(a.ground.triangles.length / 3 < 200_000);
    }

    private static final int SUM = -346409648;

    @Test
    void thereIsGroundWhereverOneStandsAndASkyAboveTheHills() {
        PlainRoom r = new PlainRoom(300, 3);
        Bvh.Hit h = new Bvh.Hit();
        for (int x = -148; x <= 148; x += 4) {
            for (int z = -148; z <= 148; z += 4) {
                assertTrue(r.ground.rays.hit(x, 60, z, 0, -1, 0, 100, h), "a hole at " + x + ", " + z);
                assertFalse(h.back, "inside out at " + x + ", " + z);
            }
        }
        assertEquals(16, r.starts.size());
        assertTrue(r.lairs.size() > 5);
        for (double[] s : r.starts) new Course(r.ground, s[0], s[2], s[3]).run(30, 0, 1, s[3], 0);
        for (double[] s : r.lairs) assertEquals(s[1], new Course(r.ground, s[0], s[2], 0).body.y, 1.5);
    }

    @Test
    void everythingHasAKind() {
        PlainRoom r = new PlainRoom(PlainRoom.LARGEST, 1);
        int[] n = new int[Ground.Kind.values().length];
        for (int t = 0; t < r.ground.triangles.length / 3; t++) n[r.ground.kind(t).ordinal()]++;
        assertTrue(n[Ground.Kind.MUD.ordinal()] > 100 && n[Ground.Kind.EARTH.ordinal()] > 50_000 && n[Ground.Kind.STONE.ordinal()] > 3000 && n[Ground.Kind.WOOD.ordinal()] > 50);
    }

    @Test
    void aRoomIsNoSmallerThanItsCourseAndNoLargerThanTheLargest() {
        assertThrows(IllegalArgumentException.class, () -> new PlainRoom(60, 1));
        assertThrows(IllegalArgumentException.class, () -> new PlainRoom(501, 1));
    }
}
