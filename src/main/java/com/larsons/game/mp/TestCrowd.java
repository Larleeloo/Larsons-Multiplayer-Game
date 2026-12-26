package com.larsons.game.mp;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Textures;
import com.larsons.game.g3d.world.Tour;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Monster;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * The dead in the looter-shooter's test rooms. In the speed test they come along the camera's way toward it, the same ones
 * at the same places every time, so that its figures are those of a fight and not of an empty room. Whoever walks round
 * there by themselves can have any of them stand before them, one after the other, to be looked at in peace.
 */
final class TestCrowd {

    /** Who comes along the way in the speed test, all twelve kinds, as many of each as far down in a run: on foot, in threes, and floating between them. */
    static final List<Monster.Kind> ON_FOOT = List.of(
            Monster.Kind.SKELETON, Monster.Kind.ZOMBIE, Monster.Kind.MUMMY,
            Monster.Kind.ZOMBIE, Monster.Kind.CRAWLER, Monster.Kind.GRAVEDIGGER,
            Monster.Kind.GUARD, Monster.Kind.ZOMBIE, Monster.Kind.HOUND,
            Monster.Kind.ZOMBIE, Monster.Kind.SKELETON, Monster.Kind.BLOATED,
            Monster.Kind.MUMMY, Monster.Kind.CRAWLER, Monster.Kind.ZOMBIE,
            Monster.Kind.HOUND, Monster.Kind.SKELETON, Monster.Kind.ZOMBIE),
            FLOATING = List.of(Monster.Kind.GHOST, Monster.Kind.SPECTRE, Monster.Kind.WRAITH, Monster.Kind.BANSHEE, Monster.Kind.GHOST);
    /** How fast they come, metres a second. */
    private static final double SPEED = 1.1, DRIFTS = 0.8;
    /** How far to the side of the way the threes on foot go, metres: never where the camera itself comes along, and the great ones farthest. */
    private static final double[] BESIDE = {-1.2, 1.0, 2.1};

    /** All of the dead, in the order in which they come to be looked at: that of the rooms they turn up in, the three bosses last. */
    static final List<Monster.Kind> KINDS = Arrays.stream(Monster.Kind.values()).filter(k -> k != Monster.Kind.DUMMY)
            .sorted(Comparator.comparing(Monster.Kind::boss).thenComparingInt(k -> k.from)).toList();

    /** What they are made of: the zombie and the ghost from the start, and each of the others from when it is first wanted. */
    static final class Kin {
        private final Path folder;
        private final Textures textures;
        private final Map<Monster.Kind, Creature.Kin> here = new EnumMap<>(Monster.Kind.class);
        private final Map<Monster.Kind, CompletableFuture<Model.Data>> coming = new EnumMap<>(Monster.Kind.class);

        private Kin(Path folder, Textures textures) {
            this.folder = folder;
            this.textures = textures;
        }

        private static Path file(Path folder, Monster.Kind k) {
            return folder.resolve("monsters").resolve(ShooterProps.file(k) + ".glb");
        }

        /** The first two, read from {@code folder}, as finely as {@code textures} are (any thread); null when this copy of the game goes without them. */
        static Model.Data[] read(Path folder, Textures textures) throws IOException {
            Path a = file(folder, Monster.Kind.ZOMBIE), b = file(folder, Monster.Kind.GHOST);
            return Files.isRegularFile(a) && Files.isRegularFile(b) ? new Model.Data[]{textures.model(a), textures.model(b)} : null;
        }

        /** These two put on the card (the window's thread). */
        static Kin of(Model.Data[] read, Path folder, Textures textures) {
            Kin out = new Kin(folder, textures);
            out.here.put(Monster.Kind.ZOMBIE, ShooterProps.kin(Monster.Kind.ZOMBIE).apply(Model.upload(read[0])));
            out.here.put(Monster.Kind.GHOST, ShooterProps.kin(Monster.Kind.GHOST).apply(Model.upload(read[1])));
            return out;
        }

        /** What those of kind {@code k} are made of, once that is on the card; null: it is on its way (ask again), or cannot be read. The window's thread. */
        private Creature.Kin of(Monster.Kind k) {
            if (here.containsKey(k)) return here.get(k);
            CompletableFuture<Model.Data> c = coming.computeIfAbsent(k, any -> CompletableFuture.supplyAsync(() -> {
                try {
                    return textures.model(file(folder, k));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }));
            if (!c.isDone()) return null;
            coming.remove(k);
            Creature.Kin read = null;
            try {
                read = ShooterProps.kin(k).apply(Model.upload(c.join()));
            } catch (CompletionException e) {
                System.err.println("[world] Could not read the " + k.label + ": " + e.getCause());
            }
            here.put(k, read);
            return read;
        }

        /** Whether all of those in the speed test are on the card; those that are not are on their way from now on. The window's thread. */
        boolean ready() {
            boolean all = true;
            for (Monster.Kind k : KINDS) {
                if (k.boss()) continue;
                of(k);
                all &= here.containsKey(k);
            }
            return all;
        }

        void close() {
            for (CompletableFuture<Model.Data> c : coming.values()) c.thenAccept(Model.Data::free);
            coming.clear();
            for (Creature.Kin k : here.values()) if (k != null) k.model().close();
            here.clear();
        }
    }

    private final Kin kin;
    private final Scene scene;
    private final Ground ground;
    /** Those on foot on the way and after them those that float, or the one who is looked at; and the lamp each of them carries in it, dark for most. */
    private final List<Creature> dead = new ArrayList<>();
    private final List<Lamp> lights = new ArrayList<>();
    private final Bvh.Hit hit = new Bvh.Hit();
    /** Who is to stand before somebody as soon as it can, which one of its kind, and before whom. */
    private Monster.Kind wanted;
    private long which;
    private Camera whom;
    /** The camera's way: places a tenth of a metre apart. */
    private final List<double[]> way = new ArrayList<>();
    private double time;

