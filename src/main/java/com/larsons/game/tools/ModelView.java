package com.larsons.game.tools;

import com.larsons.game.core.Screenshot;
import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Looks at a model: opens a window, lights the model from three sides,
 * plays one of its animations and turns round it - and with {@code shot=},
 * saves a picture and closes (what checks a model exported from Blender).
 *
 * <pre>
 *   ./gradlew modelView -Pglb=assets/models/feminine.glb -Pclip=lobby_walk -Pshot=build/view.png
 * </pre>
 * Arguments: the model, then {@code clip=<name>}, {@code time=<seconds>},
 * {@code yaw=<degrees>}, {@code shot=<png>}, {@code hide=<part,part>},
 * {@code show=<part,part>}, {@code size=<w>x<h>}, {@code dist=<metres>},
 * {@code height=<metres>}, {@code tint=<name>:<rrggbb>,...} (a player's
 * colours for the materials that take them; a few are filled in to begin with),
 * {@code look=<appearance>} (a player's whole look, {@code body=...;shirt=hoodie;...}:
 * the parts and colours the game would draw, what is covered left out).
 */
public final class ModelView {

    private ModelView() {}

    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[0]);
        String clipName = null, shot = null;
        double time = 0.5, yaw = 200, dist = 0, height = -1;
        int w = 960, h = 720;
        List<String> hide = new ArrayList<>(), show = new ArrayList<>();
        String lookLine = null;
        Map<String, float[]> tints = new HashMap<>();
        com.larsons.game.g3d.Form form = new com.larsons.game.g3d.Form();
        tint(tints, "skin:c58c6e,hair:3b2a1e,brows:3b2a1e,facialhair:3b2a1e,shirt:2f6fd6,pants:33466b,shoes:f2f2f2,"
                + "socks:ffffff,underwear:3a3a3a,undertop:3a3a3a,hat:c0392b,glasses:222222,earrings:e0b040,"
                + "necklace:e0b040,wrist:e0b040");
        for (int i = 1; i < args.length; i++) {
            String a = args[i];
            String v = a.substring(a.indexOf('=') + 1);
            if (a.startsWith("clip=")) clipName = v;
            else if (a.startsWith("time=")) time = Double.parseDouble(v);
            else if (a.startsWith("yaw=")) yaw = Double.parseDouble(v);
            else if (a.startsWith("shot=")) shot = v;
            else if (a.startsWith("dist=")) dist = Double.parseDouble(v);
            else if (a.startsWith("height=")) height = Double.parseDouble(v);
            else if (a.startsWith("hide=")) hide.addAll(List.of(v.split(",")));
            else if (a.startsWith("show=")) show.addAll(List.of(v.split(",")));
            else if (a.startsWith("tint=")) tint(tints, v);
            else if (a.startsWith("look=")) lookLine = v;
            else if (a.startsWith("size=")) {
                w = Integer.parseInt(v.split("x")[0]);
                h = Integer.parseInt(v.split("x")[1]);
            }
        }
        if (!GLFW.glfwInit()) throw new IllegalStateException("no GLFW");
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);
        long win = GLFW.glfwCreateWindow(w, h, "Model view - " + file.getFileName(), 0, 0);
        GLFW.glfwMakeContextCurrent(win);
        GL.createCapabilities();
        GLFW.glfwSwapInterval(1);
        long t0 = System.nanoTime();
        Model model = Model.load(file);
        System.out.printf("%s: %d parts, %,d triangles, %d materials, %d clips, loaded in %.1f s%n", file.getFileName(),
                model.parts.size(), model.triangles(), model.materials.size(), model.clips.size(),
                (System.nanoTime() - t0) / 1e9);
        for (String p : model.partNames()) {
            int tris = 0;
            for (Model.Part part : model.parts(p)) tris += part.triangles();
            System.out.printf("  part %-40s %,7d triangles%n", p, tris);
        }
        for (Clip c : model.clips.values()) System.out.printf("  clip %-32s %.2f s%n", c.name, c.duration);
        if (lookLine != null) {
            // as the game draws a player: what is worn, in their colours, what it covers left out
            com.larsons.game.lobby.Appearance look = com.larsons.game.mp.Cosmetics.clean(
                    com.larsons.game.lobby.Appearance.parse(lookLine));
            com.larsons.game.mp.Avatar.Body b = new com.larsons.game.mp.Avatar.Body(model);
            show.clear();
            show.addAll(com.larsons.game.mp.Cosmetics.parts(look, b.parts, b.covers));
            tints.putAll(com.larsons.game.mp.Avatar.tints(look));
            Map<String, Double> sliders = com.larsons.game.mp.Sliders.values(look);
            form.set(model, show::contains, k -> sliders.getOrDefault(k, 0.0));
            System.out.println("look " + look + " -> " + show);
        }
        Clip clip = clipName == null ? null : model.clip(clipName);
        if (clipName != null && clip == null) System.out.println("no clip " + clipName);

        // the model's size, for framing it
        float[] min = {1e9f, 1e9f, 1e9f}, max = {-1e9f, -1e9f, -1e9f};
        for (Model.Part p : model.parts) {
            float[] nw = p.skinned ? null : model.nodeWorld[p.node];
            for (int c = 0; c < 8; c++) {
                float x = (c & 1) == 0 ? p.min[0] : p.max[0], y = (c & 2) == 0 ? p.min[1] : p.max[1],
                        z = (c & 4) == 0 ? p.min[2] : p.max[2];
                float[] q = nw == null ? new float[]{x, y, z} : M4.transform(nw, x, y, z);
                for (int k = 0; k < 3; k++) {
                    min[k] = Math.min(min[k], q[k]);
                    max[k] = Math.max(max[k], q[k]);
                }
            }
        }
        if (model.skeleton != null) {
            // skinned parts are in the bones' space: frame the bones as they will be drawn (the
            // clip asked for, else the first one - a rig's rest can lie on its back)
            float[] world = new float[model.skeleton.size() * 16], skin = new float[world.length];
            float[] posed = model.skeleton.newPose();
            Clip framing = clip != null ? clip : model.clips.values().stream().findFirst().orElse(null);
            if (framing != null) framing.sample((float) time, true, posed);
            model.skeleton.skin(posed, world, skin);
            min = new float[]{1e9f, 1e9f, 1e9f};
            max = new float[]{-1e9f, -1e9f, -1e9f};
            for (int b = 0; b < model.skeleton.size(); b++) {
                for (int k = 0; k < 3; k++) {
                    min[k] = Math.min(min[k], world[b * 16 + 12 + k]);
                    max[k] = Math.max(max[k], world[b * 16 + 12 + k]);
                }
            }
            // the skin reaches a little past the joints (the crown, the fingertips, the heels)
            float pad = 0.06f * Math.max(max[1] - min[1], Math.max(max[0] - min[0], max[2] - min[2]));
            for (int k = 0; k < 3; k++) {
                min[k] -= pad;
                max[k] += pad;
            }
        }
        double cx = (min[0] + max[0]) / 2, cy = (min[1] + max[1]) / 2, cz = (min[2] + max[2]) / 2;
        double size = Math.max(max[1] - min[1], Math.max(max[0] - min[0], max[2] - min[2]));
        if (dist <= 0) dist = size * 1.6 + 0.5;
        if (height >= 0) cy = height;
        System.out.printf("bounds (%.2f %.2f %.2f)..(%.2f %.2f %.2f)%n", min[0], min[1], min[2], max[0], max[1], max[2]);

        Renderer r = new Renderer();
        Renderer.Options o = r.options();
        o.sky = new float[]{0.35f, 0.36f, 0.4f};
        o.ground = new float[]{0.12f, 0.11f, 0.1f};
        o.fogDensity = 0;
        o.clear = new float[]{0.18f, 0.18f, 0.2f};
        Camera cam = new Camera();
        cam.fovY = Math.toRadians(35);
        float[] pose = model.skeleton == null ? null : model.skeleton.newPose();
        float[] world = pose == null ? null : new float[model.skeleton.size() * 16];
        float[] skin = pose == null ? null : new float[model.skeleton.size() * 16];
        int frames = 0;
        double t = time;
        while (!GLFW.glfwWindowShouldClose(win)) {
            GLFW.glfwPollEvents();
            int[] fw = new int[1], fh = new int[1];
            GLFW.glfwGetFramebufferSize(win, fw, fh);
            double turn = Math.toRadians(yaw) + (shot == null ? frames * 0.01 : 0);
            cam.x = cx + Math.sin(turn) * dist;
            cam.z = cz + Math.cos(turn) * dist;
            cam.y = cy + size * 0.08;
            cam.yaw = Math.atan2(cx - cam.x, cz - cam.z);
            cam.pitch = Math.atan2(cy - cam.y, Math.hypot(cx - cam.x, cz - cam.z));
            r.begin(cam, fw[0], fh[0]);
            float[] key = {(float) (cam.x + 2), (float) (cy + size), (float) (cam.z + 1)};
            r.light(new Renderer.Light().set(key[0], key[1], key[2], 60, 57, 52, 0));
            r.light(new Renderer.Light().set((float) (cx - 3), (float) (cy + 1), (float) (cz - 2), 12, 14, 20, 0));
            r.light(new Renderer.Light().set((float) cx, (float) (cy + 2), (float) (cz - 4), 18, 18, 22, 0));
            if (pose != null) {
                model.skeleton.rest(pose);
                if (clip != null) clip.sample((float) t, true, pose);
                model.skeleton.skin(pose, world, skin);
            }
            r.draw(model, M4.identity(), skin,
                    p -> (show.isEmpty() || show.contains(p.name)) && !hide.contains(p.name), tints::get, 1,
                    name -> 0, form);
            r.end(fw[0], fh[0]);
            frames++;
            if (shot != null && frames >= 3) {
                Screenshot.capture(fw[0], fh[0], Path.of(shot));
                System.out.println("saved " + shot);
                break;
            }
            GLFW.glfwSwapBuffers(win);
            t += 1 / 60.0;
        }
        r.close();
        model.close();
        GLFW.glfwDestroyWindow(win);
        GLFW.glfwTerminate();
    }

    /** "skin:c58c6e,hair:3b2a1e" into linear colours. */
    private static void tint(Map<String, float[]> into, String list) {
        for (String pair : list.split(",")) {
            String[] kv = pair.split(":");
            if (kv.length != 2) continue;
            int rgb = Integer.parseInt(kv[1].trim(), 16);
            into.put(kv[0].trim(), new float[]{lin((rgb >> 16) & 255), lin((rgb >> 8) & 255), lin(rgb & 255)});
        }
    }

    private static float lin(int c) {
        double s = c / 255.0;
        return (float) (s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4));
    }
}
