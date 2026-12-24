package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** What a player does with what they carry besides shooting: four kinds of ammo, the bag, powerups, and what happens to them. */
class PocketsTest {

    private static final int RATE = Motion.RATE;

    /** Stands still and asks for {@code ask} for one tick, then for nothing. */
    private static Course asks(Course c, int ask, int ticks) {
        return c.run(1 + ticks, t -> {
            Keys k = Course.keys(0, 0, 0, 0);
            k.gun = c.body.gun;
            k.ask = t == 0 ? ask : 0;
            return k;
        });
    }

    private static int all(Body b) {
        int n = b.all();
        for (int i = 0; i < Hands.GUNS; i++) if (b.guns[i] != null) n += b.loaded[i] * b.guns[i].kind.ammo;
        return n;
    }

    @Test
    void anotherKindOfAmmoCostsNothingAndWinsNothing() {
        Course c = new Course(0, 0, 0).with(Gun.even(Gun.Kind.SMG, 0.5));
        Body b = c.body;
        b.creep = Hands.NEVER;
        int shot = Gun.Kind.SMG.ammo;
        b.ammo[1] = 10 * shot;
        b.ammo[2] = shot - 1;
        int before = all(b), full = b.loaded[0];
        asks(c, Keys.LOAD + Ammo.FIRE.ordinal(), 0);
        assertEquals(Ammo.FIRE, b.loads());
        assertEquals(10, b.loaded[0], "as many shots as there is fire for");
        assertEquals(0, b.ammo[1]);
        assertEquals(Hands.START + full * shot, b.ammo[0]);
        assertEquals(before, all(b));
        // (a moment without a shot, and then it fires that)
        c.run(Hands.LOADS - 1, 0, 0, 0, Keys.FIRE);
        assertEquals(0, b.shots);
        c.run(3, 0, 0, 0, Keys.FIRE);
        assertTrue(b.shots > 0);
        // there is not enough ice for one shot: nothing happens
        asks(c, Keys.LOAD + Ammo.ICE.ordinal(), 2);
        assertEquals(Ammo.FIRE, b.loads());
        // back again: nothing is lost
        int shots = b.shots;
        asks(c, Keys.LOAD, 2);
        assertEquals(Ammo.KINETIC, b.loads());
        assertEquals(before - shots * shot, all(b));
        // asked twice without a tick between: once
        asks(c, Keys.LOAD + 1, 0);
        c.run(5, t -> {
            Keys k = Course.keys(0, 0, 0, 0);
            k.ask = Keys.LOAD;
            return k;
        });
        assertEquals(Ammo.KINETIC, b.loads());
        assertEquals(before - shots * shot, all(b));
    }

    @Test
    void anEmptyGunGoesOverToWhateverThereIsMostOf() {
        Course c = new Course(0, 0, 0).with(Gun.even(Gun.Kind.SHOTGUN, 0.5));
        Body b = c.body;
        b.creep = Hands.NEVER;
        b.ammo[0] = 10;
        b.ammo[2] = 70;
        b.ammo[3] = 90;
        b.loaded[0] = 0;
        c.run(b.held().reloads() + 3, 0, 0, 0, 0);
        assertEquals(Ammo.ELECTRIC, b.loads());
        assertEquals(4, b.loaded[0]);
        assertEquals(10, b.ammo[3]);
        // and with nothing at all it stays as it is
        java.util.Arrays.fill(b.ammo, 0);
        b.loaded[0] = 0;
        c.run(200, 0, 0, 0, Keys.RELOAD);
        assertEquals(0, b.loaded[0]);
        assertEquals(0, b.reload);
    }

    @Test
    void whoCarriesOnlyALauncherFindsEnoughForARocket() {
        Course c = new Course(0, 0, 0).with(Gun.even(Gun.Kind.ROCKET, 0.5));
        Body b = c.body;
        b.loaded[0] = 0;
        b.ammo[0] = 80;
        c.run(5 * RATE + b.held().reloads(), 0, 0, 0, 0);
        assertEquals(1, b.loaded[0]);
        int launched = b.launched;
        c.run(3, 0, 0, 0, Keys.FIRE);
        assertEquals(launched + 1, b.launched);
    }

