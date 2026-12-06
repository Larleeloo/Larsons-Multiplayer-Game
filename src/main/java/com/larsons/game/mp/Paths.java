package com.larsons.game.mp;

import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.World;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.WeakHashMap;

/**
 * The way round what stands in a room - the casino's tables and their
 * chairs, the arcade's cabinets - for the bots (and {@code --open=poker}): a
 * grid over the room's floor, each cell free or not (a solid box at walking
 * height, grown by a player's radius and a little), searched from one spot to
 * another (A*), and the way kept to its corners (each in sight of the next).
 */
final class Paths {

    /** A grid cell's side, metres. */
    static final double CELL = 0.2;
    /** How far clear of anything solid the way keeps: a player's radius and a little. */
    static final double CLEAR = Move.RADIUS + 0.08;

    private Paths() {}

    /** A room's floor as a grid: which cells a player can stand in. */
    private record Grid(double x0, double z0, int nx, int nz, boolean[] free) {
        int cell(double x, double z) {
            int i = (int) Math.floor((x - x0) / CELL), j = (int) Math.floor((z - z0) / CELL);
            return i < 0 || j < 0 || i >= nx || j >= nz ? -1 : j * nx + i;
        }

        double cx(int c) {
            return x0 + (c % nx + 0.5) * CELL;
        }

        double cz(int c) {
            return z0 + (c / nx + 0.5) * CELL;
        }

        boolean open(double x, double z) {
            int c = cell(x, z);
            return c >= 0 && free[c];
        }
    }

    /** Each world's rooms' grids, made the first time a way is found in them. */
    private static final Map<World, Grid[]> GRIDS = new WeakHashMap<>();

    private static synchronized Grid grid(World w, int room) {
        Grid[] rooms = GRIDS.computeIfAbsent(w, k -> new Grid[k.rooms().size()]);
        if (rooms[room] != null) return rooms[room];
        World.Room r = w.rooms().get(room);
        int nx = Math.max(1, (int) Math.ceil((r.maxX() - r.minX()) / CELL));
        int nz = Math.max(1, (int) Math.ceil((r.maxZ() - r.minZ()) / CELL));
        boolean[] free = new boolean[nx * nz];
        Arrays.fill(free, true);
        for (World.Box b : w.boxes()) {
            // (what can be stepped up onto, or walked under, is no wall)
            if (b.maxY() <= Move.STEP + 0.01 || b.minY() >= Move.HEIGHT) continue;
            int i0 = (int) Math.floor((b.minX() - CLEAR - r.minX()) / CELL);
            int i1 = (int) Math.floor((b.maxX() + CLEAR - r.minX()) / CELL);
            int j0 = (int) Math.floor((b.minZ() - CLEAR - r.minZ()) / CELL);
            int j1 = (int) Math.floor((b.maxZ() + CLEAR - r.minZ()) / CELL);
            for (int j = Math.max(0, j0); j <= Math.min(nz - 1, j1); j++) {
                for (int i = Math.max(0, i0); i <= Math.min(nx - 1, i1); i++) {
                    // (a cell is shut when its middle is within the grown box)
                    double x = r.minX() + (i + 0.5) * CELL, z = r.minZ() + (j + 0.5) * CELL;
                    if (x >= b.minX() - CLEAR && x <= b.maxX() + CLEAR && z >= b.minZ() - CLEAR
                            && z <= b.maxZ() + CLEAR) {
                        free[j * nx + i] = false;
                    }
                }
            }
        }
        rooms[room] = new Grid(r.minX(), r.minZ(), nx, nz, free);
        return rooms[room];
    }

    /**
     * The way from (x0, z0) to (x1, z1), both in the room (x0, z0) is in: the corners to walk to, one
     * after another, the last the end (or the free spot nearest it, when it is in something solid);
     * null when there is no way there (or the end is in another room).
     */
    static List<double[]> find(World w, double x0, double z0, double x1, double z1) {
        int room = w.roomAt(x0, z0);
        if (w.roomAt(x1, z1) != room) return null;
        Grid g = grid(w, room);
        int from = nearestFree(g, g.cell(x0, z0), x0, z0);
        int to = nearestFree(g, g.cell(x1, z1), x1, z1);
        if (from < 0 || to < 0) return null;
        int[] came = search(g, from, to);
        if (came == null) return null;
        List<Integer> cells = new ArrayList<>();
        for (int c = to; c != from; c = came[c]) cells.add(c);
        cells.add(from);
        java.util.Collections.reverse(cells);
        // the corners: from where it stands, on to the furthest cell in sight, and so on
        boolean endFree = g.open(x1, z1);
        List<double[]> out = new ArrayList<>();
        double px = x0, pz = z0;
        int i = 0;
        while (i < cells.size() - 1) {
            int far = i + 1;
            for (int k = cells.size() - 1; k > i + 1; k--) {
                if (sight(g, px, pz, g.cx(cells.get(k)), g.cz(cells.get(k)))) {
                    far = k;
                    break;
                }
            }
            if (far == cells.size() - 1) break;
            px = g.cx(cells.get(far));
            pz = g.cz(cells.get(far));
            out.add(new double[]{px, pz});
            i = far;
        }
        int last = cells.get(cells.size() - 1);
        out.add(endFree ? new double[]{x1, z1} : new double[]{g.cx(last), g.cz(last)});
        return out;
    }

