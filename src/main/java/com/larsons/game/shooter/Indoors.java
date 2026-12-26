package com.larsons.game.shooter;

import com.larsons.game.shooter.Plan.Bay;
import com.larsons.game.shooter.Plan.Line;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The rooms with a roof: crypts of a few vaults, or halls forty metres across. Their plans are drawn here ({@link Plan}): naves with aisles, crosses,
 * cloisters, forests of columns, rows of chambers, no two alike; which walls have doors in them, so that one gets everywhere, and where the ways
 * out are. {@link Furniture} puts in what stands about.
 */
final class Indoors extends Layout implements Plan.Taste {

    /** What a bay is part of: a high nave, an aisle beside it, a chamber of its own, a passage. */
    enum Role { NAVE, AISLE, CHAMBER, PASSAGE }

    /** What the pieces are called of which it is built. */
    final String style;
    final Plan plan;
    final Free free;
    /** What each of the plan's bays is, in the order they have there. */
    final List<Role> roles = new ArrayList<>();
    private final Furniture furniture;
    /** How many cells it is wide and deep; how the plan as it is thought out is turned and mirrored in the end. */
    private final int size, turn;
    private final boolean mirrored;
    /** Which cells lie under water, and how deep one stands in it there. */
    private final boolean[] wet;
    final double low;
    private int spaces;

    Indoors(Site site) {
        super(site);
        size = site.size() == Site.Size.HOUSE ? 4 : site.size() == Site.Size.HALL ? 10 : 24;
        style = site.style().pieces;
        plan = new Plan(size, size);
        turn = upTo(4);
        mirrored = next() < 0.5;
        next();
        if (size == 4) house();
        else hall();
        doors();
        gates();
        wet = new boolean[size * size];
        // (in foul places there is mud under it, knee-deep)
        low = site.foul() ? -0.42 : -0.22;
        if (site.style() == Site.Style.CISTERN) flood();
        furniture = new Furniture(this);
        furniture.choose();
        plan.build(this, style, this);
        double x0 = plan.x0, z0 = plan.z0;
        free = new Free(x0, z0, x0 + size * Plan.SPAN, z0 + size * Plan.SPAN);
        for (int k = 0; k < size; k++) for (int i = 0; i < size; i++) if (plan.bay(i, k) != null) free.open(x0 + i * Plan.SPAN, z0 + k * Plan.SPAN, x0 + (i + 1) * Plan.SPAN, z0 + (k + 1) * Plan.SPAN);
        for (int k = 0; k < size; k++) for (int i = 0; i < size; i++) if (wet(i, k)) free.flood(x0 + i * Plan.SPAN, z0 + k * Plan.SPAN, x0 + (i + 1) * Plan.SPAN, z0 + (k + 1) * Plan.SPAN, true);
        for (Copy c : copies) {
            free.put(c);
            // (what stands in the water keeps off its kerbs)
            if (c.piece().endsWith(" quay")) free.keep(c.x() - 2.1 * StrictMath.cos(c.yaw()), c.z() + 2.1 * StrictMath.sin(c.yaw()), c.x() + 2.1 * StrictMath.cos(c.yaw()), c.z() - 2.1 * StrictMath.sin(c.yaw()), 0.55);
        }
        for (Gate g : gates) free.keep(g.x(), g.z(), g.x() + GATE_DEEP * StrictMath.sin(g.yaw()), g.z() + GATE_DEEP * StrictMath.cos(g.yaw()), GATE_WIDE / 2);
        for (int k = 0; k < size; k++) {
            for (int i = 0; i < size; i++) {
                for (int d = 0; d < 2; d++) {
                    if (plan.bay(i, k) == null || plan.line(i, k, d) != Line.DOOR) continue;
                    double x = plan.x(i) + Plan.DX[d] * Plan.HALF, z = plan.z(k) + Plan.DZ[d] * Plan.HALF, on = Plan.BAND + 1.5;
                    free.keep(x - Plan.DX[d] * on, z - Plan.DZ[d] * on, x + Plan.DX[d] * on, z + Plan.DZ[d] * on, 0.7);
                }
            }
        }
        for (double[] g : graves) free.keep(g[0], g[2], g[0], g[2], 1.35);
        arrive(entry = gates.remove(0));
        furniture.put();
        built(null);
    }

