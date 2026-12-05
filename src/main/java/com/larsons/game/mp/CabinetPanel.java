package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Reward;
import com.larsons.game.tokens.Rewards;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sitting at a cabinet: its game, who else is there, the player's wager (none
 * at all is fine), ready - then the round, and what each place won. Drawn
 * over the lobby while the player sits there; closing it gets them up.
 *
 * <p>The wager is staked when the round begins and the reward table says what
 * comes back for each place ({@link Rewards}); the panel shows what each place
 * would bring with as many players as are there and the wager set, so nobody
 * wagers blind.
 */
final class CabinetPanel {

    private final Arcade arcade;
    private final Ui ui;
    /** The cabinet: its id, and its name until the host says it. */
    final String cabinet;
    private final String label;
    private final Field typed = Field.digits("0", 9);
    private long wager, sent = -1;
    private int lastRound = Integer.MIN_VALUE;
    private double opened;
    private float bottom;
    /** A wager to set and say ready with, round after round, once someone else is there ({@code --open=cabinet+ready}); 0: none. */
    private long autoReady;
    private double autoAt = -1;

    CabinetPanel(Arcade arcade, String cabinet, String label) {
        this.arcade = arcade;
        this.ui = arcade.ui();
        this.cabinet = cabinet;
        this.label = label;
    }

    /** Where the panel's foot was last drawn (the toasts go under it). */
    float bottom() {
        return bottom;
    }

    /** Wager {@code tokens} and say ready by itself for every round another player sits here for (for trying it out). */
    void autoReady(long tokens) {
        autoReady = Math.max(1, tokens);
    }

