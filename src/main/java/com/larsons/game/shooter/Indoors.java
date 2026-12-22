package com.larsons.game.shooter;

/**
 * The rooms with a roof: a tomb the size of a house, or a hall forty metres across. Each comes in three kinds, and no two of
 * a kind are laid out alike: which way in, where the doors rise, which walls are open, and what stands about.
 */
final class Indoors extends Layout {

    private final boolean house;
    private final double half, high;
    private final int style;
    /** What is built on already, in squares of half a metre: nothing else is put there. */
    private final boolean[] built;
    private final int squares;

    Indoors(Site site) {
        super(site);
        house = site.size() == Site.Size.HOUSE;
        half = site.size().across / 2.0;
        high = house ? 4.4 : 7;
        style = (int) (chance(0, 0, 1) * 3);
        squares = site.size().across * 2;
        built = new boolean[squares * squares];
        gates();
        paving();
        shell();
        if (house) {
            switch (style) {
                case 0 -> tomb();
                case 1 -> chambers();
                default -> ledge();
            }
            for (int i = 0; i < 2; i++) lamps.add(new Lamp(i == 0 ? -3.6 : 3.6, high - 0.9, (chance(i, 1, 90) - 0.5) * 6, 1, chance(i, 0, 90)));
        } else {
            switch (style) {
                case 0 -> chapel();
                case 1 -> crypts();
                default -> cistern();
            }
        }
        done();
    }

    // ---- where the doors go

    private void gates() {
        for (int side = 0; side < 4; side++) {
            for (int i = 0; i < (house ? 1 : 2); i++) {
                double o = (chance(side, i, 2) - 0.5) * (house ? 6 : 2);
                if (!house) o += (i == 0 ? -1 : 1) * (style == 1 ? chance(side, i, 3) < 0.5 ? 5 : 15 : 10);
                // (the wall between the two chambers ends at these sides)
                else if (style == 1 && side % 2 == 1) o = (o < 0 ? -1 : 1) * (4 + Math.abs(o) * 0.3);
                if (!house && style == 0 && side == 3) {
                    // the gallery is there: one door, up on it
                    if (i == 1) continue;
                    o = (chance(side, i, 2) - 0.5) * 12;
                }
                // (a party that comes in here wants room beside the ledge)
                if (house && style == 2 && side < 2) o = side == 0 ? Math.max(-1.6, o) : Math.min(1.6, o);
                double x = side == 0 || side == 2 ? o : side == 1 ? half : -half, z = side == 0 ? -half : side == 2 ? half : o;
                double yaw = new double[]{0, -Math.PI / 2, Math.PI, Math.PI / 2}[side];
                gates.add(new Gate(x, height(x + 1.5 * StrictMath.sin(yaw), z + 1.5 * StrictMath.cos(yaw)), z, yaw));
            }
        }
        // one of them, at the foot of everything, is where the party came in
        int in = (int) (chance(0, 0, 4) * gates.size());
        while (gates.get(in).y() > 0) in = (in + 1) % gates.size();
        starts(gates.remove(in), 1.5, 1.1);
    }

    @Override
    double height(double x, double z) {
        if (house) return style == 2 && (z > half - LEDGE || x < -half + LEDGE) ? LEDGE_HIGH : 0;
        return style == 0 && x < GALLERY && Math.abs(z) < GALLERY_LONG ? GALLERY_HIGH : 0;
    }

    // ---- what they all have

