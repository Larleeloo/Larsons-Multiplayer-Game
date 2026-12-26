package com.larsons.game.shooter;

import java.util.Arrays;

/**
 * What stands in a player's way besides the ground: the others near them, each an upright post, where that player saw them
 * at that moment ({@link Keys#seen}). The host looks the same moment up in its {@link Trail}s, so both come to the same
 * steps.
 */
public final class Posts {

    public int count;
    /** The middle of each one's foot, how wide it is to the side, and how tall. */
    public double[] x = new double[16], y = new double[16], z = new double[16], wide = new double[16], tall = new double[16];

    public Posts clear() {
        count = 0;
        return this;
    }

    public void add(double x, double y, double z, double wide, double tall) {
        if (count == this.x.length) {
            int n = count * 2;
            this.x = Arrays.copyOf(this.x, n);
            this.y = Arrays.copyOf(this.y, n);
            this.z = Arrays.copyOf(this.z, n);
            this.wide = Arrays.copyOf(this.wide, n);
            this.tall = Arrays.copyOf(this.tall, n);
        }
        this.x[count] = x;
        this.y[count] = y;
        this.z[count] = z;
        this.wide[count] = wide;
        this.tall[count++] = tall;
    }

    private final Trail.Spot spot = new Trail.Spot();

    /** The monsters round {@code b} as they were at {@code seen} (sixteenths of a host tick). */
    Posts round(Trail[] monsters, double seen, Body b) {
        count = 0;
        for (Trail t : monsters) {
            if (t == null || t.empty() || !t.at(seen, spot)) continue;
            Monster.Kind k = Monster.kind(spot.is);
            int state = Monster.state(spot.is);
            if (k == null || Monster.passes(state)) continue;
            double dx = spot.x - b.x, dz = spot.z - b.z;
            if (k.shape == null) {
                if (dx * dx + dz * dz < 4) add(spot.x, spot.y, spot.z, k.wide, k.tall);
                continue;
            }
            double far = k.shape.reach + 2;
            if (dx * dx + dz * dz > far * far) continue;
            double s = StrictMath.sin(spot.yaw), c = StrictMath.cos(spot.yaw);
            for (Shape.Post p : k.shape.posts) add(spot.x + s * p.ahead(), spot.y, spot.z + c * p.ahead(), p.wide(), p.tall());
        }
        return this;
    }
}
