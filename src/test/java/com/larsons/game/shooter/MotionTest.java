package com.larsons.game.shooter;

import com.larsons.game.net.Wire;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static com.larsons.game.shooter.Course.keys;
import static org.junit.jupiter.api.Assertions.*;

/** The shooter's moves, each as its rules say, in the yard behind the gatehouse. */
class MotionTest {

    private static final double EAST = Math.PI / 2, WEST = -Math.PI / 2, SOUTH = Math.PI;
    /** What the gun everyone is given leaves of their speed; and a heavier one. */
    private static final double LIGHT = Gun.BASIC.speed();
    private static final Gun HEAVY = Gun.even(Gun.Kind.SHOTGUN, 0.3);

    @Test
    void oneRunsAndSprintsAtTheirSpeedsLessWhatTheGunWeighs() {
        Course c = new Course(0, 0, EAST).run(60, 0, 1, EAST, 0);
        assertEquals(Motion.RUN * LIGHT, c.body.speed(), 0.01);
        c.run(60, 0, 1, EAST, Keys.SPRINT);
        assertEquals(Motion.SPRINT * LIGHT, c.body.speed(), 0.01);
        c = new Course(0, 0, EAST).with(HEAVY).run(90, 0, 1, EAST, Keys.SPRINT);
        assertEquals(Motion.SPRINT * (1 - 0.02 * HEAVY.weight), c.body.speed(), 0.01, "two hundredths slower for each point of weight");
        assertTrue(HEAVY.speed() < LIGHT - 0.04);
        // back and to the side there is no sprinting
        c = new Course(0, 0, 0).run(60, 0, -1, 0, Keys.SPRINT);
        assertEquals(Motion.RUN * LIGHT * Motion.BACK, c.body.speed(), 0.01);
        assertTrue(c.body.z < -2);
    }

    @Test
    void stairsAreRunUpWithoutAJolt() {
        Course c = new Course(0, 7, 0).run(75, 0, 1, 0, Keys.SPRINT);
        assertEquals(2.7, c.body.y, 1e-6);
        assertTrue(c.leap < 0.2, "rose " + c.leap + " m in one tick");
        assertEquals(Motion.SPRINT * LIGHT, c.body.speed(), 0.01, "stairs do not slow anyone");
        c = new Course(0, 16, SOUTH).run(90, 0, 1, SOUTH, Keys.SPRINT);
        assertEquals(0, c.body.y, 1e-6);
        assertTrue(c.body.ground);
    }

    @Test
    void slopesAreWalkedUpToFiftyDegrees() {
        double[] degrees = {15, 25, 35, 45, 55};
        for (int i = 0; i < degrees.length; i++) {
            double run = 3 / Math.tan(Math.toRadians(degrees[i])), z = -11 + i * 4.4 + 1.7;
            Course c = new Course(-28 + run + 0.8, z, WEST).run(200, 0, 1, WEST, 0);
            if (degrees[i] < 50) assertTrue(c.highest > 2.99, degrees[i] + " degrees: only " + c.highest + " m up");
            else assertTrue(c.highest < 0.3, "went " + c.highest + " m up a slope of " + degrees[i] + " degrees");
        }
        // ... and jumping up a steep one does not help
        double run = 3 / Math.tan(Math.toRadians(55)), z = -11 + 4 * 4.4 + 1.7;
        Course c = new Course(-28 + run + 0.4, z, WEST);
        for (int i = 0; i < 300; i++) {
            Motion.step(c.ground, c.feel, c.body, keys(0, 0.3, WEST, 0), null);
            assertTrue(c.body.y < 0.3 || c.body.climb > 0, "crept up to " + c.body);
        }
    }

