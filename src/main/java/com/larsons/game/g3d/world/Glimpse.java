package com.larsons.game.g3d.world;

import static org.lwjgl.opengl.GL33C.*;

/**
 * What one sees of another room through a door: a wide picture of that room as somebody sees it who stands in the door there, its light and how far
 * off everything in it is. {@link WorldRenderer#glimpse} makes it. A {@link Thing} that is {@link Surface#veil a veil} and has one ({@link
 * Thing#through}) shows it as if the room were there: whoever walks past the door sees round its columns.
 */
public final class Glimpse implements AutoCloseable {

    /** How high the eye was over the door's foot, metres; half of the picture across and up, as the tangent of the angle. */
    public static final double EYE = 1.70, ACROSS = Math.tan(Math.toRadians(56)), UP = Math.tan(Math.toRadians(52));

    final int width, height;
    /** The light in it (with smaller copies), and metres ahead for each point. */
    final int light, far;
    private final int fbo;
    /** The exposure of the room that is seen. */
    float exposure = 1;
    /** How bright the picture is as a whole. */
    private final float[] whole = new float[4];
    private boolean ready;

    /** One {@code width} pixels wide. */
    public Glimpse(int width) {
        this.width = width;
        height = (int) Math.round(width * UP / ACROSS);
        light = Targets.texture(GL_R11F_G11F_B10F, width, height, GL_LINEAR);
        glGenerateMipmap(GL_TEXTURE_2D);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        far = Targets.texture(GL_R16F, width, height, GL_NEAREST);
        fbo = Targets.fbo(light, "what is behind a door");
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_2D, far, 0);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
        Targets.check("what is behind a door");
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    /** Whether there is anything in it yet. */
    public boolean ready() {
        return ready;
    }

    /** To draw into; {@link #done} afterwards. */
    void begin() {
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glViewport(0, 0, width, height);
    }

    void done() {
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, light);
        glGenerateMipmap(GL_TEXTURE_2D);
        // (the smallest copy of it is a single point)
        if (!ready) glGetTexImage(GL_TEXTURE_2D, (int) (Math.log(Math.max(width, height)) / Math.log(2) + 1e-6), GL_RGBA, GL_FLOAT, whole);
        ready = true;
    }

    /** How much red, green or blue light ({@code k}: 0 to 2) there is in it from one place to another, as bright as it looks in its own room. */
    public float light(int k) {
        return whole[k] * exposure;
    }

    @Override
    public void close() {
        glDeleteFramebuffers(fbo);
        glDeleteTextures(light);
        glDeleteTextures(far);
    }
}
