package com.larsons.game.shooter;

import com.larsons.game.net.Wire;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The rules of a run: who goes through which door and when, going down and getting up again, what a room pays, what is sent
 * home and what is lost. Most of it with players who stand where they are put, and monsters that stay out of it.
 */
class RunTest {

    private static final int RATE = Motion.RATE;

    /** A party on the host, without a network. */
    private static final class Party {
        final Run run;
        final Keys[] keys = new Keys[Arena.SEATS];
        final int[] inputs = new int[Arena.SEATS];
        /** What each was told last. */
        final Place[] place = new Place[Arena.SEATS];
        final Stash[] stash = new Stash[Arena.SEATS];
        final Over[] over = new Over[Arena.SEATS];
        final double[][] shrine = new double[Arena.SEATS][];
        /** With how many points their runs have ended, and after how many rooms. */
        final List<List<Integer>> ended = new ArrayList<>();
        @SuppressWarnings("unchecked")
        final List<Door>[] doors = new List[Arena.SEATS];
        /** The monsters that belong here; any other is taken away as it comes. */
        final List<Monster> ours = new ArrayList<>();

        Party(long seed, int players) {
            run = new Run(Layout.of(Site.GATEHOUSE), Runnable::run, seed);
            for (int i = 0; i < players; i++) join(i, new Stash());
            tick(4);
        }

        void join(int i, Stash home) {
            keys[i] = new Keys();
            run.join(i, "Player " + i, home, new Run.Guest() {
                @Override public void send(Wire.Writer packet) {}
                @Override public void place(Place p) {
                    place[i] = p;
                    doors[i] = List.of();
                    shrine[i] = null;
                }
                @Override public void doors(int visit, List<Door> d, double[] s) {
                    assertEquals(place[i].visit(), visit);
                    doors[i] = d;
                    shrine[i] = s;
                }
                @Override public void stash(Stash s) { stash[i] = s; }
                @Override public void over(Over o) { over[i] = o; }
                @Override public void ended(int score, int rooms) { ended.add(List.of(i, score, rooms)); }
                @Override public int id() { return 100 + i; }
            });
        }

        void leave(int i) {
            run.leave(i);
            tick(1);
            place[i] = null;
            keys[i] = null;
        }

        void tick(int n) {
            for (int t = 0; t < n; t++) {
                for (int i = 0; i < keys.length; i++) {
                    if (keys[i] == null || place[i] == null) continue;
                    Wire.Writer w = new Wire.Writer().i16(place[i].visit()).i32(inputs[i]++).i32(0).i16(0).u8(1);
                    keys[i].seen = arena(i) == null ? 0 : arena(i).now() * Trail.TICK;
                    keys[i].round().write(w);
                    run.received(i, w.toBytes());
                }
                run.tick();
                if (run.room() != null) for (Monster m : run.room().monsters()) if (!ours.contains(m)) m.kind = null;
            }
        }

        /** After how many ticks {@code done} is so. */
        int until(BooleanSupplier done, int most) {
            for (int t = 0; t < most; t++) {
                if (done.getAsBoolean()) return t;
                tick(1);
            }
            fail("not within " + most / RATE + " s");
            return -1;
        }

        Arena arena(int i) {
            return run.room() != null && run.room().seat(i) != null ? run.room() : run.gate();
        }

        Arena.Seat seat(int i) {
            return arena(i).seat(i);
        }

        Hero hero(int i) {
            return run.hero(i);
        }

        /** Put player {@code i} before door {@code door} of where they are. */
        void before(int i, int door) {
            Arena a = arena(i);
            Layout.Gate g = a.room.gates.get(a.doors().get(door).gate());
            a.body(i).stand(g.x() + 1.5 * Math.sin(g.yaw()), g.y(), g.z() + 1.5 * Math.cos(g.yaw()), g.yaw());
        }

        /** All of them on their feet go through door {@code door}: into a room in which one monster keeps out of it. */
        void go(int door) {
            Arena from = run.room() != null ? run.room() : run.gate();
            int number = run.number();
            for (int i = 0; i < Arena.SEATS; i++) if (from.seat(i) != null && from.seat(i).stands()) before(i, door);
            until(() -> run.number() == number + 1, 4 * RATE);
            until(() -> run.room().phase() == Arena.FIGHT, 4 * RATE);
            ours.clear();
            double[] far = run.room().room.starts.get(15);
            ours.add(run.room().add(Monster.Kind.ZOMBIE, far[0], far[1], far[2]));
            ours.get(0).state = Monster.RISE;
            ours.get(0).left = 1 << 30;
        }

        /** ... and that one falls. */
        void clear() {
            ours.get(0).kind = null;
            ours.clear();
            until(() -> run.room().phase() == Arena.CLEAR, 60 * RATE);
            tick(2);
        }

        /** A zombie bites player {@code i}, who has next to no health left. */
        void fall(int i) {
            Arena a = arena(i);
            Body b = a.body(i);
            hero(i).health = 0.5;
            // (so that it does not mend meanwhile, and nobody else is as near)
            seat(i).hurtAt = a.now();
            for (int k = 0; k < Arena.SEATS; k++) {
                if (k == i || a.seat(k) == null || !a.seat(k).stands() || a.body(k).distance(b) > 3) continue;
                double[] at = a.room.starts.get(8 + k % 8);
                a.body(k).stand(at[0], at[1], at[2], at[3]);
            }
            Monster m = a.add(Monster.Kind.ZOMBIE, b.x + 0.5, b.y, b.z);
            m.wait = 0;
            ours.add(m);
            until(() -> seat(i).state != Arena.UP, 5 * RATE);
            m.kind = null;
            ours.remove(m);
        }

        /** Press {@code button} for {@code on}, as long as that is not taken back. */
        void press(int i, int button, int on) {
            keys[i].buttons = button;
            keys[i].on = on;
        }
    }

    // ---- the doors

