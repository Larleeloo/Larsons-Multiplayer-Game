package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A room a player has unlocked at the prize counter ({@code room_office},
 * {@code room_medieval}, {@code room_beach} in tokens/Unlockables), as it is
 * drawn for that player alone: its model ({@code arcade_theme_<name>.glb},
 * made by {@code arcade_room.py} in the 3D-Modeling repository) in place of
 * the arcade's shell (the room model's {@code arcade_shell} and {@code shell_*}
 * parts: its floor, walls, ceiling, doors and posters), its lamps in place of
 * the shell's, and the light round it - the renderer's sky, ground, fog and
 * clear colours and, outdoors, a sun - from the custom properties of its
 * {@code THEME} empty. Where the room is solid, its cabinets and everything
 * used in it stay as they are: a theme is all on the walls, the floor and
 * overhead, so every player walks the same room whichever one they see.
 */
public final class RoomTheme {

    public final String name;
    public final Model model;
    public final List<RoomLayout.Lamp> lamps;
    /** The renderer's options under this room (null where it keeps the arcade's own). */
    public final float[] sky, ground, fog, clear, sun, sunColor;
    public final float fogDensity;

    private RoomTheme(String name, Model model, List<RoomLayout.Lamp> lamps, Map<String, Object> env) {
        this.name = name;
        this.model = model;
        this.lamps = List.copyOf(lamps);
        sky = floats(env, "sky");
        ground = floats(env, "ground");
        fog = floats(env, "fog");
        clear = floats(env, "clear");
        float[] s = floats(env, "sun");
        sun = s == null ? null : unit(s);
        sunColor = floats(env, "sun_color");
        fogDensity = (float) RoomLayout.num(env, "fog_density", -1);
    }

    /** The theme {@code name} as its glTF says (its model already on the graphics card, or null in a test). */
    public static RoomTheme of(String name, Model model, Gltf g) {
        float[][] w = Model.worldMatrices(g);
        List<RoomLayout.Lamp> lamps = new ArrayList<>();
        Map<String, Object> env = Map.of();
        for (int i = 0; i < g.nodes.size(); i++) {
            Gltf.Node n = g.nodes.get(i);
            if ("THEME".equals(n.name)) env = n.extras;
            RoomLayout.Lamp l = RoomLayout.lamp(g, n, w[i]);
            if (l != null) lamps.add(l);
        }
        return new RoomTheme(name, model, lamps, env);
    }

    /** The file a theme is drawn from, in assets/models. */
    public static String file(String name) {
        return "arcade_theme_" + name + ".glb";
    }

    /** Whether {@code name} can be a theme's: a short run of lowercase letters (never a path). */
    public static boolean valid(String name) {
        return name != null && name.matches("[a-z]{1,24}");
    }

    /** Whether a part of the room's model is its shell's, which a theme takes the place of. */
    public static boolean shell(Model.Part p) {
        return p.name.equals("arcade_shell") || p.name.startsWith("shell_");
    }

    /** Set the renderer's light round the room to this theme's (what it leaves out keeps {@code base}'s). */
    public void apply(Renderer.Options o, Renderer.Options base) {
        o.sky = sky != null ? sky : base.sky;
        o.ground = ground != null ? ground : base.ground;
        o.fog = fog != null ? fog : base.fog;
        o.clear = clear != null ? clear : base.clear;
        o.fogDensity = fogDensity >= 0 ? fogDensity : base.fogDensity;
        o.sun = sun;
        o.sunColor = sunColor;
    }

    private static float[] floats(Map<String, Object> m, String key) {
        if (m == null || !(m.get(key) instanceof List<?> list) || list.size() != 3) return null;
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            if (!(list.get(i) instanceof Number n)) return null;
            out[i] = n.floatValue();
        }
        return out;
    }

    private static float[] unit(float[] v) {
        double len = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len < 1e-6) return null;
        return new float[]{(float) (v[0] / len), (float) (v[1] / len), (float) (v[2] / len)};
    }
}