    @Test
    void aJumpIsAMetreHighAtMostAndCanBeAskedForALittleEarlyOrLate() {
        Course c = new Course(0, 0, 0).run(40, t -> keys(0, 0, 0, t == 0 ? Keys.JUMP : 0));
        assertEquals(0.75, c.highest, 0.05);
        assertTrue(c.body.ground);
        // early: a moment before landing
        c = new Course(0, 0, 0).run(1, 0, 0, 0, Keys.JUMP);
        c.body.dashes = 0;
        while (c.body.vy > 0 || c.body.y > 0.35) c.run(1, 0, 0, 0, 0);
        c.run(1, 0, 0, 0, Keys.JUMP);
        assertFalse(c.body.ground);
        double low = c.body.y;
        c.run(10, 0, 0, 0, 0);
        assertTrue(c.body.vy > 0 && c.body.y > 0 && low < 0.35, "the early jump was forgotten: " + c.body);
        // late: walked off an edge a moment ago
        c = new Course(0, 18, 0);
        while (c.body.ground) c.run(1, 0, 1, 0, 0);
        c.run(3, 0, 1, 0, 0);
        c.run(1, 0, 1, 0, Keys.JUMP);
        assertTrue(c.body.vy > 5 && c.body.dash == 0, "a late jump: " + c.body);
    }

    @Test
    void aDashIsFiveMetresAnyWayOnceUntilOneLands() {
        for (double[] way : new double[][]{{0, 1}, {1, 0}, {0, -1}, {-0.7, 0.7}, {0, 0}}) {
            Course c = new Course(0, 0, 0.4).run(12, t -> keys(0, 0, 0.4, t == 0 ? Keys.JUMP : 0));
            double x = c.body.x, y = c.body.y, z = c.body.z;
            c.run(Motion.DASH, t -> keys(way[0], way[1], 0.4, t == 0 ? Keys.JUMP : 0));
            double dx = c.body.x - x, dz = c.body.z - z;
            assertEquals(5, Math.hypot(dx, dz), 0.01);
            assertEquals(y, c.body.y, 1e-6, "a dash keeps its height");
            // the way it was asked for; straight ahead when none was
            double side = way[0], ahead = way[0] == 0 && way[1] == 0 ? 1 : way[1], l = Math.hypot(side, ahead);
            double wx = (Math.sin(0.4) * ahead - Math.cos(0.4) * side) / l, wz = (Math.cos(0.4) * ahead + Math.sin(0.4) * side) / l;
            assertEquals(1, (dx * wx + dz * wz) / 5, 1e-3);
            // no second one in the air
            c.run(1, 0, 0, 0.4, 0).run(1, 0, 1, 0.4, Keys.JUMP);
            assertEquals(0, c.body.dash);
            while (!c.body.ground) c.run(1, 0, 0, 0.4, 0);
            assertEquals(Motion.DASHES, c.body.dashes);
        }
    }

    @Test
    void theCoursesGapsAreCrossedAsItsSignsSay() {
        // sprint and jump; sprint, jump, dash at the end
        Course c = new Course(0, 15, 0).run(90, t -> keys(0, 1, 0, Keys.SPRINT | (t == 34 ? Keys.JUMP : 0)));
        assertTrue(c.body.y > 2.6 && c.body.z > 22.5, "the first gap: " + c.body);
        c = new Course(0, 23, 0).run(100, t -> keys(0, 1, 0, Keys.SPRINT | (t == 40 || t == 60 ? Keys.JUMP : 0)));
        assertTrue(c.body.y > 2.6 && c.body.z > 33.5, "the second gap: " + c.body);
        c = new Course(0, 34, 0).run(125, t -> keys(0, 1, 0, Keys.SPRINT | (t == 42 || t == 66 ? Keys.JUMP : 0)));
        assertTrue(c.body.y > 2.6 && c.body.z > 46.5, "the third gap: " + c.body);
        // the second one without a dash ends below
        c = new Course(0, 23, 0).run(140, t -> keys(0, 1, 0, Keys.SPRINT | (t == 40 ? Keys.JUMP : 0)));
        assertTrue(c.body.y < 1, "got across without a dash: " + c.body);
    }

