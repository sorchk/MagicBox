package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class KeyPanelPageModelCheck {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static List<String> idsOf(List<KeyPanelCatalog.Key> keys) {
        List<String> ids = new ArrayList<>();
        for (KeyPanelCatalog.Key key : keys) {
            ids.add(key.id);
        }
        return ids;
    }

    private static void checkPageSizes(
            KeyPanelPageModel.GroupPages result, int... expectedSizes) {
        check(result.pages.size() == expectedSizes.length,
                "page count expected " + expectedSizes.length + " but was " + result.pages.size());
        for (int i = 0; i < expectedSizes.length; i++) {
            check(result.pages.get(i).size() == expectedSizes[i],
                    "page " + i + " size expected " + expectedSizes[i]
                            + " but was " + result.pages.get(i).size());
        }
    }

    private static void checkPagesMatchInput(
            KeyPanelPageModel.GroupPages result, List<KeyPanelCatalog.Key> orderedKeys) {
        List<String> flattened = new ArrayList<>();
        int offset = 0;
        for (List<KeyPanelCatalog.Key> page : result.pages) {
            List<KeyPanelCatalog.Key> expected =
                    orderedKeys.subList(offset, offset + page.size());
            check(idsOf(page).equals(idsOf(expected)),
                    "page content keeps input order at offset " + offset);
            flattened.addAll(idsOf(page));
            offset += page.size();
        }
        check(offset == orderedKeys.size(), "pages cover every input key");
        check(flattened.equals(idsOf(orderedKeys)), "flattened pages equal input order");
    }

    public static void main(String[] args) {
        List<KeyPanelCatalog.Key> functionKeys =
                KeyPanelCatalog.groupKeys(KeyPanelCatalog.GROUP_FUNCTION);
        List<KeyPanelCatalog.Key> symbolKeys =
                KeyPanelCatalog.groupKeys(KeyPanelCatalog.GROUP_SYMBOL);
        List<KeyPanelCatalog.Key> fkeys =
                KeyPanelCatalog.groupKeys(KeyPanelCatalog.GROUP_FUNCTION_KEYS);
        check(functionKeys.size() == 20, "function group has 20 keys");
        check(symbolKeys.size() == 32, "symbol group has 32 keys");
        check(fkeys.size() == 12, "fkey group has 12 keys");

        // Function group: 20 keys, 10 columns, 1 max row, 10 available rows -> 2 pages of 10.
        KeyPanelPageModel.GroupPages functionDefault =
                KeyPanelPageModel.compute(functionKeys, 10, 1, 10);
        check(functionDefault.pageCapacity == 10, "function default page capacity");
        check(functionDefault.visibleRows == 1, "function default visible rows");
        checkPageSizes(functionDefault, 10, 10);
        checkPagesMatchInput(functionDefault, functionKeys);

        // Symbol group: 32 keys, 10 columns, max 4 rows, 4 available rows -> 1 page, 4 rows.
        KeyPanelPageModel.GroupPages symbolFourRows =
                KeyPanelPageModel.compute(symbolKeys, 10, 4, 4);
        check(symbolFourRows.pageCapacity == 40, "symbol 4 rows page capacity");
        check(symbolFourRows.visibleRows == 4, "symbol 4 rows visible rows");
        checkPageSizes(symbolFourRows, 32);
        checkPagesMatchInput(symbolFourRows, symbolKeys);

        // Symbol group with 2 available rows -> capacity 20, 2 pages (20 + 12), 2 rows.
        KeyPanelPageModel.GroupPages symbolTwoRows =
                KeyPanelPageModel.compute(symbolKeys, 10, 4, 2);
        check(symbolTwoRows.pageCapacity == 20, "symbol 2 rows page capacity");
        check(symbolTwoRows.visibleRows == 2, "symbol 2 rows visible rows");
        checkPageSizes(symbolTwoRows, 20, 12);
        checkPagesMatchInput(symbolTwoRows, symbolKeys);

        // Symbol group with 1 available row -> capacity 10, 4 pages (10+10+10+2), 1 row.
        KeyPanelPageModel.GroupPages symbolOneRow =
                KeyPanelPageModel.compute(symbolKeys, 10, 4, 1);
        check(symbolOneRow.pageCapacity == 10, "symbol 1 row page capacity");
        check(symbolOneRow.visibleRows == 1, "symbol 1 row visible rows");
        checkPageSizes(symbolOneRow, 10, 10, 10, 2);
        checkPagesMatchInput(symbolOneRow, symbolKeys);

        // Function group: 20 keys, 6 columns, max 2 rows, 5 available rows -> capacity 12,
        // 2 pages (12 + 8), 2 visible rows. maxRows wins over availableRows.
        KeyPanelPageModel.GroupPages functionNarrow =
                KeyPanelPageModel.compute(functionKeys, 6, 2, 5);
        check(functionNarrow.pageCapacity == 12, "function 6 columns page capacity");
        check(functionNarrow.visibleRows == 2, "function 6 columns visible rows");
        checkPageSizes(functionNarrow, 12, 8);
        checkPagesMatchInput(functionNarrow, functionKeys);

        // F1-F12: 12 keys, 5 columns, max 3 rows, 4 available rows -> 1 page, 3 rows.
        KeyPanelPageModel.GroupPages fkeyPage = KeyPanelPageModel.compute(fkeys, 5, 3, 4);
        check(fkeyPage.pageCapacity == 15, "fkeys page capacity");
        check(fkeyPage.visibleRows == 3, "fkeys visible rows");
        checkPageSizes(fkeyPage, 12);
        checkPagesMatchInput(fkeyPage, fkeys);

        // Page contents preserve arbitrary input order (no sorting or wrapping).
        List<KeyPanelCatalog.Key> reversed = new ArrayList<>(functionKeys);
        Collections.reverse(reversed);
        KeyPanelPageModel.GroupPages reversedResult =
                KeyPanelPageModel.compute(reversed, 10, 1, 10);
        checkPageSizes(reversedResult, 10, 10);
        checkPagesMatchInput(reversedResult, reversed);
        check(reversedResult.pages.get(0).get(0).id.equals("pgdn"),
                "reversed input keeps pgdn first");

        // capacityRows = max(1, min(maxRows, availableRows)).
        KeyPanelPageModel.GroupPages zeroAvailable =
                KeyPanelPageModel.compute(symbolKeys, 10, 4, 0);
        check(zeroAvailable.pageCapacity == 10, "available 0 clamps capacity rows to 1");
        check(zeroAvailable.visibleRows == 1, "available 0 visible rows");
        checkPageSizes(zeroAvailable, 10, 10, 10, 2);

        KeyPanelPageModel.GroupPages negativeMaxRows =
                KeyPanelPageModel.compute(symbolKeys, 10, -2, 3);
        check(negativeMaxRows.pageCapacity == 10, "negative maxRows clamps capacity rows to 1");
        check(negativeMaxRows.visibleRows == 1, "negative maxRows visible rows");
        checkPageSizes(negativeMaxRows, 10, 10, 10, 2);

        // clampPage covers negatives, out-of-range and multi-page values.
        check(KeyPanelPageModel.clampPage(-1, 3) == 0, "clamp page negative");
        check(KeyPanelPageModel.clampPage(-99, 1) == 0, "clamp page far negative");
        check(KeyPanelPageModel.clampPage(0, 3) == 0, "clamp page zero");
        check(KeyPanelPageModel.clampPage(1, 3) == 1, "clamp page inside");
        check(KeyPanelPageModel.clampPage(2, 3) == 2, "clamp page last");
        check(KeyPanelPageModel.clampPage(3, 3) == 2, "clamp page at count");
        check(KeyPanelPageModel.clampPage(99, 3) == 2, "clamp page beyond range");
        check(KeyPanelPageModel.clampPage(0, 1) == 0, "clamp page single zero");
        check(KeyPanelPageModel.clampPage(5, 1) == 0, "clamp page single beyond");
        check(KeyPanelPageModel.clampPage(0, 0) == 0, "clamp page zero count zero");
        check(KeyPanelPageModel.clampPage(5, 0) == 0, "clamp page zero count positive");
        check(KeyPanelPageModel.clampPage(-5, 0) == 0, "clamp page zero count negative");
        check(KeyPanelPageModel.clampPage(5, -3) == 0, "clamp page negative count");
        check(KeyPanelPageModel.clampPage(-5, -3) == 0, "clamp page negative count and page");
        check(KeyPanelPageModel.clampPage(4, 5) == 4, "clamp page five pages inside");
        check(KeyPanelPageModel.clampPage(5, 5) == 4, "clamp page five pages at count");

        System.out.println("KeyPanelPageModelCheck passed");
    }
}
