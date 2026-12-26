package com.larsons.game.tools;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Form;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.mp.Assets;
import com.larsons.game.mp.Avatar;
import com.larsons.game.mp.Cosmetics;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.lwjgl.opengl.GL33C.*;

/**
 * A sheet of pictures of the lobby's characters, as the game draws them: each
 * tile one look, one moment of one animation and one angle - for checking the
 * wardrobe across the animations in one go (clothes meeting skin, one item
 * meeting another, the hats on the hair, the shoes on the feet).
 *
 * <pre>
 *   ./gradlew modelSheet -Pargs="spec=tiles.txt out=build/sheet.png cols=6 tile=320x420"
 * </pre>
 *
 * Each line of the spec file (blank lines and {@code #} comments skipped):
 * <pre>
 *   body | look | clip@seconds | yaw | frame [| label]
 * </pre>
 * {@code body}: feminine or masculine; {@code look}: an appearance
 * ({@code shirt=hoodie;pants=cargo;...}: the parts and colours the game would
 * draw, what is covered left out; empty: the default look); {@code clip}: an
 * animation's name, or {@code rest}; {@code yaw}: degrees round the
 * character (0: in front of it, 90: its left side); {@code frame}: {@code
 * full}, {@code upper}, {@code chest} (close, a shirt's pockets and buttons), {@code neck} (collars and
 * necklaces), {@code waist} (where a shirt meets trousers), {@code lower}, {@code hips}, {@code crotch}, {@code
 * under} (the crotch from below), {@code thighs}, {@code head}, {@code face}, {@code feet}, {@code lfoot} or
 * {@code rfoot} (one of them), or {@code shoes} (both feet, wide enough for a clown shoe's toe).
 */
public final class ModelSheet {

    private ModelSheet() {}

    private record Tile(String body, String look, String clip, double time, double yaw, String frame, String label) {}

    public static void main(String[] args) throws Exception {
        Path spec = null, out = Path.of("build", "sheet.png"), models = Path.of("assets", "models");
        int cols = 6, tw = 320, th = 420;
        for (String a : args) {
            String v = a.substring(a.indexOf('=') + 1);
            if (a.startsWith("spec=")) spec = Path.of(v);
            else if (a.startsWith("out=")) out = Path.of(v);
            else if (a.startsWith("cols=")) cols = Integer.parseInt(v);
            else if (a.startsWith("models=")) models = Path.of(v);
            else if (a.startsWith("tile=")) {
                tw = Integer.parseInt(v.split("x")[0]);
                th = Integer.parseInt(v.split("x")[1]);
            }
        }
        if (spec == null) throw new IllegalArgumentException("spec=<file> is needed");
        List<Tile> tiles = new ArrayList<>();
        for (String line : Files.readAllLines(spec)) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|", -1);
            if (f.length < 5) throw new IllegalArgumentException("not body | look | clip@t | yaw | frame: " + line);
            String clip = f[2].strip();
            double t = 0;
            if (clip.contains("@")) {
                t = Double.parseDouble(clip.substring(clip.indexOf('@') + 1));
                clip = clip.substring(0, clip.indexOf('@'));
            }
            String label = f.length > 5 ? f[5].strip() : clip + (clip.equals("rest") ? "" : " " + t + "s") + "  " + f[3].strip() + "°";
            tiles.add(new Tile(f[0].strip(), f[1].strip(), clip, t, Double.parseDouble(f[3].strip()), f[4].strip(), label));
        }
        int rows = (tiles.size() + cols - 1) / cols;