    /** Which of the plans below a room of this kind has. It is known before anything is built. */
    static int plan(Site site) {
        return (int) (drawn(site, 2) * (site.size() == Site.Size.HOUSE ? 7 : 8));
    }

    // ---- drawing the plan: every plan is thought out one way round, and turned here

    /** Where these cells come to be: first cell, how many. */
    private int[] cells(int i, int k, int w, int d) {
        if (mirrored) i = size - i - w;
        for (int t = 0; t < turn; t++) {
            int a = i;
            i = k;
            k = size - a - w;
            int b = w;
            w = d;
            d = b;
        }
        return new int[]{i, k, w, d};
    }

    private int way(int d) {
        return ((mirrored && d % 2 == 1 ? 4 - d : d) + turn) % 4;
    }

    private boolean dig(int space, Role role, int i, int k, int w, int d) {
        int[] c = cells(i, k, w, d);
        if (!plan.dig(space, c[0], c[1], c[2], c[3])) return false;
        roles.add(role);
        return true;
    }

    private void line(int i, int k, int d, Line is) {
        int[] c = cells(i, k, 1, 1);
        plan.line(c[0], c[1], way(d), is);
    }

    private boolean free(int i, int k, int w, int d) {
        int[] c = cells(i, k, w, d);
        return plan.free(c[0], c[1], c[2], c[3]);
    }

    /** All of these cells as one space: under great vaults as far as they go, or all low. */
    private int area(Role role, int i, int k, int w, int d, boolean high) {
        int space = spaces++;
        fill(space, role, i, k, w, d, high);
        return space;
    }

    private void fill(int space, Role role, int i, int k, int w, int d, boolean high) {
        for (int b = k; b < k + d; b++) {
            for (int a = i; a < i + w; a++) {
                if (!free(a, b, 1, 1)) continue;
                boolean two = high && a + 1 < i + w && free(a + 1, b, 1, 1), deep = high && b + 1 < k + d && free(a, b + 1, 1, 1);
                if (two && deep && free(a, b, 2, 2)) dig(space, role, a, b, 2, 2);
                else if (two) dig(space, role, a, b, 2, 1);
                else if (deep) dig(space, role, a, b, 1, 2);
                else dig(space, role, a, b, 1, 1);
            }
        }
    }

    // ---- houses: four cells by four

