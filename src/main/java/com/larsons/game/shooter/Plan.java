package com.larsons.game.shooter;

import java.util.ArrayList;
import java.util.List;

/**
 * The plan of a room with a roof, and what is built after it. It is a grid of cells {@link #SPAN} metres wide. A cell is earth, or it
 * belongs to a space (a nave, an aisle, a chamber), and to a bay of that: what one vault covers, one cell that is low or two by one or two
 * by two that are high. On the lines between the cells stand walls, arches, doors ({@link Line}), and where lines cross stand the columns.
 *
 * <p>Whoever plans the room ({@link Indoors}) says which cells belong together and what is on some of the lines; the rest follows ({@link
 * #lines}), and so do the pieces that go there ({@link #build}): 3D-Modeling's {@code looter_shooter/masonry.py} says how those fit.
 */
final class Plan {

    /** How far apart the lines are, metres; how far a wall's face is from its line; the capitals' height; how high a wall's lower layer goes and the one on top of it. */
    static final double SPAN = 4.2, HALF = SPAN / 2, BAND = 0.30, TOP = 2.8, LAYER = 5.04, MORE = 2.1;

    /** What is on a line between two cells: nothing (it is in the midst of a bay, or of the earth), an arch, one with a parapet or a grille in it, a wall, one with a door in it, a gate of the room. */
    enum Line {
        NONE, ARCH, PARAPET, GRILLE, WALL, DOOR, GATE;

        /** Whether there is an arch, that columns carry. */
        boolean arch() {
            return this == ARCH || this == PARAPET || this == GRILLE;
        }

        /** Whether one gets through. */
        boolean through() {
            return this == ARCH || this == DOOR || this == NONE;
        }
    }

    /** What one vault covers: its first cell, how many cells wide and deep it is. */
    record Bay(int x, int z, int w, int d, int space) {
        boolean wide() {
            return w > 1 || d > 1;
        }

        double midX(Plan p) {
            return p.x0 + (x + w / 2.0) * SPAN;
        }

        double midZ(Plan p) {
            return p.z0 + (z + d / 2.0) * SPAN;
        }
    }

    /** The four ways from a cell, a quarter turn each: +z, +x, -z, -x; way {@code d} is where one looks who is turned by {@code d} quarters. */
    static final int[] DX = {0, 1, 0, -1}, DZ = {1, 0, -1, 0};

    final int wide, deep;
    /** Where the grid begins. */
    final double x0, z0;
    final List<Bay> bays = new ArrayList<>();
    /** For each cell: its bay's number, -1: earth. */
    private final int[] bay;
    /** The lines before each cell along x (one more column than there are cells), and along z (one more row). */
    private final Line[] west, north;

    Plan(int wide, int deep) {
        this.wide = wide;
        this.deep = deep;
        x0 = -wide * HALF;
        z0 = -deep * HALF;
        bay = new int[wide * deep];
        java.util.Arrays.fill(bay, -1);
        west = new Line[(wide + 1) * deep];
        north = new Line[wide * (deep + 1)];
    }

    // ---- cells

    boolean inside(int i, int k) {
        return i >= 0 && k >= 0 && i < wide && k < deep;
    }

    /** The bay cell (i, k) belongs to; null: it is earth, or not in the plan at all. */
    Bay bay(int i, int k) {
        return !inside(i, k) || bay[k * wide + i] < 0 ? null : bays.get(bay[k * wide + i]);
    }

    /** The space it belongs to; -1: none. */
    int space(int i, int k) {
        Bay b = bay(i, k);
        return b == null ? -1 : b.space;
    }

    double x(int i) {
        return x0 + (i + 0.5) * SPAN;
    }

    double z(int k) {
        return z0 + (k + 0.5) * SPAN;
    }

    /** Whether all of these cells are earth still. */
    boolean free(int i, int k, int w, int d) {
        for (int b = k; b < k + d; b++) for (int a = i; a < i + w; a++) if (!inside(a, b) || bay[b * wide + a] >= 0) return false;
        return true;
    }

    /** A bay of space {@code space} from cell (i, k) on, if there is still earth: one cell, or two by one, one by two, two by two. */
    boolean dig(int space, int i, int k, int w, int d) {
        if (!free(i, k, w, d)) return false;
        for (int b = k; b < k + d; b++) for (int a = i; a < i + w; a++) bay[b * wide + a] = bays.size();
        bays.add(new Bay(i, k, w, d, space));
        return true;
    }

    // ---- lines

    /** What is on side {@code d} of cell (i, k); null: nothing has been said of it yet. */
    Line line(int i, int k, int d) {
        return d == 3 ? west[k * (wide + 1) + i] : d == 1 ? west[k * (wide + 1) + i + 1] : d == 2 ? north[k * wide + i] : north[(k + 1) * wide + i];
    }

