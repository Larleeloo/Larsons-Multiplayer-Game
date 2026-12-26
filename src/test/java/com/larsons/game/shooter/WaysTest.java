package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * That monsters find their way to whoever they are after: up stairs to platforms far too tall to climb, up slopes, round
 * walls and through a house, in the gatehouse's yard and in rooms the program lays out by itself; and that whoever stands
 * where nobody can walk to is not safe there either.
 */
class WaysTest {

    private static final int RATE = Motion.RATE;

    /** A room with one player who stands still where they are put, and only the monsters that are put there. */
    private static final class Scene {
        final Arena arena;
        final Paths paths;
        final Layout room;
        final List<Monster> ours = new ArrayList<>();
        int hurts, thrown;

        Scene(Site site, long seed) {
            this(Layout.of(site), seed);
        }

        Scene(Layout room, long seed) {
            this.room = room;
            paths = Paths.of(room);
            arena = new Arena(1, 1, room, -1, false, seed);
            arena.join(new Hero(0, "Ann", new Stash(), Pretend.guest(w -> {})));
            arena.seat(0).state = Arena.UP;
        }

        Scene stand(double x, double y, double z) {
            arena.body(0).stand(x, y, z, 0);
            // (until it is known how far it is to them from everywhere)
            run(150);
            return this;
        }

        void run(int ticks) {
            for (int i = 0; i < ticks; i++) {
                Hero h = arena.seat(0).hero;
                h.health = Hero.FULL;
                int was = h.hurts;
                arena.tick();
                hurts += h.hurts - was;
                for (Monster m : arena.monsters()) {
                    if (m.there() && !ours.contains(m)) m.kind = null;
                    else if (m.state == Monster.THROW && m.left == Monster.THROWS) thrown++;
                }
            }
        }

        /** Whether {@code m} is close enough to strike. */
        boolean near(Monster m) {
            Body b = arena.body(0);
            return Math.hypot(m.x - b.x, m.z - b.z) < Monster.REACH && Math.abs(m.y - m.kind.floats - b.y) < 1.5;
        }

        /** Somewhere one gets to them from, {@code least} to {@code most} metres of way off, and no higher than {@code high}. */
        int from(Random n, double least, double most, double high) {
            for (int i = 0; i < 100_000; i++) {
                int p = n.nextInt(paths.count());
                float far = arena.flow.far(p);
                if (far > least && far < most && paths.y(p) < high) return p;
            }
            return -1;
        }

        Monster put(Monster.Kind kind, int p) {
            Monster m = arena.add(kind, paths.x(p), paths.y(p), paths.z(p));
            ours.add(m);
            return m;
        }
    }

    @Test
    void zombiesComeUpTheStairsToPlatformsTooTallToClimb() {
        double[][] tall = {{0, 2.7, 17}, {-31, 3, 0}, {-31, 3, -12}, {21, 3.3, 24}, {24, 3.3, 29.5}};
        for (double[] at : tall) {
            assertTrue(at[1] > Motion.CLIMB, "this one could be climbed");
            Scene s = new Scene(Grounds.ALL, 3).stand(at[0], at[1], at[2]);
            Random n = new Random(4);
            for (int i = 0; i < 6; i++) s.put(Monster.Kind.ZOMBIE, s.from(n, 12, 34, 0.3));
            for (Monster m : s.ours) assertTrue(m.y < 0.3);
            int[] came = new int[6];
            for (int t = 1; t < 25 * RATE; t++) {
                s.run(1);
                for (int i = 0; i < 6; i++) if (came[i] == 0 && s.near(s.ours.get(i))) came[i] = t;
            }
            for (int i = 0; i < 6; i++) assertTrue(came[i] > 0, "a zombie never got up to " + at[0] + ", " + at[1] + ", " + at[2] + ": it is at " + s.ours.get(i).x + ", " + s.ours.get(i).y + ", " + s.ours.get(i).z);
            assertTrue(s.hurts > 4, "they came up and did nothing");
        }
    }

    @Test
    void theyStayUpOnANarrowEdgeAndComeDownFromItWhenTheyMean() {
        // up out of the gap between two slopes, along the very edge of one of them
        Scene s = new Scene(Grounds.ALL, 7).stand(-31, 3, -12);
        Monster m = s.put(Monster.Kind.ZOMBIE, s.paths.at(-26.8, 0, -7.2));
        boolean up = false;
        for (int t = 0; t < 12 * RATE && !s.near(m); t++) {
            s.run(1);
            if (m.y > 2) up = true;
            assertTrue(!up || m.y > 2, "it fell down again at " + m.x + ", " + m.z);
        }
        assertTrue(s.near(m), "it is at " + m.x + ", " + m.y + ", " + m.z);
        // and down from there the shortest way, over the edge
        Scene o = new Scene(Grounds.ALL, 7).stand(-31, 0, 26);
        Monster d = o.put(Monster.Kind.ZOMBIE, o.paths.at(-31, 3, 10));
        assertTrue(d.y > 2.9);
        o.run(4 * RATE);
        assertTrue(d.y < 0.3 || o.near(d), "it is still up at " + d.x + ", " + d.y + ", " + d.z);
    }