    private void house() {
        switch (plan(site)) {
            case 0, 1 -> {
                // a nave of two great bays; on either side an aisle, chambers, or earth
                int nave = spaces++;
                dig(nave, Role.NAVE, 1, 0, 2, 2);
                dig(nave, Role.NAVE, 1, 2, 2, 2);
                double both = next();
                for (int side = 0; side < 2; side++) {
                    int i = side * 3;
                    double what = both < 0.45 ? both / 0.45 : next();
                    if (what < 0.55) {
                        int from = what < 0.15 ? 1 : 0, to = what < 0.3 ? 3 : 4;
                        fill(nave, Role.AISLE, i, from, 1, to - from, false);
                        // (some of its arches are closed as high as one's belt)
                        for (int k = from; k < to; k++) if (next() < 0.25) line(i, k, side == 0 ? 1 : 3, Line.PARAPET);
                    } else {
                        int cut = 1 + upTo(3);
                        if (what > 0.7 || side == 0) area(Role.CHAMBER, i, 0, 1, cut, false);
                        area(Role.CHAMBER, i, cut, 1, 4 - cut, false);
                    }
                }
            }
            case 2 -> {
                // one great bay in the middle, and a low walk round it
                int all = spaces++;
                dig(all, Role.NAVE, 1, 1, 2, 2);
                for (int c = 0; c < 4; c++) {
                    int i = c % 2 * 3, k = c / 2 * 3;
                    double what = next();
                    if (what < 0.25) area(Role.CHAMBER, i, k, 1, 1, false);
                    else if (what > 0.9) continue;
                    else dig(all, Role.AISLE, i, k, 1, 1);
                }
                for (int e = 1; e < 3; e++) {
                    dig(all, Role.AISLE, e, 0, 1, 1);
                    dig(all, Role.AISLE, e, 3, 1, 1);
                    dig(all, Role.AISLE, 0, e, 1, 1);
                    dig(all, Role.AISLE, 3, e, 1, 1);
                }
            }
            case 3 -> {
                // four great bays about one column; one may be a room of its own, or lower than the others
                int all = spaces++, odd = upTo(8);
                for (int c = 0; c < 4; c++) {
                    int i = c % 2 * 2, k = c / 2 * 2;
                    if (c == odd) area(Role.CHAMBER, i, k, 2, 2, next() < 0.5);
                    else if (c == odd - 4) fill(all, Role.AISLE, i, k, 2, 2, false);
                    else dig(all, Role.NAVE, i, k, 2, 2);
                }
            }
            case 4 -> {
                // low all over
                int all = spaces++, i = upTo(3), k = upTo(4);
                if (next() < 0.6) area(Role.CHAMBER, i, k, 2, 1, true);
                if (next() < 0.5) dig(all, Role.NAVE, upTo(2) * 2, k < 2 ? 2 : 0, 2, 2);
                fill(all, Role.AISLE, 0, 0, 4, 4, false);
            }
            case 5 -> {
                // round a corner
                int all = spaces++;
                dig(all, Role.NAVE, 0, 0, 2, 2);
                dig(all, Role.NAVE, 0, 2, 2, 2);
                dig(all, Role.NAVE, 2, 2, 2, 2);
                if (next() < 0.5) area(Role.CHAMBER, 2, 0, 2, 2, next() < 0.5);
                else {
                    area(Role.CHAMBER, 2, 0, 2, 1, true);
                    area(Role.PASSAGE, 2, 1, 2, 1, false);
                }
            }
            default -> {
                // a cross: a great bay, an arm to each side, chambers in the corners
                int all = spaces++;
                dig(all, Role.NAVE, 1, 1, 2, 2);
                for (int e = 0; e < 4; e++) {
                    int i = e == 0 ? 0 : e == 1 ? 3 : 1, k = e == 2 ? 0 : e == 3 ? 3 : 1;
                    if (next() < 0.7) dig(all, Role.AISLE, i, k, e < 2 ? 1 : 2, e < 2 ? 2 : 1);
                    else fill(all, Role.AISLE, i, k, e < 2 ? 1 : 2, e < 2 ? 2 : 1, false);
                }
                for (int c = 0; c < 4; c++) if (next() < 0.6) area(Role.CHAMBER, c % 2 * 3, c / 2 * 3, 1, 1, false);
            }
        }
    }

    // ---- halls: ten by ten

    private void hall() {
        switch (plan(site)) {
            case 0 -> cross();
            case 1 -> basilica();
            case 2 -> cloister();
            case 3 -> forest();
            case 4 -> rooms(0, 0, size, size);
            case 5 -> twins();
            case 6 -> great();
            default -> winding();
        }
    }

    /** Two naves that meet in the middle, with aisles, and chambers in the corners. */
    private void cross() {
        int all = spaces++;
        for (int e = 0; e < 5; e++) {
            dig(all, Role.NAVE, 4, e * 2, 2, 2);
            dig(all, Role.NAVE, e * 2, 4, 2, 2);
        }
        boolean aisles = next() < 0.6, along = next() < 0.5;
        for (int c = 0; c < 4; c++) {
            int i = c % 2 == 0 ? 0 : 6, k = c / 2 == 0 ? 0 : 6, a = c % 2 == 0 ? 3 : 6, b = c / 2 == 0 ? 3 : 6;
            if (aisles) {
                fill(all, Role.AISLE, a, k, 1, 4, false);
                if (along) fill(all, Role.AISLE, i, b, 4, 1, false);
            }
            corner(c % 2 == 0 ? 0 : aisles ? 7 : 6, c / 2 == 0 ? 0 : aisles && along ? 7 : 6, aisles ? 3 : 4, aisles && along ? 3 : 4);
        }
    }

    /** What is in a corner between two naves: a room, two, or nothing much. */
    private void corner(int i, int k, int w, int d) {
        double what = next();
        if (what < 0.12) return;
        if (what < 0.40) area(Role.CHAMBER, i, k, w, d, true);
        else if (what < 0.62) area(Role.CHAMBER, i, k, w, d, false);
        else rooms(i, k, w, d);
    }

