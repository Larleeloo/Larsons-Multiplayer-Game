package com.larsons.game.g3d.world;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A room and everything in it that may change while it is played: the things standing in it, the lamps that come and
 * go. What {@link WorldRenderer} draws.
 */
public final class Scene implements AutoCloseable {

    public final Room room;
    public final List<Thing> things = new ArrayList<>();
    /** Those with bones. */
    public final List<Figure> figures = new ArrayList<>();
    /** Lamps that belong to nothing: a muzzle's flash, a spell. Those of the room and its things need not be here. */
    public final List<Lamp> lamps = new ArrayList<>();
    /** Light in the air, just now. */
    public final Streaks streaks = new Streaks();
    /** Dust, smoke and splinters in the air, just now. */
    public final Puffs puffs = new Puffs();
    /** What blasts have left on the ground and the walls, and the shields round those who have one, just now. */
    public final Stains stains = new Stains();
    public final Bubbles bubbles = new Bubbles();
    /** Who stands on the ground just now, for the grass to bend away from: x, y, z and how wide, one after the other. */
    public final List<float[]> feet = new ArrayList<>();
    /** The things the room was made with that float and turn or drift about, and where they do. */
    private record Floats(Thing thing, RoomFile.Stands at) {}

    private final List<Floats> floats = new ArrayList<>();
    private final Map<String, Prop> props = new LinkedHashMap<>();
    private double time;

    /** Room {@code name} out of {@code folder} with what stands in it, whose files are in {@code things} (any thread). */
    public static Scene load(Path folder, String name, Path things, Textures textures) throws IOException {
        Scene s = new Scene(Room.load(folder, name, textures));
        for (RoomFile.Stands t : s.room.file.things) {
            Prop p = s.props.get(t.thing());
            if (p == null) s.props.put(t.thing(), p = Prop.load(things, t.thing(), textures));
            Thing a = new Thing(p);
            if (t.lamp() != null) {
                RoomFile.Lamp l = t.lamp();
                a.lamp = new Lamp().set(0, 0, 0, l.colour(), l.watts());
                if (l.size() > 0) a.lamp.size = l.size();
                a.lampAt[0] = l.x();
                a.lampAt[1] = l.y();
                a.lampAt[2] = l.z();
            }
            a.stand(t.at()[0], t.at()[1], t.at()[2], t.turn(), 0);
            s.things.add(a);
            if (t.floats() || t.drifts()) s.floats.add(new Floats(a, t));
        }
        return s;
    }

    public Scene(Room room) {
        this.room = room;
    }

    /** Something that will stand in it, as often as one likes ({@link #things}): it goes on the card with the room, and is closed with it. */
    public Prop keep(Prop p) {
        if (props.putIfAbsent(p.name, p) != null) throw new IllegalArgumentException("two things called " + p.name);
        return p;
    }

    /** Put the room and what stands in it on the card (the window's thread). */
    public void upload() {
        room.upload();
        for (Prop p : props.values()) p.upload();
    }

    /** {@code dt} seconds go by: what floats rises, sinks and turns, what drifts goes to and fro. */
    public void update(double dt) {
        time += dt;
        for (Floats f : floats) {
            float[] at = f.at.at();
            if (f.at.drifts()) {
                f.thing.stand(at[0] + 0.35 * Math.sin(time * 0.37), at[1] + 0.10 * Math.sin(time * 0.9), at[2] + 0.5 * Math.sin(time * 0.23), f.at.turn(),
                        0.25 * Math.sin(time * 0.31));
            } else {
                f.thing.stand(at[0], at[1] + 0.035 * Math.sin(time * 1.6), at[2], f.at.turn(), time * 0.55);
            }
        }
    }

    /** Every lamp that shines now. */
    void lamps(List<Lamp> out) {
        out.addAll(room.lamps);
        for (Thing t : things) if (t.lamp != null && t.shown) out.add(t.lamp);
        out.addAll(lamps);
    }

    @Override
    public void close() {
        room.close();
        for (Prop p : props.values()) p.close();
    }
}