    @Test
    void oneClimbsWhatIsNoHigherThanTheRulesSay() {
        double[] high = {0.7, 1, 1.4, 1.8, 2.2, 2.6};
        for (int i = 0; i < high.length; i++) {
            Course c = new Course(11.5, -7.5 + i * 4, EAST).run(75, t -> keys(0, 1, EAST, t == 14 ? Keys.JUMP : 0));
            if (high[i] <= Motion.CLIMB) assertEquals(high[i], c.body.y, 0.02, "a ledge of " + high[i] + " m");
            else assertTrue(c.highest < 1, "climbed " + high[i] + " m");
        }
        // not without asking, and not backwards
        Course c = new Course(11.5, -3.5, EAST).run(60, 0, 1, EAST, 0);
        assertEquals(0, c.body.y, 1e-9);
        assertEquals(13 - Motion.WIDE, c.body.x, 0.002);
        c.run(40, t -> keys(0, -1, EAST, t == 0 ? Keys.JUMP : 0));
        assertEquals(0, c.body.y, 1e-9);
        // a jump first does not reach any higher: it counts from where one stood
        c = new Course(11.6, 12.5, EAST).run(60, t -> keys(0, 1, EAST, t == 5 || t == 18 ? Keys.JUMP : 0));
        assertTrue(c.highest < 1.1, "climbed 2.6 m by jumping: " + c.highest);
    }

    @Test
    void aSlideKeepsItsSpeedForASecondAndGoesUnderABeam() {
        double yaw = Math.PI / 4;
        Course c = new Course(-9, -9, yaw).run(40, 0, 1, yaw, Keys.SPRINT);
        double fast = c.body.speed();
        c.run(50, 0, 1, yaw, Keys.SPRINT | Keys.CROUCH);
        assertTrue(c.body.slide > 0 && c.body.crouching);
        assertEquals(fast, c.body.speed(), 0.05);
        c.run(60, 0, 1, yaw, Keys.SPRINT | Keys.CROUCH);
        assertEquals(0, c.body.slide);
        assertTrue(c.body.speed() <= Motion.CREEP + 0.01, "still at " + c.body.speed());
        // the three beams of the course: under them all in one slide off the slope
        c = new Course(0, -13, SOUTH).run(210, t -> keys(0, 1, SOUTH, t > 18 ? Keys.SPRINT | Keys.CROUCH : Keys.SPRINT));
        assertTrue(c.body.z < -41, "stopped at " + c.body);
        // upright one does not fit
        c = new Course(0, -29.4, SOUTH).run(120, 0, 1, SOUTH, 0);
        assertEquals(-31 + 0.25 + Motion.WIDE, c.body.z, 0.12);
        // and one does not stand up under a beam
        c = new Course(0, -31, SOUTH);
        c.body.stand(0, 0, -31, SOUTH);
        c.body.crouching = true;
        c.run(20, 0, 0, SOUTH, 0);
        assertTrue(c.body.crouching);
        c.run(60, 0, 1, SOUTH, 0);
        assertFalse(c.body.crouching);
    }

    @Test
    void slidingDownhillGathersSpeed() {
        Course c = new Course(0, -13, SOUTH).run(30, 0, 1, SOUTH, Keys.SPRINT);
        double fast = c.body.speed();
        c.run(60, 0, 1, SOUTH, Keys.SPRINT | Keys.CROUCH);
        assertTrue(c.body.speed() > fast + 2 && c.body.speed() <= Motion.SLIDE_MOST + 1e-6, "from " + fast + " to " + c.body.speed());
    }

    @Test
    void theUpperEdgeOfSomethingUprightIsNoSlope() {
        // a floor, and a sheet that stands five centimetres out of it from side to side
        float[] places = {-20, 0, -20, 20, 0, -20, 20, 0, 20, -20, 0, 20, -20, -1, 0, 20, -1, 0, 20, 0.05f, 0, -20, 0.05f, 0};
        Ground g = new Ground(List.of(new Ground.Part("floor", Ground.Kind.EARTH, places, new float[places.length], new int[]{0, 2, 1, 0, 3, 2, 4, 5, 6, 4, 6, 7})));
        for (double yaw : new double[]{0, 0.5, -1.2, SOUTH, 2}) {
            for (int crouch : new int[]{0, Keys.CROUCH}) {
                Course c = new Course(g, -4.5 * Math.sin(yaw), -4.5 * Math.cos(yaw), yaw).run(40, 0, 1, yaw, Keys.SPRINT);
                double fast = c.body.speed();
                for (int i = 0; i < 50; i++) {
                    c.run(1, 0, 1, yaw, Keys.SPRINT | crouch);
                    assertTrue(c.body.speed() > fast - 0.4, "along " + yaw + ", tick " + i + ": " + c.body);
                }
                assertEquals(crouch != 0, c.body.slide > 0);
                assertTrue(c.body.x * Math.sin(yaw) + c.body.z * Math.cos(yaw) > 1.5, "over it: " + c.body);
                assertEquals(0.05, c.highest, 0.01);
            }
        }
    }

