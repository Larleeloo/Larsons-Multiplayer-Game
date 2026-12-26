package com.larsons.game.mp;

import com.larsons.game.GameVersion;
import com.larsons.game.account.Pins;
import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.input.Action;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.ui.Theme;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/**
 * Joining a lobby: connecting, then signing in - every lobby keeps its own
 * accounts, so the host asks each player for their account's name and
 * six-digit PIN, or to make one - and a way back at every step.
 */
final class ConnectingScreen extends Screen {

    private final Screen back;
    private final Backdrop backdrop;
    private double waited;
    /** The sign-in form: making an account or signing in to one, the name, the PIN (twice to make one). */
    private boolean create;
    private boolean formReady;
    private final Field name = Field.text("", Protocol.MAX_NAME);
    private final Field pin = Field.pin(Pins.LENGTH), again = Field.pin(Pins.LENGTH);
    private String problem;

    ConnectingScreen(Arcade arcade, Screen back) {
        super(arcade);
        this.back = back;
        this.backdrop = new Backdrop(arcade);
    }

    @Override
    public void update(double dt) {
        waited += dt;
        Session s = arcade.session();
        if (s == null) {
            arcade.show(back);
            return;
        }
        if (s.joined()) arcade.show(arcade.lobbyScreen());
    }

    /** Joining {@code place} came to nothing ({@code why}): back where the player came from, saying so. */
    void failed(String place, String why) {
        String text = why.contains(place) ? why : "Could not join " + place + ". " + why;
        if (back instanceof JoinScreen j) {
            j.error(text);
            arcade.show(j);
        } else if (back instanceof ServerScreen) {
            arcade.toast(text, Theme.WARNING);
            arcade.show(back);
        } else {
            // (a lobby opened here only to be joined goes with it)
            arcade.stopServer();
            arcade.show(new LaunchScreen(arcade, text));
        }
    }

    /** On the way to Stay Buried, from its page: its title is what all of this stands on, with its music. */
    @Override
    public boolean quiet() {
        return back instanceof ShooterPage;
    }

    @Override
    public void render(double dt) {
        Session s = arcade.session();
        boolean signs = s != null && s.signInPrompt() != null && !s.joined();
        if (!quiet()) backdrop.draw(dt, true);
        ui.begin();
        if (quiet()) {
            if (!signs) arcade.shooterLook();
            arcade.shooterTitle().draw(ui, dt);
        }
        if (signs) {
            signIn(s);
        } else {
            connecting(s);
        }
        ui.letters(null);
        ui.end();
    }

    private void connecting(Session s) {
        String what = s == null ? "" : switch (s.status()) {
            case CONNECTING -> "Connecting to " + arcade.sessionPlace() + "...";
            case JOINING -> "Connected. Checking the versions match...";
            case SIGN_IN -> "Signing in...";
            case IN -> quiet() ? "Opening the gates" : "In! Stepping into the arcade...";
            case CLOSED -> "The connection closed.";
        };
        if (quiet()) {
            arcade.shooterTitle().waits(ui, what, ui.input().label(Action.PAUSE) + ": back");
            if (ui.input().pressed(Action.PAUSE) || ui.input().pressed(GLFW_KEY_ESCAPE)) cancel();
            return;
        }
        float w = Math.min(520, ui.width() - 40), h = 190, x = (ui.width() - w) / 2, y = (ui.height() - h) / 2;
        ui.panel(x, y, w, h);
        Neon.heading(ui, "Joining", null, x + 24, y + 18, w - 48);
        ui.text(ui.body, what, x + 24, y + 78, Theme.ITEM);
        float dots = (float) (waited % 1.2 / 1.2);
        ui.bar(x + 24, y + 110, w - 48, 6, dots, Theme.ACCENT);
        if (waited > 6) {
            Neon.note(ui, "Taking a while: check the address and port, and that the host's router forwards the port"
                    + " (TCP and UDP).", x + 24, y + 124, w - 48);
        }
        if (ui.button("Cancel", x + w - 140, y + h - 52, 116, 36) || ui.input().pressed(GLFW_KEY_ESCAPE)) cancel();
    }

    // ------------------------------------------------------------------ signing in