    @Test
    void halfAtADoorTakesThePartyAlongInTenSecondsAndAllOfItInThree() {
        Party p = new Party(1, 4);
        List<Door> doors = p.doors[0];
        assertTrue(doors.size() == 2 || doors.size() == 3);
        for (int i = 0; i < 4; i++) assertEquals(doors, p.doors[i]);
        p.before(0, 1);
        p.tick(15 * RATE);
        assertEquals(0, p.run.number(), "one of four took them all along");
        p.before(1, 1);
        assertEquals(10 * RATE, p.until(() -> p.run.number() == 1, 12 * RATE), 3);
        for (int i = 0; i < 4; i++) {
            assertEquals(1, p.place[i].number());
            assertEquals(doors.get(1).to(), p.place[i].site(), "not the room that door promised");
            assertEquals(Layout.of(p.place[i].site()).ground().sum(), p.place[i].sum());
        }
        // all of them at once; and whoever steps back stops the count
        Party q = new Party(2, 4);
        for (int i = 0; i < 4; i++) q.before(i, 0);
        q.tick(2 * RATE);
        for (int i = 0; i < 3; i++) q.arena(i).body(i).stand(60, 0.02, 0, 0);
        q.tick(5 * RATE);
        assertEquals(0, q.run.number());
        for (int i = 0; i < 3; i++) q.before(i, 0);
        assertEquals(3 * RATE, q.until(() -> q.run.number() == 1, 5 * RATE), 3);
    }

    @Test
    void whoeverComesDuringARunWaitsAndJoinsAtTheNextDoor() {
        Party p = new Party(3, 2);
        p.go(0);
        p.join(4, new Stash());
        p.tick(4);
        assertEquals(0, p.place[4].number());
        assertTrue(p.doors[4].isEmpty(), "they could set out by themselves");
        p.tick(20 * RATE);
        assertEquals(1, p.run.number());
        assertNull(p.run.room().seat(4));
        p.clear();
        p.go(1);
        assertEquals(2, p.place[4].number());
        assertEquals(p.place[0], p.place[4]);
        assertEquals(Arena.UP, p.seat(4).state);
        assertEquals(1, p.stash[4] == null ? 1 : p.hero(4).stash.runs);
        assertEquals(3, p.run.playing());
    }

    // ---- going down

    @Test
    void aFriendGetsYouUpInThreeSeconds() {
        Party p = new Party(4, 2);
        p.go(0);
        p.clear();
        p.go(0);
        p.fall(1);
        assertEquals(Arena.DOWN, p.seat(1).state);
        assertEquals(0, p.hero(1).health);
        Body lies = p.arena(1).body(1);
        assertTrue(lies.down);
        // (none of what they press does anything)
        p.press(1, Keys.FIRE, 0);
        int shots = lies.shots;
        p.arena(0).body(0).stand(lies.x, lies.y, lies.z, 0);
        p.press(0, Keys.USE, Arena.FRIEND + 1);
        p.tick(2 * RATE);
        int helped = p.seat(1).helped;
        assertEquals(2 * RATE, helped, 2);
        assertEquals(shots, lies.shots);
        // let go, and it runs down again
        p.press(0, 0, 0);
        p.tick(RATE / 2);
        assertTrue(p.seat(1).helped < helped - 20 && p.seat(1).state == Arena.DOWN);
        p.press(0, Keys.USE, Arena.FRIEND + 1);
        int score = p.hero(0).score;
        p.until(() -> p.seat(1).state == Arena.UP, 3 * RATE + 3);
        assertEquals(50, p.hero(1).health, 0.01);
        assertFalse(lies.down);
        assertEquals(score + 50 * 2, p.hero(0).score);
        assertEquals(1, p.hero(0).helped);
        // after five seconds out of trouble it mends, up to sixty
        p.press(0, 0, 0);
        p.press(1, 0, 0);
        p.tick(5 * RATE - 5);
        assertEquals(50, p.hero(1).health, 0.01);
        p.tick(3 * RATE);
        assertEquals(60, p.hero(1).health, 0.01);
    }

    @Test
    void whoeverIsNotHelpedWatchesUntilTheNextRoom() {
        Party p = new Party(5, 2);
        p.go(0);
        p.fall(1);
        assertEquals(30 * RATE, p.until(() -> p.seat(1).state == Arena.OUT, 31 * RATE), 3);
        assertEquals(Arena.FIGHT, p.run.room().phase());
        p.clear();
        p.go(0);
        assertEquals(2, p.place[1].number());
        assertEquals(Arena.UP, p.seat(1).state);
        assertEquals(60, p.hero(1).health, 0.01);
        assertFalse(p.arena(1).body(1).down);
    }

    @Test
    void aloneOneGetsUpOnceAndThenItIsOver() {
        Party p = new Party(6, 1);
        p.go(0);
        p.hero(0).coins = 101;
        p.arena(0).body(0).guns[1] = Gun.even(Gun.Kind.SHOTGUN, 0.9);
        p.fall(0);
        assertEquals(3 * RATE, p.until(() -> p.seat(0).state == Arena.UP, 4 * RATE), 3);
        assertEquals(50, p.hero(0).health, 0.01);
        assertNull(p.over[0]);
        p.fall(0);
        p.tick(3);
        assertEquals(Arena.LOST, p.run.room().phase());
        assertNotNull(p.over[0]);
        assertEquals(0, p.over[0].rooms());
        assertEquals(2, p.over[0].rows().get(0).downs());
        assertEquals(50, p.over[0].rows().get(0).coins());
        assertEquals(50, p.stash[0].coins);
        // home, with nothing but what everyone is given
        p.until(() -> p.run.number() == 0, 10 * RATE);
        assertEquals(0, p.place[0].number());
        p.tick(4);
        Body b = p.arena(0).body(0);
        assertEquals(Gun.BASIC, b.guns[0]);
        assertNull(b.guns[1]);
        assertEquals(Hands.START, b.all());
        assertEquals(100, p.hero(0).health);
        assertEquals(0, p.hero(0).coins);
        assertTrue(p.stash[0].guns.isEmpty());
        assertTrue(p.doors[0].size() >= 2, "no doors for the next run");
        p.go(0);
        assertEquals(2, p.hero(0).stash.runs);
        assertTrue(p.hero(0).second);
    }

