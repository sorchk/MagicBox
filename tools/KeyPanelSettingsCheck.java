package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class KeyPanelSettingsCheck {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void checkThrowsIllegalArgument(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static List<String> idsOf(List<KeyPanelCatalog.Key> keys) {
        List<String> ids = new ArrayList<>();
        for (KeyPanelCatalog.Key key : keys) {
            ids.add(key.id);
        }
        return ids;
    }

    private static List<String> list(String... values) {
        return new ArrayList<>(Arrays.asList(values));
    }

    public static void main(String[] args) {
        KeyPanelSettings defaults = KeyPanelSettings.defaults();

        // Defaults for all three groups: function 8x2, symbols 10x4, F1-F12 6x2.
        int[] expectedDefaultColumns = {8, 10, 6};
        int[] expectedDefaultRows = {2, 4, 2};
        List<String> expectedDefaultFunction = list(
                "ctrl", "alt", "left", "up", "down", "right", "tab", "esc",
                "shift", "cmd", "home", "pgup", "pgdn", "end", "insert", "del",
                "enter", "cm", "backspace", "space");
        List<String> expectedDefaultSymbol = list(
                "sym_/", "sym_:", "sym_.", "sym_,", "sym_;", "sym_|", "sym__",
                "sym_\"", "sym_'", "sym_`", "sym_~", "sym_!", "sym_@", "sym_#",
                "sym_$", "sym_%", "sym_^", "sym_&", "sym_*", "sym_?", "sym_(",
                "sym_)", "sym_[", "sym_]", "sym_{", "sym_}", "sym_<", "sym_>",
                "sym_+", "sym_-", "sym_=", "sym_\\");
        List<String> expectedDefaultFkeys = list(
                "f1", "f2", "f3", "f4", "f5", "f6",
                "f7", "f8", "f9", "f10", "f11", "f12");
        for (int group = 0; group < KeyPanelCatalog.GROUP_COUNT; group++) {
            check(defaults.columns(group) == KeyPanelSettings.defaultColumns(group),
                    "default columns group " + group);
            check(defaults.rows(group) == KeyPanelSettings.defaultRows(group),
                    "default rows group " + group);
            check(defaults.columns(group) == expectedDefaultColumns[group],
                    "default columns value group " + group);
            check(defaults.rows(group) == expectedDefaultRows[group],
                    "default rows value group " + group);
            check(defaults.order(group).size() == KeyPanelCatalog.groupKeys(group).size(),
                    "default order size group " + group);
        }
        check(defaults.order(0).equals(expectedDefaultFunction), "default order function group");
        check(defaults.order(1).equals(expectedDefaultSymbol), "default order symbol group");
        check(defaults.order(2).equals(expectedDefaultFkeys), "default order fkeys group");
        check(defaults.order(2).equals(idsOf(KeyPanelCatalog.groupKeys(2))),
                "default order fkeys matches catalog");
        check(defaults.opacity() == 0, "default opacity");
        check(KeyPanelSettings.MIN_COLUMNS == 4, "min columns constant");
        check(KeyPanelSettings.MAX_COLUMNS == 10, "max columns constant");
        check(KeyPanelSettings.MIN_ROWS == 1, "min rows constant");
        check(KeyPanelSettings.MAX_ROWS == 4, "max rows constant");
        check(KeyPanelSettings.MIN_OPACITY == 0, "min opacity constant");
        check(KeyPanelSettings.MAX_OPACITY == 100, "max opacity constant");

        // Clamp boundaries.
        check(KeyPanelSettings.clampColumns(Integer.MIN_VALUE) == 4, "clamp columns min");
        check(KeyPanelSettings.clampColumns(3) == 4, "clamp columns below");
        check(KeyPanelSettings.clampColumns(4) == 4, "clamp columns lower bound");
        check(KeyPanelSettings.clampColumns(7) == 7, "clamp columns inside");
        check(KeyPanelSettings.clampColumns(10) == 10, "clamp columns upper bound");
        check(KeyPanelSettings.clampColumns(11) == 10, "clamp columns above");
        check(KeyPanelSettings.clampColumns(Integer.MAX_VALUE) == 10, "clamp columns max");
        check(KeyPanelSettings.clampRows(Integer.MIN_VALUE) == 1, "clamp rows min");
        check(KeyPanelSettings.clampRows(0) == 1, "clamp rows below");
        check(KeyPanelSettings.clampRows(1) == 1, "clamp rows lower bound");
        check(KeyPanelSettings.clampRows(2) == 2, "clamp rows inside");
        check(KeyPanelSettings.clampRows(4) == 4, "clamp rows upper bound");
        check(KeyPanelSettings.clampRows(5) == 4, "clamp rows above");
        check(KeyPanelSettings.clampRows(Integer.MAX_VALUE) == 4, "clamp rows max");
        check(KeyPanelSettings.clampOpacity(Integer.MIN_VALUE) == 0, "clamp opacity min");
        check(KeyPanelSettings.clampOpacity(-1) == 0, "clamp opacity below");
        check(KeyPanelSettings.clampOpacity(0) == 0, "clamp opacity lower bound");
        check(KeyPanelSettings.clampOpacity(55) == 55, "clamp opacity inside");
        check(KeyPanelSettings.clampOpacity(100) == 100, "clamp opacity upper bound");
        check(KeyPanelSettings.clampOpacity(101) == 100, "clamp opacity above");
        check(KeyPanelSettings.clampOpacity(Integer.MAX_VALUE) == 100, "clamp opacity max");

        // Each with* changes only its own group/field, leaving the original intact.
        KeyPanelSettings colsChanged = defaults.withColumns(KeyPanelCatalog.GROUP_SYMBOL, 6);
        check(colsChanged.columns(0) == 8, "withColumns leaves group 0");
        check(colsChanged.columns(1) == 6, "withColumns sets group 1");
        check(colsChanged.columns(2) == 6, "withColumns leaves group 2");
        check(colsChanged.rows(0) == 2 && colsChanged.rows(1) == 4
                && colsChanged.rows(2) == 2, "withColumns leaves rows");
        check(colsChanged.opacity() == 0, "withColumns leaves opacity");
        check(colsChanged.order(1).equals(defaults.order(1)), "withColumns leaves order");
        check(defaults.columns(1) == 10, "original unchanged after withColumns");

        KeyPanelSettings rowsChanged = defaults.withRows(KeyPanelCatalog.GROUP_FUNCTION_KEYS, 3);
        check(rowsChanged.rows(0) == 2, "withRows leaves group 0");
        check(rowsChanged.rows(1) == 4, "withRows leaves group 1");
        check(rowsChanged.rows(2) == 3, "withRows sets group 2");
        check(rowsChanged.columns(2) == 6, "withRows leaves columns");
        check(rowsChanged.opacity() == 0, "withRows leaves opacity");
        check(defaults.rows(2) == 2, "original unchanged after withRows");

        KeyPanelSettings opacityChanged = defaults.withOpacity(65);
        check(opacityChanged.opacity() == 65, "withOpacity sets value");
        for (int group = 0; group < KeyPanelCatalog.GROUP_COUNT; group++) {
            check(opacityChanged.columns(group) == defaults.columns(group),
                    "withOpacity leaves columns " + group);
            check(opacityChanged.rows(group) == defaults.rows(group),
                    "withOpacity leaves rows " + group);
            check(opacityChanged.order(group).equals(defaults.order(group)),
                    "withOpacity leaves order " + group);
        }
        check(defaults.opacity() == 0, "original unchanged after withOpacity");
        check(defaults.withOpacity(200).opacity() == 100, "withOpacity clamps high");
        check(defaults.withOpacity(-20).opacity() == 0, "withOpacity clamps low");
        check(defaults.withColumns(0, 99).columns(0) == 10, "withColumns clamps high");
        check(defaults.withColumns(0, 1).columns(0) == 4, "withColumns clamps low");
        check(defaults.withRows(0, 99).rows(0) == 4, "withRows clamps high");
        check(defaults.withRows(0, 0).rows(0) == 1, "withRows clamps low");

        List<String> reordered = list("esc", "ctrl");
        KeyPanelSettings orderChanged = defaults.withOrder(KeyPanelCatalog.GROUP_FUNCTION, reordered);
        List<String> expectedOrder = list(
                "esc", "ctrl", "alt", "shift", "cmd", "tab", "enter", "backspace",
                "space", "cm", "home", "end", "left", "right", "up", "down",
                "del", "insert", "pgup", "pgdn");
        check(orderChanged.order(0).equals(expectedOrder), "withOrder normalizes prefix");
        check(orderChanged.order(1).equals(defaults.order(1)), "withOrder leaves group 1");
        check(orderChanged.order(2).equals(defaults.order(2)), "withOrder leaves group 2");
        check(defaults.order(0).get(0).equals("ctrl"), "original unchanged after withOrder");
        check(orderChanged.columns(0) == 8 && orderChanged.rows(0) == 2
                && orderChanged.opacity() == 0, "withOrder leaves other settings");

        reordered.add("nowhere");
        check(orderChanged.order(0).equals(expectedOrder), "withOrder copies input list");

        // Returned lists are immutable.
        List<String> returnedOrder = defaults.order(0);
        try {
            returnedOrder.add("x");
            throw new AssertionError("order list should be immutable");
        } catch (UnsupportedOperationException expected) {
            // expected
        }

        // normalizeOrder: unknown, duplicate, cross-group and missing ids.
        List<String> rawOrder = list(
                "sym_/", "f1", "ctrl", "ctrl", "bogus", null, "esc", "ctrl");
        List<String> normalized = KeyPanelSettings.normalizeOrder(
                KeyPanelCatalog.GROUP_FUNCTION, rawOrder);
        List<String> expectedNormalized = list(
                "ctrl", "esc", "alt", "shift", "cmd", "tab", "enter", "backspace",
                "space", "cm", "home", "end", "left", "right", "up", "down",
                "del", "insert", "pgup", "pgdn");
        check(normalized.equals(expectedNormalized), "normalizeOrder filtering and append");
        check(normalized.size() == KeyPanelCatalog.groupKeys(0).size(),
                "normalizeOrder complete group");

        List<String> symbolRaw = list("sym_\\", "sym_/", "sym_/", "f2", "ctrl");
        List<String> symbolNormalized = KeyPanelSettings.normalizeOrder(
                KeyPanelCatalog.GROUP_SYMBOL, symbolRaw);
        List<String> expectedSymbol = list(
                "sym_\\", "sym_/", "sym_:", "sym_.", "sym_|", "sym_!", "sym_,",
                "sym_;", "sym_\"", "sym_'", "sym_`", "sym_~", "sym_@", "sym_#",
                "sym_$", "sym_%", "sym_^", "sym_&", "sym_*", "sym_(", "sym_)",
                "sym_[", "sym_]", "sym_{", "sym_}", "sym_<", "sym_>", "sym_-",
                "sym__", "sym_=", "sym_+", "sym_?");
        check(symbolNormalized.equals(expectedSymbol), "normalizeOrder symbol group");

        List<String> functionRaw = list("f12", "f1", "f12", "sym_/");
        List<String> functionNormalized = KeyPanelSettings.normalizeOrder(
                KeyPanelCatalog.GROUP_FUNCTION_KEYS, functionRaw);
        List<String> expectedFunction = list(
                "f12", "f1", "f2", "f3", "f4", "f5", "f6", "f7", "f8", "f9", "f10", "f11");
        check(functionNormalized.equals(expectedFunction), "normalizeOrder fkeys group");

        // Newline serialization/parsing with commas and quotes in ids.
        List<String> trickyIds = list("a,b", "\"quoted\"", "single'quote", "{}[]()");
        String serialized = KeyPanelSettings.serializeOrder(trickyIds);
        check(serialized.equals("a,b\n\"quoted\"\nsingle'quote\n{}[]()"),
                "serializeOrder keeps commas inside ids and uses newlines");
        check(KeyPanelSettings.serializeOrder(list("plain", "ids")).equals("plain\nids"),
                "serializeOrder uses newline delimiter");
        check(KeyPanelSettings.parseOrder(serialized).equals(trickyIds),
                "parseOrder round trip commas and quotes");
        check(KeyPanelSettings.parseOrder("").isEmpty(), "parseOrder empty");
        check(KeyPanelSettings.parseOrder("a,b\n\"q\"\n").equals(list("a,b", "\"q\"")),
                "parseOrder ignores empty lines");
        check(KeyPanelSettings.serializeOrder(Collections.<String>emptyList()).isEmpty(),
                "serializeOrder empty");

        // from(): short arrays, out-of-range values, missing or messy orders.
        List<List<String>> orders = new ArrayList<>();
        orders.add(list("esc", "ctrl", "ctrl", "sym_/", "f1", "bogus"));
        List<String> expectedBuiltOrder0 = list(
                "esc", "ctrl", "alt", "shift", "cmd", "tab", "enter", "backspace",
                "space", "cm", "home", "end", "left", "right", "up", "down",
                "del", "insert", "pgup", "pgdn");

        KeyPanelSettings built = KeyPanelSettings.from(
                new int[] {3, 7, 11, 12},
                new int[] {0, 2},
                150,
                orders);
        check(built.columns(0) == 4, "from clamps columns low group 0");
        check(built.columns(1) == 7, "from keeps columns group 1");
        check(built.columns(2) == 10, "from clamps columns high group 2");
        check(built.rows(0) == 1, "from clamps rows low");
        check(built.rows(1) == 2, "from keeps rows group 1");
        check(built.rows(2) == 2, "from fills missing rows with default");
        check(built.opacity() == 100, "from clamps opacity");
        check(built.order(0).equals(expectedBuiltOrder0), "from normalizes order group 0");
        check(built.order(1).equals(defaults.order(1)), "from fills missing order group 1");
        check(built.order(2).equals(defaults.order(2)), "from fills missing order group 2");

        List<List<String>> nullOrderEntry = new ArrayList<>();
        nullOrderEntry.add(null);
        nullOrderEntry.add(list("sym_/"));
        KeyPanelSettings missingEntry = KeyPanelSettings.from(
                new int[] {10, 10, 10},
                new int[] {1, 1, 1},
                0,
                nullOrderEntry);
        check(missingEntry.order(0).equals(defaults.order(0)),
                "from null order entry uses default group 0");
        List<String> expectedSymbolOrder = list(
                "sym_/", "sym_:", "sym_.", "sym_|", "sym_!", "sym_,", "sym_;",
                "sym_\"", "sym_'", "sym_`", "sym_~", "sym_@", "sym_#", "sym_$",
                "sym_%", "sym_^", "sym_&", "sym_*", "sym_(", "sym_)", "sym_[",
                "sym_]", "sym_{", "sym_}", "sym_<", "sym_>", "sym_-", "sym__",
                "sym_=", "sym_+", "sym_?", "sym_\\");
        check(missingEntry.order(1).equals(expectedSymbolOrder),
                "from normalizes present order entry");
        check(missingEntry.order(2).equals(defaults.order(2)),
                "from missing third order entry uses default");

        // from(): null arguments throw IllegalArgumentException, not NPE.
        checkThrowsIllegalArgument(
                () -> KeyPanelSettings.from(null, new int[] {1, 1, 1}, 0, orders),
                "from null columns");
        checkThrowsIllegalArgument(
                () -> KeyPanelSettings.from(new int[] {10, 10, 10}, null, 0, orders),
                "from null rows");
        checkThrowsIllegalArgument(
                () -> KeyPanelSettings.from(new int[] {10, 10, 10}, new int[] {1, 1, 1}, 0, null),
                "from null orders");
        checkThrowsIllegalArgument(
                () -> KeyPanelSettings.normalizeOrder(KeyPanelCatalog.GROUP_FUNCTION, null),
                "normalizeOrder null ids");
        checkThrowsIllegalArgument(
                () -> KeyPanelSettings.serializeOrder(null),
                "serializeOrder null ids");
        checkThrowsIllegalArgument(
                () -> KeyPanelSettings.parseOrder(null),
                "parseOrder null raw");

        // Invalid groups throw IllegalArgumentException instead of silently succeeding.
        for (int badGroup : new int[] {-1, KeyPanelCatalog.GROUP_COUNT, 99}) {
            checkThrowsIllegalArgument(() -> defaults.columns(badGroup),
                    "columns invalid group " + badGroup);
            checkThrowsIllegalArgument(() -> defaults.rows(badGroup),
                    "rows invalid group " + badGroup);
            checkThrowsIllegalArgument(() -> defaults.order(badGroup),
                    "order invalid group " + badGroup);
            checkThrowsIllegalArgument(() -> defaults.withColumns(badGroup, 6),
                    "withColumns invalid group " + badGroup);
            checkThrowsIllegalArgument(() -> defaults.withRows(badGroup, 2),
                    "withRows invalid group " + badGroup);
            checkThrowsIllegalArgument(() -> defaults.withOrder(badGroup, list("ctrl")),
                    "withOrder invalid group " + badGroup);
            checkThrowsIllegalArgument(() -> KeyPanelSettings.defaultColumns(badGroup),
                    "defaultColumns invalid group " + badGroup);
            checkThrowsIllegalArgument(() -> KeyPanelSettings.defaultRows(badGroup),
                    "defaultRows invalid group " + badGroup);
            checkThrowsIllegalArgument(
                    () -> KeyPanelSettings.normalizeOrder(badGroup, list("ctrl")),
                    "normalizeOrder invalid group " + badGroup);
        }
        checkThrowsIllegalArgument(() -> defaults.withOrder(0, null),
                "withOrder null ids");

        // equals/hashCode are value based across all fields.
        KeyPanelSettings sameAsDefaults = KeyPanelSettings.from(
                new int[] {8, 10, 6},
                new int[] {2, 4, 2},
                0,
                Collections.<List<String>>emptyList());
        check(defaults.equals(KeyPanelSettings.defaults()), "defaults value equality");
        check(defaults.hashCode() == KeyPanelSettings.defaults().hashCode(),
                "defaults hash equality");
        check(defaults.equals(sameAsDefaults), "from default arrays equals defaults");
        check(defaults.hashCode() == sameAsDefaults.hashCode(),
                "from default arrays hash equality");
        check(!defaults.equals(null), "not equal null");
        check(!defaults.equals("defaults"), "not equal other type");
        check(!defaults.equals(defaults.withColumns(0, 9)), "columns affect equality");
        check(!defaults.equals(defaults.withRows(0, 3)), "rows affect equality");
        check(!defaults.equals(defaults.withOpacity(1)), "opacity affects equality");
        check(!defaults.equals(defaults.withOrder(0, list("esc"))), "order affects equality");
        KeyPanelSettings a = defaults.withColumns(1, 5).withRows(2, 3)
                .withOpacity(40).withOrder(0, list("esc", "ctrl"));
        KeyPanelSettings b = KeyPanelSettings.from(
                new int[] {8, 5, 6},
                new int[] {2, 4, 3},
                40,
                Arrays.asList(expectedOrder, defaults.order(1), defaults.order(2)));
        check(a.equals(b), "multi-field value equality");
        check(a.hashCode() == b.hashCode(), "multi-field hash equality");
        check(!a.equals(defaults), "multi-field not equal defaults");

        System.out.println("KeyPanelSettingsCheck passed");
    }
}
