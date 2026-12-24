package com.larsons.game.g3d.world;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;

/**
 * Pieces that things are put together from - the barrels, stocks and sights of a type of gun: every one of them lies on the card once,
 * and {@link #prop} makes a thing of those one names. That costs no more than a list of what is to be drawn, however many
 * different things there are of them.
 *
 * <p>In its file each shape is called what the piece is called that it belongs to.
 */
public final class Pieces implements AutoCloseable {

    public final String name;
    /** What its file says of them beside their shapes. */
    public final Map<String, Object> says;
    /** What there is, in the order of the file: the number of a piece here is that of its chunks ({@link Shapes#named}). */
    private final List<String> names;
    private final Shapes shapes;
    /** What each of them looks like from its left side, so many squares to a metre. */
    private final Map<String, Outline> sides;
    private final double scale;

    /** How many squares the longest thing there can be of these is long, seen from its side. */
    private static final int LONG = 288;

    /**
     * Read {@code <folder>/<name>.shapes} and {@code .json} (any thread). {@code beside}: whether the second piece is there when the first
     * one is, so that a corner of the one in a fold it makes with the other lies in the dark. (Pieces of which a thing has only one
     * lie in one place, and each would be buried in the others.)
     */
    public static Pieces load(Path folder, String name, Textures textures, BiPredicate<String, String> beside) throws IOException {
        RoomFile f = RoomFile.read(folder, name);
        textures.want(f);
        return new Pieces(f, textures, beside);
    }

    private Pieces(RoomFile f, Textures textures, BiPredicate<String, String> beside) throws IOException {
        name = f.name;
        says = f.json;
        names = new ArrayList<>(f.shapes.stream().map(s -> s.name).collect(Collectors.toCollection(LinkedHashSet::new)));
        Map<String, Bvh> rays = names.parallelStream().collect(Collectors.toConcurrentMap(n -> n,
                n -> Prop.rays(f.shapes.stream().filter(s -> s.name.equals(n) || beside.test(n, s.name)).toList())));
        List<byte[]> open = new ArrayList<>();
        int all = 0, at = 0;
        for (RoomFile.Shape s : f.shapes) {
            open.add(RoomLight.open(s, rays.get(s.name), Prop.RAYS));
            all += open.getLast().length;
        }
        byte[] one = new byte[all];
        for (byte[] o : open) {
            System.arraycopy(o, 0, one, at, o.length);
            at += o.length;
        }
        shapes = Shapes.named(f.shapes, names, one);
        textures.give(shapes);
        float lo = 1e9f, hi = -1e9f;
        for (RoomFile.Shape s : f.shapes) {
            for (int i = 2; i < s.places.length; i += 3) {
                lo = Math.min(lo, s.places[i]);
                hi = Math.max(hi, s.places[i]);
            }
        }
        scale = LONG / Math.max(0.05, hi - lo);
        sides = names.parallelStream().collect(Collectors.toConcurrentMap(n -> n, n -> Outline.of(f.shapes.stream().filter(s -> s.name.equals(n)).toList(), scale)));
    }

    /** What a thing of these pieces looks like from its left side (any thread). {@code at}: where each of them is, metres to the left, up and ahead (null: where it was made). */
    public Outline.Picture side(List<String> pieces, List<double[]> at) {
        List<Outline> some = new ArrayList<>();
        List<double[]> where = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            Outline o = sides.get(pieces.get(i));
            if (o == null) continue;
            some.add(o);
            where.add(at.get(i));
        }
        return Outline.laid(some, where, scale);
    }

    public boolean has(String piece) {
        return names.contains(piece);
    }

    /** A thing of these pieces, called {@code name}; null: there is none of them. It is there for as long as they are. */
    public Prop prop(String name, String... pieces) {
        Set<Long> of = new HashSet<>();
        for (String p : pieces) if (has(p)) of.add((long) names.indexOf(p));
        return of.isEmpty() ? null : new Prop(this, name, shapes.some(of));
    }

    /** Put them on the card (the window's thread); their textures go with {@link Textures#upload}. */
    public void upload() {
        shapes.upload();
    }

    @Override
    public void close() {
        shapes.close();
    }

    @Override
    public String toString() {
        return name + Arrays.toString(names.toArray());
    }
}
