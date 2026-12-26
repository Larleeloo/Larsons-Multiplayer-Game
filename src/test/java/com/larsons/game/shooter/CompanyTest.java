package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Who comes into a room together. */
class CompanyTest {

    private static final Set<Monster.Kind> PLAIN = EnumSet.of(Monster.Kind.ZOMBIE, Monster.Kind.GHOST, Monster.Kind.CRAWLER);

    private static double danger(int room) {
        return 8.5 + 1.4 * (room - 1);
    }

    private static double worth(List<Monster.Kind> all) {
        return all.stream().mapToDouble(k -> k.danger).sum();
    }

    @Test
    void nobodyComesBeforeTheirRoomAndWhoeverIsNewComesForCertain() {
        for (int room = 1; room <= 14; room++) {
            for (int seed = 0; seed < 60; seed++) {
                List<Monster.Kind> all = Company.pick(new Random(seed), room, danger(room));
                for (Monster.Kind k : all) assertTrue(k.from > 0 && k.from <= room, k + " in room " + room);
                for (Monster.Kind k : Monster.Kind.values()) if (k.from == room) assertTrue(all.contains(k), "room " + room + " without its " + k + ": " + all);
            }
        }
    }

    @Test
    void allTwelveKindsAreMetInTheFirstTenRooms() {
        Set<Monster.Kind> met = EnumSet.noneOf(Monster.Kind.class);
        for (int room = 1; room <= 10; room++) met.addAll(Company.pick(new Random(room), room, danger(room)));
        assertEquals(12, met.size(), met.toString());
    }

    @Test
    void aRoomIsWorthWhatIsAskedOfIt() {
        for (int room = 1; room <= 40; room++) {
            double sum = 0, asked = danger(room) * (room % 3 + 1);
            for (int seed = 0; seed < 40; seed++) sum += worth(Company.pick(new Random(seed), room, asked)) / 40;
            assertEquals(1, sum / asked, 0.09, "room " + room);
        }
    }

    @Test
    void thereIsAlwaysACrowdAndNoRoomHasAllKinds() {
        Map<Monster.Kind, Integer> rooms = new EnumMap<>(Monster.Kind.class);
        for (int seed = 0; seed < 200; seed++) {
            int room = 11 + seed % 20;
            List<Monster.Kind> all = Company.pick(new Random(seed), room, danger(room) * 2);
            Set<Monster.Kind> kinds = new HashSet<>(all);
            for (Monster.Kind k : kinds) rooms.merge(k, 1, Integer::sum);
            double crowd = worth(all.stream().filter(PLAIN::contains).toList()) / worth(all);
            assertTrue(crowd > 0.32 && crowd < 0.70, "room " + room + ": " + crowd + " of it are the plain ones");
            kinds.removeAll(PLAIN);
            assertTrue(!kinds.isEmpty() && kinds.size() <= 4, "room " + room + ": " + kinds);
            // (nobody walks in and stands before the worst of them)
            for (int i = 0; i < 3; i++) assertTrue(PLAIN.contains(all.get(i)), all.toString());
        }
        // and each of them gets its turn
        for (Monster.Kind k : Monster.Kind.values()) if (k.from > 0) assertTrue(rooms.getOrDefault(k, 0) > 25, k + " in " + rooms.get(k) + " of 200 rooms");
    }
}
