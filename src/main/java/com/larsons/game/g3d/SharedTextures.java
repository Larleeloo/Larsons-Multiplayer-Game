package com.larsons.game.g3d;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

import static org.lwjgl.opengl.GL33C.glDeleteTextures;

/**
 * The pictures that are files of their own beside the models (the wardrobe's
 * cloth, which both bodies wear): each is decoded once and on the GPU once,
 * however many models name it, for as long as one of them is there.
 *
 * <p>{@link #read} is for the thread that reads a model; {@link #upload} and
 * {@link #release} are for the GL thread. Each {@code read} is followed by one
 * {@code upload}, and that by one {@code release}.
 */
final class SharedTextures {

    private SharedTextures() {}

    private static final class Picture {
        /** Decoded and waiting for the GPU (null: not yet, there already, or unreadable). */
        Model.Pixels pixels;
        int texture;
        /** The models read with it that are not on the GPU yet, and those that are. */
        int waiting, using;
    }

    /** By file. (The counts change under this map's lock, a picture's pixels and texture under its own.) */
    private static final Map<Path, Picture> PICTURES = new HashMap<>();

    /** Decode {@code file}'s picture for a model being read, if no other model has. */
    static void read(Path file) {
        Picture p;
        synchronized (PICTURES) {
            p = PICTURES.computeIfAbsent(file, f -> new Picture());
            p.waiting++;
        }
        synchronized (p) {
            if (p.pixels != null || p.texture != 0) return;
            try {
                p.pixels = Model.decode(file.getFileName().toString(), Files.readAllBytes(file));
            } catch (IOException e) {
                System.err.println("[model] no picture " + file);       // (what wears it is drawn untextured)
            }
        }
    }

    /** {@code file}'s texture for a model going onto the GPU ({@code put} there by the first of them; 0: none). */
    static int upload(Path file, ToIntFunction<Model.Pixels> put) {
        Picture p;
        synchronized (PICTURES) {
            p = PICTURES.get(file);
            if (p == null) return 0;
            p.waiting--;
            p.using++;
        }
        synchronized (p) {
            if (p.pixels != null) {
                p.texture = put.applyAsInt(p.pixels);
                p.pixels.free();
                p.pixels = null;
            }
            return p.texture;
        }
    }

    /** A model that used {@code file}'s texture is gone: so is the texture, if it was the last. */
    static void release(Path file) {
        synchronized (PICTURES) {
            Picture p = PICTURES.get(file);
            if (p == null || --p.using > 0 || p.waiting > 0) return;
            PICTURES.remove(file);
            if (p.texture != 0) glDeleteTextures(p.texture);
        }
    }
}
