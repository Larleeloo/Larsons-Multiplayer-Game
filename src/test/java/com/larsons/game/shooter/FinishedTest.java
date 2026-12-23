package com.larsons.game.shooter;

import com.larsons.game.g3d.world.Bvh;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The rooms from the workshop, as a run plays them: whichever gate one comes in by, one gets to the others and to every grave, and never out. */
class FinishedTest {

    private static final List<Site.Size> SIZES = List.of(Site.Size.TOMB, Site.Size.GRAVEYARD);

    @Test
    void eachIsOneRoomWithAGateToEveryNumber() {
        for (Site.Size size : SIZES) {
            Layout first = Layout.of(new Site(size, 0, false));
            int gates = first.gates.size() + 1;
            assertTrue(gates >= 4, size + ": " + gates + " gates");
            for (int i = 0; i < gates; i++) {
                Site s = new Site(size, i, false);
                Layout l = Layout.of(s);
                assertSame(first.ground(), l.ground(), s + " is another room");
                assertSame(Paths.of(first), Paths.of(l), s + " has ways of its own");
                assertEquals(gates - 1, l.gates.size());
                assertEquals(16, l.starts.size());
                assertTrue(Run.fit(l, Paths.of(l)), s + " will not do");
                // the gate one comes in by is none to leave by
                double[] in = l.starts.get(0);
                for (Layout.Gate g : l.gates) assertTrue(Math.hypot(g.x() - in[0], g.z() - in[2]) > 8, s + ": a door right where one comes in");
            }
            Ground g = first.ground();
            double wide = Math.max(g.maxX - g.minX, g.maxZ - g.minZ);
            assertTrue(wide > size.across - 2 && wide < size.across + 30, size + " is " + wide + " m across");
        }
    }

    @Test
    void theDeadGetOutOfTheirGraves() {
        for (Site.Size size : SIZES) {
            Layout l = Layout.of(new Site(size, 0, false));
            Paths p = Paths.of(l);
            double[] s = l.starts.get(0);
            boolean[] go = p.from(p.at(s[0], s[1], s[2]));
            int out = 0;
            for (double[] g : l.graves) {
                boolean one = false;
                for (int side = -1; side <= 1; side += 2) {
                    double yaw = g[3] + side * Math.PI / 2;
                    int at = p.at(g[0] + Monster.BESIDE * StrictMath.sin(yaw), g[1], g[2] + Monster.BESIDE * StrictMath.cos(yaw));
                    if (at >= 0 && go[at] && Math.abs(p.y(at) - g[1]) < 0.5) one = true;
                }
                if (one) out++;
            }
            assertTrue(l.graves.size() >= 20 && out >= l.graves.size() * 0.9, size + ": one gets out of " + out + " of " + l.graves.size() + " graves");
        }
    }

    @Test
    void nobodyGetsOutOfTheRoom() {
        for (Site.Size size : SIZES) {
            Layout l = Layout.of(new Site(size, 0, false));
            Ground g = l.ground();
            Random n = new Random(4);
            Keys k = new Keys();
            Ground.Feel feel = new Ground.Feel();
            for (int i = 0; i < 24; i++) {
                double[] s = l.starts.get(i % l.starts.size());
                Body b = new Body();
                b.stand(s[0], s[1], s[2], s[3]);
                // run about for a minute, jumping and dashing at whatever is in the way
                double turn = 0;
                for (int t = 0; t < 60 * Motion.RATE; t++) {
                    if (t % 40 == 0) turn = n.nextDouble() < 0.3 ? n.nextGaussian() * 1.4 : n.nextGaussian() * 0.3;
                    k.yaw = (float) (b.yaw + turn / 20);
                    k.ahead = 1;
                    k.side = 0;
                    k.buttons = n.nextInt(12) == 0 ? Keys.JUMP : n.nextInt(40) == 0 ? Keys.CROUCH : Keys.SPRINT;
                    Motion.step(g, feel, b, k, null);
                    assertTrue(b.y > -6 && b.x > g.minX - 0.5 && b.x < g.maxX + 0.5 && b.z > g.minZ - 0.5 && b.z < g.maxZ + 0.5, size + ": out at " + b.x + ", " + b.y + ", " + b.z);
                }
                Bvh.Hit h = new Bvh.Hit();
                assertTrue(g.rays.hit((float) b.x, (float) b.y + 1, (float) b.z, 0, -1, 0, 20, h), size + ": nothing under them at " + b.x + ", " + b.y + ", " + b.z);
            }
        }
    }
}