    @Test
    void mudTakesAThirdOfTheSpeedAndStopsASlide() {
        Course c = new Course(-20, -23, SOUTH).run(60, 0, 1, SOUTH, 0);
        assertEquals(Motion.RUN * LIGHT * 2 / 3, c.body.speed(), 0.01);
        c.run(40, 0, 1, SOUTH, Keys.SPRINT);
        c.run(5, 0, 1, SOUTH, Keys.SPRINT | Keys.CROUCH);
        assertEquals(0, c.body.slide);
    }

    @Test
    void aimingSlowsAndTakesLongerWithAHeavyGun() {
        for (Gun g : new Gun[]{Gun.BASIC, HEAVY}) {
            Course c = new Course(0, 0, 0).with(g);
            int ticks = 0;
            while (c.body.raised < 255) {
                c.run(1, 0, 1, 0, Keys.AIM | Keys.SPRINT);
                assertTrue(++ticks < 200);
            }
            assertEquals(g.raise(), ticks / 60.0, 0.05, g.name());
            assertFalse(c.body.sprinting);
            c.run(20, 0, 1, 0, Keys.AIM | Keys.SPRINT);
            assertEquals(Motion.RUN * g.speed() * 0.6, c.body.speed(), 0.01);
        }
        assertTrue(HEAVY.raise() > Gun.BASIC.raise() + 0.2);
    }

    @Test
    void aGunIsReloadedWhenItIsEmptyAndAmmoLeavesThePocketThen() {
        Gun g = Gun.BASIC;
        Course c = new Course(0, 0, 0);
        assertEquals(Hands.START, c.body.ammo[0]);
        int ticks = (int) Math.ceil(g.magazine * 60 / g.rate) - 1;
        c.run(ticks, 0, 0, 0, Keys.FIRE);
        assertEquals(g.magazine, c.body.shots, "the button held: as fast as it goes");
        assertEquals(0, c.body.loaded[0]);
        assertEquals(Hands.START, c.body.ammo[0]);
        c.run(g.reloads() + 22, 0, 0, 0, 0);
        assertEquals(g.magazine, c.body.loaded[0], "nobody has to ask for it");
        assertEquals(Hands.START - g.magazine * g.kind.ammo, c.body.ammo[0]);
        // asked for earlier: only what is missing. A shot breaks it off, as long as there is one
        c.run(1, 0, 0, 0, Keys.FIRE).run(20, 0, 0, 0, 0).run(5, 0, 0, 0, Keys.RELOAD);
        assertTrue(c.body.reload > 0 && c.body.loaded[0] == g.magazine - 1);
        c.run(1, 0, 0, 0, Keys.FIRE);
        assertEquals(0, c.body.reload);
        c.run(20, 0, 0, 0, 0);
        int ammo = c.body.ammo[0], left = c.body.loaded[0];
        c.run(1, 0, 0, 0, Keys.RELOAD).run(g.reloads(), 0, 0, 0, 0);
        assertEquals(ammo - (g.magazine - left) * g.kind.ammo, c.body.ammo[0]);
        assertEquals(g.magazine, c.body.loaded[0]);
    }

    @Test
    void whoeverHasNoAmmoLeftFindsAFewShotsMore() {
        Course c = new Course(0, 0, 0);
        c.body.ammo[0] = 0;
        c.body.loaded[0] = 0;
        c.run(60, 0, 0, 0, 0);
        assertEquals(5, c.body.ammo[0], "five a second");
        c.run(60 * 40, 0, 0, 0, 0);
        assertEquals(1, c.body.loaded[0], "in the gun as soon as it was enough for a shot");
        assertEquals(Hands.CREEPS_UNDER, c.body.ammo[0], "and no more than that");
        c.run(1, 0, 0, 0, Keys.RELOAD).run(Gun.BASIC.reloads(), 0, 0, 0, 0);
        assertEquals(Gun.BASIC.magazine, c.body.loaded[0]);
    }