    @Test
    void itIsOverWhenEveryoneIsDownAtOnce() {
        Stash best = new Stash();
        best.score = 300;
        Party p = new Party(7, 1);
        p.join(1, best);
        p.tick(4);
        p.go(0);
        p.hero(0).score = 500;
        p.hero(1).score = 200;
        p.hero(0).coins = 61;
        p.hero(1).coins = 40;
        p.fall(0);
        assertEquals(Arena.FIGHT, p.run.room().phase());
        p.fall(1);
        p.tick(3);
        assertEquals(Arena.LOST, p.run.room().phase(), "nobody gets up alone where there are two");
        Over o = p.over[1];
        assertEquals(o, p.over[0]);
        assertEquals("Player 0", o.rows().get(0).name());
        assertEquals("Player 1", o.rows().get(1).name());
        assertTrue(o.rows().get(0).best() && !o.rows().get(1).best());
        assertEquals(30, p.stash[0].coins);
        assertEquals(20, p.stash[1].coins);
        assertEquals(500, p.stash[0].score);
        assertEquals(300, p.stash[1].score);
    }

    /** What a run tells whoever keeps the wagers. */
    @Test
    void theOneWhoKeepsTheWagersHearsWhoSetsOutAndWhatTheyHaveAndWhenItIsOver() {
        Party p = new Party(7, 2);
        List<Object> heard = new ArrayList<>();
        p.run.party(new Run.Party() {
            @Override public void setsOut(List<Integer> who) { heard.add(who); }
            @Override public void points(Map<Integer, Integer> points, boolean over) {
                heard.add(points.toString() + over);
            }
        });
        p.tick(5 * RATE);
        assertEquals(List.of(), heard, "there is no run yet");
        p.go(0);
        assertEquals(List.of(100, 101), heard.get(0));
        // whoever comes on the way has not set out with them, but has points of their own from then on
        p.join(2, new Stash());
        p.clear();
        assertEquals(1, heard.stream().filter(o -> o instanceof List).count());
        p.go(0);
        assertEquals(1, heard.stream().filter(o -> o instanceof List).count(), "every room was a run of its own");
        p.hero(0).score = 500;
        p.hero(1).score = 700;
        p.hero(2).score = 600;
        heard.clear();
        p.tick(4 * RATE);
        assertEquals(List.of("{101=700, 102=600, 100=500}false", "{101=700, 102=600, 100=500}false"), heard);
        // one of them leaves, after one room: that is the end of it for them
        assertEquals(List.of(), p.ended);
        p.leave(1);
        assertEquals(List.of(List.of(1, 700, 1)), p.ended);
        p.fall(0);
        p.fall(2);
        p.tick(3);
        assertEquals(Arena.LOST, p.run.room().phase());
        assertEquals("{102=600, 100=500}true", heard.get(heard.size() - 1));
        assertEquals(List.of(List.of(1, 700, 1), List.of(2, 600, 1), List.of(0, 500, 1)), p.ended, "the best of them first");
        int n = heard.size();
        p.until(() -> p.run.number() == 0, 12 * RATE);
        p.tick(5 * RATE);
        assertEquals(n, heard.size());
        // and out again: all three rooms of it count, once the third is cleared
        p.go(0);
        assertEquals(List.of(100, 102), heard.get(n));
        p.clear();
        p.leave(0);
        assertEquals(List.of(0, 100, 1), p.ended.get(3));
    }

    @Test
    void twoWhoBiteAtOnceBringOneDownOnlyOnce() {
        Party p = new Party(7, 2);
        p.go(0);
        Arena a = p.arena(0);
        Body b = a.body(0);
        p.hero(0).health = 0.5;
        p.seat(0).hurtAt = a.now();             // (so that it does not mend meanwhile)
        for (int side = -1; side <= 1; side += 2) {
            Monster m = a.add(Monster.Kind.ZOMBIE, b.x + side * 0.5, b.y, b.z);
            m.wait = 0;
            p.ours.add(m);
        }
        p.until(() -> !p.seat(0).stands(), 5 * RATE);
        assertEquals(1, p.hero(0).downs);
        assertEquals(1, p.hero(0).hurts, "whoever lies there is not bitten again");
    }

    @Test
    void whoIsLeftLyingInAClearedRoomGetsUp() {
        Party p = new Party(8, 2);
        p.go(0);
        p.fall(1);
        p.clear();
        assertEquals(Arena.DOWN, p.seat(1).state, "a friend is still there to help");
        p.leave(0);
        p.tick(3);
        assertEquals(Arena.UP, p.seat(1).state);
        p.go(0);
        assertEquals(2, p.run.number());
    }

    // ---- what it pays

    @Test
    void aClearedRoomPaysEveryoneAndLeavesAGunForEach() {
        Party p = new Party(9, 3);
        for (int room = 1; room <= 2; room++) {
            p.go(0);
            int more = p.arena(0).doors().size();
            assertTrue(more >= 2);
            for (Door d : p.doors[0]) assertEquals(Run.UNPLACED, d.gate(), "where the doors will be is told before they are there");
            int[] had = {p.hero(0).score, p.hero(1).score, p.hero(2).score};
            p.clear();
            for (int i = 0; i < 3; i++) {
                assertEquals(had[i] + 100 * room, p.hero(i).score);
                assertEquals(room, p.hero(i).stash.room);
            }
            int guns = 0;
            for (Loot l : p.arena(0).loot()) if (l != null && l.gun() != null) guns++;
            assertTrue(guns >= 3 && guns <= 5, guns + " guns for three");
            Set<Integer> gates = new HashSet<>();
            for (Door d : p.doors[0]) gates.add(d.gate());
            assertEquals(more, gates.size(), "two doors in one place, or one that did not rise");
            assertFalse(gates.contains(Run.UNPLACED));
        }
    }

