package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Form;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * One player's character as it is drawn: the body their look is built on,
 * the parts they wear in their colours ({@link Cosmetics}), and the
 * animation their movement calls for - standing, walking, running and
 * sprinting blended by speed with the feet kept in step, crouching, in the
 * air, or playing an emote - with a short cross-fade whenever it changes.
 *
 * <p>The body turns toward where the player moves (walking backward, it
 * keeps facing ahead and the walk plays in reverse), and when the player
 * stands and looks far enough round, it turns on the spot to follow. The
 * head and the eyes are there first ({@link Face}); hair swings after
 * ({@link Sway}).
 *
 * <p>Its body and face are shaped as the player's sliders say ({@link
 * Sliders}, {@link Form}), and it is drawn as tall as they are: everything
 * worked out in the model's own space is that much larger in the room.
 */
public final class Avatar {

    /**
     * The skin's textures are evened out to this brightness when the models
     * are made ({@code glb_finish.py}, SKIN_LEVEL), so that a tint of the
     * skin's colour divided by it shows that colour.
     */
    public static final double SKIN_LEVEL = 0.68;

    /** How long a change of animation takes to blend in, seconds. */
    static final double FADE = 0.2;

    /** The tints a glowing piece of clothing takes its glow from ({@code hat_glow}: the hat's colour, made vivid). */
    static final List<String> GLOWS = List.of("hat", "shirt", "pants");

    /**
     * Light-up sneakers: each sole's lights ({@code lights_l}, {@code
     * lights_r}) come on as that foot comes down - its ankle back under
     * STEP_DOWN metres off the floor after rising over STEP_UP - and blink
     * as they die away over FLASH seconds, in the next of these colours.
     */
    static final double STEP_UP = 0.125, STEP_DOWN = 0.100, FLASH = 0.9;
    static final float[][] FLASH_COLOURS = {{1f, 0.06f, 0.08f}, {0.08f, 1f, 0.2f}, {0.12f, 0.3f, 1f},
            {1f, 0.15f, 0.85f}, {0.05f, 0.9f, 1f}, {1f, 0.8f, 0.05f}};
    /** The lights when they are off: dark, but still a little lit. */
    static final float LIGHTS_OFF = 0.03f;

    /** A character model and what is known about it: its parts, what each covers, its clips. */
    public static final class Body {
        public final Model model;
        public final Set<String> parts;
        public final Map<String, List<String>> covers = new HashMap<>();
        /** How far the soles of each pair of shoes ({@code shoes_loafers} ...) are under the bare foot, metres. */
        final Map<String, Double> soles = new HashMap<>();
        final Clip idle, walk, run, sprint, crouchIdle, crouchWalk, jump, fall, sit;
        final Map<Emote, Clip> emotes = new LinkedHashMap<>();
        final int hips;

        public Body(Model model) {
            this.model = model;
            this.parts = Set.copyOf(model.partNames());
            for (Model.Part p : model.parts) {
                if (p.name.startsWith("shoes_")) soles.merge(Cosmetics.item(p.name), (double) -p.min[1], Math::max);
                if (covers.containsKey(p.name)) continue;
                Object c = p.node >= 0 && p.node < model.gltf.nodes.size()
                        ? model.gltf.nodes.get(p.node).extras.get("covers") : null;
                List<String> list = new ArrayList<>();
                if (c instanceof String s) for (String r : s.split(",")) if (!r.isBlank()) list.add(r.trim());
                covers.put(p.name, list);
            }
            idle = model.clip("idle");
            walk = model.clip("walk");
            run = model.clip("run");
            sprint = model.clip("sprint");
            crouchIdle = model.clip("crouch_idle");
            crouchWalk = model.clip("crouch_walk");
            jump = model.clip("jump");
            fall = model.clip("fall");
            sit = model.clip("sit");
            for (Emote e : Emote.values()) {
                Clip c = model.clip(e.clip);
                if (c != null) emotes.put(e, c);
            }
            hips = model.skeleton == null ? -1 : model.skeleton.bone("Hips");
        }
    }

    private enum Mode { MOVE, CROUCH, AIR, EMOTE, SIT }

