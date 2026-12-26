package com.larsons.game.mp;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Site;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The speed test's way through those of its rooms that are put together out of pieces. */
class TestWayTest {

    @Test
    void itIsLongEnoughAndGoesThroughNothing() {
        for (TestRoomScreen.Place p : TestRoomScreen.Place.values()) {
            if (p.site.size() == Site.Size.TOMB || p.site.size() == Site.Size.GRAVEYARD) continue;
            Layout room = Layout.of(p.site);
            TestWay way = new TestWay(room, p.first, p.to);
            Bvh rays = room.ground().rays;
            Bvh.Hit hit = new Bvh.Hit();
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4;
                assertFalse(rays.blocked((float) way.stand[0], (float) way.stand[1] - 0.6f, (float) way.stand[2], (float) Math.sin(a), 0, (float) Math.cos(a), 0.4f, hit), p + ": there is no room to stand at first");
            }
            Camera c = new Camera();
            double far = 0, x = 0, y = 0, z = 0;
            for (int i = 0; i <= 500; i++) {
                way.tour.at(i / 500.0, c);
                String at = p + " at " + (float) c.x + " " + (float) c.y + " " + (float) c.z;
                double l = Math.hypot(c.x - x, c.z - z);
                if (i > 0) {
                    far += l;
                    assertFalse(rays.blocked((float) x, (float) y, (float) z, (float) (c.x - x), (float) (c.y - y), (float) (c.z - z), 1, hit), at + " it goes through something");
                }
                for (int k = 0; k < 8; k++) {
                    double a = k * Math.PI / 4;
                    assertFalse(rays.blocked((float) c.x, (float) c.y, (float) c.z, (float) Math.sin(a), 0, (float) Math.cos(a), 0.2f, hit), at + " something is right beside it");
                }
                assertTrue(rays.hit((float) c.x, (float) c.y, (float) c.z, 0, -1, 0, 2.1f, hit) && hit.t > 1.1, at + " it is " + hit.t + " above what one stands on");
                x = c.x;
                y = c.y;
                z = c.z;
            }
            assertTrue(far > 36 && far < TestWay.FAR + 2, p + ": " + far + " m");
            if (p.to != null) assertTrue(Math.hypot(x - p.to[0], z - p.to[1]) < 12, p + " it does not come to where it should");
        }
    }
}
