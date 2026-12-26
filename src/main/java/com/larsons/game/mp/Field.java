package com.larsons.game.mp;

import com.larsons.game.input.Input;
import com.larsons.game.ui.Theme;
import com.larsons.game.ui.Ui;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryUtil;

import java.util.function.IntPredicate;

import static org.lwjgl.glfw.GLFW.*;

/**
 * A line of text to type in: clicked (or A on a gamepad, which brings up
 * the on-screen keyboard), it takes the keys until Enter, Tab, Esc (which
 * puts back what it said) or a click elsewhere. Ctrl+V pastes. One field
 * types at a time.
 */
public final class Field {

    private static Field typing;

    public String text;
    private String before = "";
    private final int max;
    private final IntPredicate accept;
    private boolean wantKeyboard;
    /** Shown as dots (a PIN). */
    private boolean masked;
    /** The frame typing began: what was typed then was the key that began it (T for the chat). */
    private boolean fresh;

    public Field(String text, int max, IntPredicate accept) {
        this.text = text == null ? "" : text;
        this.max = max;
        this.accept = accept;
    }

    /** Any printable character. */
    public static Field text(String text, int max) {
        return new Field(text, max, c -> c >= ' ' && c != 127);
    }

    /** Digits alone (a port). */
    public static Field digits(String text, int max) {
        return new Field(text, max, c -> c >= '0' && c <= '9');
    }

    /** A PIN: digits alone, shown as dots. */
    public static Field pin(int digits) {
        Field f = digits("", digits);
        f.masked = true;
        return f;
    }

    /** Whether some field is taking the keys (a screen leaves its own keys alone then). */
    public static boolean anyTyping() {
        return typing != null;
    }

    /** Stop typing in whichever field is. */
    public static void stopTyping() {
        typing = null;
    }

    public boolean typing() {
        return typing == this;
    }

    /** Start typing in it (as if it were clicked). */
    public void focus(Ui ui) {
        typing = this;
        before = text;
        fresh = true;
        if (ui.input().usingPad()) wantKeyboard = true;
    }

    /**
     * Draw it at {@code (x, y, w, h)} and take the keys while it types.
     * Returns true the frame Enter is pressed in it.
     */
    public boolean draw(Ui ui, float x, float y, float w, float h, String placeholder) {
        Input in = ui.input();
        boolean mine = typing == this;
        ui.target(x, y, w, h, Ui.Kind.TEXT);
        boolean entered = false;
        if (!mine && ui.clicked(x, y, w, h)) {
            focus(ui);
            mine = true;
            ui.textPressed();
            wantKeyboard = false;
        } else if (mine && in.mousePressed(GLFW_MOUSE_BUTTON_LEFT) && !ui.hover(x, y, w, h)) {
            typing = null;
            mine = false;
        }
        if (mine && wantKeyboard && in.padFocusing()) {
            ui.textPressed();
            wantKeyboard = false;
        }
        if (mine) {
            String typed = fresh ? "" : in.typedText();
            fresh = false;
            for (int i = 0; i < typed.length(); i++) {
                char c = typed.charAt(i);
                if (accept.test(c) && text.length() < max) text += c;
            }
            boolean ctrl = in.down(GLFW_KEY_LEFT_CONTROL) || in.down(GLFW_KEY_RIGHT_CONTROL)
                    || in.down(GLFW_KEY_LEFT_SUPER) || in.down(GLFW_KEY_RIGHT_SUPER);
            if (ctrl && in.pressed(GLFW_KEY_V)) {
                String clip = GLFW.glfwGetClipboardString(MemoryUtil.NULL);
                if (clip != null) {
                    for (char c : clip.strip().toCharArray()) if (accept.test(c) && text.length() < max) text += c;
                }
            }
            if (in.repeated(GLFW_KEY_BACKSPACE) && !text.isEmpty()) {
                text = ctrl ? "" : text.substring(0, text.length() - 1);
            }
            if (in.pressed(GLFW_KEY_ENTER) || in.pressed(GLFW_KEY_KP_ENTER) || in.pressed(GLFW_KEY_TAB)) {
                entered = !in.pressed(GLFW_KEY_TAB);
                in.consumeKey(GLFW_KEY_ENTER);
                in.consumeKey(GLFW_KEY_KP_ENTER);
                in.consumeKey(GLFW_KEY_TAB);
                typing = null;
                mine = false;
            } else if (in.pressed(GLFW_KEY_ESCAPE)) {
                in.consumeKey(GLFW_KEY_ESCAPE);
                text = before;
                typing = null;
                mine = false;
            }
        }
        boolean over = ui.hover(x, y, w, h);
        if (ui.isGlass()) {
            ui.rounded(x, y, w, h, 6, Theme.withAlpha(Theme.SOOT, 0.75f));
            ui.roundedOutline(x, y, w, h, 6, mine ? 1.6f : 1.2f, mine ? ShooterHud.GOLD : Theme.withAlpha(ShooterHud.PALE, over ? 0.6f : 0.3f));
        } else {
            ui.rect(x, y, w, h, mine ? Theme.BUTTON_HOVER : Theme.withAlpha(Theme.SOOT, 0.85f));
            if (mine) ui.glow(x, y, w, h, Theme.ACCENT, 1);
            else ui.outline(x, y, w, h, 1, over ? Theme.BRASS_LIGHT : Theme.withAlpha(Theme.BRASS, 0.7f));
        }
        float ty = y + (h - ui.body.lineHeight()) / 2;
        String said = masked ? (ui.body.has('\u2022') ? "\u2022" : "*").repeat(text.length()) : text;
        String shown = said + (mine && (System.nanoTime() / 500_000_000L) % 2 == 0 ? "|" : "");
        if (text.isEmpty() && !mine) {
            ui.text(ui.body, Ui.fit(ui.body, placeholder, w - 16), x + 10, ty, Theme.ITEM_DISABLED);
        } else {
            if (ui.body.width(shown) > w - 16) {
                // the end shows, where the typing is
                String t = shown;
                while (t.length() > 1 && ui.body.width("…" + t) > w - 16) t = t.substring(1);
                shown = "…" + t;
            }
            ui.text(ui.body, shown, x + 10, ty, mine ? Theme.ITEM_SELECTED : Theme.ITEM);
        }
        return entered;
    }
}