    /** A long nave between aisles, with chapels along them. */
    private void basilica() {
        int all = spaces++, wide = 1 + upTo(2);
        for (int e = 0; e < 5; e++) dig(all, Role.NAVE, 4, e * 2, 2, 2);
        for (int side = 0; side < 2; side++) {
            fill(all, Role.AISLE, side == 0 ? 4 - wide : 6, 0, wide, 10, false);
            int i = side == 0 ? 0 : 6 + wide, w = 4 - wide;
            for (int k = 0; k < 10; ) {
                int d = Math.min(10 - k, 1 + upTo(4));
                double what = next();
                if (what < 0.30) fill(all, Role.AISLE, side == 0 ? 3 - wide : i, k, 1, d, false);
                else if (what < 0.75) area(Role.CHAMBER, side == 0 ? i + (w > 2 && what < 0.5 ? 1 : 0) : i, k, w > 2 && what < 0.5 ? w - 1 : w, d, what > 0.45);
                k += d;
            }
        }
    }

    /** A walk round a court, and rooms all round that. */
    private void cloister() {
        int all = spaces++;
        for (int c = 0; c < 4; c++) dig(all, Role.NAVE, 3 + c % 2 * 2, 3 + c / 2 * 2, 2, 2);
        for (int e = 2; e < 8; e++) {
            for (int s = 0; s < 4; s++) {
                int i = s == 0 ? e : s == 1 ? 7 : s == 2 ? e : 2, k = s == 0 ? 2 : s == 1 ? e : s == 2 ? 7 : e;
                dig(all, Role.AISLE, i, k, 1, 1);
                // (a low wall toward the court, but for its middle)
                if (e > 2 && e < 7 && e != 4 && e != 5) line(i, k, new int[]{0, 3, 2, 1}[s], Line.PARAPET);
            }
        }
        for (int s = 0; s < 4; s++) {
            for (int e = 0; e < 10; ) {
                int d = Math.min(10 - e, 2 + upTo(3));
                if (s % 2 == 1) {
                    if (e < 2) e = 2;
                    d = Math.min(8 - e, d);
                    if (d <= 0) break;
                }
                boolean open = next() < 0.2;
                int i = s == 0 || s == 2 ? e : s == 1 ? 8 : 0, k = s == 0 ? 0 : s == 2 ? 8 : e, w = s % 2 == 0 ? d : 2, h = s % 2 == 0 ? 2 : d;
                if (open) fill(all, Role.AISLE, i, k, w, h, false);
                else if (next() < 0.88) area(Role.CHAMBER, i, k, w, h, next() < 0.65);
                e += d;
            }
        }
    }

    /** Columns wherever one looks; a few great vaults among them, and corners walled off. */
    private void forest() {
        int all = spaces++, w = 8 + upTo(3), d = 7 + upTo(4), i0 = upTo(size - w + 1), k0 = upTo(size - d + 1);
        for (int n = 0, tries = 0; n < 4 && tries < 30; tries++) {
            int i = i0 + 1 + upTo(w - 3), k = k0 + 1 + upTo(d - 3);
            // (not side by side)
            if (free(i - 1, k - 1, 4, 4) && dig(all, Role.NAVE, i, k, 2, 2)) n++;
        }
        for (int n = 0; n < 5; n++) {
            int a = 1 + upTo(3), b = 1 + upTo(3), i = next() < 0.5 ? i0 : i0 + w - a, k = next() < 0.5 ? k0 : k0 + d - b;
            if (free(i, k, a, b)) area(Role.CHAMBER, i, k, a, b, next() < 0.4);
        }
        fill(all, Role.AISLE, i0, k0, w, d, false);
    }

    /** Rooms of all sizes, wall to wall. */
    private void rooms(int i, int k, int w, int d) {
        if (w * d <= 0) return;
        boolean small = w <= 4 && d <= 4;
        if (small && (w * d <= 4 || next() < 0.45) || w <= 1 || d <= 1) {
            // (now and then there is nothing but earth)
            if (w * d < 6 && next() < 0.12) return;
            area(w == 1 || d == 1 ? Role.PASSAGE : Role.CHAMBER, i, k, w, d, next() < 0.6);
            return;
        }
        boolean across = w > d || w == d && next() < 0.5;
        int n = across ? w : d, cut = Math.max(1, Math.min(n - 1, (int) (n * (0.3 + 0.4 * next()) + 0.5)));
        rooms(i, k, across ? cut : w, across ? d : cut);
        rooms(across ? i + cut : i, across ? k : k + cut, across ? w - cut : w, across ? d : d - cut);
    }

