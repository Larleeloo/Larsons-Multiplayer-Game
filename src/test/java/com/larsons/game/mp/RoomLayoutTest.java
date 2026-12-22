package com.larsons.game.mp;

import com.larsons.game.crane.Crane;
import com.larsons.game.crane.Machine;
import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.hockey.Rink;
import com.larsons.game.hockey.Table;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.pinball.PinballTable;
import com.larsons.game.pinball.Playfield;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The arcade room's model, read as the host reads it: walls, spawns, cabinets, things to use (the tables), lamps. */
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
        Set<String> kinds = Set.of("cabinet", "wardrobe", "machine", "jukebox", Table.KIND, Machine.KIND,
                PinballTable.KIND);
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
    void aCabinetCanBeUsedFromRightUpAgainstIt() {
        int cabinets = 0;
        for (World.Usable u : room.world.usables()) {
            if (!"cabinet".equals(u.kind())) continue;
            cabinets++;
            // a little to one side, a little too far in: looking at its screen is enough, with one's back to it it is not
            double ahead = Math.sin(u.facing()) * 0.03, aheadZ = Math.cos(u.facing()) * 0.03;
            for (double side : new double[]{-0.25, 0, 0.25}) {
                double x = u.x() + ahead + Math.cos(u.facing()) * side, z = u.z() + aheadZ - Math.sin(u.facing()) * side;
                assertEquals(u, room.world.usableAt(x, z, u.facing()), u.id() + ", " + side + " m to the side");
                assertNotEquals(u, room.world.usableAt(x, z, u.facing() + Math.PI), "back turned to " + u.id());
            }
        }
        assertTrue(cabinets > 20, cabinets + " cabinets");
    }

    @Test
    void theAirHockeyTableHasAnEndForEachPlayer() {
        List<Table> tables = Table.of(room.world);
        assertEquals(1, tables.size(), "the air hockey table");
        Table t = tables.get(0);
        assertEquals("air_hockey", t.id());
        assertEquals(0.8, t.y(), 0.05, "its playing surface is at hip height");
        // the table is solid: nobody walks over the rink
        World.Box body = null;
        for (World.Box b : room.world.boxes()) {
            if (b.minX() < t.x() && b.maxX() > t.x() && b.minZ() < t.z() && b.maxZ() > t.z()) body = b;
        }
        assertNotNull(body, "the table's own box");
        assertTrue(body.maxY() >= t.y() && body.maxY() < 1.0, "its rails are as high as " + body.maxY());
        for (int end = 0; end < 2; end++) {
            World.Seat s = t.ends()[end];
            // each end's player stands off that end of the table, facing down it
            assertEquals(Rink.side(end), Math.signum(t.u(s.x(), s.z())), "end " + end + " stands at its own end");
            assertEquals(0, t.v(s.x(), s.z()), 0.05, "in the middle of its end");
            double gap = t.fromEdge(s.x(), s.z());
            assertTrue(gap > Move.RADIUS && gap < 0.6, "end " + end + " stands " + gap + " m from the table");
            double turn = Math.abs(Math.IEEEremainder(s.yaw() - t.yaw(end), 2 * Math.PI));
            assertTrue(turn < 0.05, "end " + end + " faces down the table");
            // with room to stand there, and the table the thing in reach when facing it
            for (World.Box b : room.world.boxes()) {
                boolean in = s.x() > b.minX() - Move.RADIUS && s.x() < b.maxX() + Move.RADIUS
                        && s.z() > b.minZ() - Move.RADIUS && s.z() < b.maxZ() + Move.RADIUS && b.maxY() > 0.3;
                assertFalse(in, "end " + end + " is in " + b);
            }
            World.Usable u = room.world.usableAt(s.x(), s.z(), t.yaw(end));
            assertNotNull(u, "the table from end " + end);
            assertEquals(t.id(), u.id());
        }
    }

    @Test
    void theClawMachineHasAPlaceToPlayItFrom() {
        List<Machine> machines = Machine.of(room.world);
        assertEquals(1, machines.size(), "the skill crane");
        Machine m = machines.get(0);
        assertEquals("claw", m.id());
        assertEquals(0.92, m.y(), 0.05, "its pit's floor is a little under the waist");
        // its player stands in front of the glass, facing into it, and the pit's middle is in reach from there
        World.Seat at = m.stand();
        double toPit = Math.hypot(m.x() - at.x(), m.z() - at.z());
        assertTrue(toPit > Crane.PIT_W + 0.3 && toPit < 1.2, "stands " + toPit + " m from the pit's middle");
        assertEquals(m.yaw(), at.yaw(), 0.05, "faces the glass");
        World.Usable u = room.world.usableAt(at.x(), at.z(), at.yaw());
        assertNotNull(u, "the machine from its controls");
        assertEquals(m.id(), u.id());
        // with room to stand there (nothing solid in the way), the machine itself solid round its glass
        for (World.Box b : room.world.boxes()) {
            boolean in = at.x() > b.minX() - Move.RADIUS && at.x() < b.maxX() + Move.RADIUS
                    && at.z() > b.minZ() - Move.RADIUS && at.z() < b.maxZ() + Move.RADIUS && b.maxY() > 0.3;
            assertFalse(in, "its player stands in " + b);
        }
        for (double[] uw : new double[][]{{-Crane.PIT_U, -Crane.PIT_W}, {Crane.PIT_U, Crane.PIT_W}, {0, 0}}) {
            double x = m.worldX(uw[0], uw[1]), z = m.worldZ(uw[0], uw[1]);
            assertFalse(Move.fits(room.world, x, 0, z, Move.HEIGHT), "the pit at " + uw[0] + ", " + uw[1] + " is solid");
        }
    }

    @Test
    void thePinballTablesAreTheGamesPlayfieldsWithAPlaceToPlayEach() throws Exception {
        List<PinballTable> tables = PinballTable.of(room.world);
        assertEquals(3, tables.size(), "three pinball tables");
        Gltf g = Gltf.load(ROOM);
        for (PinballTable t : tables) {
            assertEquals("pinball_" + (t.number() + 1), t.id());
            assertEquals(Playfield.Theme.of(t.number()).title, t.label(), "named as it is painted");
            assertEquals(0.88, t.y(), 0.03, "its playfield a little under the waist");
            // the playfield the room builds is the one the game plays: its measures on the table's mark
            Map<String, Object> ex = null;
            for (Gltf.Node n : g.nodes) if (("USE_" + t.id()).equals(n.name)) ex = n.extras;
            assertNotNull(ex, t.id());
            double[][] same = {{Math.toDegrees(Playfield.SLOPE), num(ex, "slope")}, {Playfield.LENGTH, num(ex, "length")},
                    {Playfield.LEFT, num(ex, "left")}, {Playfield.OUTER, num(ex, "outer")},
                    {Playfield.FLIPPER_U, num(ex, "flipper_u")}, {Playfield.FLIPPER_W, num(ex, "flipper_w")},
                    {Playfield.SAUCER_U, num(ex, "saucer_u")}, {Playfield.SAUCER_W, num(ex, "saucer_w")}};
            for (double[] pair : same) assertEquals(pair[0], pair[1], 1e-6, t.id() + "'s playfield");
            // its player stands in front of the cabinet, between the flippers, facing up the table
            World.Seat at = t.stand();
            assertEquals(t.yaw(), at.yaw(), 0.05, "faces up the table");
            assertEquals(0, t.u(at.x(), at.z()), 0.01, "between the flippers");
            double back = -t.ahead(at.x(), at.z());
            assertTrue(back > 0.3 && back < 0.6, "stands " + back + " m back from the flippers");
            // with room to stand there, and the table the thing in reach
            for (World.Box b : room.world.boxes()) {
                boolean in = at.x() > b.minX() - Move.RADIUS && at.x() < b.maxX() + Move.RADIUS
                        && at.z() > b.minZ() - Move.RADIUS && at.z() < b.maxZ() + Move.RADIUS && b.maxY() > 0.3;
                assertFalse(in, t.id() + "'s player stands in " + b);
            }
            World.Usable u = room.world.usableAt(at.x(), at.z(), at.yaw());
            assertNotNull(u, t.id() + " from its front");
            assertEquals(t.id(), u.id());
            // the cabinet is solid, from its front to its backbox
            for (double w : new double[]{0.0, 0.5, 1.0}) {
                assertFalse(Move.fits(room.world, t.worldX(0, w, 0), 0, t.worldZ(0, w, 0), Move.HEIGHT),
                        t.id() + " is solid at w " + w);
            }
        }
    }

    private static double num(Map<String, Object> m, String key) {
        Object v = m.get(key);
        assertTrue(v instanceof Number, key + " is " + v);
        return ((Number) v).doubleValue();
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
