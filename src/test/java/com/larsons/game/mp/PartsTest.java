package com.larsons.game.mp;

import com.larsons.game.shooter.Gun;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** What a gun looks like follows from what it does: every part of it says one thing about it. */
class PartsTest {

    /** As many of each as the workshop makes of most types, of the light machine gun, and of the rocket launcher. */
    private static final int[] MOST = {2, 3, 3, 3, 2}, BELTED = {2, 2, 2, 2, 2}, LAUNCHER = {2, 3, 2, 2, 2};

    private static int[] many(Gun.Kind k) {
        return k == Gun.Kind.LMG ? BELTED : k.launches() ? LAUNCHER : MOST;
    }

    /** A gun whose every stat is in the middle but one, which has {@code share} of its most. */
    private static Gun with(Gun.Kind k, Gun.Stat stat, double share) {
        double[] of = {64, 64, 64, 64, 42.5, 42.5, 42.5};
        of[stat.ordinal()] *= share / 0.5;
        return Gun.of(k, of[0], of[1], of[2], of[3], of[4], of[5], of[6]);
    }

    @Test
    void thePlainestGunHasTheFirstOfEverythingAndTheBrightestTheLast() {
        assertEquals(new Parts(0, 0, 0, 0, 0), Parts.of(Gun.BASIC, MOST));
        for (Gun.Kind k : Gun.Kind.values()) {
            int[] n = many(k);
            Parts white = Parts.of(Gun.even(k, 1), n);
            assertEquals(n[1] - 1, white.barrel(), k + "'s barrel");
            assertEquals(n[2] - 1, white.stock(), k + "'s stock");
            assertEquals(n[4] - 1, white.sights(), k + "'s sights");
            if (!k.launches()) assertEquals(n[3] - 1, white.magazine(), k + "'s magazine");
        }
    }

    @Test
    void everyPartSaysOneThingAboutIt() {
        for (Gun.Kind k : Gun.Kind.values()) {
            int[] n = many(k);
            for (double low = 0.1, high = 0.9; low < 0.35; low += 0.1, high -= 0.05) {
                assertTrue(Parts.of(with(k, Gun.Stat.ACCURACY, low), n).barrel() < Parts.of(with(k, Gun.Stat.ACCURACY, high), n).barrel(), k + ": the straighter the longer");
                assertTrue(Parts.of(with(k, Gun.Stat.HANDLING, low), n).stock() < Parts.of(with(k, Gun.Stat.HANDLING, high), n).stock(), k + ": the sooner up the lighter");
                if (!k.launches()) assertTrue(Parts.of(with(k, Gun.Stat.MAGAZINE, low), n).magazine() < Parts.of(with(k, Gun.Stat.MAGAZINE, high), n).magazine(), k + ": the more the larger");
                assertEquals(0, Parts.of(with(k, Gun.Stat.DAMAGE, high), n).frame(), k + ": it hits hard");
                assertEquals(1, Parts.of(with(k, Gun.Stat.RATE, high), n).frame(), k + ": it is fast");
            }
        }
        // (a second rocket has a place to wait in where there is one, and only there)
        for (double share = 0; share <= 1; share += 0.05) {
            Gun g = with(Gun.Kind.ROCKET, Gun.Stat.MAGAZINE, share);
            assertEquals(Math.min(2, g.magazine) - 1, Parts.of(g, LAUNCHER).magazine(), g.magazine + " rockets");
        }
    }

    /** Of the guns one finds, no make of a part is seldom, and hardly two of a type and a room are of the same parts. */
    @Test
    void theGunsOneFindsLookDifferent() {
        Random r = new Random(6);
        for (int room : new int[]{2, 8, 16}) {
            Set<Parts> seen = new HashSet<>();
            int[][] of = new int[5][3];
            int all = 400;
            for (int i = 0; i < all; i++) {
                Gun g = Gun.find(r, room, Gun.Kind.MACHINE_GUN);
                Parts p = Parts.of(g, MOST);
                seen.add(p);
                int[] which = {p.frame(), p.barrel(), p.stock(), p.magazine(), p.sights()};
                for (int j = 0; j < 5; j++) of[j][which[j]]++;
            }
            for (int j = 0; j < 5; j++) for (int v = 0; v < MOST[j]; v++) assertTrue(of[j][v] > all / 12, "room " + room + ", part " + j + ": " + Arrays.toString(of[j]));
            assertTrue(seen.size() > 60, "room " + room + ": " + seen.size() + " different ones");
        }
    }
}