    @Test
    void oneOfThreeGunsIsInHandAndChangingTakesAMoment() {
        Course c = new Course(0, 0, 0);
        c.body.guns[2] = HEAVY;
        c.body.loaded[2] = HEAVY.magazine;
        c.run(3, t -> {
            Keys k = keys(0, 0, 0, Keys.FIRE);
            k.gun = 1;
            return k;
        });
        assertEquals(0, c.body.gun, "there is nothing in the second place");
        int shots = c.body.shots;
        int[] took = {0};
        while (c.body.shots == shots) {
            c.run(1, t -> {
                Keys k = keys(0, 0, 0, Keys.FIRE);
                k.gun = 2;
                return k;
            });
            assertTrue(++took[0] < 200);
        }
        assertEquals(HEAVY.change() + 1, took[0], 1);
        assertEquals(HEAVY.magazine - 1, c.body.loaded[2]);
    }

    @Test
    void aShoveComesEveryThreeSecondsAndHoldsUpAReload() {
        Course c = new Course(0, 0, 0);
        int shoves = 0;
        for (int t = 0; t < 400; t++) {
            int was = c.body.shove;
            c.run(1, 0, 0, 0, t % 2 == 0 ? Keys.SHOVE : 0);
            if (c.body.shove > was) shoves++;
        }
        assertEquals(3, shoves);
        c.run(200, 0, 0, 0, 0).run(1, 0, 0, 0, Keys.FIRE).run(20, 0, 0, 0, 0).run(1, 0, 0, 0, Keys.RELOAD).run(10, 0, 0, 0, 0);
        int left = c.body.reload;
        c.run(1, 0, 0, 0, Keys.SHOVE).run(Hands.SHOVE_TAKES - 1, 0, 0, 0, 0);
        assertEquals(left, c.body.reload, 1);
        c.run(left + 2, 0, 0, 0, 0);
        assertEquals(Gun.BASIC.magazine, c.body.loaded[0]);
    }

    @Test
    void aShotGoesAstrayTheSameWayForWhoeverWorksItOut() {
        for (Gun g : new Gun[]{Gun.BASIC, HEAVY}) {
            Course c = new Course(0, 0, 0).with(g);
            double[] a = new double[3], b = new double[3];
            double most = Math.toRadians(g.spread), far = 0, aimed = 0;
            for (int shot = 0; shot < 300; shot++) {
                c.body.shots = shot;
                c.body.raised = 0;
                for (int p = 0; p < g.kind.pellets; p++) {
                    Hands.way(c.body, p, a);
                    Hands.way(new Body(c.body), p, b);
                    assertArrayEquals(a, b);
                    far = Math.max(far, Math.acos(Math.min(1, a[2])));
                }
                c.body.raised = 255;
                for (int p = 0; p < g.kind.pellets; p++) {
                    Hands.way(c.body, p, a);
                    aimed = Math.max(aimed, Math.acos(Math.min(1, a[2])));
                }
            }
            assertTrue(far <= most * 1.001 && far > most * 0.95, Math.toDegrees(far) + " of " + g.spread);
            // over the sights a single shot strays less; a charge of shot spreads as it does
            assertEquals(g.kind.pellets > 1 ? 1 : 0.6, aimed / most, 0.05);
        }
    }

    @Test
    void nobodyDashesThroughAWall() {
        for (int i = 0; i < 60; i++) {
            // the house's side wall, 30 cm thick, from every distance
            Course c = new Course(12 + i * 0.05, 26, EAST).run(8, t -> keys(0, 0, EAST, t == 0 ? Keys.JUMP : 0));
            c.run(20, t -> keys(0, 1, EAST, t == 0 ? Keys.JUMP : 0));
            assertTrue(c.body.x <= 16 - Motion.WIDE + 0.02, "from " + (12 + i * 0.05) + " to " + c.body);
        }
    }

    /** A floor and blocks on it: least x, y and z, most x, y and z of each. */
    private static Ground blocks(double[]... all) {
        Maker m = new Maker();
        m.flat(-9, 0, -9, -9, 0, 9, 9, 0, 9, 9, 0, -9);
        for (double[] b : all) m.block(b[0], b[1], b[2], b[3], b[4], b[5], true);
        return new Ground(List.of(m.part("blocks", Ground.Kind.STONE)));
    }