    private void signIn(Session s) {
        Protocol.SignInPrompt prompt = s.signInPrompt();
        if (!formReady) {
            // the name used in this lobby before (the player's save remembers it), else the player's own
            String known = arcade.playerSave().accountAt(arcade.sessionPlace());
            name.text = known != null ? known : arcade.lobby().name;
            create = known == null;
            formReady = true;
            (name.text.isBlank() ? name : pin).focus(ui);
        }
        var in = ui.input();
        if (!Field.anyTyping() && in.pressed(GLFW_KEY_ESCAPE)) {
            cancel();
            return;
        }
        float w = Math.min(640, ui.width() - 40), h = Math.min(ui.height() - 40, create ? 590 : 530);
        float x = Math.max(20, ui.width() * 0.045f), y = (ui.height() - h) / 2;
        ui.panel(x, y, w, h);
        float cx = x + 26, cw = w - 52, cy = y + 20;
        cy += Neon.heading(ui, create ? "Create an account" : "Sign in", "To play in " + prompt.lobby() + ". Each lobby"
                + " keeps its own accounts: your tokens, tickets and prizes there are kept by its host.", cx, cy, cw);
        cy += 4;
        float half = (cw - 10) / 2;
        if (ui.button("I have an account here", cx, cy, half, 36, !create, true) && create) switchTo(false);
        if (ui.button("I'm new here", cx + half + 10, cy, half, 36, create, true) && !create) switchTo(true);
        cy += 50;

        float lw = 150, fx = cx + lw, fw = cw - lw, rh = 38, gap = 10;
        Neon.label(ui, create ? "Pick a name" : "Account name", cx, cy, rh);
        boolean go = name.draw(ui, fx, cy, fw, rh, "The name others see you by");
        cy += rh + gap;
        Neon.label(ui, create ? "Pick a PIN" : "PIN", cx, cy, rh);
        go |= pin.draw(ui, fx, cy, 170, rh, "6 digits");
        ui.text(ui.small, Pins.LENGTH + " digits", fx + 184, cy + 11, Theme.ITEM_DISABLED);
        cy += rh + gap;
        if (create) {
            Neon.label(ui, "PIN again", cx, cy, rh);
            go |= again.draw(ui, fx, cy, 170, rh, "the same 6");
            cy += rh + gap;
        }
        cy += 4;

        if (create) {
            // the caution the PIN needs: it guards a game's tokens, nothing more
            String caution = "Use a PIN for this game alone. Not one you use anywhere else - a bank card, a phone, a"
                    + " door or an alarm - and nothing personal or sensitive: no birthday, phone number, address or"
                    + " ID number. Just in case.";
            float ch = ui.paragraphHeight(ui.small, caution, cw - 24) + 34;
            ui.plate(cx, cy, cw, ch, Theme.WARNING);
            ui.text(ui.body, "Keep your PIN to this game", cx + 12, cy + 6, Theme.WARNING);
            ui.paragraph(ui.small, caution, cx + 12, cy + 28, cw - 24, Theme.ITEM);
            cy += ch + 10;
        } else {
            cy += Neon.note(ui, "Forgot your PIN? The host can reset it on the host's screen (Accounts); then sign in"
                    + " with a new one.", cx, cy, cw) + 8;
        }

        Protocol.SignInFailed f = s.signInFailure();
        String shown = problem != null ? problem : f == null ? null : f.why();
        if (shown != null) {
            cy += ui.paragraph(ui.small, shown, cx, cy, cw, Theme.WARNING) + 4;
            if (problem == null && f.code() == Protocol.NO_ACCOUNT && !create) {
                if (ui.button("Create " + Protocol.cleanName(name.text) + " instead", cx, cy, Math.min(cw, 320), 32)) {
                    switchTo(true);
                }
                cy += 40;
            }
        }
        int tries = f != null ? f.triesLeft() : prompt.triesLeft();
        if (tries < Protocol.SIGN_IN_TRIES && tries > 0) {
            ui.text(ui.tiny, tries + (tries == 1 ? " try" : " tries") + " left on this connection", cx, cy,
                    Theme.ITEM_DISABLED);
        }

        float by = y + h - 60;
        boolean busy = s.signingIn();
        String label = busy ? "Checking..." : create ? "Create and play" : "Sign in";
        go |= ui.button(label, cx, by, 220, 42, false, !busy);
        if (ui.button("Back", cx + cw - 120, by, 120, 42)) {
            cancel();
            return;
        }
        ui.text(ui.tiny, Neon.fit(ui, "Both on version " + GameVersion.NUMBER, cw - 120 - 246), cx + 236, by + 14,
                Theme.ITEM_DISABLED);
        if (go && !busy) send(s);
    }

    private void switchTo(boolean make) {
        create = make;
        problem = null;
        pin.text = "";
        again.text = "";
        Sounds.play(SoundKeys.ui("select"));
    }

    private void send(Session s) {
        Field.stopTyping();
        String n = name.text.strip();
        if (n.isEmpty()) {
            problem = create ? "Pick a name for your account." : "Type your account's name.";
            return;
        }
        if (!Pins.wellFormed(pin.text)) {
            problem = "A PIN is exactly " + Pins.LENGTH + " digits.";
            return;
        }
        if (create) {
            if (!Protocol.cleanName(n).equals(n.replaceAll("\\s+", " "))) {
                problem = "A name is 1 to " + Protocol.MAX_NAME + " letters, digits, spaces or _ - . ' (no other marks).";
                return;
            }
            String weak = Pins.problem(pin.text);
            if (weak != null) {
                problem = weak;
                return;
            }
            if (!pin.text.equals(again.text)) {
                problem = "The two PINs are not the same. Type it again in both.";
                again.text = "";
                return;
            }
        }
        problem = null;
        if (create) s.createAccount(n, pin.text);
        else s.signIn(n, pin.text);
        pin.text = "";
        again.text = "";
    }

    /** The player does not want to join after all, or not to wait for it any longer. */
    private void cancel() {
        ui.input().consumeKey(GLFW_KEY_ESCAPE);
        ui.input().consume(Action.PAUSE);
        arcade.leaveLobby();
        arcade.show(back);
    }
}
