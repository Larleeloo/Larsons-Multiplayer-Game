package com.larsons.game.mp;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Tour;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Site;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The dead in the looter-shooter's test rooms. In the speed test they come along the camera's way toward it, the same ones
 * at the same places every time, so that its figures are those of a fight and not of an empty room. Whoever walks round
 * there by themselves can have one of them stand before them, to be looked at in peace.
 */
final class TestCrowd {

    /** So many zombies and ghosts come along the way; how fast, metres a second; and how high a ghost floats. */
    static final int DEAD = 18, GHOSTS = 5;
    private static final double SPEED = 1.1, DRIFTS = 0.8, FLOATS = 0.7;
    /** How far to the side of the way they go, threes of them, metres: never where the camera itself comes along. */
    private static final double[] BESIDE = {-1.2, 1.0, 2.1};

    /** What they are made of. */
    record Kin(Risen.Kin risen, Wraith.Kin wraith) {

        /** Read from {@code folder} (any thread); null when this copy of the game goes without them. */
        static Model.Data[] read(Path folder) throws IOException {
            Path a = folder.resolve("monsters").resolve("risen.glb"), b = folder.resolve("monsters").resolve("wraith.glb");
            return Files.isRegularFile(a) && Files.isRegularFile(b) ? new Model.Data[]{Model.read(a), Model.read(b)} : null;
        }

        /** Put on the card (the window's thread). */
        static Kin of(Model.Data[] read) {
            return new Kin(new Risen.Kin(Model.upload(read[0])), new Wraith.Kin(Model.upload(read[1])));
        }

        void close() {
            risen.model.close();
            wraith.model.close();
        }
    }

    private final Kin kin;
    private final Scene scene;
    private final Ground ground;
    private final List<Risen> dead = new ArrayList<>();
    private final List<Wraith> ghosts = new ArrayList<>();
    private final List<Lamp> cold = new ArrayList<>();
    private final Bvh.Hit hit = new Bvh.Hit();
    /** The camera's way: places a tenth of a metre apart. */
    private final List<double[]> way = new ArrayList<>();
    private double time;

    TestCrowd(Kin kin, Scene scene, TestRoomScreen.Place place) {
        this.kin = kin;
        this.scene = scene;
        ground = Layout.of(new Site(place == TestRoomScreen.Place.TOMB ? Site.Size.TOMB : Site.Size.GRAVEYARD, 0, false)).ground();
    }

    /** All of them along the way the speed test's camera takes. */
    void gather() {
        leave();
        Tour tour = new Tour(scene.room.file);
        Camera c = new Camera();
        way.clear();
        for (int i = 0; i <= 4000; i++) {
            tour.at(i / 4000.0, c);
            double[] last = way.isEmpty() ? null : way.getLast();
            if (last == null || Math.hypot(c.x - last[0], c.z - last[2]) >= 0.1) way.add(new double[]{c.x, c.y, c.z});
        }
        for (int i = 0; i < DEAD; i++) zombie(i + 1);
        for (int i = 0; i < GHOSTS; i++) ghost(i + 1);
        time = 0;
        for (int i = 0; i < DEAD; i++) along(i, true);
        for (int i = 0; i < GHOSTS; i++) along(i, false);
    }

    /** One alone, before whoever stands at {@code c}, looking at them. */
    void stand(Monster.Kind k, long seed, Camera c) {
        leave();
        double dx = Math.sin(c.yaw), dz = Math.cos(c.yaw), far = k == Monster.Kind.GHOST ? 2.7 : 2.3;
        if (scene.room.rays.hit((float) c.x, (float) c.y - 0.4f, (float) c.z, (float) dx, 0, (float) dz, (float) far + 0.5f, hit)) far = Math.max(0.8, hit.t - 0.5);
        double x = c.x + far * dx, z = c.z + far * dz, y = floor(x, c.y, z);
        if (k == Monster.Kind.GHOST) {
            Wraith w = ghost(seed);
            w.x = x;
            w.y = y + FLOATS;
            w.z = z;
            w.yaw = c.yaw + Math.PI;
        } else {
            Risen r = zombie(seed);
            r.x = x;
            r.y = y;
            r.z = z;
            r.yaw = c.yaw + Math.PI;
        }
    }

