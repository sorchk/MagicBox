package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 独立全键盘的固定键位目录；不依赖旧按键面板的分组和设置。 */
public final class FullKeyPanelCatalog {
    public static final String BADGE_INSTANT = "instant";

    private FullKeyPanelCatalog() {
    }

    public enum Layer {
        LETTERS,
        FN
    }

    public enum Action {
        CHARACTER,
        CTRL,
        ALT,
        SHIFT,
        CMD_TOGGLE,
        CMD_TAP,
        BACKSPACE,
        ENTER,
        SPACE,
        TAB,
        ESC,
        MENU,
        FN,
        DELETE_FORWARD,
        ARROW_LEFT,
        ARROW_RIGHT,
        ARROW_UP,
        ARROW_DOWN
    }

    public enum LongPress {
        NONE,
        HOME,
        END,
        PAGE_UP,
        PAGE_DOWN,
        INSERT
    }

    public static final class Key {
        private final String id;
        private final String label;
        private final String hint;
        private final String icon;
        private final char mainChar;
        private final char shiftedChar;
        private final char longPressChar;
        private final float weight;
        private final Action action;
        private final LongPress longPress;
        private final String badge;

        private Key(String id, String label, String hint, String icon,
                    char mainChar, char shiftedChar, char longPressChar, float weight,
                    Action action, LongPress longPress, String badge) {
            this.id = id;
            this.label = label;
            this.hint = hint == null ? "" : hint;
            this.icon = icon;
            this.mainChar = mainChar;
            this.shiftedChar = shiftedChar;
            this.longPressChar = longPressChar;
            this.weight = weight;
            this.action = action;
            this.longPress = longPress == null ? LongPress.NONE : longPress;
            this.badge = badge == null ? "" : badge;
        }

        public String id() { return id; }
        public String label() { return label; }
        public String hint() { return hint; }
        public String icon() { return icon; }
        public char mainChar() { return mainChar; }
        public char shiftedChar() { return shiftedChar; }
        public char longPressChar() { return longPressChar; }
        public float weight() { return weight; }
        public Action action() { return action; }
        public LongPress longPress() { return longPress; }
        public String badge() { return badge; }
    }

    public static final class Row {
        private final List<Key> keys;
        private final boolean centered;

        private Row(List<Key> keys, boolean centered) {
            this.keys = Collections.unmodifiableList(new ArrayList<>(keys));
            this.centered = centered;
        }

        public List<Key> keys() { return keys; }
        public boolean centered() { return centered; }
    }

    private static final List<Row> LETTER_ROWS = buildLetterRows();
    private static final List<Row> FN_ROWS = buildFnRows();

    public static List<Row> rows(Layer layer) {
        if (layer == Layer.FN) {
            return FN_ROWS;
        }
        return LETTER_ROWS;
    }

    public static List<Key> keys(Layer layer) {
        List<Key> result = new ArrayList<>();
        for (Row row : rows(layer)) {
            result.addAll(row.keys());
        }
        return Collections.unmodifiableList(result);
    }