    /** Two long halls side by side, and what is between them. */
    private void twins() {
        int one = spaces++, other = next() < 0.5 ? one : spaces++, gap = 2 + upTo(3), left = (size - 4 - gap) / 2;
        for (int e = 0; e < 5; e++) {
            dig(one, Role.NAVE, left, e * 2, 2, 2);
            dig(other, Role.NAVE, left + 2 + gap, e * 2, 2, 2);
        }
        if (one == other) fill(one, Role.AISLE, left + 2, upTo(3), gap, 5 + upTo(4), false);
        rooms(left + 2, 0, gap, 10);
        for (int side = 0; side < 2; side++) {
            int i = side == 0 ? 0 : left + 4 + gap, w = side == 0 ? left : size - left - 4 - gap;
            if (w > 0 && next() < 0.7) fill(side == 0 ? one : other, Role.AISLE, side == 0 ? left - 1 : i, 1 + upTo(3), 1, 4 + upTo(4), false);
            rooms(i, 0, w, 10);
        }
    }

    /** One hall of nine great bays, a walk round it, and chapels. */
    private void great() {
        int all = spaces++, off = 1 + upTo(3);
        for (int c = 0; c < 9; c++) dig(all, Role.NAVE, off + c % 3 * 2, 2 + c / 3 * 2, 2, 2);
        fill(all, Role.AISLE, off - 1, 1, 8, 8, false);
        rooms(0, 0, 10, 1);
        rooms(0, 9, 10, 1);
        rooms(0, 1, off - 1, 8);
        rooms(off + 7, 1, 10 - off - 7, 8);
    }

    /** A hall that goes round corners, with rooms in the bends. */
    private void winding() {
        int all = spaces++;
        boolean round = next() < 0.5;
        for (int e = 0; e < 5; e++) {
            dig(all, Role.NAVE, 0, e * 2, 2, 2);
            dig(all, Role.NAVE, e * 2, round ? 8 : 4, 2, 2);
            dig(all, Role.NAVE, 8, e * 2, 2, 2);
        }
        if (round) {
            rooms(2, 0, 6, 8);
        } else {
            rooms(2, 0, 6, 4);
            rooms(2, 6, 6, 4);
        }
    }

    // ---- how one gets from one space to the next, and out

    /** Doors in the walls between the spaces: so many that one gets everywhere, and then some more, for nobody likes a dead end. */
    private void doors() {
        record Wall(int i, int k, int d, int a, int b) {}
        List<Wall> walls = new ArrayList<>();
        for (int k = 0; k < size; k++) {
            for (int i = 0; i < size; i++) {
                for (int d = 0; d < 2; d++) {
                    int a = plan.space(i, k), b = plan.space(i + Plan.DX[d], k + Plan.DZ[d]);
                    if (a >= 0 && b >= 0 && a != b) walls.add(new Wall(i, k, d, a, b));
                }
            }
        }
        for (int n = walls.size() - 1; n > 0; n--) java.util.Collections.swap(walls, n, upTo(n + 1));
        int[] part = new int[spaces];
        for (int i = 0; i < spaces; i++) part[i] = i;
        java.util.Set<Long> joined = new java.util.HashSet<>();
        int[] ways = new int[spaces];
        for (int pass = 0; pass < 2; pass++) {
            for (Wall w : walls) {
                long pair = (long) Math.min(w.a, w.b) << 32 | Math.max(w.a, w.b);
                boolean apart = part[w.a] != part[w.b];
                if (pass == 0 ? !apart : joined.contains(pair) || ways[w.a] > 1 && ways[w.b] > 1 && next() < 0.6) continue;
                plan.line(w.i, w.k, w.d, Line.DOOR);
                joined.add(pair);
                ways[w.a]++;
                ways[w.b]++;
                int from = part[w.b], to = part[w.a];
                for (int i = 0; i < spaces; i++) if (part[i] == from) part[i] = to;
            }
        }
        // (what one does not get to at all is not there)
        int[] size = new int[spaces];
        for (Bay b : plan.bays) size[part[b.space()]] += b.w() * b.d();
        int best = 0;
        for (int i = 0; i < spaces; i++) if (size[i] > size[best]) best = i;
        plan.lines();
        apart = new boolean[spaces];
        for (int i = 0; i < spaces; i++) apart[i] = part[i] != best;
    }

    /** Spaces one does not get to. */
    private boolean[] apart;

