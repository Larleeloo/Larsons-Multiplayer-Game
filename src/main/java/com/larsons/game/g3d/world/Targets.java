package com.larsons.game.g3d.world;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33C.*;

/** The pictures a frame is made in on its way to the window, all as large as the window needs them. */
final class Targets implements AutoCloseable {

    /** The six halvings the glow round bright things is made from. */
    static final int GLOW = 6;

    final int width, height, samples;
    /** The world is drawn here: light and depth, several samples a pixel. */
    final int main, mainLight, mainDepth;
    /** One sample a pixel: this frame's light as it was drawn (0: {@link #mainLight} is that already), and the depth. */
    final int freshFbo, fresh, depthFbo, depth;
    /** How far what moves by itself has gone since the last frame, in parts of the picture (more than 8: it stands still). */
    final int movedFbo, moved;
    /** The light come to rest ({@link Settle}), with smaller copies; what is kept of it for the next frame, this one's and the last's; and both to draw to at once. */
    final int lightFbo, light;
    final int[] kept = new int[2], settleFbo = new int[2];
    final int[] glowFbo = new int[GLOW], glow = new int[GLOW], glowW = new int[GLOW], glowH = new int[GLOW];

    Targets(int width, int height, int samples) {
        this.width = width;
        this.height = height;
        int most = Math.min(glGetInteger(GL_MAX_COLOR_TEXTURE_SAMPLES), glGetInteger(GL_MAX_DEPTH_TEXTURE_SAMPLES));
        this.samples = samples <= 1 ? 0 : Math.min(samples, most);
        main = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, main);
        if (this.samples > 0) {
            mainLight = glGenTextures();
            glBindTexture(GL_TEXTURE_2D_MULTISAMPLE, mainLight);
            glTexImage2DMultisample(GL_TEXTURE_2D_MULTISAMPLE, this.samples, GL_RGBA16F, width, height, true);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D_MULTISAMPLE, mainLight, 0);
            mainDepth = glGenTextures();
            glBindTexture(GL_TEXTURE_2D_MULTISAMPLE, mainDepth);
            glTexImage2DMultisample(GL_TEXTURE_2D_MULTISAMPLE, this.samples, GL_DEPTH_COMPONENT24, width, height, true);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D_MULTISAMPLE, mainDepth, 0);
            glBindTexture(GL_TEXTURE_2D_MULTISAMPLE, 0);
        } else {
            mainLight = texture(GL_RGBA16F, width, height, GL_NEAREST);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, mainLight, 0);
            mainDepth = texture(GL_DEPTH_COMPONENT24, width, height, GL_NEAREST);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, mainDepth, 0);
        }
        check("the world");
        fresh = this.samples > 0 ? texture(GL_RGBA16F, width, height, GL_NEAREST) : 0;
        freshFbo = this.samples > 0 ? fbo(fresh, "its samples") : 0;
        light = texture(GL_RGBA16F, width, height, GL_LINEAR);
        glGenerateMipmap(GL_TEXTURE_2D);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        lightFbo = fbo(light, "its light");
        for (int i = 0; i < 2; i++) {
            kept[i] = texture(GL_RGBA16F, width, height, GL_LINEAR);
            settleFbo[i] = fbo(light, "its light");
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_2D, kept[i], 0);
            glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
            check("what it keeps");
        }
        depth = texture(GL_DEPTH_COMPONENT24, width, height, GL_NEAREST);
        depthFbo = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, depthFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0);
        glDrawBuffer(GL_NONE);
        glReadBuffer(GL_NONE);
        check("its depth");
        moved = texture(GL_RG16F, width, height, GL_NEAREST);
        movedFbo = fbo(moved, "what moves");
        int w = width, h = height;
        for (int i = 0; i < GLOW; i++) {
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
            glowW[i] = w;
            glowH[i] = h;
            glow[i] = texture(GL_R11F_G11F_B10F, w, h, GL_LINEAR);
            glowFbo[i] = fbo(glow[i], "its glow");
        }
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }

    static int texture(int format, int w, int h, int filter) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, id);
        boolean depth = format == GL_DEPTH_COMPONENT24;
        int kind = depth ? GL_DEPTH_COMPONENT : format == GL_R8 || format == GL_R16F || format == GL_R32F ? GL_RED
                : format == GL_RG8 || format == GL_RG16F ? GL_RG : format == GL_RGBA16F || format == GL_RGBA8 ? GL_RGBA : GL_RGB;
        glTexImage2D(GL_TEXTURE_2D, 0, format, w, h, 0, kind, GL_FLOAT, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return id;
    }

    static int fbo(int texture, String what) {
        int id = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, id);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        check(what);
        return id;
    }

    static void check(String what) {
        int ok = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        if (ok != GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("the graphics card cannot draw " + what + " (0x" + Integer.toHexString(ok) + ")");
        }
    }

    @Override
    public void close() {
        glDeleteFramebuffers(main);
        glDeleteTextures(mainLight);
        glDeleteTextures(mainDepth);
        glDeleteFramebuffers(depthFbo);
        glDeleteTextures(depth);
        glDeleteFramebuffers(movedFbo);
        glDeleteTextures(moved);
        if (fresh != 0) {
            glDeleteFramebuffers(freshFbo);
            glDeleteTextures(fresh);
        }
        glDeleteFramebuffers(lightFbo);
        glDeleteTextures(light);
        for (int i = 0; i < 2; i++) {
            glDeleteFramebuffers(settleFbo[i]);
            glDeleteTextures(kept[i]);
        }
        for (int i = 0; i < GLOW; i++) {
            glDeleteFramebuffers(glowFbo[i]);
            glDeleteTextures(glow[i]);
        }
    }
}