    void line(int i, int k, int d, Line is) {
        if (d == 3) west[k * (wide + 1) + i] = is;
        else if (d == 1) west[k * (wide + 1) + i + 1] = is;
        else if (d == 2) north[k * wide + i] = is;
        else north[(k + 1) * wide + i] = is;
    }

    /** Whatever nobody has spoken of: walls toward the earth and between two spaces, arches within one, and nothing in the midst of a bay. */
    void lines() {
        for (int k = 0; k < deep; k++) {
            for (int i = 0; i < wide; i++) {
                for (int d = 0; d < 4; d++) {
                    Bay a = bay(i, k), b = bay(i + DX[d], k + DZ[d]);
                    if (a == b) line(i, k, d, Line.NONE);
                    else if (a == null || b == null) {
                        if (line(i, k, d) != Line.GATE) line(i, k, d, Line.WALL);
                    } else if (line(i, k, d) == null) line(i, k, d, a.space == b.space ? Line.ARCH : Line.WALL);
                }
            }
        }
    }

    /** What is on the line that leaves crossing (i, k) - the corner before cell (i, k) - by way {@code d}; NONE outside the plan as well. */
    private Line from(int i, int k, int d) {
        int a = d == 3 ? i - 1 : i, b = d == 2 ? k - 1 : k;
        if (d % 2 == 1) return a < 0 || a >= wide ? Line.NONE : north[b * wide + a];
        return b < 0 || b >= deep ? Line.NONE : west[b * (wide + 1) + a];
    }

    // ---- what is built

    /** All walls, arches, columns and vaults of it, and the floors, of pieces of style {@code style}, into {@code room}. */
    void build(Layout room, String style, Taste taste) {
        for (Bay b : bays) {
            vault(room, style, taste, b);
            if (b.wide()) for (int d = 0; d < 4; d++) upper(room, style, taste, b, d);
        }
        for (int k = 0; k <= deep; k++) {
            for (int i = 0; i <= wide; i++) {
                if (k < deep) line(room, style, taste, i - 1, k, i, k, 1);
                if (i < wide) line(room, style, taste, i, k - 1, i, k, 0);
                boolean pillar = crossing(room, style, taste, i, k);
                plinth(room, style, taste, i, k, pillar);
            }
        }
        for (int k = 0; k < deep; k++) {
            for (int i = 0; i < wide; i++) {
                if (bay(i, k) == null) continue;
                floor(room, style, taste, i, k);
                if (taste.wet(i, k)) quays(room, style, taste, i, k);
            }
        }
    }

    /** What the planner has to say of single pieces: each may be given another name than the plain one ({@code "wall"}, {@code "vault"}, {@code "floor"}). */
    interface Taste {
        /** The wall on side {@code d} of cell (i, k), seen from there; {@code earth}: nothing but earth is behind it. */
        String wall(int i, int k, int d, boolean earth);

        /** A wall two cells long on side {@code d} of a high bay; {@code earth}: nothing but earth is behind all of it. */
        String broad(Bay b, int d, boolean earth);

        /** What is over all that stands on that side, up to the high vault; {@code two}: it is two cells long. */
        String upper(Bay b, int d, boolean two);

        String vault(Bay b);

        String floor(int i, int k);

        /** Whether that cell lies under water. */
        boolean wet(int i, int k);

        /** A number of its own for each piece, 0 to 1. */
        double chance(int a, int b, int c);
    }

    private static void put(Layout room, String piece, double x, double z, int quarters, double shade) {
        room.put(new Layout.Copy(piece, x, 0, z, quarters * (Math.PI / 2), 1, false, shade));
    }

    private void vault(Layout room, String style, Taste taste, Bay b) {
        String name = b.w * b.d == 4 ? "great " : b.wide() ? "wide " : "";
        int turn = (int) (taste.chance(b.x, b.z, 501) * 4);
        if (b.w * b.d == 2) turn = (b.w == 2 ? 0 : 1) + turn / 2 * 2;
        String what = taste.vault(b);
        put(room, style + " " + name + what, b.midX(this), b.midZ(this), turn, taste.chance(b.x, b.z, 502));
    }

