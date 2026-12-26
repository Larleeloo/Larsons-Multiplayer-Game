package com.larsons.game.g3d.world;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Packed;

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
    private boolean closed;

    /** Out of {@code folder}, as finely as {@code q} has them (the window's thread: it asks the card what it can read). */
    public Textures(Path folder, Quality q) {
        this(folder, q, Packed.packs());
    }

    Textures(Path folder, Quality q, boolean pack) {
        this.folder = folder;
        this.quality = q;
        this.pack = pack;
    }

    /** Start reading {@code key} unless it is here already (any thread). */
    synchronized CompletableFuture<Pictures> want(String key) {
        if (closed) throw new IllegalStateException("the textures have been put away");
        return all.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(() -> {
            try {
                return Pictures.read(folder, k, quality.halvings, pack);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }));
    }

    /** Read a model with bones, its pictures as finely as those here and packed as they are (any thread). It is whoever's who asks for it. */
    public Model.Data model(Path file) throws IOException {
        return Model.read(file, quality.halvings, pack);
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

    /** How much of what is wanted has been read, 0 to 1. */
    public synchronized double progress() {
        return all.isEmpty() ? 0 : all.values().stream().filter(CompletableFuture::isDone).count() / (double) all.size();
    }

    /** Whether all that is wanted has been read, so that {@link #upload} need not wait. */
    public synchronized boolean ready() {
        return all.values().stream().allMatch(CompletableFuture::isDone);
    }

    /** Put what has been read on the card (the window's thread). */
    public synchronized void upload() {
        for (CompletableFuture<Pictures> p : all.values()) if (p.isDone() && !p.isCompletedExceptionally()) p.join().upload(quality.slant);
    }

    /** Put {@code most} of what has been read on the card and no more, so that nobody sees a frame wait for it all (the window's thread): whether that was all. */
    public synchronized boolean upload(int most) {
        for (CompletableFuture<Pictures> p : all.values()) {
            if (!p.isDone() || p.isCompletedExceptionally() || !p.join().waits()) continue;
            if (most-- <= 0) return false;
            p.join().upload(quality.slant);
        }
        return true;
    }

    /** Whether what was read is fine enough for {@code q}. */
    public boolean serves(Quality q) {
        return quality.halvings <= q.halvings;
    }

    /** From now on show what is on the card as finely as {@code q} does ({@link #serves} it, that is; the window's thread). */
    public synchronized void show(Quality q) {
        for (CompletableFuture<Pictures> p : all.values()) if (p.isDone() && !p.isCompletedExceptionally()) p.join().show(q.halvings - quality.halvings, q.slant);
    }

    /** What it all takes on the card, bytes. */
    public synchronized long bytes() {
        long n = 0;
        for (CompletableFuture<Pictures> p : all.values()) if (p.isDone() && !p.isCompletedExceptionally()) n += p.join().bytes();
        return n;
    }

    /** Off the card with it all (the window's thread); what is still being read is let go of as soon as it has been. */
    @Override
    public synchronized void close() {
        closed = true;
        for (CompletableFuture<Pictures> p : all.values()) {
            p.whenComplete((read, e) -> {
                if (read != null) read.close();
            });
        }
        all.clear();
    }
}
