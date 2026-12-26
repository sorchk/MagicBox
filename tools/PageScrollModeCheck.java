package com.magicbox.webview;

public final class PageScrollModeCheck {
    public static void main(String[] args) {
        check(PageScrollMode.normalize(null) == PageScrollMode.MODE_DEFAULT, "null -> default");
        check(PageScrollMode.normalize("") == PageScrollMode.MODE_DEFAULT, "empty -> default");
        check(PageScrollMode.normalize("bogus") == PageScrollMode.MODE_DEFAULT, "unknown -> default");
        check(PageScrollMode.normalize("auto") == PageScrollMode.MODE_ZOOM, "legacy auto -> zoom");
        check(PageScrollMode.normalize("zoom") == PageScrollMode.MODE_ZOOM, "zoom key");
        check(PageScrollMode.normalize("native") == PageScrollMode.MODE_NATIVE, "native key");
        check("default".equals(PageScrollMode.keyOf(99)), "unknown key -> default");
        check(PageScrollMode.modeAt(PageScrollMode.indexOf(PageScrollMode.MODE_NATIVE))
                == PageScrollMode.MODE_NATIVE, "index roundtrip");
        check(PageScrollMode.modeAt(-1) == PageScrollMode.MODE_DEFAULT
                && PageScrollMode.modeAt(9) == PageScrollMode.MODE_DEFAULT, "index bounds");
        check(PageScrollMode.indexOf(99) == 0, "unknown index -> 0");
        System.out.println("PageScrollModeCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
