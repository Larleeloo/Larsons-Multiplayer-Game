package com.larsons.game.mp;

import com.larsons.game.GameVersion;
import com.larsons.game.account.SaveFolder;
import com.larsons.game.account.Vault;
import com.larsons.game.core.Settings;
import com.larsons.game.net.Addresses;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * A lobby with no window: {@code --server} on the command line (the
 * "Run Dedicated Server" profile, or {@code java -jar ... --server}). It
 * reads the room from the arcade's model, opens the lobby and says what
 * happens; type {@code help} for its commands.
 *
 * <pre>
 *   --server [--port=7777] [--name="Larson's Arcade"] [--welcome="Hi!"] [--max=16] [--saves=folder]
 * </pre>
 * What is not given comes from {@code config/lobby.json} (the host screen's last choices).
 * The players' accounts are kept encrypted in the save folder's {@code host}
 * folder (see {@link SaveFolder}), the same one the host screen uses.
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
        RoomLayout room = RoomLayout.readRooms(settings.assets.resolve("models"));
        Server server;
        try {
            Vault vault = Vault.open(SaveFolder.hostFolder());
            server = Server.start(new Server.Config(port, name, welcome, max, 60), room.world, vault);
            server.jukeboxFolder(settings.soundsDir());
        } catch (IOException e) {
            System.err.println(e.getMessage());
            System.exit(1);
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "lobby-close"));
        System.out.println("Larson's Arcade " + GameVersion.label() + " - a lobby with no window. Type help for the"
                + " commands.");
        System.out.println("  Players need version " + GameVersion.NUMBER + " to join. Their accounts are kept"
                + " encrypted in " + server.vaultFolder());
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

    /** Two whole numbers, tokens and tickets (null: they are not). */
    private static long[] amounts(String tokens, String tickets) {
        try {
            return new long[]{Long.parseLong(tokens), Long.parseLong(tickets)};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The give and giveall commands: {@code who} null for everyone in the lobby. */
    private static void give(Server server, String who, long[] n) {
        if (n[0] == 0 && n[1] == 0) {
            System.out.println("Nothing to give.");
        } else if (Math.abs(n[0]) > Server.MAX_GIFT || Math.abs(n[1]) > Server.MAX_GIFT) {
            System.out.printf(Locale.ROOT, "At most %,d of each at a time.%n", Server.MAX_GIFT);
        } else {
            server.give(who, n[0], n[1]);
        }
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
                              players             who is here (id, name, tokens, ping)
                              say <text>          a line to everyone, from the host
                              kick <id> [why]     send a player away
                              ban <id> [why]      send a player away for good: their account, and the address
                                                  they are on (the only address the lobby ever keeps)
                              bans                the bans, numbered
                              unban <number>      lift a ban (its number from bans)
                              accounts            every account: tokens, tickets, prizes, last seen
                              resetpin <name>     clear an account's PIN, for a player who forgot it: the next
                                                  sign-in to it sets a new one
                              give <name> <tokens> <tickets>
                                                  give an account tokens and tickets (a minus takes them back,
                                                  never below none): told at once if they are in the lobby,
                                                  or when they next join (give Ann 100 0)
                              giveall <tokens> <tickets>
                                                  the same to everyone in the lobby
                              looter on|off       open the looter-shooter at cabinet 3 (it is
                                                  still being made), or close it again
                              looter challenge on|off
                                                  its next runs are challenges: ammo does not come back
                                                  by itself, it has to be found
                              stop                close the lobby (quit, exit too)""");
                    case "players", "who", "list" -> {
                        var ps = server.players();
                        if (ps.isEmpty()) System.out.println("No one is here.");
                        for (Server.PlayerInfo p : ps) {
                            System.out.printf(Locale.ROOT, "  %2d  %-20s %,9d tokens  %s%s%n", p.id(), p.name(),
                                    p.tokens(), p.pingMs() < 0 ? "-" : p.pingMs() + " ms" + (p.udp() ? "" : " (TCP)"),
                                    p.cabinet() == null ? "" : "  at " + p.cabinet());
                        }
                    }
                    case "accounts" -> {
                        var as = server.accounts();
                        if (as.isEmpty()) System.out.println("No accounts yet: each player makes one when they first"
                                + " join.");
                        for (Server.AccountInfo a : as) {
                            System.out.printf(Locale.ROOT, "  %-20s %,9d tokens %,9d tickets %3d prizes  %s%s%s%n",
                                    a.name(), a.tokens(), a.tickets(), a.prizes(), ServerScreen.seen(a.lastSeen()),
                                    a.online() ? "  (in)" : "", a.banned() ? "  (banned)" : a.pinReset()
                                            ? "  (PIN reset)" : "");
                        }
                    }
                    case "ban" -> {
                        String[] parts = rest.split("\\s+", 2);
                        try {
                            server.ban(Integer.parseInt(parts[0]), parts.length > 1 ? parts[1] : "");
                        } catch (NumberFormatException e) {
                            System.out.println("ban <id> [why] - the id from players");
                        }
                    }
                    case "bans" -> {
                        var bs = server.bans();
                        if (bs.isEmpty()) System.out.println("No bans.");
                        for (Server.BanInfo b : bs) {
                            System.out.printf(Locale.ROOT, "  %2d  %-20s %s%s  %s%n", b.index(),
                                    b.account() == null ? "(an address)" : b.account(),
                                    b.address() ? "and their address" : "",
                                    b.why() == null || b.why().isBlank() ? "" : ": " + b.why(),
                                    ServerScreen.seen(b.when()));
                        }
                    }
                    case "unban" -> {
                        try {
                            server.unban(Integer.parseInt(rest.strip()));
                        } catch (NumberFormatException e) {
                            System.out.println("unban <number> - the number from bans");
                        }
                    }
                    case "resetpin" -> {
                        if (rest.isBlank()) System.out.println("resetpin <name> - the account's name");
                        else server.resetPin(rest);
                    }
                    case "give" -> {
                        // the name may have spaces: the last two words are the amounts
                        String[] parts = rest.split("\\s+");
                        long[] n = parts.length >= 3 ? amounts(parts[parts.length - 2], parts[parts.length - 1]) : null;
                        if (n == null) {
                            System.out.println("give <name> <tokens> <tickets> - a minus takes them back (give Ann 100 0)");
                        } else {
                            String who = rest.replaceFirst("\\s+\\S+\\s+\\S+$", "").strip();
                            give(server, who, n);
                        }
                    }
                    case "giveall" -> {
                        String[] parts = rest.split("\\s+");
                        long[] n = parts.length == 2 ? amounts(parts[0], parts[1]) : null;
                        if (n == null) System.out.println("giveall <tokens> <tickets> - a minus takes them back");
                        else give(server, null, n);
                    }
                    case "looter" -> {
                        String[] parts = rest.toLowerCase(Locale.ROOT).split("\\s+");
                        String last = parts[parts.length - 1];
                        boolean set = last.equals("on") || last.equals("off");
                        if (set && parts.length == 1) server.arena(last.equals("on"));
                        else if (set && parts.length == 2 && parts[0].equals("challenge")) server.arenaChallenge(last.equals("on"));
                        else System.out.println("looter on|off, looter challenge on|off");
                        System.out.println("The looter-shooter is " + (server.arenaWanted() ? "on" : "off") + ", its next run "
                                + (server.arenaChallenge() ? "a challenge: ammo has to be found." : "an ordinary one."));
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
