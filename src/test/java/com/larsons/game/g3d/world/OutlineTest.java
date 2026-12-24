package com.larsons.game.g3d.world;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The symbols of guns, cut out of what they are modeled from. */
class OutlineTest {

    /** An upright board: from {@code z0} to {@code z1} ahead and {@code y0} to {@code y1} up, {@code x} metres to the left, its face to the left too. */
    private static RoomFile.Shape board(String name, Map<String, Object> surface, float x, float y0, float y1, float z0, float z1) {
        return new RoomFile.Shape(name, new Surface(name, surface), new float[]{x, y0, z0, x, y0, z1, x, y1, z1, x, y1, z0},
                new float[]{1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0}, new float[8], new float[16], new int[]{0, 1, 2, 0, 2, 3});
    }

    private static int alpha(Outline.Picture p, int x, int y) {
        return p.argb()[y * p.wide() + x] >>> 24;
    }

    private static int white(Outline.Picture p, int x, int y) {
        return p.argb()[y * p.wide() + x] & 255;
    }

    @Test
    void whatLiesAheadIsOnTheLeftAndWhatIsNearestIsInFront() {
        // a long flat one, and at its front end, nearer to whoever looks, an upright one that glows in the gun's colour
        Outline body = Outline.of(List.of(board("body", Map.of("texture", "iron"), 0, 0, 0.1f, 0, 1)), 100);
        Outline tube = Outline.of(List.of(board("tube", Map.of("dyed", true), 0.05f, 0, 0.5f, 0.9f, 1)), 100);
        Outline.Picture p = Outline.laid(List.of(body, tube), Arrays.asList(null, null), 100);
        assertEquals(104, p.wide(), 1, "a metre, and a margin");
        assertEquals(54, p.high(), 1);
        int top = 10, foot = p.high() - 6;
        assertEquals(255, alpha(p, 6, top), "the upright one is at the left");
        assertEquals(0, alpha(p, p.wide() - 7, top), "and nothing above the other end");
        assertEquals(255, alpha(p, p.wide() - 7, foot));
        assertEquals(255, white(p, 6, foot), "what glows is in front there, and as bright as can be");
        assertTrue(white(p, 50, foot) < 220 && white(p, 50, foot) > 90, "iron is duller: " + white(p, 50, foot));
        for (int x = 0; x < p.wide(); x++) assertTrue(alpha(p, x, 0) == 0 && alpha(p, x, p.high() - 1) == 0, "nothing at the edge");
        // moved back by half a metre it stands in the middle
        Outline.Picture moved = Outline.laid(List.of(body, tube), Arrays.asList(null, new double[]{0, 0, -0.5}), 100);
        assertEquals(0, alpha(moved, 6, top));
        assertEquals(255, alpha(moved, 57, top));
        // behind the body, only what rises over it is seen
        Outline.Picture behind = Outline.laid(List.of(body, tube), Arrays.asList(null, new double[]{-0.2, 0, 0}), 100);
        assertEquals(255, white(behind, 6, top));
        assertTrue(white(behind, 6, foot) < 220);
        // through glass one sees what is in it, and of nothing at all there is a picture too
        assertEquals(1, Outline.laid(List.of(Outline.of(List.of(board("pane", Map.of("glass", true), 0, 0, 1, 0, 1)), 100)), Arrays.asList((double[]) null), 100).wide());
        assertEquals(1, Outline.laid(List.of(), List.of(), 100).wide());
    }

    /** Every type is known by its symbol: it is longer than it is high, and what it shoots out of is on the left. */
    @Test
    void aGunPointsToTheLeft() throws IOException {
        for (String gun : List.of("pistol", "smg", "shotgun", "machine_gun", "lmg", "sniper_rifle", "rocket_launcher")) {
            List<RoomFile.Shape> shapes = RoomFile.read(Path.of("assets", "shooter", "things"), gun).shapes;
            Outline frame = Outline.of(shapes.stream().filter(s -> s.name.equals("frame 0")).toList(), 150);
            Outline barrel = Outline.of(shapes.stream().filter(s -> s.name.equals("barrel 0")).toList(), 150);
            Outline.Picture bare = Outline.laid(List.of(frame), Arrays.asList((double[]) null), 150), both = Outline.laid(List.of(frame, barrel), Arrays.asList(null, null), 150);
            assertTrue(both.wide() > bare.wide(), gun + ": its barrel sticks out");
            assertTrue(both.wide() > both.high(), gun + ": " + both.wide() + " by " + both.high());
            // (its other end is where it was)
            int far = 0, ends = 0;
            for (int y = 0; y < both.high(); y++) if (alpha(both, both.wide() - 3, y) > 0) far++;
            for (int y = 0; y < bare.high(); y++) if (alpha(bare, bare.wide() - 3, y) > 0) ends++;
            assertEquals(ends, far, gun + ": the barrel is on the left");
        }
    }
}
