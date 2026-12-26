package com.magicbox.webview;

public final class KeyPanelState {
    public static final int CTRL = 1;
    public static final int ALT = 2;
    public static final int SHIFT = 4;
    public static final int CMD = 8;
    public static final int ALL = CTRL | ALT | SHIFT | CMD;

    private int modifiers;

    public int modifiers() {
        return modifiers;
    }

    public boolean has(int modifiers) {
        return (this.modifiers & modifiers) == modifiers;
    }

    public boolean hasAny() {
        return modifiers != 0;
    }

    public void toggle(int modifier) {
        if (modifier == CTRL || modifier == ALT || modifier == SHIFT || modifier == CMD) {
            modifiers ^= modifier;
        }
    }

    public int consume() {
        int result = modifiers;
        modifiers = 0;
        return result;
    }

    public void clear() {
        modifiers = 0;
    }
}
