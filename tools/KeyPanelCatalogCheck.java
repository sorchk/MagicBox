package com.magicbox.webview;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class KeyPanelCatalogCheck {
    private static final String[] SYMBOLS = {
            "/", ":", ".", "|", "!", ",", ";", "\"", "'", "`", "~", "@",
            "#", "$", "%", "^", "&", "*", "(", ")", "[", "]", "{", "}",
            "<", ">", "-", "_", "=", "+", "?", "\\"
    };

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        List<KeyPanelCatalog.Key> main = KeyPanelCatalog.mainKeys();
        List<KeyPanelCatalog.Key> symbols = KeyPanelCatalog.symbolKeys();
        List<KeyPanelCatalog.Key> functions = KeyPanelCatalog.functionKeys();

        check(main.size() == 16, "main key count");
        check(symbols.size() == 32, "symbol key count");
        check(functions.size() == 12, "function key count");

        String[] mainIds = {
                "ctrl", "alt", "shift", "cmd", "esc", "tab", "home", "end",
                "left", "up", "down", "right", "del", "insert", "pgup", "pgdn"
        };
        String[] mainLabels = {
                "Ctrl", "Alt", "Shift", "Cmd", "Esc", "Tab", "Home", "End",
                "←", "↑", "↓", "→", "Del", "Insert", "PgUp", "PgDn"
        };
        for (int i = 0; i < mainIds.length; i++) {
            check(main.get(i).id.equals(mainIds[i]), "main id " + i);
            check(main.get(i).label.equals(mainLabels[i]), "main label " + i);
        }

        String[] modifierIds = {"ctrl", "alt", "shift", "cmd"};
        KeyPanelCatalog.Action[] modifierActions = {
                KeyPanelCatalog.Action.CTRL, KeyPanelCatalog.Action.ALT,
                KeyPanelCatalog.Action.SHIFT, KeyPanelCatalog.Action.CMD
        };
        int[] modifierMasks = {
                KeyPanelState.CTRL, KeyPanelState.ALT, KeyPanelState.SHIFT, KeyPanelState.CMD
        };
        for (int i = 0; i < modifierIds.length; i++) {
            KeyPanelCatalog.Key key = main.get(i);
            check(key.kind == KeyPanelCatalog.Kind.MODIFIER, "modifier kind " + i);
            check(key.action == modifierActions[i], "modifier action " + i);
            check(KeyPanelCatalog.modifierMask(modifierIds[i]) == modifierMasks[i],
                    "modifier mask " + modifierIds[i]);
        }
        check(KeyPanelCatalog.modifierMask("esc") == 0, "non-modifier mask");
        check(KeyPanelCatalog.modifierMask("unknown") == 0, "unknown mask");

        check(main.get(4).action == KeyPanelCatalog.Action.ESC, "esc action");
        check(main.get(5).action == KeyPanelCatalog.Action.TAB, "tab action");
        check(main.get(6).action == KeyPanelCatalog.Action.HOME, "home action");
        check(main.get(7).action == KeyPanelCatalog.Action.END, "end action");
        check(main.get(8).action == KeyPanelCatalog.Action.LEFT, "left action");
        check(main.get(9).action == KeyPanelCatalog.Action.UP, "up action");
        check(main.get(10).action == KeyPanelCatalog.Action.DOWN, "down action");
        check(main.get(11).action == KeyPanelCatalog.Action.RIGHT, "right action");
        check(main.get(12).action == KeyPanelCatalog.Action.DELETE_FORWARD, "del forward action");
        check(main.get(13).action == KeyPanelCatalog.Action.INSERT, "insert action");
        check(main.get(14).action == KeyPanelCatalog.Action.PAGE_UP, "pgup action");
        check(main.get(15).action == KeyPanelCatalog.Action.PAGE_DOWN, "pgdn action");

        KeyPanelCatalog.Key fn = KeyPanelCatalog.fnKey();
        check(fn.id.equals("fn"), "fn id");
        check(fn.kind == KeyPanelCatalog.Kind.FN_TOGGLE, "fn kind");
        check(fn.action == KeyPanelCatalog.Action.FN_TOGGLE, "fn action");

        for (int i = 0; i < SYMBOLS.length; i++) {
            KeyPanelCatalog.Key key = symbols.get(i);
            check(key.id.equals("sym_" + SYMBOLS[i]), "symbol id " + i);
            check(key.label.equals(SYMBOLS[i]), "symbol label " + i);
            check(key.kind == KeyPanelCatalog.Kind.SYMBOL, "symbol kind " + i);
            check(key.action == KeyPanelCatalog.Action.SYMBOL, "symbol action " + i);
        }
        Set<String> symbolLabels = new HashSet<>();
        for (KeyPanelCatalog.Key key : symbols) {
            check(symbolLabels.add(key.label), "duplicate symbol " + key.label);
        }
        check(symbolLabels.size() == 32, "unique symbols");

        for (int i = 0; i < 12; i++) {
            KeyPanelCatalog.Key key = functions.get(i);
            String name = "f" + (i + 1);
            check(key.id.equals(name), "function id " + i);
            check(key.label.equals("F" + (i + 1)), "function label " + i);
            check(key.kind == KeyPanelCatalog.Kind.FUNCTION, "function kind " + i);
            check(key.action == KeyPanelCatalog.Action.FUNCTION, "function action " + i);
        }

        Set<String> allIds = new HashSet<>();
        List<KeyPanelCatalog.Key> all = new ArrayList<>();
        all.addAll(main);
        all.add(fn);
        all.addAll(symbols);
        all.addAll(functions);
        for (KeyPanelCatalog.Key key : all) {
            check(allIds.add(key.id), "duplicate id " + key.id);
        }
        check(allIds.size() == 61, "all unique ids");
        System.out.println("KeyPanelCatalogCheck passed");
    }
}
