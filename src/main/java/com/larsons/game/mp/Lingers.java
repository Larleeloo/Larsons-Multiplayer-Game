package com.larsons.game.mp;

/**
 * The end of one that floats: it does not fall at once. It hangs there while what has kept it up leaves it ({@link #writhes}), and only then comes down like anything else ({@link Fall}).
 */
abstract class Lingers extends Down {

    private final Bodied of;
    private final double hangs, rises, low;
    private final double[] at = new double[3];
    private final float[] first;
    private double goesX, goesZ;
    private Fall drops;

    /** {@code of} is beaten: it hangs there for {@code hangs} seconds, rising {@code rises} metres a second, and drifts on the way it went, (vx, vz) metres a second. */
    Lingers(Bodied of, double hangs, double rises, double vx, double vz) {
        this.of = of;
        this.hangs = hangs;
        this.rises = rises;
        goesX = vx;
        goesZ = vz;
        low = of.y;
        first = of.last.clone();
        for (int k = 0; k < 3; k++) at[k] = of.figure.matrix[12 + k];
    }

    /** What it does as it hangs there: its body is as it was when it was beaten. */
    abstract void writhes();

    /** Nothing keeps it up any more: this very moment it begins to fall. */
    void drops() {}

    /** Whether it still hangs there. */
    final boolean hangs() {
        return drops == null;
    }

    @Override
    void update(double dt) {
        age += dt;
        if (drops != null) {
            drops.update(dt);
            return;
        }
        at[0] += goesX * dt;
        at[1] += rises * dt;
        at[2] += goesZ * dt;
        goesX *= Math.exp(-dt * 3);
        goesZ *= Math.exp(-dt * 3);
        for (int k = 0; k < 3; k++) of.figure.matrix[12 + k] = (float) at[k];
        if (age < hangs) return;
        into();
        drops();
        drops = new Fall(of.limbs, of.figure.matrix, of.world.rays, goesX, 0.1, goesZ, null, 0, 0, 0, of.legs(), of.size, of.girth, of.crown);
    }

    @Override
    double lands() {
        return drops == null ? 0 : drops.lands();
    }

    @Override
    void into() {
        if (drops != null) {
            drops.into();
            return;
        }
        System.arraycopy(first, 0, of.pose, 0, first.length);
        of.limbs.take(of.pose);
        writhes();
    }

    @Override
    double[] middle(double[] out) {
        if (drops != null) return drops.middle(out);
        out[0] = at[0];
        out[1] = at[1] + 1.1 * of.size;
        out[2] = at[2];
        return out;
    }

    @Override
    double low() {
        return drops != null ? drops.low() : low - 3;
    }
}
