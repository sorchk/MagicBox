package com.magicbox.webview;

/** 独立全键盘的图层、一次性修饰、Caps Lock 与双击状态。 */
public final class FullKeyPanelState {
    public static final int CTRL = 1;
    public static final int ALT = 2;
    public static final int SHIFT = 4;
    public static final int CMD = 8;
    public static final int ALL = CTRL | ALT | SHIFT | CMD;

    public static final int META_CTRL = 1;
    public static final int META_ALT = 2;
    public static final int META_SHIFT = 4;
    public static final int META_CMD = 8;
    public static final int META_RIGHT = 16;

    private FullKeyPanelCatalog.Layer layer = FullKeyPanelCatalog.Layer.LETTERS;
    private int modifiers;
    private boolean capsLock;
    private long lastShiftTap = -1L;

    public FullKeyPanelCatalog.Layer layer() {
        return layer;
    }

    public void toggleLayer() {
        layer = layer == FullKeyPanelCatalog.Layer.LETTERS
                ? FullKeyPanelCatalog.Layer.FN
                : FullKeyPanelCatalog.Layer.LETTERS;
        modifiers = 0;
        lastShiftTap = -1L;
    }

    public int modifiers() {
        return modifiers;
    }

    public boolean hasModifier(int bit) {
        return (modifiers & bit) != 0;
    }

    public boolean hasAnyModifier() {
        return modifiers != 0;
    }

    public void toggleModifier(int bit) {
        if ((bit & ALL) == 0 || (bit & ~ALL) != 0) {
            throw new IllegalArgumentException("unknown modifier bit: " + bit);
        }
        if (layer == FullKeyPanelCatalog.Layer.FN && bit == CMD) {
            return;
        }
        modifiers ^= bit;
        if (bit == SHIFT) {
            lastShiftTap = -1L;
        }
    }

    public int consumeModifiers() {
        int result = modifiers;
        modifiers = 0;
        return result;
    }

    public void clearModifiers() {
        modifiers = 0;
    }

    public boolean isCapsLock() {
        return capsLock;
    }

    public boolean effectiveUppercase() {
        return capsLock ^ ((modifiers & SHIFT) != 0);
    }

    /**
     * 处理 Shift 单击/双击。返回 true 表示本次双击切换了 Caps Lock。
     * 第一次点击或相隔超时的点击切换一次性 Shift；短间隔的第二次点击切换
     * Caps Lock 并清掉 Shift，因此不需要再按一次 Shift 关闭。
     */
    public boolean onShiftTap(long nowMs, long timeoutMs) {
        if (lastShiftTap >= 0L && nowMs >= lastShiftTap
                && nowMs - lastShiftTap <= timeoutMs) {
            capsLock = !capsLock;
            modifiers &= ~SHIFT;
            lastShiftTap = -1L;
            return true;
        }
        modifiers ^= SHIFT;
        lastShiftTap = nowMs;
        return false;
    }

    public void noteNonShiftKey() {
        lastShiftTap = -1L;
    }

    public int metaFlags() {
        int flags = 0;
        if ((modifiers & CTRL) != 0) {
            flags |= META_CTRL;
        }
        if ((modifiers & ALT) != 0) {
            flags |= META_ALT;
        }
        if ((modifiers & SHIFT) != 0) {
            flags |= META_SHIFT;
        }
        if ((modifiers & CMD) != 0 && layer == FullKeyPanelCatalog.Layer.LETTERS) {
            flags |= META_CMD;
        }
        if (layer == FullKeyPanelCatalog.Layer.FN
                && (modifiers & (CTRL | ALT | SHIFT)) != 0) {
            flags |= META_RIGHT;
        }
        return flags;
    }

    public void resetForClose() {
        layer = FullKeyPanelCatalog.Layer.LETTERS;
        modifiers = 0;
        capsLock = false;
        lastShiftTap = -1L;
    }
}
