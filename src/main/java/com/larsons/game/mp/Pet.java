package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.lobby.World;
import com.larsons.game.tokens.Unlockables;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A player's pet as it is drawn: the model of its kind and breed (or colour),
 * following its owner round the lobby. It goes where its owner went (a trail
 * of their footprints, so it goes round what they went round), keeping a
 * little behind, and when they stop it comes to their side; it walks, trots
 * or gallops to keep up, blended by speed with its paws in step. Standing a
 * while it sits, then lies down; it hops when its owner jumps beside it; when
 * someone pets it, or gives it a treat, it turns to them and is happy, or eats.
 *
 * <p>Every player works out every pet for themselves - it is only drawn, so
 * no two need agree on where it stands. What the host tells everyone is who
 * petted or fed which ({@code Protocol.PetAction}).
 *
 * <p>The models ({@code assets/models/pets}, made by 3D-Modeling's
 * {@code multiplayer_lobby/lobby_pets.py}) say of themselves, in the
 * armature's extras, how fast each gait covers the floor at its own pace
 * ({@code walk_speed}, {@code run_speed}, {@code sprint_speed}), how tall the
 * pet stands ({@code size}) and how high it floats ({@code hover}: the
 * narwhal swims through the air). A breed of its own shape is a file of its
 * own ({@code pet_puppy_3.glb}); the colours of one shape are its parts
 * ({@code body@2}: drawn for the third colour alone).
 */
public final class Pet {

    /** A pet's model and what it says of itself. */
    public static final class Body {
        public final Model model;
        final Clip idle, walk, run, sprint, sit, lie, happy, eat, jump;
        /** Metres a second each gait covers at its own pace. */
        public final double walkSpeed, runSpeed, sprintSpeed;
        /** How tall it stands (metres), and how high over the floor it floats (0: it walks). */
        public final double size, hover;

        public Body(Model model) {
            this.model = model;
            idle = model.clip("idle");
            walk = model.clip("walk");
            run = model.clip("run");
            sprint = model.clip("sprint");
            sit = model.clip("sit");
            lie = model.clip("lie");
            happy = model.clip("happy");
            eat = model.clip("eat");
            jump = model.clip("jump");
            Map<String, Object> ex = Map.of();
            for (Gltf.Node n : model.gltf.nodes) {
                if (n.extras.containsKey("walk_speed") || n.extras.containsKey("pet")) {
                    ex = n.extras;
                    break;
                }
            }
            walkSpeed = num(ex, "walk_speed", 0.4);
            runSpeed = Math.max(walkSpeed + 0.1, num(ex, "run_speed", 1.2));
            sprintSpeed = Math.max(runSpeed + 0.1, num(ex, "sprint_speed", 2.5));
            size = num(ex, "size", 0.4);
            hover = num(ex, "hover", 0);
        }

        private static double num(Map<String, Object> ex, String key, double or) {
            return ex.get(key) instanceof Number n ? n.doubleValue() : or;
        }
    }

    /** The file a pet is drawn from: a breed's own ({@code pets/pet_puppy_3.glb}), else its kind's. */
    public static List<String> files(Unlockables.PetPick p) {
        String kind = p.kind().petKey();
        return List.of("pets/pet_" + kind + "_" + p.variant() + ".glb", "pets/pet_" + kind + ".glb");
    }

    /** Whether it may be petted and fed (the puppies and the kittens). */
    public static boolean pettable(Unlockables.PetPick p) {
        String k = p.kind().petKey();
        return "puppy".equals(k) || "kitten".equals(k);
    }

    private enum Mode { MOVE, SIT, LIE, ACT, HOP }

    /** How long a change of animation takes to blend in, seconds. */
    static final double FADE = 0.3;
    /** Standing this long it sits, and this long more it lies down (seconds). */
    static final double SIT_AFTER = 4, LIE_AFTER = 22;
    /** Farther than this from its owner (metres), or a floor away, it is put back beside them. */
    static final double LOST = 16, LOST_HEIGHT = 2.2;
    /** How high a step it walks up, metres. */
    static final double STEP = 0.36;

