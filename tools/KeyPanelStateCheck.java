package com.magicbox.webview;

public final class KeyPanelStateCheck {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        KeyPanelState state = new KeyPanelState();
        check(state.modifiers() == 0, "initial empty");
        check(!state.hasAny(), "initial hasAny");
        check(!state.has(KeyPanelState.CTRL), "initial has ctrl");

        state.toggle(KeyPanelState.CTRL);
        check(state.has(KeyPanelState.CTRL), "toggle ctrl on");
        state.toggle(KeyPanelState.CTRL);
        check(!state.has(KeyPanelState.CTRL), "toggle ctrl off");

        state.toggle(KeyPanelState.ALT);
        check(state.has(KeyPanelState.ALT), "toggle alt on");
        state.toggle(KeyPanelState.SHIFT);
        check(state.has(KeyPanelState.SHIFT), "toggle shift on");
        state.toggle(KeyPanelState.CMD);
        check(state.has(KeyPanelState.CMD), "toggle cmd on");
        check(state.hasAny(), "hasAny after three toggles");
        state.clear();
        check(state.modifiers() == 0, "clear");

        state.toggle(KeyPanelState.CTRL);
        state.toggle(KeyPanelState.ALT);
        state.toggle(KeyPanelState.SHIFT);
        state.toggle(KeyPanelState.CMD);
        check(state.modifiers() == KeyPanelState.ALL, "all four together");
        check(state.has(KeyPanelState.CTRL | KeyPanelState.ALT
                | KeyPanelState.SHIFT | KeyPanelState.CMD), "has full combination");
        check(state.consume() == KeyPanelState.ALL, "consume returns combination");
        check(state.modifiers() == 0, "consume clears");
        check(!state.hasAny(), "consume clears hasAny");

        state.toggle(KeyPanelState.CTRL);
        state.toggle(KeyPanelState.CMD);
        int combined = state.modifiers();
        check(combined == (KeyPanelState.CTRL | KeyPanelState.CMD), "combined mask");
        check(state.consume() == combined, "consume combined mask");
        check(state.modifiers() == 0, "consume combined clears");

        state.toggle(KeyPanelState.CTRL);
        state.toggle(0);
        state.toggle(KeyPanelState.ALL);
        state.toggle(16);
        state.toggle(-1);
        check(state.modifiers() == KeyPanelState.CTRL, "invalid masks do not change state");
        state.clear();
        state.toggle(KeyPanelState.ALL);
        check(state.modifiers() == 0, "combined mask is not a toggle target");

        check(KeyPanelState.CTRL == 1, "CTRL value");
        check(KeyPanelState.ALT == 2, "ALT value");
        check(KeyPanelState.SHIFT == 4, "SHIFT value");
        check(KeyPanelState.CMD == 8, "CMD value");
        check(KeyPanelState.ALL == 15, "ALL value");
        System.out.println("KeyPanelStateCheck passed");
    }
}