    /** Whether the straight line from (ax, az) to (bx, bz) keeps to free cells. */
    private static boolean sight(Grid g, double ax, double az, double bx, double bz) {
        double d = Math.hypot(bx - ax, bz - az);
        int n = Math.max(1, (int) Math.ceil(d / (CELL * 0.4)));
        for (int k = 0; k <= n; k++) {
            double t = k / (double) n;
            if (!g.open(ax + (bx - ax) * t, az + (bz - az) * t)) return false;
        }
        return true;
    }

    /** Cell {@code c} if it is free, else the free cell nearest (x, z) within a few metres; -1: none. */
    private static int nearestFree(Grid g, int c, double x, double z) {
        if (c >= 0 && g.free[c]) return c;
        int ci = (int) Math.floor((x - g.x0) / CELL), cj = (int) Math.floor((z - g.z0) / CELL);
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int r = 1; r <= 20 && best < 0; r++) {
            for (int j = cj - r; j <= cj + r; j++) {
                for (int i = ci - r; i <= ci + r; i++) {
                    if (Math.max(Math.abs(i - ci), Math.abs(j - cj)) != r) continue;
                    if (i < 0 || j < 0 || i >= g.nx || j >= g.nz || !g.free[j * g.nx + i]) continue;
                    int k = j * g.nx + i;
                    double d = Math.hypot(g.cx(k) - x, g.cz(k) - z);
                    if (d < bestD) {
                        bestD = d;
                        best = k;
                    }
                }
            }
        }
        return best;
    }

    /** A* from cell {@code from} to cell {@code to}: each cell's way back, or null when it cannot be reached. */
    private static int[] search(Grid g, int from, int to) {
        int n = g.free.length;
        double[] cost = new double[n];
        Arrays.fill(cost, Double.MAX_VALUE);
        int[] came = new int[n];
        Arrays.fill(came, -1);
        boolean[] done = new boolean[n];
        PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        cost[from] = 0;
        open.add(new double[]{guess(g, from, to), from});
        int[] di = {1, -1, 0, 0, 1, 1, -1, -1}, dj = {0, 0, 1, -1, 1, -1, 1, -1};
        while (!open.isEmpty()) {
            int c = (int) open.poll()[1];
            if (done[c]) continue;
            if (c == to) return came;
            done[c] = true;
            int ci = c % g.nx, cj = c / g.nx;
            for (int k = 0; k < 8; k++) {
                int i = ci + di[k], j = cj + dj[k];
                if (i < 0 || j < 0 || i >= g.nx || j >= g.nz) continue;
                int nb = j * g.nx + i;
                if (!g.free[nb] || done[nb]) continue;
                // (no cutting a corner: both the cells beside a diagonal step free)
                if (k >= 4 && (!g.free[cj * g.nx + i] || !g.free[j * g.nx + ci])) continue;
                double c2 = cost[c] + (k >= 4 ? Math.sqrt(2) : 1);
                if (c2 < cost[nb]) {
                    cost[nb] = c2;
                    came[nb] = c;
                    open.add(new double[]{c2 + guess(g, nb, to), nb});
                }
            }
        }
        return null;
    }

    private static double guess(Grid g, int a, int b) {
        int dx = Math.abs(a % g.nx - b % g.nx), dz = Math.abs(a / g.nx - b / g.nx);
        return Math.max(dx, dz) + (Math.sqrt(2) - 1) * Math.min(dx, dz);
    }

    /**
     * Following a way: where to head for next, going to (tx, tz) - as {@link Bot#waypoint} (through
     * the doorway into the other room), and within a room round what stands in the way.
     */
    static final class Follow {
        private double tx = Double.NaN, tz = Double.NaN;
        private int room = -1, at;
        private List<double[]> corners;

        /** {x, z, leg, corner}: where to head for, the leg as {@link Bot#waypoint}'s, and which corner of the way. */
        double[] next(World w, double x, double z, double tx, double tz) {
            double[] way = Bot.waypoint(w, x, z, tx, tz);
            if (way[2] != 0) {
                corners = null;
                return new double[]{way[0], way[1], way[2], -1};
            }
            int here = w.roomAt(x, z);
            if (corners == null || tx != this.tx || tz != this.tz || here != room) {
                this.tx = tx;
                this.tz = tz;
                room = here;
                at = 0;
                corners = find(w, x, z, tx, tz);
                if (corners == null) corners = List.of(new double[]{tx, tz});
            }
            while (at < corners.size() - 1 && Math.hypot(corners.get(at)[0] - x, corners.get(at)[1] - z) < 0.35) at++;
            double[] c = corners.get(at);
            return new double[]{c[0], c[1], 0, at};
        }

        /** Find the way again next time (stuck on the way: someone stood in it). */
        void again() {
            corners = null;
        }
    }
}
