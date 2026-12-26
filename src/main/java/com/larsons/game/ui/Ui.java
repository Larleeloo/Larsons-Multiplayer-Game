package com.larsons.game.ui;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.gfx.Batch;
import com.larsons.game.gfx.Font;
import com.larsons.game.gfx.Texture;
import com.larsons.game.gfx.Window;
import com.larsons.game.input.Input;
import com.larsons.game.math.Mat4;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

/**
 * An immediate-mode UI drawn on the GPU: call {@link #begin()}, describe the
 * frame's panels, text and buttons, call {@link #end()}. A button reports a
 * click the frame it happens; nothing is retained between frames except
 * which widget has keyboard focus, which the menus keep themselves.
 *
 * <p>Coordinates are logical pixels from the top left, like the engine's
 * Java2D menus, so HiDPI displays get sharper text and the same layout.
 */
public final class Ui implements AutoCloseable {

    private final Window window;
    private final Batch batch;
    private final Texture white;
    /** The look's own textures, made once: oak, parchment, a rivet, a round disc and a cog; and nothing beside white, for soft edges. */
    private final Texture wood, parchment, rivet, disc, cog, ramp;
    /**
     * What everything is written in, from the smallest - a label that would not otherwise fit, on two lines - to a page's title.
     * {@code label}: what a gauge is called, on the HUD: small, but lettered like the rest.
     */
    public record Letters(Font tiny, Font small, Font label, Font body, Font large, Font title) implements AutoCloseable {

        @Override
        public void close() {
            for (Font f : new Font[]{tiny, small, label, body, large, title}) f.close();
        }
    }

    /** What is written in just now ({@link #letters}). */
    public Font tiny, small, label, body, large, title;
    private final Letters own;

    private boolean clickTaken;
    /** The arcade's look ({@link #Ui(Window, Batch, boolean)}). */
    public final boolean neon;
    /** Where drawing (and the pointer) is kept to - a scrolled panel - or none (w &lt; 0). */
    private float clipX, clipY, clipW = -1, clipH;
    /** The lowest point drawn since {@link #measure()}. */
    private float lowest = Float.NEGATIVE_INFINITY;
    /** The slider being dragged (by where it is drawn), or {@code Long.MIN_VALUE}. */
    private long dragging = Long.MIN_VALUE;

    public Ui(Window window, Batch batch) {
        this(window, batch, false);
    }

    /**
     * {@code neon}: the arcade's look - dark glass edged in neon light, plain
     * lettering - instead of stained oak and brass (the colours are
     * {@link Theme#arcade}'s).
     */
    public Ui(Window window, Batch batch, boolean neon) {
        this.window = window;
        this.batch = batch;
        this.neon = neon;
        this.white = Texture.white();
        float s = window.scale();
        // the small print stays plain, to be read; what is said larger is in serif, as inked
        // (in the arcade: plain throughout, the titles bold and square, as on a cabinet's marquee)
        String words = neon ? java.awt.Font.SANS_SERIF : java.awt.Font.SERIF;
        own = new Letters(new Font(12, false, s), new Font(14, false, s), new Font(words, 15, true, s), new Font(words, neon ? 17 : 18, false, s),
                new Font(words, neon ? 23 : 24, true, s), new Font(neon ? java.awt.Font.MONOSPACED : java.awt.Font.SERIF, 56, true, s));
        letters(null);
        int n = Medieval.TILE;
        wood = Texture.tiled(com.larsons.game.gfx.PixelData.of(Medieval.woodPixels(n, 7), n, n));
        parchment = Texture.tiled(com.larsons.game.gfx.PixelData.of(Medieval.parchmentPixels(n, 11), n, n));
        rivet = Texture.upload(com.larsons.game.gfx.PixelData.of(brassRivet(32), 32, 32), false);
        disc = Texture.upload(com.larsons.game.gfx.PixelData.of(Medieval.discPixels(64), 64, 64), false);
        cog = Texture.upload(com.larsons.game.gfx.PixelData.of(cogPixels(128, 10), 128, 128), false);
        ramp = Texture.upload(com.larsons.game.gfx.PixelData.of(new int[]{0x00FFFFFF, 0xFFFFFFFF}, 2, 1), false);
    }

