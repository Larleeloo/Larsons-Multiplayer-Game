package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.SoundPack;
import com.larsons.game.audio.Songs;
import com.larsons.game.audio.Sounds;
import com.larsons.game.input.Action;
import com.larsons.game.net.Jukebox;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * At the jukebox: what is playing and who put it on, what waits, and every
 * song it has - a token to put one in the queue, a token to skip the one
 * playing. Drawn over the lobby while the player stands there.
 *
 * <p>The songs are the host's: the MP3s in its jukebox folder, each called
 * exactly what its file is called, then the arcade's own. A song this game
 * does not have (the host added it after sharing the game) is marked, since
 * the player would not hear it.
 */
final class JukeboxPanel {

    private final Arcade arcade;
    private final Ui ui;
    private float scroll, bottom;
    private double opened;
    /** Whether this game has each song's file, by id (looked up when the host lists them). */
    private final Map<String, Boolean> have = new HashMap<>();
    private int listed = -1;
    /** Songs to put on by themselves once the list is in ({@code --open=jukebox:N}), and when the last went. */
    private int autoPlay, autoNext;
    private double autoAt;
    private boolean autoClose;

    JukeboxPanel(Arcade arcade) {
        this.arcade = arcade;
        this.ui = arcade.ui();
    }

    /** Where the panel's foot was last drawn (the toasts go under it). */
    float bottom() {
        return bottom;
    }

    /** Put {@code n} songs on by themselves once the host has listed them, and close after if {@code thenClose} (trying it out). */
    JukeboxPanel autoPlay(int n, boolean thenClose) {
        autoPlay = Math.max(0, n);
        autoClose = thenClose;
        return this;
    }

    /** Draw it, and handle what is pressed; false once the player has closed it. */
    boolean draw(Session s, double dt) {
        opened += dt;
        Protocol.Wallet wallet = s.wallet();
        long tokens = wallet == null ? 0 : wallet.tokens();
        Protocol.JukeboxState state = s.jukebox();
        Session.Playing playing = s.jukeboxPlaying();
        List<Protocol.JukeboxSong> songs = s.jukeboxSongs();
        if (listed != s.jukeboxListings()) {
            listed = s.jukeboxListings();
            have.clear();
        }
        if (autoPlay > 0 && !songs.isEmpty() && opened - autoAt > 1.1) {
            // (a few songs apart, so the queue shows different ones)
            s.jukeboxPlay(songs.get(autoNext * 5 % songs.size()).id());
            autoNext++;
            autoPlay--;
            autoAt = opened;
        }
        if (autoClose && autoPlay == 0 && opened - autoAt > 0.8) return false;

        ui.scrim();
        float w = Math.min(1000, ui.width() - 40), h = Math.min(ui.height() - 40, 640);
        float x = (ui.width() - w) / 2, y = Math.max(20, (ui.height() - h) / 2 - 30);
        bottom = y + h;
        ui.panel(x, y, w, h);
        float cx = x + 24, cw = w - 48, cy = y + 16;
        Neon.text(ui, ui.large, "Jukebox", cx, cy, Theme.TITLE);
        String have = "You have " + Tokens.count(tokens, "token");
        ui.text(ui.body, have, cx + cw - ui.body.width(have), cy + 8, Theme.BRASS_LIGHT);
        cy += ui.large.lineHeight() + 6;
        ui.rect(cx, cy, cw, 2, Theme.ACCENT);
        cy += 12;

        float foot = y + h - 58;
        float leftW = Math.min(400, cw * 0.42f), gap = 24;
        float rx = cx + leftW + gap, rw = cw - leftW - gap;
        nowPlaying(s, playing, state, tokens, cx, cy, leftW, foot - 10);
        songList(s, songs, tokens, rx, cy, rw, foot - 10 - cy);

        // --- the foot: where songs come from, and closing
        String where = "Add songs: drop MP3s into assets/sounds/jukebox. Each is listed by its file's name.";
        ui.text(ui.small, Neon.fit(ui, where, cw - 190), cx, foot + 12, Theme.HINT);
        boolean close = ui.button("Close", cx + cw - 160, foot, 160, 42);
        boolean esc = !Field.anyTyping() && (ui.input().pressed(GLFW_KEY_ESCAPE) || ui.input().pressed(Action.PAUSE));
        if (esc) {
            ui.input().consumeKey(GLFW_KEY_ESCAPE);
            ui.input().consume(Action.PAUSE);
        }
        if (close || esc) {
            Sounds.play(SoundKeys.ui("back"));
            return false;
        }
        return true;
    }