    @Test
    void ammoAndCoinsAreForEveryoneAndPointsForWhoeverDidIt() {
        Party p = new Party(10, 3);
        p.go(0);
        Arena a = p.arena(0);
        double[] at = a.room.starts.get(0);
        Body b = a.body(0);
        b.stand(at[0], at[1], at[2], at[3]);
        p.keys[0].yaw = (float) at[3];
        int[] ammo = new int[3];
        for (int i = 0; i < 3; i++) {
            p.hero(i).coins = 0;
            ammo[i] = a.body(i).all();
        }
        // ten of them, one after another, right before their eyes
        for (int n = 0; n < 10; n++) {
            Monster m = a.add(Monster.Kind.ZOMBIE, b.x + 2 * Math.sin(b.yaw), b.y, b.z + 2 * Math.cos(b.yaw));
            m.state = Monster.RISE;
            m.left = 1 << 30;
            m.health = 1;
            p.ours.add(m);
            p.tick(4);
            p.keys[0].yaw = (float) b.yaw;
            p.keys[0].pitch = -0.2f;
            int want = n + 1;
            p.press(0, Keys.FIRE, 0);
            p.until(() -> p.hero(0).kills == want, 6 * RATE);
            p.press(0, 0, 0);
            b.loaded[0] = Gun.BASIC.magazine;
            p.tick(20);
        }
        assertEquals(100, p.hero(0).score);
        assertEquals(0, p.hero(1).score);
        for (int i = 0; i < 3; i++) {
            // (4 coins and 26 ammo for each, shared by three; a little more ammo for a party, twice as much of one of them behind some doors)
            assertTrue(p.hero(i).coins >= 6 && p.hero(i).coins <= 34, p.hero(i).coins + " coins");
            int got = a.body(i).all() - ammo[i];
            assertTrue(got > 55 && got < 260, got + " ammo");
        }
        assertEquals(p.hero(1).coins, p.hero(2).coins, 9);
    }

    // ---- a challenge

    private static List<Loot> boxes(Arena a) {
        List<Loot> all = new ArrayList<>();
        for (Loot l : a.loot()) if (l != null && l.box()) all.add(l);
        return all;
    }

    @Test
    void inAChallengeNobodyGetsAmmoButOutOfABoxAndThatIsForEveryone() {
        Party p = new Party(21, 3);
        p.run.challenge(true);
        // (what is shot at the straw men costs nothing)
        p.arena(0).body(0).ammo[0] = 12;
        p.go(0);
        Arena a = p.arena(0);
        for (int i = 0; i < 3; i++) {
            assertTrue(p.place[i].challenge());
            assertEquals(Hands.START, a.body(i).all());
        }
        // boxes all about, and one gets to each of them on foot
        List<Loot> there = boxes(a);
        assertTrue(there.size() >= 3, there.size() + " boxes");
        Paths paths = Paths.of(a.room);
        double[] start = a.room.starts.get(0);
        boolean[] in = paths.from(paths.at(start[0], start[1], start[2]));
        for (Loot l : there) {
            int at = paths.at(l.x(), l.y(), l.z());
            assertTrue(at >= 0 && in[at], "nobody gets to " + l);
        }
        for (int i = 0; i < 3; i++) a.body(i).ammo[0] = 20;
        p.tick(6 * RATE);
        for (int i = 0; i < 3; i++) assertEquals(20, a.body(i).all(), "some came by itself");
        // one of them comes by a box
        Loot l = there.get(0);
        a.body(1).stand(l.x() + 0.6, l.y(), l.z() - 0.6, 0);
        p.tick(2);
        for (int i = 0; i < 3; i++) assertEquals(l.loaded() + (l.loads() == Ammo.KINETIC ? 20 : 0), a.body(i).ammo[l.loads().ordinal()]);
        assertFalse(boxes(a).contains(l));
        assertEquals(there.size() - 1, boxes(a).size());
        // it stays shut while nobody has any room for it
        for (int i = 0; i < 3; i++) java.util.Arrays.fill(a.body(i).ammo, Hands.POUCH);
        Loot next = boxes(a).get(0);
        a.body(1).stand(next.x(), next.y(), next.z(), 0);
        p.tick(5);
        assertTrue(boxes(a).contains(next));
        a.body(2).ammo[next.loads().ordinal()] -= 3;
        p.tick(2);
        assertFalse(boxes(a).contains(next));
        assertEquals(Hands.POUCH, a.body(2).ammo[next.loads().ordinal()]);
    }

    @Test
    void inAChallengeAmmoFallsWhereTheMonstersDoAndPointsCountForMore() {
        Party p = new Party(22, 1);
        p.run.challenge(true);
        p.go(0);
        Arena a = p.arena(0);
        java.util.Arrays.fill(a.loot(), null);
        a.body(0).ammo[0] = 200;
        double[] at = a.room.starts.get(0);
        Body b = a.body(0);
        b.stand(at[0], at[1], at[2], at[3]);
        p.keys[0].yaw = (float) at[3];
        p.keys[0].pitch = -0.2f;
        p.hero(0).coins = 0;
        int spent = 0;
        for (int n = 1; n <= 10; n++) {
            Monster m = a.add(Monster.Kind.ZOMBIE, b.x + 2.2 * Math.sin(at[3]), b.y, b.z + 2.2 * Math.cos(at[3]));
            m.state = Monster.RISE;
            m.left = 1 << 30;
            m.health = 1;
            p.ours.add(m);
            p.tick(4);
            int want = n, before = b.all();
            p.press(0, Keys.FIRE, 0);
            p.until(() -> p.hero(0).kills == want, 6 * RATE);
            p.press(0, 0, 0);
            b.loaded[0] = Gun.BASIC.magazine;
            p.tick(20);
            assertTrue(b.all() <= before, "they were handed ammo");
        }
        assertEquals(150, p.hero(0).score);
        assertTrue(p.hero(0).coins > 20);
        // (26 for each of them, or twice that behind some doors, and what is not enough for a box yet)
        int fell = 0;
        for (Loot l : boxes(a)) {
            fell += l.loaded();
            assertEquals(2.2, Math.hypot(l.x() - b.x, l.z() - b.z), 0.6);
        }
        assertTrue(fell > 130 && fell < 700, fell + " ammo fell");
        assertEquals(200, b.all(), "it came by itself after all");
    }

