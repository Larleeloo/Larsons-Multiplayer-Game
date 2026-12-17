package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Unlockables;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Everyone in the lobby as they are drawn: an {@link Avatar} for each
 * player, in their look, moved on each frame from where the session says
 * they are - with their footsteps, heard from where the camera is - and the
 * {@link Pet} each has out, following them.
 */
public final class Crowd {

    /** One player's character and the footsteps it has taken, and their pet. */
    private static final class One {
        Avatar avatar;
        Pet pet;
        double stride;
        boolean wasOnGround = true;
        int emoteSeq = -1;
    }

    private final Assets assets;
    private final Map<Integer, One> people = new HashMap<>();
    private final Map<Integer, PlayerState> where = new HashMap<>();
    private double listenX, listenY, listenZ, listenYaw;
    private boolean heard = true;
    /**
     * What moves on just before everyone does each frame ({@code dt} seconds: the air hockey tables), and where
     * each player's right hand reaches then (on their mallet; null: nowhere): the lobby's.
     */
    private java.util.function.DoubleConsumer before;
    private java.util.function.BiFunction<Integer, PlayerState, double[]> hands;

    public Crowd(Assets assets) {
        this.assets = assets;
    }

    /** Where the sounds are heard from (the camera), and which way it faces. */
    public void listener(double x, double y, double z, double yaw) {
        listenX = x;
        listenY = y;
        listenZ = z;
        listenYaw = yaw;
    }

    /** Whether their footsteps are heard (not under a menu over the whole screen). */
    public void hear(boolean on) {
        heard = on;
    }

    /**
     * {@code before} moved on each frame just before everyone is (by the frame's seconds), and each player's
     * right hand reaching where {@code hands} says (null: nowhere): the air hockey tables, the mallets in
     * their players' hands.
     */
    public void hands(java.util.function.DoubleConsumer before,
                      java.util.function.BiFunction<Integer, PlayerState, double[]> hands) {
        this.before = before;
        this.hands = hands;
    }

    /** Move everyone on by {@code dt} as {@code s} has them this frame. */
    public void update(double dt, Session s) {
        where.clear();
        if (s == null || !s.joined()) {
            people.clear();
            return;
        }
        if (before != null) before.accept(dt);
        PlayerState me = s.me();
        if (me != null) where.put(s.myId(), me);
        where.putAll(s.others());
        Set<Integer> gone = new HashSet<>(people.keySet());
        for (Map.Entry<Integer, PlayerState> e : where.entrySet()) {
            int id = e.getKey();
            gone.remove(id);
            Session.Person p = s.person(id);
            Appearance look = p == null ? Appearance.defaults() : p.look;
            One one = people.computeIfAbsent(id, k -> new One());
            Avatar.Body body = assets.body(look.body());
            if (body == null) continue;
            if (one.avatar == null || one.avatar.body() != body) one.avatar = new Avatar(body, look);
            else one.avatar.setLook(look);
            one.avatar.reach(hands == null ? null : hands.apply(id, e.getValue()));
            one.avatar.update(dt, e.getValue());
            steps(one, e.getValue(), dt, id == s.myId(), s.world());
            pet(one, look, e.getValue(), dt, s.world());
        }
        for (Integer id : gone) people.remove(id);
    }

    /**
     * The pet {@code look} has out, following its owner (none: none; its model still loading: none yet).
     * An owner gone through the casino's doorway is followed there: the pet goes after them as if
     * they were beyond the doorway in its own room, and through the doorway after them.
     */
    private void pet(One one, Appearance look, PlayerState st, double dt, World w) {
        Unlockables.PetPick pick = Unlockables.pet(look.get(Unlockables.PET));
        if (pick == null) {
            one.pet = null;
            return;
        }
        Pet.Body body = assets.pet(pick);
        if (body == null) {
            if (one.pet != null && !one.pet.pick().equals(pick)) one.pet = null;
            return;
        }
        if (one.pet == null || one.pet.body() != body || !one.pet.pick().equals(pick)) one.pet = new Pet(body, pick);
        Pet pet = one.pet;
        double ox = st.x, oy = st.y, oz = st.z;
        if (w != null && pet.placed()) {
            int there = w.roomAt(pet.x(), pet.z()), owner = w.roomAt(ox, oz);
            World.Portal p = there == owner ? null : w.portal(there, owner);
            if (p != null) {
                double vx = ox - p.tx(), vz = oz - p.tz();
                if (Math.hypot(vx - pet.x(), vz - pet.z()) < Pet.LOST) {
                    ox = vx;
                    oy -= p.ty();
                    oz = vz;
                }
            }
        }
        double px = pet.x(), py = pet.y(), pz = pet.z();
        boolean was = pet.placed();
        pet.update(dt, w, ox, oy, oz, one.avatar.facing(), one.avatar.speed(), st.onGround);
        if (w != null && was && Math.hypot(pet.x() - px, pet.z() - pz) < 2) {
            World.Portal through = w.crossing(px, pz, pet.x(), pet.z(), py);
            if (through != null) pet.shift(through.tx(), through.ty(), through.tz());
        }
    }

