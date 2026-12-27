package com.magicbox.webview;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class FullKeyPanelCatalogCheck {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static List<FullKeyPanelCatalog.Key> findByAction(
            List<FullKeyPanelCatalog.Key> keys, FullKeyPanelCatalog.Action action) {
        List<FullKeyPanelCatalog.Key> result = new ArrayList<>();
        for (FullKeyPanelCatalog.Key key : keys) {
            if (key.action() == action) {
                result.add(key);
            }
        }
        return result;
    }

    private static FullKeyPanelCatalog.Key find(
            List<FullKeyPanelCatalog.Key> keys, String id) {
        for (FullKeyPanelCatalog.Key key : keys) {
            if (key.id().equals(id)) {
                return key;
            }
        }
        return null;
    }

    public static void main(String[] args) {
        List<FullKeyPanelCatalog.Row> letters =
                FullKeyPanelCatalog.rows(FullKeyPanelCatalog.Layer.LETTERS);
        List<FullKeyPanelCatalog.Row> fn =
                FullKeyPanelCatalog.rows(FullKeyPanelCatalog.Layer.FN);
        check(letters.size() == 4, "letter layer row count");
        check(fn.size() == 4, "fn layer row count");
        check(letters.get(0).keys().size() == 10, "letter row 1 size");
        check(letters.get(1).keys().size() == 9, "letter row 2 size");
        check(letters.get(2).keys().size() == 9, "letter row 3 size");
        check(letters.get(3).keys().size() == 7, "letter row 4 size");
        check(fn.get(0).keys().size() == 10, "fn row 1 size");
        check(fn.get(1).keys().size() == 10, "fn row 2 size");
        check(fn.get(2).keys().size() == 10, "fn row 3 size");
        check(fn.get(3).keys().size() == 7, "fn row 4 size");
        check(!letters.get(0).centered(), "letter row 1 not centered");
        check(letters.get(1).centered(), "letter row 2 centered");
        check(!fn.get(1).centered(), "fn row 2 not centered");

        List<FullKeyPanelCatalog.Key> letterKeys =
                FullKeyPanelCatalog.keys(FullKeyPanelCatalog.Layer.LETTERS);
        List<FullKeyPanelCatalog.Key> fnKeys =
                FullKeyPanelCatalog.keys(FullKeyPanelCatalog.Layer.FN);
        check(letterKeys.size() == 35, "letter key count");
        check(fnKeys.size() == 37, "fn key count");

        Set<String> letterIds = new HashSet<>();
        for (FullKeyPanelCatalog.Key key : letterKeys) {
            check(letterIds.add(key.id()), "duplicate letter id " + key.id());
        }
        Set<String> fnIds = new HashSet<>();
        for (FullKeyPanelCatalog.Key key : fnKeys) {
            check(fnIds.add(key.id()), "duplicate fn id " + key.id());
        }
        check(find(letterKeys, "123") == null, "123 key must not exist");
        check(find(fnKeys, "comma") != null, "comma key in fn layer");
        check(find(fnKeys, "period") != null, "period key in fn layer");

        List<FullKeyPanelCatalog.Key> fnCharacters =
                findByAction(fnKeys, FullKeyPanelCatalog.Action.CHARACTER);
        Set<Character> symbols = new HashSet<>();
        for (FullKeyPanelCatalog.Key key : fnCharacters) {
            check(key.mainChar() < 128, "half-width main char " + key.mainChar());
            check(key.shiftedChar() < 128, "half-width shifted char " + key.shiftedChar());
            if (key.mainChar() < '0' || key.mainChar() > '9') {
                symbols.add(key.mainChar());
            }
            if (key.shiftedChar() != 0
                    && (key.shiftedChar() < '0' || key.shiftedChar() > '9')) {
                symbols.add(key.shiftedChar());
            }
            check(key.longPressChar() == key.shiftedChar(),
                    "fn long press char " + key.longPressChar());
        }
        String allSymbols = "`~!@#$%^&*()-_=+[]{}|\\;:'\",<.>/?";
        check(symbols.size() == 32, "fn layer symbol count");
        for (char symbol : allSymbols.toCharArray()) {
            check(symbols.contains(symbol), "fn layer symbol " + symbol);
        }
        check(findByAction(letterKeys, FullKeyPanelCatalog.Action.CHARACTER).size() == 26,
                "letter layer character count");
        for (FullKeyPanelCatalog.Key key : letterKeys) {
            if (key.action() == FullKeyPanelCatalog.Action.CHARACTER) {
                check(key.mainChar() >= 'a' && key.mainChar() <= 'z',
                        "letter main char " + key.mainChar());
                check(key.shiftedChar() == Character.toUpperCase(key.mainChar()),
                        "letter shifted char " + key.shiftedChar());
                check(key.longPressChar() == Character.toUpperCase(key.mainChar()),
                        "letter long press char " + key.longPressChar());
            }
        }

        FullKeyPanelCatalog.Key letterCmd = find(letterKeys, "cmd");
        FullKeyPanelCatalog.Key letterShift = find(letterKeys, "shift");
        FullKeyPanelCatalog.Key letterBackspace = find(letterKeys, "backspace");
        FullKeyPanelCatalog.Key letterSpace = find(letterKeys, "space");
        FullKeyPanelCatalog.Key letterEnter = find(letterKeys, "enter");
        check(letterCmd != null && letterCmd.action() == FullKeyPanelCatalog.Action.CMD_TOGGLE,
                "cmd is modifier in letters");
        check(letterShift != null && letterShift.weight() == 1.5f,
                "letter shift weight");
        check(letterBackspace != null && letterBackspace.weight() == 1.5f,
                "letter backspace weight");
        check(letterSpace != null && "space".equals(letterSpace.icon()),
                "space icon");
        check(letterEnter != null && "enter".equals(letterEnter.icon()),
                "enter icon");

        FullKeyPanelCatalog.Key fnShift = find(fnKeys, "shift");
        FullKeyPanelCatalog.Key fnCmd = find(fnKeys, "cmd");
        FullKeyPanelCatalog.Key fnCtrl = find(fnKeys, "ctrl");
        FullKeyPanelCatalog.Key fnAlt = find(fnKeys, "alt");
        FullKeyPanelCatalog.Key fnDel = find(fnKeys, "del");
        FullKeyPanelCatalog.Key fnSpace = find(fnKeys, "space");
        check(fnShift != null && fnShift.weight() == 1.25f, "fn shift weight");
        check(fnShift != null && "R".equals(fnShift.badge()), "fn shift right badge");
        check(fnCtrl != null && "R".equals(fnCtrl.badge()), "fn ctrl right badge");
        check(fnAlt != null && "R".equals(fnAlt.badge()), "fn alt right badge");
        check(fnCmd != null && fnCmd.action() == FullKeyPanelCatalog.Action.CMD_TAP,
                "fn cmd is momentary");
        check(fnCmd != null && FullKeyPanelCatalog.BADGE_INSTANT.equals(fnCmd.badge()),
                "fn cmd badge");
        check(fnDel != null && fnDel.longPress() == FullKeyPanelCatalog.LongPress.INSERT,
                "del long press insert");
        check(fnDel != null && "Ins".equals(fnDel.hint()), "del insert hint");
        check(fnDel != null && fnDel.longPressChar() == 0,
                "del long press is action not char");
        FullKeyPanelCatalog.Key fnLeft = find(fnKeys, "left");
        FullKeyPanelCatalog.Key fnRight = find(fnKeys, "right");
        FullKeyPanelCatalog.Key fnUp = find(fnKeys, "up");
        FullKeyPanelCatalog.Key fnDown = find(fnKeys, "down");
        check(fnLeft != null && fnLeft.longPress() == FullKeyPanelCatalog.LongPress.HOME,
                "left home");
        check(fnRight != null && fnRight.longPress() == FullKeyPanelCatalog.LongPress.END,
                "right end");
        check(fnUp != null && fnUp.longPress() == FullKeyPanelCatalog.LongPress.PAGE_UP,
                "up page up");
        check(fnDown != null && fnDown.longPress() == FullKeyPanelCatalog.LongPress.PAGE_DOWN,
                "down page down");
        check(fnSpace != null && "space".equals(fnSpace.icon()), "fn space icon");
        check(find(fnKeys, "tab").action() == FullKeyPanelCatalog.Action.TAB, "tab action");
        check(find(fnKeys, "esc").action() == FullKeyPanelCatalog.Action.ESC, "esc action");
        check(find(fnKeys, "menu").action() == FullKeyPanelCatalog.Action.MENU,
                "menu action");
        check(find(fnKeys, "backspace").action()
                == FullKeyPanelCatalog.Action.BACKSPACE, "backspace action");
        check(find(fnKeys, "slash").mainChar() == '/'
                && find(fnKeys, "slash").shiftedChar() == '?', "slash pair");
        check(find(letterKeys, "menu").action() == FullKeyPanelCatalog.Action.MENU,
                "menu action in letter layer");
        check(find(letterKeys, "fn").action() == FullKeyPanelCatalog.Action.FN,
                "fn action in letter layer");
        check(find(fnKeys, "fn").action() == FullKeyPanelCatalog.Action.FN,
                "fn action in fn layer");
        System.out.println("FullKeyPanelCatalogCheck passed");
    }
}
