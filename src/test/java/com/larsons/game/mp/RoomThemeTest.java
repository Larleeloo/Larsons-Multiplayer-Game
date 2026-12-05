package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.tokens.Unlockables;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The rooms a player can unlock (office, castle, beach), read as the game reads them: each has its
 * model, the light round it and its lamps, and the arcade's own model has the shell they take the
 * place of.
 */
class RoomThemeTest {

    static final Path MODELS = Path.of("assets", "models");
    static final List<Unlockables.Item> ROOMS = new ArrayList<>();
    static RoomLayout room;
    static Gltf roomModel;

    @BeforeAll
    static void read() throws Exception {
        room = RoomLayout.read(MODELS.resolve(Assets.ROOM));
        roomModel = Gltf.load(MODELS.resolve(Assets.ROOM));
        for (Unlockables.Item i : Unlockables.ALL) if (i.kind() == Unlockables.Kind.ROOM) ROOMS.add(i);
    }

    @Test
    void everyRoomAtTheCounterHasItsModel() {
        assertEquals(3, ROOMS.size(), "office, castle and beach");
        for (Unlockables.Item i : ROOMS) {
            assertTrue(RoomTheme.valid(i.style()), i.id() + ": " + i.style());
            Path p = MODELS.resolve(RoomTheme.file(i.style()));
            assertTrue(Files.isRegularFile(p), "no model for " + i.id() + " at " + p);
        }
    }

    @Test
    void eachRoomSetsItsOwnLight() throws Exception {
        for (Unlockables.Item i : ROOMS) {
            RoomTheme t = RoomTheme.of(i.style(), null, Gltf.load(MODELS.resolve(RoomTheme.file(i.style()))));
            assertNotNull(t.sky, i.style() + ": its sky");
            assertNotNull(t.ground, i.style() + ": its ground");
            assertNotNull(t.fog, i.style() + ": its fog");
            assertNotNull(t.clear, i.style() + ": what is behind it");
            assertTrue(t.fogDensity >= 0 && t.fogDensity < 0.05, i.style() + ": fog " + t.fogDensity);
            if (t.sun != null) {
                assertEquals(1, Math.sqrt(t.sun[0] * t.sun[0] + t.sun[1] * t.sun[1] + t.sun[2] * t.sun[2]), 1e-4);
                assertTrue(t.sun[1] > 0, i.style() + ": the sun is up");
                assertNotNull(t.sunColor, i.style() + ": the sun's colour");
            }
            // the light is set on the renderer, and back to the arcade's own without it
            Renderer.Options base = new Renderer.Options(), o = new Renderer.Options();
            t.apply(o, base);
            assertArrayEquals(t.sky, o.sky);
            assertEquals(t.fogDensity, o.fogDensity, 1e-6);
        }
    }

    @Test
    void eachRoomsLampsFitTheRendererWithTheArcadesOwn() throws Exception {
        long kept = room.lamps.stream().filter(l -> !l.shell()).count();
        assertTrue(kept > 0 && kept < room.lamps.size(), "the shell's lamps are marked: " + kept + " of "
                + room.lamps.size() + " kept under a room");
        for (Unlockables.Item i : ROOMS) {
            RoomTheme t = RoomTheme.of(i.style(), null, Gltf.load(MODELS.resolve(RoomTheme.file(i.style()))));
            assertFalse(t.lamps.isEmpty(), i.style() + " has lamps");
            assertTrue(kept + t.lamps.size() <= Renderer.MAX_LIGHTS, i.style() + ": " + (kept + t.lamps.size())
                    + " lamps");
            for (RoomLayout.Lamp l : t.lamps) {
                assertTrue(l.watts() > 0 && l.range() > 0, l.toString());
                assertTrue(l.y() > 0 && l.y() < 4.5, i.style() + ": lamps hang in the room: " + l);
                assertFalse(l.shell(), l.toString());
            }
        }
    }

    @Test
    void theArcadesShellIsMarkedForARoomToTakeItsPlace() {
        boolean shell = false, more = false;
        for (Gltf.Node n : roomModel.nodes) {
            if (n.mesh < 0) continue;
            if (n.name.equals("arcade_shell") || n.name.startsWith("shell_")) shell = true;
            else more = true;
        }
        assertTrue(shell, "the room's floor, walls and ceiling as arcade_shell");
        assertTrue(more, "and the rest of the room besides");
    }

    @Test
    void aRoomsNameIsNeverAPath() {
        assertTrue(RoomTheme.valid("office"));
        for (String bad : new String[]{null, "", "../models/x", "Office", "a/b", "beach.glb", "x".repeat(25)}) {
            assertFalse(RoomTheme.valid(bad), String.valueOf(bad));
        }
        assertEquals("arcade_theme_beach.glb", RoomTheme.file("beach"));
    }
}