    /** What stands on the line between cell (a, b) and cell (i, k), which is its neighbour by way {@code way} (0 or 1). */
    private void line(Layout room, String style, Taste taste, int a, int b, int i, int k, int way) {
        Bay p = bay(a, b), q = bay(i, k);
        if (p == q) return;
        boolean in = p != null;
        Line is = in ? line(a, b, way) : line(i, k, way + 2);
        double x = x0 + (way == 1 ? i : i + 0.5) * SPAN, z = z0 + (way == 0 ? k : k + 0.5) * SPAN, shade = taste.chance(i, k, 510 + way);
        // (an arch over two cells, between two high bays that face each other)
        if (is.arch() && twin(p, q, way)) {
            if (is == Line.ARCH && (way == 1 ? k == q.z : i == q.x)) put(room, style + " wide arch", way == 1 ? x : x + HALF, way == 1 ? z + HALF : z, way, shade);
            return;
        }
        boolean high = p != null && p.wide() || q != null && q.wide();
        if (is.arch()) {
            put(room, style + (high ? " arch under" : " arch"), x, z, way, shade);
            if (is == Line.PARAPET) put(room, style + " parapet", x, z, way + (shade < 0.5 ? 2 : 0), shade);
            if (is == Line.GRILLE) put(room, style + " grille", x, z, way + (shade < 0.5 ? 2 : 0), shade);
        } else if (is == Line.DOOR) {
            put(room, style + " door", x, z, way, shade);
        }
        // each side of a wall is a face of its own; what looks back at cell (a, b) looks against the way
        for (int side = 0; side < 2; side++) {
            Bay here = side == 0 ? p : q, there = side == 0 ? q : p;
            if (here == null) continue;
            int u = side == 0 ? a : i, v = side == 0 ? b : k, d = side == 0 ? way : way + 2, looks = d + 2;
            if (broad(here, d)) {
                // (one face for both cells of that side)
                if (way == 1 ? v != here.z : u != here.x) continue;
                boolean earth = there == null && (way == 1 ? bay(side == 0 ? i : a, v + 1) : bay(u + 1, side == 0 ? k : b)) == null;
                put(room, style + " " + (is == Line.GATE ? "wide gate" : taste.broad(here, d, earth)), way == 1 ? x : x + HALF, way == 1 ? z + HALF : z, looks, taste.chance(u * 4 + d, v, 514));
            } else if (is == Line.WALL) {
                put(room, style + " " + taste.wall(u, v, d, there == null), x, z, looks, taste.chance(u * 4 + d, v, 512));
            } else if (is == Line.GATE) {
                put(room, style + " gate", x, z, looks, shade);
            }
        }
    }

    /** What is over the walls and arches on side {@code d} of a high bay, up to its vault. */
    private void upper(Layout room, String style, Taste taste, Bay b, int d) {
        boolean two = d % 2 == 0 ? b.w == 2 : b.d == 2;
        int i = d == 1 ? b.x + b.w - 1 : b.x, k = d == 0 ? b.z + b.d - 1 : b.z;
        Bay there = bay(i + DX[d], k + DZ[d]);
        if (line(i, k, d).arch() && twin(b, there, d % 2)) return;
        double x = b.midX(this) + DX[d] * b.w * HALF, z = b.midZ(this) + DZ[d] * b.d * HALF;
        put(room, style + " " + taste.upper(b, d, two), x, z, d + 2, taste.chance(b.x * 4 + d, b.z, 513));
    }

    /** Whether side {@code d} of bay {@code b} is two cells long, and the same thing, a wall or a gate, stands there all along it. */
    boolean broad(Bay b, int d) {
        if (d % 2 == 0 ? b.w < 2 : b.d < 2) return false;
        int i = d == 1 ? b.x + b.w - 1 : b.x, k = d == 0 ? b.z + b.d - 1 : b.z;
        Line one = line(i, k, d), other = d % 2 == 0 ? line(i + 1, k, d) : line(i, k + 1, d);
        return one == other && (one == Line.WALL || one == Line.GATE);
    }

    /** Whether two high bays meet along two cells of both. */
    private static boolean twin(Bay p, Bay q, int way) {
        if (p == null || q == null) return false;
        return way == 1 ? p.d == 2 && q.d == 2 && p.z == q.z : p.w == 2 && q.w == 2 && p.x == q.x;
    }