    /** A side of a bay with nothing but earth behind it, where a gate could be. */
    private record Side(Bay bay, int i, int k, int d, boolean broad, double x, double z) {}

    /** Four or five ways out, far from each other; the first of them is where the party comes in. */
    private void gates() {
        List<Side> sides = new ArrayList<>();
        for (Bay b : plan.bays) {
            if (apart[b.space()]) continue;
            for (int d = 0; d < 4; d++) {
                int i = d == 1 ? b.x() + b.w() - 1 : b.x(), k = d == 0 ? b.z() + b.d() - 1 : b.z();
                boolean two = d % 2 == 0 ? b.w() == 2 : b.d() == 2, broad = two && plan.broad(b, d) && plan.line(i, k, d) == Line.WALL
                        && plan.bay(i + Plan.DX[d], k + Plan.DZ[d]) == null && plan.bay(i + Plan.DX[d] + (d % 2 == 0 ? 1 : 0), k + Plan.DZ[d] + d % 2) == null;
                double x = b.midX(plan) + Plan.DX[d] * b.w() * Plan.HALF, z = b.midZ(plan) + Plan.DZ[d] * b.d() * Plan.HALF;
                if (broad) {
                    sides.add(new Side(b, i, k, d, true, x, z));
                    continue;
                }
                for (int n = 0; n < (two ? 2 : 1); n++) {
                    int u = i + (d % 2 == 0 ? n : 0), v = k + (d % 2 == 0 ? 0 : n);
                    if (plan.line(u, v, d) == Line.WALL && plan.bay(u + Plan.DX[d], v + Plan.DZ[d]) == null) sides.add(new Side(b, u, v, d, false, plan.x(u) + Plan.DX[d] * Plan.HALF, plan.z(v) + Plan.DZ[d] * Plan.HALF));
                }
            }
        }
        List<Side> chosen = new ArrayList<>();
        int many = size == 4 ? 4 : 5;
        while (chosen.size() < many && !sides.isEmpty()) {
            Side best = null;
            double most = -1e9;
            for (Side s : sides) {
                double near = 1e9;
                for (Side c : chosen) near = Math.min(near, StrictMath.hypot(s.x - c.x, s.z - c.z) + (s.d == c.d ? 0 : 2));
                // (the first one: at the end of a nave if there is one, and at the edge of it all)
                double at = chosen.isEmpty() ? Math.max(Math.abs(s.x), Math.abs(s.z)) * 0.6 : Math.min(near, size * 2.4);
                double good = at + (s.broad ? 5 : 0) + (roles.get(plan.bays.indexOf(s.bay)) == Role.NAVE ? 2 : 0) + 5 * chance(s.i, s.k, 640 + s.d);
                if (chosen.isEmpty() && !s.broad) good -= 8;
                // (and nobody likes to come in and stand before a wall)
                int sight = sight(s.i, s.k, s.d);
                good += chosen.isEmpty() ? 1.8 * Math.min(sight, 7) : Math.min(sight, 4);
                if (sight == 1) good -= 7;
                if (good > most && (chosen.isEmpty() || near > 5)) {
                    most = good;
                    best = s;
                }
            }
            if (best == null) break;
            chosen.add(best);
            sides.remove(best);
        }
        for (Side s : chosen) {
            plan.line(s.i, s.k, s.d, Line.GATE);
            if (s.broad) plan.line(s.i + (s.d % 2 == 0 ? 1 : 0), s.k + s.d % 2, s.d, Line.GATE);
            // (nobody comes in and runs into a railing)
            if (plan.line(s.i, s.k, (s.d + 2) % 4) == Line.PARAPET) plan.line(s.i, s.k, (s.d + 2) % 4, Line.ARCH);
            double in = Plan.BAND + 0.10;
            gates.add(new Gate(s.x - Plan.DX[s.d] * in, 0, s.z - Plan.DZ[s.d] * in, new double[]{Math.PI, -Math.PI / 2, 0, Math.PI / 2}[s.d]));
        }
    }

