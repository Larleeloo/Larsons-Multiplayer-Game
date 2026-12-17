package com.larsons.game.lobby;

/**
 * How a player moves: one fixed tick at a time, from an input and the world.
 * The host runs it on every player and each client runs it on its own player
 * ahead of the host (prediction), so it must give the same answer for the
 * same numbers - no clocks, no randomness, nothing but the state, the input
 * and the {@link World}.
 *
 * <p>The player is an upright cylinder ({@link #RADIUS}, {@link #HEIGHT} or
 * {@link #CROUCH_HEIGHT} tall) standing on the floor or on a box's top. The
 * speeds are the 3D models' own gaits (a walk of 1.7 m/s, a run of 4.2, a
 * sprint of 7.0, a crouched walk of 1.8), so the feet do not slide.
 */
public final class Move {

    private Move() {}

    /** Seconds in one simulation tick (60 a second). */
    public static final double TICK = 1.0 / 60;
    public static final int TICK_RATE = 60;

    public static final double RADIUS = 0.30;
    public static final double HEIGHT = 1.78;
    public static final double CROUCH_HEIGHT = 1.20;
    /** Eye height standing and crouched, above the feet. */
    public static final double EYE = 1.62, CROUCH_EYE = 1.08;

    public static final double WALK_SPEED = 1.7;
    public static final double RUN_SPEED = 4.2;
    public static final double SPRINT_SPEED = 7.0;
    public static final double CROUCH_SPEED = 1.8;
    /** Backwards is slower than forwards (a run backwards is a jog). */
    public static final double BACK_FACTOR = 0.7;

    public static final double GROUND_ACCEL = 36;
    public static final double GROUND_DECEL = 30;
    public static final double AIR_ACCEL = 6;
    public static final double GRAVITY = 20;
    /** Take-off speed: about 0.8 m up and 0.56 s in the air, the jump animation's own flight. */
    public static final double JUMP_SPEED = 5.6;
    /** The highest step walked up without a jump (a stage, a kerb), metres. */
    public static final double STEP = 0.36;
    /** How far below the feet the ground may drop and still be stood on (walking down a step). */
    public static final double SNAP = 0.30;
    /** In the air, a top this little above the feet is still landed on (a jump that just makes a ledge). */
    public static final double AIR_STEP = 0.12;
    public static final double MAX_FALL = 30;