    private final Body body;
    /** Its bones, hung as its shoulders and hips are wide. */
    private Skeleton sk;
    /** Its own shape. */
    private final Form form = new Form();
    /** How large it is drawn (1: as the model is). */
    private double scale = 1;
    private Appearance look;
    private Set<String> show = Set.of();
    private final Map<String, float[]> tints = new HashMap<>();
    private final Face face;
    private final Sway sway;
    /** How much the head goes where the player looks: less while the whole body says something. */
    private double looks = 1;
    /** Which way it stands whatever its player looks at (before a mirror), or null. */
    private Double stands;
    /** As its clips have it; and that with the head turned, the hands where they reach. */
    private final float[] pose, posed;
    private final float[] target, from, world, skin;
    private final float[] matrix = new float[16];
    /** Where in the sitting loop this one is (so a table of them does not breathe as one). */
    private final double sitOffset = Math.random() * 4;

    private Mode mode = Mode.MOVE;
    private double fade;
    /** Walking, running and sprinting, the feet kept in step as they blend. */
    private final Gait gait;
    private double idleTime, crouchTime, airTime, emoteTime, groundTime, sitTime;
    private Emote emote;
    private int emoteSeq = -1;
    private double bodyYaw;
    private boolean placed;
    /** Where it was last drawn and how fast it moved (worked out from where it was drawn, frame to frame). */
    private double x, y, z, speed, moveYaw;
    /** The ankles (light-up sneakers' footfalls): their bones, whether each is up, its lights and their colour. */
    private final int[] ankles = {-1, -1};
    private final boolean[] footUp = new boolean[2];
    private final double[] lights = new double[2];
    private final int[] lightColour = new int[2];
    private int colourStep;
    private boolean lightUp;
    /**
     * At the air hockey table: where the right hand reaches (the mallet's knob, in the room; null: nowhere), how
     * far into reaching it is (0..1), and how far the body is drawn from where it stands to follow its mallet
     * (along the floor: its end of the table is as wide as the table).
     */
    private double[] reachAt;
    private double reachWeight, offX, offZ, lean;
    /** How much higher than barefoot it stands: as thick as its soles are ({@link Body#soles}), metres. */
    private double lift;
    private Reach reach, rest;
    /** How far toward the table a body at its end is drawn (its belly to the rail), metres. */
    static final double TO_THE_RAIL = 0.22;
    /** How far back from where it stands a body seen through its own eyes at the table is drawn (its neck out of sight). */
    static final double SEEN_BACK = 0.08;

    public Avatar(Body body, Appearance look) {
        this.body = body;
        this.sk = body.model.skeleton;
        int n = sk == null ? 0 : sk.size();
        pose = sk == null ? null : sk.newPose();
        posed = sk == null ? null : sk.newPose();
        face = sk == null ? null : new Face(sk);
        sway = sk == null ? null : new Sway(sk);
        target = sk == null ? null : sk.newPose();
        gait = sk == null ? null : new Gait(sk);
        from = sk == null ? null : sk.newPose();
        world = new float[n * 16];
        skin = new float[n * 16];
        if (sk != null) {
            ankles[0] = sk.bone("LeftFoot");
            ankles[1] = sk.bone("RightFoot");
        }
        setLook(look);
    }

    public Body body() {
        return body;
    }

    public Appearance look() {
        return look;
    }

    /**
     * Reach the right hand for (x, y, z) in the room (an air hockey mallet's knob), and when {@code at} has three
     * more, rest the left on that point (the table's rail); null: let go. Four numbers: the right hand only, the
     * body standing upright where it is (seen through its own eyes, bowed over the table it would fill the view).
     * Seven: both hands (a claw machine's drop button, then its joystick), the body upright where it stands.
     */
    public void reach(double[] at) {
        reachAt = at;
    }

    /** Wear {@code look} (cleaned: what the catalogue does not know is left off). */
    public void setLook(Appearance look) {
        Appearance clean = Cosmetics.clean(look);
        if (clean.equals(this.look)) return;
        this.look = clean;
        show = Cosmetics.parts(clean, body.parts, body.covers);
        Map<String, Double> sliders = Sliders.values(clean);
        form.set(body.model, show::contains, k -> sliders.getOrDefault(k, 0.0));
        if (sk != null) sk = body.model.skeleton.hung(form.hang());
        scale = Sliders.scale(clean);
        tints.clear();
        tints.putAll(tints(clean));
        String shoes = Cosmetics.worn(clean, Cosmetics.Slot.SHOES);
        lightUp = "lightup".equals(shoes);
        lift = shoes == null ? 0 : Math.max(0, body.soles.getOrDefault(Cosmetics.Slot.SHOES.part(shoes), 0.0));
    }

