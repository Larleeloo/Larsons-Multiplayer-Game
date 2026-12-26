package com.larsons.game.g3d.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The graveyard's grass: where it grows, and that it is the same grass every time. */
class GrassTest {

    @TempDir
    private Path folder;

    /** A field of 24 metres each way, a path four wide along its middle, and a low table of stone over one corner of it. */
    private Room field(String grass) throws IOException {
        new SmallRoom().flat("turf", -12, 0, -12, 0, 0, 24, 24, 0, 0, 24).box("stone", 4, 0.8, 4, 12, 1, 12, false, 2)
                .write(folder, "field", "\"surfaces\": {\"turf\": {" + grass + "}, \"stone\": {}}");
        RoomFile f = RoomFile.read(folder, "field");
        RoomFile.Shape turf = f.shapes.getFirst();
        for (int i = 0; i < turf.corners(); i++) if (Math.abs(turf.places[i * 3]) < 2.5) turf.marks[i * 4 + 2] = 1;
        return Room.made(f, 4);
    }

    /** All that has been sown, one patch after the other. */
    private static ByteBuffer tufts(Grass g) {
        ByteBuffer all = ByteBuffer.allocate(g.count() * Grass.TUFT).order(ByteOrder.nativeOrder());
        for (Grass.Patch p : g.patches) if (p.tufts != null) all.put(p.tufts);
        return all.flip();
    }

    @Test
    void itGrowsWhereNobodyWalksAndNothingStands() throws IOException {
        try (Grass g = Grass.of(field("\"grass\": 30, \"tall\": 0.3"))) {
            assertNotNull(g);
            // (a third of the field is path and stone, and it comes in patches)
            assertTrue(g.count() > 2000 && g.count() < 30 * 24 * 24 * 0.7, g.count() + " tufts");
            ByteBuffer tufts = tufts(g);
            assertEquals(g.count() * Grass.TUFT, tufts.remaining());
            for (int i = 0; i < g.count(); i++) {
                float x = tufts.getFloat(i * Grass.TUFT), y = tufts.getFloat(i * Grass.TUFT + 4), z = tufts.getFloat(i * Grass.TUFT + 8);
                assertTrue(Math.abs(x) <= 12.01 && Math.abs(z) <= 12.01 && Math.abs(y) < 0.01, "in the field, on the ground");
                assertTrue(Math.abs(x) > 2, "none on the path: " + x + ", " + z);
                assertFalse(x > 4 && z > 4, "none under the stone: " + x + ", " + z);
            }
        }
    }

    @Test
    void itIsTheSameEveryTime() throws IOException {
        try (Grass a = Grass.of(field("\"grass\": 12, \"tall\": 0.3")); Grass b = Grass.of(field("\"grass\": 12, \"tall\": 0.3"))) {
            assertEquals(tufts(a), tufts(b));
        }
    }

    @Test
    void aRoomWithoutHasNone() throws IOException {
        assertNull(Grass.of(field("")));
    }
}