    /** The column where lines cross at the corner before cell (i, k); whether there is one. */
    private boolean crossing(Layout room, String style, Taste taste, int i, int k) {
        Bay[] round = {bay(i, k), bay(i, k - 1), bay(i - 1, k - 1), bay(i - 1, k)};
        if (round[0] == round[1] && round[1] == round[2] && round[2] == round[3]) return false;
        double x = x0 + i * SPAN, z = z0 + k * SPAN, shade = taste.chance(i, k, 520);
        int sides = 0, walls = 0;
        for (int d = 0; d < 4; d++) {
            Line l = from(i, k, d);
            if (l.arch()) sides |= 1 << d;
            else if (l != Line.NONE) walls |= 1 << d;
        }
        // in the midst of the side of a high bay
        boolean under = false, only = false;
        for (int d = 0; d < 4; d++) {
            // the two cells on that side of the crossing are one bay
            Bay one = round[new int[]{0, 0, 1, 2}[d]], other = round[new int[]{3, 1, 2, 3}[d]];
            if (one == null || one != other) continue;
            Bay p = round[new int[]{1, 3, 0, 1}[d]], q = round[new int[]{2, 2, 3, 0}[d]];
            if (p != null && p == q) under = true;
            int along = 1 << (d + 1) % 4 | 1 << (d + 3) % 4;
            if ((walls & along) != along) continue;
            if (!broad(one, (d + 2) % 4)) put(room, style + " lesene", x, z, d, shade);
            only |= (sides | walls & ~along) == 0;
        }
        // (nothing carries the middle of a wide arch, and a wall without a seam needs no pier)
        if (only || under && walls == 0) return false;
        int n = Integer.bitCount(sides);
        String name = " pier";
        int turn = 0;
        if (n == 4) {
            name = " column";
            turn = (int) (shade * 4);
        } else if (n == 3) {
            name = " pier 3";
            turn = Integer.numberOfTrailingZeros(~sides & 15) + 2;
        } else if (n == 2 && (sides == 5 || sides == 10)) {
            name = " pier 2 across";
            turn = sides == 10 ? 0 : 1;
        } else if (n == 2) {
            name = " pier 2";
            turn = sides == 9 ? 3 : Integer.numberOfTrailingZeros(sides);
        } else if (n == 1) {
            name = " pier 1";
            turn = Integer.numberOfTrailingZeros(sides);
        }
        put(room, style + name, x, z, turn, shade);
        return true;
    }

    /** Where water ends there is a kerb: on every side of a cell under water but where it goes on into the next. */
    private void quays(Layout room, String style, Taste taste, int i, int k) {
        for (int d = 0; d < 4; d++) {
            if (goesOn(taste, i, k, d)) continue;
            put(room, style + " quay", x(i) + DX[d] * HALF, z(k) + DZ[d] * HALF, d + 2, taste.chance(i * 4 + d, k, 532));
        }
    }

    /** Whether the water in cell (i, k) goes on into the next one on side {@code d}. */
    private boolean goesOn(Taste taste, int i, int k, int d) {
        Line l = line(i, k, d);
        return (l == Line.NONE || l == Line.ARCH) && inside(i + DX[d], k + DZ[d]) && taste.wet(i + DX[d], k + DZ[d]);
    }

    /** What a column stands on that stands in water, and what is at the corner of a kerb: at the corner before cell (i, k); {@code pillar}: a column stands there. */
    private void plinth(Layout room, String style, Taste taste, int i, int k, boolean pillar) {
        int wet = 0;
        boolean kerb = false;
        for (int c = 0; c < 4; c++) {
            int a = c % 2 == 0 ? i : i - 1, b = c / 2 == 0 ? k : k - 1;
            if (!inside(a, b) || bay(a, b) == null || !taste.wet(a, b)) continue;
            wet++;
            // (its two sides that meet here)
            kerb |= !goesOn(taste, a, b, c % 2 == 0 ? 3 : 1) || !goesOn(taste, a, b, c / 2 == 0 ? 2 : 0);
        }
        if (wet > 0 && (pillar || kerb)) put(room, style + " plinth", x0 + i * SPAN, z0 + k * SPAN, (int) (4 * taste.chance(i, k, 533)), taste.chance(i, k, 534));
    }

    private void floor(Layout room, String style, Taste taste, int i, int k) {
        int walls = 0;
        for (int d = 0; d < 4; d++) {
            Line l = line(i, k, d);
            if (l != Line.NONE && !l.arch()) walls |= 1 << d;
        }
        String what = taste.floor(i, k);
        double shade = taste.chance(i, k, 530);
        int turn = 0;
        if (what.equals("floor")) {
            int n = Integer.bitCount(walls);
            if (n == 1) {
                what = "floor 1";
                turn = Integer.numberOfTrailingZeros(walls) + 2;
            } else if (n == 2 && (walls == 5 || walls == 10)) {
                what = "floor 2 across";
                turn = walls == 5 ? 0 : 1;
            } else if (n == 2) {
                what = "floor 2";
                turn = (walls == 9 ? 3 : Integer.numberOfTrailingZeros(walls)) + 3;
            } else if (n == 3) {
                what = "floor 3";
                turn = Integer.numberOfTrailingZeros(~walls & 15);
            } else if (n == 4) {
                what = "floor 4";
            }
        } else {
            turn = (int) (shade * 4);
        }
        put(room, style + " " + what, x(i), z(k), turn, shade);
    }
}
