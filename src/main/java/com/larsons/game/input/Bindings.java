package com.larsons.game.input;

import com.larsons.game.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which keys, mouse buttons and gamepad inputs each {@link Action} is: up to
 * {@link #SLOTS} on the keyboard and mouse and as many on the gamepad, the
 * defaults until the player changes them (Pause, Controls), kept in {@code
 * config/controls.json}.
 *
 * <p>One input does one thing: binding it to an action takes it away from
 * whatever had it, on the same device - among the actions in its {@link
 * #scope} (the arcade's own, say: what the program does not use keeps its
 * defaults and is no matter) that are ever listened for at the same time
 * ({@link Action#meets}: a key may be one thing in the lobby and another in
 * the looter-shooter).
 */
public final class Bindings {

    /** How many binds an action has on each device. */
    public static final int SLOTS = 2;

    private final Map<Action, List<Bind>> keys = new EnumMap<>(Action.class);
    private final Map<Action, List<Bind>> pads = new EnumMap<>(Action.class);
    /** The actions an input can be taken from (the program's own). */
    private java.util.function.Predicate<Action> scope = a -> true;

    public Bindings() {
        reset();
    }

    /** Only the actions {@code in} accepts take part: an input bound is taken from those alone. */
    public Bindings scope(java.util.function.Predicate<Action> in) {
        scope = in == null ? a -> true : in;
        return this;
    }

    /** Every action back to the keys and buttons it comes with. */
    public void reset() {
        for (Action a : Action.values()) {
            keys.put(a, new ArrayList<>(a.defaultKeys()));
            pads.put(a, new ArrayList<>(a.defaultPads()));
        }
    }

    /** One device's binds back to what they come with. */
    public void reset(boolean pad) {
        for (Action a : Action.values()) {
            (pad ? pads : keys).put(a, new ArrayList<>(pad ? a.defaultPads() : a.defaultKeys()));
        }
    }

    /** The keys and mouse buttons of {@code a}. */
    public List<Bind> keys(Action a) { return keys.get(a); }

    /** The gamepad inputs of {@code a}. */
    public List<Bind> pads(Action a) { return pads.get(a); }

    /** {@code a}'s binds on the gamepad ({@code pad}) or the keyboard and mouse. */
    public List<Bind> of(Action a, boolean pad) { return pad ? pads.get(a) : keys.get(a); }

    /** The action {@code bind} is (the first of them, where it is one in the lobby and one in the looter-shooter), or null. */
    public Action actionOf(Bind bind) {
        return holder(bind, null);
    }

    /** Of the actions that are listened for at the same time as {@code with} (null: of all), the one {@code bind} is, or null. */
    private Action holder(Bind bind, Action with) {
        if (bind == null) return null;
        Map<Action, List<Bind>> map = bind.onPad() ? pads : keys;
        for (Map.Entry<Action, List<Bind>> e : map.entrySet()) {
            if (scope.test(e.getKey()) && (with == null || with.meets(e.getKey())) && e.getValue().contains(bind)) return e.getKey();
        }
        return null;
    }

    /**
     * Make {@code bind} slot {@code slot} of {@code a}: it is taken from
     * whatever action had it. Returns the action it was taken from (null:
     * none, or {@code a} itself - or it was not taken at all: the only key
     * of an action that must have one).
     */
    public Action set(Action a, int slot, Bind bind) {
        if (bind == null) return null;
        Map<Action, List<Bind>> map = bind.onPad() ? pads : keys;
        // the last key of an action that must have one stays its, unless it has another to fall back to
        Action holder = holder(bind, a);
        if (holder != null && holder != a && holder.required() && !bind.onPad() && map.get(holder).size() == 1) {
            boolean spare = false;
            for (Bind d : holder.defaultKeys()) spare |= !d.equals(bind) && holder(d, holder) == null;
            if (!spare) return null;
        }
        Action had = null;
        for (Map.Entry<Action, List<Bind>> e : map.entrySet()) {
            if (scope.test(e.getKey()) && a.meets(e.getKey()) && e.getValue().remove(bind) && e.getKey() != a) had = e.getKey();
        }
        List<Bind> list = map.get(a);
        if (slot >= 0 && slot < list.size()) list.set(slot, bind);
        else if (list.size() < SLOTS) list.add(bind);
        else list.set(SLOTS - 1, bind);
        // an action that must have a key gets its own back when its last was taken
        if (had != null && had.required() && !bind.onPad() && map.get(had).isEmpty()) {
            for (Bind d : had.defaultKeys()) if (holder(d, had) == null) map.get(had).add(d);
        }
        return had;
    }

    /** Take slot {@code slot} of {@code a} away ({@code pad}: on the gamepad); false when it must keep it. */
    public boolean clear(Action a, int slot, boolean pad) {
        List<Bind> list = of(a, pad);
        if (slot < 0 || slot >= list.size()) return false;
        if (!pad && a.required() && list.size() == 1) return false;
        list.remove(slot);
        return true;
    }

    /** Whether everything (in scope) is as it comes. */
    public boolean isDefault() {
        for (Action a : Action.values()) {
            if (!scope.test(a)) continue;
            if (!keys.get(a).equals(a.defaultKeys()) || !pads.get(a).equals(a.defaultPads())) return false;
        }
        return true;
    }

    // --- the file ----------------------------------------------------------------------

    /** As JSON: each action's binds, by its key. */
    public Map<String, Object> json() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Action a : Action.values()) {
            List<Object> all = new ArrayList<>();
            for (Bind b : keys.get(a)) all.add(b.save());
            for (Bind b : pads.get(a)) all.add(b.save());
            out.put(a.key(), all);
        }
        return out;
    }

    /** Take up what {@link #json} wrote: an action not in it keeps what it comes with. */
    public void read(Map<String, Object> j) {
        reset();
        if (j == null) return;
        for (Action a : Action.values()) {
            if (!(j.get(a.key()) instanceof List<?> list)) continue;
            List<Bind> k = new ArrayList<>(), p = new ArrayList<>();
            for (Object o : list) {
                Bind b = Bind.parse(String.valueOf(o));
                if (b == null) continue;
                List<Bind> into = b.onPad() ? p : k;
                if (into.size() < SLOTS && !into.contains(b)) into.add(b);
            }
            if (k.isEmpty() && a.required()) k.addAll(a.defaultKeys());
            keys.put(a, k);
            pads.put(a, p);
        }
    }

    /** The bindings in {@code file}, or the defaults when there is none (or it cannot be read). */
    public static Bindings load(Path file) {
        Bindings b = new Bindings();
        if (file != null && Files.isRegularFile(file)) {
            try {
                b.read(Json.asObject(Json.parse(Files.readString(file, StandardCharsets.UTF_8))));
            } catch (IOException | RuntimeException e) {
                System.err.println("[controls] ignoring " + file + ": " + e.getMessage());
            }
        }
        return b;
    }

    public void save(Path file) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, Json.stringify(json()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[controls] cannot save: " + e.getMessage());
        }
    }
}