    /**
     * Play {@code in} on {@code s} for one tick in {@code w}. Trigonometry is
     * {@link StrictMath}'s, which gives the same bits on every machine, so a
     * player on one computer and the host on another agree exactly.
     */
    public static void step(World w, PlayerState s, PlayerInput in) {
        s.yaw = in.yaw;
        s.pitch = (float) Math.max(-1.45, Math.min(1.45, in.pitch));
        boolean pressed = in.has(PlayerInput.JUMP) && (s.lastButtons & PlayerInput.JUMP) == 0;
        s.lastButtons = in.buttons;
        if (s.seated || s.atTable) {
            // in a chair, or at the air hockey table: held there (the host lets them go), the head free to look round
            s.vx = s.vy = s.vz = 0;
            s.onGround = true;
            s.crouching = s.sprinting = s.walking = false;
            s.emote = 0;
            s.emoteLeft = 0;
            return;
        }

        // crouching: down at once, up only where there is room to stand
        if (in.has(PlayerInput.CROUCH)) {
            s.crouching = true;
        } else if (s.crouching && fits(w, s.x, s.y, s.z, HEIGHT)) {
            s.crouching = false;
        }

        double mx = in.moveX, mz = in.moveZ;
        double len = StrictMath.hypot(mx, mz);
        if (len > 1) {
            mx /= len;
            mz /= len;
            len = 1;
        }
        boolean moving = len > 0.05;
        s.walking = !s.crouching && in.has(PlayerInput.WALK);
        s.sprinting = moving && !s.crouching && !s.walking && in.has(PlayerInput.SPRINT) && mz > 0.5 * len;
        double speed = s.crouching ? CROUCH_SPEED : s.walking ? WALK_SPEED : s.sprinting ? SPRINT_SPEED : RUN_SPEED;
        // a stick pushed part way goes slower; backwards is slower still
        double back = mz < 0 ? 1 - (1 - BACK_FACTOR) * (-mz / Math.max(len, 1e-9)) : 1;
        double target = moving ? speed * Math.min(1, len) * back : 0;

        double fx = StrictMath.sin(in.yaw), fz = StrictMath.cos(in.yaw);
        double rx = -fz, rz = fx;
        double dx = 0, dz = 0;
        if (moving) {
            dx = (fx * mz + rx * mx) / len;
            dz = (fz * mz + rz * mx) / len;
        }
        double wantX = dx * target, wantZ = dz * target;
        double accel = s.onGround ? (moving ? GROUND_ACCEL : GROUND_DECEL) : AIR_ACCEL;
        double ddx = wantX - s.vx, ddz = wantZ - s.vz;
        double gap = StrictMath.hypot(ddx, ddz), most = accel * TICK;
        if (gap <= most) {
            s.vx = wantX;
            s.vz = wantZ;
        } else {
            s.vx += ddx / gap * most;
            s.vz += ddz / gap * most;
        }

        if (pressed && s.onGround && !s.crouching) {
            s.vy = JUMP_SPEED;
            s.onGround = false;
        }
        if (!s.onGround) s.vy = Math.max(-MAX_FALL, s.vy - GRAVITY * TICK);

        // an emote plays until it is over, or the player moves or jumps
        if (in.emote != 0 && s.onGround && !moving) {
            Emote e = Emote.of(in.emote);
            if (e != null) {
                s.emote = e.id;
                s.emoteSeq = (s.emoteSeq + 1) & 0xFF;
                s.emoteLeft = e.seconds;
            }
        }
        if (s.emote != 0) {
            s.emoteLeft -= TICK;
            if (s.emoteLeft <= 0 || moving || !s.onGround) {
                s.emote = 0;
                s.emoteLeft = 0;
            }
        }

        double height = s.crouching ? CROUCH_HEIGHT : HEIGHT;
        double step = s.onGround ? STEP : AIR_STEP;
        slide(w, s, s.vx * TICK, s.vz * TICK, height, step);
        vertical(w, s, height, step);
    }

    /**
     * Move across the ground by (dx, dz), sliding along whatever is in the way
     * - but not what is at most {@code step} above the feet, which is walked onto.
     * Through a doorway into another room ({@link World.Portal}), from in front:
     * on from the other room's doorway.
     */
    static void slide(World w, PlayerState s, double dx, double dz, double height, double step) {
        // in pieces no longer than half the radius, so nothing thin is stepped through
        double dist = StrictMath.hypot(dx, dz);
        int pieces = Math.max(1, (int) Math.ceil(dist / (RADIUS * 0.5)));
        for (int p = 0; p < pieces; p++) {
            double x0 = s.x, z0 = s.z;
            double nx = s.x + dx / pieces, nz = s.z + dz / pieces;
            double[] out = resolve(w, nx, s.y, nz, height, step, s);
            s.x = out[0];
            s.z = out[1];
            World.Portal through = w.crossing(x0, z0, s.x, s.z, s.y);
            if (through != null) {
                s.x += through.tx();
                s.y += through.ty();
                s.z += through.tz();
            }
        }
        // the room's walls, whatever else
        World.Room r = w.rooms().get(w.roomAt(s.x, s.z));
        s.x = Math.max(r.minX() + RADIUS, Math.min(r.maxX() - RADIUS, s.x));
        s.z = Math.max(r.minZ() + RADIUS, Math.min(r.maxZ() - RADIUS, s.z));
    }