    /** A domed brass rivet, {@code n} across, lit from the top left. */
    static int[] brassRivet(int n) {
        int[] argb = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
                double r = Math.hypot(dx, dy);
                double a = Math.max(0, Math.min(1, (1 - r) * n / 2));
                double nz = Math.sqrt(Math.max(0, 1 - r * r));
                double lit = Math.max(0, Math.min(1, -0.5 * dx - 0.55 * dy + 0.65 * nz));
                double k = 0.35 + 0.75 * Math.pow(lit, 1.6), spec = Math.pow(lit, 14) * 90;
                int rr = (int) Math.min(255, 196 * k + spec), gg = (int) Math.min(255, 150 * k + spec),
                        bb = (int) Math.min(255, 70 * k + spec * 0.7);
                argb[y * n + x] = ((int) Math.round(a * 255) << 24) | (rr << 16) | (gg << 8) | bb;
            }
        }
        return argb;
    }

    /**
     * A white cog, {@code n} across, with {@code teeth} teeth, a rim and a
     * hub with spokes between: tinted brass or iron when it is drawn.
     */
    static int[] cogPixels(int n, int teeth) {
        int[] argb = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                // 3 x 3 samples a pixel, for a smooth edge
                int hit = 0;
                for (int sy = 0; sy < 3; sy++) {
                    for (int sx = 0; sx < 3; sx++) {
                        double dx = (x + (sx + 0.5) / 3) / n * 2 - 1, dy = (y + (sy + 0.5) / 3) / n * 2 - 1;
                        double r = Math.hypot(dx, dy), a = Math.atan2(dy, dx);
                        double tooth = Math.cos(a * teeth);
                        double outer = tooth > 0.25 ? 0.98 : 0.80;
                        boolean solid = r <= outer && r >= 0.56;                       // the rim and its teeth
                        solid |= r <= 0.26 && r >= 0.09;                                // the hub
                        solid |= r < 0.58 && r > 0.24 && Math.abs(Math.sin(a * 2.5)) < 0.22 / Math.max(0.2, r * 2.2);
                        if (solid) hit++;
                    }
                }
                argb[y * n + x] = (Math.round(hit * 255f / 9) << 24) | 0xFFFFFF;
            }
        }
        return argb;
    }

    /** Write in {@code l} from now on; null: in its own letters again. */
    public void letters(Letters l) {
        if (l == null) l = own;
        tiny = l.tiny;
        small = l.small;
        label = l.label;
        body = l.body;
        large = l.large;
        title = l.title;
    }

    public Batch batch() { return batch; }

    /** Device pixels per logical pixel (2 on a Retina screen): what a font made for the UI is rasterised at. */
    public float scale() { return window.scale() * zoom; }

    public Texture white() { return white; }

    public Input input() { return window.input(); }

    public int width() { return zoom == 1 ? window.width() : (int) Math.ceil(window.width() / zoom - 1e-3); }

    public int height() { return zoom == 1 ? window.height() : (int) Math.ceil(window.height() / zoom - 1e-3); }

    /** Where the pointer is, as things are laid out. */
    private double pointerX() { return input().mouseX() / zoom; }

    private double pointerY() { return input().mouseY() / zoom; }

    /** Start drawing UI on top of whatever is on screen. */
    public void begin() {
        targetsOff = false;
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        ortho = Mat4.orthographic(0, window.width(), window.height(), 0, -1, 1);
        batch.begin(ortho);
        clickTaken = false;
        turned = false;
        zoom = 1;
        fine = soft = 0;
        glass = false;
    }

    private Mat4 ortho;
    private boolean turned;
    /** How many times as large as it is laid out everything is drawn now ({@link #zoom(float)}). */
    private float zoom = 1;
    /** Then: device pixels per unit of the layout, for what is drawn to begin and end with a pixel; 0: it is drawn where it is laid out. */
    private float fine;

    /**
     * From now on until {@link #end()} everything is drawn {@code k} times as large, on a screen that is so many times smaller to
     * whoever lays it out ({@link #width}, {@link #height}): a layout made for a small window fills a large one and stays as easy
     * to read. The pointer goes by the same measure. Letters should be made for it ({@link #scale}).
     */
    public void zoom(float k) {
        zoom = k;
        fine = k == 1 ? 0 : window.scale() * k;
        ortho = Mat4.orthographic(0, window.width() / k, window.height() / k, 0, -1, 1);
        batch.projection(ortho);
        turned = false;
    }

    /** Half a pixel, in units of the layout, while slanting and round edges are drawn smooth; 0: they are not. */
    private float soft;

    /**
     * From now on until {@link #end()} lines, arcs, triangles and diamonds have smooth edges: the last pixel of each fades out,
     * where it would be all there or not at all.
     */
    public void smooth() {
        soft = 0.5f / (window.scale() * zoom);
    }

    /** Panels, buttons and sliders are plain dark glass now ({@link #glass()}). */
    private boolean glass;

    /**
     * From now on until {@link #end()} panels, buttons and sliders are plain dark glass with round corners and pale letters, where
     * they would be neon: for a game that has a look of its own, over which the arcade's lights would shout.
     */
    public void glass() {
        glass = true;
    }

    /** Whether it is so now. */
    public boolean isGlass() {
        return glass;
    }

    private static final float[] PANE = Theme.rgb(20, 14, 21, 0.95f), PALE = Theme.rgb(214, 204, 210, 1f), GILT = Theme.rgb(255, 210, 96, 1f);

    /** The edge from {@code (x0, y0)} to {@code (x1, y1)}: white there, and nothing half a pixel or more to the side {@code (nx, ny)}, a pixel long in all. */
    private void feather(float x0, float y0, float x1, float y1, float nx, float ny, float[] c) {
        batch.quad(ramp, x0 + nx, y0 + ny, 0, x0, y0, 0, x1, y1, 0, x1 + nx, y1 + ny, 0, 0.25f, 0.5f, 0.75f, 0.5f, c[0], c[1], c[2], c[3]);
    }

    /** A filled shape without dents, its corners in a row round it: {@code x, y} of each. */
    private void shape(float[] c, float... at) {
        int n = at.length / 2;
        float[] in = at;
        if (soft > 0) {
            // half a pixel smaller all round, and a pixel of soft edge about it
            float turn = 0;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                turn += at[2 * i] * at[2 * j + 1] - at[2 * j] * at[2 * i + 1];
            }
            float way = turn > 0 ? 1 : -1;
            float[] out = new float[2 * n];
            in = new float[2 * n];
            for (int i = 0; i < n; i++) {
                int a = (i + n - 1) % n, b = (i + 1) % n;
                float ax = at[2 * i] - at[2 * a], ay = at[2 * i + 1] - at[2 * a + 1], bx = at[2 * b] - at[2 * i], by = at[2 * b + 1] - at[2 * i + 1];
                float al = (float) Math.sqrt(ax * ax + ay * ay), bl = (float) Math.sqrt(bx * bx + by * by);
                // the ways out of the two sides that meet there, and how far out along both together
                float nx = way * (ay / al + by / bl), ny = -way * (ax / al + bx / bl), k = soft * 2 / Math.max(0.2f, nx * nx + ny * ny);
                out[2 * i] = at[2 * i] + nx * k;
                out[2 * i + 1] = at[2 * i + 1] + ny * k;
                in[2 * i] = at[2 * i] - nx * k;
                in[2 * i + 1] = at[2 * i + 1] - ny * k;
            }
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                batch.quad(ramp, out[2 * i], out[2 * i + 1], 0, in[2 * i], in[2 * i + 1], 0, in[2 * j], in[2 * j + 1], 0, out[2 * j], out[2 * j + 1], 0,
                        0.25f, 0.5f, 0.75f, 0.5f, c[0], c[1], c[2], c[3]);
            }
        }
        for (int i = 1; i + 1 < n; i += 2) {
            int j = Math.min(i + 2, n - 1);
            batch.quad(white, in[0], in[1], 0, in[2 * i], in[2 * i + 1], 0, in[2 * i + 2], in[2 * i + 3], 0, in[2 * j], in[2 * j + 1], 0, 0, 0, 1, 1, c[0], c[1], c[2], c[3]);
        }
    }

    /** Where the pixel begins that is nearest to {@code v}. */
    private float whole(float v) {
        return Math.round(v * fine) / fine;
    }

    /**
     * Draw what follows turned {@code angle} radians (clockwise) and {@code
     * scale} times as large about {@code (cx, cy)} - a card fanned in the
     * hand, a card drawn at any size from the one size it is laid out at -
     * until {@link #straight()}. (The pointer is not turned with it: what is
     * drawn so is looked at, not clicked.)
     */
    public void turn(float cx, float cy, double angle, float scale) {
        batch.projection(ortho.mul(Mat4.translation(cx, cy, 0)).mul(Mat4.rotationZ(angle))
                .mul(Mat4.scale(scale, scale, 1)).mul(Mat4.translation(-cx, -cy, 0)));
        turned = true;
    }

    /** Draw straight and at its own size again. */
    public void straight() {
        if (!turned) return;
        batch.projection(ortho);
        turned = false;
    }

    public void end() {
        straight();
        unclip();
        batch.end();
        glDepthMask(true);
        zoom = 1;
        fine = soft = 0;
        glass = false;
    }

    /**
     * Keep what is drawn from now on - and what the pointer can be over or
     * click - within {@code (x, y, w, h)}: a panel that scrolls. Until
     * {@link #unclip()}.
     */
    public void clip(float x, float y, float w, float h) {
        batch.flush();
        clipX = x;
        clipY = y;
        clipW = Math.max(0, w);
        clipH = Math.max(0, h);
        float s = zoom * window.framebufferHeight() / Math.max(1, window.height());
        float sx = zoom * window.framebufferWidth() / Math.max(1, window.width());
        glEnable(GL_SCISSOR_TEST);
        glScissor(Math.round(x * sx), Math.round(window.framebufferHeight() - (y + h) * s), Math.round(clipW * sx),
                Math.round(clipH * s));
    }

    /** Draw anywhere again. */
    public void unclip() {
        if (clipW < 0) return;
        batch.flush();
        glDisable(GL_SCISSOR_TEST);
        clipW = -1;
    }

    /** Start measuring how low what is drawn goes ({@link #lowest()}). */
    public void measure() {
        lowest = Float.NEGATIVE_INFINITY;
    }

    /** The lowest point drawn since {@link #measure()} (a scrolled panel's content's foot). */
    public float lowest() { return lowest; }

    // --- primitives ------------------------------------------------------------------

    public void rect(float x, float y, float w, float h, float[] c) {
        lowest = Math.max(lowest, y + h);
        if (fine != 0 && !turned && w > 0 && h > 0) {
            // (as much of a pixel as it covers would be all of it or nothing: a line would be one pixel thick here and two there)
            float right = Math.max(whole(x + w), whole(x) + 1 / fine), foot = Math.max(whole(y + h), whole(y) + 1 / fine);
            x = whole(x);
            y = whole(y);
            w = right - x;
            h = foot - y;
        }
        batch.rect(white, x, y, w, h, 0, 0, 1, 1, c[0], c[1], c[2], c[3]);
    }

    public void outline(float x, float y, float w, float h, float t, float[] c) {
        if (fine != 0 && !turned) {
            // (all four sides equally thick)
            float right = whole(x + w), foot = whole(y + h);
            x = whole(x);
            y = whole(y);
            w = right - x;
            h = foot - y;
            t = Math.max(1, Math.round(t * fine)) / fine;
        }
        rect(x, y, w, t, c);
        rect(x, y + h - t, w, t, c);
        rect(x, y, t, h, c);
        rect(x + w - t, y, t, h, c);
    }

    /** A texture stretched over a rectangle, tinted {@code c} (white: as it is). */
    public void image(Texture tex, float x, float y, float w, float h, float[] c) {
        batch.rect(tex, x, y, w, h, 0, 0, 1, 1, c[0], c[1], c[2], c[3]);
    }

    /**
     * A filled diamond - a square stood on its corner - centred on {@code
     * (cx, cy)}, {@code r} from the centre to each corner.
     */
    public void diamond(float cx, float cy, float r, float[] c) {
        shape(c, cx, cy - r, cx + r, cy, cx, cy + r, cx - r, cy);
    }

    /** A diamond's border, {@code t} thick, inside its edge. */
    public void diamondOutline(float cx, float cy, float r, float t, float[] c) {
        float in = r - t * 1.41421356f;
        float[][] outer = {{cx, cy - r}, {cx + r, cy}, {cx, cy + r}, {cx - r, cy}};
        float[][] inner = {{cx, cy - in}, {cx + in, cy}, {cx, cy + in}, {cx - in, cy}};
        for (int i = 0; i < 4; i++) {
            float[] a = outer[i], b = outer[(i + 1) % 4], bi = inner[(i + 1) % 4], ai = inner[i];
            batch.quad(white, a[0], a[1], 0, b[0], b[1], 0, bi[0], bi[1], 0, ai[0], ai[1], 0,
                    0, 0, 1, 1, c[0], c[1], c[2], c[3]);
        }
    }

    /** Whether the pointer is inside the diamond at {@code (cx, cy)}. */
    public boolean hoverDiamond(float cx, float cy, float r) {
        return Math.abs(pointerX() - cx) + Math.abs(pointerY() - cy) <= r;
    }

    /**
     * A panel: stained oak in a brass frame, a rivet in each corner of a
     * large one - what every menu stands on.
     */
    public void panel(float x, float y, float w, float h) {
        lowest = Math.max(lowest, y + h);
        if (glass) {
            rounded(x - 1.5f, y - 1.5f, w + 3, h + 3, 13, Theme.withAlpha(PALE, 0.28f));
            rounded(x, y, w, h, 12, PANE);
            return;
        }
        if (neon) {
            // dark glass, lighter toward its top, in a line of neon with its glow round it
            rect(x, y, w, h, Theme.PANEL);
            rect(x + 1, y + 1, w - 2, Math.min(h * 0.35f, 90), Theme.withAlpha(Theme.BRASS_LIGHT, 0.045f));
            glow(x, y, w, h, Theme.PANEL_EDGE, 1);
            corners(x, y, w, h, Theme.ACCENT);
            return;
        }
        // the oak, dark enough to read cream lettering on
        float t = Medieval.TILE * 1.5f;
        batch.rect(wood, x, y, w, h, x / t, y / t, (x + w) / t, (y + h) / t, 0.42f, 0.38f, 0.36f, 0.97f);
        // darker toward its edges, as if set back in its frame
        float in = Math.min(18, Math.min(w, h) / 4);
        rect(x, y, w, in, Theme.withAlpha(Theme.SOOT, 0.16f));
        rect(x, y + h - in, w, in, Theme.withAlpha(Theme.SOOT, 0.22f));
        frame(x, y, w, h, w >= 150 && h >= 90 ? 4 : 3);
        if (w >= 220 && h >= 130) {
            float r = 9, o = 7;
            image(rivet, x + o, y + o, r, r, WHITE);
            image(rivet, x + w - o - r, y + o, r, r, WHITE);
            image(rivet, x + o, y + h - o - r, r, r, WHITE);
            image(rivet, x + w - o - r, y + h - o - r, r, r, WHITE);
        }
    }

    private static final float[] WHITE = {1, 1, 1, 1};

    /**
     * A brass frame {@code t} thick just inside the box: lit along its top
     * and left, in shadow along its bottom and right, a dark line either side.
     */
    public void frame(float x, float y, float w, float h, float t) {
        if (neon) {
            glow(x, y, w, h, Theme.PANEL_EDGE, 1);
            return;
        }
        outline(x, y, w, h, 1, Theme.SOOT);
        outline(x + 1, y + 1, w - 2, h - 2, t, Theme.BRASS);
        rect(x + 1, y + 1, w - 2, 1, Theme.BRASS_LIGHT);
        rect(x + 1, y + 1, 1, h - 2, Theme.BRASS_LIGHT);
        rect(x + 1, y + h - 2, w - 2, 1, Theme.BRASS_DARK);
        rect(x + w - 2, y + 1, 1, h - 2, Theme.BRASS_DARK);
        outline(x + 1 + t, y + 1 + t, w - 2 - 2 * t, h - 2 - 2 * t, 1, Theme.withAlpha(Theme.SOOT, 0.7f));
    }

    /**
     * A small dark plate with a thin edge of {@code edge} (null: brass): a
     * prompt, a tooltip, a toast - what is said over the game.
     */
    public void plate(float x, float y, float w, float h, float[] edge) {
        if (neon) {
            rect(x, y, w, h, Theme.withAlpha(Theme.PANEL, 0.88f));
            glow(x, y, w, h, edge == null ? Theme.PANEL_EDGE : edge, 0.7f);
            return;
        }
        rect(x, y, w, h, Theme.withAlpha(Theme.rgb(26, 19, 14, 1f), 0.9f));
        rect(x + 2, y + 2, w - 4, 1, Theme.withAlpha(Theme.BRASS_LIGHT, 0.10f));
        outline(x, y, w, h, 1, Theme.SOOT);
        outline(x + 1, y + 1, w - 2, h - 2, 1, edge == null ? Theme.BRASS : edge);
    }

    /**
     * A line of neon light round the box, {@code strength} bright (0..1): the
     * tube itself and the glow it throws either side of it.
     */
    public void glow(float x, float y, float w, float h, float[] c, float strength) {
        float a = c[3] * strength;
        outline(x - 3, y - 3, w + 6, h + 6, 1, Theme.withAlpha(c, 0.07f * a));
        outline(x - 2, y - 2, w + 4, h + 4, 1, Theme.withAlpha(c, 0.14f * a));
        outline(x - 1, y - 1, w + 2, h + 2, 1, Theme.withAlpha(c, 0.3f * a));
        outline(x, y, w, h, 1, Theme.withAlpha(c, 0.95f * a));
        outline(x + 1, y + 1, w - 2, h - 2, 1, Theme.withAlpha(c, 0.22f * a));
    }

    /** Short brackets of {@code c} at a box's corners, as on a screen's bezel. */
    private void corners(float x, float y, float w, float h, float[] c) {
        if (w < 120 || h < 80) return;
        float l = 14, t = 2;
        rect(x - 1, y - 1, l, t, c);
        rect(x - 1, y - 1, t, l, c);
        rect(x + w - l + 1, y - 1, l, t, c);
        rect(x + w - t + 1, y - 1, t, l, c);
        rect(x - 1, y + h - t + 1, l, t, c);
        rect(x - 1, y + h - l + 1, t, l, c);
        rect(x + w - l + 1, y + h - t + 1, l, t, c);
        rect(x + w - t + 1, y + h - l + 1, t, l, c);
    }

    /** A sheet of parchment, a little darker at its edges: what is written on - a letter, a quest, a card's words. */
    public void parchment(float x, float y, float w, float h) {
        lowest = Math.max(lowest, y + h);
        float t = Medieval.TILE;
        batch.rect(parchment, x, y, w, h, x / t, y / t, (x + w) / t, (y + h) / t, 1, 1, 1, 1);
        float in = Math.min(10, Math.min(w, h) / 5);
        float[] edge = Theme.rgb(96, 62, 30, 0.22f);
        rect(x, y, w, in, edge);
        rect(x, y + h - in, w, in, edge);
        rect(x, y, in, h, edge);
        rect(x + w - in, y, in, h, edge);
        outline(x, y, w, h, 1, Theme.rgb(70, 46, 24, 0.9f));
    }

    /** Oak stained {@code c} (white: as it is): a card's body, a plank. */
    public void wood(float x, float y, float w, float h, float[] c) {
        lowest = Math.max(lowest, y + h);
        float t = Medieval.TILE * 1.5f;
        batch.rect(wood, x, y, w, h, x / t, y / t, (x + w) / t, (y + h) / t, c[0], c[1], c[2], c[3]);
    }

    /** Part of a texture - {@code (u0, v0)} to {@code (u1, v1)} - over a rectangle, tinted {@code c}. */
    public void image(Texture tex, float x, float y, float w, float h, float u0, float v0, float u1, float v1,
                      float[] c) {
        batch.rect(tex, x, y, w, h, u0, v0, u1, v1, c[0], c[1], c[2], c[3]);
    }

    /** A round disc {@code r} in radius, tinted {@code c}. */
    public void disc(float cx, float cy, float r, float[] c) {
        image(disc, cx - r, cy - r, 2 * r, 2 * r, c);
    }

    /** A rectangle with round corners, {@code r} their radius. */
    public void rounded(float x, float y, float w, float h, float r, float[] c) {
        if (fine != 0 && !turned) {
            // (its corners meet its sides at whole pixels)
            float right = Math.max(whole(x + w), whole(x) + 1 / fine), foot = Math.max(whole(y + h), whole(y) + 1 / fine);
            x = whole(x);
            y = whole(y);
            w = right - x;
            h = foot - y;
            r = whole(r);
        }
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) {
            rect(x, y, w, h, c);
            return;
        }
        rect(x + r, y, w - 2 * r, h, c);
        rect(x, y + r, r, h - 2 * r, c);
        rect(x + w - r, y + r, r, h - 2 * r, c);
        for (int i = 0; i < 4; i++) {
            float u = i % 2 * 0.5f, v = i / 2 * 0.5f;
            batch.rect(disc, x + (i % 2 == 0 ? 0 : w - r), y + (i < 2 ? 0 : h - r), r, r, u, v, u + 0.5f, v + 0.5f, c[0], c[1], c[2], c[3]);
        }
    }

    /** A straight line from one point to another, {@code thick} across. */
    public void line(float x0, float y0, float x1, float y1, float thick, float[] c) {
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < 1e-4f) return;
        float nx = -dy / l * thick / 2, ny = dx / l * thick / 2;
        if (soft > 0) {
            float ex = -dy / l * soft, ey = dx / l * soft, k = Math.max(0, 1 - soft * 2 / thick);
            nx *= k;
            ny *= k;
            feather(x0 + nx, y0 + ny, x1 + nx, y1 + ny, ex * 2, ey * 2, c);
            feather(x0 - nx, y0 - ny, x1 - nx, y1 - ny, -ex * 2, -ey * 2, c);
            if (k == 0) return;
        }
        batch.quad(white, x0 + nx, y0 + ny, 0, x1 + nx, y1 + ny, 0, x1 - nx, y1 - ny, 0, x0 - nx, y0 - ny, 0, 0, 0, 1, 1, c[0], c[1], c[2], c[3]);
    }

    /** A filled triangle. */
    public void triangle(float x0, float y0, float x1, float y1, float x2, float y2, float[] c) {
        shape(c, x0, y0, x1, y1, x2, y2);
    }

    /** The line round a box with round corners, {@code t} thick, just inside its edge. */
    public void roundedOutline(float x, float y, float w, float h, float r, float t, float[] c) {
        if (fine != 0 && !turned) {
            float right = whole(x + w), foot = whole(y + h);
            x = whole(x);
            y = whole(y);
            w = right - x;
            h = foot - y;
            r = whole(r);
            t = Math.max(1, Math.round(t * fine)) / fine;
        }
        r = Math.min(r, Math.min(w, h) / 2);
        rect(x + r, y, w - 2 * r, t, c);
        rect(x + r, y + h - t, w - 2 * r, t, c);
        rect(x, y + r, t, h - 2 * r, c);
        rect(x + w - t, y + r, t, h - 2 * r, c);
        for (int i = 0; i < 4; i++) {
            arc(i == 0 || i == 3 ? x + w - r : x + r, i < 2 ? y + r : y + h - r, r - t / 2, t, i == 0 ? 0 : i == 1 ? -Math.PI / 2 : i == 2 ? Math.PI : Math.PI / 2,
                    i == 0 ? Math.PI / 2 : i == 1 ? 0 : i == 2 ? Math.PI * 1.5 : Math.PI, c);
        }
    }

    /** Part of a ring about {@code (cx, cy)}, {@code r} its middle radius: from one angle to another, radians clockwise from the top. */
    public void arc(float cx, float cy, float r, float thick, double from, double to, float[] c) {
        int n = Math.max(1, (int) Math.ceil(Math.abs(to - from) / 0.10));
        float in = r - thick / 2 + soft, out = Math.max(in, r + thick / 2 - soft);
        for (int i = 0; i < n; i++) {
            double a = from + (to - from) * i / n, b = from + (to - from) * (i + 1) / n;
            float sa = (float) Math.sin(a), ca = (float) -Math.cos(a), sb = (float) Math.sin(b), cb = (float) -Math.cos(b);
            if (soft > 0) {
                float o = out + 2 * soft, j = in - 2 * soft;
                batch.quad(ramp, cx + sa * o, cy + ca * o, 0, cx + sa * out, cy + ca * out, 0, cx + sb * out, cy + cb * out, 0, cx + sb * o, cy + cb * o, 0,
                        0.25f, 0.5f, 0.75f, 0.5f, c[0], c[1], c[2], c[3]);
                batch.quad(ramp, cx + sa * j, cy + ca * j, 0, cx + sa * in, cy + ca * in, 0, cx + sb * in, cy + cb * in, 0, cx + sb * j, cy + cb * j, 0,
                        0.25f, 0.5f, 0.75f, 0.5f, c[0], c[1], c[2], c[3]);
            }
            batch.quad(white, cx + sa * out, cy + ca * out, 0, cx + sb * out, cy + cb * out, 0, cx + sb * in, cy + cb * in, 0, cx + sa * in, cy + ca * in, 0,
                    0, 0, 1, 1, c[0], c[1], c[2], c[3]);
        }
    }

    /** A cog {@code r} in radius turned {@code angle} radians, tinted {@code c} (brass, iron). */
    public void cog(float cx, float cy, float r, double angle, float[] c) {
        float co = (float) Math.cos(angle) * r, si = (float) Math.sin(angle) * r;
        // its four corners, turned about its middle
        batch.quad(cog, cx - co + si, cy - si - co, 0, cx + co + si, cy + si - co, 0,
                cx + co - si, cy + si + co, 0, cx - co - si, cy - si + co, 0, 0, 0, 1, 1, c[0], c[1], c[2], c[3]);
    }

    /** A rivet {@code size} across with its top-left corner at {@code (x, y)}. */
    public void rivet(float x, float y, float size) {
        image(rivet, x, y, size, size, WHITE);
    }

    /**
     * A bar - health, stamina, mana, a round's progress - {@code filled} of
     * the way along in {@code colour}: a dark channel in a brass rim, the
     * fill lit along its top.
     */
    public void bar(float x, float y, float w, float h, double filled, float[] colour) {
        float f = (float) Math.max(0, Math.min(1, filled));
        if (neon) {
            rect(x, y, w, h, Theme.withAlpha(Theme.SOOT, 0.85f * colour[3]));
            if (f > 0) {
                rect(x + 2, y + 2, (w - 4) * f, h - 4, colour);
                rect(x + 2, y + 2, (w - 4) * f, Math.max(1, (h - 4) * 0.35f), new float[]{1, 1, 1, 0.25f * colour[3]});
            }
            outline(x, y, w, h, 1, Theme.withAlpha(colour, 0.7f * colour[3]));
            return;
        }
        rect(x, y, w, h, Theme.rgb(18, 13, 10, 0.92f));
        if (f > 0) {
            float fw = (w - 4) * f;
            rect(x + 2, y + 2, fw, h - 4, colour);
            rect(x + 2, y + 2, fw, Math.max(1, (h - 4) * 0.3f), new float[]{1, 1, 1, 0.22f * colour[3]});
            rect(x + 2, y + h - 2 - Math.max(1, (h - 4) * 0.25f), fw, Math.max(1, (h - 4) * 0.25f),
                    new float[]{0, 0, 0, 0.25f * colour[3]});
        }
        outline(x, y, w, h, 1, Theme.SOOT);
        outline(x + 1, y + 1, w - 2, h - 2, 1, Theme.withAlpha(Theme.BRASS, colour[3]));
    }

    /**
     * A gauge of her own - health, mana, stamina: a glass tube between two
     * brass rails, ruled in quarters and capped at its far end, with a round
     * boss at its head showing what it measures ({@code icon}, one of {@link
     * CardArt}'s; none: a cap there too). {@code (x, y)} is the tube's
     * top-left corner; {@code mirrored} puts the boss at its right end and
     * fills the tube from there.
     */
    public void gauge(float x, float y, float w, float h, double filled, float[] colour, String icon,
                      boolean mirrored) {
        float f = (float) Math.max(0, Math.min(1, filled)), a = colour[3];
        float[] soot = Theme.withAlpha(Theme.SOOT, 0.95f * a);
        // the rails over and under the glass
        rect(x - 2, y - 4, w + 4, h + 8, soot);
        rect(x - 1, y - 3, w + 2, 1, Theme.withAlpha(Theme.BRASS_LIGHT, a));
        rect(x - 1, y - 2, w + 2, 1, Theme.withAlpha(Theme.BRASS, a));
        rect(x - 1, y + h + 1, w + 2, 1, Theme.withAlpha(Theme.BRASS, a));
        rect(x - 1, y + h + 2, w + 2, 1, Theme.withAlpha(Theme.BRASS_DARK, a));
        // the glass, and what is in it: lit along its top, bright where it ends
        rect(x, y, w, h, Theme.rgb(24, 17, 13, 0.96f * a));
        if (f > 0) {
            float fw = w * f, fx = mirrored ? x + w - fw : x;
            rect(fx, y, fw, h, colour);
            rect(fx, y, fw, Math.max(1, h * 0.3f), new float[]{1, 1, 1, 0.26f * a});
            float low = Math.max(1, h * 0.25f);
            rect(fx, y + h - low, fw, low, new float[]{0, 0, 0, 0.28f * a});
            if (f < 1) rect(mirrored ? fx : fx + fw - 1, y, 1, h, new float[]{1, 1, 1, 0.4f * a});
        }
        for (int i = 1; i < 4; i++) {
            rect(x + Math.round(w * i / 4f), y, 1, Math.max(2, h * 0.4f), Theme.withAlpha(Theme.BRASS_LIGHT, 0.6f * a));
        }
        float cy = y + h / 2;
        for (int end = 0; end < 2; end++) {
            boolean head = (end == 0) != mirrored;                 // the boss's end
            float ex = end == 0 ? x - 6 : x + w;
            if (head && icon != null) continue;
            rect(ex - 1, y - 6, 8, h + 12, soot);
            rect(ex, y - 5, 6, h + 10, Theme.withAlpha(Theme.BRASS, a));
            rect(ex, y - 5, 6, 1, Theme.withAlpha(Theme.BRASS_LIGHT, a));
            rect(ex, y - 5, 1, h + 10, Theme.withAlpha(Theme.BRASS_LIGHT, 0.8f * a));
            rect(ex + 5, y - 4, 1, h + 9, Theme.withAlpha(Theme.BRASS_DARK, a));
            rect(ex, y + h + 4, 6, 1, Theme.withAlpha(Theme.BRASS_DARK, a));
            image(rivet, ex + 0.5f, cy - 2.5f, 5, 5, new float[]{1, 1, 1, a});
        }
        if (icon != null) {
            float r = 16, cx = mirrored ? x + w + r - 5 : x - r + 5;
            disc(cx, cy, r + 1.5f, soot);
            disc(cx, cy, r, Theme.withAlpha(Theme.BRASS_DARK, a));
            disc(cx - 0.7f, cy - 0.7f, r - 0.8f, Theme.withAlpha(Theme.BRASS_LIGHT, a));
            disc(cx, cy, r - 1.6f, Theme.withAlpha(Theme.BRASS, a));
            disc(cx, cy, r - 3.4f, soot);
            disc(cx, cy, r - 4.2f, Theme.rgb(34, 25, 19, a));
            CardArt.icon(this, icon, Math.round(cx - 12), Math.round(cy - 12), 24, a);
        }
    }

    /** Dim everything behind a modal. */
    public void scrim() {
        rect(0, 0, width(), height(), Theme.SCRIM);
    }

    public float text(Font font, String s, float x, float y, float[] c) {
        lowest = Math.max(lowest, y + font.lineHeight());
        return font.draw(batch, s, x, y, c[0], c[1], c[2], c[3]);
    }

    /** {@code s} cut short with "…" to fit {@code width} in {@code font} (as it is, if it fits). */
    public static String fit(Font font, String s, float width) {
        if (s == null || font.width(s) <= width) return s;
        String t = s;
        while (t.length() > 1 && font.width(t + "…") > width) t = t.substring(0, t.length() - 1);
        return t.stripTrailing() + "…";
    }

    public float textShadowed(Font font, String s, float x, float y, float[] c) {
        return font.drawShadowed(batch, s, x, y, c[0], c[1], c[2], c[3]);
    }

    public void textCentered(Font font, String s, float cx, float y, float[] c) {
        text(font, s, cx - font.width(s) / 2, y, c);
    }

    /**
     * Word-wrapped text within {@code width}; returns the height used.
     * Explicit newlines start new paragraphs.
     */
    public float paragraph(Font font, String s, float x, float y, float width, float[] c) {
        return paragraph(font, s, x, y, width, c, true);
    }

    /** {@link #paragraph}, each line centred within {@code width}. */
    public float paragraphCentered(Font font, String s, float x, float y, float width, float[] c) {
        centred = true;
        try {
            return paragraph(font, s, x, y, width, c, true);
        } finally {
            centred = false;
        }
    }

    private boolean centred;

    /** The height {@link #paragraph} would take, drawing nothing. */
    public float paragraphHeight(Font font, String s, float width) {
        return paragraph(font, s, 0, 0, width, null, false);
    }

    private float paragraph(Font font, String s, float x, float y, float width, float[] c, boolean draw) {
        float line = font.lineHeight() + 3;
        float space = font.width(" ");
        float cy = y;
        for (String para : s.split("\n", -1)) {
            // the line so far is para[start, end), lineWidth wide; words are split at single spaces
            int start = 0, end = 0;
            float lineWidth = 0;
            for (int i = 0; ; ) {
                int sp = para.indexOf(' ', i);
                int wordEnd = sp < 0 ? para.length() : sp;
                float wordWidth = font.width(para, i, wordEnd);
                if (end == start) {
                    start = i;
                    end = wordEnd;
                    lineWidth = wordWidth;
                } else if (lineWidth + space + wordWidth > width) {
                    if (draw) text(font, para.substring(start, end), centred ? x + (width - lineWidth) / 2 : x, cy, c);
                    cy += line;
                    start = i;
                    end = wordEnd;
                    lineWidth = wordWidth;
                } else {
                    end = wordEnd;
                    lineWidth += space + wordWidth;
                }
                if (sp < 0) break;
                i = sp + 1;
            }
            if (draw) text(font, para.substring(start, end), centred ? x + (width - lineWidth) / 2 : x, cy, c);
            cy += line;
        }
        return cy - y;
    }

    // --- interaction -----------------------------------------------------------------

    public boolean hover(float x, float y, float w, float h) {
        double mx = pointerX(), my = pointerY();
        if (clipW >= 0 && (mx < clipX || mx >= clipX + clipW || my < clipY || my >= clipY + clipH)) return false;
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /**
     * Whether the left button was clicked inside the box this frame (and
     * takes the click). Every click anything in the interface takes sounds
     * here ({@code ui/click}) - a button, a knob, a wardrobe gem.
     */
    public boolean clicked(float x, float y, float w, float h) {
        target(x, y, w, h, Kind.BUTTON);
        if (clickTaken || !input().mousePressed(GLFW_MOUSE_BUTTON_LEFT) || !hover(x, y, w, h)) {
            return false;
        }
        clickTaken = true;
        input().consumeMouse(GLFW_MOUSE_BUTTON_LEFT);
        Sounds.play(SoundKeys.ui("click"));
        return true;
    }

    /**
     * A horizontal slider showing {@code value} (0..1): press on it and drag
     * to change it. Returns the value now - {@code value} unless it is being
     * dragged.
     */
    public double slider(float x, float y, float w, float h, double value) {
        long id = ((long) Float.floatToIntBits(x) << 32) ^ Float.floatToIntBits(y);
        Input in = input();
        target(x - 6, y - 4, w + 12, h + 8, Kind.SLIDER);
        if (in.padFocusing() && in.navAdjust() != 0 && hover(x - 6, y - 4, w + 12, h + 8)) {
            // the gamepad's left and right turn a slider it has the focus on, a twentieth a step
            value = Math.max(0, Math.min(1, Math.round(value * 20 + in.navAdjust()) / 20.0));
            in.adjust(0);
            in.warp((x + w * value) * zoom, (y + h / 2) * zoom);
            Sounds.play(SoundKeys.ui("hover"));
        }
        if (in.padFocusing() && in.mousePressed(GLFW_MOUSE_BUTTON_LEFT) && hover(x - 6, y - 4, w + 12, h + 8)) {
            // (A on a slider does not jump it to where the focus sits)
            in.consumeMouse(GLFW_MOUSE_BUTTON_LEFT);
            clickTaken = true;
        }
        if (!clickTaken && in.mousePressed(GLFW_MOUSE_BUTTON_LEFT) && hover(x - 6, y - 4, w + 12, h + 8)) {
            clickTaken = true;
            in.consumeMouse(GLFW_MOUSE_BUTTON_LEFT);
            dragging = id;
        }
        if (dragging == id) {
            if (in.mouseDown(GLFW_MOUSE_BUTTON_LEFT)) {
                value = Math.max(0, Math.min(1, (pointerX() - x) / w));
            } else {
                dragging = Long.MIN_VALUE;
            }
        }
        float v = (float) Math.max(0, Math.min(1, value));
        if (glass) {
            float track = Math.max(4, h * 0.22f), ty = y + (h - track) / 2, r = Math.max(6, h * 0.36f);
            boolean hot = dragging == id || hover(x - 6, y - 4, w + 12, h + 8);
            rounded(x, ty, w, track, track / 2, Theme.withAlpha(PALE, 0.2f));
            if (w * v > track) rounded(x, ty, w * v, track, track / 2, Theme.withAlpha(PALE, 0.75f));
            disc(x + w * v, y + h / 2, r, hot ? GILT : PALE);
            return value;
        }
        if (neon) {
            // a lit rail and a round knob riding on it
            float track = Math.max(4, h * 0.26f), ty = y + (h - track) / 2;
            rect(x, ty, w, track, Theme.withAlpha(Theme.SOOT, 0.9f));
            rect(x, ty, w * v, track, Theme.BRASS);
            rect(x, ty, w * v, 1, Theme.BRASS_LIGHT);
            outline(x, ty, w, track, 1, Theme.withAlpha(Theme.BRASS_DARK, 0.9f));
            boolean hot = dragging == id || hover(x - 6, y - 4, w + 12, h + 8);
            float r = Math.max(6, h * 0.42f);
            disc(x + w * v, y + h / 2, r + 4, Theme.withAlpha(hot ? Theme.ACCENT : Theme.BRASS, 0.25f));
            disc(x + w * v, y + h / 2, r, hot ? Theme.ACCENT : Theme.BRASS_LIGHT);
            disc(x + w * v, y + h / 2, r * 0.45f, Theme.withAlpha(Theme.SOOT, 0.55f));
            return value;
        }
        // a brass rail with a cog riding on it, turning as it goes
        float track = Math.max(4, h * 0.3f), ty = y + (h - track) / 2;
        rect(x, ty, w, track, Theme.rgb(18, 13, 10, 0.95f));
        rect(x, ty, w * v, track, Theme.BRASS);
        rect(x, ty, w * v, 1, Theme.BRASS_LIGHT);
        outline(x, ty, w, track, 1, Theme.SOOT);
        boolean hot = dragging == id || hover(x - 6, y - 4, w + 12, h + 8);
        float r = Math.max(7, h * 0.52f);
        cog(x + w * v, y + h / 2, r + 1, v * w / r, Theme.SOOT);
        cog(x + w * v, y + h / 2, r, v * w / r, hot ? Theme.BRASS_LIGHT : Theme.BRASS);
        return value;
    }

    /**
     * A button. {@code focused} draws the keyboard-focus highlight; returns
     * whether it was clicked this frame.
     */
    public boolean button(String label, float x, float y, float w, float h, boolean focused,
                          boolean enabled) {
        boolean hot = enabled && hover(x, y, w, h);
        if (glass) {
            // (the one that is meant to be pressed is gilt)
            float[] edge = focused ? GILT : PALE;
            rounded(x, y, w, h, 7, Theme.withAlpha(edge, !enabled ? 0.04f : hot ? 0.24f : focused ? 0.13f : 0.09f));
            if (enabled) roundedOutline(x, y, w, h, 7, 1.4f, Theme.withAlpha(edge, hot ? 0.95f : focused ? 0.7f : 0.3f));
        } else if (neon) {
            // dark glass edged in neon: lit up, and glowing, under the pointer or the focus
            rect(x, y, w, h, hot || focused ? Theme.BUTTON_HOVER : Theme.BUTTON);
            rect(x + 1, y + 1, w - 2, Math.max(1, h * 0.45f), Theme.withAlpha(Theme.BRASS_LIGHT,
                    hot || focused ? 0.08f : 0.035f));
            float[] edge = focused ? Theme.ACCENT : !enabled ? Theme.BRASS_DARK : hot ? Theme.BRASS_LIGHT : Theme.BRASS;
            if (hot || focused) glow(x, y, w, h, edge, 1);
            else outline(x, y, w, h, 1, Theme.withAlpha(edge, 0.8f));
        } else {
        // a plate of dark leather in a brass rim, lit along its top; gold when it is chosen
        rect(x, y, w, h, hot || focused ? Theme.BUTTON_HOVER : Theme.BUTTON);
        rect(x + 2, y + 2, w - 4, Math.max(1, h * 0.42f), new float[]{1, 0.9f, 0.7f, hot || focused ? 0.07f : 0.04f});
        rect(x + 2, y + h - 3, w - 4, 1, Theme.withAlpha(Theme.SOOT, 0.35f));
        outline(x, y, w, h, 1, Theme.SOOT);
        outline(x + 1, y + 1, w - 2, h - 2, focused ? 2 : 1, focused ? Theme.ACCENT
                : !enabled ? Theme.BRASS_DARK : hot ? Theme.BRASS_LIGHT : Theme.BRASS);
        }
        float[] c = glass ? !enabled ? Theme.withAlpha(PALE, 0.32f) : focused ? hot ? WHITE : GILT : hot ? WHITE : PALE
                : !enabled ? Theme.ITEM_DISABLED : (hot || focused) ? Theme.ITEM_SELECTED : Theme.ITEM;
        // the largest font the label fits in
        Font f = h >= 44 && !glass ? large : body;
        if (f == large && f.width(label) > w - 12) f = body;
        if (f.width(label) > w - 8) f = small;
        if (f.width(label) > w - 6) f = tiny;
        String shown = fit(f, label, w - 6);
        text(f, shown, x + (w - f.width(shown)) / 2, y + (h - f.lineHeight()) / 2, c);
        return enabled && clicked(x, y, w, h);
    }

    public boolean button(String label, float x, float y, float w, float h) {
        return button(label, x, y, w, h, false, true);
    }

    // --- the gamepad's focus ------------------------------------------------------------

    /** What a thing the focus can rest on is: pressed, turned left and right, or typed in. */
    public enum Kind { BUTTON, SLIDER, CHOICE, TEXT }

    /** This frame's things the focus can move between, and the last frame's: {x, y, w, h, clip x, y, w, h, kind, whether it is plain glass}. */
    private java.util.List<float[]> targets = new java.util.ArrayList<>(), last = new java.util.ArrayList<>();
    /** A step the focus could not take yet: it scrolls toward what is out of sight, for a few frames. */
    private int pendingNav, pendingFrames;
    /** When the focus last moved, for its ring's flash. */
    private long movedAt;
    private final Keyboard keyboard = new Keyboard();

    /**
     * Something the gamepad's focus can rest on, drawn at {@code (x, y, w,
     * h)} this frame: a button ({@link #clicked} says so itself), a slider, a
     * choice, a text field. Things drawn turned, and a click-anywhere catch
     * as big as the screen, are not.
     */
    public void target(float x, float y, float w, float h, Kind kind) {
        if (turned || targetsOff || w <= 2 || h <= 2 || input().muted()) return;
        // (they are kept by the window's own measure: that is where the focus moves about)
        x *= zoom;
        y *= zoom;
        w *= zoom;
        h *= zoom;
        if (w > window.width() * 0.6f && h > window.height() * 0.6f) return;
        float[] t = targets.isEmpty() ? null : targets.get(targets.size() - 1);
        if (t != null && t[0] == x && t[1] == y && t[2] == w && t[3] == h) {
            if (kind != Kind.BUTTON) t[8] = kind.ordinal();
            return;
        }
        targets.add(new float[]{x, y, w, h, clipW < 0 ? 0 : clipX * zoom, clipW < 0 ? 0 : clipY * zoom,
                clipW < 0 ? window.width() : clipW * zoom, clipW < 0 ? window.height() : clipH * zoom, kind.ordinal(), glass ? 1 : 0});
    }

    /** Whether what is drawn now can take the gamepad's focus ({@link #targetsOff}). */
    private boolean targetsOff;

    /**
     * Off: what is drawn from now on cannot take the gamepad's focus - all
     * but a list dropped down over it, say, so the focus stays in the list.
     * On again before the frame ends.
     */
    public void targetsOff(boolean off) {
        targetsOff = off;
    }

    /** The screen wants a free pointer for the gamepad's stick this frame (the editor's view, a map). */
    public void wantPointer() {
        input().setWantsPointer(true);
    }

    /**
     * Once a frame, before the scene: the last frame's things to focus on
     * become what the gamepad moves between - its step taken to the nearest
     * thing that way (scrolling a panel to bring one into sight), its left and
     * right turning a focused slider, the pointer put on what has the focus.
     */
    public void newFrame() {
        java.util.List<float[]> t = last;
        last = targets;
        targets = t;
        targets.clear();
        Input in = input();
        boolean pointer = in.padPointer();
        in.setWantsPointer(false);
        in.setPadView(false);
        in.setNavigable(!last.isEmpty());
        if (keyboard.open()) {
            keyboard.update(this, in);
            return;
        }
        int nav = in.takeNav();
        if (!in.padFocusing()) {
            pendingNav = 0;
            return;
        }
        float[] cur = under(last, in.mouseX(), in.mouseY());
        if (cur != null && (nav == Input.NAV_LEFT || nav == Input.NAV_RIGHT)
                && (cur[8] == Kind.SLIDER.ordinal() || cur[8] == Kind.CHOICE.ordinal())) {
            in.adjust(nav == Input.NAV_LEFT ? -1 : 1);
            return;
        }
        if (nav == 0 && pendingNav != 0 && --pendingFrames > 0) nav = pendingNav;
        else if (nav != 0) pendingFrames = 40;
        if (nav == 0) {
            pendingNav = 0;
            if (cur == null && !pointer) {
                // nothing has the focus (a page changed under it): the nearest thing takes it
                float[] near = nearest(in.mouseX(), in.mouseY());
                if (near != null) focus(in, near);
            }
            return;
        }
        float px = cur == null ? (float) in.mouseX() : cur[0] + cur[2] / 2;
        float py = cur == null ? (float) in.mouseY() : cur[1] + cur[3] / 2;
        float[] from = cur != null ? cur : new float[]{px, py, 0, 0};
        float[] best = pick(from, nav, true);
        if (best != null) {
            pendingNav = 0;
            focus(in, best);
            Sounds.play(SoundKeys.ui("hover"));
            return;
        }
        // what lies that way is scrolled out of sight in this panel: scroll toward it
        float[] hidden = pick(from, nav, false);
        if (hidden != null && cur != null && sameClip(hidden, cur)) {
            in.addScroll(nav == Input.NAV_DOWN || nav == Input.NAV_RIGHT ? -1 : 1);
            pendingNav = nav;
        } else {
            pendingNav = 0;
        }
    }

    private void focus(Input in, float[] t) {
        // the focus's point: the middle of what it rests on, kept inside the panel it is seen through
        float cx = Math.max(t[4] + 1, Math.min(t[4] + t[6] - 2, t[0] + t[2] / 2));
        float cy = Math.max(t[5] + 1, Math.min(t[5] + t[7] - 2, t[1] + t[3] / 2));
        in.warp(cx, cy);
        movedAt = System.nanoTime();
    }

    private static boolean sameClip(float[] a, float[] b) {
        return a[4] == b[4] && a[5] == b[5] && a[6] == b[6] && a[7] == b[7];
    }

    /** Whether most of {@code t} can be seen (inside its panel and the window). */
    private boolean visible(float[] t) {
        float x0 = Math.max(t[0], Math.max(t[4], 0)), y0 = Math.max(t[1], Math.max(t[5], 0));
        float x1 = Math.min(t[0] + t[2], Math.min(t[4] + t[6], window.width()));
        float y1 = Math.min(t[1] + t[3], Math.min(t[5] + t[7], window.height()));
        return x1 - x0 >= Math.min(t[2], 12) * 0.6f && y1 - y0 >= Math.min(t[3], 12) * 0.6f
                && (x1 - x0) * (y1 - y0) >= t[2] * t[3] * 0.4f;
    }

    /** The topmost (last drawn) thing under the point, seen. */
    private float[] under(java.util.List<float[]> list, double x, double y) {
        for (int i = list.size() - 1; i >= 0; i--) {
            float[] t = list.get(i);
            if (x >= t[0] && x < t[0] + t[2] && y >= t[1] && y < t[1] + t[3]
                    && x >= t[4] && x < t[4] + t[6] && y >= t[5] && y < t[5] + t[7]) return t;
        }
        return null;
    }

    private float[] nearest(double x, double y) {
        float[] best = null;
        double bd = Double.MAX_VALUE;
        for (float[] t : last) {
            if (!visible(t)) continue;
            double dx = Math.max(0, Math.max(t[0] - x, x - (t[0] + t[2])));
            double dy = Math.max(0, Math.max(t[1] - y, y - (t[1] + t[3])));
            double d = dx * dx + dy * dy;
            if (d < bd) {
                bd = d;
                best = t;
            }
        }
        return best;
    }

    /**
     * The thing to go to from {@code from} the way {@code nav} points: the
     * nearest that lies that way, those across from it counting double - as
     * a console's menus move. Seen ones, or (for scrolling) unseen ones.
     */
    private float[] pick(float[] from, int nav, boolean seen) {
        float fx0 = from[0], fy0 = from[1], fx1 = from[0] + from[2], fy1 = from[1] + from[3];
        float fcx = (fx0 + fx1) / 2, fcy = (fy0 + fy1) / 2;
        float[] best = null;
        double bs = Double.MAX_VALUE;
        for (float[] t : last) {
            if (t == from || visible(t) != seen) continue;
            float tx0 = t[0], ty0 = t[1], tx1 = t[0] + t[2], ty1 = t[1] + t[3];
            float tcx = (tx0 + tx1) / 2, tcy = (ty0 + ty1) / 2;
            double along, across;
            switch (nav) {
                case Input.NAV_UP -> {
                    if (tcy >= fcy - 1 || ty0 >= fy0 && ty1 >= fy1 && tcy > fy0) continue;
                    along = Math.max(0, fy0 - ty1);
                    across = Math.max(0, Math.max(tx0 - fx1, fx0 - tx1)) + Math.abs(tcx - fcx) * 0.15;
                }
                case Input.NAV_DOWN -> {
                    if (tcy <= fcy + 1 || ty1 <= fy1 && ty0 <= fy0 && tcy < fy1) continue;
                    along = Math.max(0, ty0 - fy1);
                    across = Math.max(0, Math.max(tx0 - fx1, fx0 - tx1)) + Math.abs(tcx - fcx) * 0.15;
                }
                case Input.NAV_LEFT -> {
                    if (tcx >= fcx - 1 || tx0 >= fx0 && tcx > fx0) continue;
                    along = Math.max(0, fx0 - tx1);
                    across = Math.max(0, Math.max(ty0 - fy1, fy0 - ty1)) + Math.abs(tcy - fcy) * 0.15;
                }
                default -> {
                    if (tcx <= fcx + 1 || tx1 <= fx1 && tcx < fx1) continue;
                    along = Math.max(0, tx0 - fx1);
                    across = Math.max(0, Math.max(ty0 - fy1, fy0 - ty1)) + Math.abs(tcy - fcy) * 0.15;
                }
            }
            double score = along + across * 2.5;
            if (score < bs) {
                bs = score;
                best = t;
            }
        }
        return best;
    }

    /** What the interface says the pointer is over this frame, beyond what it can tell itself ({@link #hint}). */
    private String hint = "";

    /**
     * Say what the pointer is over in the interface this frame, for the
     * pointer to show it: "take" (an item in a slot), "buy", "build",
     * "locked", "no", "talk" ...
     */
    public void hint(String h) {
        hint = h == null ? "" : h;
    }

    /**
     * What the pointer is over this frame, for {@link Pointers}: what a
     * screen said ({@link #hint}), else what is under it - a button or a
     * choice ("click"), a slider ("slide"), a text field ("text") - or ""
     * (nothing of the interface's: the scene's own hint stands).
     */
    public String pointerHint() {
        String h = hint;
        hint = "";
        if (!h.isEmpty()) return h;
        Input in = input();
        float[] t = under(targets, in.mouseX(), in.mouseY());
        if (t == null) return "";
        return switch (Kind.values()[(int) t[8]]) {
            case SLIDER -> "slide";
            case TEXT -> "text";
            default -> "click";
        };
    }

    /** A text field was pressed with the gamepad: the on-screen keyboard comes up to type in it. */
    public void textPressed() {
        if (input().padFocusing()) keyboard.show();
    }

    /** Whether the on-screen keyboard is up (it takes the gamepad). */
    public boolean keyboardOpen() { return keyboard.open(); }

    /**
     * Last, over everything: the ring round what the gamepad's focus is on,
     * and the on-screen keyboard while it is up.
     */
    public void drawFocus() {
        Input in = input();
        begin();
        if (keyboard.open()) {
            keyboard.draw(this);
        } else if (in.padFocusing()) {
            float[] t = under(targets, in.mouseX(), in.mouseY());
            if (t != null) {
                double since = (System.nanoTime() - movedAt) / 1e9;
                float grow = (float) Math.max(0, 4 * (1 - since / 0.15));
                float pulse = (float) (0.75 + 0.25 * Math.sin(System.nanoTime() / 1e9 * 5));
                float x = t[0] - 3 - grow, y = t[1] - 3 - grow, w = t[2] + 6 + grow * 2, h = t[3] + 6 + grow * 2;
                if (t[9] > 0) {
                    smooth();
                    roundedOutline(x, y, w, h, 10, 2.5f, Theme.withAlpha(GILT, pulse));
                    if (t[8] == Kind.SLIDER.ordinal() || t[8] == Kind.CHOICE.ordinal()) {
                        float my = t[1] + t[3] / 2;
                        triangle(x - 5, my - 5, x - 5, my + 5, x - 11, my, GILT);
                        triangle(x + w + 5, my - 5, x + w + 5, my + 5, x + w + 11, my, GILT);
                    }
                    end();
                    return;
                }
                outline(x - 1, y - 1, w + 2, h + 2, 1, Theme.withAlpha(Theme.SOOT, 0.8f));
                outline(x, y, w, h, 2, Theme.withAlpha(Theme.ACCENT, pulse));
                float c = Math.min(10, Math.min(w, h) / 3);
                rect(x - 1, y - 1, c, 4, Theme.BRASS_LIGHT);
                rect(x - 1, y - 1, 4, c, Theme.BRASS_LIGHT);
                rect(x + w - c + 1, y + h - 3, c, 4, Theme.BRASS_LIGHT);
                rect(x + w - 3, y + h - c + 1, 4, c, Theme.BRASS_LIGHT);
                if (t[8] == Kind.SLIDER.ordinal() || t[8] == Kind.CHOICE.ordinal()) {
                    text(small, "◀", x - 16, t[1] + (t[3] - small.lineHeight()) / 2, Theme.ACCENT);
                    text(small, "▶", x + w + 4, t[1] + (t[3] - small.lineHeight()) / 2, Theme.ACCENT);
                }
            }
        }
        end();
    }

    /**
     * The on-screen keyboard for the gamepad: the letters, numbers and a few
     * marks on brass keys - the d-pad or stick moves along them, A types the
     * one lit, X rubs out, Y is Shift, B or Start is done.
     */
    private final class Keyboard {
        private static final String[] ROWS = {"1234567890", "qwertyuiop", "asdfghjkl'", "zxcvbnm,.-"};
        private static final String[] LAST = {"Shift", "Space", "Delete", "Done"};
        private boolean open, shift;
        private int row, col;
        private int releaseKey = -1;

        boolean open() { return open; }

        void show() {
            open = true;
            row = 1;
            col = 0;
            input().setKeyboard(true);
        }

        private void close(Input in) {
            open = false;
            in.setKeyboard(false);
            press(in, GLFW_KEY_ENTER);
        }

        private void press(Input in, int key) {
            in.keyEvent(key, true);
            releaseKey = key;
        }

        void update(Ui ui, Input in) {
            if (releaseKey >= 0) {
                in.keyEvent(releaseKey, false);
                releaseKey = -1;
            }
            int nav = in.takeNav();
            int cols = row < ROWS.length ? ROWS[row].length() : LAST.length;
            switch (nav) {
                case Input.NAV_UP -> row = (row + ROWS.length) % (ROWS.length + 1);
                case Input.NAV_DOWN -> row = (row + 1) % (ROWS.length + 1);
                case Input.NAV_LEFT -> col = (col + cols - 1) % cols;
                case Input.NAV_RIGHT -> col = (col + 1) % cols;
                default -> { }
            }
            if (nav == Input.NAV_UP || nav == Input.NAV_DOWN) {
                int was = cols;
                cols = row < ROWS.length ? ROWS[row].length() : LAST.length;
                col = Math.min(cols - 1, Math.round(col * (cols - 1f) / Math.max(1, was - 1)));
            }
            if (nav != 0) Sounds.play(SoundKeys.ui("hover"));
            if (in.padPressed(com.larsons.game.input.Pad.A)) {
                Sounds.play(SoundKeys.ui("click"));
                if (row < ROWS.length) {
                    char c = ROWS[row].charAt(col);
                    in.typed(shift ? Character.toUpperCase(c) : c);
                    shift = false;
                } else {
                    switch (col) {
                        case 0 -> shift = !shift;
                        case 1 -> in.typed(' ');
                        case 2 -> press(in, GLFW_KEY_BACKSPACE);
                        default -> close(in);
                    }
                }
            }
            if (in.padPressed(com.larsons.game.input.Pad.X)) press(in, GLFW_KEY_BACKSPACE);
            if (in.padPressed(com.larsons.game.input.Pad.Y)) shift = !shift;
            if (in.padPressed(com.larsons.game.input.Pad.B) || in.padPressed(com.larsons.game.input.Pad.MENU)) close(in);
            // a key typed on the keyboard itself puts this one away
            if (!in.usingPad()) {
                open = false;
                in.setKeyboard(false);
            }
        }

        void draw(Ui ui) {
            float key = 46, gap = 6, w = 10 * (key + gap) + gap + 24, h = 5 * (key + gap) + gap + 60;
            float x = (ui.width() - w) / 2, y = ui.height() - h - 30;
            ui.panel(x, y, w, h);
            ui.text(ui.small, "A type  ·  X delete  ·  Y shift  ·  B done", x + 14, y + 10, Theme.ITEM_DISABLED);
            float ky = y + 36;
            for (int r = 0; r <= ROWS.length; r++) {
                if (r < ROWS.length) {
                    String keys = ROWS[r];
                    for (int c = 0; c < keys.length(); c++) {
                        String k = String.valueOf(shift ? Character.toUpperCase(keys.charAt(c)) : keys.charAt(c));
                        ui.button(k, x + 12 + gap + c * (key + gap), ky, key, key, r == row && c == col, true);
                    }
                } else {
                    float bw = (10 * (key + gap) - gap - 3 * gap) / 4;
                    for (int c = 0; c < LAST.length; c++) {
                        String label = c == 0 && shift ? "SHIFT" : LAST[c];
                        ui.button(label, x + 12 + gap + c * (bw + gap), ky, bw, key, r == row && c == col, true);
                    }
                }
                ky += key + gap;
            }
        }
    }

    @Override
    public void close() {
        own.close();
        wood.close();
        parchment.close();
        rivet.close();
        disc.close();
        cog.close();
        ramp.close();
        white.close();
    }
}
