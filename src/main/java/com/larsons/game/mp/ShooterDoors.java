package com.larsons.game.mp;

import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.world.Glimpse;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Run;

import java.util.ArrayList;
import java.util.List;

/**
 * What opens, sinks and rises in a room of the looter-shooter: the slabs the dead push up from below, the doors that open once a
 * room is won, the shrine that comes up. In a finished room the doors are its own ({@link ShooterLook#at}): a slab of stone that
 * sinks out of its arch, or the two wings of an iron gate, and then one sees the next room through the arch ({@link ShooterGlimpses}), which is
 * full of light as long as there is no picture of that. In a gray one they come up out of the ground.
 */
final class ShooterDoors {

    /** How long a door takes to rise out of the ground, and how long a finished room's own takes to open, seconds. */
    private static final double RISES = 1.5, OPENS = 2.6;
    /** How strong the light of a door and of the shrine is; what is left of it once one sees through, and how much of the light behind it comes in. */
    private static final double DOOR_WATTS = 60, PASSAGE_WATTS = 120, SHRINE_WATTS = 70, HINT_WATTS = 22, COMES_IN = 210;
    /** How long it takes until one sees through, if that was not so from the first, seconds. */
    private static final double CLEARS = 0.8;
    /** How far a slab is turned up, and how far a gate's leaf sinks. */
    private static final double UP = 1.42, SINKS = 4.45;
    /** How far from the middle of a gate its wings hang, and how far they swing, radians. */
    private static final double HANGS = 1.17, SWINGS = 1.80;
    /** How high the shrine is, metres. */
    private static final double SHRINE_HIGH = 2.15;
    /** How far behind a slab's face the light is, and how high the sign hangs in it. */
    private static final double BEHIND = 0.25, SIGN = 3.05;

    private final Play play;
    private final ShooterLook look;
    private final ShooterProps props;
    private final ShooterCast cast;
    private final Scene scene;
    private double time;

    /** The doors as they stand or rise, and since when; the shrine and what floats over it. */
    private final List<Rising> doors = new ArrayList<>();
    private final List<Opening> openings = new ArrayList<>();
    private Rising shrine;
    /** What is heard of it as long as it stands; null: nothing. */
    private ShooterEars.Heard hums;
    private Thing crystal, rings;

    /** Something that comes up out of the ground: where its foot will be, how high it is, and how strong its lamp then is. */
    private record Rising(Thing thing, double x, double y, double z, double yaw, double high, double watts, double since) {}

    /**
     * A finished room's own door: where it leads, what closes it (one slab, or two wings), where its middle is, the light it then is full of, the
     * sign that hangs in it, the draught that comes through it (null: it is not heard), since when it opens.
     */
    private record Opening(Door door, ShooterLook.Fixed[] leaves, double x, double y, double z, Thing veil, Thing sign, ShooterEars.Heard draught, Layout.Gate at, double since, boolean[] open) {}

    /** The slab over a grave: where that is, how far it is up (radians) and how fast it falls, toward which side it opens, and whether somebody holds it. */
    private static final class Lid {
        ShooterLook.Fixed slab;
        double x, y, z, up, falls, sx, sz, held;
        boolean stirred;
    }

    private final Lid[] lids;

    ShooterDoors(Play play, ShooterLook look, ShooterProps props, ShooterCast cast) {
        this.play = play;
        this.look = look;
        this.props = props;
        this.cast = cast;
        scene = look.scene;
        List<double[]> graves = play.room.graves;
        lids = new Lid[graves.size()];
        for (int i = 0; i < lids.length; i++) {
            double[] g = graves.get(i);
            Lid l = lids[i] = new Lid();
            l.x = g[0];
            l.y = g[1];
            l.z = g[2];
            l.slab = look.at(ShooterLook.SLAB, g[0], g[2]);
        }
    }

    // ------------------------------------------------------------------------------------------------ the graves

    /** Somebody gets out of the grave at (x, z), to the way {@code yaw}, and is {@code u} (0 to 1) of the way there. */
    void climbs(double x, double z, double yaw, double u) {
        Lid at = null;
        for (Lid l : lids) if (Math.hypot(l.x - x, l.z - z) < 1.3 && (at == null || Math.hypot(l.x - x, l.z - z) < Math.hypot(at.x - x, at.z - z))) at = l;
        if (at == null) return;
        if (at.up == 0) {
            at.sx = Math.sin(yaw);
            at.sz = Math.cos(yaw);
        }
        if (!at.stirred && u < 0.5) {
            at.stirred = true;
            cast.dust.crumbles(at.x, at.y, at.z, at.slab == null ? 0.55 : 0.75, at.slab == null ? 1.2 : 0.8, at.slab == null ? ShooterDust.EARTH : ShooterDust.STONE);
            cast.hear(at.slab == null ? "digs" : "slab", at.x, at.y + 0.2, at.z, 1);
        }
        at.held = Math.max(1e-3, smooth((u - 0.06) / 0.30)) * (0.93 + 0.07 * Math.sin(time * 9 + at.x));
    }

