package com.magicbox.webview;

public final class KeyPanelInput {
    public static final int DELETE_NONE = 0;
    public static final int DELETE_BACKSPACE = 1;
    public static final int DELETE_FORWARD = 2;

    private KeyPanelInput() {
    }

    public static int singlePrintableAsciiCode(CharSequence text) {
        if (text == null || text.length() != 1) {
            return -1;
        }
        char c = text.charAt(0);
        return (c >= 0x20 && c <= 0x7e) ? c : -1;
    }

    public static int deleteActionFor(int beforeLength, int afterLength) {
        if (beforeLength == 1 && afterLength == 0) {
            return DELETE_BACKSPACE;
        }
        if (beforeLength == 0 && afterLength == 1) {
            return DELETE_FORWARD;
        }
        return DELETE_NONE;
    }
}
