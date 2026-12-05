package com.larsons.game.mp;

import com.larsons.game.g3d.Renderer;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The arcade room's model, read as the host reads it: walls, spawns, cabinets, things to use, lamps. */
class RoomLayoutTest {

    static final Path ROOM = Path.of("assets", "models", Assets.ROOM);
    static RoomLayout room;

    @BeforeAll
    static void read() throws Exception {
        room = RoomLayout.read(ROOM);
    }

    @Test
    void theRoomIsTheArcadeNotTheFallback() {
        World w = room.world;
        assertTrue(w.boxes().size() > World.fallback().boxes().size(), "the room's own walls and furniture");
        // a large room: 30 x 20 metres
        assertTrue(w.maxX - w.minX >= 25 && w.maxZ - w.minZ >= 15, "the room is " + (w.maxX - w.minX) + " x "
                + (w.maxZ - w.minZ));
    }

    @Test
    void everyPlayerHasASpawnInTheOpen() {
        World w = room.world;
        assertTrue(w.spawns().size() >= Protocol.MAX_PLAYERS, w.spawns().size() + " spawns");
        for (World.Spawn s : w.spawns()) {
            assertTrue(s.x() > w.minX && s.x() < w.maxX && s.z() > w.minZ && s.z() < w.maxZ, "inside: " + s);
            for (World.Box b : w.boxes()) {
                boolean inside = s.x() > b.minX() - 0.3 && s.x() < b.maxX() + 0.3 && s.z() > b.minZ() - 0.3
                        && s.z() < b.maxZ() + 0.3 && b.maxY() > 0.3;
                assertFalse(inside, s + " is in " + b);
            }
            for (World.Spawn o : w.spawns()) {
                if (o != s) assertTrue(Math.hypot(o.x() - s.x(), o.z() - s.z()) > 0.6, s + " on top of " + o);
            }
        }
    }

    @Test
    void cabinetsStandWhereTheyCanBePlayed() {
        assertTrue(room.cabinets.size() >= 20, room.cabinets.size() + " cabinets");
        long playable = room.world.usables().stream().filter(u -> "cabinet".equals(u.kind())).count();
        assertEquals(room.cabinets.size(), playable, "each cabinet has its place to stand and play");
        for (RoomLayout.Cabinet c : room.cabinets) {
            // the place to play it is in front of its screen
            World.Usable near = null;
            for (World.Usable u : room.world.usables()) {
                if ("cabinet".equals(u.kind()) && (near == null || Math.hypot(u.x() - c.x(), u.z() - c.z())
                        < Math.hypot(near.x() - c.x(), near.z() - c.z()))) near = u;
            }
            assertNotNull(near);
            double ahead = (near.x() - c.x()) * Math.sin(c.yaw()) + (near.z() - c.z()) * Math.cos(c.yaw());
            assertTrue(ahead > 0.3, c + " has its place behind it: " + near);
        }
    }

    @Test
    void theMirrorTheMachinesAndTheJukeboxCanBeUsed() {
        Set<String> kinds = Set.of("cabinet", "wardrobe", "machine", "jukebox");
        boolean mirror = false;
        int jukeboxes = 0;
        for (World.Usable u : room.world.usables()) {
            assertTrue(kinds.contains(u.kind()), u.kind());
            assertFalse(u.label().isBlank(), u.id());
            assertTrue(u.radius() > 0.5 && u.radius() < 4, u.id() + " radius " + u.radius());
            mirror |= "wardrobe".equals(u.kind());
            if ("jukebox".equals(u.kind())) jukeboxes++;
            // standing back from it, facing it, it is the thing in reach
            double x = u.x() - Math.sin(u.facing()) * 0.4, z = u.z() - Math.cos(u.facing()) * 0.4;
            assertNotNull(room.world.usableAt(x, z, u.facing()), "nothing to use in front of " + u.id());
        }
        assertTrue(mirror, "the mirror to change one's look at");
        assertEquals(1, jukeboxes, "the jukebox to choose the songs at");
    }

    @Test
    void theLampsFitTheRenderer() {
        assertFalse(room.lamps.isEmpty());
        assertTrue(room.lamps.size() <= Renderer.MAX_LIGHTS, room.lamps.size() + " lamps");
        for (RoomLayout.Lamp l : room.lamps) {
            assertTrue(l.watts() > 0 && l.range() > 0, l.toString());
            assertTrue(l.y() > 0 && l.y() < 4.5, "lamps hang in the room: " + l);
        }
    }

    @Test
    void aMissingRoomIsThePlainOne() {
        RoomLayout r = RoomLayout.readOrFallback(Path.of("assets", "models", "no_such_room.glb"));
        assertEquals(World.fallback().boxes().size(), r.world.boxes().size());
        assertFalse(r.lamps.isEmpty());
        assertFalse(r.world.spawns().isEmpty());
    }
}