    /**
     * The linear colours {@code look} tints the model's materials with, by
     * tint name: the wardrobe's, the glows' (made vivid: {@link #GLOWS}),
     * and the light-up soles' (off).
     */
    public static Map<String, float[]> tints(Appearance look) {
        Map<String, float[]> m = new HashMap<>();
        int skinRgb = Cosmetics.color(look, "skin");
        float[] s = linear(skinRgb);
        for (int i = 0; i < 3; i++) s[i] /= (float) SKIN_LEVEL;
        m.put("skin", s);
        for (String t : Cosmetics.TINTS) m.put(t, linear(Cosmetics.color(look, t)));
        for (String t : GLOWS) m.put(t + "_glow", vivid(m.get(t)));
        m.put("lights_l", new float[]{LIGHTS_OFF, LIGHTS_OFF, LIGHTS_OFF});
        m.put("lights_r", new float[]{LIGHTS_OFF, LIGHTS_OFF, LIGHTS_OFF});
        return m;
    }

    /** {@code c} (linear) at full brightness, its hue kept: a glow in that colour. Black glows white. */
    static float[] vivid(float[] c) {
        float max = Math.max(c[0], Math.max(c[1], c[2]));
        if (max < 0.02f) return new float[]{1, 1, 1};
        return new float[]{c[0] / max, c[1] / max, c[2] / max};
    }

    /** 0xRRGGBB (sRGB) as linear RGB. */
    public static float[] linear(int rgb) {
        return new float[]{lin(rgb >> 16 & 255), lin(rgb >> 8 & 255), lin(rgb & 255)};
    }

