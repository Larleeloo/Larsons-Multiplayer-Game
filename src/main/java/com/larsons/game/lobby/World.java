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
 *
 * <p><b>Rooms and doorways.</b> A world may be more than one room ({@link
 * Room}): the arcade, and the casino built well away from it. A {@link Portal}
 * is a doorway in one room that opens into another: walking through it from
 * in front ({@link Move}) puts a player at the other room's doorway, moved by
 * the portal's {@code (tx, ty, tz)} - a pure move, never a turn, so they go on
 * the same way they were going. Its back and its sides are only a door frame.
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

    /**
     * A chair to sit in at something usable ({@code usable}: a casino table's id), the {@code index}-th
     * round it: where the sitter's feet go (the chair's middle, on the floor) and the way they face.
     */
    public record Seat(String usable, int index, double x, double y, double z, double yaw) {}

    /** A room: its name ({@code arcade}, {@code casino}) and its floor's extent (its walls' outsides). */
    public record Room(String name, double minX, double minZ, double maxX, double maxZ) {

        public Room {
            if (!(maxX > minX && maxZ > minZ)) throw new IllegalArgumentException("a room with no floor");
        }

        public boolean contains(double x, double z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        /** How far (x, z) is outside it (0 inside). */
        public double distance(double x, double z) {
            double dx = Math.max(0, Math.max(minX - x, x - maxX)), dz = Math.max(0, Math.max(minZ - z, z - maxZ));
            return Math.hypot(dx, dz);
        }
    }

    /**
     * A doorway in room {@code room} into room {@code to}: the middle of its sill at (x, y, z), its front
     * facing {@code yaw} (radians, 0: +z), its opening {@code width} x {@code height}. Walking through it
     * from in front moves a player by (tx, ty, tz): from here to the other room's doorway, whose front
     * faces the other way.
     */
    public record Portal(int room, int to, double x, double y, double z, double yaw, double width, double height,
                         double tx, double ty, double tz) {

        /** The way its front faces: (x, z). */
        public double nx() {
            return StrictMath.sin(yaw);
        }

        public double nz() {
            return StrictMath.cos(yaw);
        }

        /** How far (x, z) is in front of it (negative: behind). */
        public double front(double px, double pz) {
            return (px - x) * nx() + (pz - z) * nz();
        }

        /** How far (x, z) is to its side, along its sill (0: the middle of the opening). */
        public double side(double px, double pz) {
            return (px - x) * nz() - (pz - z) * nx();
        }

        /**
         * Whether going from (x0, z0) to (x1, z1), feet at y, goes through its opening from in front:
         * from in front of it (or on it) to behind it, crossing within its width, the feet within its
         * height.
         */
        public boolean crossed(double x0, double z0, double x1, double z1, double y) {
            double d0 = front(x0, z0), d1 = front(x1, z1);
            if (!(d0 >= 0 && d1 < 0)) return false;
            if (y < this.y - 0.5 || y > this.y + height) return false;
            double t = d0 / (d0 - d1);
            double s = side(x0 + (x1 - x0) * t, z0 + (z1 - z0) * t);
            return Math.abs(s) <= width / 2;
        }
    }

    /** The most of each a world may have (what one message from the host can carry). */
    public static final int MAX_BOXES = 1500, MAX_SPAWNS = 64, MAX_USABLES = 96, MAX_ROOMS = 8, MAX_PORTALS = 16,
            MAX_SEATS = 160;

    private final List<Box> boxes;
    private final List<Spawn> spawns;
    private final List<Usable> usables;
    private final List<Room> rooms;
    private final List<Portal> portals;
    private final List<Seat> seats;
    /** The extent of all its rooms (players are kept inside their room whatever the boxes say). */
    public final double minX, minZ, maxX, maxZ;
    /** Spatial grid over the boxes, for quick queries. */
    private final double cell = 2.0;
    private final int gx, gz;
    private final List<List<Box>> grid;

    /** One room, {@code minX..maxX} by {@code minZ..maxZ}, with no doorways. */
    public World(List<Box> boxes, List<Spawn> spawns, List<Usable> usables,
                 double minX, double minZ, double maxX, double maxZ) {
        this(boxes, spawns, usables, List.of(new Room("arcade", minX, minZ, maxX, maxZ)), List.of());
    }

    /** Its rooms (none overlapping) and the doorways between them. */
    public World(List<Box> boxes, List<Spawn> spawns, List<Usable> usables, List<Room> rooms, List<Portal> portals) {
        this(boxes, spawns, usables, rooms, portals, List.of());
    }

    /** ... and the chairs at its tables. */
    public World(List<Box> boxes, List<Spawn> spawns, List<Usable> usables, List<Room> rooms, List<Portal> portals,
                 List<Seat> seats) {
        if (seats.size() > MAX_SEATS) throw new IllegalArgumentException("a world of " + seats.size() + " seats");
        if (boxes.size() > MAX_BOXES || spawns.size() > MAX_SPAWNS || usables.size() > MAX_USABLES
                || rooms.size() > MAX_ROOMS || portals.size() > MAX_PORTALS) {
            throw new IllegalArgumentException("a world of " + boxes.size() + " boxes, " + spawns.size()
                    + " spawns, " + usables.size() + " usable things, " + rooms.size() + " rooms and "
                    + portals.size() + " doorways is more than one message carries");
        }
        if (rooms.isEmpty()) throw new IllegalArgumentException("a world with no room");
        for (Portal p : portals) {
            if (p.room < 0 || p.room >= rooms.size() || p.to < 0 || p.to >= rooms.size() || p.room == p.to) {
                throw new IllegalArgumentException("a doorway from room " + p.room + " to room " + p.to);
            }
        }
        double lx = Double.MAX_VALUE, lz = Double.MAX_VALUE, hx = -Double.MAX_VALUE, hz = -Double.MAX_VALUE;
        for (Room r : rooms) {
            lx = Math.min(lx, r.minX);
            lz = Math.min(lz, r.minZ);
            hx = Math.max(hx, r.maxX);
            hz = Math.max(hz, r.maxZ);
        }
        this.boxes = List.copyOf(boxes);
        Room first = rooms.get(0);
        this.spawns = spawns.isEmpty() ? List.of(new Spawn((first.minX + first.maxX) / 2, 0,
                (first.minZ + first.maxZ) / 2, 0)) : List.copyOf(spawns);
        this.usables = List.copyOf(usables);
        this.rooms = List.copyOf(rooms);
        this.portals = List.copyOf(portals);
        this.seats = List.copyOf(seats);
        this.minX = lx;
        this.minZ = lz;
        this.maxX = hx;
        this.maxZ = hz;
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

    public List<Room> rooms() {
        return rooms;
    }

    public List<Portal> portals() {
        return portals;
    }

    /** Every chair at a table. */
    public List<Seat> seats() {
        return seats;
    }

    /** The chairs round usable thing {@code usable}, in their order round it. */
    public List<Seat> seats(String usable) {
        List<Seat> out = new ArrayList<>();
        for (Seat s : seats) if (s.usable.equals(usable)) out.add(s);
        out.sort((a, b) -> Integer.compare(a.index, b.index));
        return out;
    }

    /** Chair {@code index} round {@code usable}, or null. */
    public Seat seat(String usable, int index) {
        for (Seat s : seats) if (s.index == index && s.usable.equals(usable)) return s;
        return null;
    }

    /** The usable thing called {@code id}, or null. */
    public Usable usable(String id) {
        for (Usable u : usables) if (u.id.equals(id)) return u;
        return null;
    }

    /** The room (x, z) is in: the one it is inside, else the nearest (its number in {@link #rooms}). */
    public int roomAt(double x, double z) {
        if (rooms.size() == 1) return 0;
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < rooms.size(); i++) {
            double d = rooms.get(i).distance(x, z);
            if (d == 0) return i;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /** The room {@code name} names (its number in {@link #rooms}), or -1. */
    public int room(String name) {
        for (int i = 0; i < rooms.size(); i++) if (rooms.get(i).name.equals(name)) return i;
        return -1;
    }

    /** The doorway in room {@code room} into room {@code to}, or null. */
    public Portal portal(int room, int to) {
        for (Portal p : portals) if (p.room == room && p.to == to) return p;
        return null;
    }

    /** The first doorway in room {@code room} (into anywhere), or null. */
    public Portal portalIn(int room) {
        for (Portal p : portals) if (p.room == room) return p;
        return null;
    }

    /** The doorway going from (x0, z0) to (x1, z1), feet at y, goes through from in front, or null. */
    public Portal crossing(double x0, double z0, double x1, double z1, double y) {
        if (portals.isEmpty()) return null;
        int room = roomAt(x0, z0);
        for (Portal p : portals) if (p.room == room && p.crossed(x0, z0, x1, z1, y)) return p;
        return null;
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

    /** How near the place a thing is used from one stands right at it, metres. */
    private static final double CLOSE = 0.6;

    /** The usable thing {@code (x, z)} is within reach of and facing most nearly, or null. */
    public Usable usableAt(double x, double z, double yaw) {
        Usable best = null;
        double bestScore = Double.MAX_VALUE;
        double fx = Math.sin(yaw), fz = Math.cos(yaw);
        for (Usable u : usables) {
            double dx = u.x() - x, dz = u.z() - z;
            double d = Math.hypot(dx, dz);
            if (d > u.radius()) continue;
            // looking towards it (within about 70 degrees), the nearer the better; right up against it its place is beside or
            // under one's feet, and what counts is to look the way one does who uses it
            double facing = d < 1e-6 ? 1 : (dx * fx + dz * fz) / d, there = Math.sin(u.facing()) * fx + Math.cos(u.facing()) * fz;
            if (d < CLOSE) facing = d < CLOSE / 4 ? there : Math.max(facing, there);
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
        w.u8(rooms.size());
        for (Room r : rooms) w.str(r.name, 32).f32((float) r.minX).f32((float) r.minZ).f32((float) r.maxX).f32((float) r.maxZ);
        w.u8(portals.size());
        for (Portal p : portals) {
            w.u8(p.room).u8(p.to).f32((float) p.x).f32((float) p.y).f32((float) p.z).i16(Wire.packAngle(p.yaw));
            w.f32((float) p.width).f32((float) p.height).f32((float) p.tx).f32((float) p.ty).f32((float) p.tz);
        }
        w.u8(seats.size());
        for (Seat s : seats) {
            w.str(s.usable, 64).u8(s.index).f32((float) s.x).f32((float) s.y).f32((float) s.z)
                    .i16(Wire.packAngle(s.yaw));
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
            int nr = r.u8();
            if (nr > MAX_ROOMS) throw new Wire.Malformed("a world of " + nr + " rooms");
            List<Room> rooms = new ArrayList<>(nr);
            for (int i = 0; i < nr; i++) rooms.add(new Room(r.str(32), r.f32(), r.f32(), r.f32(), r.f32()));
            int np = r.u8();
            if (np > MAX_PORTALS) throw new Wire.Malformed("a world of " + np + " doorways");
            List<Portal> portals = new ArrayList<>(np);
            for (int i = 0; i < np; i++) {
                int room = r.u8(), to = r.u8();
                double x = r.f32(), y = r.f32(), z = r.f32(), yaw = (float) Wire.unpackAngle(r.u16());
                portals.add(new Portal(room, to, x, y, z, yaw, r.f32(), r.f32(), r.f32(), r.f32(), r.f32()));
            }
            int nc = r.u8();
            if (nc > MAX_SEATS) throw new Wire.Malformed("a world of " + nc + " seats");
            List<Seat> seats = new ArrayList<>(nc);
            for (int i = 0; i < nc; i++) {
                String usable = r.str(64);
                int index = r.u8();
                double x = r.f32(), y = r.f32(), z = r.f32();
                seats.add(new Seat(usable, index, x, y, z, (float) Wire.unpackAngle(r.u16())));
            }
            if (rooms.isEmpty()) rooms.add(new Room("arcade", minX, minZ, maxX, maxZ));
            return new World(boxes, spawns, usables, rooms, portals, seats);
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
