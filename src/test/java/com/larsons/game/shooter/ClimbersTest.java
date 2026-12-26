package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Players who run, jump, dash, slide and climb about in all kinds of rooms without any sense, some of them with the powerup for jumping: however they do
 * it, nobody gets to where there is no way out, and nobody gets out of a room that has a roof.
 */
class ClimbersTest {

    /** One of them. */
    private static final class Climber {
        private final Random random;
        private final Ground.Feel feel = new Ground.Feel();
        private final Keys keys = new Keys();
        private final boolean high;
        private double yaw;
        private int left, hold;
        final Body body;

        Climber(long seed, Body at, boolean high) {
            random = new Random(seed);
            body = new Body(at);
            this.high = high;
            yaw = random.nextDouble() * 6.2832;
        }

        void tick(Ground g) {
            if (--left <= 0) {
                left = 15 + random.nextInt(random.nextInt(4) == 0 ? 200 : 60);
                hold = random.nextInt(3) != 0 ? Keys.SPRINT : 0;
                yaw += (random.nextDouble() - 0.5) * (random.nextInt(3) == 0 ? 6.28 : 1.6);
                keys.side = random.nextInt(5) == 0 ? random.nextInt(3) - 1 : 0;
                keys.ahead = random.nextInt(12) == 0 ? -1 : 1;
            }
            int buttons = hold;
            if (keys.has(Keys.JUMP) ? random.nextInt(12) != 0 : random.nextInt(body.ground ? 25 : 14) == 0) buttons |= Keys.JUMP;
            if (keys.has(Keys.CROUCH) ? random.nextInt(30) != 0 : random.nextInt(150) == 0) buttons |= Keys.CROUCH;
            keys.buttons = buttons;
            keys.yaw = (float) yaw;
            if (high) body.boosts[Item.JUMP.ordinal()] = 600;
            Motion.step(g, feel, body, keys.round(), null);
        }
    }

    @Test
    void nobodyIsTrappedAndNobodyGetsOut() {
        // (small rooms are full of narrow places: in each of these somebody once was trapped, or got out)
        List<Site> all = new ArrayList<>(List.of(Site.GATEHOUSE));
        for (int n : new int[]{2, 5, 9, 17, 101, 103, 104, 106, 110, 117, 125, 307}) all.add(new Site(Site.Size.HOUSE, n, false));
        for (Site.Style style : Site.Style.values()) all.add(LayoutTest.site(style.pieces.isEmpty() ? Site.Size.FIELD : Site.Size.HALL, style, style == Site.Style.SWAMP, 302));
        for (Site site : all) {
            Layout l = Layout.of(site);
            Paths p = Paths.of(l);
            double[] s = l.starts.get(0);
            boolean[] go = p.from(p.at(s[0], s[1], s[2]));
            Layout.Gate gate = l.gates.get(0);
            boolean[] back = p.to(p.at(gate.x() + 1.4 * Math.sin(gate.yaw()), gate.y(), gate.z() + 1.4 * Math.cos(gate.yaw())));
            int[] at = IntStream.range(0, go.length).filter(i -> go[i]).toArray();
            IntStream.range(0, 60).parallel().forEach(i -> {
                Random n = new Random(site.number() * 100L + i);
                int from = at[n.nextInt(at.length)];
                Climber c = new Climber(n.nextLong(), new Body().stand(p.x(from), p.y(from), p.z(from), 0), i % 3 == 0);
                climb(l, p, back, c);
            });
        }
    }

    private static void climb(Layout l, Paths p, boolean[] back, Climber c) {
        Ground g = l.ground();
        Body b = c.body;
        boolean roof = l.site.size().roofed();
        double x0 = b.x, x1 = b.x, z0 = b.z, z1 = b.z;
        int since = 0, safe = 0;
        for (int t = 0; t < 60 * 30; t++) {
            c.tick(g);
            if (roof && t % 6 == 0 && b.y > 5.15 && !g.rays.blocked((float) b.x, (float) b.y + 1, (float) b.z, 0, 1, 0, 30, c.feel.ray)) {
                assertTrue(l.copies.stream().anyMatch(o -> o.piece().contains("open") && Math.abs(o.x() - b.x) < 4.3 && Math.abs(o.z() - b.z) < 4.3), () -> l.site + ": on top of the vaults: " + b);
            }
            x0 = Math.min(x0, b.x);
            x1 = Math.max(x1, b.x);
            z0 = Math.min(z0, b.z);
            z1 = Math.max(z1, b.z);
            if (x1 - x0 > 2 || z1 - z0 > 2) {
                x0 = x1 = b.x;
                z0 = z1 = b.z;
                since = t;
            }
            if (!b.ground) continue;
            if (t % 10 == 0) {
                int i = p.at(b.x, b.y, b.z);
                if (i >= 0 && back[i]) safe = t;
            }
            if (t - since < 60 * 12 && t - safe < 60 * 12) continue;
            // they have been here for long: does anybody at all find a way out?
            assertTrue(IntStream.range(0, 200).anyMatch(i -> leaves(g, p, back, b, i)), () -> l.site + ": there is no way out of " + b);
            since = safe = t;
        }
    }

    private static boolean leaves(Ground g, Paths p, boolean[] back, Body from, int seed) {
        Climber c = new Climber(7000 + seed * 31L, from, false);
        for (int t = 0; t < 60 * 25; t++) {
            c.tick(g);
            Body b = c.body;
            if (!b.ground || t % 5 != 0 || (b.x - from.x) * (b.x - from.x) + (b.z - from.z) * (b.z - from.z) < 9) continue;
            int i = p.at(b.x, b.y, b.z);
            if (i >= 0 && back[i]) return true;
        }
        return false;
    }
}
