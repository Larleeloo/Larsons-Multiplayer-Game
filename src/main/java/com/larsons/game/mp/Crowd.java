package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.net.Session;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Everyone in the lobby as they are drawn: an {@link Avatar} for each
 * player, in their look, moved on each frame from where the session says
 * they are - with their footsteps, heard from where the camera is.
 */
public final class Crowd {

    /** One player's character and the footsteps it has taken. */
    private static final class One {
        Avatar avatar;
        double stride;
        boolean wasOnGround = true;
        int emoteSeq = -1;
    }

    private final Assets assets;
    private final Map<Integer, One> people = new HashMap<>();
    private final Map<Integer, PlayerState> where = new HashMap<>();
    private double listenX, listenY, listenZ, listenYaw;
    private boolean heard = true;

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

    /** Move everyone on by {@code dt} as {@code s} has them this frame. */
    public void update(double dt, Session s) {
        where.clear();
        if (s == null || !s.joined()) {
            people.clear();
            return;
        }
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
            one.avatar.update(dt, e.getValue());
            steps(one, e.getValue(), dt, id == s.myId());
        }
        for (Integer id : gone) people.remove(id);
    }

    /** A footstep each half stride on the ground, a sound when a jump leaves it and when it lands. */
    private void steps(One one, PlayerState st, double dt, boolean mine) {
        double v = one.avatar.speed();
        boolean ground = st.onGround;
        double dx = st.x - listenX, dz = st.z - listenZ, dy = st.y - listenY;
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
     * Draw everyone but {@code skip} (-1: no one left out); {@code parts}
     * picks among the parts of player {@code partsFor} alone.
     */
    public void draw(Renderer r, int skip, int partsFor, Predicate<String> parts) {
        for (Map.Entry<Integer, One> e : people.entrySet()) {
            if (e.getKey() == skip || e.getValue().avatar == null) continue;
            e.getValue().avatar.draw(r, e.getKey() == partsFor ? parts : null, 1);
        }
    }

    public void clear() {
        people.clear();
        where.clear();
    }
}