    private static float lin(int c) {
        double v = c / 255.0;
        return (float) (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
    }

    /** How far the face's shape {@code name} is on now. */
    double morph(String name) {
        return face == null ? 0 : face.morph(name);
    }

    /** Stand facing {@code yaw} and nowhere else, the head with the body: before a mirror. */
    public void stand(double yaw) {
        stands = yaw;
    }

    /** Whether the part named {@code name} is drawn (worn, or skin nothing covers). */
    public boolean shows(String name) {
        return show.contains(name);
    }

    private static final java.util.List<String> HEAD_ITEMS = java.util.List.of("eyes_", Cosmetics.BROWS, "hair_",
            "facialhair_", "hat_", "glasses_", "earrings_");

    /** The parts of the head and what is worn on it: left out when the player looks through these eyes. */
    public static boolean headPart(String name) {
        if (Cosmetics.item(name).equals(Cosmetics.HEAD)) return true;
        for (String head : HEAD_ITEMS) if (name.startsWith(head)) return true;
        return false;
    }

    // ------------------------------------------------------------------ animation

    /**
     * Move on by {@code dt} seconds, drawn as {@code s} says (where it is,
     * where it looks, on the ground or not, crouching, an emote).
     */
    public void update(double dt, PlayerState s) {
        if (dt <= 0) dt = 1e-4;
        // how fast it really moves: from where it is drawn (smooth for others, whatever the network did)
        if (!placed) {
            x = s.x;
            y = s.y;
            z = s.z;
            bodyYaw = s.yaw;
            placed = true;
        }
        double dx = s.x - x, dz = s.z - z;
        double measured = Math.hypot(dx, dz) / dt;
        boolean put = measured > 12;        // a teleport (a spawn, a doorway into another room): not a speed
        if (put) measured = Math.hypot(s.vx, s.vz);
        speed += (measured - speed) * Math.min(1, dt * 12);
        if (put) {
            if (Math.hypot(s.vx, s.vz) > 0.05) moveYaw = Math.atan2(s.vx, s.vz);
        } else if (Math.hypot(dx, dz) > 1e-5) {
            moveYaw = Math.atan2(dx, dz);
        }
        x = s.x;
        y = s.y;
        z = s.z;

        groundTime = s.onGround ? groundTime + dt : 0;
        airTime = s.onGround ? 0 : airTime + dt;
        Emote e = s.emote != 0 && s.emoteLeft > 0 ? Emote.of(s.emote) : null;
        if (e != null && (e != emote || s.emoteSeq != emoteSeq)) {
            emoteTime = 0;
            emoteSeq = s.emoteSeq;
        }
        emote = e;
        Mode want = s.seated ? Mode.SIT
                : !s.onGround && airTime > 0.06 ? Mode.AIR
                : emote != null && body.emotes.containsKey(emote) && speed < 0.6 ? Mode.EMOTE
                : s.crouching ? Mode.CROUCH : Mode.MOVE;
        if (want != mode) {
            if (pose != null) System.arraycopy(pose, 0, from, 0, pose.length);
            fade = FADE;
            mode = want;
        }
        fade = Math.max(0, fade - dt);
        turn(dt, s);
        if (sk == null) return;

        idleTime += dt;
        crouchTime += dt;
        emoteTime += dt;
        sitTime += dt;
        boolean backward = speed > 0.3 && Math.abs(wrap(moveYaw - s.yaw)) > Math.toRadians(100);
        sk.rest(target);
        switch (mode) {
            case MOVE -> {
                // (longer legs take longer steps)
                gait.play(dt, speed / scale, backward, body.idle, idleTime, new Clip[]{body.walk, body.run, body.sprint},
                        new double[]{Move.WALK_SPEED, Move.RUN_SPEED, Move.SPRINT_SPEED}, target);
                double hard = Math.max(0, Math.min(1, (speed - Move.WALK_SPEED) / (Move.SPRINT_SPEED - Move.WALK_SPEED)));
                face.play(body.idle, idleTime, true, 1 - 0.7 * hard);
                face.play("open", 0.22 * hard);
                face.play("brow_down", 0.30 * hard);
            }
            case CROUCH -> {
                Clip c = body.crouchIdle != null ? body.crouchIdle : body.idle;
                gait.play(dt, speed / scale, backward, c, crouchTime,
                        new Clip[]{body.crouchWalk != null ? body.crouchWalk : body.walk},
                        new double[]{Move.CROUCH_SPEED}, target);
                face.play(c, crouchTime, true, 1);
            }
            case AIR -> air();
            case SIT -> {
                // in a chair: sitting, each player at their own point in the loop (no table of them breathing as one)
                Clip c = body.sit != null ? body.sit : body.idle;
                if (c != null) c.sample((float) (sitTime + sitOffset), true, target);
                face.play(c, sitTime + sitOffset, true, 1);
            }
            case EMOTE -> {
                Clip c = body.emotes.get(emote);
                boolean loop = c.duration < emote.seconds - 0.05;
                c.sample((float) emoteTime, loop, target);
                face.play(c, emoteTime, loop, 1);
            }
        }
        float w = (float) (1 - fade / FADE);
        Skeleton.blend(from, target, w * w * (3 - 2 * w), pose);
        System.arraycopy(pose, 0, posed, 0, pose.length);
        double much = mode != Mode.EMOTE ? s.atTable ? 0.5 : 1 : emote == Emote.TALK ? 0.6 : 0.15;
        looks += (much - looks) * Math.min(1, dt * 6);
        if (stands != null) face.look(dt, posed, 0, 0, 1);
        else face.look(dt, posed, wrap(s.yaw - bodyYaw), s.pitch, looks);
        sk.skin(posed, world, skin);
        reach(dt, s);
        if (sway.any()) {
            place(0, 0, scale);
            sway.swing(dt, sk, posed, world, skin, matrix);
        }
        if (lightUp) lights(dt);
    }

    /** Where it stands, into {@link #matrix}: moved {@code (dx, dz)} along the floor, {@code large} times as large as the model. */
    private void place(double dx, double dz, double large) {
        // (sitting, half of how much higher or lower a seat would be for it: the other half its legs and the seat share)
        double seat = mode == Mode.SIT ? 0.26 * (1 - large) : 0;
        M4.placement(x + dx + offX, y + lift * large + seat, z + dz + offZ, bodyYaw, large, matrix, 0);
    }

    /**
     * The hand on the mallet, at the air hockey table: the body drawn up to the table's end and across it to
     * follow the mallet (a step or so either way), bowing over the table as far as the mallet is up it, the arm
     * reaching it ({@link Reach}).
     */
    private void reach(double dt, PlayerState s) {
        boolean on = reachAt != null && s.atTable;
        boolean upright = reachAt != null && (reachAt.length == 4 || reachAt.length == 7);
        // (at a claw machine's controls: where it stands, both hands on the desk)
        boolean still = reachAt != null && reachAt.length == 7;
        reachWeight += ((on ? 1 : 0) - reachWeight) * Math.min(1, dt * 6);
        double wantX = 0, wantZ = 0;
        double fx = Math.sin(bodyYaw), fz = Math.cos(bodyYaw), rx = -Math.cos(bodyYaw), rz = Math.sin(bodyYaw);
        if (on && !still) {
            double dx = reachAt[0] - x, dz = reachAt[2] - z;
            double across = dx * rx + dz * rz;
            // across to it, the right hand's way (the hand is to the right of the body's middle)
            double side = Math.max(-0.42, Math.min(0.42, across - 0.18));
            double rail = upright ? -SEEN_BACK : TO_THE_RAIL;
            wantX = rx * side + fx * rail;
            wantZ = rz * side + fz * rail;
        }
        double k = Math.min(1, dt * 7);
        offX += (wantX - offX) * k;
        offZ += (wantZ - offZ) * k;
        if (reachWeight < 0.01 || reachAt == null || sk == null) {
            lean = 0;
            return;
        }
        if (reach == null) {
            reach = new Reach(sk, true);
            rest = new Reach(sk, false);
        }
        if (!reach.able()) return;
        // the target in the model's own space: from where the body is drawn, turned back by the way it faces
        double dx = (reachAt[0] - (x + offX)) / scale, dy = (reachAt[1] - (y + lift * scale)) / scale, dz = (reachAt[2] - (z + offZ)) / scale;
        double c = Math.cos(bodyYaw), sn = Math.sin(bodyYaw);
        double mx = dx * c - dz * sn, mz = dx * sn + dz * c;
        // bowing over the table no faster than a body would
        double want = on && !upright ? reach.leanFor(world, mx, dy, mz) : 0;
        lean += Math.max(-dt * 2.5, Math.min(dt * 2.5, (want - lean) * Math.min(1, dt * 10)));
        reach.apply(sk, posed, world, skin, mx, dy, mz, smooth(reachWeight), lean);
        if (reachAt.length >= 6 && rest.able()) {
            // the other hand on the rail, the body already bowed
            double lx = (reachAt[3] - (x + offX)) / scale, ly = (reachAt[4] - (y + lift * scale)) / scale, lz = (reachAt[5] - (z + offZ)) / scale;
            rest.apply(sk, posed, world, skin, lx * c - lz * sn, ly, lx * sn + lz * c, smooth(reachWeight), 0);
        }
    }

    /** Light-up sneakers: a footfall lights that foot's sole in the next colour, blinking as it dies away. */
    private void lights(double dt) {
        for (int k = 0; k < 2; k++) {
            lights[k] = Math.max(0, lights[k] - dt / FLASH);
            if (ankles[k] >= 0) {
                double h = world[ankles[k] * 16 + 13];
                if (h > STEP_UP) {
                    footUp[k] = true;
                } else if (footUp[k] && h < STEP_DOWN) {
                    footUp[k] = false;
                    lights[k] = 1;
                    colourStep = (colourStep + 1) % FLASH_COLOURS.length;
                    lightColour[k] = colourStep;
                }
            }
            tints.put(k == 0 ? "lights_l" : "lights_r", lightTint(k));
        }
    }

    /** The colour foot {@code k}'s lights are now (a tint: the sole's glow and its colour). */
    float[] lightTint(int k) {
        double since = (1 - lights[k]) * FLASH;
        double left = lights[k] * lights[k];
        // on for a moment, then blinking quickly as it fades
        boolean on = since < 0.14 || ((int) (since * 16)) % 2 == 0;
        float b = (float) (left * (on ? 1 : 0.2));
        float[] c = FLASH_COLOURS[lightColour[k]];
        return new float[]{LIGHTS_OFF + (c[0] - LIGHTS_OFF) * b, LIGHTS_OFF + (c[1] - LIGHTS_OFF) * b,
                LIGHTS_OFF + (c[2] - LIGHTS_OFF) * b};
    }

    /** How bright foot {@code k}'s light-up sole is now, 0..1 (0: off, or no light-up sneakers). */
    public double lights(int k) {
        return lightUp ? lights[k] : 0;
    }

    /** Off the ground: the jump's take-off, then falling - the hips kept where they stand (the physics lifts it). */
    private void air() {
        if (body.jump != null && airTime < body.jump.duration * 0.55) {
            body.jump.sample((float) (body.jump.duration * 0.25 + airTime), false, target);
            face.play(body.jump, body.jump.duration * 0.25 + airTime, false, 1);
        } else if (body.fall != null) {
            body.fall.sample((float) airTime, true, target);
            face.play(body.fall, airTime, true, 1);
        } else if (body.idle != null) {
            body.idle.sample((float) idleTime, true, target);
        }
        if (body.hips >= 0) {
            float[] rest = sk.restPose();
            int o = body.hips * Skeleton.STRIDE + Skeleton.T;
            target[o + 1] = Math.max(target[o + 1], rest[o + 1]) * 0.3f + rest[o + 1] * 0.7f;
        }
    }

    /** Which way the body faces: where it moves (backward: ahead), or, standing, where it looks once that is far round. */
    private void turn(double dt, PlayerState s) {
        if (stands != null) {
            bodyYaw = wrap(stands);
            return;
        }
        if (s.seated || s.atTable) {
            // the way the chair faces (or down the air hockey table), at once (they were put there)
            bodyYaw = wrap(s.seatYaw);
            return;
        }
        double want;
        double rate;
        if (speed > 0.4 && mode != Mode.EMOTE) {
            double rel = wrap(moveYaw - s.yaw);
            want = Math.abs(rel) > Math.toRadians(100) ? moveYaw + Math.PI : moveYaw;
            // strafing: half toward the side, the rest of the way the legs' business
            if (Math.abs(rel) > Math.toRadians(35) && Math.abs(rel) < Math.toRadians(145)) {
                want = s.yaw + wrap(want - s.yaw) * 0.55;
            }
            rate = 10;
        } else {
            double off = wrap(s.yaw - bodyYaw);
            want = Math.abs(off) > Math.toRadians(65) || mode == Mode.CROUCH ? s.yaw : bodyYaw;
            rate = 5;
        }
        double d = wrap(want - bodyYaw);
        bodyYaw += d * Math.min(1, dt * rate);
        bodyYaw = wrap(bodyYaw);
    }

    private static double wrap(double a) {
        a = (a + Math.PI) % (2 * Math.PI);
        if (a < 0) a += 2 * Math.PI;
        return a - Math.PI;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    /** The way the body faces, radians (yaw 0: +Z). */
    public double facing() {
        return bodyYaw;
    }

    /** How fast it moves, metres a second (as drawn). */
    public double speed() {
        return speed;
    }

    /** The world position of {@code bone} as last posed (null: no such bone). */
    public double[] bone(String name) {
        if (sk == null) return null;
        int i = sk.bone(name);
        if (i < 0) return null;
        place(0, 0, scale);
        float[] p = M4.transform(matrix, world[i * 16 + 12], world[i * 16 + 13], world[i * 16 + 14]);
        return new double[]{p[0], p[1], p[2]};
    }

    /** How high its eyes are over where it stands, metres. */
    public double eyes() {
        double[] l = bone("eye.L"), r = bone("eye.R");
        if (l != null && r != null) return (l[1] + r[1]) / 2 - y;
        double[] head = bone("Head");
        return head == null ? Move.EYE : head[1] + 0.1 * scale - y;
    }

    /** How large it is drawn (1: as its model is). */
    public double scale() {
        return scale;
    }

    // ------------------------------------------------------------------ drawing

    /**
     * Draw it where it was last updated; {@code also} picks among the parts
     * shown (null: all of them) - the player's own head is left out when
     * they look through its eyes.
     */
    public void draw(Renderer r, Predicate<String> also, float alpha) {
        draw(r, also, alpha, 0, 0);
    }

    /** How far round where it stands a character reaches (a swinging arm, a stride): what a doorway may cut. */
    public static final double REACH = 0.75;

    /** Where it was last placed (its feet). */
    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    /**
     * {@link #draw(Renderer, Predicate, float)}, moved {@code (dx, dz)} along the floor: the body under a first-person camera (which is as high over the
     * floor for everyone, so nobody is taller here than it takes to stay under it).
     */
    public void draw(Renderer r, Predicate<String> also, float alpha, double dx, double dz) {
        if (!placed) return;
        place(dx, dz, also != null && (dx != 0 || dz != 0) ? Math.min(1, scale) : scale);
        r.draw(body.model, matrix, sk == null ? null : skin,
                p -> show.contains(p.name) && (also == null || also.test(p.name)), tints::get, alpha, this::morph, form);
        r.shadow(x + offX, y, z + offZ, 0.42 * scale, 0.55);
    }
}
