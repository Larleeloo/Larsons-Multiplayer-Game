package com.larsons.game.mp;

import com.larsons.game.g3d.Renderer;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The casino, read as the host reads it with the arcade ({@link RoomLayout#readRooms}): a room of its own,
 * away from the arcade, behind the doorway by the prize counter, with its tables, slot machines and wheels
 * to use (hold'em, roulette, blackjack and the slot machines played there; the rest later), its own lamps and
 * light.
 */
class CasinoTest {

    static final Path MODELS = Path.of("assets", "models");
    static RoomLayout both;
    static World world;
    static int arcade, casino;

    @BeforeAll
    static void read() {
        both = RoomLayout.readRooms(MODELS);
        // (as every machine has it: the host sends it rounded)
        world = both.world.quantized();
        arcade = world.room("arcade");
        casino = world.room("casino");
    }

    @Test
    void theArcadeAndTheCasinoAreTwoRoomsJoinedByOneDoorway() {
        assertEquals(2, world.rooms().size(), "the casino's file is read with the arcade's");
        assertEquals(0, arcade, "the arcade first: players arrive there");
        assertEquals(1, casino);
        assertEquals(2, world.portals().size());
        World.Portal in = world.portal(arcade, casino), out = world.portal(casino, arcade);
        assertNotNull(in);
        assertNotNull(out);
        // each doorway's other side is the other: the same opening, facing the other way
        assertEquals(out.x(), in.x() + in.tx(), 1e-3);
        assertEquals(out.y(), in.y() + in.ty(), 1e-3);
        assertEquals(out.z(), in.z() + in.tz(), 1e-3);
        assertEquals(-in.tx(), out.tx(), 1e-3);
        assertEquals(-in.tz(), out.tz(), 1e-3);
        assertEquals(in.width(), out.width(), 1e-3);
        assertEquals(in.height(), out.height(), 1e-3);
        assertEquals(-1, in.nx() * out.nx() + in.nz() * out.nz(), 1e-3, "facing opposite ways");
        assertTrue(in.width() >= 1.2 && in.height() >= 2.2, "wide and high enough to walk through: " + in);
        // a space of its own: none of the casino overlaps the arcade, so neither shows in the other
        World.Room a = world.rooms().get(arcade), c = world.rooms().get(casino);
        assertTrue(c.maxZ() < a.minZ() - 20 || c.minZ() > a.maxZ() + 20 || c.maxX() < a.minX() - 20
                || c.minX() > a.maxX() + 20, a + " and " + c);
        assertTrue(c.contains(out.x() + out.nx() * 2, out.z() + out.nz() * 2), "the casino's doorway leads into it");
        for (World.Spawn s : world.spawns()) assertEquals(arcade, world.roomAt(s.x(), s.z()), "arriving: " + s);
    }

    @Test
    void theDoorwayStandsByThePrizeCounter() {
        World.Usable prizes = null;
        for (World.Usable u : world.usables()) if ("prizes".equals(u.id())) prizes = u;
        assertNotNull(prizes, "the prize counter");
        World.Portal in = world.portal(arcade, casino);
        // the counter: the waist-high boxes by the place to shop at it
        double d = Double.MAX_VALUE;
        for (World.Box b : world.near(prizes.x(), prizes.z(), 1.5)) {
            if (b.maxY() < 0.9 || b.maxY() > 1.2) continue;
            double cx = Math.max(b.minX(), Math.min(in.x(), b.maxX())), cz = Math.max(b.minZ(), Math.min(in.z(), b.maxZ()));
            d = Math.min(d, Math.hypot(in.x() - cx, in.z() - cz));
        }
        assertTrue(d < 5, "the doorway is " + d + " m from the prize counter");
        assertTrue(world.rooms().get(arcade).contains(in.x(), in.z()));
        // its front - the casino's side - faces into the room, toward where players arrive
        World.Spawn s = world.spawn(0);
        assertTrue(in.front(s.x(), s.z()) > 0, "players arrive in front of it");
        // the arcade's own model marks only this doorway; the casino's only its entrance
        assertEquals(List.of("casino"), both.doors.stream().map(RoomLayout.Door::to).toList());
    }

    @Test
    void theOpeningIsClearOnEachSide() {
        // a player fits through it: nothing solid below head height in the opening or the 1.5 m in front of it
        // (behind each doorway is the other room's side of it)
        for (World.Portal p : world.portals()) {
            double half = p.width() / 2 - Move.RADIUS - 0.01;
            for (double f = 0.0; f <= 1.5; f += 0.05) {
                for (double s = -half; s <= half; s += 0.05) {
                    double x = p.x() + p.nx() * f + p.nz() * s, z = p.z() + p.nz() * f - p.nx() * s;
                    for (World.Box b : world.near(x, z, Move.RADIUS)) {
                        if (b.minY() > p.y() + 1.9 || b.maxY() < p.y() + Move.STEP) continue;
                        double cx = Math.max(b.minX(), Math.min(x, b.maxX())), cz = Math.max(b.minZ(), Math.min(z, b.maxZ()));
                        assertTrue(Math.hypot(x - cx, z - cz) >= Move.RADIUS - 1e-6,
                                "in the way through " + world.rooms().get(p.room()).name() + "'s doorway: " + b);
                    }
                }
            }
        }
    }

    @Test
    void aPlayerWalksFromWhereTheyArriveIntoTheCasinoAndBack() {
        PlayerState s = new PlayerState();
        World.Spawn spawn = world.spawn(0);
        Move.place(s, spawn);
        // the way the bots go (and --open=casino): square in front of the doorway, then on through it
        double[] there = {0, 0};
        World.Portal out = world.portal(casino, arcade);
        there[0] = out.x() + out.nx() * 4;
        there[1] = out.z() + out.nz() * 4;
        assertTrue(walk(s, there[0], there[1], 20), "stuck at " + s.x + ", " + s.z);
        assertEquals(casino, world.roomAt(s.x, s.z));
        // the casino's middle, under the dome, and back out to where they came in
        assertTrue(walk(s, out.x() + out.nx() * 13, out.z() + out.nz() * 13, 20), "stuck at " + s.x + ", " + s.z);
        assertTrue(walk(s, spawn.x(), spawn.z(), 30), "stuck at " + s.x + ", " + s.z);
        assertEquals(arcade, world.roomAt(s.x, s.z));
        assertEquals(0, s.y, 1e-6, "on the floor all the way");
    }

    /** Walk to (tx, tz) the way a bot does ({@link Bot#waypoint}); true once there. */
    private static boolean walk(PlayerState s, double tx, double tz, double seconds) {
        PlayerInput in = new PlayerInput();
        for (int i = 0; i < seconds * Move.TICK_RATE; i++) {
            double[] way = Bot.waypoint(world, s.x, s.z, tx, tz);
            if (way[2] == 0 && Math.hypot(tx - s.x, tz - s.z) < 0.3) return true;
            in.moveZ = 1;
            in.yaw = (float) Math.atan2(way[0] - s.x, way[1] - s.z);
            Move.step(world, s, in.quantize());
            s.quantize();
        }
        return false;
    }

    @Test
    void theWayThroughGoesSquareInFrontFirst() {
        World.Portal in = world.portal(arcade, casino);
        World.Spawn spawn = world.spawn(0);
        double tx = in.x() + in.tx() - in.nx() * 4, tz = in.z() + in.tz() - in.nz() * 4;
        // from where players arrive: to the spot in front of the doorway
        double[] way = Bot.waypoint(world, spawn.x(), spawn.z(), tx, tz);
        assertEquals(1, way[2]);
        assertEquals(1.4, in.front(way[0], way[1]), 1e-6);
        assertEquals(0, in.side(way[0], way[1]), 1e-6);
        // there (or anywhere lined up in front, even a step from the opening): on through it
        for (double f : new double[]{1.4, 0.5, 0.05}) {
            double x = in.x() + in.nx() * f, z = in.z() + in.nz() * f;
            way = Bot.waypoint(world, x, z, tx, tz);
            assertEquals(2, way[2], "lined up " + f + " m in front");
            assertTrue(in.front(way[0], way[1]) < 0, "heading through it");
        }
        // in the same room: straight there
        assertEquals(0, Bot.waypoint(world, tx + 1, tz, tx, tz)[2]);
        // --open=casino stops a few metres in
        PlayerState at = new PlayerState();
        Move.place(at, new World.Spawn(tx, 0, tz, 0));
        assertNull(LobbyScreen.intoCasino(world, at));
        Move.place(at, spawn);
        assertNotNull(LobbyScreen.intoCasino(world, at));
    }

    @Test
    void eachPokerTableHasNineChairsRoundIt() {
        int tables = 0;
        for (World.Usable u : world.usables()) {
            if (!u.id().startsWith("poker_")) continue;
            tables++;
            List<World.Seat> chairs = world.seats(u.id());
            assertEquals(9, chairs.size(), u.id());
            for (int i = 0; i < chairs.size(); i++) {
                World.Seat c = chairs.get(i);
                assertEquals(i, c.index(), u.id() + "'s chairs are numbered round it");
                assertEquals(casino, world.roomAt(c.x(), c.z()));
                assertEquals(0, c.y(), 0.01, "on the floor");
                double d = Math.hypot(u.x() - c.x(), u.z() - c.z());
                assertTrue(d > 1.0 && d < 2.4, u.id() + " chair " + i + " is " + d + " m from its middle");
                // facing the table: toward its middle line (its middle, give or take its length)
                double toward = Math.sin(c.yaw()) * (u.x() - c.x()) + Math.cos(c.yaw()) * (u.z() - c.z());
                assertTrue(toward > 0.8, u.id() + " chair " + i + " faces away");
            }
            for (int i = 0; i < chairs.size(); i++) {
                for (int j = i + 1; j < chairs.size(); j++) {
                    double gap = Math.hypot(chairs.get(i).x() - chairs.get(j).x(), chairs.get(i).z() - chairs.get(j).z());
                    assertTrue(gap > 0.5, u.id() + " chairs " + i + " and " + j + " are " + gap + " m apart");
                }
            }
        }
        assertEquals(3, tables);
    }

    @Test
    void eachRouletteTableHasFiveStoolsAlongItsLayout() {
        int tables = 0;
        for (World.Usable u : world.usables()) {
            if (!u.id().startsWith("roulette_")) continue;
            tables++;
            List<World.Seat> stools = world.seats(u.id());
            assertEquals(com.larsons.game.casino.Roulette.SEATS, stools.size(), u.id());
            for (int i = 0; i < stools.size(); i++) {
                World.Seat c = stools.get(i);
                assertEquals(i, c.index(), u.id() + "'s stools are numbered along it");
                assertEquals(casino, world.roomAt(c.x(), c.z()));
                assertEquals(0, c.y(), 0.01, "on the floor");
                double d = Math.hypot(u.x() - c.x(), u.z() - c.z());
                assertTrue(d > 0.9 && d < 2.2, u.id() + " stool " + i + " is " + d + " m from its middle");
                // all on one side, facing the layout square on (the wheel at the table's end)
                double toward = Math.sin(c.yaw()) * (u.x() - c.x()) + Math.cos(c.yaw()) * (u.z() - c.z());
                assertTrue(toward > 0.9, u.id() + " stool " + i + " faces away");
                assertEquals(0, Math.IEEEremainder(c.yaw() - stools.get(0).yaw(), 2 * Math.PI), 1e-3,
                        u.id() + " stool " + i + " faces as the others do");
                // reached from behind it
                double bx = c.x() - Math.sin(c.yaw()) * 0.75, bz = c.z() - Math.cos(c.yaw()) * 0.75;
                assertEquals(u, world.usableAt(bx, bz, c.yaw()), u.id() + " from behind stool " + i);
            }
            for (int i = 0; i + 1 < stools.size(); i++) {
                double gap = Math.hypot(stools.get(i).x() - stools.get(i + 1).x(), stools.get(i).z() - stools.get(i + 1).z());
                assertTrue(gap > 0.5, u.id() + " stools " + i + " and " + (i + 1) + " are " + gap + " m apart");
            }
        }
        assertEquals(2, tables);
    }

    @Test
    void eachBlackjackTableHasSevenStoolsRoundItsCurve() {
        int tables = 0;
        for (World.Usable u : world.usables()) {
            if (!u.id().startsWith("blackjack_")) continue;
            tables++;
            List<World.Seat> stools = world.seats(u.id());
            assertEquals(com.larsons.game.casino.Blackjack.SEATS, stools.size(), u.id());
            // (where the game lays the cards and chips: round the curve's centre, as BlackjackProps has it)
            BlackjackProps.Axes a = BlackjackProps.Axes.of(u);
            double cx = a.cx(), cz = a.cz();
            for (int i = 0; i < stools.size(); i++) {
                World.Seat c = stools.get(i);
                assertEquals(i, c.index(), u.id() + "'s stools are numbered round it");
                assertEquals(casino, world.roomAt(c.x(), c.z()));
                assertEquals(0, c.y(), 0.01, "on the floor");
                double d = Math.hypot(c.x() - cx, c.z() - cz);
                assertEquals(1.53, d, 0.05, u.id() + " stool " + i + " is " + d + " m from the curve's centre");
                // facing the curve's centre, square on
                double toward = (Math.sin(c.yaw()) * (cx - c.x()) + Math.cos(c.yaw()) * (cz - c.z())) / d;
                assertTrue(toward > 0.99, u.id() + " stool " + i + " faces " + toward);
                // reached from behind it
                double bx = c.x() - Math.sin(c.yaw()) * 0.75, bz = c.z() - Math.cos(c.yaw()) * 0.75;
                assertEquals(u, world.usableAt(bx, bz, c.yaw()), u.id() + " from behind stool " + i);
            }
            // first base (stool 0) on the dealer's left - the players' right - and the last on the dealer's right
            double first = (stools.get(0).x() - cx) * a.rx() + (stools.get(0).z() - cz) * a.rz();
            double last = (stools.get(6).x() - cx) * a.rx() + (stools.get(6).z() - cz) * a.rz();
            assertTrue(first > 1 && last < -1, u.id() + ": first base at " + first + ", the last stool at " + last);
            for (int i = 0; i + 1 < stools.size(); i++) {
                double gap = Math.hypot(stools.get(i).x() - stools.get(i + 1).x(), stools.get(i).z() - stools.get(i + 1).z());
                assertTrue(gap > 0.45, u.id() + " stools " + i + " and " + (i + 1) + " are " + gap + " m apart");
            }
        }
        assertEquals(4, tables);
    }

    @Test
    void eachSlotMachineHasItsStoolSquareInFrontOfItsReels() {
        int machines = 0;
        for (World.Usable u : world.usables()) {
            if (!u.id().startsWith("slots_")) continue;
            machines++;
            List<World.Seat> stools = world.seats(u.id());
            assertEquals(1, stools.size(), u.id() + ": one stool");
            World.Seat c = stools.get(0);
            assertEquals(0, c.index());
            assertEquals(casino, world.roomAt(c.x(), c.z()));
            assertEquals(0, c.y(), 0.01, "on the floor");
            // the machine stands where the game draws its reels: solid, taller than its reels, round them
            SlotProps.Place p = SlotProps.place(u);
            for (int r = 0; r < SlotProps.REEL_X.length; r++) {
                double[] axis = p.at(SlotProps.REEL_X[r], SlotProps.AXIS_Y, SlotProps.AXIS_Z);
                boolean inside = false;
                for (World.Box b : world.near(axis[0], axis[2], 0.5)) {
                    inside |= b.minX() < axis[0] && axis[0] < b.maxX() && b.minZ() < axis[2] && axis[2] < b.maxZ()
                            && b.minY() < 0.3 && b.maxY() > SlotProps.OPEN_Y1;
                }
                assertTrue(inside, u.id() + "'s reel " + r + " turns outside the machine");
            }
            // its stool square in front of it, facing its reels
            double out = (c.x() - p.x()) * p.fx() + (c.z() - p.z()) * p.fz();
            double across = (c.x() - p.x()) * p.rx() + (c.z() - p.z()) * p.rz();
            assertEquals(0.77, out, 0.03, u.id() + "'s stool, out from it");
            assertEquals(0, across, 0.03, u.id() + "'s stool, across");
            assertEquals(-1, Math.cos(c.yaw() - p.yaw()), 1e-3, u.id() + "'s stool faces it");
            // reached from behind its stool (the way --open=slots and the bots go)
            double[] to = Bot.slotApproach(world, u);
            assertEquals(u, world.usableAt(to[0], to[1], c.yaw()), u.id() + " from behind its stool");
        }
        assertEquals(32, machines);
    }

    @Test
    void aPlayerWalksFromWhereTheyArriveToEachTableAndSlotMachine() {
        for (World.Usable u : world.usables()) {
            boolean roulette = u.id().startsWith("roulette_"), slots = u.id().startsWith("slots_");
            boolean blackjack = u.id().startsWith("blackjack_");
            if (!u.id().startsWith("poker_") && !roulette && !slots && !blackjack) continue;
            PlayerState s = new PlayerState();
            Move.place(s, world.spawn(0));
            // the way --open=poker (roulette, slots) and the bots go: through the doorway, to behind the free chair
            // (stool) nearest - a slot machine's one stool
            double[] to = slots ? Bot.slotApproach(world, u) : roulette ? Bot.stoolApproach(world, null, u, s.x, s.z)
                    : blackjack ? Bot.blackjackApproach(world, null, u, s.x, s.z)
                    : Bot.chairApproach(world, null, u, s.x, s.z);
            Paths.Follow way = new Paths.Follow();
            PlayerInput in = new PlayerInput();
            boolean there = false;
            for (int i = 0; i < 40 * Move.TICK_RATE && !there; i++) {
                double[] next = way.next(world, s.x, s.z, to[0], to[1]);
                there = next[2] == 0 && Math.hypot(to[0] - s.x, to[1] - s.z) < 0.3;
                in.moveZ = 1;
                in.yaw = (float) Math.atan2(next[0] - s.x, next[1] - s.z);
                Move.step(world, s, in.quantize());
                s.quantize();
            }
            assertTrue(there, u.id() + ": stuck at " + s.x + ", " + s.z);
            // (and there, near enough for the host to sit them down)
            assertTrue(Math.hypot(u.x() - s.x, u.z() - s.z) < 4.0, u.id());
        }
    }

    @Test
    void theCasinoHasItsTablesSlotMachinesAndWheels() {
        Map<String, Integer> games = new TreeMap<>();
        for (World.Usable u : world.usables()) {
            boolean inCasino = world.roomAt(u.x(), u.z()) == casino;
            assertEquals(inCasino, "casino".equals(u.kind()), u.id() + " (" + u.kind() + ")");
            if (!inCasino) continue;
            assertTrue(world.rooms().get(casino).contains(u.x(), u.z()), u.id());
            assertFalse(u.label().isBlank(), u.id());
            assertTrue(u.radius() > 0.5 && u.radius() < 4, u.id() + " radius " + u.radius());
            games.merge(u.id().replaceAll("_\\d+$", ""), 1, Integer::sum);
            // standing back from it, facing it, there is something of the casino's to use in reach
            double x = u.x() - Math.sin(u.facing()) * 0.4, z = u.z() - Math.cos(u.facing()) * 0.4;
            World.Usable got = world.usableAt(x, z, u.facing());
            assertNotNull(got, "nothing to use in front of " + u.id());
            assertEquals("casino", got.kind());
        }
        // Texas hold'em, blackjack, craps and roulette tables, slot machines and the big wheels; the cashier and
        // the bar
        for (String game : List.of("poker", "blackjack", "craps", "roulette", "slots", "big_six", "bar")) {
            assertTrue(games.getOrDefault(game, 0) >= 1, "no " + game + ": " + games);
        }
        assertEquals(1, games.get("cashier"));
        assertTrue(games.get("slots") >= 16, games.toString());
    }

    @Test
    void theCasinoHasItsOwnLampsAndLight() {
        RoomLayout.Area area = null;
        for (RoomLayout.Area a : both.areas) if (a.name().equals("casino")) area = a;
        assertNotNull(area);
        assertFalse(area.lamps().isEmpty());
        assertTrue(area.lamps().size() <= Renderer.MAX_LIGHTS, area.lamps().size() + " lamps");
        for (RoomLayout.Lamp l : area.lamps()) {
            assertEquals(casino, world.roomAt(l.x(), l.z()), "a casino lamp where the casino is: " + l);
            assertTrue(l.watts() > 0 && l.range() > 0, l.toString());
        }
        for (String key : List.of("sky", "ground", "fog", "fog_density", "clear")) {
            assertTrue(area.env().containsKey(key), "its light has " + key + ": " + area.env());
        }
        // the arcade keeps its own lamps (and the doorway brought none: see RoomThemeTest)
        assertEquals(both.lamps, both.areas.get(0).lamps());
    }

    @Test
    void withoutTheCasinosFileTheArcadeIsAlone() throws Exception {
        RoomLayout alone = RoomLayout.read(MODELS.resolve(Assets.ROOM));
        assertEquals(1, alone.world.rooms().size());
        assertTrue(alone.world.portals().isEmpty());
        assertEquals(alone.world.boxes().size() + RoomLayout.read(MODELS.resolve(RoomLayout.CASINO)).world.boxes().size(),
                both.world.boxes().size(), "the casino's walls and furniture added to the arcade's");
    }
}
