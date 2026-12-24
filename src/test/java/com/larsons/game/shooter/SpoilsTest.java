package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** What falls when a monster does, what lies about, and who gets it. */
class SpoilsTest {

    private static final int RATE = Motion.RATE;

    /** So many zombies fall in room {@code number} of {@code players}; {ammo of each kind, coins, guns, items}, all that everyone got. */
    private static double[] fall(int number, int players, int plenty, int n) {
        Yard y = new Yard(number, players, plenty, 4);
        double[] got = new double[7];
        for (int i = 0; i < n; i++) {
            Monster m = y.arena.add(Monster.Kind.ZOMBIE, -9, 0, 12);
            int[] had = new int[Ammo.KINDS];
            for (int p = 0; p < players; p++) {
                java.util.Arrays.fill(y.body(p).ammo, 0);
                y.heroes[p].coins = 0;
            }
            y.arena.burnt(m, y.seat(0), 1, true);
            m.kind = null;
            for (int p = 0; p < players; p++) {
                for (int k = 0; k < had.length; k++) got[k] += y.body(p).ammo[k];
                got[4] += y.heroes[p].coins;
            }
            for (Loot l : y.lying()) got[l.gun() != null ? 5 : 6]++;
            java.util.Arrays.fill(y.arena.loot(), null);
        }
        return got;
    }

    @Test
    void everyoneGetsAmmoAndCoinsTheMomentItFalls() {
        int n = 4000;
        double[] one = fall(1, 1, -1, n), four = fall(1, 4, -1, n), late = fall(11, 1, -1, n);
        for (double[] g : new double[][]{one, late}) {
            double all = g[0] + g[1] + g[2] + g[3];
            assertEquals(0.4, g[0] / all, 0.03, "kinetic");
            for (int k = 1; k < 4; k++) assertEquals(0.2, g[k] / all, 0.03, Ammo.of(k).label);
        }
        assertEquals(26, (one[0] + one[1] + one[2] + one[3]) / n, 0.8);
        assertEquals(26 * 1.5, (late[0] + late[1] + late[2] + late[3]) / n, 1.2);
        assertEquals(4, one[4] / n, 0.1);
        assertEquals(4 * 1.6, late[4] / n, 0.15);
        // four share what one had, and a little more
        assertEquals(26 * 1.18, (four[0] + four[1] + four[2] + four[3]) / n, 0.8);
        assertEquals(4, four[4] / n, 0.15);
        for (double[] g : new double[][]{one, four, late}) {
            assertEquals(0.035, g[5] / n, 0.01);
            assertEquals(0.10, g[6] / n, 0.015);
        }
    }

    @Test
    void behindADoorThereIsTwiceAsMuchOfWhatItSays() {
        int n = 3000;
        double[] plain = fall(3, 1, -1, n);
        for (int more : new int[]{Door.GUNS, Door.AMMO, Door.COINS, Door.ITEMS}) {
            double[] g = fall(3, 1, more, n), a = {plain[0] + plain[1] + plain[2] + plain[3], plain[4], plain[5], plain[6]}, b = {g[0] + g[1] + g[2] + g[3], g[4], g[5], g[6]};
            int which = more == Door.AMMO ? 0 : more == Door.COINS ? 1 : more == Door.GUNS ? 2 : 3;
            for (int i = 0; i < 4; i++) assertEquals(i == which ? 2 : 1, b[i] / a[i], i < 2 ? 0.05 : 0.45, "door " + more + ", " + i);
        }
    }

    @Test
    void everyItemTurnsUpAndHealthMostOfAll() {
        int[] n = new int[Item.KINDS];
        java.util.Random random = new java.util.Random(5);
        for (int i = 0; i < 10000; i++) n[Arena.item(random).ordinal()]++;
        for (Item i : Item.values()) {
            assertTrue(n[i.ordinal()] > 350, i + ": " + n[i.ordinal()]);
            if (i != Item.HEALTH) assertTrue(n[i.ordinal()] < n[Item.HEALTH.ordinal()] * 0.75, i.label);
        }
    }

