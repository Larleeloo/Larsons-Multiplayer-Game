package com.larsons.game.mp;

import com.larsons.game.core.Settings;
import com.larsons.game.net.Addresses;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * A lobby with no window: {@code --server} on the command line (the
 * "Run Dedicated Server" profile, or {@code java -jar ... --server}). It
 * reads the room from the arcade's model, opens the lobby and says what
 * happens; type {@code help} for its commands.
 *
 * <pre>
 *   --server [--port=7777] [--name="Larson's Arcade"] [--welcome="Hi!"] [--max=16]
 * </pre>
 * What is not given comes from {@code config/lobby.json} (the host screen's last choices).
 */
public final class DedicatedServer {

    private DedicatedServer() {}

    public static void main(String[] args) {
        Settings settings = Settings.load();
        LobbySettings ls = LobbySettings.load(settings.config.resolve("lobby.json"));
        int port = ls.hostPort, max = ls.maxPlayers;
        String name = ls.serverName, welcome = ls.welcome;
        for (String a : args) {
            String v = a.contains("=") ? a.substring(a.indexOf('=') + 1) : "";
            try {
                if (a.startsWith("--port=")) port = Integer.parseInt(v.trim());
                else if (a.startsWith("--max=")) max = Integer.parseInt(v.trim());
            } catch (NumberFormatException e) {
                System.err.println("Ignoring " + a + ": not a number.");
            }
            if (a.startsWith("--name=")) name = v;
            else if (a.startsWith("--welcome=")) welcome = v;
        }
        if (!Protocol.validPort(port)) {
            System.err.println("The port must be a number from " + Protocol.MIN_PORT + " to " + Protocol.MAX_PORT + ".");
            System.exit(2);
            return;
        }
        RoomLayout room = RoomLayout.readOrFallback(settings.assets.resolve("models").resolve(Assets.ROOM));
        Server server;
        try {
            server = Server.start(new Server.Config(port, name, welcome, max, 60), room.world);
        } catch (IOException e) {
            System.err.println(e.getMessage());
            System.exit(1);
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "lobby-close"));
        System.out.println("Larson's Arcade - a lobby with no window. Type help for the commands.");
        List<String> lan = Addresses.lan();
        System.out.println("  On your network: " + (lan.isEmpty() ? "(none found)" : String.join(", ", lan)) + "  port "
                + port);
        String pub = Addresses.publicAddress().join();
        System.out.println("  Over the internet: " + (pub == null ? "(could not be found)" : pub) + "  port " + port
                + " - forward it (TCP and UDP) on your router to this computer.");

        Thread input = new Thread(() -> commands(server), "lobby-commands");
        input.setDaemon(true);
        input.start();
        // (the lobby prints what happens itself, each line marked [lobby])
        while (server.running()) {
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                break;
            }
        }
        server.close();
    }

    private static void commands(Server server) {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        try {
            for (String line; (line = in.readLine()) != null; ) {
                String l = line.strip();
                if (l.isEmpty()) continue;
                String cmd = l.split("\\s+", 2)[0].toLowerCase(java.util.Locale.ROOT);
                String rest = l.contains(" ") ? l.substring(l.indexOf(' ') + 1).strip() : "";
                switch (cmd) {
                    case "help", "?" -> System.out.println("""
                              players          who is here (id, name, address, ping)
                              say <text>       a line to everyone, from the host
                              kick <id> [why]  send a player away
                              stop             close the lobby (quit, exit too)""");
                    case "players", "who", "list" -> {
                        var ps = server.players();
                        if (ps.isEmpty()) System.out.println("No one is here.");
                        for (Server.PlayerInfo p : ps) {
                            System.out.printf("  %2d  %-20s %-22s %s%n", p.id(), p.name(), p.address(),
                                    p.pingMs() < 0 ? "-" : p.pingMs() + " ms" + (p.udp() ? "" : " (TCP)"));
                        }
                    }
                    case "say" -> server.say(rest);
                    case "kick" -> {
                        String[] parts = rest.split("\\s+", 2);
                        try {
                            server.kick(Integer.parseInt(parts[0]), parts.length > 1 ? parts[1] : "");
                        } catch (NumberFormatException e) {
                            System.out.println("kick <id> [why] - the id from players");
                        }
                    }
                    case "stop", "quit", "exit" -> {
                        server.close();
                        return;
                    }
                    default -> System.out.println("Unknown command " + cmd + " - type help.");
                }
            }
        } catch (IOException e) {
            // no console: the lobby runs on until the program is stopped
        }
    }
}
