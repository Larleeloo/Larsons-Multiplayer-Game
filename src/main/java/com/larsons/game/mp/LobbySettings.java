package com.larsons.game.mp;

import com.larsons.game.lobby.Appearance;
import com.larsons.game.net.Protocol;
import com.larsons.game.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The arcade's own settings, kept in {@code config/lobby.json}: who the
 * player is and how they look, how they host and where they last joined,
 * how the view handles, and the picture's colour. (The window, the frame
 * rate and the sound volumes are the engine's, in {@code config/settings.json}.)
 */
public final class LobbySettings {

    // --- the player
    /** The name of a player who has not picked one. */
    static final String DEFAULT_NAME = "Player";

    public String name = DEFAULT_NAME;
    public Appearance look = Cosmetics.defaults(Appearance.FEMININE);

    // --- hosting
    public int hostPort = Protocol.DEFAULT_PORT;
    public String serverName = "Larson's Arcade";
    public String welcome = "Welcome to the arcade!";
    public int maxPlayers = Protocol.MAX_PLAYERS;
    /** Whether the looter-shooter's runs in a lobby opened here are challenges: ammo has to be found. */
    public boolean challenge;

    // --- joining
    public String lastAddress = "";
    public int lastPort = Protocol.DEFAULT_PORT;
    /** Where the player has joined, newest first ("host:port"), at most {@link #RECENT}. */
    public final List<String> recent = new ArrayList<>();
    public static final int RECENT = 6;

    // --- the view and the controls
    /** How fast the mouse turns the view, 0..1 (a curve: see {@link #mouseRadiansPerPixel}). */
    public double mouseSensitivity = 0.45;
    /** How fast the right stick turns the view, 0..1. */
    public double padLookSpeed = 0.5;
    /** How strongly the controller shakes, 0 (not at all) to 1. */
    public double rumble = 0.7;
    public boolean invertY;
    /** The horizontal field of view, degrees. */
    public double fov = 90;
    /** Seen through one's own eyes ("first") or from behind ("third"). */
    public String view = "first";
    public boolean headBob = true;
    public boolean showNames = true;
    /** Seconds a chat line stays on screen when the chat is not open. */
    public double chatSeconds = 12;

    // --- the picture
    /** How well the looter-shooter's rooms are drawn ("low" to "ultra"); empty: as suits the graphics card. */
    public String worldQuality = "";
    public double renderScale = 1;
    public boolean bloom = true;
    public double bloomStrength = 0.08;
    public double brightness, contrast = 1, saturation = 1.08, gamma = 2.2;
    /** Colour vision help: 0 none, 1 protanopia, 2 deuteranopia, 3 tritanopia. */
    public int colorFilter;
    public String colorPreset = "Arcade";

    private final Path file;

    public LobbySettings(Path file) {
        this.file = file;
    }

    /** Radians the view turns for a pixel of mouse movement. */
    public double mouseRadiansPerPixel() {
        return 0.0004 + Math.pow(Math.max(0, Math.min(1, mouseSensitivity)), 2) * 0.006;
    }

    /** Radians a second the view turns with the right stick pushed all the way. */
    public double padRadiansPerSecond() {
        return 1.2 + Math.max(0, Math.min(1, padLookSpeed)) * 4.0;
    }

    public boolean thirdPerson() {
        return "third".equals(view);
    }

    /** Remember joining {@code host}:{@code port} (first in the list of recent places). */
    public void joined(String host, int port) {
        lastAddress = host;
        lastPort = port;
        String entry = host + ":" + port;
        recent.remove(entry);
        recent.add(0, entry);
        while (recent.size() > RECENT) recent.remove(recent.size() - 1);
    }

    // ------------------------------------------------------------------ the file

    public static LobbySettings load(Path file) {
        LobbySettings s = new LobbySettings(file);
        if (file != null && Files.isRegularFile(file)) {
            try {
                s.read(Json.asObject(Json.parse(Files.readString(file, StandardCharsets.UTF_8))));
            } catch (IOException | RuntimeException e) {
                System.err.println("[lobby] ignoring " + file + ": " + e.getMessage());
            }
        }
        return s;
    }