        if (!GLFW.glfwInit()) throw new IllegalStateException("no GLFW");
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_TRUE);
        long win = GLFW.glfwCreateWindow(tw, th, "Model sheet", 0, 0);
        GLFW.glfwMakeContextCurrent(win);
        GL.createCapabilities();
        GLFW.glfwSwapInterval(0);

        Map<String, Model> loaded = new HashMap<>();
        Map<String, Avatar.Body> bodies = new HashMap<>();
        Renderer r = new Renderer();
        Renderer.Options o = r.options();
        o.sky = new float[]{0.35f, 0.36f, 0.4f};
        o.ground = new float[]{0.12f, 0.11f, 0.1f};
        o.fogDensity = 0;
        o.bloom = false;
        o.clear = new float[]{0.18f, 0.18f, 0.2f};
        Camera cam = new Camera();
        cam.fovY = Math.toRadians(30);
        cam.near = 0.02;
        BufferedImage sheet = new BufferedImage(cols * tw, rows * th, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        ByteBuffer buf = MemoryUtil.memAlloc(tw * th * 4);
        long t0 = System.nanoTime();
        for (int i = 0; i < tiles.size(); i++) {
            Tile tile = tiles.get(i);
            if (tile.body.startsWith("pet:")) {
                drawPet(tile, models, loaded, r, cam, tw, th);
                grab(sheet, g, buf, tile, i, cols, tw, th);
                GLFW.glfwSwapBuffers(win);
                continue;
            }
            Model model = loaded.get(tile.body);
            if (model == null) {
                model = Model.load(models.resolve(Assets.bodyFile(tile.body)));
                loaded.put(tile.body, model);
                bodies.put(tile.body, new Avatar.Body(model));
            }
            Avatar.Body body = bodies.get(tile.body);
            // "hide=a,b" in the look (not a slot): leave out the parts of those items (body: the skin);
            // "show=a,b": these parts too, whether the look has them or not; "slide=waist:-1,hips:0.5": sliders; "lit=yes": light-up soles lit, as a footfall
            // lights them in the game
            List<String> hide = new ArrayList<>(), more = new ArrayList<>();
            Map<String, Double> slide = new HashMap<>();
            boolean lit = false;
            StringBuilder rest = new StringBuilder();
            for (String kv : tile.look.split(";")) {
                if (kv.startsWith("hide=")) hide.addAll(List.of(kv.substring(5).split(",")));
                else if (kv.startsWith("show=")) more.addAll(List.of(kv.substring(5).split(",")));
                else if (kv.startsWith("slide=")) {
                    for (String one : kv.substring(6).split(",")) {
                        slide.put(one.substring(0, one.indexOf(':')).strip(), Double.parseDouble(one.substring(one.indexOf(':') + 1)));
                    }
                } else if (kv.startsWith("lit=")) lit = !kv.equals("lit=no");
                else if (!kv.isBlank()) rest.append(rest.isEmpty() ? "" : ";").append(kv);
            }
            Appearance asked = rest.isEmpty() ? Cosmetics.defaults(tile.body)
                    : Appearance.parse("body=" + tile.body + ";" + rest);
            Appearance look = Cosmetics.clean(asked);
            for (Map.Entry<String, Double> e : com.larsons.game.mp.Sliders.values(look).entrySet()) slide.putIfAbsent(e.getKey(), e.getValue());
            Set<String> show = new HashSet<>(Cosmetics.parts(look, body.parts, body.covers));
            show.removeIf(p -> hide.stream().anyMatch(h -> p.equals(h) || Cosmetics.item(p).equals(h)
                    || h.equals("body") && Cosmetics.item(p).equals(Cosmetics.HEAD)));
            show.addAll(more);
            Map<String, float[]> tints = Avatar.tints(look);
            if (lit) {
                tints.put("lights_l", new float[]{1f, 0.06f, 0.08f});
                tints.put("lights_r", new float[]{0.05f, 0.9f, 1f});
            }

            Form form = new Form();
            form.set(model, show::contains, k -> slide.getOrDefault(k, 0.0));
            Skeleton sk = model.skeleton.hung(form.hang());
            float[] pose = sk.newPose(), world = new float[sk.size() * 16], skin = new float[sk.size() * 16];
            sk.rest(pose);
            if (!tile.clip.equals("rest")) {
                Clip c = model.clip(tile.clip);
                if (c == null) System.out.println("no clip " + tile.clip + " in " + tile.body);
                else c.sample((float) tile.time, true, pose);
            }
            sk.skin(pose, world, skin);
            double[] aim = frame(model, world, tile.frame);
            double half = aim[3] / 2, dist = half / Math.tan(cam.fovY / 2) + 0.05;
            double yaw = Math.toRadians(tile.yaw), lift = Math.toRadians(switch (tile.frame) {
                case "feet", "shoes", "lfoot", "rfoot" -> 12;
                case "under" -> -28;
                default -> 6;
            });
            cam.x = aim[0] + Math.sin(yaw) * Math.cos(lift) * dist;
            cam.z = aim[2] + Math.cos(yaw) * Math.cos(lift) * dist;
            cam.y = aim[1] + Math.sin(lift) * dist;
            cam.yaw = Math.atan2(aim[0] - cam.x, aim[2] - cam.z);
            cam.pitch = -lift;
            r.begin(cam, tw, th);
            // a key light over the camera's shoulder, a cool fill from the other side, a rim from behind
            double kx = Math.sin(yaw + 0.6), kz = Math.cos(yaw + 0.6), fx = Math.sin(yaw - 1.4), fz = Math.cos(yaw - 1.4);
            r.light(new Renderer.Light().set((float) (aim[0] + kx * 3), (float) (aim[1] + 2), (float) (aim[2] + kz * 3),
                    70, 66, 60, 0));
            r.light(new Renderer.Light().set((float) (aim[0] + fx * 3), (float) (aim[1] + 0.5), (float) (aim[2] + fz * 3),
                    18, 20, 26, 0));
            r.light(new Renderer.Light().set((float) (aim[0] - Math.sin(yaw) * 3), (float) (aim[1] + 1.5),
                    (float) (aim[2] - Math.cos(yaw) * 3), 22, 22, 26, 0));
            r.draw(model, M4.identity(), skin, p -> show.contains(p.name), tints::get, 1,
                    name -> slide.getOrDefault(name, 0.0), form);
            r.end(tw, th);
            form.close();
            grab(sheet, g, buf, tile, i, cols, tw, th);
            GLFW.glfwSwapBuffers(win);
        }
        g.dispose();
        MemoryUtil.memFree(buf);
        if (out.getParent() != null) Files.createDirectories(out.getParent());
        ImageIO.write(sheet, "png", out.toFile());
        System.out.printf("saved %s: %d tiles in %.1f s%n", out, tiles.size(), (System.nanoTime() - t0) / 1e9);
        r.close();
        for (Model m : loaded.values()) m.close();
        GLFW.glfwDestroyWindow(win);
        GLFW.glfwTerminate();
    }

    /** Copies what was drawn into the sheet at tile i, with its label. */
    private static void grab(BufferedImage sheet, Graphics2D g, ByteBuffer buf, Tile tile, int i, int cols, int tw, int th) {
        glPixelStorei(GL_PACK_ALIGNMENT, 1);
        glReadBuffer(GL_BACK);
        glReadPixels(0, 0, tw, th, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        int ox = (i % cols) * tw, oy = (i / cols) * th;
        for (int y = 0; y < th; y++) {
            for (int x = 0; x < tw; x++) {
                int k = ((th - 1 - y) * tw + x) * 4;
                sheet.setRGB(ox + x, oy + y, (buf.get(k) & 0xFF) << 16 | (buf.get(k + 1) & 0xFF) << 8 | buf.get(k + 2) & 0xFF);
            }
        }
        g.setColor(new Color(0, 0, 0, 140));
        g.fillRect(ox, oy, tw, 20);
        g.setColor(Color.WHITE);
        g.drawString(tile.label, ox + 6, oy + 15);
        g.setColor(new Color(0, 0, 0));
        g.drawRect(ox, oy, tw - 1, th - 1);
    }

    /**
     * A pet's tile: {@code pet:<file>} (under the models folder, e.g. {@code pet:pets/pet_puppy_0.glb}), the
     * look {@code variant=<n>} (a colour's parts, {@code body@n}; default 0), frame {@code full} (the whole
     * animal), {@code top} (the whole animal from above), {@code head}, {@code ears} (the top of the head, close),
     * {@code feet} (the paws on the floor, close) or {@code @<bone>} (close on that bone, e.g. {@code @shell}).
     */
    private static void drawPet(Tile tile, Path models, Map<String, Model> loaded, Renderer r, Camera cam, int tw, int th)
            throws java.io.IOException {
        String file = tile.body.substring(4);
        Model model = loaded.get(tile.body);
        if (model == null) {
            Path f = Path.of(file);
            model = Model.load(f.isAbsolute() ? f : models.resolve(file));
            loaded.put(tile.body, model);
        }
        int variant = 0;
        for (String kv : tile.look.split(";")) if (kv.startsWith("variant=")) variant = Integer.parseInt(kv.substring(8).strip());
        String mine = "@" + variant;
        float[] pose = model.skeleton.newPose(), world = new float[model.skeleton.size() * 16],
                skin = new float[model.skeleton.size() * 16];
        model.skeleton.rest(pose);
        if (!tile.clip.equals("rest")) {
            Clip c = model.clip(tile.clip);
            if (c == null) System.out.println("no clip " + tile.clip + " in " + file);
            else c.sample((float) tile.time, true, pose);
        }
        model.skeleton.skin(pose, world, skin);
        // the bones' reach, padded: the whole animal
        double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
        for (int b = 0; b < model.skeleton.size(); b++) {
            for (int a = 0; a < 3; a++) {
                lo[a] = Math.min(lo[a], world[b * 16 + 12 + a]);
                hi[a] = Math.max(hi[a], world[b * 16 + 12 + a]);
            }
        }
        lo[1] = Math.min(lo[1], 0);
        double size = Math.max(hi[1] - lo[1], Math.max(hi[0] - lo[0], hi[2] - lo[2]));
        double aspect = (double) tw / th;
        double[] aim;
        int hb = model.skeleton.bone("head");
        int fb = tile.frame.startsWith("@") ? model.skeleton.bone(tile.frame.substring(1)) : -1;
        if (tile.frame.startsWith("@") && fb < 0) {
            throw new IllegalArgumentException("no bone " + tile.frame.substring(1) + " in " + file);
        }
        switch (fb >= 0 ? "bone" : tile.frame) {
            case "bone" -> aim = new double[]{world[fb * 16 + 12], world[fb * 16 + 13], world[fb * 16 + 14], size * 0.5};
            case "head" -> aim = new double[]{world[hb * 16 + 12], world[hb * 16 + 13] + size * 0.05, world[hb * 16 + 14],
                    size * 0.42};
            case "ears" -> aim = new double[]{world[hb * 16 + 12], world[hb * 16 + 13] + size * 0.16, world[hb * 16 + 14],
                    size * 0.3};
            case "feet" -> aim = new double[]{(lo[0] + hi[0]) / 2, size * 0.12, (lo[2] + hi[2]) / 2, size * 0.5};
            default -> {
                double pad = size * 0.22;
                double h = Math.max(hi[1] - lo[1] + pad * 1.5, (Math.max(hi[0] - lo[0], hi[2] - lo[2]) + pad * 2) / aspect);
                aim = new double[]{(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2 + size * 0.04, (lo[2] + hi[2]) / 2, h};
            }
        }
        double half = aim[3] / 2, dist = half / Math.tan(cam.fovY / 2) + 0.05;
        double yaw = Math.toRadians(tile.yaw), lift = Math.toRadians(switch (tile.frame) {
            case "feet" -> 8;
            case "top" -> 72;
            default -> 14;
        });
        cam.x = aim[0] + Math.sin(yaw) * Math.cos(lift) * dist;
        cam.z = aim[2] + Math.cos(yaw) * Math.cos(lift) * dist;
        cam.y = aim[1] + Math.sin(lift) * dist;
        cam.yaw = Math.atan2(aim[0] - cam.x, aim[2] - cam.z);
        cam.pitch = -lift;
        r.begin(cam, tw, th);
        double kx = Math.sin(yaw + 0.6), kz = Math.cos(yaw + 0.6), fx = Math.sin(yaw - 1.4), fz = Math.cos(yaw - 1.4);
        r.light(new Renderer.Light().set((float) (aim[0] + kx * 3), (float) (aim[1] + 2), (float) (aim[2] + kz * 3),
                70, 66, 60, 0));
        r.light(new Renderer.Light().set((float) (aim[0] + fx * 3), (float) (aim[1] + 0.5), (float) (aim[2] + fz * 3),
                18, 20, 26, 0));
        r.light(new Renderer.Light().set((float) (aim[0] - Math.sin(yaw) * 3), (float) (aim[1] + 1.5),
                (float) (aim[2] - Math.cos(yaw) * 3), 22, 22, 26, 0));
        r.draw(model, M4.identity(), skin, p -> !p.name.contains("@") || p.name.endsWith(mine), n -> null, 1);
        r.end(tw, th);
    }

    /** Where to aim and how tall a slice of the posed character to fit: {x, y, z, height}. */
    private static double[] frame(Model model, float[] world, String frame) {
        var sk = model.skeleton;
        java.util.function.Function<String, double[]> at = n -> {
            int b = sk.bone(n);
            if (b < 0) return new double[]{0, 1, 0};
            return new double[]{world[b * 16 + 12], world[b * 16 + 13], world[b * 16 + 14]};
        };
        // (how high the eyes are above the joint of the head differs between the characters)
        double[] eye = sk.bone("eye.L") < 0 ? null : at.apply("eye.L");
        double[] head = at.apply("Head"), hips = at.apply("Hips"), l = at.apply("LeftFoot"), rf = at.apply("RightFoot"),
                lk = at.apply("LeftLeg"), rk = at.apply("RightLeg"), chest = at.apply("Spine2");
        double[] feet = {(l[0] + rf[0]) / 2, Math.min(l[1], rf[1]), (l[2] + rf[2]) / 2};
        double[] knees = {(lk[0] + rk[0]) / 2, (lk[1] + rk[1]) / 2, (lk[2] + rk[2]) / 2};
        return switch (frame) {
            case "head" -> new double[]{head[0], head[1] + 0.08, head[2], 0.36};
            case "face" -> new double[]{head[0], eye == null ? head[1] + 0.07 : eye[1] - 0.025, head[2], 0.24};
            case "eyes" -> new double[]{head[0], eye == null ? head[1] + 0.09 : eye[1], head[2], 0.15};
            case "upper" -> new double[]{chest[0], chest[1] - 0.02, chest[2], 0.95};
            case "chest" -> new double[]{chest[0], chest[1] + 0.02, chest[2], 0.42};
            case "neck" -> new double[]{head[0], head[1] - 0.08, head[2], 0.34};
            case "waist" -> new double[]{hips[0], hips[1] + 0.06, hips[2], 0.4};
            case "hips" -> new double[]{hips[0], hips[1] - 0.05, hips[2], 0.62};
            case "crotch", "under" -> new double[]{hips[0], hips[1] - 0.12, hips[2], 0.34};
            case "thighs" -> new double[]{hips[0], hips[1] - 0.26, hips[2], 0.30};
            case "lower" -> new double[]{knees[0], knees[1] - 0.02, knees[2], 1.05};
            case "feet" -> new double[]{feet[0], feet[1] + 0.06, feet[2] + 0.03, 0.42};
            case "shoes" -> new double[]{feet[0], feet[1] + 0.09, feet[2] + 0.1, 0.8};
            case "lfoot" -> new double[]{l[0], l[1] - 0.02, l[2] + 0.03, 0.34};
            case "rfoot" -> new double[]{rf[0], rf[1] - 0.02, rf[2] + 0.03, 0.34};
            default -> {
                double top = head[1] + 0.25, bottom = Math.min(feet[1], hips[1] - 0.9) - 0.08;
                // (with room for a hat and for long shoes)
                yield new double[]{(head[0] + feet[0]) / 2, (top + bottom) / 2, (hips[2] + feet[2]) / 2, (top - bottom) * 1.12};
            }
        };
    }
}
