package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What the four kinds of ammo do to monsters and to their overshields. */
class ElementsTest {

    private static final int RATE = Motion.RATE;

    @Test
    void fireDoesAsMuchAgainOverThreeSeconds() {
        Yard y = new Yard(0, 1);
        Monster m = y.post(Monster.Kind.ZOMBIE, -9, 0, 14, 200);
        assertEquals(0, m.hit(20, Ammo.FIRE, true, false, 0, 1, y.seat(0)));
        assertEquals(180, m.health, 1e-9);
        y.tick(1);
        assertTrue(Monster.burns(m.is()));
        y.tick(3 * RATE / 2);
        assertEquals(170, m.health, 0.3);
        y.tick(3 * RATE / 2);
        assertEquals(160, m.health, 1e-6);
        assertFalse(Monster.burns(m.is()));
        // two at once: as much as both of them; and half as much again when it was boosted
        m.hit(20, Ammo.FIRE, true, false, 0, 1, y.seat(0));
        y.tick(RATE);
        m.hit(20, Ammo.FIRE, true, true, 0, 1, y.seat(0));
        y.tick(3 * RATE);
        assertEquals(160 - 40 - 20 - 30, m.health, 1e-6);
        // one that does not take hold
        m.hit(20, Ammo.FIRE, false, false, 0, 1, y.seat(0));
        y.tick(3 * RATE);
        assertEquals(50, m.health, 1e-6);
    }

    @Test
    void whatBurnsToTheEndIsTheirsWhoLitIt() {
        Yard y = new Yard(3, 2);
        Monster m = y.post(Monster.Kind.ZOMBIE, -9, 0, 14, 30);
        m.hit(20, Ammo.FIRE, true, false, 0, 1, y.seat(1));
        y.tick(2 * RATE);
        assertEquals(Monster.DOWN, m.state);
        assertEquals(1, y.heroes[1].kills);
        assertEquals(0, y.heroes[0].kills);
        assertEquals(12, y.heroes[1].score);
        // and if they have left meanwhile, everyone still has what was on it
        Monster o = y.post(Monster.Kind.ZOMBIE, -9, 0, 14, 30);
        o.hit(20, Ammo.FIRE, true, false, 0, 1, y.seat(1));
        int had = y.body(0).all();
        y.arena.leave(1);
        y.tick(2 * RATE);
        assertEquals(Monster.DOWN, o.state);
        assertTrue(y.body(0).all() > had);
    }

    @Test
    void anOvershieldDoesNotBurnAndElectricAmmoStripsIt() {
        Yard y = new Yard(0, 1);
        Monster m = y.post(Monster.Kind.GHOST, -9, 0, 14, 100);
        m.shield = m.shields = 45;
        assertEquals(1, Monster.shield(m.is()));
        assertEquals(Monster.SHIELD_HIT, m.hit(20, Ammo.FIRE, true, false, 0, 1, null));
        assertEquals(25, m.shield, 1e-9);
        assertEquals(100, m.health);
        assertFalse(Monster.burns(m.is()));
        // what is left over goes through, and that burns
        assertEquals(Monster.SHIELD_HIT | Monster.SHIELD_GONE, m.hit(35, Ammo.FIRE, true, false, 0, 1, null));
        assertEquals(0, m.shield);
        assertEquals(90, m.health, 1e-9);
        y.tick(3 * RATE);
        assertEquals(80, m.health, 1e-6);

        m.shield = 45;
        assertEquals(Monster.SHIELD_HIT, m.hit(10, Ammo.ELECTRIC, true, false, 0, 1, null));
        assertEquals(20, m.shield, 1e-9);
        assertEquals(Monster.SHIELD_HIT | Monster.SHIELD_GONE, m.hit(10, Ammo.ELECTRIC, true, false, 0, 1, null));
        assertEquals(78, m.health, 1e-9, "eight of the ten were for the overshield");
        // (boosted: more still)
        m.shield = 45;
        m.hit(10, Ammo.ELECTRIC, true, true, 0, 1, null);
        assertEquals(45 - 37.5, m.shield, 1e-9);
        // to a body it is like any other
        m.shield = 0;
        assertEquals(0, m.hit(10, Ammo.ELECTRIC, true, true, 0, 1, null));
        assertEquals(68, m.health, 1e-9);
    }

    /** How far a zombie gets in a second and a half, straight at somebody. */
    private static double walks(java.util.function.Consumer<Monster> cold) {
        Yard y = new Yard(0, 1);
        Monster m = y.arena.add(Monster.Kind.ZOMBIE, -9, 0, 14);
        m.state = Monster.WALK;
        y.tick(RATE);
        cold.accept(m);
        y.tick(30);
        double from = m.z;
        y.tick(3 * RATE / 2);
        return from - m.z;
    }