    @Test
    void aPowerupTakesAMomentAndWorksForAsLongAsItSays() {
        for (Item i : Item.values()) {
            if (i.grenade()) continue;
            Course c = new Course(0, 0, 0);
            Body b = c.body;
            b.bag[4] = Slot.of(i, 2);
            asks(c, Keys.USE_SLOT + 4, 0);
            assertEquals(i, b.using());
            Item[] used = {null};
            c.run(Hands.USES - Hands.WORKS, t -> {
                if (b.used != null) used[0] = b.used;
                assertEquals(2, b.bag[4].count());
                return Course.keys(0, 0, 0, Keys.FIRE);
            });
            assertEquals(i, b.used);
            assertEquals(Slot.of(i, 1), b.bag[4]);
            assertEquals(0, b.shots, "not while their hands are full");
            c.run(Hands.WORKS + 2, 0, 0, 0, Keys.FIRE);
            assertEquals(1, b.shots);
            if (i.lasts == 0) continue;
            assertTrue(b.has(i));
            c.run(i.lasts - Hands.WORKS - 4, 0, 0, 0, 0);
            assertTrue(b.has(i));
            c.run(3, 0, 0, 0, 0);
            assertFalse(b.has(i));
            // two of them: longer, but not for ever
            b.bag[0] = Slot.of(i, 3);
            for (int k = 0; k < 3; k++) asks(c, Keys.USE_SLOT, Hands.USES + 1);
            assertTrue(b.boosts[i.ordinal()] > i.lasts && b.boosts[i.ordinal()] <= 60 * RATE);
            assertNull(b.bag[0]);
        }
    }

    @Test
    void whatIsBrokenOffIsNotUsedUp() {
        Course c = new Course(0, 0, 0);
        Body b = c.body;
        b.hold(1, Slot.of(Gun.even(Gun.Kind.SMG, 0.5), 5, Ammo.ICE));
        b.bag[0] = Slot.of(Item.DAMAGE, 1);
        asks(c, Keys.USE_SLOT, 5);
        c.run(1, 0, 0, 0, Keys.SHOVE);
        assertEquals(0, b.uses);
        c.run(Hands.USES, 0, 0, 0, 0);
        assertEquals(Slot.of(Item.DAMAGE, 1), b.bag[0]);
        // a change of guns too
        asks(c, Keys.USE_SLOT, 5);
        c.run(40, t -> {
            Keys k = Course.keys(0, 0, 0, 0);
            k.gun = 1;
            return k;
        });
        assertEquals(1, b.gun);
        assertEquals(Slot.of(Item.DAMAGE, 1), b.bag[0]);
        // asked for while the gun is still coming up: as soon as it is, if that is soon
        b.change = 10;
        asks(c, Keys.USE_SLOT, 12);
        assertEquals(Item.DAMAGE, b.using());
        c.run(Hands.USES, t -> {
            Keys k = Course.keys(0, 0, 0, 0);
            k.gun = 1;
            return k;
        });
        assertTrue(b.has(Item.DAMAGE));
        assertNull(b.bag[0]);
    }

    @Test
    void powerupsMakeOneFasterJumpHigherAndReloadSooner() {
        Course c = new Course(0, 0, 0);
        c.run(60, 0, 1, 0, Keys.SPRINT);
        double plain = c.body.speed();
        c.body.boosts[Item.SPEED.ordinal()] = 999;
        c.run(30, 0, 1, 0, Keys.SPRINT);
        assertEquals(1.3, c.body.speed() / plain, 0.01);

        double[] high = new double[2];
        int[] dashes = new int[2];
        for (int i = 0; i < 2; i++) {
            c = new Course(0, 0, 0);
            if (i == 1) c.body.boosts[Item.JUMP.ordinal()] = 999;
            c.run(3, 0, 0, 0, 0).run(20, 0, 0, 0, Keys.JUMP);
            for (int k = 0; k < 40; k++) {
                c.run(1, 0, 0, 0, 0);
                high[i] = c.highest;
            }
            c = new Course(0, 0, 0);
            if (i == 1) c.body.boosts[Item.JUMP.ordinal()] = 999;
            Body b = c.body;
            // (pressing it again and again for as long as they are in the air)
            c.run(3, 0, 0, 0, 0).run(4, 0, 0, 0, Keys.JUMP);
            boolean was = false;
            for (int t = 0; !b.ground; t++) {
                c.run(1, 0, 0, 0, t % 4 == 1 ? Keys.JUMP : 0);
                if (b.dash > 0 && !was) dashes[i]++;
                was = b.dash > 0;
            }
        }
        assertEquals(2, high[1] / high[0], 0.05);
        assertEquals(1, dashes[0]);
        assertEquals(2, dashes[1]);

        int[] took = new int[2];
        for (int i = 0; i < 2; i++) {
            c = new Course(0, 0, 0);
            if (i == 1) c.body.boosts[Item.RELOAD.ordinal()] = 999;
            c.body.loaded[0] = 1;
            c.run(1, 0, 0, 0, Keys.RELOAD);
            while (c.body.reload > 0) {
                c.run(1, 0, 0, 0, 0);
                took[i]++;
            }
        }
        assertEquals(took[0] / 2.0, took[1], 1);
    }

