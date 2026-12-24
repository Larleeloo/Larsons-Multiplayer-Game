package com.larsons.game.mp;

import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;

import java.util.Random;

/** Lamps that burn for a moment: the light a shot or a blast throws on the room round it. There are only so many: a new one takes the place of the one that is over soonest. */
final class ShooterFlashes {

    private static final class Flash {
        final Lamp lamp = new Lamp();
        double left, lasts, watts;
        boolean jumps;
    }

    private final Scene scene;
    private final Flash[] all;
    private final Random random = new Random();

    ShooterFlashes(Scene scene, int most) {
        this.scene = scene;
        all = new Flash[most];
        for (int i = 0; i < most; i++) all[i] = new Flash();
    }

    /** One of {@code of} at (x, y, z), for so many seconds. {@code jumps}: it is brighter at one moment than at the next, as lightning is. */
    void light(double x, double y, double z, double[] of, double watts, double lasts, boolean jumps) {
        Flash f = all[0];
        for (Flash o : all) if (o.left < f.left) f = o;
        f.lamp.set(x, y, z, new float[]{(float) of[0], (float) of[1], (float) of[2]}, watts);
        f.lamp.shadow = false;
        if (f.left <= 0) scene.lamps.add(f.lamp);
        f.left = f.lasts = lasts;
        f.watts = watts;
        f.jumps = jumps;
    }

    /** {@code dt} seconds on. */
    void update(double dt) {
        for (Flash f : all) {
            if (f.left <= 0) continue;
            f.left -= dt;
            double k = Math.max(0, f.left / f.lasts);
            // (a shot's is over before one sees it die away)
            k = f.lasts < 0.1 ? Math.min(1, 0.25 + k) : k * k * (3 - 2 * k);
            f.lamp.watts = (float) (f.watts * k * (f.jumps ? 0.3 + 0.9 * random.nextDouble() : 1));
            if (f.left <= 0) scene.lamps.remove(f.lamp);
        }
    }
}