    private void lids(double dt) {
        for (Lid l : lids) {
            double held = l.held;
            l.held = 0;
            if (held > 0) {
                l.up += (UP * held - l.up) * (1 - Math.exp(-dt * 11));
                l.falls = 0;
            } else if (l.up > 0) {
                // (it falls the faster the flatter it lies)
                l.falls += dt * 8.5 * Math.max(0.25, Math.cos(l.up));
                l.up -= l.falls * dt;
                if (l.up <= 0) {
                    l.up = 0;
                    l.stirred = false;
                    if (l.slab != null) {
                        cast.dust.crumbles(l.x, l.y, l.z, 0.8, 0.9, ShooterDust.STONE);
                        cast.hear("thud", l.x, l.y + 0.2, l.z, 0.8);
                    }
                }
            } else {
                l.stirred = false;
            }
            if (l.slab != null) turned(l);
        }
    }

    /** Put a slab where it is just now: turned up about that long side of it, or that end, that lies away from where it opens to. */
    private static void turned(Lid l) {
        float[] at = l.slab.thing().matrix, lies = l.slab.lies();
        if (l.up == 0) {
            System.arraycopy(lies, 0, at, 0, 16);
            return;
        }
        double across = lies[0] * l.sx + lies[2] * l.sz, along = lies[8] * l.sx + lies[10] * l.sz, s = Math.sin(l.up), c = Math.cos(l.up);
        boolean side = Math.abs(across) >= Math.abs(along);
        // the edge it turns about, and the turn, in its own axes: x across it, y up, z along it
        double[] edge = side ? new double[]{across > 0 ? -0.50 : 0.50, -0.14, 0} : new double[]{0, -0.14, along > 0 ? -1.02 : 1.02};
        float[] turn = M4.identity();
        if (side) {
            double k = across > 0 ? s : -s;
            turn[0] = (float) c;
            turn[1] = (float) k;
            turn[4] = (float) -k;
            turn[5] = (float) c;
        } else {
            double k = along > 0 ? -s : s;
            turn[5] = (float) c;
            turn[6] = (float) k;
            turn[9] = (float) -k;
            turn[10] = (float) c;
        }
        for (int r = 0; r < 3; r++) turn[12 + r] = (float) (edge[r] - turn[r] * edge[0] - turn[4 + r] * edge[1] - turn[8 + r] * edge[2]);
        System.arraycopy(M4.mul(lies, turn), 0, at, 0, 16);
    }

    // ------------------------------------------------------------------------------------------------ a frame

    void update(double dt) {
        time += dt;
        lids(dt);
        List<Door> now = play.doors();
        boolean stand = !now.isEmpty() && now.get(0).gate() != Run.UNPLACED;
        if (doors.isEmpty() && openings.isEmpty() && stand) {
            boolean there = play.phase() == Arena.GATE;
            for (Door d : now) stand(d, there ? time - 60 : time);
        } else if (!stand && !(doors.isEmpty() && openings.isEmpty())) {
            for (Rising r : doors) scene.things.remove(r.thing);
            for (Opening o : openings) {
                scene.things.remove(o.veil);
                scene.things.remove(o.sign);
                if (o.draught != null) o.draught.stop();
                for (ShooterLook.Fixed f : o.leaves) {
                    System.arraycopy(f.lies(), 0, f.thing().matrix, 0, 16);
                    f.thing().shown = true;
                }
            }
            doors.clear();
            openings.clear();
        }
        double[] at = play.shrine();
        if (at != null && shrine == null) {
            double[] c = ShooterProps.BLESSED;
            shrine = new Rising(new Thing(props.shrine).dye(c[0], c[1], c[2]), at[0], at[1], at[2], at[3], SHRINE_HIGH, SHRINE_WATTS, time);
            shrine.thing.lamp = ShooterCast.lamp(c[0], c[1], c[2], SHRINE_WATTS);
            shrine.thing.lampAt[1] = (float) props.middle;
            crystal = new Thing(props.crystal).dye(c[0], c[1], c[2]);
            rings = new Thing(props.rings).dye(c[0], c[1], c[2]);
            // (it is in the midst of them that the light is)
            crystal.casts = rings.casts = false;
            scene.things.addAll(List.of(shrine.thing, crystal, rings));
            cast.hear("shrine", at[0], at[1] + 1, at[2], 1);
            hums = cast.ears.goesOn("shrine_hums", at[0], at[1] + 1.2, at[2], 0);
            cast.dust.crumbles(at[0], at[1], at[2], 1.0, 1.6, play.room.site.size().roofed() ? ShooterDust.STONE : ShooterDust.EARTH);
        } else if (at == null && shrine != null) {
            scene.things.removeAll(List.of(shrine.thing, crystal, rings));
            if (hums != null) hums.stop();
            shrine = null;
        }
        for (Rising r : doors) rise(r);
        for (Opening o : openings) opens(o, dt);
        if (shrine == null) return;
        double k = rise(shrine), y = shrine.y - SHRINE_HIGH * (1 - k) + props.middle + 0.05 * Math.sin(time * 1.3), beat = k * (0.90 + 0.10 * Math.sin(time * 2.1));
        double[] c = ShooterProps.BLESSED;
        if (hums != null) hums.at(shrine.x, y, shrine.z, beat);
        crystal.stand(shrine.x, y, shrine.z, null, time * 0.6);
        ShooterCast.place(rings, shrine.x, y, shrine.z, -time * 0.9, 0.16 * Math.sin(time * 0.7), 0.16 * Math.cos(time * 0.55));
        scene.streaks.beam(shrine.x, shrine.y + 0.15, shrine.z, 7 * k, 0.62, c[0] * 0.16 * beat, c[1] * 0.16 * beat, c[2] * 0.16 * beat, 0.4);
        scene.streaks.ball(shrine.x, y, shrine.z, 0.75, c[0] * 0.07 * beat, c[1] * 0.07 * beat, c[2] * 0.07 * beat);
        for (int i = 0; i < 4; i++) {
            double a = time * 0.4 + i * Math.PI / 2;
            cast.dust.motes(shrine.x + 0.55 * Math.sin(a), shrine.y + 0.15, shrine.z + 0.55 * Math.cos(a), c, 5 * k, dt);
        }
    }