    /** The floor, a metre at a time; in a foul room some of it is mud. */
    private void paving() {
        int n = site.size().across;
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                double x = -half + i, z = -half + k;
                boolean wet = site.foul() && noise(x + 0.5, z + 0.5, house ? 5 : 8, 5) > 0.47;
                (wet ? mud : floor).flat(x, 0, z, x, 0, z + 1, x + 1, 0, z + 1, x + 1, 0, z);
            }
        }
    }

    private void shell() {
        double t = 0.8, h = half + t;
        stone.block(-h, -1, -h, h, high, -half, true);
        stone.block(-h, -1, half, h, high, h, true);
        stone.block(-h, -1, -half, -half, high, half, true);
        stone.block(half, -1, -half, h, high, half, true);
        roof.block(-h, high, -h, h, high + 0.4, h, false);
        // ribs along the walls, where no door will want to be
        for (double o = -half + 3; o <= half - 3; o += house ? 5 : 5.6) {
            if (clear(o, -half + 0.2) > 0.6) block(o - 0.35, 0, -half, o + 0.35, high, -half + 0.3);
            if (clear(o, half - 0.2) > 0.6) block(o - 0.35, 0, half - 0.3, o + 0.35, high, half);
            if (clear(-half + 0.2, o) > 0.6) block(-half, 0, o - 0.35, -half + 0.3, high, o + 0.35);
            if (clear(half - 0.2, o) > 0.6) block(half - 0.3, 0, o - 0.35, half, high, o + 0.35);
        }
    }

    /** A block of stone from the floor up, remembered. */
    private void block(double x0, double y0, double z0, double x1, double y1, double z1) {
        stone.block(x0, y0 - 0.3, z0, x1, y1, z1, true);
        mark(x0, z0, x1, z1);
    }

    private void mark(double x0, double z0, double x1, double z1) {
        int a = square(x0), b = square(x1), c = square(z0), d = square(z1);
        for (int k = c; k <= d; k++) for (int i = a; i <= b; i++) built[k * squares + i] = true;
    }

    private int square(double v) {
        return (int) Math.max(0, Math.min(squares - 1, Math.floor((v + half) * 2)));
    }

    /** Whether nothing is built within {@code r} metres of (x, z), and no door will want to be there. */
    private boolean empty(double x, double z, double r) {
        if (Math.max(Math.abs(x), Math.abs(z)) > half - r * 0.6 || clear(x, z) < r) return false;
        for (int k = square(z - r); k <= square(z + r); k++) for (int i = square(x - r); i <= square(x + r); i++) if (built[k * squares + i]) return false;
        return true;
    }

    /** So many crates, coffins and stones wherever there is room for one and a way round it. */
    private void scatter(int many) {
        for (int i = 0, put = 0; i < many * 12 && put < many; i++) {
            double x = (chance(i, 1, 40) - 0.5) * 2 * half, z = (chance(i, 2, 40) - 0.5) * 2 * half, turn = chance(i, 3, 40) * Math.PI, what = chance(i, 4, 40);
            // (against a wall there is no way behind it to keep free)
            double big = what < 0.62 ? 0.8 + 0.5 * chance(i, 5, 40) : what < 0.86 ? 1.6 : 0.9;
            if (!empty(x, z, big * 0.75 + 1)) continue;
            double y = height(x, z);
            if (what < 0.62) {
                crate(x, y, z, turn, big);
                if (chance(i, 6, 40) < 0.35) crate(x + 0.1, y + big, z, turn + 0.5, big * 0.7);
            } else if (what < 0.86) {
                sarcophagus(x, y, z, turn < Math.PI / 2 ? 0 : Math.PI / 2);
            } else {
                for (int s = 0; s < 6; s++) {
                    double b = 0.2 + 0.25 * chance(i * 8 + s, 7, 40);
                    rubble.at(x + (chance(i * 8 + s, 8, 40) - 0.5) * 1.3, y, z + (chance(i * 8 + s, 9, 40) - 0.5) * 1.3, s, (chance(i * 8 + s, 10, 40) - 0.5) * 0.6, 0.2);
                    rubble.block(-b, -b, -b * 0.8, b, b * 0.8, b * 0.8, false);
                }
                rubble.home();
            }
            mark(x - big * 0.6, z - big * 0.6, x + big * 0.6, z + big * 0.6);
            put++;
        }
    }

    // ---- a tomb: a coffin on a step in the middle, four pillars round it

    private void tomb() {
        double w = 2 + chance(0, 0, 10), d = 2.1 + chance(0, 0, 11) * 0.8, p = 4.1 + chance(0, 0, 12) * 0.6, wide = 0.35 + 0.15 * chance(0, 0, 13);
        block(-w, 0, -d, w, 0.36, d);
        sarcophagus(0, 0.36, 0, chance(0, 0, 14) < 0.5 ? 0 : Math.PI / 2);
        for (int i = 0; i < 4; i++) {
            double x = i % 2 == 0 ? -p : p, z = i < 2 ? -p : p;
            block(x - wide, 0, z - wide, x + wide, chance(i, 0, 15) < 0.15 ? 1.4 : high, z + wide);
        }
        scatter(5);
    }

    // ---- two chambers: a wall between them with two ways through and a hole to shoot through

    private void chambers() {
        double t = 0.25, a = 3.2 + chance(0, 0, 10) * 0.8, w = 2.5, door = 2.9;
        for (int s = -1; s <= 1; s += 2) {
            block(s < 0 ? -half : a + w, 0, -t, s < 0 ? -a - w : half, high, t);
            stone.block(s < 0 ? -a - w : a, door, -t, s < 0 ? -a : a + w, high, t, false);
            block(s < 0 ? -a : 1.5, 0, -t, s < 0 ? -1.5 : a, high, t);
        }
        block(-1.5, 0, -t, 1.5, 1.1, t);
        stone.block(-1.5, 2.5, -t, 1.5, high, t, false);
        // (what stands in a doorway would close it)
        mark(-a - w, -1.4, -a, 1.4);
        mark(a, -1.4, a + w, 1.4);
        for (int s = -1; s <= 1; s += 2) {
            double x = (chance(s + 1, 0, 11) - 0.5) * 3, z = s * 4.2;
            if (!empty(x, z, 1.7)) continue;
            sarcophagus(x, 0, z, chance(s + 1, 0, 12) < 0.5 ? 0 : Math.PI / 2);
            mark(x - 1.3, z - 1.3, x + 1.3, z + 1.3);
        }
        scatter(6);
    }

    // ---- a ledge along two sides, with stairs up to it

    private static final double LEDGE = 3.4, LEDGE_HIGH = 1.5;

    private void ledge() {
        double e = half - LEDGE;
        stone.block(-half, -0.3, e, half, LEDGE_HIGH, half, true);
        stone.block(-half, -0.3, -half, -e, LEDGE_HIGH, e, true);
        double a = 1 + chance(0, 0, 10) * 3, b = -4.5 + chance(0, 0, 11) * 3;
        stone.stairs(a, a + 2.2, e - 8 * 0.28, 0, 8, 0.28, LEDGE_HIGH / 8, -0.3);
        mark(a - 0.4, e - 4, a + 2.6, e + 1);
        stone.at(-e + 8 * 0.28, 0, b, -Math.PI / 2);
        stone.stairs(-1.1, 1.1, 0, 0, 8, 0.28, LEDGE_HIGH / 8, -0.3);
        stone.home();
        mark(-e - 1, b - 1.5, -e + 4, b + 1.5);
        mark(-half, e - 0.2, half, e + 0.2);
        mark(-e - 0.2, -half, -e + 0.2, e);
        double x = 1 + chance(0, 0, 12) * 2, z = -2 - chance(0, 0, 13) * 2;
        if (empty(x, z, 0.9)) block(x - 0.45, 0, z - 0.45, x + 0.45, high, z + 0.45);
        scatter(6);
    }

    // ---- a chapel: two rows of pillars, benches between them, a gallery along one side

    private static final double GALLERY = -14.4, GALLERY_HIGH = 2.9, GALLERY_LONG = 13;

    private void chapel() {
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 6; i++) {
                double z = -15 + i * 6, x = s * 7;
                if (clear(x, z) < 0.8) continue;
                block(x - 0.55, 0, z - 0.55, x + 0.55, chance(i, s + 1, 10) < 0.12 ? 1.6 : high, z + 0.55);
            }
        }
        // the gallery, on posts; stairs at both ends of it
        double e = GALLERY, l = GALLERY_LONG, deep = 16 * 0.27;
        wood.block(-half, GALLERY_HIGH - 0.3, -l, e, GALLERY_HIGH, l, false);
        for (int i = 0; i < 5; i++) block(e - 0.5, 0, -l + 0.3 + i * (2 * l - 1) / 4, e - 0.1, GALLERY_HIGH - 0.3, -l + 0.7 + i * (2 * l - 1) / 4);
        for (int i = 0; i < 4; i++) {
            double a = -l + 1 + i * 6.4;
            if (chance(i, 0, 11) < 0.8) wood.block(e - 0.25, GALLERY_HIGH - 0.1, a, e, GALLERY_HIGH + 0.95, a + 4.4, false);
        }
        wood.stairs(-19, -16.8, -l - deep, 0, 16, 0.27, GALLERY_HIGH / 16, -0.3);
        wood.at(-17.9, 0, l + deep, Math.PI);
        wood.stairs(-1.1, 1.1, 0, 0, 16, 0.27, GALLERY_HIGH / 16, -0.3);
        wood.home();
        mark(-half, -half, e, half);
        // the altar
        if (clear(0, 15.5) > 5) {
            block(-4.6, 0, 12.4, 4.6, 0.2, 18.4);
            block(-4, 0, 13, 4, 0.4, 18);
            sarcophagus(0, 0.4, 15.8, Math.PI / 2);
        }
        for (int i = 0; i < 7; i++) {
            double z = -9 + i * 2.9;
            for (int s = -1; s <= 1; s += 2) {
                double x = s * 3.7;
                if (chance(i, s + 1, 12) < 0.25 || !empty(x, z, 1.2) || clear(x, z) < 2.6) continue;
                wood.block(x - 2, 0, z - 0.2, x + 2, 0.95, z + 0.2, true);
                mark(x - 2, z - 0.3, x + 2, z + 0.3);
            }
        }
        scatter(12);
        for (int i = 0; i < 5; i++) {
            double z = -16 + i * 8;
            lamps.add(new Lamp(0, high - 1.4, z, 1.5, chance(i, 0, 91)));
            lamps.add(new Lamp(14, 4.2, z, 1, chance(i, 1, 91)));
            if (i % 2 == 0) lamps.add(new Lamp(-17, 2.2, z, 0.7, 0));
        }
    }

    // ---- crypts: sixteen chambers, with always more than one way from each to the next

    private void crypts() {
        int n = 4, edges = 2 * n * (n - 1);
        boolean[] open = new boolean[edges];
        int[] group = new int[n * n], ways = new int[n * n];
        for (int i = 0; i < group.length; i++) group[i] = i;
        // in an order of chance: whatever joins two that were apart is open, and so are about half of the others
        Integer[] order = new Integer[edges];
        for (int i = 0; i < edges; i++) order[i] = i;
        java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(i -> chance(i, 0, 10)));
        for (int i : order) {
            int a = one(i, n), b = other(i, n);
            open[i] = group[a] != group[b] || chance(i, 0, 11) < 0.5;
            if (!open[i]) continue;
            ways[a]++;
            ways[b]++;
            int from = group[b], to = group[a];
            for (int k = 0; k < group.length; k++) if (group[k] == from) group[k] = to;
        }
        for (int i : order) {
            int a = one(i, n), b = other(i, n);
            if (open[i] || ways[a] > 1 && ways[b] > 1) continue;
            open[i] = true;
            ways[a]++;
            ways[b]++;
        }
        double cell = 2 * half / n;
        for (int i = 0; i < edges; i++) {
            int a = one(i, n);
            boolean across = i < edges / 2;             // the wall between it and the next one along x
            double x = -half + (a % n + (across ? 1 : 0.5)) * cell, z = -half + (a / n + (across ? 0.5 : 1)) * cell;
            partition(x, z, across, cell, open[i], i);
        }
        for (int k = 1; k < n; k++) {
            for (int i = 1; i < n; i++) {
                double x = -half + i * cell, z = -half + k * cell;
                block(x - 0.5, 0, z - 0.5, x + 0.5, high, z + 0.5);
            }
        }
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                double x = -half + (i + 0.5) * cell, z = -half + (k + 0.5) * cell, what = chance(i, k, 12);
                lamps.add(new Lamp(x, 3.6, z, 0.9, chance(i, k, 91)));
                if (what < 0.3 && empty(x, z, 1.8)) {
                    sarcophagus(x, 0, z, chance(i, k, 13) < 0.5 ? 0 : Math.PI / 2);
                    mark(x - 1.4, z - 1.4, x + 1.4, z + 1.4);
                } else if (what < 0.45 && empty(x, z, 2.4)) {
                    for (int s = 0; s < 4; s++) {
                        double px = x + (s % 2 == 0 ? -2 : 2), pz = z + (s < 2 ? -2 : 2);
                        block(px - 0.3, 0, pz - 0.3, px + 0.3, high, pz + 0.3);
                    }
                } else if (what < 0.58 && empty(x, z, 2.2)) {
                    block(x - 2, 0, z - 2, x + 2, 0.4, z + 2);
                    block(x - 0.6, 0.4, z - 0.6, x + 0.6, 1.5, z + 0.6);
                }
            }
        }
        scatter(14);
    }

    private static int one(int edge, int n) {
        int half = n * (n - 1);
        return edge < half ? edge / (n - 1) * n + edge % (n - 1) : edge - half;
    }

    private static int other(int edge, int n) {
        return one(edge, n) + (edge < n * (n - 1) ? 1 : n);
    }

    /** The wall between two chambers, its middle at (x, z), {@code long} metres long: shut, or with a way through it. */
    private void partition(double x, double z, boolean across, double lengthwise, boolean open, int i) {
        double t = 0.3, h = lengthwise / 2 - 0.4;
        if (!open) {
            wall(x, z, across, -h, h, 0, high, t);
            return;
        }
        double what = chance(i, 1, 14);
        if (what < 0.62) {
            // a doorway somewhere along it
            double w = 1.35, at = (chance(i, 2, 14) - 0.5) * 2 * (h - w - 0.6);
            wall(x, z, across, -h, at - w, 0, high, t);
            wall(x, z, across, at + w, h, 0, high, t);
            wall(x, z, across, at - w, at + w, 3, high, t);
            keep(x, z, across, at, w);
        } else if (what < 0.84) {
            // a wall as high as one's chest, with a gap at one end
            double gap = chance(i, 3, 14) < 0.5 ? -1 : 1;
            wall(x, z, across, gap < 0 ? -h + 3 : -h, gap < 0 ? h : h - 3, 0, 1.15, t);
            keep(x, z, across, gap * (h - 1.5), 1.5);
        } else {
            keep(x, z, across, 0, h - 1);
        }
    }

    /** From {@code a} to {@code b} along a partition. */
    private void wall(double x, double z, boolean across, double a, double b, double low, double top, double t) {
        double x0 = across ? x - t : x + a, x1 = across ? x + t : x + b, z0 = across ? z + a : z - t, z1 = across ? z + b : z + t;
        if (low > 0) stone.block(x0, low, z0, x1, top, z1, false);
        else block(x0, 0, z0, x1, top, z1);
    }

    /** Nothing is put into a way through. */
    private void keep(double x, double z, boolean across, double at, double w) {
        if (across) mark(x - 1.2, z + at - w, x + 1.2, z + at + w);
        else mark(x + at - w, z - 1.2, x + at + w, z + 1.2);
    }

    // ---- a cistern: a high place in the middle, and a ring round it

    private void cistern() {
        double w = 5 + chance(0, 0, 10) * 1.5, top = 2.4, deep = 13 * 0.28;
        block(-w, 0, -w, w, top, w);
        boolean across = chance(0, 0, 11) < 0.5;
        for (int s = -1; s <= 1; s += 2) {
            double x = across ? s * (w + deep) : 0, z = across ? 0 : s * (w + deep);
            stone.at(x, 0, z, across ? -s * Math.PI / 2 : s > 0 ? Math.PI : 0);
            stone.stairs(-1.7, 1.7, 0, 0, 13, 0.28, top / 13, -0.3);
            stone.home();
            double m = w + deep + 1.4;
            if (across) mark(s < 0 ? -m : w, -2.2, s < 0 ? -w : m, 2.2);
            else mark(-2.2, s < 0 ? -m : w, 2.2, s < 0 ? -w : m);
        }
        double c = w - 0.9;
        for (int i = 0; i < 4; i++) {
            double x = i % 2 == 0 ? -c : c, z = i < 2 ? -c : c;
            stone.block(x - 0.45, top - 0.1, z - 0.45, x + 0.45, high, z + 0.45, true);
        }
        sarcophagus(0, top, 0, across ? Math.PI / 2 : 0);
        for (int s = -1; s <= 1; s += 2) {
            if (across) stone.block(-2.2, top - 0.1, s * w - 0.2, 2.2, top + 0.9, s * w + 0.2, true);
            else stone.block(s * w - 0.2, top - 0.1, -2.2, s * w + 0.2, top + 0.9, 2.2, true);
        }
        // a corner of wall in each corner of the ring
        for (int i = 0; i < 4; i++) {
            double sx = i % 2 == 0 ? -1 : 1, sz = i < 2 ? -1 : 1, a = 10.8 + chance(i, 0, 12) * 1.6, l = 3 + chance(i, 1, 12) * 2.5, h = chance(i, 2, 12) < 0.4 ? 1.2 : 3.4;
            double x = sx * a, z = sz * a;
            if (clear(x, z) > 1) {
                block(Math.min(x, x + sx * l), 0, z - 0.3, Math.max(x, x + sx * l), h, z + 0.3);
                block(x - 0.3, 0, Math.min(z, z + sz * l), x + 0.3, h, Math.max(z, z + sz * l));
            }
            lamps.add(new Lamp(sx * 13.5, 4, sz * 13.5, 1.2, chance(i, 3, 12)));
        }
        lamps.add(new Lamp(0, high - 1.2, 0, 1.6, chance(9, 3, 12)));
        for (int s = -1; s <= 1; s += 2) {
            lamps.add(new Lamp(s * 15, 4, 0, 0.9, 0));
            lamps.add(new Lamp(0, 4, s * 15, 0.9, 0));
        }
        scatter(16);
    }
}
