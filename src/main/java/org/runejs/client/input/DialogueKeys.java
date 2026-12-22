package org.runejs.client.input;

import org.runejs.Configuration;
import org.runejs.client.MovedStatics;
import org.runejs.client.cache.media.gameInterface.GameInterface;
import org.runejs.client.frame.ChatBox;
import org.runejs.client.language.Native;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The keyboard in the chatbox's dialogues: space turns a page, a digit picks an option or an item to make. The game of
 * 2006 has none of this; it is ours, after Old School RuneScape's interface scripts (chatbox_keyinput_listener,
 * chatbox_multi_addoption, skillmulti_itembutton_key).
 *
 * As there, every key event counts, a held key's repeats too, and a page takes one: the next page answers the same key
 * as soon as the server has sent it. In recordings a held space turns a page a tick. The keys send what the left click
 * on the same line sends, and never do more than it: a "make" box makes one, where Old School RuneScape remembers the
 * amount, and lets space repeat the last item made.
 */
public final class DialogueKeys {
    private static final String CONTINUE_TEXT = "Click here to continue";
    /** The keys of a "make" box, first item first (OSRS enum 1812). */
    private static final String PICK_KEYS = "1234567890";
    private static final int NO_KEY = -2;

    private static final int PAGE_BUTTON = 6;
    private static final int PLAIN_BUTTON = 1;

    /** The key a dialogue took last. Its repeats are not typed when the dialogue ends while it is held. */
    private static int takenKey = NO_KEY;

    private DialogueKeys() {
    }

    /**
     * Offers a key event to the dialogue that is open, if any. The caller has seen to the prompts that type into the
     * chatbox (an amount, a name), which come first.
     *
     * @param keyChar The character typed, or -1.
     * @param repeat  Whether the key was already down.
     * @return Whether the key is used, and must not be typed.
     */
    public static boolean take(int keyChar, boolean repeat) {
        if (!Configuration.DIALOGUE_KEYS) {
            return false;
        }
        if (answer(keyChar)) {
            takenKey = keyChar;
            return true;
        }
        if (repeat && keyChar == takenKey) {
            return true;
        }
        takenKey = NO_KEY;
        return false;
    }

    private static boolean answer(int keyChar) {
        if (keyChar != ' ' && (keyChar < '0' || keyChar > '9')) {
            return false;
        }
        if (GameInterface.fullscreenInterfaceId != -1) {
            return false;
        }
        // Space turns a page wherever a click would. Digits keep out while a window is open: it may be the bank's PIN pad
        if (GameInterface.gameScreenInterfaceId != -1 && keyChar != ' ') {
            return false;
        }
        // A message over the tutorial's chatbox: the client's own page, which any click takes away
        if (Native.clickToContinueString != null) {
            if (keyChar != ' ') {
                return false;
            }
            Native.clickToContinueString = null;
            ChatBox.redrawChatbox = true;
            return true;
        }

        // The box drawn on top, as for a click. Level-ups and "make" boxes come in the permanent one, behind which
        // the chat line is still typed in: a box that keys answer takes every space and digit
        int box = GameInterface.chatboxInterfaceId != -1 ? GameInterface.chatboxInterfaceId : ChatBox.dialogueId;
        GameInterface[] components = box == -1 ? null : GameInterface.components[box];
        if (components == null) {
            return false;
        }
        List<GameInterface> picks = picks(components);
        GameInterface continueLine = continueLine(components);
        List<GameInterface> options = options(components);
        if (picks.isEmpty() && continueLine == null && options.isEmpty()) {
            return false;
        }
        if (MovedStatics.lastContinueTextWidgetId != -1) {
            return true;
        }

        if (!picks.isEmpty()) {
            int index = keyChar == ' ' && picks.size() == 1 ? 0 : PICK_KEYS.indexOf(keyChar);
            if (index >= 0 && index < picks.size()) {
                GameInterface pick = picks.get(index);
                if (pick.buttonType == PAGE_BUTTON) {
                    GameInterface.continueDialogue(pick.id);
                } else {
                    // A plain button has no "Please wait...", but the box takes one key all the same
                    GameInterface.clickButton(pick.id);
                    MovedStatics.lastContinueTextWidgetId = pick.id;
                }
            }
            return true;
        }
        GameInterface chosen = null;
        if (keyChar == ' ') {
            chosen = continueLine;
        } else if (keyChar >= '1' && keyChar - '1' < options.size()) {
            chosen = options.get(keyChar - '1');
        }
        if (chosen != null && chosen.text != null && !chosen.text.isEmpty()) {
            GameInterface.continueDialogue(chosen.id);
            ChatBox.redrawChatbox = true;
        }
        return true;
    }

    private static GameInterface continueLine(GameInterface[] components) {
        for (GameInterface component : components) {
            if (isShown(components, component, PAGE_BUTTON) && CONTINUE_TEXT.equals(component.text)) {
                return component;
            }
        }
        return null;
    }

    /**
     * An options box has its options one under the other. The box that destroys an item has its "Yes." and "No." side
     * by side: it gets no keys, as a slip there costs the item.
     */
    private static List<GameInterface> options(GameInterface[] components) {
        List<GameInterface> options = new ArrayList<>();
        for (GameInterface component : components) {
            if (!isShown(components, component, PAGE_BUTTON) || CONTINUE_TEXT.equals(component.text)) {
                continue;
            }
            if (!options.isEmpty() && component.y <= options.get(options.size() - 1).y) {
                return Collections.emptyList();
            }
            options.add(component);
        }
        return options.size() < 2 ? Collections.emptyList() : options;
    }

    /**
     * The items of a "make" box. Each has a pile of buttons over it, one for every amount, a pixel apart at most; the
     * last of them lies on top and is the left click. They are page buttons in the boxes of 303 to 309, and plain ones
     * in the box of bars to smelt (311).
     */
    private static List<GameInterface> picks(GameInterface[] components) {
        List<GameInterface> picks = new ArrayList<>();
        GameInterface below = null;
        boolean piled = false;
        for (GameInterface component : components) {
            if (!isShown(components, component, PLAIN_BUTTON) && !isShown(components, component, PAGE_BUTTON)) {
                continue;
            }
            if (below != null && below.buttonType == component.buttonType && below.layer == component.layer
                    && Math.abs(below.x - component.x) <= 1 && Math.abs(below.y - component.y) <= 1) {
                if (piled) {
                    picks.set(picks.size() - 1, component);
                } else {
                    picks.add(component);
                }
                piled = true;
            } else {
                piled = false;
            }
            below = component;
        }
        return picks;
    }

    private static boolean isShown(GameInterface[] components, GameInterface component, int buttonType) {
        if (component == null || component.buttonType != buttonType || component.hide) {
            return false;
        }
        for (int layer = component.layer; layer != -1; layer = components[layer & 0xffff].layer) {
            if (components[layer & 0xffff].hide) {
                return false;
            }
        }
        return true;
    }
}