    /** Door {@code d} from {@code since} on. */
    private void stand(Door d, double since) {
        Layout.Gate g = play.room.gates.get(d.gate());
        double[] c = ShooterProps.MORE[d.more()];
        double side = Math.cos(g.yaw()) * HANGS, back = -Math.sin(g.yaw()) * HANGS;
        ShooterLook.Fixed leaf = look.at(ShooterLook.LEAF, g.x(), g.z()), left = look.at(ShooterLook.WING, g.x() - side, g.z() - back), right = look.at(ShooterLook.WING, g.x() + side, g.z() + back);
        boolean wings = left != null && right != null && left != right;
        if (time - since < 1) cast.hear(leaf != null ? "gate" : wings ? "creaks" : "door", g.x(), g.y() + 1, g.z(), 1);
        if (leaf == null && !wings) {
            Thing t = new Thing(props.doors[d.more()]);
            t.lamp = ShooterCast.lamp(c[0], c[1], c[2], DOOR_WATTS);
            t.lampAt[0] = (float) (Math.sin(g.yaw()) * 1.1);
            t.lampAt[1] = 1.9f;
            t.lampAt[2] = (float) (Math.cos(g.yaw()) * 1.1);
            doors.add(new Rising(t, g.x(), g.y(), g.z(), g.yaw(), ShooterProps.DOOR_HIGH, DOOR_WATTS, since));
            scene.things.add(t);
            return;
        }
        Thing veil = new Thing(props.veil), sign = new Thing(props.signs[d.more()]);
        float[] a = (wings ? left : leaf).lies(), b = (wings ? right : leaf).lies();
        double x = (a[12] + b[12]) / 2, y = (a[13] + b[13]) / 2, z = (a[14] + b[14]) / 2;
        veil.lamp = ShooterCast.lamp(c[0], c[1], c[2], PASSAGE_WATTS);
        veil.lampAt[0] = (float) (Math.sin(g.yaw()) * 0.7);
        veil.lampAt[1] = 1.6f;
        veil.lampAt[2] = (float) (Math.cos(g.yaw()) * 0.7);
        // (behind the slab that closes it, so that the light comes in over that as it sinks)
        veil.stand(x - Math.sin(g.yaw()) * BEHIND, y, z - Math.cos(g.yaw()) * BEHIND, null, g.yaw()).dye(c[0], c[1], c[2]);
        sign.stand(x + Math.sin(g.yaw()) * 0.10, y + SIGN, z + Math.cos(g.yaw()) * 0.10, null, g.yaw());
        scene.things.add(veil);
        scene.things.add(sign);
        openings.add(new Opening(d, wings ? new ShooterLook.Fixed[]{left, right} : new ShooterLook.Fixed[]{leaf}, x, y, z, veil, sign, cast.ears.goesOn("beyond", x, y + 1.4, z, 0), g, since, new boolean[1]));
    }