    /**
     * Where the water stands in a flooded place: now in the high bays of a nave, now in the low ones beside it, now in patches among the columns, and in some
     * chambers from wall to wall. One comes in on dry stone, and there is always enough of it.
     */
    private void flood() {
        boolean[] may = new boolean[size * size];
        int all = 0;
        for (int k = 0; k < size; k++) {
            for (int i = 0; i < size; i++) {
                if (plan.bay(i, k) == null) continue;
                all++;
                may[k * size + i] = true;
                for (int d = 0; d < 4; d++) if (plan.line(i, k, d) == Line.GATE) may[k * size + i] = false;
            }
        }
        for (int s = 0; s < spaces; s++) {
            int high = 0, side = 0;
            boolean chamber = false;
            for (int k = 0; k < size; k++) {
                for (int i = 0; i < size; i++) {
                    if (plan.space(i, k) != s) continue;
                    Role r = roles.get(plan.bays.indexOf(plan.bay(i, k)));
                    if (r == Role.NAVE) high++;
                    else side++;
                    chamber |= r == Role.CHAMBER || r == Role.PASSAGE;
                }
            }
            double how = next(), share = chamber ? how < 0.5 ? 1 : 0 : 0.55;
            // (which of them: all high ones, all low ones, or here and there)
            boolean highs = !chamber && high > 0 && how < 0.55, lows = !chamber && !highs && high > 0 && side > 0 && how < 0.72;
            int a = upTo(1 << 20);
            for (int k = 0; k < size; k++) {
                for (int i = 0; i < size; i++) {
                    if (plan.space(i, k) != s || !may[k * size + i]) continue;
                    boolean nave = roles.get(plan.bays.indexOf(plan.bay(i, k))) == Role.NAVE;
                    Bay b = plan.bay(i, k);
                    // (a high bay is under water as a whole)
                    int u = nave ? b.x() + a : (i + 1) / 2 + a, v = nave ? b.z() : (k + 1) / 2;
                    wet[k * size + i] = highs ? nave && chance(u, v, 691) < 0.86 : lows ? !nave : chance(u, v, 690) < share;
                }
            }
        }
        // (and if that has left it dry nearly everywhere, the lowest places fill up)
        for (int tries = 0; tries < 400; tries++) {
            int n = 0;
            for (boolean w : wet) if (w) n++;
            if (n >= all * 0.36) break;
            int i = upTo(size), k = upTo(size);
            Bay b = plan.bay(i, k);
            if (b == null) continue;
            for (int v = b.z(); v < b.z() + b.d(); v++) for (int u = b.x(); u < b.x() + b.w(); u++) wet[v * size + u] = may[v * size + u];
        }
    }

    /** Whether all of this bay lies under water. */
    boolean wet(Bay b) {
        for (int k = b.z(); k < b.z() + b.d(); k++) for (int i = b.x(); i < b.x() + b.w(); i++) if (!wet(i, k)) return false;
        return true;
    }

    @Override
    public boolean wet(int i, int k) {
        return wet[k * size + i];
    }

    /** How many cells one sees straight ahead when one comes into cell (i, k) through its side {@code d}. */
    private int sight(int i, int k, int d) {
        int n = 1, e = (d + 2) % 4;
        while (n < size && (plan.line(i, k, e) == Line.NONE || plan.line(i, k, e).arch())) {
            i += Plan.DX[e];
            k += Plan.DZ[e];
            n++;
        }
        return n;
    }

    /** Where sixteen players stand when they have come in by {@code g}: as near to it as there is room, those before it first. */
    private void arrive(Gate g) {
        double fx = StrictMath.sin(g.yaw()), fz = StrictMath.cos(g.yaw());
        record Place(double x, double y, double z, double far) {}
        // (where there is too little room for sixteen they stand closer, between the first ones)
        for (int close = 0; close < 2 && starts.size() < 16; close++) {
            List<Place> all = new ArrayList<>();
            for (int a = 0; a < 14; a++) {
                for (int b = -7; b <= 7; b++) {
                    double on = 1.9 + a * 1.1 + close * 0.55, side = b * 1.1 + (a % 2 == 0 ? 0.55 : 0) - close * 0.275, x = g.x() + fx * on - fz * side, z = g.z() + fz * on + fx * side;
                    // (rather there than here, if here is water)
                    if (free.free(x, z, 0.5) && free.dry(x, z, 0.5)) all.add(new Place(x, 0, z, on + Math.abs(side) * 1.3));
                    else if (free.open(x, z, 0.5) && free.wet(x, z, 0.5)) all.add(new Place(x, low, z, on + Math.abs(side) * 1.3 + 4));
                }
            }
            all.sort((p, q) -> p.far != q.far ? Double.compare(p.far, q.far) : p.x != q.x ? Double.compare(p.x, q.x) : Double.compare(p.z, q.z));
            for (Place p : all) {
                if (starts.size() == 16) break;
                if (!seen(g.x() + fx * 1.2, g.z() + fz * 1.2, p.x, p.z)) continue;
                starts.add(new double[]{p.x, p.y, p.z, g.yaw()});
                free.keep(p.x, p.z, p.x, p.z, 0.8);
            }
        }
        for (int i = 0; !starts.isEmpty() && starts.size() < 16; i++) starts.add(starts.get(i).clone());
    }

