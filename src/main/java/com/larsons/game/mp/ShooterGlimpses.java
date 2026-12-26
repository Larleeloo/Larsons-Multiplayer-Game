package com.larsons.game.mp;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.world.Glimpse;
import com.larsons.game.g3d.world.Quality;
import com.larsons.game.g3d.world.WorldRenderer;
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Site;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Pictures of the rooms behind the doors of the one they are in, for whoever looks through a door before they step through ({@link Glimpse}). A
 * renderer of its own makes them, a little in each frame when nobody fights, that of the nearest door first. If the card has time to spare, the room
 * behind the door one stands at goes on being drawn after that, and its fires burn.
 */
final class ShooterGlimpses implements AutoCloseable {

    /** How wide such a picture is, pixels; and in which frames that of the nearest door is drawn anew: one in so many (0: never). By the quality. */
    private static final int[] WIDE = {1024, 1536, 2048, 2560}, AGAIN = {0, 0, 3, 2};
    /** So near one has to be to a door for that, metres, and so long a frame may take as a rule while it goes on, seconds. */
    private static final double NEAR = 16, SPARE = 1 / 48.0;

    private final WorldRenderer painter;
    private final int wide, again;
    /** By what is behind the door. */
    private final Map<Site, Glimpse> pictures = new HashMap<>();
    /** The room that is being drawn now, or was last. */
    private Site at;
    private final Camera camera = new Camera();
    private int frames;
    /** How long a frame takes, over the last ones; and whether this computer has shown that it has no time to spare. */
    private double takes = 1 / 60.0;
    private boolean busy;

    /** For the player's {@code q}. */
    ShooterGlimpses(Quality q) {
        // (a window's worth of stone and mist: what the finest settings add to that is not seen through a door)
        painter = new WorldRenderer(q.ordinal() > Quality.MEDIUM.ordinal() ? Quality.MEDIUM : q);
        wide = WIDE[q.ordinal()];
        again = AGAIN[q.ordinal()];
    }

    /** What is seen of {@code site} through a door that leads there; null: nothing yet. */
    Glimpse of(Site site) {
        Glimpse g = pictures.get(site);
        return g != null && g.ready() ? g : null;
    }

    /**
     * Once a frame while nobody fights, for one who is at (x, z) and looks the way {@code yaw}. {@code looks}: how a room looks, by {@link Site#same};
     * null as long as it is not on the card. The last frame took {@code dt}.
     */
    void update(Play play, Function<Site, ShooterLook> looks, double x, double z, double yaw, double time, double dt) {
        takes += (Math.min(dt, 0.25) - takes) * 0.04;
        List<Door> doors = play.doors();
        pictures.entrySet().removeIf(e -> {
            if (doors.stream().anyMatch(d -> d.to().equals(e.getKey()))) return false;
            e.getValue().close();
            return true;
        });
        // the nearest one that has none yet; if all have theirs, the one they look at
        Door next = null, near = null;
        double least = Double.MAX_VALUE, close = NEAR;
        for (Door d : doors) {
            if (looks.apply(d.to().same()) == null) continue;
            double off = 0;
            if (d.gate() != Run.UNPLACED) {
                Layout.Gate g = play.room.gates.get(d.gate());
                double dx = g.x() - x, dz = g.z() - z;
                off = Math.hypot(dx, dz);
                if (off < close && (off < 2 || dx * Math.sin(yaw) + dz * Math.cos(yaw) > 0.4 * off)) {
                    close = off;
                    near = d;
                }
            }
            if (of(d.to()) == null && off < least) {
                least = off;
                next = d;
            }
        }
        if (next == null) {
            if (again == 0 || busy || near == null) return;
            if (near.to().equals(at) && takes > SPARE) {
                busy = true;
                return;
            }
            if (near.to().equals(at) && frames++ % again != 0) return;
            next = near;
        }
        Site to = next.to();
        ShooterLook look = looks.apply(to.same());
        if (!to.equals(at)) {
            // (in a finished room somebody may have been before; and should a door ever lead to the room they stand in, they are not to vanish from it)
            if (of(to) == null && !to.same().equals(play.place.site().same())) look.empties();
            at = to;
            Layout.Gate g = Layout.of(to).entry;
            camera.x = g.x();
            camera.y = g.y() + Glimpse.EYE;
            camera.z = g.z();
            camera.yaw = g.yaw();
        }
        painter.glimpse(look.scene, camera, time, pictures.computeIfAbsent(to, k -> new Glimpse(wide)));
    }

    /** They are in another room now, and what was drawn last may be that. */
    void moved() {
        at = null;
        busy = false;
        takes = 1 / 60.0;
    }

    @Override
    public void close() {
        for (Glimpse g : pictures.values()) g.close();
        pictures.clear();
        painter.close();
    }
}