    private final Body body;
    private final Unlockables.PetPick pick;
    private final String mine;
    private final Skeleton sk;
    private final float[] pose, target, a, b, from, world, skin;
    private final float[] matrix = new float[16];
    /** Its size's sake: how wide it is, how far behind its owner it keeps, how far to their side it stops. */
    private final double radius, behind, beside, maxSpeed, accel;

    private boolean placed;
    private double x, y, z, yaw, speed, groundY;
    /** Where its owner has walked: x, y, z each, oldest first. */
    private final List<double[]> trail = new ArrayList<>();
    /** Which side of its owner it stops at (1: their left, -1: their right). */
    private int side = 1;
    private double still, stuck;
    private Mode mode = Mode.MOVE;
    private double fade, phase, modeTime, idleTime;
    private Clip act;
    private double actYaw;
    /** Petted or fed: going first to the spot in front of whoever it is (their hands), for no longer than a second. */
    private boolean coming;
    private double comeX, comeZ, comeTime;
    private boolean ownerWasUp;

    public Pet(Body body, Unlockables.PetPick pick) {
        this.body = body;
        this.pick = pick;
        this.mine = "@" + pick.variant();
        this.sk = body.model.skeleton;
        pose = sk == null ? null : sk.newPose();
        target = sk == null ? null : sk.newPose();
        a = sk == null ? null : sk.newPose();
        b = sk == null ? null : sk.newPose();
        from = sk == null ? null : sk.newPose();
        int n = sk == null ? 0 : sk.size();
        world = new float[n * 16];
        skin = new float[n * 16];
        double s = body.size;
        radius = Math.max(0.12, Math.min(0.55, s * 0.42));
        behind = 0.8 + s * 1.3;
        beside = 0.55 + s * 0.55;
        // it can keep up with its owner's run; a sprint it follows at its own best (catching up after)
        maxSpeed = Math.min(8.5, Math.max(4.6, body.sprintSpeed * 2.3));
        accel = 7 + s * 4;
    }

    public Body body() {
        return body;
    }

