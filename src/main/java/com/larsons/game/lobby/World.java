package com.larsons.game.lobby;

import com.larsons.game.net.Wire;

import java.util.ArrayList;
import java.util.List;

/**
 * The lobby as the simulation sees it: a floor at height 0, solid boxes
 * (walls, counters, the arcade cabinets, tables...), the places players
 * appear, and the things they can walk up to and use. The same on the host
 * and on every client, so a client's prediction of its own player agrees
 * with the host.
 *
 * <p>Made from the arcade room's model ({@code COL_*}, {@code SPAWN_*} and
 * {@code USE_*} markers, see {@code mp/RoomLayout}), or {@link #fallback}
 * when the model is not there.
 */
public final class World {

    /** A solid box, axis-aligned, in metres. */
    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {

        public Box {
            if (maxX < minX || maxY < minY || maxZ < minZ) throw new IllegalArgumentException("inside-out box");
        }

        public static Box of(double cx, double cz, double w, double d, double minY, double maxY) {
            return new Box(cx - w / 2, minY, cz - d / 2, cx + w / 2, maxY, cz + d / 2);
        }
    }

    /** Where a player appears, facing {@code yaw}. */
    public record Spawn(double x, double y, double z, double yaw) {}

    /**
     * Something to walk up to and use: an arcade cabinet (its mini game, later),
     * the wardrobe mirror... {@code kind} says which, {@code id} which one.
     */
    public record Usable(String kind, String id, String label, double x, double y, double z, double radius,
                         double facing) {}

    /** The most of each a world may have (what one message from the host can carry). */
    public static final int MAX_BOXES = 1500, MAX_SPAWNS = 64, MAX_USABLES = 96;

    private final List<Box> boxes;
    private final List<Spawn> spawns;
    private final List<Usable> usables;
    /** The room's extent (players are kept inside it whatever the boxes say). */
    public final double minX, minZ, maxX, maxZ;
    /** Spatial grid over the boxes, for quick queries. */
    private final double cell = 2.0;
    private final int gx, gz;
    private final List<List<Box>> grid;

