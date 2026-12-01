package com.larsons.game.mp;

import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Session;

import java.util.Random;

/**
 * A player the program runs, for trying a lobby out alone ({@code
 * --bots=N}): it joins like anyone, in a look picked at random, and wanders
 * the arcade - walking to a spot, standing a while, now and then waving,
 * dancing, hopping or saying something.
 */
final class Bot implements AutoCloseable {

    private static final String[] NAMES = {"Pixel", "Joy", "Neon", "Turbo", "Glitch", "Combo", "Arcadia", "Bit",
            "Chip", "Dash", "Echo", "Fizz", "Gizmo", "Hex", "Ion"};
    private static final String[] HELLOS = {"hi all!", "hey everyone", "hello hello", "made it!", "evening, arcade"};
    private static final String[] LINES = {"this carpet though", "anyone up for air hockey?", "the claw machine is rigged",
            "need more tokens", "first one to the prizes wins", "nice look!", "who's hosting tonight?",
            "I could live in here", "high score or bust", "brb, snacks", "gg", "love the neon"};

    private final String host, name;
    private final int port;
    private final Appearance look;
    private Session session;
    private double delay;
    private final World world;
    private final Random random;
    private final PlayerInput want = new PlayerInput();
    private double tx, tz, wait, stuck, lastDist, yaw, hello;
    private boolean walking, started;

    /** Player number {@code n}, joining {@code host}:{@code port} once {@code delay} seconds have gone by. */
    Bot(String host, int port, int n, World world, double delay) {
        this.host = host;
        this.port = port;
        this.world = world;
        this.delay = delay;
        this.random = new Random(n * 7919L + 17);
        this.name = NAMES[n % NAMES.length];
        String body = random.nextBoolean() ? Appearance.FEMININE : Appearance.MASCULINE;
        this.look = Cosmetics.random(body, random);
        wait = 0.5 + random.nextDouble() * 2;
        hello = random.nextDouble() < 0.6 ? 1 + random.nextDouble() * 3 : -1;
    }

    void update(double dt) {
        if (session == null) {
            delay -= dt;
            if (delay > 0) return;
            session = Session.join(host, port, name, look);
        }
        PlayerState me = session.meNow();
        if (me != null) think(dt, me);
        session.update(dt, want);
    }

    private void think(double dt, PlayerState me) {
        if (!started) {
            yaw = session.spawnYaw();
            started = true;
        }
        if (hello > 0 && (hello -= dt) <= 0) session.say(HELLOS[random.nextInt(HELLOS.length)]);
        want.buttons = 0;
        if (!walking) {
            want.moveX = 0;
            want.moveZ = 0;
            wait -= dt;
            if (wait <= 0) {
                // somewhere to go, in the open part of the room
                tx = world.minX + 2 + random.nextDouble() * (world.maxX - world.minX - 4);
                tz = world.minZ + 2 + random.nextDouble() * (world.maxZ - world.minZ - 4);
                walking = true;
                stuck = 0;
                lastDist = Double.MAX_VALUE;
            }
        } else {
            double dx = tx - me.x, dz = tz - me.z, d = Math.hypot(dx, dz);
            double want0 = Math.atan2(dx, dz);
            yaw += Math.IEEEremainder(want0 - yaw, 2 * Math.PI) * Math.min(1, dt * 4);
            want.moveZ = 1;
            want.moveX = 0;
            if (random.nextDouble() < dt * 0.15) want.buttons |= PlayerInput.JUMP;
            if (d < lastDist - 0.05) {
                lastDist = d;
                stuck = 0;
            } else {
                stuck += dt;
            }
            if (d < 0.8 || stuck > 1.5) {
                walking = false;
                want.moveZ = 0;
                wait = 2 + random.nextDouble() * 5;
                if (random.nextDouble() < 0.45) {
                    Emote[] all = Emote.values();
                    want.emote = all[random.nextInt(all.length)].id;
                }
                if (random.nextDouble() < 0.12) session.say(LINES[random.nextInt(LINES.length)]);
            }
        }
        want.yaw = (float) yaw;
        want.pitch = 0;
    }

    /** Its way into the lobby (null until it starts to join). */
    Session session() {
        return session;
    }

    @Override
    public void close() {
        if (session != null) session.close();
    }
}