    @Test
    void aRunStaysWhatItWasWhenItSetOut() {
        Party p = new Party(23, 1);
        p.go(0);
        p.run.challenge(true);
        assertFalse(p.place[0].challenge());
        p.clear();
        p.go(0);
        assertFalse(p.place[0].challenge(), "it became one on the way");
        assertTrue(boxes(p.arena(0)).isEmpty());
        p.hero(0).second = false;
        p.fall(0);
        p.tick(3);
        assertFalse(p.over[0].challenge());
        p.until(() -> p.run.number() == 0, 10 * RATE);
        p.tick(4);
        assertFalse(p.place[0].challenge(), "nobody needs to look for ammo in the gatehouse");
        p.go(0);
        assertTrue(p.place[0].challenge());
        p.run.challenge(false);
        p.hero(0).second = false;
        p.fall(0);
        p.tick(3);
        assertTrue(p.over[0].challenge());
    }

    @Test
    void withNothingLeftToAnybodyOneMoreBoxTurnsUp() {
        Party p = new Party(24, 2);
        p.run.challenge(true);
        p.go(0);
        Arena a = p.arena(0);
        java.util.Arrays.fill(a.loot(), null);
        a.body(0).ammo[0] = 3;
        a.body(1).ammo[0] = 200;
        p.tick(12 * RATE);
        assertTrue(boxes(a).isEmpty(), "one of them still had plenty");
        a.body(1).ammo[0] = 0;
        int after = p.until(() -> !boxes(a).isEmpty(), 12 * RATE);
        assertTrue(after > 4 * RATE, "after " + after + " ticks");
        Loot l = boxes(a).get(0);
        assertTrue(l.loaded() >= 15, l + " is not worth the way");
        p.tick(12 * RATE);
        assertEquals(List.of(l), boxes(a), "one at a time");
    }

    @Test
    void thereIsABoxInAnyRunForWhoeverShootsAllThatComesBackByItself() {
        Party p = new Party(25, 1);
        p.go(0);
        Arena a = p.arena(0);
        java.util.Arrays.fill(a.loot(), null);
        a.body(0).ammo[0] = 60;
        p.tick(12 * RATE);
        assertTrue(boxes(a).isEmpty(), "there was enough coming back by itself");
        int after = p.until(() -> {
            a.body(0).ammo[0] = 5;
            return !boxes(a).isEmpty();
        }, 12 * RATE);
        assertTrue(after > 4 * RATE && after < 12 * RATE, "after " + after + " ticks");
        assertEquals(100, boxes(a).get(0).loaded());
    }

    @Test
    void aGunBelongsToWhoeverTakesItFirstAndAFourthTakesThePlaceOfTheOneInHand() {
        Party p = new Party(11, 2);
        p.go(0);
        Arena a = p.arena(0);
        Gun[] g = new Gun[5];
        for (int i = 0; i < g.length; i++) g[i] = Gun.even(i % 2 == 0 ? Gun.Kind.PISTOL : Gun.Kind.SHOTGUN, 0.3 + 0.1 * i);
        double[] at = a.room.starts.get(0);
        for (int i = 0; i < 2; i++) a.body(i).stand(at[0], at[1], at[2], 0);
        java.util.Arrays.fill(a.loot(), null);
        for (int i = 0; i < 3; i++) a.put(Loot.of(at[0], at[1], at[2], Slot.of(g[i], 5, Ammo.ICE)));
        // both reach for the same one
        p.press(0, Keys.USE, Arena.LOOT);
        p.press(1, Keys.USE, Arena.LOOT);
        p.tick(2);
        assertEquals(g[0], a.body(0).guns[1]);
        assertEquals(5, a.body(0).loaded[1]);
        assertEquals(Ammo.ICE, a.body(0).loads[1]);
        assertNull(a.body(1).guns[1]);
        assertNull(a.loot()[0]);
        // the button held: nothing more. Pressed again: the next one
        p.press(0, Keys.USE, Arena.LOOT + 1);
        p.tick(10);
        assertNull(a.body(0).guns[2]);
        p.press(0, 0, 0);
        p.tick(2);
        p.press(0, Keys.USE, Arena.LOOT + 1);
        p.tick(2);
        assertEquals(g[1], a.body(0).guns[2]);
        // three in all: the basic one, in hand, makes room for the fourth and stays there
        p.press(0, 0, 0);
        p.tick(2);
        p.press(0, Keys.USE, Arena.LOOT + 2);
        p.tick(2);
        assertEquals(g[2], a.body(0).guns[0]);
        assertTrue(a.body(0).change > 0);
        int basic = 0;
        for (Loot l : a.loot()) if (l != null && l.gun() != null && l.gun().equals(Gun.BASIC)) basic++;
        assertEquals(1, basic);
        // out of reach is out of reach
        a.put(Loot.of(at[0], at[1], at[2], Slot.of(g[3], 5, Ammo.FIRE)));
        int slot = java.util.Arrays.asList(a.loot()).indexOf(Loot.of(at[0], at[1], at[2], Slot.of(g[3], 5, Ammo.FIRE)));
        a.body(1).stand(a.room.starts.get(8)[0], a.room.starts.get(8)[1], a.room.starts.get(8)[2], 0);
        double far = Math.hypot(a.body(1).x - at[0], a.body(1).z - at[2]);
        p.press(1, 0, 0);
        p.tick(2);
        p.press(1, Keys.USE, Arena.LOOT + slot);
        p.tick(2);
        assertEquals(far < Loot.REACH + 0.6, a.body(1).guns[1] != null);
    }

    // ---- home

    @Test
    void theShrineRisesBesideSomebodyHoweverFarApartTheyAre() {
        // (in the middle between four of them there may be a hill, a roof or nothing at all)
        Layout room = Layout.of(new Site(Site.Size.STADIUM, 23770, true));
        Paths paths = Paths.of(room);
        double[] start = room.starts.get(0);
        boolean[] within = paths.from(paths.at(start[0], start[1], start[2]));
        Random random = new Random(5);
        for (int i = 0; i < 12; i++) {
            Arena a = new Arena(1, Run.SHRINE, room, -1, false, i);
            for (int k = 0; k < 4; k++) {
                a.join(new Hero(k, "Player " + k, new Stash(), Pretend.guest(w -> {})));
                int p;
                do p = random.nextInt(paths.count()); while (!within[p]);
                a.body(k).stand(paths.x(p), paths.y(p), paths.z(p), 0);
                a.seat(k).state = Arena.UP;
            }
            // (until it is known how far everything is from them)
            for (int t = 0; t < 200; t++) a.tick();
            a.bless();
            double[] at = a.shrine();
            assertNotNull(at, "no shrine for party " + i);
            double near = 1e9;
            for (int k = 0; k < 4; k++) near = Math.min(near, Math.hypot(a.body(k).x - at[0], a.body(k).z - at[2]));
            assertTrue(near < 15, "the shrine is " + near + " m from everybody");
        }
    }

