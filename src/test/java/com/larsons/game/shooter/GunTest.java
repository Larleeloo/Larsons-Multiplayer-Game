package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What a gun's colour makes of it. */
class GunTest {

    @Test
    void theNumbersOfTheRuleSheet() {
        Gun pistol = Gun.BASIC;
        assertEquals(0x595959, pistol.rgb(), 0x020202);
        assertEquals(12, Math.round(pistol.damage));
        assertEquals(3.4, pistol.rate, 0.05);
        assertEquals(9, pistol.magazine);
        assertEquals(9, pistol.kind.ammo);

        // the shotgun Larson worked out by hand
        Gun shotgun = Gun.of(Gun.Kind.SHOTGUN, 36, 78, 57, 57, 47, 69, 20);
        assertEquals(0x727288, shotgun.rgb());
        assertEquals(71, shotgun.damage * shotgun.kind.pellets, 0.5);
        assertEquals(1.6, shotgun.rate, 0.05);
        assertEquals(5, shotgun.magazine);
        assertEquals(1.5, shotgun.reload, 0.05);
    }

    @Test
    void midGrayIsTheMiddleAndWhiteIsTwiceIt() {
        for (Gun.Kind k : Gun.Kind.values()) {
            Gun mid = Gun.even(k, 0.5), white = Gun.even(k, 1), black = Gun.even(k, 0);
            assertEquals(k.damage, mid.damage, 1e-9);
            assertEquals(k.rate, mid.rate, 1e-9);
            assertEquals(k.magazine, mid.magazine, 0.5);
            assertEquals(2 * k.damage, white.damage, 1e-9);
            assertEquals(2 * k.rate, white.rate, 1e-9);
            assertEquals(k.spread / 2, white.spread, 1e-9);
            assertEquals(0xFFFFFF, white.rgb());
            // and the dullest there can be still shoots
            assertTrue(black.damage > 0 && black.rate > 0 && black.magazine > 0 && black.reload < 6);
            assertTrue(white.worth() > mid.worth() * 3 && mid.worth() > black.worth() * 2);
        }
    }

    @Test
    void oneNumberSaysAllOfIt() {
        Random n = new Random(3);
        for (int i = 0; i < 2000; i++) {
            Gun g = Gun.find(n, 1 + i % 40), same = Gun.of(g.code);
            assertEquals(g, same);
            assertEquals(g.rgb(), same.rgb());
            assertEquals(g.damage, same.damage);
            assertEquals(g.magazine, same.magazine);
            assertEquals(g, Gun.parse(g.text()));
        }
        assertNull(Gun.of(0));
        assertNull(Gun.of(8));
        assertNull(Gun.parse(null));
        assertNull(Gun.parse("not a gun"));
        // whatever comes in, no gun is better than a white one
        Gun wild = Gun.of(-1L << 3 | 1);
        assertEquals(Gun.even(Gun.Kind.PISTOL, 1), wild);
    }

    @Test
    void laterRoomsHaveBrighterGuns() {
        Random n = new Random(5);
        double[] bright = new double[3];
        int many = 4000;
        int[] kinds = new int[Gun.Kind.values().length];
        int[] rooms = {1, 10, 30};
        for (int r = 0; r < 3; r++) {
            for (int i = 0; i < many; i++) {
                Gun g = Gun.find(n, rooms[r]);
                bright[r] += g.bright() / many;
                kinds[g.kind.ordinal()]++;
            }
        }
        assertEquals(0.36, bright[0], 0.03);
        assertEquals(0.55, bright[1], 0.03);
        assertEquals(0.69, bright[2], 0.03);
        double all = 0;
        for (Gun.Kind k : Gun.Kind.values()) {
            assertEquals(k.common, kinds[k.ordinal()] / (3.0 * many), 0.015, k.label);
            all += k.common;
        }
        assertEquals(1, all, 1e-9);
    }

    @Test
    void itFiresAsOftenAsItSays() {
        for (double of : new double[]{0.35, 0.5, 0.77, 1}) {
            for (Gun.Kind k : Gun.Kind.values()) {
                Gun g = Gun.even(k, of);
                int ticks = 0, shots = 400;
                for (int i = 0; i < shots; i++) ticks += g.every(i);
                assertEquals(g.rate, shots / (ticks * Motion.TICK), 0.02);
            }
        }
    }
}