    @Test
    void aNarrowGapIsSqueezedThrough() {
        // half as wide as the shoulders
        Ground g = blocks(new double[]{-3, 0, 1, -0.15, 4, 1.4}, new double[]{0.15, 0, 1, 3, 4, 1.4});
        Course c = new Course(g, 0.03, 0, 0).run(30, 0, 1, 0, 0);
        assertEquals(0.75, c.body.z, 0.04);
        c.run(60, 0, 1, 0, 0);
        assertTrue(c.body.z > 2, "held up at " + c.body);
        // but not one through which nobody fits, nor is a wall one
        for (double gap : new double[]{0.08, 0}) {
            c = new Course(blocks(new double[]{-3, 0, 1, -gap, 4, 1.4}, new double[]{gap, 0, 1, 3, 4, 1.4}), 0, 0, 0).run(400, 0, 1, 0, 0);
            assertTrue(c.body.z < 0.72, "through " + gap + " to " + c.body);
        }
    }

    @Test
    void whoeverFellInBehindSomethingClimbsOutOverIt() {
        // a corner of two walls, and a box with a pointed lid that stands off both by less than anybody is wide
        Maker m = new Maker();
        m.flat(-9, 0, -9, -9, 0, 9, 9, 0, 9, 9, 0, -9);
        m.block(-1, 0, -9, 0, 5, 9, true);
        m.block(-9, 0, -1, 9, 5, 0, true);
        double a = 0.45, b = 2.2, mid = (a + b) / 2;
        m.block(a, 0, a, b, 1.5, b, true);
        double[][] at = {{a, a}, {a, b}, {b, b}, {b, a}};
        for (int i = 0; i < 4; i++) m.flat(at[i][0], 1.5, at[i][1], mid, 2.6, mid, at[(i + 1) % 4][0], 1.5, at[(i + 1) % 4][1]);
        Ground g = new Ground(List.of(m.part("corner", Ground.Kind.STONE)));
        for (double yaw : new double[]{0.6, 0.785, 1}) {
            Course c = new Course(g, 0.3, 0.3, yaw);
            c.run(300, t -> keys(0, 1, yaw, t % 60 < 4 ? Keys.JUMP : 0));
            assertTrue(c.body.x > 1.5 || c.body.z > 1.5, "still in the corner: " + c.body);
        }
    }

    @Test
    void theSameKeysLeadToTheSameBitsAndABodySurvivesAPacket() {
        Course a = new Course(3, -2, 0).with(HEAVY), b = new Course(new Grounds().ground(), 3, -2, 0).with(HEAVY);
        a.body.guns[1] = b.body.guns[1] = Gun.BASIC;
        Random n = new Random(5);
        Keys[] all = new Keys[4000];
        double yaw = 0, side = 0, ahead = 1;
        for (int t = 0; t < all.length; t++) {
            if (t % 40 == 0) {
                yaw = n.nextDouble() * 6;
                side = n.nextDouble() * 2 - 1;
                ahead = n.nextInt(4) == 0 ? -1 : 1;
            }
            all[t] = keys(side, ahead, yaw, n.nextInt(12) == 0 ? n.nextInt(256) : Keys.SPRINT | (t / 90 % 2) * Keys.CROUCH);
            all[t].gun = t / 400 % 3;
            // (and now and then something out of their pockets)
            if (n.nextInt(9) == 0) all[t].ask = 1 + n.nextInt(60);
        }
        for (Body o : new Body[]{a.body, b.body}) {
            for (int i = 0; i < Item.KINDS && i < Hands.SLOTS - 1; i++) o.bag[i] = Slot.of(Item.of(i * 5 % Item.KINDS), Item.STACK);
            o.bag[Hands.SLOTS - 1] = Slot.of(HEAVY, 3, Ammo.ICE);
            java.util.Arrays.fill(o.ammo, 250);
        }
        Body copy = b.body;
        for (Keys k : all) {
            Motion.step(a.ground, a.feel, a.body, k, null);
            Motion.step(b.ground, b.feel, copy, k, null);
            Wire.Writer w = new Wire.Writer();
            copy.write(w, n.nextInt(5) == 0);
            Body read = Body.read(new Wire.Reader(w.toBytes()), copy);
            assertTrue(copy.same(read));
            copy = read;            // (every tick through a packet: nothing that matters is left behind)
            assertEquals(a.body.x, copy.x);
            assertEquals(a.body.y, copy.y);
            assertEquals(a.body.z, copy.z);
            assertEquals(a.body.vx, copy.vx);
            assertTrue(a.body.same(copy));
        }
        assertTrue(a.body.distance(new Course(3, -2, 0).body) > 1);
    }