    void read(Map<String, Object> j) {
        if (j == null) return;
        name = Protocol.cleanName(Json.str(j, "name", name));
        if (name.isEmpty()) name = DEFAULT_NAME;
        look = Cosmetics.clean(Appearance.parse(Json.str(j, "look", look.toLine())));
        hostPort = port(Json.num(j, "hostPort", hostPort), Protocol.DEFAULT_PORT);
        serverName = Json.str(j, "serverName", serverName);
        welcome = Json.str(j, "welcome", welcome);
        maxPlayers = (int) clamp(Json.num(j, "maxPlayers", maxPlayers), 2, Protocol.MAX_PLAYERS);
        challenge = Json.bool(j, "challenge", challenge);
        lastAddress = Json.str(j, "lastAddress", lastAddress);
        lastPort = port(Json.num(j, "lastPort", lastPort), Protocol.DEFAULT_PORT);
        recent.clear();
        if (j.get("recent") instanceof List<?> l) {
            for (Object o : l) if (o instanceof String str && !str.isBlank() && recent.size() < RECENT) recent.add(str);
        }
        mouseSensitivity = clamp(Json.num(j, "mouseSensitivity", mouseSensitivity), 0, 1);
        padLookSpeed = clamp(Json.num(j, "padLookSpeed", padLookSpeed), 0, 1);
        rumble = clamp(Json.num(j, "rumble", rumble), 0, 1);
        invertY = Json.bool(j, "invertY", invertY);
        fov = clamp(Json.num(j, "fov", fov), 60, 120);
        view = "third".equals(Json.str(j, "view", view)) ? "third" : "first";
        headBob = Json.bool(j, "headBob", headBob);
        showNames = Json.bool(j, "showNames", showNames);
        chatSeconds = clamp(Json.num(j, "chatSeconds", chatSeconds), 3, 60);
        worldQuality = Json.str(j, "worldQuality", worldQuality);
        renderScale = clamp(Json.num(j, "renderScale", renderScale), 0.5, 1.5);
        bloom = Json.bool(j, "bloom", bloom);
        bloomStrength = clamp(Json.num(j, "bloomStrength", bloomStrength), 0, 0.3);
        brightness = clamp(Json.num(j, "brightness", brightness), -0.3, 0.3);
        contrast = clamp(Json.num(j, "contrast", contrast), 0.6, 1.5);
        saturation = clamp(Json.num(j, "saturation", saturation), 0, 2);
        gamma = clamp(Json.num(j, "gamma", gamma), 1.6, 2.8);
        colorFilter = (int) clamp(Json.num(j, "colorFilter", colorFilter), 0, 3);
        colorPreset = Json.str(j, "colorPreset", colorPreset);
    }

    Map<String, Object> json() {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("name", name);
        j.put("look", look.toLine());
        j.put("hostPort", hostPort);
        j.put("serverName", serverName);
        j.put("welcome", welcome);
        j.put("maxPlayers", maxPlayers);
        j.put("challenge", challenge);
        j.put("lastAddress", lastAddress);
        j.put("lastPort", lastPort);
        j.put("recent", new ArrayList<Object>(recent));
        j.put("mouseSensitivity", mouseSensitivity);
        j.put("padLookSpeed", padLookSpeed);
        j.put("rumble", rumble);
        j.put("invertY", invertY);
        j.put("fov", fov);
        j.put("view", view);
        j.put("headBob", headBob);
        j.put("showNames", showNames);
        j.put("chatSeconds", chatSeconds);
        j.put("worldQuality", worldQuality);
        j.put("renderScale", renderScale);
        j.put("bloom", bloom);
        j.put("bloomStrength", bloomStrength);
        j.put("brightness", brightness);
        j.put("contrast", contrast);
        j.put("saturation", saturation);
        j.put("gamma", gamma);
        j.put("colorFilter", colorFilter);
        j.put("colorPreset", colorPreset);
        return j;
    }

    public void save() {
        if (file == null) return;
        try {
            Path dir = file.toAbsolutePath().getParent();
            if (dir != null) Files.createDirectories(dir);
            Files.writeString(file, Json.stringify(json()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[lobby] cannot save " + file + ": " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ colour presets

    /** A named look for the picture: brightness, contrast, saturation, gamma, bloom. */
    public record ColorPreset(String name, double brightness, double contrast, double saturation, double gamma,
                              double bloom) {}

    public static final List<ColorPreset> PRESETS = List.of(
            new ColorPreset("Arcade", 0, 1.0, 1.08, 2.2, 0.08),
            new ColorPreset("Natural", 0, 1.0, 1.0, 2.2, 0.05),
            new ColorPreset("Vivid", 0.02, 1.12, 1.35, 2.2, 0.11),
            new ColorPreset("Soft", 0.04, 0.88, 0.9, 2.3, 0.06),
            new ColorPreset("Bright", 0.10, 1.0, 1.05, 2.0, 0.07),
            new ColorPreset("Noir", 0, 1.2, 0.0, 2.2, 0.06));

    /** Put {@code p}'s colour in. */
    public void use(ColorPreset p) {
        colorPreset = p.name();
        brightness = p.brightness();
        contrast = p.contrast();
        saturation = p.saturation();
        gamma = p.gamma();
        bloomStrength = p.bloom();
    }

    private static double clamp(double v, double lo, double hi) {
        return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }

    private static int port(double v, int fallback) {
        int p = (int) v;
        return Protocol.validPort(p) ? p : fallback;
    }
}
