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
        check(KeyPanelCatalog.GROUP_FUNCTION == 0, "group function constant");
        check(KeyPanelCatalog.GROUP_SYMBOL == 1, "group symbol constant");
        check(KeyPanelCatalog.GROUP_FUNCTION_KEYS == 2, "group function keys constant");
        check(KeyPanelCatalog.GROUP_COUNT == 3, "group count constant");

        List<KeyPanelCatalog.Key> functionGroup =
                KeyPanelCatalog.groupKeys(KeyPanelCatalog.GROUP_FUNCTION);
        List<KeyPanelCatalog.Key> symbolGroup =
                KeyPanelCatalog.groupKeys(KeyPanelCatalog.GROUP_SYMBOL);
        List<KeyPanelCatalog.Key> functionKeysGroup =
                KeyPanelCatalog.groupKeys(KeyPanelCatalog.GROUP_FUNCTION_KEYS);

        check(functionGroup.size() == 20, "function group key count");
        check(symbolGroup.size() == 32, "symbol group key count");
        check(functionKeysGroup.size() == 12, "function keys group key count");

        String[] functionIds = {
                "ctrl", "alt", "shift", "cmd", "esc", "tab", "enter",
                "backspace", "space", "cm", "home", "end", "left", "right",
                "up", "down", "del", "insert", "pgup", "pgdn"
        };
        String[] functionLabels = {
                "Ctrl", "Alt", "Shift", "Cmd", "Esc", "Tab", "Enter",
                "Backspace", "Space", "CM", "Home", "End", "←", "→",
                "↑", "↓", "Del", "Insert", "PgUp", "PgDn"
        };
        KeyPanelCatalog.Action[] functionGroupActions = {
                KeyPanelCatalog.Action.CTRL, KeyPanelCatalog.Action.ALT,
                KeyPanelCatalog.Action.SHIFT, KeyPanelCatalog.Action.CMD,
                KeyPanelCatalog.Action.ESC, KeyPanelCatalog.Action.TAB,
                KeyPanelCatalog.Action.ENTER, KeyPanelCatalog.Action.BACKSPACE,
                KeyPanelCatalog.Action.SPACE, KeyPanelCatalog.Action.CONTEXT_MENU,
                KeyPanelCatalog.Action.HOME, KeyPanelCatalog.Action.END,
                KeyPanelCatalog.Action.LEFT, KeyPanelCatalog.Action.RIGHT,
                KeyPanelCatalog.Action.UP, KeyPanelCatalog.Action.DOWN,
                KeyPanelCatalog.Action.DELETE_FORWARD, KeyPanelCatalog.Action.INSERT,
                KeyPanelCatalog.Action.PAGE_UP, KeyPanelCatalog.Action.PAGE_DOWN
        };
        for (int i = 0; i < functionIds.length; i++) {
            KeyPanelCatalog.Key key = functionGroup.get(i);
            check(key.id.equals(functionIds[i]), "function group id " + i);
            check(key.label.equals(functionLabels[i]), "function group label " + i);
            KeyPanelCatalog.Kind expectedKind = i < 4
                    ? KeyPanelCatalog.Kind.MODIFIER : KeyPanelCatalog.Kind.NORMAL;
            check(key.kind == expectedKind, "function group kind " + i);
            check(key.action == functionGroupActions[i], "function group action " + i);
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
            KeyPanelCatalog.Key key = functionGroup.get(i);
            check(key.kind == KeyPanelCatalog.Kind.MODIFIER, "modifier kind " + i);
            check(key.action == modifierActions[i], "modifier action " + i);
            check(KeyPanelCatalog.modifierMask(modifierIds[i]) == modifierMasks[i],
                    "modifier mask " + modifierIds[i]);
        }
        check(KeyPanelCatalog.modifierMask("esc") == 0, "non-modifier mask");
        check(KeyPanelCatalog.modifierMask("unknown") == 0, "unknown mask");

        KeyPanelCatalog.Key enter = functionGroup.get(6);
        KeyPanelCatalog.Key backspace = functionGroup.get(7);
        KeyPanelCatalog.Key space = functionGroup.get(8);
        KeyPanelCatalog.Key cm = functionGroup.get(9);
        check(enter.id.equals("enter") && enter.label.equals("Enter"), "enter key");
        check(enter.action == KeyPanelCatalog.Action.ENTER, "enter action");
        check(backspace.id.equals("backspace") && backspace.label.equals("Backspace"),
                "backspace key");
        check(backspace.action == KeyPanelCatalog.Action.BACKSPACE, "backspace action");
        check(space.id.equals("space") && space.label.equals("Space"), "space key");
        check(space.action == KeyPanelCatalog.Action.SPACE, "space action");
        check(cm.id.equals("cm") && cm.label.equals("CM"), "cm key");
        check(cm.action == KeyPanelCatalog.Action.CONTEXT_MENU, "cm action");

        for (int i = 0; i < SYMBOLS.length; i++) {
            KeyPanelCatalog.Key key = symbolGroup.get(i);
            check(key.id.equals("sym_" + SYMBOLS[i]), "symbol group id " + i);
            check(key.label.equals(SYMBOLS[i]), "symbol group label " + i);
            check(key.kind == KeyPanelCatalog.Kind.SYMBOL, "symbol group kind " + i);
            check(key.action == KeyPanelCatalog.Action.SYMBOL, "symbol group action " + i);
        }
        Set<String> symbolLabels = new HashSet<>();
        for (KeyPanelCatalog.Key key : symbolGroup) {
            check(symbolLabels.add(key.label), "duplicate symbol " + key.label);
        }
        check(symbolLabels.size() == 32, "unique symbols");

        for (int i = 0; i < 12; i++) {
            KeyPanelCatalog.Key key = functionKeysGroup.get(i);
            check(key.id.equals("f" + (i + 1)), "function keys group id " + i);
            check(key.label.equals("F" + (i + 1)), "function keys group label " + i);
            check(key.kind == KeyPanelCatalog.Kind.FUNCTION, "function keys group kind " + i);
            check(key.action == KeyPanelCatalog.Action.FUNCTION, "function keys group action " + i);
        }

        Set<String> groupIds = new HashSet<>();
        List<KeyPanelCatalog.Key> grouped = new ArrayList<>();
        grouped.addAll(functionGroup);
        grouped.addAll(symbolGroup);
        grouped.addAll(functionKeysGroup);
        for (KeyPanelCatalog.Key key : grouped) {
            check(groupIds.add(key.id), "duplicate group id " + key.id);
            check(!key.id.equals("fn"), "fn id must not exist");
            KeyPanelCatalog.Key found = KeyPanelCatalog.findById(key.id);
            check(found != null, "findById " + key.id);
            check(found.id.equals(key.id), "findById id " + key.id);
            check(found.label.equals(key.label), "findById label " + key.id);
            check(found.kind == key.kind, "findById kind " + key.id);
            check(found.action == key.action, "findById action " + key.id);
        }
        check(groupIds.size() == 64, "group unique ids");
        check(!groupIds.contains("fn"), "fn must not be in groups");
        check(KeyPanelCatalog.findById("fn") == null, "fn must not be found");
        check(KeyPanelCatalog.findById("missing") == null, "unknown id");
        check(KeyPanelCatalog.findById(null) == null, "null id");

        System.out.println("KeyPanelCatalogCheck passed");
    }
}