    private static List<Row> buildLetterRows() {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(Arrays.asList(
                letter("q"), letter("w"), letter("e"), letter("r"), letter("t"),
                letter("y"), letter("u"), letter("i"), letter("o"), letter("p")),
                false));
        rows.add(new Row(Arrays.asList(
                letter("a"), letter("s"), letter("d"), letter("f"), letter("g"),
                letter("h"), letter("j"), letter("k"), letter("l")),
                true));
        rows.add(new Row(Arrays.asList(
                icon("shift", "Shift", "shift", 1.5f, Action.SHIFT, null, null),
                letter("z"), letter("x"), letter("c"), letter("v"),
                letter("b"), letter("n"), letter("m"),
                icon("backspace", "退格", "backspace", 1.5f, Action.BACKSPACE, null, null)),
                false));
        rows.add(new Row(bottomRow(false), false));
        return Collections.unmodifiableList(rows);
    }

    private static List<Row> buildFnRows() {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(Arrays.asList(
                fnChar("digit_1", "1", "!", '1', '!'),
                fnChar("digit_2", "2", "@", '2', '@'),
                fnChar("digit_3", "3", "#", '3', '#'),
                fnChar("digit_4", "4", "$", '4', '$'),
                fnChar("digit_5", "5", "%", '5', '%'),
                fnChar("digit_6", "6", "^", '6', '^'),
                fnChar("digit_7", "7", "&", '7', '&'),
                fnChar("digit_8", "8", "*", '8', '*'),
                fnChar("digit_9", "9", "(", '9', '('),
                fnChar("digit_0", "0", ")", '0', ')')),
                false));
        rows.add(new Row(Arrays.asList(
                fnChar("grave", "`", "~", '`', '~'),
                fnChar("minus", "-", "_", '-', '_'),
                fnChar("equals", "=", "+", '=', '+'),
                fnChar("left_bracket", "[", "{", '[', '{'),
                fnChar("right_bracket", "]", "}", ']', '}'),
                fnChar("backslash", "\\", "|", '\\', '|'),
                fnChar("semicolon", ";", ":", ';', ':'),
                fnChar("quote", "'", "\"", '\'', '"'),
                fnChar("comma", ",", "<", ',', '<'),
                fnChar("period", ".", ">", '.', '>')),
                false));
        rows.add(new Row(Arrays.asList(
                icon("shift", "Shift", "shift", 1.25f, Action.SHIFT, null, "R"),
                fnChar("slash", "/", "?", '/', '?'),
                fnAction("tab", "Tab", Action.TAB, 1f, null, null),
                fnAction("esc", "Esc", Action.ESC, 1f, null, null),
                fnAction("left", "←", Action.ARROW_LEFT, 1f, "Home", LongPress.HOME),
                fnAction("right", "→", Action.ARROW_RIGHT, 1f, "End", LongPress.END),
                fnAction("up", "↑", Action.ARROW_UP, 1f, "PgUp", LongPress.PAGE_UP),
                fnAction("down", "↓", Action.ARROW_DOWN, 1f, "PgDn", LongPress.PAGE_DOWN),
                fnAction("del", "Del", Action.DELETE_FORWARD, 1f, "Ins", LongPress.INSERT),
                icon("backspace", "退格", "backspace", 1.25f, Action.BACKSPACE, null, null)),
                false));
        rows.add(new Row(bottomRow(true), false));
        return Collections.unmodifiableList(rows);
    }

    private static List<Key> bottomRow(boolean fn) {
        return Arrays.asList(
                new Key("ctrl", "Ctrl", null, null, '\0', '\0', '\0', 1.15f,
                        Action.CTRL, null, fn ? "R" : null),
                new Key("alt", "Alt", null, null, '\0', '\0', '\0', 1.15f,
                        Action.ALT, null, fn ? "R" : null),
                new Key("cmd", "Cmd", null, "cmd", '\0', '\0', '\0', 1.15f,
                        fn ? Action.CMD_TAP : Action.CMD_TOGGLE, null,
                        fn ? BADGE_INSTANT : null),
                new Key("space", "空格", null, "space", '\0', '\0', '\0', 3.0f,
                        Action.SPACE, null, null),
                new Key("fn", "Fn", null, null, '\0', '\0', '\0', 1.15f,
                        Action.FN, null, null),
                new Key("menu", "Menu", null, null, '\0', '\0', '\0', 1.15f,
                        Action.MENU, null, null),
                new Key("enter", "回车", null, "enter", '\0', '\0', '\0', 1.35f,
                        Action.ENTER, null, null));
    }

    private static Key letter(String lower) {
        char main = lower.charAt(0);
        char upper = Character.toUpperCase(main);
        return new Key(lower, String.valueOf(upper), "", null,
                main, upper, upper, 1f,
                Action.CHARACTER, null, null);
    }

    private static Key fnChar(String id, String label, String hint,
                              char main, char shifted) {
        return new Key(id, label, hint, null, main, shifted, shifted, 1f,
                Action.CHARACTER, null, null);
    }

    private static Key fnAction(String id, String label, Action action,
                                float weight, String hint, LongPress longPress) {
        return new Key(id, label, hint, null, '\0', '\0', '\0', weight,
                action, longPress, null);
    }

    private static Key icon(String id, String label, String icon, float weight,
                            Action action, String hint, String badge) {
        return new Key(id, label, hint, icon, '\0', '\0', '\0', weight,
                action, null, badge);
    }
}