    /** The left: the song playing, how far in, who put it on, skipping it; then what waits. */
    private void nowPlaying(Session s, Session.Playing playing, Protocol.JukeboxState state, long tokens, float x,
                            float y, float w, float foot) {
        heading("Now playing", x, y);
        y += 34;
        if (playing == null) {
            y += ui.paragraph(ui.body, "Nothing yet. Pick a song: " + Tokens.count(Jukebox.PRICE, "token")
                    + " puts it on, for everyone in the lobby.", x, y, w, Theme.ITEM) + 14;
        } else {
            Protocol.JukeboxEntry e = playing.entry();
            Neon.text(ui, ui.body, Ui.fit(ui.body, e.title(), w), x, y, Theme.ITEM_SELECTED);
            y += ui.body.lineHeight() + 6;
            double at = playing.elapsed();
            String by = (e.by() == s.myId() ? "You" : e.byName()) + " put it on";
            if (at < 0) by += "  ·  starting...";
            ui.text(ui.small, Neon.fit(ui, by, w), x, y, Theme.HINT);
            y += ui.small.lineHeight() + 8;
            ui.bar(x, y, w, 12, Math.max(0, at) / Math.max(1, e.seconds()), Theme.ACCENT);
            y += 18;
            String time = Jukebox.time(Math.max(0, Math.min(e.seconds(), at))) + " / " + Jukebox.time(e.seconds());
            ui.text(ui.small, time, x, y, Theme.ITEM);
            y += ui.small.lineHeight() + 10;
            if (!has(e.id())) {
                y += ui.paragraph(ui.small, "This song is not in your copy of the game, so you hear the lobby's"
                        + " music instead. Ask the host for its file, or a new zip.", x, y, w, Theme.WARNING) + 8;
            }
            boolean can = tokens >= Jukebox.PRICE;
            String skip = "Skip it  (" + Tokens.count(Jukebox.PRICE, "token") + ")";
            if (ui.button(skip, x, y, Math.min(w, 240), 38, false, can)) {
                s.jukeboxSkip(e.number());
                Sounds.play(SoundKeys.ui("select"));
            }
            y += 50;
        }
        // --- what waits
        int waiting = state == null ? 0 : state.waiting();
        heading(waiting == 0 ? "Up next" : "Up next (" + waiting + ")", x, y);
        y += 34;
        if (waiting == 0) {
            ui.paragraph(ui.small, playing == null ? "The lobby's own songs play until someone picks one."
                    : "Nothing: after this one, the lobby's own songs.", x, y, w, Theme.HINT);
            return;
        }
        float row = ui.small.lineHeight() + 8;
        int shown = 0;
        for (Protocol.JukeboxEntry e : state.queue()) {
            if (y + row * 2 > foot && shown < waiting - 1) {
                ui.text(ui.small, "and " + (waiting - shown) + " more", x, y, Theme.HINT);
                return;
            }
            shown++;
            String n = shown + ".";
            ui.text(ui.small, n, x, y, Theme.HINT);
            String length = Jukebox.time(e.seconds());
            float lw = ui.small.width(length);
            String who = e.by() == s.myId() ? "you" : e.byName();
            float ww = Math.min(110, ui.tiny.width(who));
            float tw = w - 26 - lw - ww - 24;
            ui.text(ui.small, Neon.fit(ui, e.title(), tw), x + 26, y, has(e.id()) ? Theme.ITEM : Theme.ITEM_DISABLED);
            ui.text(ui.tiny, Ui.fit(ui.tiny, who, ww + 2), x + w - lw - ww - 12, y + 2, Theme.HINT);
            ui.text(ui.small, length, x + w - lw, y, Theme.HINT);
            y += row;
        }
        if (shown < waiting) ui.text(ui.small, "and " + (waiting - shown) + " more", x, y, Theme.HINT);
    }

