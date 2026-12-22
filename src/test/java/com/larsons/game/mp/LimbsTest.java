package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.Skeleton;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The bones the looter-shooter turns by hand: that they end where they are put, on both of the arcade's bodies. */
class LimbsTest {

    private record One(String name, Skeleton sk, Limbs limbs, float[] pose) {}

    private static List<One> bodies(String clip) throws IOException {
        java.util.ArrayList<One> out = new java.util.ArrayList<>();
        for (String s : List.of("masculine", "feminine")) {
            Gltf g = Gltf.load(Path.of("assets/models/lobby_" + s + ".glb"));
            Skeleton sk = new Skeleton(g, 0);
            float[] pose = sk.newPose();
            Gltf.Animation a = g.animations.stream().filter(n -> n.name.equals(clip)).findFirst().orElseThrow();
            Clip.of(g, a, sk).sample(0.3f, true, pose);
            Limbs l = new Limbs(sk);
            assertTrue(l.able(), s + " has every bone it takes");
            l.take(pose);
            out.add(new One(s, sk, l, pose));
        }
        return out;
    }

    /** That where it says the bones are is where they are drawn. */
    private static void same(One o, String when) {
        float[] world = new float[o.sk.size() * 16];
        o.sk.skin(o.pose, world, new float[world.length]);
        for (int b : new int[]{o.limbs.hips, o.limbs.spine[2], o.limbs.head, o.limbs.hand[0], o.limbs.hand[1], o.limbs.foot[0], o.limbs.toes[1]}) {
            assertEquals(world[b * 16 + 12], o.limbs.x(b), 1e-4, when + ", " + o.name + ", " + o.sk.name(b));
            assertEquals(world[b * 16 + 13], o.limbs.y(b), 1e-4, when + ", " + o.name + ", " + o.sk.name(b));
            assertEquals(world[b * 16 + 14], o.limbs.z(b), 1e-4, when + ", " + o.name + ", " + o.sk.name(b));
        }
    }

    @Test
    void everyBoneIsWhereItIsDrawn() throws IOException {
        for (One o : bodies("sprint")) {
            same(o, "as the clip has it");
            Limbs l = o.limbs;
            l.move(l.hips, 0.1, -0.2, 0.05);
            l.turn(l.spine[0], 1, 0, 0, 0.4);
            l.turn(l.neck, 0, 1, 0, -0.5);
            l.turn(l.thigh[1], 0, 0, 1, 0.3);
            same(o, "bent and moved");
        }
    }

    @Test
    void handsAndFeetGoWhereTheyArePut() throws IOException {
        Random r = new Random(5);
        double[] q = new double[4];
        for (One o : bodies("idle")) {
            Limbs l = o.limbs;
            for (int n = 0; n < 200; n++) {
                int side = n % 2, sign = side == Limbs.LEFT ? 1 : -1;
                // a wrist somewhere in front and within reach, the elbow down and out
                double ax = sign * (r.nextDouble() * 0.3 - 0.2), ay = r.nextDouble() * 0.5 - 0.3, az = 0.15 + r.nextDouble() * 0.2;
                double far = l.length(l.arm[side], l.fore[side], l.hand[side]) * (0.4 + 0.55 * r.nextDouble()) / Math.sqrt(ax * ax + ay * ay + az * az);
                double x = l.x(l.arm[side]) + ax * far, y = l.y(l.arm[side]) + ay * far, z = l.z(l.arm[side]) + az * far;
                l.reach(side, x, y, z, sign * 0.5, -1, -0.2);
                assertEquals(x, l.x(l.hand[side]), 0.002, o.name + "'s wrist, " + n);
                assertEquals(y, l.y(l.hand[side]), 0.002, o.name + "'s wrist, " + n);
                assertEquals(z, l.z(l.hand[side]), 0.002, o.name + "'s wrist, " + n);
                double mid = (l.y(l.arm[side]) + l.y(l.hand[side])) / 2;
                assertTrue(l.y(l.fore[side]) < mid + 0.01, o.name + "'s elbow hangs down, " + n);
                // the hand any way at all
                double[] to = Limbs.then(Limbs.about(0, 1, 0, r.nextDouble() * 2 - 1), Limbs.about(1, 0, 0, r.nextDouble() * 2 - 1));
                l.hold(side, to, 0.5);
                l.turn(l.hand[side], q);
                double dot = Math.abs(q[0] * to[0] + q[1] * to[1] + q[2] * to[2] + q[3] * to[3]);
                assertEquals(1, dot, 1e-5, o.name + "'s hand is turned as it was asked, " + n);
                assertEquals(x, l.x(l.hand[side]), 0.003, "and is still where it was put");
                // an ankle, the knee ahead
                double fx = l.x(l.thigh[side]) + r.nextDouble() * 0.2 - 0.1, fy = l.y(l.thigh[side]) - 0.45 - r.nextDouble() * 0.3, fz = l.z(l.thigh[side]) + r.nextDouble() * 0.4 - 0.2;
                l.step(side, fx, fy, fz, 0, 0.1, 1);
                assertEquals(fx, l.x(l.foot[side]), 0.002, o.name + "'s ankle, " + n);
                assertEquals(fy, l.y(l.foot[side]), 0.002, o.name + "'s ankle, " + n);
                assertEquals(fz, l.z(l.foot[side]), 0.002, o.name + "'s ankle, " + n);
                assertTrue(l.z(l.shin[side]) > (l.z(l.thigh[side]) + l.z(l.foot[side])) / 2 - 0.01, o.name + "'s knee is ahead, " + n);
            }
            same(o, "after all that");
        }
    }

    @Test
    void whatIsTooFarIsReachedFor() throws IOException {
        for (One o : bodies("idle")) {
            Limbs l = o.limbs;
            double[] at = l.at(l.arm[1], new double[3]);
            double longest = l.length(l.arm[1], l.fore[1], l.hand[1]);
            l.reach(1, at[0], at[1], at[2] + 5, 0, -1, 0);
            assertEquals(at[2] + longest, l.z(l.hand[1]), 0.01, o.name + "'s arm is stretched out");
            assertEquals(at[1], l.y(l.hand[1]), 0.01);
            l.reach(1, at[0], at[1], at[2] + 0.02, 0, -1, 0);
            assertTrue(Double.isFinite(l.z(l.hand[1])), "and close to the shoulder it only folds");
            same(o, "after reaching");
        }
    }
}