    /**
     * The owner of the pet someone at (x, z) looking along {@code yaw} can reach to pet - a puppy
     * or a kitten within {@code reach} metres, the nearest of those ahead - or -1.
     */
    public int petNear(double x, double z, double yaw, double reach) {
        int best = -1;
        double bestScore = Double.MAX_VALUE, fx = Math.sin(yaw), fz = Math.cos(yaw);
        for (Map.Entry<Integer, One> e : people.entrySet()) {
            Pet p = e.getValue().pet;
            if (p == null || !p.placed() || !Pet.pettable(p.pick())) continue;
            double dx = p.x() - x, dz = p.z() - z, d = Math.hypot(dx, dz);
            if (d > reach) continue;
            double facing = d < 1e-6 ? 1 : (dx * fx + dz * fz) / d;
            if (facing < 0.3) continue;
            double score = d * (2 - facing);
            if (score < bestScore) {
                bestScore = score;
                best = e.getKey();
            }
        }
        return best;
    }

    /** Player {@code owner}'s pet, or null. */
    public Pet pet(int owner) {
        One o = people.get(owner);
        return o == null ? null : o.pet;
    }

    /** Someone petted or fed someone's pet (the host told everyone): it turns to them, happy, or eating. */
    public void petActed(Protocol.PetAction a) {
        Pet p = pet(a.owner());
        PlayerState by = where.get(a.by());
        if (p == null || by == null) return;
        One them = people.get(a.by());
        double facing = them != null && them.avatar != null ? them.avatar.facing() : Math.atan2(p.x() - by.x, p.z() - by.z);
        p.act(a.action() == Protocol.PET_FEED, by.x, by.z, facing);
    }

    /** A footstep each half stride on the ground, a sound when a jump leaves it and when it lands. */
    private void steps(One one, PlayerState st, double dt, boolean mine, World w) {
        double v = one.avatar.speed();
        boolean ground = st.onGround;
        double[] at = heard(w, st.x, st.y, st.z);
        double dx = at[0] - listenX, dz = at[2] - listenZ, dy = at[1] - listenY;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double near = mine ? 1 : Math.max(0, 1 - dist / 14.0);
        double pan = 0;
        if (!mine && dist > 0.5) {
            // the listener's right: (-cos yaw, sin yaw)
            pan = Math.max(-1, Math.min(1, (dx * -Math.cos(listenYaw) + dz * Math.sin(listenYaw)) / dist));
        }
        String body = one.avatar.look().body();
        if (heard && ground && !one.wasOnGround && near > 0.02) {
            Sounds.play(SoundKeys.player(body, "land"), 0.55 * near, pan);
        }
        if (heard && !ground && one.wasOnGround && st.vy > 1 && near > 0.02) {
            Sounds.play(SoundKeys.player(body, "jump"), 0.5 * near, pan);
        }
        // an emote's voice, as it starts (a voice line says its line)
        if (st.emote != 0 && st.emoteLeft > 0 && st.emoteSeq != one.emoteSeq) {
            if (one.emoteSeq >= 0 && heard && near > 0.02) {
                String voice = voice(Emote.of(st.emote));
                if (voice != null) Sounds.play(SoundKeys.player(body, voice), 0.8 * near, pan);
            }
            one.emoteSeq = st.emoteSeq;
        } else if (one.emoteSeq < 0) {
            one.emoteSeq = st.emoteSeq;
        }
        one.wasOnGround = ground;
        if (!ground || v < 0.4) {
            one.stride = 0.6;
            return;
        }
        // a step every 0.7 m walking, longer strides running
        double step = 0.55 + Math.min(0.5, v * 0.07);
        one.stride += v * dt;
        if (one.stride >= step) {
            one.stride -= step;
            if (heard && near > 0.02) {
                double loud = (st.crouching ? 0.25 : st.walking ? 0.35 : 0.5) * near * (mine ? 0.8 : 1);
                // clown shoes honk with every step instead
                boolean clown = "clown".equals(one.avatar.look().get(Cosmetics.Slot.SHOES.key));
                Sounds.play(SoundKeys.player(body, clown ? "footstep_clown" : "footstep_stone"), clown ? loud * 0.8
                        : loud, pan);
            }
        }
    }