    /**
     * Push the cylinder at (x, z), feet at y, out of every box it is in -
     * those it cannot step up onto - and take the velocity into them away.
     */
    private static double[] resolve(World w, double x, double y, double z, double height, double step,
                                    PlayerState s) {
        for (int iter = 0; iter < 4; iter++) {
            boolean moved = false;
            for (World.Box b : w.near(x, z, RADIUS + 0.05)) {
                if (b.maxY() <= y + step || b.minY() >= y + height) continue;     // stepped onto, or overhead
                double cx = Math.max(b.minX(), Math.min(x, b.maxX()));
                double cz = Math.max(b.minZ(), Math.min(z, b.maxZ()));
                double ox = x - cx, oz = z - cz;
                double d2 = ox * ox + oz * oz;
                if (d2 >= RADIUS * RADIUS) continue;
                double nx, nz, push;
                if (d2 > 1e-12) {
                    double d = StrictMath.sqrt(d2);
                    nx = ox / d;
                    nz = oz / d;
                    push = RADIUS - d;
                } else {
                    // the middle is inside the box: out the nearest side
                    double l = x - b.minX(), r = b.maxX() - x, n = z - b.minZ(), f = b.maxZ() - z;
                    double least = Math.min(Math.min(l, r), Math.min(n, f));
                    if (least == l) { nx = -1; nz = 0; } else if (least == r) { nx = 1; nz = 0; }
                    else if (least == n) { nx = 0; nz = -1; } else { nx = 0; nz = 1; }
                    push = least + RADIUS;
                }
                x += nx * push;
                z += nz * push;
                double into = s.vx * nx + s.vz * nz;
                if (into < 0) {
                    s.vx -= into * nx;
                    s.vz -= into * nz;
                }
                moved = true;
            }
            if (!moved) break;
        }
        return new double[]{x, z};
    }

    /**
     * Fall or rise by the vertical speed: land on the ground or a box's top (one
     * at most {@code step} above the feet is stepped up onto), keep to the
     * ground walking down a step, stop under a box overhead.
     */
    static void vertical(World w, PlayerState s, double height, double step) {
        double ny = s.y + s.vy * TICK;
        if (s.vy > 0) {
            double ceiling = ceilingOver(w, s.x, s.z, s.y + height);
            if (ny + height > ceiling) {
                ny = Math.max(s.y, ceiling - height);
                s.vy = 0;
            }
            s.onGround = false;
            s.y = ny;
            return;
        }
        double ground = groundUnder(w, s.x, s.z, s.y + step);
        if (ny <= ground) {
            ny = ground;
            s.vy = 0;
            s.onGround = true;
        } else if (s.onGround && ny - ground <= SNAP) {
            // walking down a step: still on the ground
            ny = ground;
            s.vy = 0;
        } else {
            s.onGround = false;
        }
        s.y = ny;
    }

    /** The highest floor under the circle at (x, z) no higher than {@code below}: a box's top, or 0. */
    static double groundUnder(World w, double x, double z, double below) {
        double best = 0;
        double r2 = (RADIUS * 0.7) * (RADIUS * 0.7);
        for (World.Box b : w.near(x, z, RADIUS)) {
            if (b.maxY() > below || b.maxY() <= best) continue;
            double cx = Math.max(b.minX(), Math.min(x, b.maxX()));
            double cz = Math.max(b.minZ(), Math.min(z, b.maxZ()));
            double ox = x - cx, oz = z - cz;
            if (ox * ox + oz * oz < r2) best = b.maxY();
        }
        return best;
    }

    /** The lowest ceiling over the circle at (x, z) above {@code head}, or a very high one. */
    static double ceilingOver(World w, double x, double z, double head) {
        double best = 1e9;
        for (World.Box b : w.near(x, z, RADIUS)) {
            if (b.minY() < head - 0.25 || b.minY() >= best) continue;
            double cx = Math.max(b.minX(), Math.min(x, b.maxX()));
            double cz = Math.max(b.minZ(), Math.min(z, b.maxZ()));
            double ox = x - cx, oz = z - cz;
            if (ox * ox + oz * oz < RADIUS * RADIUS) best = b.minY();
        }
        return best;
    }