    public Unlockables.PetPick pick() {
        return pick;
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public boolean placed() {
        return placed;
    }

    /** Which way it faces (radians; 0: +z). */
    public double facing() {
        return yaw;
    }

    /** How far round where it stands it reaches (its nose, its tail): what a doorway may cut. */
    public double reach() {
        return radius + body.size * 1.2;
    }

    /**
     * Moved by (dx, dy, dz) at once, with everything it keeps of where it is going: through the
     * casino's doorway after its owner, on from the other room's doorway.
     */
    public void shift(double dx, double dy, double dz) {
        x += dx;
        y += dy;
        z += dz;
        groundY += dy;
        for (double[] p : trail) {
            p[0] += dx;
            p[1] += dy;
            p[2] += dz;
        }
        comeX += dx;
        comeZ += dz;
    }

    // ------------------------------------------------------------------ following

    /**
     * Move on by {@code dt}: its owner is at (ox, oy, oz) facing {@code ofacing}, moving at
     * {@code ospeed} (as drawn), on the ground or not; {@code w}: the room (null: no walls).
     */
    public void update(double dt, World w, double ox, double oy, double oz, double ofacing, double ospeed,
                       boolean oground) {
        if (dt <= 0) dt = 1e-4;
        if (!placed || Math.hypot(ox - x, oz - z) > LOST || Math.abs(oy - groundY) > LOST_HEIGHT) {
            put(w, ox, oy, oz, ofacing);
        }
        // where the owner walks: a footprint each quarter metre
        if (oground) {
            double[] last = trail.isEmpty() ? null : trail.get(trail.size() - 1);
            if (last == null || Math.hypot(ox - last[0], oz - last[2]) > 0.25) trail.add(new double[]{ox, oy, oz});
            if (trail.size() > 80) trail.remove(0);
        }
        // the footprints behind it gone by
        while (!trail.isEmpty()) {
            double[] p = trail.get(0);
            double d = Math.hypot(p[0] - x, p[2] - z);
            boolean passed = false;
            if (trail.size() > 1) {
                double[] q = trail.get(1);
                double ax = q[0] - p[0], az = q[2] - p[2];
                passed = (x - p[0]) * ax + (z - p[2]) * az > 0;
            }
            if (d < 0.3 || passed) trail.remove(0);
            else break;
        }
        // how far it is from its owner along the trail
        double along = 0;
        double px = x, pz = z;
        for (double[] p : trail) {
            along += Math.hypot(p[0] - px, p[2] - pz);
            px = p[0];
            pz = p[2];
        }
        along += Math.hypot(ox - px, oz - pz);

        // where to go: its place at its owner's side (a little ahead, so they see it), straight there when
        // nothing is in the way; else along the owner's trail, round what they went round
        double fx = Math.sin(ofacing), fz = Math.cos(ofacing), lx = fz, lz = -fx;        // forward, the owner's left
        double ahead = ospeed > 0.3 ? 0.35 : 0.6;
        double gx = ox + lx * beside * side + fx * ahead, gz = oz + lz * beside * side + fz * ahead;
        if (w != null && blocked(w, gx, groundY, gz)) {
            double hx = ox - lx * beside * side + fx * ahead, hz = oz - lz * beside * side + fz * ahead;
            if (!blocked(w, hx, groundY, hz)) {
                side = -side;
                gx = hx;
                gz = hz;
            } else {
                gx = ox - fx * behind * 0.7;
                gz = oz - fz * behind * 0.7;
            }
        }
        double want;
        boolean heel = w == null || clear(w, x, z, gx, gz);
        if (coming) {
            // to whoever petted it, then being petted (or eating) there
            gx = comeX;
            gz = comeZ;
            double d = Math.hypot(gx - x, gz - z);
            want = Math.min(body.runSpeed * 1.4, d * 5 + 0.3);
            comeTime += dt;
            if (d < 0.08 || comeTime > 1.0) {
                coming = false;
                to(Mode.ACT);
            }
        } else if (mode == Mode.ACT) {
            gx = x;
            gz = z;
            want = 0;
        } else if (heel) {
            // (the trail kept only near the owner: if they go round a corner, it is where to follow)
            while (trail.size() > 6) trail.remove(0);
            double d = Math.hypot(gx - x, gz - z);
            want = d < 0.1 ? 0 : Math.min(maxSpeed, ospeed * 0.92 + d * 2.4 + (d > 0.5 ? body.walkSpeed * 0.5 : 0));
        } else {
            double[] next = trail.isEmpty() ? new double[]{ox, oy, oz} : trail.get(0);
            gx = next[0];
            gz = next[2];
            double gap = along - behind * 0.6;
            want = gap <= 0 ? 0 : Math.min(maxSpeed, ospeed * 0.9 + gap * 2.2 + (gap > 0.3 ? body.walkSpeed : 0));
        }
        double up = want > speed ? accel : accel * 1.6;
        speed += Math.max(-up * dt, Math.min(up * dt, want - speed));
        speed = Math.max(0, speed);

        double dx = gx - x, dz = gz - z, d = Math.hypot(dx, dz);
        double oldX = x, oldZ = z;
        if (d > 1e-4 && speed > 0) {
            double step = Math.min(d, speed * dt);
            x += dx / d * step;
            z += dz / d * step;
            if (w != null) push(w);
        }
        // not too near the owner's own feet
        double ax = x - ox, az = z - oz, ad = Math.hypot(ax, az), keep = radius + 0.28;
        if (ad < keep && ad > 1e-4) {
            x = ox + ax / ad * keep;
            z = oz + az / ad * keep;
        }
        double moved = Math.hypot(x - oldX, z - oldZ);
        // stuck against something while it should go: back beside the owner, after a moment
        stuck = speed > 0.5 && moved < speed * dt * 0.25 ? stuck + dt : 0;
        if (stuck > 1.5) put(w, ox, oy, oz, ofacing);
        double real = moved / dt;

        // the floor under it, and up or down onto it smoothly
        double floor = w == null ? oy : ground(w, x, z, groundY + STEP);
        groundY = floor;
        double wantY = floor + (body.hover > 0 ? body.hover + Math.sin(idleTime * 1.7) * 0.06 : 0);
        y += (wantY - y) * Math.min(1, dt * 14);

        // facing: the way it goes; standing, the way its owner looks (or, acting, at who it acts for)
        double face;
        double rate;
        if (mode == Mode.ACT || coming && real <= 0.08) {
            face = actYaw;
            rate = 6;
        } else if (real > 0.08) {
            face = Math.atan2(x - oldX, z - oldZ);
            rate = 9;
        } else {
            face = heel ? ofacing : yaw;
            rate = 2.5;
        }
        yaw = wrap(yaw + wrap(face - yaw) * Math.min(1, dt * rate));
        still = real < 0.05 ? still + dt : 0;

        // a hop as its owner jumps beside it
        boolean ownerUp = !oground;
        if (ownerUp && !ownerWasUp && Math.hypot(ox - x, oz - z) < 3 && body.jump != null
                && (mode == Mode.MOVE || mode == Mode.SIT) && speed < body.runSpeed) {
            to(Mode.HOP);
        }
        ownerWasUp = ownerUp;
        animate(dt, real);
    }

    /**
     * Standing at (x, y, z), facing {@code facing}, following no one - shown at the prize counter:
     * standing about, and after a while (as beside its owner) sitting, then lying down.
     */
    public void show(double dt, double x, double y, double z, double facing) {
        if (dt <= 0) dt = 1e-4;
        this.x = x;
        this.z = z;
        groundY = y;
        this.y = y + (body.hover > 0 ? body.hover + Math.sin(idleTime * 1.7) * 0.06 : 0);
        yaw = facing;
        speed = 0;
        placed = true;
        still += dt;
        animate(dt, 0);
    }

    /** Puts it beside its owner (arriving, or when it fell too far behind), the trail forgotten. */
    private void put(World w, double ox, double oy, double oz, double ofacing) {
        double rx = Math.cos(ofacing), rz = -Math.sin(ofacing);
        x = ox + rx * beside * side - Math.sin(ofacing) * 0.3;
        z = oz + rz * beside * side - Math.cos(ofacing) * 0.3;
        if (w != null && blocked(w, x, oy, z)) {
            x = ox - Math.sin(ofacing) * behind;
            z = oz - Math.cos(ofacing) * behind;
            if (blocked(w, x, oy, z)) {
                x = ox;
                z = oz;
            }
        }
        groundY = w == null ? oy : ground(w, x, z, oy + STEP);
        y = groundY + body.hover;
        yaw = ofacing;
        speed = 0;
        stuck = 0;
        trail.clear();
        if (!placed) mode = Mode.MOVE;
        placed = true;
    }

    // ------------------------------------------------------------------ being petted

    /**
     * Someone at (fromX, fromZ), facing {@code fromFacing}, petted it (or gave it a treat: {@code
     * fed}): it comes to their hands, in front of them, and turned to them is happy, or eats.
     */
    public void act(boolean fed, double fromX, double fromZ, double fromFacing) {
        Clip c = fed ? body.eat : body.happy;
        if (c == null) return;
        act = c;
        double reach = 0.38 + radius * 0.9;
        comeX = fromX + Math.sin(fromFacing) * reach;
        comeZ = fromZ + Math.cos(fromFacing) * reach;
        actYaw = Math.atan2(fromX - comeX, fromZ - comeZ);
        comeTime = 0;
        coming = Math.hypot(comeX - x, comeZ - z) > 0.08;
        if (!coming) to(Mode.ACT);
    }

    // ------------------------------------------------------------------ animation

    private void to(Mode m) {
        if (pose != null) System.arraycopy(pose, 0, from, 0, pose.length);
        fade = FADE;
        mode = m;
        modeTime = 0;
    }

    private void animate(double dt, double real) {
        modeTime += dt;
        idleTime += dt;
        fade = Math.max(0, fade - dt);
        // what it does next
        switch (mode) {
            case MOVE -> {
                if (still > SIT_AFTER + LIE_AFTER && body.lie != null) to(Mode.LIE);
                else if (still > SIT_AFTER && body.sit != null) to(Mode.SIT);
            }
            case SIT -> {
                if (real > 0.1) to(Mode.MOVE);
                else if (still > SIT_AFTER + LIE_AFTER && body.lie != null) to(Mode.LIE);
            }
            case LIE -> {
                if (real > 0.1) to(Mode.MOVE);
            }
            case ACT -> {
                if (act == null || modeTime >= act.duration) to(still > SIT_AFTER && body.sit != null ? Mode.SIT
                        : Mode.MOVE);
            }
            case HOP -> {
                if (modeTime >= body.jump.duration) to(Mode.MOVE);
            }
        }
        if (sk == null) return;
        sk.rest(target);
        switch (mode) {
            case MOVE -> gait(dt, real);
            case SIT -> body.sit.sample((float) modeTime, true, target);
            case LIE -> body.lie.sample((float) modeTime, true, target);
            case ACT -> act.sample((float) Math.min(modeTime, act.duration), false, target);
            case HOP -> body.jump.sample((float) Math.min(modeTime, body.jump.duration), false, target);
        }
        float w = (float) (1 - fade / FADE);
        Skeleton.blend(from, target, w * w * (3 - 2 * w), pose);
        sk.skin(pose, world, skin);
    }

    /**
     * Standing, then walking, trotting and galloping, blended between the two either side of its
     * speed, all at one place in the cycle that moves on as fast as its paws must.
     */
    private void gait(double dt, double v) {
        Clip[] gaits = {body.walk, body.run, body.sprint};
        double[] speeds = {body.walkSpeed, body.runSpeed, body.sprintSpeed};
        int i = 0;
        while (i < gaits.length - 1 && v > speeds[i]) i++;
        Clip lo = i == 0 ? null : gaits[i - 1], hi = gaits[i];
        if (hi == null) {
            if (body.idle != null) body.idle.sample((float) idleTime, true, target);
            return;
        }
        double vLo = i == 0 ? 0 : speeds[i - 1], vHi = speeds[i];
        double t = Math.max(0, Math.min(1, (v - vLo) / Math.max(1e-6, vHi - vLo)));
        double durLo = lo == null ? hi.duration : lo.duration;
        double cycle = durLo + (hi.duration - durLo) * t;
        double natural = lo == null ? vHi : vLo + (vHi - vLo) * t;
        // faster than its fastest gait: the gallop quickened (to a point: past that the paws slide)
        double pace = lo == null ? Math.max(0.3, Math.min(1, v / vHi)) : Math.max(0.6, Math.min(2.4, v / natural));
        phase += dt / Math.max(0.05, cycle) * pace;
        phase -= Math.floor(phase);
        hi.sample((float) (phase * hi.duration), true, b);
        if (lo == null) {
            if (body.idle != null) {
                body.idle.sample((float) idleTime, true, a);
                Skeleton.blend(a, b, (float) (t * t * (3 - 2 * t)), target);
            } else {
                System.arraycopy(b, 0, target, 0, b.length);
            }
        } else {
            lo.sample((float) (phase * lo.duration), true, a);
            Skeleton.blend(a, b, (float) t, target);
        }
    }

    // ------------------------------------------------------------------ the room

    /** Whether a pet standing at (px, py, pz) would be inside something it cannot step onto. */
    private boolean blocked(World w, double px, double py, double pz) {
        for (World.Box bx : w.near(px, pz, radius)) {
            if (bx.maxY() <= py + STEP || bx.minY() >= py + Math.max(0.3, body.size)) continue;
            double cx = Math.max(bx.minX(), Math.min(px, bx.maxX())), cz = Math.max(bx.minZ(), Math.min(pz, bx.maxZ()));
            if (Math.hypot(px - cx, pz - cz) < radius) return true;
        }
        return px < w.minX + radius || px > w.maxX - radius || pz < w.minZ + radius || pz > w.maxZ - radius;
    }

    /** Whether it can go straight from (x0, z0) to (x1, z1): nothing it cannot step onto in the way. */
    private boolean clear(World w, double x0, double z0, double x1, double z1) {
        double d = Math.hypot(x1 - x0, z1 - z0);
        int n = (int) Math.ceil(d / Math.max(0.1, radius * 0.8));
        for (int i = 1; i <= n; i++) {
            double t = i / (double) n;
            if (blocked(w, x0 + (x1 - x0) * t, groundY, z0 + (z1 - z0) * t)) return false;
        }
        return true;
    }

    /** Pushed out of whatever it walked into (what it cannot step onto), and kept in the room. */
    private void push(World w) {
        double top = Math.max(0.3, body.size) + body.hover;
        for (int it = 0; it < 3; it++) {
            boolean moved = false;
            for (World.Box bx : w.near(x, z, radius + 0.05)) {
                if (bx.maxY() <= groundY + STEP || bx.minY() >= groundY + top) continue;
                double cx = Math.max(bx.minX(), Math.min(x, bx.maxX())), cz = Math.max(bx.minZ(), Math.min(z, bx.maxZ()));
                double ox = x - cx, oz = z - cz, d = Math.hypot(ox, oz);
                if (d >= radius) continue;
                if (d > 1e-6) {
                    x += ox / d * (radius - d);
                    z += oz / d * (radius - d);
                } else {
                    double l = x - bx.minX(), r = bx.maxX() - x, n = z - bx.minZ(), f = bx.maxZ() - z;
                    double least = Math.min(Math.min(l, r), Math.min(n, f));
                    if (least == l) x = bx.minX() - radius;
                    else if (least == r) x = bx.maxX() + radius;
                    else if (least == n) z = bx.minZ() - radius;
                    else z = bx.maxZ() + radius;
                }
                moved = true;
            }
            if (!moved) break;
        }
        x = Math.max(w.minX + radius, Math.min(w.maxX - radius, x));
        z = Math.max(w.minZ + radius, Math.min(w.maxZ - radius, z));
    }

    /** The highest floor under it no higher than {@code below}: a box's top, or 0. */
    private double ground(World w, double px, double pz, double below) {
        double best = 0;
        double r = radius * 0.6;
        for (World.Box bx : w.near(px, pz, radius)) {
            if (bx.maxY() > below || bx.maxY() <= best) continue;
            double cx = Math.max(bx.minX(), Math.min(px, bx.maxX())), cz = Math.max(bx.minZ(), Math.min(pz, bx.maxZ()));
            if (Math.hypot(px - cx, pz - cz) < r) best = bx.maxY();
        }
        return best;
    }

    private static double wrap(double a) {
        a = (a + Math.PI) % (2 * Math.PI);
        if (a < 0) a += 2 * Math.PI;
        return a - Math.PI;
    }

    // ------------------------------------------------------------------ drawing

    /** Draw it where it was last updated, with a soft shadow on the floor under it. */
    public void draw(Renderer r) {
        if (!placed) return;
        M4.placement(x, y, z, yaw, 1, matrix, 0);
        r.draw(body.model, matrix, sk == null ? null : skin, p -> !p.name.contains("@") || p.name.endsWith(mine),
                n -> null, 1);
        r.shadow(x, groundY, z, radius * 1.5, body.hover > 0 ? 0.3 : 0.5);
    }

    /** "Dalmatian puppy". */
    public String label() {
        return pick.label();
    }
}