    private Risen zombie(long seed) {
        Risen r = new Risen(kin.risen, ground);
        r.comes(seed);
        r.state = Monster.WALK;
        dead.add(r);
        scene.figures.add(r.figure);
        return r;
    }

    private Wraith ghost(long seed) {
        Wraith w = new Wraith(kin.wraith);
        w.comes(seed);
        w.state = Monster.WALK;
        ghosts.add(w);
        scene.figures.add(w.figure);
        Lamp l = new Lamp();
        l.shadow = false;
        cold.add(l);
        scene.lamps.add(l);
        return w;
    }

    /** They are gone. */
    void leave() {
        for (Risen r : dead) scene.figures.remove(r.figure);
        for (Wraith w : ghosts) scene.figures.remove(w.figure);
        scene.lamps.removeAll(cold);
        dead.clear();
        ghosts.clear();
        cold.clear();
        way.clear();
    }

    /** {@code dt} seconds on; {@code c}: whom they are after. */
    void update(double dt, Camera c) {
        time += dt;
        double[] eyes = {c.x, c.y, c.z};
        for (int i = 0; i < dead.size(); i++) {
            Risen r = dead.get(i);
            if (!way.isEmpty()) along(i, true);
            r.ticks = time * 60;
            r.prey = eyes;
            r.update(dt);
        }
        for (int i = 0; i < ghosts.size(); i++) {
            Wraith w = ghosts.get(i);
            if (!way.isEmpty()) along(i, false);
            w.ticks = time * 60;
            w.prey = eyes;
            w.update(dt);
            cold.get(i).set(w.heart[0], w.heart[1], w.heart[2], new float[]{(float) Wraith.COLD[0], (float) Wraith.COLD[1], (float) Wraith.COLD[2]}, w.watts);
        }
    }

    /** Where zombie (or ghost) {@code i} is on its way toward the camera. */
    private void along(int i, boolean zombie) {
        int threes = i / BESIDE.length, side = threes % 2 == 0 ? 1 : -1;
        double whole = way.size() * 0.1, at = zombie ? (threes + 0.7) / (DEAD / (double) BESIDE.length) * whole + 0.9 * (i % BESIDE.length) - SPEED * time
                : (i + 0.45) / GHOSTS * whole - DRIFTS * time, off = zombie ? side * BESIDE[i % BESIDE.length] : i % 2 == 0 ? 1.7 : -1.7;
        int k = Math.clamp((int) Math.round(at * 10), 6, way.size() - 7);
        double[] p = way.get(k), a = way.get(k + 6), b = way.get(k - 6);
        double dx = b[0] - a[0], dz = b[2] - a[2], l = Math.hypot(dx, dz) + 1e-9, sx = dz / l * Math.signum(off), sz = -dx / l * Math.signum(off);
        // (not into a wall)
        double beside = Math.abs(off);
        if (scene.room.rays.hit((float) p[0], (float) p[1] - 0.5f, (float) p[2], (float) sx, 0, (float) sz, (float) beside + 0.4f, hit)) beside = Math.max(0, hit.t - 0.4);
        double x = p[0] + sx * beside, z = p[2] + sz * beside, y = floor(x, p[1], z), yaw = Math.atan2(dx, dz);
        if (zombie) {
            Risen r = dead.get(i);
            r.x = x;
            r.y = y;
            r.z = z;
            r.yaw = yaw;
        } else {
            Wraith w = ghosts.get(i);
            w.x = x;
            w.y = y + FLOATS;
            w.z = z;
            w.yaw = yaw;
        }
    }

    private double floor(double x, double eyes, double z) {
        return ground.rays.hit((float) x, (float) eyes, (float) z, 0, -1, 0, 6, hit) ? eyes - hit.t : eyes - 1.65;
    }
}