    TestCrowd(Kin kin, Scene scene, TestRoomScreen.Place place) {
        this.kin = kin;
        this.scene = scene;
        ground = Layout.of(place.site).ground();
    }

    /** All of them along {@code tour}, the way the speed test's camera takes, once they are {@link Kin#ready}. */
    void gather(Tour tour) {
        leave();
        Camera c = new Camera();
        way.clear();
        for (int i = 0; i <= 4000; i++) {
            tour.at(i / 4000.0, c);
            double[] last = way.isEmpty() ? null : way.getLast();
            if (last == null || Math.hypot(c.x - last[0], c.z - last[2]) >= 0.1) way.add(new double[]{c.x, c.y, c.z});
        }
        // (one that could not be read has a zombie in its place: there are always as many)
        for (List<Monster.Kind> l : List.of(ON_FOOT, FLOATING)) for (int i = 0; i < l.size(); i++) comes(kin.of(l.get(i)) == null ? Monster.Kind.ZOMBIE : l.get(i), i + 1);
        time = 0;
        for (int i = 0; i < dead.size(); i++) along(i);
    }

    /** One alone, before whoever stands at {@code c}, looking at them, from as far off as it can be seen whole: at once, or as soon as it has been read. */
    void stand(Monster.Kind k, long seed, Camera c) {
        leave();
        if (kin.of(k) == null) {
            wanted = k;
            which = seed;
            whom = c;
            return;
        }
        double dx = Math.sin(c.yaw), dz = Math.cos(c.yaw), far = switch (k) {
            case REAPER -> 9;
            case BEAST -> 7.5;
            case SEXTON -> 6.5;
            case GRAVEDIGGER -> 4.6;
            // (what is low is out of the picture right before one's feet)
            case CRAWLER, HOUND -> 5;
            default -> k.floats > 0 ? 3.4 : 3.2;
        };
        if (scene.room.rays.hit((float) c.x, (float) c.y - 0.4f, (float) c.z, (float) dx, 0, (float) dz, (float) (far + k.wide + 0.2), hit)) far = Math.max(0.8, hit.t - k.wide - 0.2);
        Creature w = comes(k, seed);
        w.x = c.x + far * dx;
        w.z = c.z + far * dz;
        w.y = floor(w.x, c.y, w.z) + k.floats;
        w.yaw = c.yaw + Math.PI;
    }

    /** Whether the one who is to stand there is still being read. */
    boolean waits() {
        return wanted != null;
    }

    private Creature comes(Monster.Kind k, long seed) {
        Creature w = kin.of(k).another(ground);
        w.comes(seed);
        w.state = Monster.WALK;
        dead.add(w);
        scene.figures.add(w.figure);
        Lamp l = new Lamp();
        l.shadow = false;
        lights.add(l);
        scene.lamps.add(l);
        return w;
    }

    /** They are gone. */
    void leave() {
        for (Creature w : dead) scene.figures.remove(w.figure);
        scene.lamps.removeAll(lights);
        dead.clear();
        lights.clear();
        way.clear();
        wanted = null;
    }

    /** {@code dt} seconds on; {@code c}: whom they are after. */
    void update(double dt, Camera c) {
        time += dt;
        if (wanted != null && kin.of(wanted) != null) stand(wanted, which, whom);
        double[] eyes = {c.x, c.y, c.z};
        for (int i = 0; i < dead.size(); i++) {
            Creature w = dead.get(i);
            if (!way.isEmpty()) along(i);
            w.ticks = time * 60;
            w.prey = eyes;
            w.update(dt);
            lights.get(i).set(w.heart[0], w.heart[1], w.heart[2], new float[]{(float) w.shines[0], (float) w.shines[1], (float) w.shines[2]}, w.watts);
        }
    }

    /** Where number {@code n} is on its way toward the camera. */
    private void along(int n) {
        boolean walks = n < ON_FOOT.size();
        int i = walks ? n : n - ON_FOOT.size(), threes = i / BESIDE.length, side = threes % 2 == 0 ? 1 : -1;
        double whole = way.size() * 0.1, at = walks ? (threes + 0.7) / (ON_FOOT.size() / (double) BESIDE.length) * whole + 0.9 * (i % BESIDE.length) - SPEED * time
                : (i + 0.45) / FLOATING.size() * whole - DRIFTS * time, off = walks ? side * BESIDE[i % BESIDE.length] : i % 2 == 0 ? 1.7 : -1.7;
        int k = Math.clamp((int) Math.round(at * 10), 6, way.size() - 7);
        double[] p = way.get(k), a = way.get(k + 6), b = way.get(k - 6);
        double dx = b[0] - a[0], dz = b[2] - a[2], l = Math.hypot(dx, dz) + 1e-9, sx = dz / l * Math.signum(off), sz = -dx / l * Math.signum(off);
        // (not into a wall)
        double beside = Math.abs(off);
        if (scene.room.rays.hit((float) p[0], (float) p[1] - 0.5f, (float) p[2], (float) sx, 0, (float) sz, (float) beside + 0.4f, hit)) beside = Math.max(0, hit.t - 0.4);
        Creature w = dead.get(n);
        w.x = p[0] + sx * beside;
        w.z = p[2] + sz * beside;
        w.y = floor(w.x, p[1], w.z) + (walks ? 0 : FLOATING.get(i).floats);
        w.yaw = Math.atan2(dx, dz);
    }

    private double floor(double x, double eyes, double z) {
        return ground.rays.hit((float) x, (float) eyes, (float) z, 0, -1, 0, 6, hit) ? eyes - hit.t : eyes - 1.65;
    }
}
