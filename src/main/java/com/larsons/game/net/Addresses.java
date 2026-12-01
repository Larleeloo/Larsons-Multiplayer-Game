package com.larsons.game.net;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * The addresses a host gives out, and the address a player types in.
 *
 * <p>A host has two: the one on their own network ({@link #lan}, like
 * 192.168.1.20), which players in the same house use, and the one the
 * internet sees ({@link #publicAddress}, their router's), which everyone
 * else uses - and which only reaches the host once the router forwards the
 * lobby's port to the host's computer.
 */
public final class Addresses {

    private Addresses() {}

    /** Where to join: a host name or IP address, and a port. */
    public record Target(String host, int port) {
        @Override
        public String toString() {
            return (host.contains(":") ? "[" + host + "]" : host) + ":" + port;
        }
    }

    /**
     * What a player typed, read leniently: {@code 203.0.113.7}, {@code
     * 203.0.113.7:7777}, {@code myarcade.ddns.net:7777}, {@code [2001:db8::1]:7777}
     * or a bare IPv6 address. {@code port} is used when none is given.
     *
     * @throws IllegalArgumentException with a message fit to show
     */
    public static Target parse(String typed, int port) {
        String s = typed == null ? "" : typed.trim();
        s = s.replaceFirst("^[a-zA-Z]+://", "");            // a pasted link
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (s.isEmpty()) throw new IllegalArgumentException("Type the host's address first.");
        String host = s;
        if (s.startsWith("[")) {
            int close = s.indexOf(']');
            if (close < 0) throw new IllegalArgumentException("An IPv6 address in [ ] is missing its ].");
            host = s.substring(1, close);
            String rest = s.substring(close + 1);
            if (rest.startsWith(":")) port = port(rest.substring(1));
            else if (!rest.isEmpty()) throw new IllegalArgumentException("Could not read \"" + typed + "\".");
        } else if (s.indexOf(':') >= 0 && s.indexOf(':') == s.lastIndexOf(':')) {
            int colon = s.indexOf(':');
            host = s.substring(0, colon);
            port = port(s.substring(colon + 1));
        }
        if (host.isEmpty()) throw new IllegalArgumentException("Type the host's address before the port.");
        if (!host.matches("[A-Za-z0-9.\\-_:%]+")) {
            throw new IllegalArgumentException("\"" + host + "\" is not an address: it is numbers like"
                    + " 203.0.113.7, or a name like myarcade.ddns.net.");
        }
        if (port < 1 || port > 65535) throw new IllegalArgumentException("The port must be a number from 1 to 65535.");
        return new Target(host, port);
    }

    private static int port(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\"" + s + "\" is not a port number.");
        }
    }

    /**
     * This computer's addresses on its own networks (192.168.x.x, 10.x.x.x,
     * 172.16-31.x.x), the likeliest first: what players in the same house use.
     */
    public static List<String> lan() {
        List<InetAddress> found = new ArrayList<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback() || nic.isPointToPoint()) continue;
                String name = (nic.getDisplayName() + " " + nic.getName()).toLowerCase(Locale.ROOT);
                boolean virtual = nic.isVirtual() || name.contains("virtual") || name.contains("vmware")
                        || name.contains("vbox") || name.contains("docker") || name.contains("vethernet")
                        || name.contains("hyper-v") || name.contains("wsl") || name.startsWith("br-")
                        || name.contains("tailscale") || name.contains("zerotier");
                for (InetAddress a : Collections.list(nic.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress() && !virtual) found.add(a);
                }
            }
        } catch (SocketException e) {
            // no list, then
        }
        found.sort(Comparator.comparingInt(Addresses::rank));
        List<String> out = new ArrayList<>();
        for (InetAddress a : found) if (!out.contains(a.getHostAddress())) out.add(a.getHostAddress());
        return out;
    }

    /** Home routers hand out 192.168 most often, then 10, then 172.16-31. */
    private static int rank(InetAddress a) {
        byte[] b = a.getAddress();
        int first = b[0] & 0xFF;
        if (first == 192) return 0;
        if (first == 10) return 1;
        return 2;
    }

    /** Whether {@code host} is this computer, or a private address (so a port forward is not what is missing). */
    public static boolean isLocal(String host) {
        try {
            InetAddress a = InetAddress.getByName(host);
            return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()
                    || (a instanceof Inet6Address && (a.getAddress()[0] & 0xFE) == 0xFC);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * The address the internet sees this computer at (its router's), asked
     * of a small public service in the background; null when it cannot be
     * found (no internet, or the service is down).
     */
    public static CompletableFuture<String> publicAddress() {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
        HttpRequest ask = HttpRequest.newBuilder(URI.create("https://api.ipify.org"))
                .timeout(Duration.ofSeconds(5)).header("User-Agent", "arcade-lobby").GET().build();
        return http.sendAsync(ask, HttpResponse.BodyHandlers.ofString())
                .thenApply(r -> {
                    String ip = r.body() == null ? "" : r.body().trim();
                    return r.statusCode() == 200 && ip.matches("[0-9a-fA-F.:]{3,45}") ? ip : null;
                })
                .exceptionally(e -> null);
    }
}