    @Test
    void gunsGoIntoTheBagAndComeOutOfItAndTheLastOneStays() {
        Course c = new Course(0, 0, 0);
        Body b = c.body;
        Gun smg = Gun.even(Gun.Kind.SMG, 0.6);
        asks(c, Keys.STOW_GUN, 0);
        assertEquals(Gun.BASIC, b.guns[0], "their only one");
        b.hold(2, Slot.of(smg, 7, Ammo.FIRE));
        asks(c, Keys.STOW_GUN + 2, 0);
        assertNull(b.guns[2]);
        assertEquals(Slot.of(smg, 7, Ammo.FIRE), b.bag[0]);
        // out again, into an empty hand
        asks(c, Keys.USE_SLOT, 0);
        assertNull(b.bag[0]);
        assertEquals(smg, b.guns[1]);
        assertEquals(7, b.loaded[1]);
        assertEquals(Ammo.FIRE, b.loads[1]);
        assertEquals(0, b.gun);
        // the one in hand is put away: the next one comes up
        asks(c, Keys.STOW_GUN, 0);
        assertEquals(1, b.gun);
        assertEquals(smg, b.held());
        assertTrue(b.change > 0);
        assertEquals(Slot.of(Gun.BASIC, Gun.BASIC.magazine, Ammo.KINETIC), b.bag[0]);
        // with all three hands full it changes places with the one that is up
        b.hold(0, Slot.of(Gun.even(Gun.Kind.LMG, 0.4), 3, Ammo.ICE));
        b.hold(2, Slot.of(Gun.even(Gun.Kind.PISTOL, 0.4), 3, Ammo.ICE));
        c.run(80, t -> {
            Keys k = Course.keys(0, 0, 0, 0);
            k.gun = 1;
            return k;
        });
        asks(c, Keys.USE_SLOT, 0);
        assertEquals(Gun.BASIC, b.held());
        assertEquals(Slot.of(smg, 7, Ammo.FIRE), b.bag[0]);
        // laid down
        asks(c, Keys.DROP_SLOT, 0);
        assertEquals(Slot.of(smg, 7, Ammo.FIRE), b.dropped);
        assertNull(b.bag[0]);
        asks(c, Keys.DROP_GUN + 2, 0);
        assertEquals(Gun.Kind.PISTOL, b.dropped.gun().kind);
        assertNull(b.guns[2]);
        // of a stack one at a time, and with the bag full a gun stays in the hand
        for (int i = 0; i < Hands.SLOTS; i++) b.bag[i] = Slot.of(Item.ICE, 3);
        asks(c, Keys.STOW_GUN, 0);
        assertNotNull(b.guns[0]);
        asks(c, Keys.DROP_SLOT + 3, 0);
        assertEquals(Slot.of(Item.ICE, 1), b.dropped);
        assertEquals(2, b.bag[3].count());
    }

    @Test
    void inTheGatehouseNothingIsUsedUp() {
        Course c = new Course(0, 0, 0);
        Body b = c.body;
        b.creep = Hands.FREE;
        b.bag[0] = Slot.of(Item.SPEED, 1);
        b.bag[1] = Slot.of(Item.BLAST, 2);
        // every kind of ammo, though they have none of it
        asks(c, Keys.LOAD + Ammo.ELECTRIC.ordinal(), 30);
        assertEquals(Ammo.ELECTRIC, b.loads());
        c.run(600, 0, 0, 0, Keys.FIRE);
        assertTrue(b.shots > 20);
        assertArrayEquals(new int[]{Hands.START, 0, 0, 0}, b.ammo);
        asks(c, Keys.USE_SLOT, Hands.USES);
        assertTrue(b.has(Item.SPEED));
        assertEquals(1, b.bag[0].count());
        asks(c, Keys.USE_SLOT + 1, Hands.THROWS - Hands.LEAVES);
        assertEquals(Item.BLAST, b.threw);
        assertEquals(2, b.bag[1].count());
        asks(c, Keys.DROP_SLOT, 0);
        assertNull(b.dropped);
        assertNotNull(b.bag[0]);
    }
}