    /** The right: every song, a button each to put it on; the folder's first, then the arcade's own. */
    private void songList(Session s, List<Protocol.JukeboxSong> songs, long tokens, float x, float y, float w,
                          float h) {
        long own = songs.stream().filter(t -> !t.house()).count();
        heading("Songs  ·  " + Tokens.count(Jukebox.PRICE, "token") + " each", x, y);
        String count = songs.isEmpty() ? "" : Tokens.count(songs.size(), "song");
        ui.text(ui.small, count, x + w - ui.small.width(count), y + 6, Theme.HINT);
        y += 34;
        h -= 34;
        float listY = y;
        ui.rect(x, y, w, h, Theme.withAlpha(Theme.SOOT, 0.45f));
        ui.clip(x, y, w, h);
        ui.measure();
        float ry = y + 6 - scroll, row = 40;
        boolean can = tokens >= Jukebox.PRICE;
        if (songs.isEmpty()) {
            ui.paragraph(ui.small, "The host's jukebox has no songs yet.", x + 12, ry + 6, w - 24, Theme.HINT);
        }
        boolean houseShown = false;
        if (own == 0 && !songs.isEmpty()) {
            ry += ui.paragraph(ui.small, "No songs in the jukebox's folder yet: drop MP3s into assets/sounds/jukebox"
                    + " and they show up here, each by its file's name.", x + 12, ry + 4, w - 24, Theme.HINT) + 12;
        }
        for (Protocol.JukeboxSong song : songs) {
            if (song.house() && !houseShown) {
                houseShown = true;
                if (own > 0) ry += 8;
                ui.text(ui.small, "The arcade's own songs", x + 12, ry + 4, Theme.BRASS_LIGHT);
                ry += 28;
            }
            if (ry + row >= listY - row && ry <= listY + h + row) {
                boolean mine = has(song.id());
                boolean hot = ui.hover(x + 4, ry, w - 8, row - 4);
                if (hot) ui.rect(x + 4, ry, w - 8, row - 4, Theme.withAlpha(Theme.ACCENT, 0.10f));
                String length = Jukebox.time(song.seconds());
                float bw = 84, lw = ui.small.width(length);
                float tw = w - 24 - bw - lw - 20;
                String title = song.title();
                String about = song.house() ? about(song.id()) : "";
                float[] colour = mine ? Theme.ITEM : Theme.ITEM_DISABLED;
                ui.text(ui.body, Ui.fit(ui.body, title, tw), x + 12, ry + 2, colour);
                if (!mine) {
                    ui.text(ui.tiny, "not in your copy of the game", x + 12, ry + 22, Theme.WARNING);
                } else if (!about.isEmpty()) {
                    ui.text(ui.tiny, Ui.fit(ui.tiny, about, tw), x + 12, ry + 22, Theme.HINT);
                }
                ui.text(ui.small, length, x + w - 12 - bw - 12 - lw, ry + 9, Theme.HINT);
                if (ui.button("Play", x + w - 12 - bw, ry + 2, bw, row - 8, false, can)) {
                    s.jukeboxPlay(song.id());
                    Sounds.play(SoundKeys.ui("select"));
                }
            }
            ry += row;
        }
        float content = ui.lowest() + scroll - y;
        ui.unclip();
        float most = Math.max(0, content - h + 12);
        if (ui.hover(x, y, w, h)) scroll -= (float) ui.input().scroll() * 40;
        scroll = Math.max(0, Math.min(most, scroll));
        if (most > 0) {
            float bar = h * h / (h + most), at = y + (h - bar) * scroll / most;
            ui.rect(x + w + 4, at, 4, bar, Theme.withAlpha(Theme.BRASS, 0.7f));
        }
    }

    /** A part's heading. */
    private void heading(String s, float x, float y) {
        ui.text(ui.body, s, x, y + 4, Theme.TITLE);
    }

    /** Whether this game has the song's file. */
    private boolean has(String id) {
        return have.computeIfAbsent(id, k -> Jukebox.local(SoundPack.root(), k) != null);
    }

    /** "a disco anthem": what kind of song one of the arcade's own is. */
    private static String about(String id) {
        String name = id.startsWith("music/") && id.endsWith(".mp3") ? id.substring(6, id.length() - 4) : "";
        Songs.Song song = Songs.byId(name);
        return song == null ? "" : song.about();
    }
}
