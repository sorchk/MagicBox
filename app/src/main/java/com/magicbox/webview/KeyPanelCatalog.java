package com.magicbox.webview;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class KeyPanelCatalog {
    public enum Kind { MODIFIER, NORMAL, SYMBOL, FUNCTION, FN_TOGGLE }

    public enum Action {
        CTRL, ALT, SHIFT, CMD,
        ESC, TAB, ENTER, BACKSPACE, SPACE, CONTEXT_MENU,
        HOME, END, LEFT, UP, DOWN, RIGHT,
        DELETE_FORWARD, INSERT, PAGE_UP, PAGE_DOWN,
        SYMBOL, FUNCTION, FN_TOGGLE
    }

    public static final class Key {
        public final String id;
        public final String label;
        public final Kind kind;
        public final Action action;

        private Key(String id, String label, Kind kind, Action action) {
            this.id = id;
            this.label = label;
            this.kind = kind;
            this.action = action;
        }
    }

    private static final String[] SYMBOL_LABELS = {
            "/", ":", ".", "|", "!", ",", ";", "\"", "'", "`", "~", "@",
            "#", "$", "%", "^", "&", "*", "(", ")", "[", "]", "{", "}",
            "<", ">", "-", "_", "=", "+", "?", "\\"
    };

    private static final List<Key> MAIN = Collections.unmodifiableList(Arrays.asList(
            key("ctrl", "Ctrl", Kind.MODIFIER, Action.CTRL),
            key("alt", "Alt", Kind.MODIFIER, Action.ALT),
            key("shift", "Shift", Kind.MODIFIER, Action.SHIFT),
            key("cmd", "Cmd", Kind.MODIFIER, Action.CMD),
            key("esc", "Esc", Kind.NORMAL, Action.ESC),
            key("tab", "Tab", Kind.NORMAL, Action.TAB),
            key("home", "Home", Kind.NORMAL, Action.HOME),
            key("end", "End", Kind.NORMAL, Action.END),
            key("left", "←", Kind.NORMAL, Action.LEFT),
            key("up", "↑", Kind.NORMAL, Action.UP),
            key("down", "↓", Kind.NORMAL, Action.DOWN),
            key("right", "→", Kind.NORMAL, Action.RIGHT),
            key("del", "Del", Kind.NORMAL, Action.DELETE_FORWARD),
            key("insert", "Insert", Kind.NORMAL, Action.INSERT),
            key("pgup", "PgUp", Kind.NORMAL, Action.PAGE_UP),
            key("pgdn", "PgDn", Kind.NORMAL, Action.PAGE_DOWN)
    ));

    private static final List<Key> SYMBOLS = buildSymbols();

    private static final List<Key> FUNCTIONS = buildFunctions();

    private static final Key FN = key("fn", "Fn", Kind.FN_TOGGLE, Action.FN_TOGGLE);

    public static final int GROUP_FUNCTION = 0;
    public static final int GROUP_SYMBOL = 1;
    public static final int GROUP_FUNCTION_KEYS = 2;
    public static final int GROUP_COUNT = 3;

    private static final List<Key> FUNCTION_GROUP = Collections.unmodifiableList(Arrays.asList(
            key("ctrl", "Ctrl", Kind.MODIFIER, Action.CTRL),
            key("alt", "Alt", Kind.MODIFIER, Action.ALT),
            key("shift", "Shift", Kind.MODIFIER, Action.SHIFT),
            key("cmd", "Cmd", Kind.MODIFIER, Action.CMD),
            key("esc", "Esc", Kind.NORMAL, Action.ESC),
            key("tab", "Tab", Kind.NORMAL, Action.TAB),
            key("enter", "Enter", Kind.NORMAL, Action.ENTER),
            key("backspace", "Backspace", Kind.NORMAL, Action.BACKSPACE),
            key("space", "Space", Kind.NORMAL, Action.SPACE),
            key("cm", "CM", Kind.NORMAL, Action.CONTEXT_MENU),
            key("home", "Home", Kind.NORMAL, Action.HOME),
            key("end", "End", Kind.NORMAL, Action.END),
            key("left", "←", Kind.NORMAL, Action.LEFT),
            key("right", "→", Kind.NORMAL, Action.RIGHT),
            key("up", "↑", Kind.NORMAL, Action.UP),
            key("down", "↓", Kind.NORMAL, Action.DOWN),
            key("del", "Del", Kind.NORMAL, Action.DELETE_FORWARD),
            key("insert", "Insert", Kind.NORMAL, Action.INSERT),
            key("pgup", "PgUp", Kind.NORMAL, Action.PAGE_UP),
            key("pgdn", "PgDn", Kind.NORMAL, Action.PAGE_DOWN)
    ));

    private KeyPanelCatalog() {
    }

    private static Key key(String id, String label, Kind kind, Action action) {
        return new Key(id, label, kind, action);
    }

    private static List<Key> buildSymbols() {
        Key[] keys = new Key[SYMBOL_LABELS.length];
        for (int i = 0; i < SYMBOL_LABELS.length; i++) {
            String label = SYMBOL_LABELS[i];
            keys[i] = key("sym_" + label, label, Kind.SYMBOL, Action.SYMBOL);
        }
        return Collections.unmodifiableList(Arrays.asList(keys));
    }

    private static List<Key> buildFunctions() {
        Key[] keys = new Key[12];
        for (int i = 0; i < keys.length; i++) {
            int number = i + 1;
            keys[i] = key("f" + number, "F" + number, Kind.FUNCTION, Action.FUNCTION);
        }
        return Collections.unmodifiableList(Arrays.asList(keys));
    }

    public static List<Key> mainKeys() {
        return MAIN;
    }

    public static List<Key> symbolKeys() {
        return SYMBOLS;
    }

    public static List<Key> functionKeys() {
        return FUNCTIONS;
    }

    public static Key fnKey() {
        return FN;
    }

    public static List<Key> groupKeys(int group) {
        switch (group) {
            case GROUP_FUNCTION:
                return FUNCTION_GROUP;
            case GROUP_SYMBOL:
                return SYMBOLS;
            case GROUP_FUNCTION_KEYS:
                return FUNCTIONS;
            default:
                throw new IllegalArgumentException("unknown key group: " + group);
        }
    }

    public static Key findById(String id) {
        if (id == null) {
            return null;
        }
        for (Key key : FUNCTION_GROUP) {
            if (key.id.equals(id)) {
                return key;
            }
        }
        for (Key key : SYMBOLS) {
            if (key.id.equals(id)) {
                return key;
            }
        }
        for (Key key : FUNCTIONS) {
            if (key.id.equals(id)) {
                return key;
            }
        }
        return null;
    }

    public static int modifierMask(String id) {
        if (id == null) {
            return 0;
        }
        switch (id) {
            case "ctrl":
                return KeyPanelState.CTRL;
            case "alt":
                return KeyPanelState.ALT;
            case "shift":
                return KeyPanelState.SHIFT;
            case "cmd":
                return KeyPanelState.CMD;
            default:
                return 0;
        }
    }
}