    @Test
    void theyFindTheirWayInRoomsOfEverySize() {
        Site.Size[] sizes = {Site.Size.HOUSE, Site.Size.HOUSE, Site.Size.HOUSE, Site.Size.HOUSE, Site.Size.HALL, Site.Size.HALL, Site.Size.HALL, Site.Size.FIELD, Site.Size.FIELD, Site.Size.STADIUM};
        Random n = new Random(12);
        int all = 0;
        for (int i = 0; i < sizes.length; i++) {
            Site site = new Site(sizes[i], n.nextInt(1 << 30), i % 3 == 2);
            Layout l = Layout.of(site);
            Paths q = Paths.of(l);
            double[] in = l.starts.get(0);
            boolean[] within = q.from(q.at(in[0], in[1], in[2]));
            for (int k = 0; k < 3; k++) {
                // high up, if there is anything high, but for the last time
                int p;
                int tries = 0;
                do p = n.nextInt(q.count()); while (!within[p] || !q.open(p, 0.4) || k < 2 && q.y(p) < 1.2 && tries++ < 3000);
                Scene s = new Scene(site, n.nextLong()).stand(q.x(p), q.y(p), q.z(p));
                double[] way = new double[10];
                for (int j = 0; j < way.length; j++) {
                    int from = s.from(n, 3, 60, 1e9);
                    if (!within[from]) continue;
                    way[j] = s.arena.flow.far(from);
                    s.put(Monster.Kind.ZOMBIE, from);
                }
                List<Monster> late = new ArrayList<>(s.ours);
                all += late.size();
                // (a zombie walks 2.4 metres in a second)
                for (int t = 0; t < 60 * RATE && !late.isEmpty(); t += 5) {
                    s.run(5);
                    late.removeIf(s::near);
                }
                Body b = s.arena.body(0);
                assertTrue(late.isEmpty(), () -> late.size() + " of them never got to " + b.x + ", " + b.y + ", " + b.z + " in " + site + ": one is at " + late.get(0).x + ", " + late.get(0).y + ", " + late.get(0).z);
            }
        }
        assertTrue(all > 200, all + " zombies");
    }

    @Test
    void whereNobodyCanWalkToThingsAreThrown() {
        // (the ledge in the yard that is too high to climb)
        Scene s = new Scene(Grounds.ALL, 3).stand(15, 2.6, 12.5);
        assertEquals(2.6, s.arena.body(0).y, 0.01);
        assertTrue(s.arena.seat(0).apart, "somebody can walk there");
        Random n = new Random(5);
        for (int i = 0; i < 3; i++) s.put(Monster.Kind.ZOMBIE, s.from(n, 6, 20, 0.3));
        s.run(20 * RATE);
        for (Monster m : s.ours) assertTrue(m.y < 0.5, "a zombie got up there");
        assertTrue(s.thrown > 6, "they threw only " + s.thrown + " stones");
        assertTrue(s.hurts > 3, "of " + s.thrown + " stones " + s.hurts + " hit somebody who stands still");
        // somebody within reach has nothing thrown at them by a zombie
        Scene o = new Scene(Grounds.ALL, 3).stand(0, 2.7, 17);
        assertFalse(o.arena.seat(0).apart);
        for (int i = 0; i < 3; i++) o.put(Monster.Kind.ZOMBIE, o.from(n, 6, 20, 0.3));
        o.run(20 * RATE);
        assertEquals(0, o.thrown);
        assertTrue(o.hurts > 3, "they came up to somebody who stands still and hit them " + o.hurts + " times");
    }

    @Test
    void ghostsFloatUpToWhereverSomebodyIsAndKeepTheirDistance() {
        for (double[] at : new double[][]{{0, 2.7, 17}, {15, 2.6, 12.5}, {0, 0, 0}}) {
            Scene s = new Scene(Grounds.ALL, 6).stand(at[0], at[1], at[2]);
            Random n = new Random(7);
            for (int i = 0; i < 3; i++) s.put(Monster.Kind.GHOST, s.from(n, 15, 30, 0.3));
            s.run(25 * RATE);
            assertTrue(s.thrown > 6 && s.hurts > 2, "at " + at[0] + ", " + at[1] + ", " + at[2] + ": " + s.thrown + " thrown, " + s.hurts + " hit");
            for (Monster m : s.ours) assertTrue(Math.hypot(m.x - at[0], m.z - at[2]) > 2.5, "a ghost came as close as " + Math.hypot(m.x - at[0], m.z - at[2]));
        }
    }

    @Test
    void aWayLeadsRoundAWallAndNotThroughIt() {
        Paths q = Paths.of(Course.ROOM);
        // from inside the hall to behind its wall, four metres off: out by a door and round the corner
        int a = q.at(60, 0, -8.5), b = q.at(60, 0, -12.5);
        assertTrue(a >= 0 && b >= 0);
        assertFalse(q.straight(a, b));
        Paths.Way w = q.route(a, b, 100_000);
        assertNotNull(w, "no way from inside the hall to behind its wall");
        double far = 0;
        int[] at = w.places();
        for (int i = 1; i < at.length; i++) far += Math.hypot(q.x(at[i]) - q.x(at[i - 1]), q.z(at[i]) - q.z(at[i - 1]));
        assertTrue(far > 20 && far < 80, far + " m");
        // and the flow says the same of it
        Paths.Flow f = q.flow();
        f.begin(new int[]{b}, 1, 300);
        while (f.working()) f.more(100_000);
        assertTrue(f.far(a) > 20 && f.far(a) < far * 1.6, f.far(a) + " m");
        int p = a, steps = 0;
        while (p != b) {
            assertTrue(f.far(f.next(p)) < f.far(p));
            p = f.next(p);
            assertTrue(++steps < 1000);
        }
    }
}