    @Test
    void everyFifthRoomHasAShrineToSendThingsHomeFrom() {
        Party p = new Party(12, 2);
        Gun gun = Gun.even(Gun.Kind.SHOTGUN, 0.8);
        for (int room = 1; room <= 5; room++) {
            p.go(0);
            p.clear();
            if (room == 5) break;
            assertNull(p.shrine[0]);
            p.hero(0).coins = 10;
            p.run.ask(0, Run.SEND_ALL, 0);
            p.tick(2);
            assertEquals(0, p.hero(0).stash.coins, "sent home from room " + room);
        }
        double[] at = p.shrine[0];
        assertNotNull(at, "no shrine in the fifth room");
        assertArrayEquals(at, p.shrine[1]);
        Body b = p.arena(0).body(0);
        assertTrue(Math.hypot(at[0] - b.x, at[2] - b.z) < 20);
        b.guns[1] = gun;
        b.ammo[0] = 450;
        p.hero(0).coins = 77;
        // from too far away
        b.stand(at[0] + 9, at[1], at[2], 0);
        p.run.ask(0, Run.SEND_COINS, 0);
        p.tick(1);
        assertEquals(77, p.hero(0).coins);
        b.stand(at[0] + 1, at[1], at[2], 0);
        p.run.ask(0, Run.SEND_COINS, 0);
        p.run.ask(0, Run.SEND_AMMO, 0);
        p.run.ask(0, Run.SEND_GUN, 1);
        p.run.ask(0, Run.SEND_GUN, 0);
        p.tick(1);
        assertEquals(77, p.stash[0].coins);
        assertEquals(100, p.stash[0].ammo[0]);
        assertEquals(List.of(gun), p.stash[0].guns, "the basic one stays with them");
        assertEquals(350, b.ammo[0]);
        assertNull(b.guns[1]);
        // nothing comes out of it there
        p.run.ask(0, Run.TAKE_GUN, 0);
        p.run.ask(0, Run.TAKE_AMMO, 0);
        p.tick(1);
        assertNull(b.guns[1]);
        assertEquals(350, b.ammo[0]);
        // items, spare guns and the other kinds of ammo; what was in a gun stays with them
        Gun spare = Gun.even(Gun.Kind.SNIPER, 0.7);
        java.util.Arrays.fill(b.bag, null);
        b.bag[0] = Slot.of(Item.ICE, 3);
        b.bag[4] = Slot.of(Item.ICE, 2);
        b.bag[7] = Slot.of(spare, 2, Ammo.ELECTRIC);
        b.ammo[2] = 60;
        p.hero(0).stash.items.add(Slot.of(Item.ICE, 2));
        p.run.ask(0, Run.SEND_ITEM, 0);
        p.run.ask(0, Run.SEND_ITEM, 1);
        p.run.ask(0, Run.SEND_GUN, Run.BAG + 7);
        p.run.ask(0, Run.SEND_AMMO, 2);
        p.run.ask(0, Run.SEND_AMMO, 9);
        p.tick(1);
        assertEquals(List.of(Slot.of(Item.ICE, 3), Slot.of(Item.ICE, 2)), p.stash[0].items);
        assertEquals(List.of(gun, spare), p.stash[0].guns);
        assertEquals(60, p.stash[0].ammo[2]);
        assertEquals(100, b.ammo[3]);
        assertEquals(0, b.ammo[2]);
        assertNull(b.bag[0]);
        assertNull(b.bag[7]);
        assertEquals(2, b.bag[4].count());
        p.hero(0).stash.guns.remove(1);
        b.ammo[3] = 0;
        // all of it but the gun in hand and the ammo everyone begins with
        b.guns[1] = b.guns[2] = gun;
        b.gun = 1;
        p.keys[0].gun = 1;
        p.hero(0).coins = 5;
        p.run.ask(0, Run.SEND_ALL, 0);
        p.tick(1);
        assertEquals(82, p.stash[0].coins);
        assertEquals(150, p.stash[0].ammo[0]);
        assertEquals(2, p.stash[0].guns.size());
        assertEquals(List.of(Slot.of(Item.ICE, 3), Slot.of(Item.ICE, 3), Slot.of(Item.ICE, 1)), p.stash[0].items);
        assertEquals(gun, b.guns[1]);
        assertNull(b.guns[2]);
        // what is home is safe: only what they have on them is lost
        p.fall(0);
        p.leave(1);
        p.tick(3);
        assertEquals(82, p.hero(0).stash.coins);
        assertEquals(2, p.hero(0).stash.guns.size());
    }

    @Test
    void theNextRoomIsUnlikeTheLast() {
        int rooms = 0, alike = 0, foul = 0;
        Set<Site.Style> styles = EnumSet.noneOf(Site.Style.class);
        Set<Site.Size> sizes = EnumSet.noneOf(Site.Size.class);
        for (int r = 0; r < 20; r++) {
            Run run = new Run(Layout.of(Site.GATEHOUSE), t -> {}, 900 + r);
            Random n = new Random(r);
            Site was = null;
            int party = r % 2 == 0 ? 1 : 8;
            for (int i = 1; i <= 50; i++, rooms++) {
                List<Site> offered = new ArrayList<>();
                for (int k = 0; k < 3; k++) offered.add(run.choose(i, party, offered));
                // there is something to choose, and nothing too large for so few
                assertFalse(offered.get(0).style() == offered.get(1).style() && offered.get(1).style() == offered.get(2).style() && offered.get(0).size() == offered.get(1).size(), "all doors lead to the same: " + offered);
                for (Site s : offered) assertTrue(s.size().players <= party && (i >= 4 || !s.foul()), s + " as room " + i + " for " + party);
                Site s = offered.get(n.nextInt(3));
                if (was != null && s.style() == was.style()) alike++;
                if (s.foul()) foul++;
                styles.add(s.style());
                sizes.add(s.size());
                run.remember(was = s);
            }
        }
        assertTrue(alike < rooms * 0.04, alike + " of " + rooms + " were of the same kind as the one before");
        assertEquals(EnumSet.allOf(Site.Style.class), styles);
        assertEquals(EnumSet.complementOf(EnumSet.of(Site.Size.GATEHOUSE, Site.Size.LAIR)), sizes);
        assertTrue(foul > rooms * 0.22 && foul < rooms * 0.40, foul + " of " + rooms + " had fog and mud");
    }

