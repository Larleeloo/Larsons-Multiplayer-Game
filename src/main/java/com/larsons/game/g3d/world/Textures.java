package com.larsons.game.g3d.world;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Every surface's pictures, read once however many rooms and things are made of them. A run goes through two dozen rooms
 * built of the same stone and wood, so what is on the card stays there from one to the next.
 */
public final class Textures implements AutoCloseable {

    private final Path folder;
    final Quality quality;
    private final boolean pack;
    private final Map<String, CompletableFuture<Pictures>> all = new LinkedHashMap<>();

    /** Out of {@code folder}, as finely as {@code q} has them (the window's thread: it asks the card what it can read). */
    public Textures(Path folder, Quality q) {
        this(folder, q, Pictures.packs());
    }

    Textures(Path folder, Quality q, boolean pack) {
        this.folder = folder;
        this.quality = q;
        this.pack = pack;
    }

    /** Start reading {@code key} unless it is here already (any thread). */
    synchronized CompletableFuture<Pictures> want(String key) {
        return all.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(() -> {
            try {
                return Pictures.read(folder, k, quality.halvings, pack);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }));
    }

    /** Start reading all that {@code f} is made of. */
    void want(RoomFile f) {
        for (RoomFile.Shape s : f.shapes) {
            if (s.surface.texture != null) want(s.surface.texture);
            if (s.surface.over != null) want(s.surface.over);
        }
    }

    /** Give every part of {@code s} its own, waiting for them. */
    void give(Shapes s) throws IOException {
        for (Shapes.Part p : s.parts) {
            if (p.surface.texture != null) p.pictures = get(p.surface.texture);
            if (p.surface.over != null) p.over = get(p.surface.over);
        }
    }

    /** The one called {@code key}, waiting for it. */
    Pictures get(String key) throws IOException {
        try {
            return want(key).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof UncheckedIOException u) throw u.getCause();
            throw e;
        }
    }

    /** Whether all that is wanted has been read, so that {@link #upload} need not wait. */
    public synchronized boolean ready() {
        return all.values().stream().allMatch(CompletableFuture::isDone);
    }

    /** Put what has been read on the card (the window's thread). */
    public synchronized void upload() {
        for (CompletableFuture<Pictures> p : all.values()) if (p.isDone() && !p.isCompletedExceptionally()) p.join().upload(quality.slant);
    }

    /** What it all takes on the card, bytes. */
    public synchronized long bytes() {
        long n = 0;
        for (CompletableFuture<Pictures> p : all.values()) if (p.isDone() && !p.isCompletedExceptionally()) n += p.join().bytes();
        return n;
    }

    @Override
    public synchronized void close() {
        for (CompletableFuture<Pictures> p : all.values()) {
            try {
                p.join().close();
            } catch (CompletionException e) {
                // it never was
            }
        }
        all.clear();
    }
}