    /** Whether a cylinder {@code height} tall fits with its feet at (x, y, z). */
    public static boolean fits(World w, double x, double y, double z, double height) {
        for (World.Box b : w.near(x, z, RADIUS)) {
            if (b.maxY() <= y + 0.01 || b.minY() >= y + height) continue;
            double cx = Math.max(b.minX(), Math.min(x, b.maxX()));
            double cz = Math.max(b.minZ(), Math.min(z, b.maxZ()));
            double ox = x - cx, oz = z - cz;
            if (ox * ox + oz * oz < RADIUS * RADIUS * 0.98) return false;
        }
        return true;
    }

    /** Put {@code s} at a spawn, standing still. */
    public static void place(PlayerState s, World.Spawn at) {
        s.x = at.x();
        s.y = at.y();
        s.z = at.z();
        s.vx = s.vy = s.vz = 0;
        s.yaw = (float) at.yaw();
        s.pitch = 0;
        s.onGround = true;
        s.crouching = s.sprinting = s.walking = false;
        s.seated = false;
        s.atTable = false;
        s.emote = 0;
        s.emoteLeft = 0;
    }

    /** Sit {@code s} in chair {@code at}: still, facing the way the chair does, the look turned that way too. */
    public static void sit(PlayerState s, World.Seat at) {
        s.x = at.x();
        s.y = at.y();
        s.z = at.z();
        s.vx = s.vy = s.vz = 0;
        s.seated = true;
        s.seatYaw = (float) at.yaw();
        s.onGround = true;
        s.crouching = s.sprinting = s.walking = false;
        s.emote = 0;
        s.emoteLeft = 0;
    }

    /**
     * Stand {@code s} at an end of the air hockey table, {@code at} (its SEAT_ mark): still, facing down the
     * table, the look turned that way too.
     */
    public static void standAt(PlayerState s, World.Seat at) {
        s.x = at.x();
        s.y = at.y();
        s.z = at.z();
        s.vx = s.vy = s.vz = 0;
        s.seated = false;
        s.atTable = true;
        s.seatYaw = (float) at.yaw();
        s.onGround = true;
        s.crouching = s.sprinting = s.walking = false;
        s.emote = 0;
        s.emoteLeft = 0;
    }

    /** Let {@code s} go from the air hockey table: on their feet where they stood, free to walk off. */
    public static void leaveTable(PlayerState s) {
        s.atTable = false;
        s.vx = s.vy = s.vz = 0;
    }

    /**
     * Stand {@code s} up from chair {@code at}: on their feet a step behind it (or to a side, or
     * wherever there is room), facing the table still.
     */
    public static void standUp(World w, PlayerState s, World.Seat at) {
        double bx = -StrictMath.sin(at.yaw()), bz = -StrictMath.cos(at.yaw());
        double rx = -bz, rz = bx;
        double[][] tries = {{bx, bz, 0.75}, {bx, bz, 1.0}, {bx + rx, bz + rz, 0.75}, {bx - rx, bz - rz, 0.75},
                {bx, bz, 1.4}, {rx, rz, 0.9}, {-rx, -rz, 0.9}};
        s.seated = false;
        s.vx = s.vy = s.vz = 0;
        for (double[] t : tries) {
            double len = StrictMath.hypot(t[0], t[1]);
            double x = at.x() + t[0] / len * t[2], z = at.z() + t[1] / len * t[2];
            if (fits(w, x, at.y(), z, HEIGHT)) {
                s.x = x;
                s.y = at.y();
                s.z = z;
                return;
            }
        }
        s.x = at.x() + bx * 1.0;
        s.y = at.y();
        s.z = at.z() + bz * 1.0;
    }
}