    @Test
    void whatWaitsAtHomeCanBeTakenAlongAndComesBackIfOneStays() {
        Stash home = new Stash();
        Gun gun = Gun.even(Gun.Kind.PISTOL, 0.8);
        home.guns.add(gun);
        home.ammo[0] = 250;
        home.coins = 500;
        Party p = new Party(13, 1);
        p.join(1, home);
        p.tick(4);
        assertEquals(500, p.stash[1].coins);
        Body b = p.arena(1).body(1);
        double[] chest = p.run.gate().room.chest;
        p.run.ask(1, Run.TAKE_GUN, 0);
        p.tick(1);
        assertNull(b.guns[1], "taken from the other end of the house");
        b.stand(chest[0], chest[1], chest[2] + 1.5, 0);
        p.run.ask(1, Run.TAKE_GUN, 0);
        p.run.ask(1, Run.TAKE_AMMO, 0);
        p.run.ask(1, Run.TAKE_GUN, 0);
        p.tick(1);
        assertEquals(gun, b.guns[1]);
        assertEquals(gun.magazine, b.loaded[1]);
        assertEquals(400, b.ammo[0]);
        assertEquals(150, p.stash[1].ammo[0]);
        assertTrue(p.stash[1].guns.isEmpty());
        // off home before a run began: back into the chest with it
        Stash[] last = {null};
        p.leave(1);
        last[0] = p.stash[1];
        assertEquals(List.of(gun), last[0].guns);
        assertEquals(250, last[0].ammo[0]);
        assertEquals(500, last[0].coins);
    }

    @Test
    void theShopHasSixGunsNewEachTimeAndTakesCoinsFromTheChest() {
        Stash home = new Stash();
        home.coins = 715;
        home.room = 12;
        Party p = new Party(15, 0);
        p.join(1, home);
        p.tick(4);
        Gun[] offers = p.stash[1].offers.clone();
        double bright = 0;
        for (Gun g : offers) bright += g.bright() / 6;
        Gun[] poor = new Stash().offers;
        assertNull(poor[0]);
        assertTrue(bright > 0.35, "as bright as in the deepest room they have been to: " + bright);
        // some that they can afford
        Stash t = p.hero(1).stash;
        for (int i = 0; i < 6; i++) t.offers[i] = Gun.even(Gun.Kind.values()[i], i == 5 ? 0.9 : 0.5);
        Body b = p.arena(1).body(1);
        double[] shop = p.run.gate().room.shop;
        p.run.ask(1, Run.BUY_GUN, 0);
        p.tick(1);
        assertEquals(715, t.coins, "bought from the other end of the house");
        b.stand(shop[0], shop[1], shop[2] + 1.8, 0);
        int one = t.offers[0].price();
        assertEquals(220, one, 5);
        Gun first = t.offers[0], second = t.offers[1], third = t.offers[2];
        p.run.ask(1, Run.BUY_GUN, 0);
        p.run.ask(1, Run.BUY_GUN, 0);
        p.run.ask(1, Run.BUY_GUN, 5);
        p.tick(1);
        assertEquals(715 - one, p.stash[1].coins, "once, and not what is too dear");
        assertEquals(first, b.guns[1]);
        assertNull(p.stash[1].offers[0]);
        p.run.ask(1, Run.BUY_GUN, 1);
        p.run.ask(1, Run.BUY_GUN, 2);
        p.tick(1);
        assertEquals(second, b.guns[2]);
        assertEquals(Slot.of(third, third.magazine, Ammo.KINETIC), b.bag[0], "with both hands full it goes into the bag");
        assertEquals(40, p.stash[1].coins);
        p.run.ask(1, Run.BUY_AMMO, 2);
        p.run.ask(1, Run.BUY_AMMO, 2);
        p.run.ask(1, Run.BUY_AMMO, 2);
        p.tick(1);
        assertEquals(200, b.ammo[2]);
        assertEquals(0, p.stash[1].coins);
        // what one takes along from home may be lost: out they go with it
        p.go(0);
        b = p.arena(1).body(1);
        assertEquals(second, b.guns[2]);
        assertEquals(200, b.ammo[2]);
        p.run.ask(1, Run.BUY_AMMO, 1);
        p.tick(1);
        assertEquals(0, b.ammo[1]);
        // home again: there are others
        p.fall(1);
        p.until(() -> p.seat(1).state == Arena.UP, 4 * RATE);
        p.fall(1);
        p.until(() -> p.run.number() == 0, 11 * RATE);
        int same = 0;
        for (Gun g : p.stash[1].offers) {
            assertNotNull(g);
            for (Gun o : offers) if (g.equals(o)) same++;
        }
        assertEquals(0, same);
        assertTrue(p.stash[1].guns.isEmpty());
    }