    @Test
    void iceSlowsThemAndAGrenadeFreezesThem() {
        double whole = walks(m -> {});
        assertTrue(whole > 3, "went " + whole + " m");
        assertEquals(0.6, walks(m -> m.hit(0.01, Ammo.ICE, true, false, 0, 0, null)) / whole, 0.04);
        assertEquals(0.4, walks(m -> m.hit(0.01, Ammo.ICE, true, true, 0, 0, null)) / whole, 0.04);
        assertEquals(1, walks(m -> m.hit(0.01, Ammo.ICE, false, false, 0, 0, null)) / whole, 0.04);
        assertEquals(0, walks(m -> m.freezes(4 * RATE)), 0.01);
        Yard y = new Yard(0, 1);
        Monster m = y.arena.add(Monster.Kind.ZOMBIE, -9, 0, 14);
        m.state = Monster.WALK;
        m.freezes(4 * RATE);
        assertEquals(3, Monster.cold(m.is()));
        y.tick(4 * RATE);
        assertEquals(1, Monster.cold(m.is()), "slow for a while after that");
        y.tick(3 * RATE);
        assertEquals(0, Monster.cold(m.is()));
    }

    /** Ticks from when it lifts its arm until its strike comes down on somebody. */
    private static int strikes(boolean cold) {
        Yard y = new Yard(1, 1);
        Monster m = y.arena.add(Monster.Kind.ZOMBIE, -9, 0, 1.2);
        m.state = Monster.WALK;
        m.wait = 0;
        for (int t = 0; m.state != Monster.STRIKE; t++) {
            assertTrue(t < 60);
            y.tick(1);
        }
        if (cold) m.slows(3 * RATE, false);
        int t = 0;
        while (y.heroes[0].hurts == 0) {
            assertTrue(t++ < 90);
            y.tick(1);
        }
        return t;
    }

    @Test
    void whatIsColdStrikesLaterToo() {
        assertEquals(1 / 0.6, strikes(true) / (double) strikes(false), 0.15);
    }

    @Test
    void kineticAmmoKnocksThemBackAndTheOthersHardlyDo() {
        double[] back = new double[Ammo.KINDS];
        for (Ammo a : Ammo.values()) {
            Yard y = new Yard(0, 1);
            Monster m = y.post(Monster.Kind.ZOMBIE, -9, 0, 14, 100);
            m.hit(40, a, false, false, 0, 1, null);
            y.tick(RATE);
            back[a.ordinal()] = m.z - 14;
        }
        assertEquals(1.2, back[0], 0.1);
        for (int i = 1; i < back.length; i++) assertEquals(back[0] * Ammo.SOFT, back[i], 0.02);
    }

    @Test
    void aStrawManIsOneWithAnOvershield() {
        Arena a = new Arena(1, 0, Layout.of(Site.GATEHOUSE), -1, false, 1);
        int with = 0;
        for (Monster m : a.monsters()) if (m.shield > 0) with++;
        assertEquals(1, with);
        assertTrue(a.monsters().size() > 2);
        // it is whole again a while after the last shot
        Monster m = a.monsters().stream().filter(o -> o.shield > 0).findFirst().orElseThrow();
        double whole = m.shield;
        m.hit(20, Ammo.KINETIC, false, false, 0, 0, null);
        for (int i = 0; i < 3 * RATE; i++) a.tick();
        assertEquals(whole - 20, m.shield, 1e-9);
        for (int i = 0; i < 2 * RATE; i++) a.tick();
        assertEquals(whole, m.shield, 1e-9);
    }

    @Test
    void fromRoomSixSomeGhostsComeWithAnOvershield() {
        for (int room : new int[]{5, 6, 12}) {
            int ghosts = 0, shielded = 0;
            for (int seed = 0; seed < 12; seed++) {
                Arena a = new Arena(1, room, Layout.of(new Site(Site.Size.HALL, 11, false)), -1, false, seed);
                a.join(new Hero(0, "Ann", new Stash(), Pretend.guest(w -> {})));
                a.received(0, ArenaTest.packet(new Keys(), 0));
                Random n = new Random(seed);
                for (int t = 0; t < 900; t++) {
                    a.tick();
                    a.seat(0).hero.health = Hero.FULL;
                    for (Monster m : a.monsters()) {
                        if (!m.fights() || m.state == Monster.RISE) continue;
                        if (m.kind == Monster.Kind.GHOST) {
                            ghosts++;
                            if (m.shields > 0) {
                                shielded++;
                                assertEquals(Monster.SHIELDED_DANGER, m.danger);
                                assertEquals(45 * m.whole / 36, m.shields, 1e-6);
                            }
                        }
                        m.hit(1e6, Ammo.of(n.nextInt(4)), false, false, 0, 0, null);
                    }
                }
            }
            assertTrue(ghosts > 40, ghosts + " ghosts");
            if (room < Monster.SHIELDS_FROM) assertEquals(0, shielded);
            else assertEquals(Monster.SHIELDED, shielded / (double) ghosts, 0.13);
        }
    }
}
