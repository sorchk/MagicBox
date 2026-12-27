package com.magicbox.webview;

public final class FullKeyPanelStateCheck {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        FullKeyPanelState state = new FullKeyPanelState();
        check(state.layer() == FullKeyPanelCatalog.Layer.LETTERS, "default layer");
        check(!state.hasAnyModifier(), "default no modifiers");
        check(!state.isCapsLock(), "default no caps lock");
        check(!state.effectiveUppercase(), "default lowercase");

        state.toggleModifier(FullKeyPanelState.CTRL);
        state.toggleModifier(FullKeyPanelState.ALT);
        check(state.modifiers() == (FullKeyPanelState.CTRL | FullKeyPanelState.ALT),
                "modifier bits");
        check(state.hasModifier(FullKeyPanelState.CTRL), "ctrl active");
        check(state.hasAnyModifier(), "any modifier");
        int flags = state.metaFlags();
        check((flags & FullKeyPanelState.META_CTRL) != 0, "letter ctrl meta");
        check((flags & FullKeyPanelState.META_ALT) != 0, "letter alt meta");
        check((flags & FullKeyPanelState.META_RIGHT) == 0, "letter left meta");
        check(state.consumeModifiers() == (FullKeyPanelState.CTRL | FullKeyPanelState.ALT),
                "consume modifiers");
        check(state.modifiers() == 0, "modifiers consumed");
        check(!state.hasAnyModifier(), "no modifiers after consume");

        state.toggleModifier(FullKeyPanelState.CMD);
        check((state.metaFlags() & FullKeyPanelState.META_CMD) != 0, "letter cmd meta");
        state.clearModifiers();
        check(state.modifiers() == 0, "clear modifiers");

        state.toggleLayer();
        check(state.layer() == FullKeyPanelCatalog.Layer.FN, "toggle to fn");
        state.toggleModifier(FullKeyPanelState.CTRL);
        state.toggleModifier(FullKeyPanelState.ALT);
        state.toggleModifier(FullKeyPanelState.SHIFT);
        check(state.modifiers() == (FullKeyPanelState.CTRL
                | FullKeyPanelState.ALT | FullKeyPanelState.SHIFT), "fn modifier bits");
        flags = state.metaFlags();
        check((flags & FullKeyPanelState.META_CTRL) != 0, "fn ctrl meta");
        check((flags & FullKeyPanelState.META_ALT) != 0, "fn alt meta");
        check((flags & FullKeyPanelState.META_SHIFT) != 0, "fn shift meta");
        check((flags & FullKeyPanelState.META_RIGHT) != 0, "fn right meta");
        check((flags & FullKeyPanelState.META_CMD) == 0, "fn ctrl/alt/shift not cmd");
        state.toggleModifier(FullKeyPanelState.CMD);
        check((state.metaFlags() & FullKeyPanelState.META_CMD) == 0,
                "fn cmd never modifier");

        state.clearModifiers();
        state.toggleLayer();
        check(state.layer() == FullKeyPanelCatalog.Layer.LETTERS, "toggle back to letters");
        check(state.modifiers() == 0, "layer switch clears modifiers");

        state.onShiftTap(1000L, 300L);
        check((state.modifiers() & FullKeyPanelState.SHIFT) != 0, "first shift tap");
        check(!state.isCapsLock(), "first shift no caps");
        state.onShiftTap(1200L, 300L);
        check(state.isCapsLock(), "second shift tap caps lock");
        check((state.modifiers() & FullKeyPanelState.SHIFT) == 0, "double shift clears shift");
        check(state.effectiveUppercase(), "caps lock uppercase");
        state.toggleModifier(FullKeyPanelState.SHIFT);
        check(!state.effectiveUppercase(), "shift inverts caps lock");
        state.clearModifiers();

        state.onShiftTap(2000L, 300L);
        state.onShiftTap(2400L, 300L);
        check(state.isCapsLock(), "slow taps do not change caps");
        check((state.modifiers() & FullKeyPanelState.SHIFT) == 0,
                "slow taps toggle shift independently");
        state.onShiftTap(3000L, 300L);
        check((state.modifiers() & FullKeyPanelState.SHIFT) != 0, "slow single shift tap");
        state.noteNonShiftKey();
        state.onShiftTap(3100L, 300L);
        check((state.modifiers() & FullKeyPanelState.SHIFT) == 0, "note resets double tap");
        check(state.isCapsLock(), "note does not change caps");
        state.noteNonShiftKey();

        state.toggleLayer();
        check(state.isCapsLock(), "caps survives layer switch");
        check(state.modifiers() == 0, "layer switch clears only transient");
        state.resetForClose();
        check(state.layer() == FullKeyPanelCatalog.Layer.LETTERS, "close resets layer");
        check(!state.isCapsLock(), "close resets caps");
        check(state.modifiers() == 0, "close resets modifiers");
        System.out.println("FullKeyPanelStateCheck passed");
    }
}