    @Test
    void itemsGoFromTheChestIntoTheBagAndBack() {
        Stash home = new Stash();
        home.items.add(Slot.of(Item.HEALTH, 3));
        home.items.add(Slot.of(Item.SPEED, 2));
        for (int i = 0; i < Stash.GUNS; i++) home.guns.add(Gun.even(Gun.Kind.SMG, 0.4 + i * 0.05));
        Party p = new Party(16, 0);
        p.join(1, home);
        p.tick(4);
        Body b = p.arena(1).body(1);
        double[] chest = p.run.gate().room.chest;
        b.stand(chest[0], chest[1], chest[2] + 1.5, 0);
        b.bag[0] = Slot.of(Item.HEALTH, 1);
        for (int i = 2; i < Hands.SLOTS; i++) b.bag[i] = i < 9 ? Slot.of(Item.FIRE, 3) : Slot.of(Gun.even(Gun.Kind.PISTOL, 0.2), 3, Ammo.ICE);
        p.run.ask(1, Run.TAKE_ITEM, 0);
        p.run.ask(1, Run.TAKE_ITEM, 0);
        p.tick(1);
        assertEquals(Slot.of(Item.HEALTH, 3), b.bag[0]);
        assertEquals(Slot.of(Item.HEALTH, 1), b.bag[1]);
        assertEquals(List.of(Slot.of(Item.SPEED, 2)), p.stash[1].items, "there is no room for these");
        // one for the one in hand, when there is no hand and no slot free
        b.guns[1] = b.guns[2] = Gun.even(Gun.Kind.LMG, 0.5);
        b.loads[1] = b.loads[2] = Ammo.KINETIC;
        b.gun = 1;
        p.keys[1].gun = 1;
        Gun want = home.guns.get(9);
        p.run.ask(1, Run.TAKE_GUN, 9);
        p.tick(1);
        assertEquals(want, b.held());
        assertEquals(Gun.Kind.LMG, p.stash[1].guns.get(9).kind);
        assertEquals(10, p.stash[1].guns.size());
        // whoever leaves has it all back in the chest, and a gun it has no room for is worth half its price
        int coins = p.stash[1].coins, half = (want.price() + Gun.even(Gun.Kind.LMG, 0.5).price() + Gun.even(Gun.Kind.PISTOL, 0.2).price()) / 2;
        p.leave(1);
        assertEquals(10, p.stash[1].guns.size());
        assertEquals(coins + half, p.stash[1].coins, 2);
        assertEquals(7, p.stash[1].items.stream().filter(s -> s.item() == Item.FIRE).count());
        assertEquals(2, p.stash[1].items.stream().filter(s -> s.item() == Item.HEALTH).count());
    }

    @Test
    void whoeverLeavesInTheMiddleOfARunKeepsHalfTheirCoins() {
        Party p = new Party(14, 2);
        p.go(0);
        p.hero(1).coins = 75;
        p.hero(1).score = 40;
        p.arena(1).body(1).guns[1] = Gun.even(Gun.Kind.PISTOL, 0.8);
        p.leave(1);
        assertEquals(37, p.stash[1].coins);
        assertEquals(40, p.stash[1].score);
        assertTrue(p.stash[1].guns.isEmpty());
        assertEquals(1, p.run.number(), "the others go on");
        // and when the last one leaves there is no run any more
        p.leave(0);
        assertEquals(0, p.run.number());
        p.join(2, new Stash());
        p.tick(4);
        assertTrue(p.doors[2].size() >= 2);
    }

    // ---- all of it

    /** Bots on a line of their own each: everything comes late, and some of the packets not at all. */
    @Test
    void botsPlayRoomAfterRoomOverABadLine() {
        int all = 3;
        Random random = new Random(5);
        Run run = new Run(Layout.of(Site.GATEHOUSE), Runnable::run, 21);
        double[] time = {1000};
        record Late(double due, Runnable what) {}
        List<ArrayDeque<Late>> sure = new ArrayList<>(), down = new ArrayList<>(), up = new ArrayList<>();
        Trip[] trips = new Trip[all];
        Wits[] wits = new Wits[all];
        Over[] over = {null};
        for (int i = 0; i < all; i++) {
            int k = i;
            sure.add(new ArrayDeque<>());
            down.add(new ArrayDeque<>());
            up.add(new ArrayDeque<>());
            trips[i] = new Trip(i, w -> {
                byte[] b = w.toBytes();
                if (random.nextDouble() > 0.03) up.get(k).add(new Late(time[0] + 0.04, () -> run.received(k, b)));
            });
            wits[i] = new Wits(60 + i, 0.8);
            run.join(i, "Bot " + i, new Stash(), new Run.Guest() {
                @Override public void send(Wire.Writer w) {
                    byte[] b = w.toBytes();
                    if (random.nextDouble() > 0.03) down.get(k).add(new Late(time[0] + 0.04, () -> trips[k].received(b, time[0])));
                }
                private void surely(Runnable what) {
                    sure.get(k).add(new Late(time[0] + 0.05, what));
                }
                @Override public void place(Place p) { surely(() -> trips[k].place(p)); }
                @Override public void doors(int visit, List<Door> d, double[] s) { surely(() -> trips[k].doors(visit, d, s)); }
                @Override public void stash(Stash s) { surely(() -> trips[k].stash(s)); }
                @Override public void over(Over o) {
                    surely(() -> trips[k].over(o));
                    over[0] = o;
                }
            });
        }
        int right = 0, t = 0;
        for (; t < 12 * 60 * RATE && run.number() < 5 && over[0] == null; t++) {
            time[0] += Motion.TICK;
            for (int i = 0; i < all; i++) {
                for (var q : List.of(sure.get(i), down.get(i), up.get(i))) while (!q.isEmpty() && q.peekFirst().due <= time[0]) q.pollFirst().what.run();
            }
            run.tick();
            for (int i = 0; i < all; i++) {
                Play was = trips[i].play();
                // (a room takes a moment to make: here everyone waits for it)
                while (trips[i].waits() && !trips[i].update()) Thread.onSpinWait();
                assertNull(trips[i].trouble());
                Play p = trips[i].play();
                if (p == null) continue;
                if (was != null && was != p) right += was.corrections();
                Keys k = wits[i].think(p, Motion.TICK);
                p.update(Motion.TICK, time[0], k);
                wits[i].taken();
            }
        }
        assertNull(over[0], () -> "three good bots lost in room " + (over[0].rooms() + 1));
        assertEquals(5, run.number());
        for (int i = 0; i < all; i++) {
            Hero h = run.hero(i);
            assertTrue(h.score > 1000 && h.kills > 5, "bot " + i + ": " + h.score + " points, " + h.kills + " beaten");
            assertEquals(h.score, trips[i].play().stat(i).score, 200);
        }
        double minutes = all * t / 60.0 / RATE;
        assertTrue(right < 3 * minutes, right + " times put right in " + minutes + " minutes");
    }
}