    @Test
    void anItemGoesIntoTheBagOfWhoeverWalksOverItUntilThatIsFull() {
        Yard y = new Yard(1, 2);
        Body b = y.body(0);
        for (int i = 0; i < 4; i++) y.arena.put(Loot.item(b.x + 0.2 * i, b.y, b.z, Item.FIRE));
        y.tick(1);
        assertEquals(Slot.of(Item.FIRE, 3), b.bag[0]);
        assertEquals(Slot.of(Item.FIRE, 1), b.bag[1]);
        assertTrue(y.lying().isEmpty());
        for (int i = 0; i < Hands.SLOTS; i++) b.bag[i] = Slot.of(Item.SPEED, i == 4 ? 2 : 3);
        y.arena.put(Loot.item(b.x, b.y, b.z, Item.ICE));
        y.arena.put(Loot.item(b.x, b.y, b.z, Item.SPEED));
        y.arena.put(Loot.item(b.x, b.y, b.z, Item.SPEED));
        y.tick(5);
        assertEquals(3, b.bag[4].count());
        assertEquals(2, y.lying().size());
        // the other one has room for it
        y.body(1).stand(b.x + 0.5, b.y, b.z, 0);
        y.tick(2);
        assertTrue(y.lying().isEmpty());
        assertEquals(Slot.of(Item.ICE, 1), y.body(1).bag[0]);
        assertEquals(Slot.of(Item.SPEED, 1), y.body(1).bag[1]);
        // whoever lies on the ground picks up nothing
        y.seat(1).state = Arena.DOWN;
        y.arena.put(Loot.item(b.x, b.y, b.z, Item.ICE));
        y.tick(3);
        assertEquals(1, y.lying().size());
    }

    @Test
    void healthMendsAtOnceAndAShieldTakesTheNextHits() {
        Yard y = new Yard(1, 1);
        Body b = y.body(0);
        Hero h = y.heroes[0];
        h.health = 25;
        y.seat(0).hurtAt = y.arena.now();             // (so that it does not mend meanwhile)
        b.bag[0] = Slot.of(Item.HEALTH, 2);
        b.bag[1] = Slot.of(Item.SHIELD, 1);
        y.once(0, k -> k.ask = Keys.USE_SLOT);
        y.tick(Hands.USES - Hands.WORKS - 1);
        assertEquals(25, h.health);
        y.tick(1);
        assertEquals(85, h.health);
        y.tick(20);
        y.once(0, k -> k.ask = Keys.USE_SLOT);
        y.tick(40);
        assertEquals(Hero.FULL, h.health);
        assertNull(b.bag[0]);
        y.once(0, k -> k.ask = Keys.USE_SLOT + 1);
        y.tick(40);
        assertEquals(75, h.shield);
        // bitten: the shield takes it, until it is used up
        Monster m = y.arena.add(Monster.Kind.ZOMBIE, b.x, 0, b.z + 1.2);
        m.state = Monster.WALK;
        m.strike = 50;
        int hurts = 0;
        for (int t = 0; t < 10 * RATE && h.hurts < 2; t++) {
            y.tick(1);
            if (h.hurts == hurts) continue;
            hurts = h.hurts;
            assertEquals(hurts == 1 ? 25 : 0, h.shield);
            assertEquals(hurts == 1 ? 100 : 75, h.health);
        }
        assertEquals(2, hurts);
    }

    private static int on(Yard y, Loot l) {
        for (int i = 0; i < Arena.THINGS; i++) if (y.arena.loot()[i] == l) return Arena.LOOT + i;
        throw new AssertionError("it does not lie there");
    }

    /** Player 0 takes what lies there, with this button. */
    private static void take(Yard y, Loot l, int button) {
        int on = on(y, l);
        y.once(0, k -> {
            k.on = on;
            k.buttons = button;
        });
        y.tick(1);
    }

