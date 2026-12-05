package com.larsons.game.net;

import com.larsons.game.audio.Mp3Decoder;
import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Songs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The lobby's jukebox, as the host keeps it: the songs it can play, the queue
 * of songs players have paid for, and the one playing.
 *
 * <p><b>Its songs.</b> Every MP3 in the sound folder's {@code jukebox/}
 * folder (and the folders in it), and any dropped straight into the sound
 * folder itself, each called exactly what its file is called ("song.mp3");
 * then the arcade's own twenty songs, by their titles ({@link Songs}). The
 * host reads how long each one is from its file ({@link Mp3Decoder#seconds});
 * each player hears a song from their own copy of the game, which is why the
 * game to share ({@code ./gradlew shareZip}) carries the jukebox's folder.
 * A song is known by its file's place in the sound folder, its id ({@code
 * jukebox/song.mp3}).
 *
 * <p><b>Paying.</b> Putting a song in the queue costs {@link #PRICE} token,
 * and skipping the one playing (anyone's) costs as much; the tokens are spent,
 * like a wager. The host takes them ({@code Server}); this keeps the queue and
 * its clock: each song starts {@link #LEAD_IN} seconds after it is its turn
 * (every player's game reads it meanwhile), plays to its end, and the next
 * one follows.
 */
public final class Jukebox {

    /** The jukebox's own folder in the sound folder ({@code assets/sounds/jukebox}). */
    public static final String FOLDER = SoundKeys.JUKEBOX;
    /** Tokens to put a song in the queue, and to skip the one playing. */
    public static final long PRICE = 1;
    /** The most songs waiting in the queue. */
    public static final int MAX_QUEUE = 50;
    /** The most songs the jukebox lists. */
    public static final int MAX_SONGS = 2000;
    /** Seconds between a song's turn and its first moment: every player's game reads it meanwhile. */
    public static final double LEAD_IN = 2.0;
    /** The longest a song's id and its title may be, in bytes (UTF-8). */
    public static final int MAX_ID = 600, MAX_TITLE = 400;
    /** The biggest file read as a song (as the game's sound loader reads it). */
    static final long MAX_BYTES = 64L * 1024 * 1024;

    /**
     * A song the jukebox can play: its id (where its file is in the sound
     * folder), its title (a dropped file's name exactly, or one of the
     * arcade's own songs' titles), its length, and whether it is the arcade's own.
     */
    public record Song(String id, String title, double seconds, boolean house) {}

    /** A song paid for: its place in line ({@code number}, counting up), the song, and who paid ({@code by}, their name). */
    public record Entry(int number, Song song, int by, String byName) {}

    private List<Song> songs = List.of();
    private final Map<String, Song> byId = new HashMap<>();
    private final ArrayDeque<Entry> queue = new ArrayDeque<>();
    private Entry playing;
    /** Seconds since the song playing started (below 0: it starts in that long). */
    private double elapsed;
    private int counter;
    private boolean changed;

    // ------------------------------------------------------------------ the songs

    /** Every song it can play, the dropped ones first. */
    public List<Song> songs() {
        return songs;
    }

    /** The song with id {@code id}, or null. */
    public Song song(String id) {
        return id == null ? null : byId.get(id);
    }

    /** What it can play from now on; true when that is not what it had. */
    public boolean songs(List<Song> list) {
        List<Song> next = List.copyOf(list.size() > MAX_SONGS ? list.subList(0, MAX_SONGS) : list);
        if (next.equals(songs)) return false;
        songs = next;
        byId.clear();
        for (Song s : songs) byId.putIfAbsent(s.id(), s);
        return true;
    }

    // ------------------------------------------------------------------ the queue

    /** Why {@code id} cannot go in the queue now, fit to show; null when it can. */
    public String whyNot(String id) {
        if (song(id) == null) return "That song is not on this jukebox.";
        if (queue.size() >= MAX_QUEUE) {
            return "The jukebox's queue is full (" + MAX_QUEUE + " songs): wait for a few to play.";
        }
        return null;
    }

    /** Put {@code id} in the queue (paid for by player {@code by}, called {@code name}); null when it cannot go. */
    public Entry add(String id, int by, String name) {
        if (whyNot(id) != null) return null;
        Entry e = new Entry(++counter, song(id), by, name);
        if (playing == null) start(e);
        else queue.addLast(e);
        changed = true;
        return e;
    }

    /** Why the song playing cannot be skipped by someone who meant song {@code number}, fit to show; null when it can. */
    public String whyNotSkip(int number) {
        if (playing == null) return "Nothing is playing on the jukebox.";
        if (number != 0 && number != playing.number()) return "That song has ended already.";
        return null;
    }

    /** Skip the song playing: the next one in the queue is played. The one skipped, or null when nothing was playing. */
    public Entry skip() {
        Entry was = playing;
        if (was == null) return null;
        next();
        return was;
    }

    /** Move the jukebox's clock on {@code dt} seconds: a song that has ended makes way for the next. */
    public void update(double dt) {
        if (playing == null) return;
        elapsed += dt;
        if (elapsed >= playing.song().seconds()) next();
    }

    private void next() {
        Entry e = queue.pollFirst();
        if (e == null) {
            playing = null;
            elapsed = 0;
        } else {
            start(e);
        }
        changed = true;
    }

    private void start(Entry e) {
        playing = e;
        elapsed = -LEAD_IN;
    }

    /** The song playing (or about to start), or null. */
    public Entry playing() {
        return playing;
    }

    /** Seconds into the song playing; below 0 while it is about to start. */
    public double elapsed() {
        return playing == null ? 0 : elapsed;
    }

    /** The songs waiting, next first. */
    public List<Entry> queue() {
        return List.copyOf(queue);
    }

    /** Whether the song playing or the queue has changed since the last call (everyone is told). */
    public boolean takeChanged() {
        boolean c = changed;
        changed = false;
        return c;
    }

    // ------------------------------------------------------------------ the folders

    /**
     * Reads what songs a sound folder has, for the jukebox: the length of
     * each, remembered by its file's path, size and time, so reading the
     * folder again (as the host does whenever someone opens the jukebox)
     * reads only the files that are new or changed.
     */
    public static final class Shelf {

        private record Known(long size, long modified, double seconds) {}

        private final Map<Path, Known> known = new HashMap<>();
        private final List<String> problems = new ArrayList<>();

        /**
         * The songs in the sound folder {@code root}: the jukebox's own
         * (everything in {@code jukebox/}, and any MP3 straight in {@code
         * root}) in order of their names, then the arcade's own songs in
         * {@link Songs}' order. Files that are not MP3s the game can read are
         * left out ({@link #problems} says which).
         */
        public synchronized List<Song> read(Path root) {
            problems.clear();
            List<Song> dropped = new ArrayList<>(), house = new ArrayList<>();
            if (root == null || !Files.isDirectory(root)) return List.of();
            List<Path> files = new ArrayList<>();
            Path folder = root.resolve(FOLDER);
            if (Files.isDirectory(folder)) {
                try (Stream<Path> walk = Files.walk(folder, 4)) {
                    walk.filter(Jukebox::isSongFile).forEach(files::add);
                } catch (IOException | RuntimeException e) {
                    problems.add(FOLDER + ": " + e.getMessage());
                }
            }
            try (Stream<Path> top = Files.list(root)) {
                top.filter(Jukebox::isSongFile).forEach(files::add);
            } catch (IOException | RuntimeException e) {
                problems.add(root + ": " + e.getMessage());
            }
            for (Path f : files) {
                if (dropped.size() >= MAX_SONGS - Songs.ALL.size()) break;
                String id = idOf(root, f);
                String title = f.getFileName().toString();
                if (id == null || Wire.utf8Length(title) > MAX_TITLE) {
                    problems.add(title + ": its name is too long");
                    continue;
                }
                double seconds = seconds(f);
                if (seconds > 0) dropped.add(new Song(id, title, seconds, false));
            }
            Collator order = Collator.getInstance(Locale.ROOT);  // (as a person would: "ça va" beside "cabin", not after "zoo")
            dropped.sort((a, b) -> {
                int c = order.compare(a.title(), b.title());
                return c != 0 ? c : a.id().compareTo(b.id());
            });
            for (Songs.Song s : Songs.ALL) {
                Path f = root.resolve("music").resolve(s.id() + ".mp3");
                if (!Files.isRegularFile(f)) continue;
                double seconds = seconds(f);
                if (seconds > 0) house.add(new Song("music/" + s.id() + ".mp3", s.title(), seconds, true));
            }
            Set<Path> here = new HashSet<>(files);
            known.keySet().removeIf(p -> !here.contains(p) && !p.startsWith(root.resolve("music")));
            List<Song> all = new ArrayList<>(dropped);
            all.addAll(house);
            return all;
        }

        /** Files the last {@link #read} left out, and why. */
        public synchronized List<String> problems() {
            return List.copyOf(problems);
        }

        /** How long the song in {@code f} plays (0: not an MP3 the game can read). */
        private double seconds(Path f) {
            try {
                BasicFileAttributes a = Files.readAttributes(f, BasicFileAttributes.class);
                Known k = known.get(f);
                long modified = a.lastModifiedTime().toMillis();
                if (k != null && k.size() == a.size() && k.modified() == modified) return k.seconds();
                double s = 0;
                if (a.size() > MAX_BYTES) {
                    problems.add(f.getFileName() + ": too big (over " + (MAX_BYTES >> 20) + " MB)");
                } else {
                    s = Mp3Decoder.seconds(Files.readAllBytes(f));
                    if (s < 0.5) {
                        problems.add(f.getFileName() + ": not an MP3 the game can read");
                        s = 0;
                    }
                }
                known.put(f, new Known(a.size(), modified, s));
                return s;
            } catch (IOException | RuntimeException e) {
                problems.add(f.getFileName() + ": " + e.getMessage());
                return 0;
            }
        }
    }

    private static boolean isSongFile(Path f) {
        String name = f.getFileName() == null ? "" : f.getFileName().toString();
        return !name.startsWith(".") && name.toLowerCase(Locale.ROOT).endsWith(".mp3") && Files.isRegularFile(f);
    }

    /** {@code f}'s id: its place in {@code root}, its folders split by "/"; null when it is too long. */
    static String idOf(Path root, Path f) {
        List<String> parts = new ArrayList<>();
        for (Path p : root.relativize(f)) parts.add(p.toString());
        String id = String.join("/", parts);
        return Wire.utf8Length(id) > MAX_ID ? null : id;
    }

    /**
     * This game's own file for the song with id {@code id} - in the sound
     * folder {@code root}: in its jukebox folder, its songs' folder, or
     * straight in it - or null when this game does not have it. An id the
     * host sent that points anywhere else is not followed.
     */
    public static Path local(Path root, String id) {
        if (root == null || !wellFormed(id)) return null;
        // the same name may be spelled with other code points on another computer (a Mac keeps "é" as e + accent)
        for (String name : new LinkedHashSet<>(List.of(id, Normalizer.normalize(id, Normalizer.Form.NFC),
                Normalizer.normalize(id, Normalizer.Form.NFD)))) {
            Path f;
            try {
                f = root.resolve(name).normalize();
            } catch (InvalidPathException e) {
                return null;                            // a name this computer cannot have ("what?.mp3" on Windows)
            }
            if (!f.startsWith(root.normalize())) return null;
            if (Files.isRegularFile(f)) return f;
        }
        return null;
    }

    /** Whether {@code id} names a song's file as the jukebox would: an MP3 in the jukebox's folder, the songs', or the sound folder. */
    static boolean wellFormed(String id) {
        if (id == null || id.isBlank() || Wire.utf8Length(id) > MAX_ID) return false;
        if (id.indexOf('\\') >= 0 || id.indexOf(':') >= 0 || id.indexOf('\0') >= 0 || id.startsWith("/")) return false;
        if (!id.toLowerCase(Locale.ROOT).endsWith(".mp3")) return false;
        String[] parts = id.split("/", -1);
        for (String p : parts) if (p.isEmpty() || p.equals(".") || p.equals("..")) return false;
        return parts.length == 1 || parts[0].equals(FOLDER) || (parts[0].equals("music") && parts.length == 2);
    }

    /** "3:07": a song's length as the jukebox shows it. */
    public static String time(double seconds) {
        long s = Math.max(0, Math.round(seconds));
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

}