    @Test
    void wanderersNeverFallOutNorStayStuck() {
        Site.Size[] sizes = {Site.Size.HOUSE, Site.Size.HOUSE, Site.Size.HALL, Site.Size.HALL, Site.Size.FIELD, Site.Size.FIELD, Site.Size.STADIUM, Site.Size.FIVE, Site.Size.GATEHOUSE,
                Site.Size.TOMB, Site.Size.GRAVEYARD};
        for (int i = 0; i < sizes.length; i++) {
            Layout l = Layout.of(sizes[i] == Site.Size.GATEHOUSE ? Site.GATEHOUSE : new Site(sizes[i], 400 + i, i % 2 == 1));
            // (from anywhere one gets to)
            Paths p = Paths.of(l);
            double[] s = l.starts.get(0);
            boolean[] in = p.from(p.at(s[0], s[1], s[2]));
            Random n = new Random(i);
            for (int r = 0; r < 25; r++) {
                int from;
                do from = n.nextInt(p.count()); while (!in[from]);
                wander(l, p.x(from), p.y(from), p.z(from), new Random(i * 1000L + r));
            }
        }
    }

    /** Whether what is over (x, y, z) shows its back to it. (Right along the edge between two triangles a ray can slip through both of them: one beside it does not.) */
    private static boolean inside(Ground g, double x, double y, double z, com.larsons.game.g3d.world.Bvh.Hit h) {
        return g.rays.hit((float) x, (float) y, (float) z, 0, 1, 0, 100, h) && h.back;
    }

    private static void wander(Layout l, double x, double y, double z, Random n) {
        Ground g = l.ground();
        Course c = new Course(g, x, z, 0);
        c.body.stand(x, y, z, 0);
        double yaw = 0, side = 0, ahead = 1, x0 = 0, x1 = 0, z0 = 0, z1 = 0;
        int hold = 0, buttons = 0;
        com.larsons.game.g3d.world.Bvh.Hit h = new com.larsons.game.g3d.world.Bvh.Hit();
        Body b = c.body;
        for (int t = 0; t < 1800; t++) {
            if (--hold < 0) {
                hold = 10 + n.nextInt(120);
                yaw = n.nextDouble() * 6.28;
                side = n.nextInt(3) == 0 ? n.nextDouble() * 2 - 1 : 0;
                ahead = n.nextInt(6) == 0 ? -1 : 1;
                buttons = n.nextInt(2) * Keys.SPRINT | (n.nextInt(4) == 0 ? Keys.CROUCH : 0);
            }
            Motion.step(g, c.feel, b, keys(side, ahead, yaw, buttons | (n.nextInt(25) == 0 ? Keys.JUMP : 0)), null);
            assertTrue(b.y > g.lowest && b.x > g.minX && b.x < g.maxX && b.z > g.minZ && b.z < g.maxZ, () -> l.site + ": out of the room: " + b);
            // whatever is overhead is seen from below: one is inside of nothing (under the eaves of a finished room there is only what one walks on)
            if (b.climb == 0 && !l.site.size().finished()) assertFalse(inside(g, b.x, b.y + 0.6, b.z, h) && inside(g, b.x + 0.01, b.y + 0.6, b.z + 0.007, h), () -> l.site + ": inside something: " + b);
            if (t % 600 == 0) {
                assertTrue(t == 0 || x1 - x0 > 1 || z1 - z0 > 1, () -> l.site + ": stuck: " + b);
                x0 = x1 = b.x;
                z0 = z1 = b.z;
            }
            x0 = Math.min(x0, b.x);
            x1 = Math.max(x1, b.x);
            z0 = Math.min(z0, b.z);
            z1 = Math.max(z1, b.z);
        }
    }
}
