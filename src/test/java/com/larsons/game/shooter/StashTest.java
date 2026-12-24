package com.larsons.game.shooter;

import com.larsons.game.net.Protocol;
import com.larsons.game.net.Wire;
import com.larsons.game.util.Json;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What waits for a player at home, kept in their account and sent to them; and the other things the host says of a run. */
class StashTest {

    private static Stash some() {
        Stash s = new Stash();
        s.guns.add(Gun.even(Gun.Kind.PISTOL, 0.4));
        s.guns.add(Gun.of(Gun.Kind.SHOTGUN, 10, 20, 30, 40, 50, 60, 70));
        s.ammo[0] = 340;
        s.ammo[2] = 77;
        s.items.add(Slot.of(Item.HEALTH, 3));
        s.items.add(Slot.of(Item.ELECTRIC, 1));
        s.coins = 12_345;
        s.room = 14;
        s.score = 9876;
        s.runs = 21;
        s.kills = 802;
        return s;
    }

    private static void same(Stash a, Stash b) {
        assertEquals(a.guns, b.guns);
        assertEquals(a.items, b.items);
        assertArrayEquals(a.ammo, b.ammo);
        assertEquals(List.of(a.coins, a.room, a.score, a.runs, a.kills), List.of(b.coins, b.room, b.score, b.runs, b.kills));
    }

    /** What comes after the length and the kind of a message. */
    private static Wire.Reader body(byte[] frame, int kind) {
        Wire.Reader r = new Wire.Reader(frame);
        assertEquals(frame.length - 2, r.u16());
        assertEquals(kind, r.u8());
        return r;
    }

    @Test
    void anAccountKeepsItAndWhatANewerGamePutThere() {
        Stash s = some();
        same(s, Stash.of(Json.parse(Json.stringify(s.json()))));
        // a gun and a thing this version knows nothing of come back out as they went in
        Object o = Json.parse("{\"guns\":[\"" + s.guns.get(0).text() + "\",\"laser:9,9\"],\"ammo\":20,\"items\":[\"speed:2\",\"hat:1\",\"speed:2\"],\"coins\":3,\"hats\":[1,2]}");
        Stash n = Stash.of(o);
        assertEquals(1, n.guns.size());
        n.coins = 4;
        String again = Json.stringify(new Stash(n).json());
        assertTrue(again.contains("laser:9,9") && again.contains("hats") && again.contains("hat:1"), again);
        assertEquals(List.of(Slot.of(Item.SPEED, 3), Slot.of(Item.SPEED, 1)), Stash.of(Json.parse(again)).items);
        assertEquals(4, Stash.of(Json.parse(again)).coins);
        // an account of before there was any, and one somebody wrote into by hand
        assertTrue(Stash.of(null).untouched());
        Stash odd = Stash.of(Json.parse("{\"guns\":7,\"ammo\":99999,\"coins\":-5,\"room\":\"far\"}"));
        assertTrue(odd.guns.isEmpty());
        assertEquals(Hands.POUCH, odd.ammo[0]);
        assertEquals(0, odd.coins);
        assertEquals(0, odd.room);
    }

    @Test
    void noMoreGunsThanItHolds() {
        Stash s = some();
        Random n = new Random(3);
        while (s.guns.size() < 14) s.guns.add(Gun.find(n, 5));
        assertEquals(Stash.GUNS, Stash.of(Json.parse(Json.stringify(s.json()))).guns.size());
        // items: beside others of their kind first, then in a place of their own
        s.items.clear();
        assertEquals(29, s.gets(Item.SPEED, 29));
        assertEquals(Stash.ITEMS, s.items.size());
        assertEquals(1, s.gets(Item.SPEED, 5));
        assertEquals(0, s.gets(Item.JUMP, 1));
        for (Slot l : s.items) assertEquals(Slot.of(Item.SPEED, 3), l);
    }

    @Test
    void theHostsWordOfARunArrivesAsItWasSaid() {
        Stash s = some();
        s.restock(new Random(8));
        s.offers[4] = null;
        Stash read = Stash.read(body(Protocol.arenaStash(s), Protocol.S_ARENA_STASH));
        same(s, read);
        assertArrayEquals(s.offers, read.offers);
        Place p = new Place(77, 9, new Site(Site.Size.STADIUM, 1 << 29, true), true, -123456789);
        assertEquals(p, Place.read(body(Protocol.arenaPlace(p), Protocol.S_ARENA_PLACE)));
        Over o = new Over(13, 754, true, List.of(new Over.Row(3, "Ann", 5120, 88, 12, 3, 2, 140, true), new Over.Row(0, "Bob", 90, 2, 0, 5, 0, 0, false)));
        assertEquals(o, Over.read(body(Protocol.arenaOver(o), Protocol.S_ARENA_OVER)));
        List<Door> doors = List.of(new Door(4, new Site(Site.Size.HOUSE, 5, false), Door.COINS), new Door(Run.UNPLACED, new Site(Site.Size.FIVE, 6, true), Door.GUNS));
        Protocol.ArenaDoors d = Protocol.ArenaDoors.decode(body(new Protocol.ArenaDoors(300, doors, new double[]{1.5, 2, -3, 0.25}).encode(), Protocol.S_ARENA_DOORS));
        assertEquals(300, d.visit());
        assertEquals(doors, d.doors());
        assertArrayEquals(new double[]{1.5, 2, -3, 0.25}, d.shrine(), 1e-6);
        assertNull(Protocol.ArenaDoors.decode(body(new Protocol.ArenaDoors(300, List.of(), null).encode(), Protocol.S_ARENA_DOORS)).shrine());
    }
}
