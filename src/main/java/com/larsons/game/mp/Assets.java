package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.net.Server;
import com.larsons.game.tokens.Unlockables;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The arcade's models - the room, its cabinets, the casino through its doorway (and the cards and
 * chips its poker tables deal: {@link TableProps})
 * and the two bodies - read and decoded on background threads while the window
 * is already up, then put on the graphics card one a frame ({@link #pump}, on
 * the window's thread).
 *
 * <p>A model that is missing or cannot be read is reported and left out: the
 * room falls back to the plain one ({@link RoomLayout#fallback}), a missing
 * casino leaves its doorway a door frame, missing cards and chips leave its tables bare (the hand
 * is still played, on the screen), a body that is missing draws nothing.
 */
public final class Assets implements AutoCloseable {

    public static final String ROOM = "arcade_room.glb", CABINET = "arcade_cabinet.glb", CASINO = RoomLayout.CASINO;

    /** The cabinets with a model of their own, by the room's names for them: every one that has a game of its own. */
    private static final List<String> OWN = List.of(Server.ARENA_CABINET);

    /** The file of cabinet {@code id}'s own model. */
    static String cabinetFile(String id) {
        return "arcade_" + id + ".glb";
    }

    /** The model each body is drawn with. */
    public static String bodyFile(String body) {
        return Appearance.MASCULINE.equals(body) ? "lobby_masculine.glb" : "lobby_feminine.glb";
    }

    private final Path dir;
    private final ExecutorService pool;
    private final Map<String, Future<Model.Data>> reading = new LinkedHashMap<>();
    private final Map<String, Model> models = new HashMap<>();
    private final List<String> problems = new ArrayList<>();
    private final Map<String, Avatar.Body> bodies = new HashMap<>();
    private final int total;
    private RoomLayout layout, arcadeLayout, casinoLayout;
    private long started = System.nanoTime();
    // the rooms players unlock: read when first wanted (RoomTheme)
    private final Map<String, Future<Model.Data>> themeReads = new HashMap<>();
    private final Map<String, RoomTheme> themes = new HashMap<>();
    private final Set<String> themesMissing = new HashSet<>();
    private ExecutorService themePool;
    // the pets: each read when first seen (Pet.files)
    private final Map<String, Future<Model.Data>> petReads = new HashMap<>();
    private final Map<String, Pet.Body> pets = new HashMap<>();
    private final Set<String> petsMissing = new HashSet<>();

    /** Start reading the models in {@code dir} ({@code assets/models}). */
    public Assets(Path dir) {
        this.dir = dir;
        this.pool = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "model-reader");
            t.setDaemon(true);
            return t;
        });
        List<String> files = new ArrayList<>(List.of(ROOM, CABINET, CASINO, TableProps.FILE,
                bodyFile(Appearance.FEMININE), bodyFile(Appearance.MASCULINE)));
        for (String id : OWN) files.add(cabinetFile(id));
        for (String f : files) {
            Path p = dir.resolve(f);
            if (!Files.isRegularFile(p)) {
                problems.add(f + " is missing from " + dir);
                continue;
            }
            reading.put(f, pool.submit(() -> Model.read(p)));
        }
        total = files.size();
        if (!reading.containsKey(ROOM)) layout = RoomLayout.fallback();
    }

    /**
     * Put on the graphics card the next model that has been read (one a
     * call: a frame each, so the window keeps answering). Returns whether
     * everything is in.
     */
    public boolean pump() {
        if (reading.isEmpty()) return true;
        var it = reading.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!e.getValue().isDone()) continue;
            it.remove();
            String file = e.getKey();
            try {
                Model.Data d = e.getValue().get();
                if (file.equals(ROOM)) arcadeLayout = RoomLayout.of(d.gltf());
                if (file.equals(CASINO)) casinoLayout = RoomLayout.of(d.gltf());
                Model m = Model.upload(d);
                models.put(file, m);
                if (file.startsWith("lobby_")) {
                    bodies.put(file.contains("masculine") ? Appearance.MASCULINE : Appearance.FEMININE,
                            new Avatar.Body(m));
                }
                System.out.printf("[arcade] %s: %d parts, %,d triangles%n", file, m.parts.size(), m.triangles());
            } catch (ExecutionException | RuntimeException ex) {
                Throwable why = ex instanceof ExecutionException ee && ee.getCause() != null ? ee.getCause() : ex;
                problems.add(file + ": " + why.getMessage());
                System.err.println("[arcade] cannot load " + dir.resolve(file) + ": " + why);
                if (file.equals(ROOM)) layout = RoomLayout.fallback();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            break;
        }
        if (reading.isEmpty()) {
            // the arcade, with the casino joined on through its doorway (once both are read)
            if (layout == null && arcadeLayout != null) {
                layout = casinoLayout == null ? arcadeLayout : RoomLayout.join(arcadeLayout, casinoLayout);
            }
            if (layout == null) layout = RoomLayout.fallback();
            System.out.printf("[arcade] models ready in %.1f s%n", (System.nanoTime() - started) / 1e9);
            pool.shutdown();
        }
        return reading.isEmpty();
    }

    public boolean ready() {
        return reading.isEmpty();
    }

    /** How far along, 0..1. */
    public double progress() {
        return total == 0 ? 1 : (total - reading.size()) / (double) total;
    }

    /** What is still being read ("" when nothing is). */
    public String loading() {
        return reading.isEmpty() ? "" : reading.keySet().iterator().next();
    }

    /** What went wrong, fit to show (empty when nothing did). */
    public List<String> problems() {
        return List.copyOf(problems);
    }

    public Model room() {
        return models.get(ROOM);
    }

    /** What cabinet {@code id} is drawn with: its own model, if it has one, else the one all the others share. */
    public Model cabinet(String id) {
        Model own = OWN.contains(id) ? models.get(cabinetFile(id)) : null;
        return own != null ? own : models.get(CABINET);
    }

    /** The casino's model (drawn where the layout's casino area puts it), or null. */
    public Model casino() {
        return models.get(CASINO);
    }

    /** The cards, chips and dealer's button of the casino's poker tables ({@link TableProps}), or null. */
    public Model pokerProps() {
        return models.get(TableProps.FILE);
    }

    /** The room's layout: where it is solid, the spawns, the cabinets, the lamps (once read). */
    public RoomLayout layout() {
        return layout;
    }

    /**
     * The room a player has unlocked, by name ({@code office}, {@code medieval},
     * {@code beach}), once it is read and on the graphics card: null until then,
     * and when its file is missing or cannot be read. The first call starts
     * reading it in the background; a later one (each frame, on the window's
     * thread) puts it on the card once it is read.
     */
    public RoomTheme theme(String name) {
        if (!RoomTheme.valid(name) || themesMissing.contains(name)) return null;
        RoomTheme t = themes.get(name);
        if (t != null) return t;
        Future<Model.Data> f = themeReads.get(name);
        if (f == null) {
            Path p = dir.resolve(RoomTheme.file(name));
            if (!Files.isRegularFile(p)) {
                themesMissing.add(name);
                System.err.println("[arcade] no room " + p);
                return null;
            }
            themeReads.put(name, reader().submit(() -> Model.read(p)));
            return null;
        }
        if (!f.isDone()) return null;
        themeReads.remove(name);
        try {
            Model.Data d = f.get();
            Model m = Model.upload(d);
            models.put(RoomTheme.file(name), m);
            t = RoomTheme.of(name, m, d.gltf());
            themes.put(name, t);
            System.out.printf("[arcade] room %s: %d parts, %,d triangles, %d lamps%n", name, m.parts.size(),
                    m.triangles(), t.lamps.size());
            return t;
        } catch (ExecutionException | RuntimeException ex) {
            Throwable why = ex instanceof ExecutionException ee && ee.getCause() != null ? ee.getCause() : ex;
            themesMissing.add(name);
            System.err.println("[arcade] cannot load the room " + name + ": " + why);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return null;
    }

    /**
     * The model {@code pet} is drawn with - its breed's own file, else its kind's - once it is read
     * and on the graphics card: null until then, and when there is none. The first call starts
     * reading it in the background (with the rooms'); a later one, each frame on the window's
     * thread, puts it on the card once it is read.
     */
    public Pet.Body pet(Unlockables.PetPick pet) {
        for (String file : Pet.files(pet)) {
            if (petsMissing.contains(file)) continue;
            Pet.Body b = pets.get(file);
            if (b != null) return b;
            Future<Model.Data> f = petReads.get(file);
            if (f == null) {
                Path p = dir.resolve(file);
                if (!Files.isRegularFile(p)) {
                    petsMissing.add(file);
                    continue;
                }
                petReads.put(file, reader().submit(() -> Model.read(p)));
                return null;
            }
            if (!f.isDone()) return null;
            petReads.remove(file);
            try {
                Model m = Model.upload(f.get());
                models.put(file, m);
                b = new Pet.Body(m);
                pets.put(file, b);
                System.out.printf("[arcade] %s: %d parts, %,d triangles%n", file, m.parts.size(), m.triangles());
                return b;
            } catch (ExecutionException | RuntimeException ex) {
                Throwable why = ex instanceof ExecutionException ee && ee.getCause() != null ? ee.getCause() : ex;
                petsMissing.add(file);
                System.err.println("[arcade] cannot load the pet " + file + ": " + why);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return null;
        }
        if (petsMissing.size() < 64 && petsMissing.add("?" + pet.value())) {
            System.err.println("[arcade] no model for the pet " + pet.value() + " in " + dir.resolve("pets"));
        }
        return null;
    }

    /** The thread that reads what is wanted later (the rooms, the pets). */
    private ExecutorService reader() {
        if (themePool == null) {
            themePool = Executors.newSingleThreadExecutor(r -> {
                Thread th = new Thread(r, "room-reader");
                th.setDaemon(true);
                return th;
            });
        }
        return themePool;
    }

    /** The body a look is built on (its model), or null while it is loading or when it is missing. */
    public Avatar.Body body(String body) {
        Avatar.Body b = bodies.get(Appearance.MASCULINE.equals(body) ? Appearance.MASCULINE : Appearance.FEMININE);
        return b != null ? b : bodies.values().stream().findFirst().orElse(null);
    }

    @Override
    public void close() {
        pool.shutdownNow();
        if (themePool != null) themePool.shutdownNow();
        for (Model m : models.values()) m.close();
        models.clear();
    }
}