    /** Put something that rises where it is now; how far up it is, 0 to 1. */
    private double rise(Rising r) {
        double k = smooth((time - r.since) / RISES), shakes = k > 0 && k < 1 ? 0.012 * Math.sin(time * 61) : 0;
        r.thing.stand(r.x + Math.cos(r.yaw) * shakes, r.y - r.high * (1 - k), r.z - Math.sin(r.yaw) * shakes, null, r.yaw);
        // (its lamp stays where it will be, for under the floor it would light nothing, and comes up as the rest does)
        r.thing.lamp.y = (float) (r.y + r.thing.lampAt[1]);
        r.thing.lamp.watts = (float) (r.watts * k);
        return k;
    }

    /** A slab of stone sinks into the floor, grinding, or two wings of iron swing outward; and light comes in. */
    private void opens(Opening o, double dt) {
        double t = (time - o.since) / OPENS, k = Math.clamp(t, 0.0, 1.0), beat = 0.93 + 0.07 * Math.sin(time * 2.1 + o.at.x());
        if (o.leaves.length == 1) sinks(o, k, dt);
        else for (ShooterLook.Fixed f : o.leaves) swings(f, o.at, t);
        if (k >= 1 && !o.open[0]) {
            o.open[0] = true;
            if (t < 1.2) cast.hear("thud", o.at.x(), o.at.y() + 0.5, o.at.z(), 1);
        }
        double light = smooth((t - 0.15) / 0.9);
        o.veil.shown = o.sign.shown = light > 0;
        Glimpse seen = o.veil.through = cast.behind.apply(o.door.to());
        if (seen == null) o.veil.clears = 0;
        else o.veil.clears = light < 0.02 ? 1 : (float) Math.min(1, o.veil.clears + dt / CLEARS);
        shines(o, seen, o.veil.clears, light * beat);
        if (o.draught != null) o.draught.at(o.x, o.y + 1.4, o.z, light);
        o.sign.matrix[13] = (float) (o.y + SIGN + 0.04 * Math.sin(time * 1.1 + o.at.z()));
    }

    /** The light in a door is that of what lies behind it, as far as one sees that ({@code clears}), and a little of the door's own colour. */
    private void shines(Opening o, Glimpse seen, double clears, double light) {
        double[] c = ShooterProps.MORE[o.door.more()], w = new double[3];
        double most = 1e-6, own = PASSAGE_WATTS * (1 - clears) + HINT_WATTS * clears;
        for (int k = 0; k < 3; k++) {
            w[k] = c[k] * own + (seen == null ? 0 : COMES_IN * clears * seen.light(k) / scene.room.file.exposure);
            most = Math.max(most, w[k]);
        }
        Lamp l = o.veil.lamp;
        l.r = (float) (w[0] / most);
        l.g = (float) (w[1] / most);
        l.b = (float) (w[2] / most);
        l.watts = (float) (most * light);
    }

    private void sinks(Opening o, double k, double dt) {
        double side = Math.cos(o.at.yaw()), back = -Math.sin(o.at.yaw()), shakes = k > 0 && k < 1 ? 0.007 * Math.sin(time * 67) : 0;
        ShooterLook.Fixed leaf = o.leaves[0];
        float[] at = leaf.thing().matrix, lies = leaf.lies();
        System.arraycopy(lies, 0, at, 0, 16);
        at[12] += (float) (side * shakes);
        at[13] -= (float) (SINKS * smooth(k));
        at[14] += (float) (back * shakes);
        leaf.thing().shown = k < 1;
        if (k <= 0 || k >= 1) return;
        double x = lies[12] + Math.sin(o.at.yaw()) * 0.3, z = lies[14] + Math.cos(o.at.yaw()) * 0.3;
        cast.dust.grinds(x - side * 1.15, lies[13], z - back * 1.15, x + side * 1.15, z + back * 1.15, dt);
    }

    /** One wing turns about what it hangs on, away from the room, and trembles a little where it comes to rest. */
    private static void swings(ShooterLook.Fixed wing, Layout.Gate gate, double t) {
        double k = smooth(t), rest = Math.max(0, t - 1) * OPENS, turned = SWINGS * k + 0.035 * Math.exp(-rest * 3.2) * Math.sin(rest * 13) * (t > 1 ? 1 : 0);
        float[] at = wing.thing().matrix, lies = wing.lies();
        // (which way round is outward: its own third axis, across it, looks out or in)
        double out = -(lies[8] * Math.sin(gate.yaw()) + lies[10] * Math.cos(gate.yaw())), s = Math.sin(turned) * (out > 0 ? -1 : 1), c = Math.cos(turned);
        System.arraycopy(lies, 0, at, 0, 16);
        for (int r = 0; r < 3; r++) {
            at[r] = (float) (lies[r] * c - lies[8 + r] * s);
            at[8 + r] = (float) (lies[r] * s + lies[8 + r] * c);
        }
    }

    private static double smooth(double t) {
        double k = Math.clamp(t, 0.0, 1.0);
        return k * k * (3 - 2 * k);
    }
}
