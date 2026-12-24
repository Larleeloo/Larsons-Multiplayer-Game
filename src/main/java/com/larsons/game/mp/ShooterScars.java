package com.larsons.game.mp;

import com.larsons.game.g3d.world.Stains;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What fire, frost, lightning and blasts leave on a room of the looter-shooter for a while ({@link Stains}): soot that glows at first, frost that
 * melts again, burns, cracks. Where one is already, another of its kind only makes it larger and new again.
 */
final class ShooterScars {

    private static final int MOST = 96;

    private static final class Scar {
        int kind;
        double x, y, z, nx, ny, nz, wide, most, high, own, age, stays, fades, glows, grows;
    }

    private final List<Scar> all = new ArrayList<>();
    private final Random random = new Random();

    /**
     * One of this {@code kind} at (x, y, z) on what faces the way (nx, ny, nz), {@code wide} metres from its middle to its rim. It takes
     * {@code grows} seconds to get there, glows for {@code glows}, stays for {@code stays}, and is gone after {@code fades} more.
     */
    void add(int kind, double x, double y, double z, double nx, double ny, double nz, double wide, double grows, double glows, double stays, double fades) {
        for (Scar s : all) {
            double d = Math.sqrt((s.x - x) * (s.x - x) + (s.y - y) * (s.y - y) + (s.z - z) * (s.z - z));
            if (s.kind != kind || d > 0.55 * s.wide || s.nx * nx + s.ny * ny + s.nz * nz < 0.8 || s.wide < 0.5 * wide) continue;
            s.wide = Math.min(s.most, Math.sqrt(s.wide * s.wide + 0.35 * wide * wide));
            s.age = Math.min(s.age, s.grows);
            s.glows = Math.max(s.glows, glows);
            s.stays = Math.max(s.stays, stays);
            return;
        }
        Scar s;
        if (all.size() < MOST) all.add(s = new Scar());
        else {
            // (the one that is over soonest)
            s = all.getFirst();
            for (Scar o : all) if (o.stays + o.fades - o.age < s.stays + s.fades - s.age) s = o;
        }
        s.kind = kind;
        s.x = x;
        s.y = y;
        s.z = z;
        s.nx = nx;
        s.ny = ny;
        s.nz = nz;
        s.wide = wide;
        s.most = 2.4 * wide;
        s.high = Math.clamp(0.4 * wide, 0.06, 0.45);
        s.own = random.nextDouble();
        s.age = 0;
        s.grows = Math.max(1e-3, grows);
        s.glows = glows;
        s.stays = stays;
        s.fades = Math.max(1e-3, fades);
    }

    /** {@code dt} seconds on. */
    void update(double dt, Stains out) {
        out.clear();
        for (int i = all.size() - 1; i >= 0; i--) {
            Scar s = all.get(i);
            s.age += dt;
            if (s.age >= s.stays + s.fades) {
                all.set(i, all.getLast());
                all.removeLast();
                continue;
            }
            double grown = Math.min(1, s.age / s.grows), much = Math.min(1, (s.stays + s.fades - s.age) / s.fades), glow = s.glows <= 0 ? 0 : Math.max(0, 1 - s.age / s.glows);
            // (frost comes from the middle outward, and that is seen in how much of it there is)
            out.put(s.kind, s.x, s.y, s.z, s.nx, s.ny, s.nz, s.wide * (s.kind == Stains.FROST ? 1 : 0.4 + 0.6 * Math.sqrt(grown)), s.high,
                    s.kind == Stains.FROST ? Math.min(much, 0.35 + 0.65 * grown) : much, glow, s.own);
        }
    }
}