    /** Whether there is a straight way from here to there. */
    private boolean seen(double x0, double z0, double x1, double z1) {
        int n = (int) Math.ceil(StrictMath.hypot(x1 - x0, z1 - z0) / 0.25);
        for (int i = 1; i < n; i++) if (!free.free(x0 + (x1 - x0) * i / n, z0 + (z1 - z0) * i / n, 0.2)) return false;
        return true;
    }

    /** Between the walls: four to a cell, and none of them nearer to one than half a step. */
    @Override
    public double[] light() {
        double in = Plan.SPAN / 8, x1 = plan.x0 + size * Plan.SPAN, z1 = plan.z0 + size * Plan.SPAN;
        return new double[]{plan.x0 + in, 0.35, plan.z0 + in, x1 - in, Plan.TOP + 4, z1 - in, Plan.SPAN / 4};
    }

    // ---- which pieces

    @Override
    public String wall(int i, int k, int d, boolean earth) {
        return furniture.wall(i, k, d, earth);
    }

    @Override
    public String broad(Bay b, int d, boolean earth) {
        return furniture.broad(b, d, earth);
    }

    @Override
    public String upper(Bay b, int d, boolean two) {
        return furniture.upper(b, d, two);
    }

    @Override
    public String vault(Bay b) {
        return furniture.vault(b);
    }

    @Override
    public String floor(int i, int k) {
        if (wet(i, k)) return site.foul() ? "floor pool" : "floor shallow";
        String f = furniture.floor(i, k);
        return f.equals("floor grave") && !grave(i, k) ? "floor" : f;
    }

    /** Whether one of the dead may lie there: not before a gate. */
    private boolean grave(int i, int k) {
        for (Gate g : gates) if (Math.max(Math.abs(plan.x(i) - g.x() - 2 * StrictMath.sin(g.yaw())), Math.abs(plan.z(k) - g.z() - 2 * StrictMath.cos(g.yaw()))) < 2.2) return false;
        graves.add(new double[]{plan.x(i), 0, plan.z(k), (int) (chance(i, k, 530) * 4) * (Math.PI / 2)});
        return true;
    }

    /** What it is made after, for whoever looks at it: a letter for each space, large under a high vault, and what is on the lines. */
    @Override
    public String toString() {
        StringBuilder s = new StringBuilder();
        for (int k = size; k >= 0; k--) {
            for (int i = 0; i < size; i++) {
                Line n = k < size ? plan.line(i, k, 0) : null;
                s.append('+').append(k == size ? "" : mark(n, "---", "   "));
            }
            if (k < size) s.append("+\n");
            if (k == size) {
                s.setLength(0);
                continue;
            }
            for (int i = 0; i <= size; i++) {
                s.append(mark(i < size ? plan.line(i, k, 3) : plan.line(i - 1, k, 1), "|", " "));
                if (i == size) break;
                Bay b = plan.bay(i, k);
                char c = b == null ? '.' : (char) ('a' + b.space() % 26);
                s.append(' ').append(b != null && b.wide() ? Character.toUpperCase(c) : c).append(' ');
            }
            s.append('\n');
        }
        for (int i = 0; i < size; i++) s.append('+').append(mark(plan.line(i, 0, 2), "---", "   "));
        return s.append("+").toString();
    }

    private static String mark(Line l, String wall, String none) {
        String to = switch (l == null ? Line.NONE : l) {
            case NONE -> none;
            case ARCH -> none.replace(' ', ':');
            case PARAPET -> none.replace(' ', '=');
            case GRILLE -> none.replace(' ', '#');
            case WALL -> wall;
            case DOOR -> none.length() == 1 ? "D" : " D ";
            case GATE -> none.length() == 1 ? "G" : " G ";
        };
        return to;
    }
}