    @Test
    void aGunGoesIntoAnEmptyHandOrIntoTheBagOrTakesTheOnesPlace() {
        Yard y = new Yard(1, 1);
        Body b = y.body(0);
        Gun[] g = new Gun[5];
        Loot[] l = new Loot[5];
        for (int i = 0; i < 5; i++) {
            g[i] = Gun.even(Gun.Kind.values()[i + 1], 0.3 + 0.1 * i);
            y.arena.put(l[i] = Loot.of(b.x + 1.3, b.y, b.z + 0.1 * i, Slot.of(g[i], 4 + i, Ammo.of(i % 4))));
        }
        y.tick(60);
        assertEquals(5, y.lying().size(), "guns wait for somebody to take them");
        take(y, l[0], Keys.USE);
        take(y, l[1], Keys.USE);
        assertEquals(g[0], b.guns[1]);
        assertEquals(g[1], b.guns[2]);
        assertEquals(5, b.loaded[2]);
        assertEquals(Ammo.FIRE, b.loads[2]);
        assertEquals(0, b.gun, "what they have in hand stays in hand");
        // into the bag
        take(y, l[2], Keys.STOW);
        assertEquals(Slot.of(g[2], 6, Ammo.ICE), b.bag[0]);
        // no hand is free: it takes the place of the one that is up, which stays there
        b.loaded[0] = 3;
        take(y, l[3], Keys.USE);
        assertEquals(g[3], b.held());
        assertEquals(7, b.loaded[0]);
        assertTrue(b.change > 0);
        Loot left = y.lying().stream().filter(o -> o.gun() == Gun.BASIC).findFirst().orElseThrow();
        assertEquals(3, left.loaded());
        assertEquals(l[3].x(), left.x());
        // pressed again before their computer has heard of it: that does not bring the old one back
        int was = on(y, l[4]);
        for (int i = 0; i < Arena.THINGS; i++) {
            int on = Arena.LOOT + i;
            if (on == was || y.arena.loot()[i] == left) continue;
            y.once(0, k -> {
                k.on = on;
                k.buttons = Keys.USE;
            });
            y.tick(1);
        }
        assertEquals(g[3], b.held());
        // the bag is full
        for (int i = 0; i < Hands.SLOTS; i++) b.bag[i] = Slot.of(Item.SPEED, 1);
        take(y, l[4], Keys.STOW);
        on(y, l[4]);
        assertEquals(2, y.lying().size());
    }

    @Test
    void whatOneLaysDownIsForTheOthers() {
        Yard y = new Yard(1, 2);
        Body b = y.body(0);
        b.bag[2] = Slot.of(Item.BLAST, 3);
        y.once(0, k -> k.ask = Keys.DROP_SLOT + 2);
        assertEquals(1, y.lying().size());
        Loot l = y.lying().get(0);
        assertEquals(Item.BLAST, l.item());
        assertEquals(2, b.bag[2].count());
        assertEquals(1.9, Math.hypot(l.x() - b.x, l.z() - b.z), 0.8, "in front of them");
        // whoever laid it there does not have it back at once
        b.stand(l.x(), l.y(), l.z(), 0);
        y.tick(RATE);
        assertEquals(1, y.lying().size());
        y.body(1).stand(l.x() + 0.5, l.y(), l.z(), 0);
        y.tick(1);
        assertEquals(Slot.of(Item.BLAST, 1), y.body(1).bag[0]);
        // but after a while they do
        y.body(1).stand(9, 0, 9, 0);
        y.once(0, k -> k.ask = Keys.DROP_SLOT + 2);
        l = y.lying().get(0);
        b.stand(l.x(), l.y(), l.z(), 0);
        y.tick(3 * RATE + 2);
        assertEquals(2, b.bag[2].count());
        assertTrue(y.lying().isEmpty());
        // a gun with what is in it
        Gun smg = Gun.even(Gun.Kind.SMG, 0.6);
        b.hold(1, Slot.of(smg, 9, Ammo.ICE));
        y.once(0, k -> k.ask = Keys.DROP_GUN + 1);
        l = y.lying().get(0);
        assertEquals(smg, l.gun());
        assertEquals(9, l.loaded());
        assertEquals(Ammo.ICE, l.loads());
        assertNull(b.guns[1]);
    }

    @Test
    void whenThereIsNoRoomLeftWhatIsWorthLeastGoes() {
        Yard y = new Yard(1, 1);
        for (int i = 0; i < Arena.THINGS; i++) y.arena.put(Loot.gun(9 + i * 0.1, 0, 9, Gun.even(Gun.Kind.SMG, 0.5 + 0.005 * i)));
        assertEquals(Arena.THINGS, y.lying().size());
        Gun white = Gun.even(Gun.Kind.PISTOL, 1);
        y.arena.put(Loot.gun(3, 0, 3, white));
        assertEquals(Arena.THINGS, y.lying().size());
        assertTrue(y.lying().stream().anyMatch(l -> l.gun() == white));
        assertTrue(y.lying().stream().noneMatch(l -> l.gun().bright() < 0.5 + 0.0024));
    }
}