    public World(List<Box> boxes, List<Spawn> spawns, List<Usable> usables,
                 double minX, double minZ, double maxX, double maxZ) {
        if (boxes.size() > MAX_BOXES || spawns.size() > MAX_SPAWNS || usables.size() > MAX_USABLES) {
            throw new IllegalArgumentException("a world of " + boxes.size() + " boxes, " + spawns.size()
                    + " spawns and " + usables.size() + " usable things is more than one message carries");
        }
        if (!(maxX > minX && maxZ > minZ)) throw new IllegalArgumentException("a room with no floor");
        this.boxes = List.copyOf(boxes);
        this.spawns = spawns.isEmpty() ? List.of(new Spawn((minX + maxX) / 2, 0, (minZ + maxZ) / 2, 0))
                : List.copyOf(spawns);
        this.usables = List.copyOf(usables);
        this.minX = minX;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxZ = maxZ;
        gx = Math.max(1, (int) Math.ceil((maxX - minX) / cell));
        gz = Math.max(1, (int) Math.ceil((maxZ - minZ) / cell));
        grid = new ArrayList<>(gx * gz);
        for (int i = 0; i < gx * gz; i++) grid.add(new ArrayList<>());
        for (Box b : this.boxes) {
            int x0 = cx(b.minX), x1 = cx(b.maxX), z0 = cz(b.minZ), z1 = cz(b.maxZ);
            for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) grid.get(z * gx + x).add(b);
        }
    }

    private int cx(double x) {
        return Math.max(0, Math.min(gx - 1, (int) Math.floor((x - minX) / cell)));
    }

    private int cz(double z) {
        return Math.max(0, Math.min(gz - 1, (int) Math.floor((z - minZ) / cell)));
    }

    public List<Box> boxes() {
        return boxes;
    }

    public List<Spawn> spawns() {
        return spawns;
    }

    public List<Usable> usables() {
        return usables;
    }

    /** The boxes near the circle at (x, z) of radius r (each once; possibly some farther). */
    public List<Box> near(double x, double z, double r) {
        int x0 = cx(x - r), x1 = cx(x + r), z0 = cz(z - r), z1 = cz(z + r);
        if (x0 == x1 && z0 == z1) return grid.get(z0 * gx + x0);
        List<Box> out = new ArrayList<>();
        for (int gz2 = z0; gz2 <= z1; gz2++) {
            for (int gx2 = x0; gx2 <= x1; gx2++) {
                for (Box b : grid.get(gz2 * gx + gx2)) if (!out.contains(b)) out.add(b);
            }
        }
        return out;
    }

    /** The spawn for the {@code n}th player to arrive (they take turns round the spawns). */
    public Spawn spawn(int n) {
        return spawns.get(Math.floorMod(n, spawns.size()));
    }

    /** The usable thing {@code (x, z)} is within reach of and facing most nearly, or null. */
    public Usable usableAt(double x, double z, double yaw) {
        Usable best = null;
        double bestScore = Double.MAX_VALUE;
        double fx = Math.sin(yaw), fz = Math.cos(yaw);
        for (Usable u : usables) {
            double dx = u.x() - x, dz = u.z() - z;
            double d = Math.hypot(dx, dz);
            if (d > u.radius()) continue;
            // looking towards it (within about 70 degrees), the nearer the better
            double facing = d < 1e-6 ? 1 : (dx * fx + dz * fz) / d;
            if (facing < 0.35) continue;
            double score = d * (2 - facing);
            if (score < bestScore) {
                bestScore = score;
                best = u;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ on the wire

    /**
     * As the host sends it to each player when they join: a player simulates
     * their own movement in the host's room, number for number, whatever their
     * own copy of the room's model says.
     */
    public void write(Wire.Writer w) {
        w.f32((float) minX).f32((float) minZ).f32((float) maxX).f32((float) maxZ);
        w.i16(boxes.size());
        for (Box b : boxes) {
            w.f32((float) b.minX).f32((float) b.minY).f32((float) b.minZ);
            w.f32((float) b.maxX).f32((float) b.maxY).f32((float) b.maxZ);
        }
        w.u8(spawns.size());
        for (Spawn s : spawns) w.f32((float) s.x).f32((float) s.y).f32((float) s.z).i16(Wire.packAngle(s.yaw));
        w.u8(usables.size());
        for (Usable u : usables) {
            w.str(u.kind, 32).str(u.id, 64).str(u.label, 96);
            w.f32((float) u.x).f32((float) u.y).f32((float) u.z).f32((float) u.radius).i16(Wire.packAngle(u.facing));
        }
    }

    public static World read(Wire.Reader r) {
        double minX = r.f32(), minZ = r.f32(), maxX = r.f32(), maxZ = r.f32();
        int nb = r.u16();
        if (nb > MAX_BOXES) throw new Wire.Malformed("a world of " + nb + " boxes");
        try {
            List<Box> boxes = new ArrayList<>(nb);
            for (int i = 0; i < nb; i++) boxes.add(new Box(r.f32(), r.f32(), r.f32(), r.f32(), r.f32(), r.f32()));
            int ns = r.u8();
            List<Spawn> spawns = new ArrayList<>(ns);
            for (int i = 0; i < ns; i++) {
                double x = r.f32(), y = r.f32(), z = r.f32();
                spawns.add(new Spawn(x, y, z, (float) Wire.unpackAngle(r.u16())));
            }
            int nu = r.u8();
            List<Usable> usables = new ArrayList<>(nu);
            for (int i = 0; i < nu; i++) {
                String kind = r.str(32), id = r.str(64), label = r.str(96);
                double x = r.f32(), y = r.f32(), z = r.f32(), radius = r.f32();
                usables.add(new Usable(kind, id, label, x, y, z, radius, (float) Wire.unpackAngle(r.u16())));
            }
            return new World(boxes, spawns, usables, minX, minZ, maxX, maxZ);
        } catch (IllegalArgumentException e) {
            throw new Wire.Malformed(e.getMessage());
        }
    }

    /**
     * This world with every number rounded as the wire rounds it: the host
     * simulates in this one, so it and its players have exactly the same room.
     */
    public World quantized() {
        Wire.Writer w = new Wire.Writer(1024);
        write(w);
        return read(new Wire.Reader(w.toBytes()));
    }

    /**
     * A plain room, for when the arcade's model is missing (and the tests):
     * 30 x 20 metres, its four walls, and a row of cabinets.
     */
    public static World fallback() {
        double w = 30, d = 20, h = 5, t = 0.4;
        List<Box> b = new ArrayList<>();
        b.add(new Box(-w / 2 - t, 0, -d / 2 - t, w / 2 + t, h, -d / 2));
        b.add(new Box(-w / 2 - t, 0, d / 2, w / 2 + t, h, d / 2 + t));
        b.add(new Box(-w / 2 - t, 0, -d / 2, -w / 2, h, d / 2));
        b.add(new Box(w / 2, 0, -d / 2, w / 2 + t, h, d / 2));
        List<Usable> use = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            double x = -7.5 + i * 3;
            b.add(Box.of(x, -8.6, 0.8, 0.9, 0, 1.9));
            use.add(new Usable("cabinet", "cabinet_" + (i + 1), "Arcade cabinet " + (i + 1), x, 0, -7.6, 1.4,
                    Math.PI));
        }
        // a low stage to step up onto
        b.add(new Box(8, 0, 4, 13, 0.3, 9));
        List<Spawn> s = new ArrayList<>();
        for (int i = 0; i < 8; i++) s.add(new Spawn(-3 + (i % 4) * 2, 0, 3 + (i / 4) * 2, Math.PI));
        return new World(b, s, use, -w / 2, -d / 2, w / 2, d / 2);
    }
}
