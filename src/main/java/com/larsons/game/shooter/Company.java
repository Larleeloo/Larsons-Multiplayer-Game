package com.larsons.game.shooter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Who comes into a room together. There is always a crowd of the plain dead and of ghosts; besides them each room has two or three kinds of its own, so
 * that one room is full of hounds and another of riflemen. Whoever turns up for the first time in a run is one of those. The more dangerous ones come later.
 */
final class Company {

    private Company() {}

    /** So much of a room's danger is the crowd, in the first rooms and at the least, and how much less of it with each. */
    private static final double CROWD = 1, CROWD_LEAST = 0.42, CROWD_LESS = 0.085;
    /** How often those of the crowd come, against each other: zombies, ghosts, crawlers. */
    private static final double[] PLAIN = {1, 0.42, 0.5};
    /** Those of whom a few are enough, and how many of a kind there are at most, for each player and so many rooms. */
    private static final double RARE = 3;

    /** Them all, in the order in which they come, for room {@code number}: as many as {@code danger} is worth. */
    static List<Monster.Kind> pick(Random n, int number, double danger) {
        List<Monster.Kind> own = own(n, number), all = new ArrayList<>();
        double crowd = own.isEmpty() ? 1 : Math.max(CROWD_LEAST, CROWD - CROWD_LESS * number), plain = danger * crowd, rest = danger - plain;
        for (int i = 0, passed = 0; rest > 0.5 && passed < own.size(); i++) {
            Monster.Kind k = own.get(i % own.size());
            // (one that is too much for what is left is let go by)
            if (k.danger > rest + 0.8 || k.danger > RARE && all.contains(k) && n.nextInt(3) != 0) {
                passed++;
                continue;
            }
            passed = 0;
            all.add(k);
            rest -= k.danger;
        }
        Collections.shuffle(all, n);
        // (what is worst does not come first)
        all.sort((a, b) -> Boolean.compare(a.danger > RARE, b.danger > RARE));
        List<Monster.Kind> many = new ArrayList<>();
        for (double left = plain + Math.max(0, rest); left > 0.4; ) {
            Monster.Kind k = plain(n, number);
            many.add(k);
            left -= k.danger;
        }
        // the two mixed: the first few are of the crowd
        List<Monster.Kind> out = new ArrayList<>();
        int both = all.size() + many.size(), a = 0, b = 0;
        while (a < all.size() || b < many.size()) {
            boolean one = b == many.size() || a < all.size() && (a + 0.85) * many.size() < (b + 0.5) * all.size() && out.size() >= Math.min(3, both / 5);
            out.add(one ? all.get(a++) : many.get(b++));
        }
        return out;
    }

    private static Monster.Kind plain(Random n, int number) {
        double pick = n.nextDouble() * (PLAIN[0] + PLAIN[1] + (number >= Monster.Kind.CRAWLER.from ? PLAIN[2] : 0));
        return pick < PLAIN[0] ? Monster.Kind.ZOMBIE : pick < PLAIN[0] + PLAIN[1] ? Monster.Kind.GHOST : Monster.Kind.CRAWLER;
    }

    /** The kinds that this room has besides the crowd. */
    private static List<Monster.Kind> own(Random n, int number) {
        List<Monster.Kind> there = new ArrayList<>(), out = new ArrayList<>();
        for (Monster.Kind k : Monster.Kind.values()) {
            if (k.from == 0 || k.from > number || k == Monster.Kind.ZOMBIE || k == Monster.Kind.GHOST || k == Monster.Kind.CRAWLER && number != k.from) continue;
            // (those that are new come for certain)
            if (k.from == number) out.add(k);
            else there.add(k);
        }
        Collections.shuffle(there, n);
        int most = number < 5 ? 2 : number < 12 ? 3 : 3 + n.nextInt(2);
        for (Monster.Kind k : there) if (out.size() < most) out.add(k);
        return out;
    }
}
