package com.larsons.game.shooter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A room with one or two players in it, straight on the host, with no line between: every tick they ask for one thing, and it is done. */
final class Yard {

    final Arena arena;
    final Hero[] heroes;
    private final int[] number;
    private final Keys[] keys;

    /** Room {@code number} of a run (0: the gatehouse), of the gatehouse's shape: out in the yard behind it. */
    Yard(int number, int players) {
        this(number, players, -1, 1);
    }

    Yard(int number, int players, int plenty, long seed) {
        arena = new Arena(1, number, Course.ROOM, plenty, false, seed);
        heroes = new Hero[players];
        this.number = new int[players];
        keys = new Keys[players];
        for (int i = 0; i < players; i++) {
            heroes[i] = new Hero(i, "Player " + i, new Stash(), Pretend.guest(w -> {}));
            arena.join(heroes[i]);
            keys[i] = new Keys();
        }
        // (nobody else than those who are put there)
        for (Monster m : arena.monsters()) m.kind = null;
        // (with no monsters of its own such a room is won as soon as it begins)
        tick(number == 0 ? 4 : 100);
        java.util.Arrays.fill(arena.loot(), null);
        for (int i = 0; i < players; i++) {
            body(i).stand(-9 + 3 * i, 0, 0, 0);
            heroes[i].score = 0;
        }
    }

    Body body(int i) {
        return arena.body(i);
    }

    Arena.Seat seat(int i) {
        return arena.seat(i);
    }

    /** Player {@code i} holds {@code g}, full of {@code loads}. */
    Body arm(int i, Gun g, Ammo loads) {
        body(i).hold(0, Slot.of(g, g.magazine, loads));
        body(i).gun = 0;
        return body(i);
    }

    /** What player {@code i} asks for from now on. */
    Keys keys(int i) {
        return keys[i];
    }

    Yard tick(int ticks) {
        for (int t = 0; t < ticks; t++) {
            for (int i = 0; i < heroes.length; i++) {
                if (arena.seat(i) == null) continue;
                keys[i].seen = arena.now() * Trail.TICK;
                arena.received(i, ArenaTest.packet(keys[i], number[i]++));
            }
            arena.tick();
        }
        return this;
    }

    /** For one tick player {@code i} asks for this as well. */
    Yard once(int i, Consumer<Keys> what) {
        Keys was = new Keys(keys[i]);
        what.accept(keys[i]);
        tick(1);
        keys[i] = was;
        return this;
    }

    /** One who stays where they are and does nothing, with so much health. */
    Monster post(Monster.Kind k, double x, double y, double z, double health) {
        Monster m = arena.add(k, x, y, z);
        m.health = m.whole = health;
        m.frozen = 1 << 28;
        m.state = Monster.WALK;
        return m;
    }

    /** All that lies there. */
    List<Loot> lying() {
        List<Loot> l = new ArrayList<>();
        for (Loot o : arena.loot()) if (o != null) l.add(o);
        return l;
    }
}