    /** What {@code e} says as it starts (a body's sound), or null. */
    static String voice(Emote e) {
        if (e == null) return null;
        if (e.voice != null) return e.voice;
        return switch (e) {
            case LAUGH -> "emote_laugh";
            case SAD -> "emote_cry";
            case SURPRISE -> "emote_surprise";
            case ANGRY -> "emote_angry";
            default -> null;
        };
    }

    /** The character of player {@code id}, or null. */
    public Avatar avatar(int id) {
        One o = people.get(id);
        return o == null ? null : o.avatar;
    }

    /** Where player {@code id} is drawn this frame, or null. */
    public PlayerState state(int id) {
        return where.get(id);
    }

    /**
     * Draw everyone but {@code skip} (-1: no one left out), and every pet, where the stage's camera sees
     * them (in its room, and through the casino's doorway); {@code parts} picks among the parts of
     * player {@code partsFor} alone.
     */
    public void draw(Stage stage, int skip, int partsFor, Predicate<String> parts) {
        draw(stage, skip, partsFor, parts, 0);
    }

    /**
     * {@link #draw(Stage, int, int, Predicate)}, anyone within {@code clear} metres of the camera (along the
     * floor) seen through, the fainter the nearer: a camera looking over those standing round something (the
     * air hockey table watched from its side) at it.
     */
    public void draw(Stage stage, int skip, int partsFor, Predicate<String> parts, double clear) {
        Renderer r = stage.renderer();
        for (Map.Entry<Integer, One> e : people.entrySet()) {
            // (every pet, the one of the player left out too: they draw themselves, not their pet)
            Pet pet = e.getValue().pet;
            if (pet != null && pet.placed()) {
                stage.place(pet.x(), pet.y(), pet.z(), pet.reach(), () -> pet.draw(r));
            }
            Avatar a = e.getValue().avatar;
            if (e.getKey() == skip || a == null) continue;
            Predicate<String> also = e.getKey() == partsFor ? parts : null;
            float alpha = clear > 0 ? seenThrough(stage, a.x(), a.y(), a.z(), clear) : 1;
            stage.place(a.x(), a.y(), a.z(), Avatar.REACH, () -> a.draw(r, also, alpha));
        }
    }

    /** How solid someone at (x, y, z) is drawn when those within {@code clear} metres of the camera are seen through. */
    static float seenThrough(Stage stage, double x, double y, double z, double clear) {
        double[] seen = stage.seen(x, y, z);
        if (seen == null) return 1;
        double d = Math.hypot(seen[0] - stage.camera.x, seen[2] - stage.camera.z);
        return (float) Math.max(0.2, Math.min(1, (d - 0.3) / clear));
    }

    /** Where (x, y, z) is heard from: through the casino's doorway when it is in the other room. */
    private double[] heard(World w, double x, double y, double z) {
        if (w == null) return new double[]{x, y, z};
        int there = w.roomAt(x, z), here = w.roomAt(listenX, listenZ);
        World.Portal p = there == here ? null : w.portal(here, there);
        return p == null ? new double[]{x, y, z} : new double[]{x - p.tx(), y - p.ty(), z - p.tz()};
    }

    public void clear() {
        people.clear();
        where.clear();
    }
}
