package com.larsons.game.mp;

import com.larsons.game.g3d.world.Pieces;
import com.larsons.game.shooter.Gun;

/**
 * What a gun is put together from: which of its type's frames, barrels, stocks, magazines and sights. Its colour says what it does ({@link Gun}),
 * and its shape says it again: one that shoots straight has a long barrel, one that is soon up a light stock, one that holds much
 * a large magazine; its frame is of one make where it hits hard and of another where it is fast, and one looks over a notch on it, or
 * through a ring where it lies steady in the hand. So two guns of a type look as different as they are.
 */
record Parts(int frame, int barrel, int stock, int magazine, int sights) {

    /** What the workshop calls them ({@code looter_shooter/guns.py} in 3D-Modeling): each with the number of the variant after it, "barrel 2". */
    private static final String[] NAMES = {"frame", "barrel", "stock", "magazine", "sights"};
    /** Up to what share of its most a gun has the first of three variants, and the second; and the first of two. Mid-gray is a half. */
    private static final double LITTLE = 0.40, MIDDLING = 0.58, HALF = 0.52;

    /** Those of {@code g}, of whose type there are so many frames, barrels, stocks, magazines and sights. */
    static Parts of(Gun g, int... many) {
        double green = (g.share(Gun.Stat.ACCURACY) + g.share(Gun.Stat.KICK)) / 2;
        return new Parts(g.share(Gun.Stat.RATE) > g.share(Gun.Stat.DAMAGE) ? many[0] - 1 : 0, which(g.share(Gun.Stat.ACCURACY), many[1]), which(g.share(Gun.Stat.HANDLING), many[2]),
                // (one that shoots rockets has room for a second or it has not)
                g.kind.launches() ? Math.min(g.magazine, many[3]) - 1 : which(g.share(Gun.Stat.MAGAZINE), many[3]), which(green, many[4]));
    }

    /** Those of {@code g} out of what the workshop has made of its type. */
    static Parts of(Gun g, Pieces type) {
        int[] many = new int[NAMES.length];
        for (int i = 0; i < many.length; i++) while (type.has(NAMES[i] + " " + many[i])) many[i]++;
        return of(g, many);
    }

    private static int which(double share, int many) {
        return many < 3 ? share < HALF ? 0 : many - 1 : share < LITTLE ? 0 : share < MIDDLING ? 1 : 2;
    }

    /** What of it never moves, by the workshop's names; {@code still}: its magazine neither, for it is loaded round by round. */
    String[] body(boolean still) {
        String[] all = {NAMES[0] + " " + frame, NAMES[1] + " " + barrel, NAMES[2] + " " + stock, NAMES[4] + " " + sights, NAMES[3] + " " + magazine};
        return still ? all : java.util.Arrays.copyOf(all, 4);
    }
}