    /** Draw it, and handle what is pressed; false once the player has got up. */
    boolean draw(Session s, double dt) {
        opened += dt;
        Session.Cabinet c = s.cabinet(cabinet);
        Protocol.Seat me = c == null ? null : c.seat(s.myId());
        if (me == null && opened > 3) {
            // the host never sat the player down (or stood them up): say why in the chat, and close
            return false;
        }
        Protocol.Wallet wallet = s.wallet();
        long tokens = wallet == null ? 0 : wallet.tokens();
        Match.Phase phase = c == null ? Match.Phase.GATHERING : Match.Phase.values()[Math.min(3, c.state().phase())];
        int here = c == null ? 1 : c.state().seats().size();
        boolean playing = me != null && me.playing() && phase == Match.Phase.PLAYING;

        ui.scrim();
        float w = Math.min(760, ui.width() - 40), h = Math.min(ui.height() - 40, 600);
        // a little above the middle, leaving room under it for the toasts (what was staked and won)
        float x = (ui.width() - w) / 2, y = Math.max(20, (ui.height() - h) / 2 - 40);
        bottom = y + h;
        ui.panel(x, y, w, h);
        float cx = x + 24, cw = w - 48, cy = y + 16;
        String title = c == null ? label : c.state().label();
        String game = c == null ? "" : c.state().title();
        Neon.text(ui, ui.large, title, cx, cy, Theme.TITLE);
        String state = switch (phase) {
            case GATHERING -> here < 2 ? "Waiting for players" : "Waiting until everyone is ready";
            case COUNTDOWN -> String.format(Locale.ROOT, "Starting in %.0f...", Math.ceil(c.left()));
            case PLAYING -> "Playing" + (me != null && !me.playing() ? " (you're in the next round)" : "");
            case RESULTS -> "Results";
        };
        ui.text(ui.body, state, cx + cw - ui.body.width(state), cy + 8,
                phase == Match.Phase.COUNTDOWN ? Theme.ACCENT : Theme.BRASS_LIGHT);
        cy += ui.large.lineHeight() + 6;
        ui.rect(cx, cy, cw, 2, Theme.ACCENT);
        cy += 10;
        if (!game.isEmpty()) {
            ui.text(ui.body, game, cx, cy, Theme.ITEM_SELECTED);
            cy += 26;
            cy += ui.paragraph(ui.small, c.state().blurb(), cx, cy, cw, Theme.HINT) + 8;
        } else {
            ui.text(ui.small, "Sitting down...", cx, cy, Theme.HINT);
            cy += 30;
        }

        // --- who is here, and how they stand
        float listH = Math.min(248, 30 + Math.max(1, here) * 26f);
        ui.rect(cx, cy, cw, listH, Theme.withAlpha(Theme.SOOT, 0.55f));
        float[] col = {12, cw * 0.30f, cw * 0.45f, cw * 0.58f};
        String[] head = {"Player", "Wager", phase == Match.Phase.GATHERING || phase == Match.Phase.COUNTDOWN ? "Ready"
                : "Drew", "Place and reward"};
        for (int i = 0; i < head.length; i++) ui.text(ui.tiny, head[i], cx + col[i], cy + 6, Theme.HINT);
        float ry = cy + 28;
        if (c != null) {
            List<Protocol.Seat> seats = new ArrayList<>(c.state().seats());
            if (phase == Match.Phase.RESULTS) {
                seats.sort((a, b) -> Integer.compare(a.place() == 0 ? 99 : a.place(), b.place() == 0 ? 99 : b.place()));
            }
            for (Protocol.Seat seat : seats) {
                if (ry > cy + listH - 22) break;
                Session.Person p = s.person(seat.id());
                boolean mine = seat.id() == s.myId();
                String who = (p == null ? "Someone" : p.name) + (mine ? " (you)" : "");
                String plate = p == null ? null : Plates.of(p.look);
                if (plate != null) {
                    // (on the nameplate they won or unlocked)
                    String name = Neon.fit(ui, p.name, col[1] - col[0] - 24);
                    float pw = Plates.width(ui.small, name);
                    Plates.draw(ui, ui.small, name, plate, cx + col[0] - 6, ry - 2, pw, 22, 1, Theme.ITEM);
                    if (mine && pw + 40 < col[1] - col[0]) {
                        ui.text(ui.tiny, "(you)", cx + col[0] + pw - 2, ry + 3, Theme.BRASS_LIGHT);
                    }
                } else {
                    ui.text(ui.small, Neon.fit(ui, who, col[1] - col[0] - 8), cx + col[0], ry, mine ? Theme.BRASS_LIGHT
                            : Theme.ITEM);
                }
                long shownWager = phase == Match.Phase.PLAYING || phase == Match.Phase.RESULTS ? seat.staked() : seat.wager();
                ui.text(ui.small, shownWager == 0 ? "none" : Tokens.count(shownWager, "token"), cx + col[1], ry,
                        Theme.ITEM);
                String third;
                float[] tc = Theme.ITEM;
                if (phase == Match.Phase.GATHERING || phase == Match.Phase.COUNTDOWN) {
                    third = seat.ready() ? "ready" : "not yet";
                    tc = seat.ready() ? Theme.OK : Theme.ITEM_DISABLED;
                } else if (seat.forfeited()) {
                    third = "left";
                    tc = Theme.WARNING;
                } else if (!seat.playing()) {
                    third = "next round";
                    tc = Theme.ITEM_DISABLED;
                } else if (seat.shown() < 0) {
                    // the number still spinning
                    third = String.valueOf(1 + (int) ((System.nanoTime() / 60_000_000L + seat.id() * 37) % 99));
                    tc = Theme.ITEM_DISABLED;
                } else {
                    third = String.valueOf(seat.shown());
                    tc = Theme.ITEM_SELECTED;
                }
                ui.text(ui.body, third, cx + col[2], ry - 3, tc);
                if (phase == Match.Phase.RESULTS && seat.playing() && !seat.forfeited()) {
                    Reward r = new Reward(seat.tokens(), seat.tickets(), seat.prizes());
                    String won = Tokens.place(seat.place()) + ": " + (r.any() ? short_(r) : seat.staked() > 0 ? "lost the wager"
                            : "no wager, no reward");
                    ui.text(ui.small, Neon.fit(ui, won, cw - col[3] - 8), cx + col[3], ry,
                            r.any() ? Theme.OK : Theme.ITEM_DISABLED);
                }
                ry += 26;
            }
        }
        cy += listH + 12;

        // --- the wager, and what it could bring
        boolean canWager = me != null && phase != Match.Phase.PLAYING;
        int round = c == null ? -1 : c.state().round();
        if (me != null && (lastRound == Integer.MIN_VALUE || round != lastRound)) {
            // (from the host's word on it: when the panel opens, and after each round)
            wager = me.wager();
            lastRound = round;
        }
        boolean readyNow = false;
        if (autoReady > 0 && me != null && (phase == Match.Phase.GATHERING || phase == Match.Phase.RESULTS)
                && here >= 2 && !me.ready() && canWager && opened - autoAt > 0.5) {
            wager = Math.min(autoReady, tokens);
            autoAt = opened;
            readyNow = true;
        }
        ui.text(ui.body, "Your wager", cx, cy + 8, Theme.TITLE);
        float bx = cx + 130, bh = 34;
        if (ui.button("-10", bx, cy, 54, bh, false, canWager)) wager -= 10;
        if (ui.button("-1", bx + 58, cy, 46, bh, false, canWager)) wager -= 1;
        if (canWager) {
            typed.draw(ui, bx + 110, cy, 110, bh, "0");
            if (typed.typing()) wager = parse(typed.text);
        } else {
            ui.rect(bx + 110, cy, 110, bh, Theme.withAlpha(Theme.SOOT, 0.85f));
            ui.text(ui.body, typed.text, bx + 120, cy + (bh - ui.body.lineHeight()) / 2, Theme.ITEM_DISABLED);
        }
        if (ui.button("+1", bx + 226, cy, 46, bh, false, canWager)) wager += 1;
        if (ui.button("+10", bx + 276, cy, 54, bh, false, canWager)) wager += 10;
        if (ui.button("None", bx + 336, cy, 64, bh, false, canWager)) wager = 0;
        if (ui.button("All", bx + 404, cy, 54, bh, false, canWager)) wager = tokens;
        wager = Math.max(0, Math.min(tokens, wager));
        if (!typed.typing()) typed.text = String.valueOf(wager);
        if (canWager && me.wager() != wager && sent != wager) {
            s.wager(wager);
            sent = wager;
        }
        cy += bh + 8;
        String have = "You have " + Tokens.count(tokens, "token") + (wallet == null ? "" : ", "
                + Tokens.count(wallet.tickets(), "ticket") + (wallet.prizes() <= 0 ? ""
                : ", " + (wallet.prizes() == 1 ? "1 prize" : wallet.prizes() + " prizes")));
        cy += ui.paragraph(ui.small, have + ".  No wager, no reward: a wager is spent when the round starts, and"
                + " the table says what each place wins.", cx, cy, cw, Theme.HINT) + 6;
        int count = Math.max(here, 1);
        cy += odds(cx, cy, cw, count, wager) + 10;

        if (readyNow) s.ready(true);

        // --- ready, and getting up
        float by = y + h - 58;
        if (me != null && phase != Match.Phase.PLAYING) {
            boolean ready = me.ready();
            String r = ready ? "Not ready" : phase == Match.Phase.RESULTS ? "Ready for the next round" : "Ready";
            if (ui.button(r, cx, by, 280, 42, !ready, true)) {
                s.ready(!ready);
                Sounds.play(SoundKeys.ui(ready ? "back" : "select"));
            }
        }
        String leave = playing && me.staked() > 0 ? "Leave (lose " + Tokens.count(me.staked(), "token") + ")" : "Get up";
        boolean up = ui.button(leave, cx + cw - 240, by, 240, 42);
        boolean esc = !Field.anyTyping() && (ui.input().pressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE)
                || ui.input().pressed(com.larsons.game.input.Action.PAUSE));
        if (esc) {
            ui.input().consumeKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
            ui.input().consume(com.larsons.game.input.Action.PAUSE);
        }
        if (up || (esc && !playing)) {
            s.getUp();
            Sounds.play(SoundKeys.ui("back"));
            return false;
        }
        return true;
    }

    /** What each place would bring with {@code players} at the cabinet and {@code wager}; the height it took. */
    private float odds(float x, float y, float w, int players, long wager) {
        if (players < 2) {
            return ui.paragraph(ui.small, "Alone, you play for fun: wagers and rewards are for two or more players"
                    + " (rewards for playing alone come later).", x, y, w, Theme.ITEM_DISABLED);
        }
        StringBuilder b = new StringBuilder("With " + players + " players: ");
        boolean listed = false;
        for (int place = 1; place <= Rewards.placesPaid(players); place++) {
            Reward r = Rewards.STANDARD.reward(place, players, wager);
            if (!r.any()) continue;
            if (listed) b.append("  ·  ");
            b.append(Tokens.place(place)).append(" ").append(short_(r));
            listed = true;
        }
        if (!listed) b.append(wager > 0 ? "nothing to win." : "nothing to win without a wager.");
        else b.append("  ·  the rest lose their wager.");
        return ui.paragraph(ui.small, b.toString(), x, y, w, Theme.ITEM);
    }

    /** "13 tokens, 150 tickets, 1 prize", leaving out what is none (short). */
    private static String short_(Reward r) {
        List<String> parts = new ArrayList<>();
        if (r.tokens() > 0) parts.add(Tokens.count(r.tokens(), "token"));
        if (r.tickets() > 0) parts.add(Tokens.count(r.tickets(), "ticket"));
        if (r.prizes() > 0) parts.add(r.prizes() + (r.prizes() == 1 ? " prize" : " prizes"));
        return parts.isEmpty() ? "nothing" : String.join(", ", parts);
    }

    private static long parse(String s) {
        try {
            return s.isBlank() ? 0 : Long.parseLong(s.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
