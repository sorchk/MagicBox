package com.magicbox.webview;

public final class PageScrollMode {
    public static final int MODE_DEFAULT = 0;
    public static final int MODE_ZOOM = 1;
    public static final int MODE_NATIVE = 2;
    public static final String[] OPTION_KEYS = {"default", "zoom", "native"};
    private static final String LEGACY_AUTO_KEY = "auto";

    private PageScrollMode() {}

    public static String keyOf(int mode) {
        if (mode < 0 || mode >= OPTION_KEYS.length) {
            return OPTION_KEYS[MODE_DEFAULT];
        }
        return OPTION_KEYS[mode];
    }

    public static int normalize(String key) {
        if (key == null) {
            return MODE_DEFAULT;
        }
        // 旧的“自动适配”模式已移除，按“自由缩放”处理。
        if (LEGACY_AUTO_KEY.equals(key)) {
            return MODE_ZOOM;
        }
        for (int index = 0; index < OPTION_KEYS.length; index += 1) {
            if (OPTION_KEYS[index].equals(key)) {
                return index;
            }
        }
        return MODE_DEFAULT;
    }

    public static int modeAt(int index) {
        if (index < 0 || index >= OPTION_KEYS.length) {
            return MODE_DEFAULT;
        }
        return index;
    }

    public static int indexOf(int mode) {
        if (mode < 0 || mode >= OPTION_KEYS.length) {
            return MODE_DEFAULT;
        }
        return mode;
    }
}
