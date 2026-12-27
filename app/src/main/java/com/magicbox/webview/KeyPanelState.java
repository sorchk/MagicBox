package com.magicbox.webview;

public final class KeyPanelState {
    public static final int CTRL = 1;
    public static final int ALT = 2;
    public static final int SHIFT = 4;
    public static final int CMD = 8;
    public static final int ALL = CTRL | ALT | SHIFT | CMD;

    private int modifiers;

    public synchronized int modifiers() {
        return modifiers;
    }

    public synchronized boolean has(int modifiers) {
        return (this.modifiers & modifiers) == modifiers;
    }

    public synchronized boolean hasAny() {
        return modifiers != 0;
    }

    public synchronized void toggle(int modifier) {
        if (modifier == CTRL || modifier == ALT || modifier == SHIFT || modifier == CMD) {
            modifiers ^= modifier;
        }
    }

    public synchronized int consume() {
        int result = modifiers;
        modifiers = 0;
        return result;
    }

    public synchronized void clear() {
        modifiers = 0;
    }
}
