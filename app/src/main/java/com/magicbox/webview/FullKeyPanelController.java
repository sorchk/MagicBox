package com.magicbox.webview;

import android.os.SystemClock;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.ViewConfiguration;
import android.webkit.WebView;

/** 新全键盘的独立控制器；不读写旧面板的全局状态和 IME 输入连接。 */
public final class FullKeyPanelController implements FullKeyPanelOverlay.Listener {
    public interface Host {
        WebView activeWebView();

        boolean canShowPanel();

        void onPanelOpened();

        void onPanelClosed();
    }

    private static final long SHIFT_DOUBLE_TAP_TIMEOUT_MS =
            ViewConfiguration.getDoubleTapTimeout();

    private static final class KeySpec {
        final int keyCode;
        final boolean requiresShift;

        KeySpec(int keyCode, boolean requiresShift) {
            this.keyCode = keyCode;
            this.requiresShift = requiresShift;
        }
    }

    private final Host host;
    private final FullKeyPanelOverlay overlay;
    private final FullKeyPanelState state = new FullKeyPanelState();
    private boolean attached = true;
    private boolean lastAvailable;

    public FullKeyPanelController(Host host, FullKeyPanelOverlay overlay) {
        this.host = host;
        this.overlay = overlay;
        overlay.setListener(this);
        overlay.setState(state);
    }

    @Override
    public void onKey(FullKeyPanelCatalog.Key key, boolean longPress) {
        if (!attached || key == null) {
            return;
        }
        if (!host.canShowPanel()) {
            closePanel(false);
            refreshAvailability();
            return;
        }

        if (longPress) {
            if (key.longPressChar() != 0) {
                sendLongPressCharacter(key.longPressChar());
            } else {
                sendLongPress(key);
            }
            return;
        }

        switch (key.action()) {
            case SHIFT:
                state.onShiftTap(SystemClock.uptimeMillis(), SHIFT_DOUBLE_TAP_TIMEOUT_MS);
                syncOverlay();
                return;
            case CTRL:
                state.noteNonShiftKey();
                state.toggleModifier(FullKeyPanelState.CTRL);
                syncOverlay();
                return;
            case ALT:
                state.noteNonShiftKey();
                state.toggleModifier(FullKeyPanelState.ALT);
                syncOverlay();
                return;
            case CMD_TOGGLE:
                state.noteNonShiftKey();
                state.toggleModifier(FullKeyPanelState.CMD);
                syncOverlay();
                return;
            case CMD_TAP:
                sendCommandTap();
                return;
            case FN:
                state.noteNonShiftKey();
                state.toggleLayer();
                syncOverlay();
                return;
            case CHARACTER:
                sendCharacterKey(key);
                return;
            default:
                sendActionKey(key);
                return;
        }
    }

    @Override
    public void onPanelOpened() {
        if (!attached) {
            return;
        }
        resetState();
        host.onPanelOpened();
    }

    @Override
    public void onPanelClosed() {
        if (!attached) {
            return;
        }
        closePanel(true);
    }

    /** 由旧按键面板调用：两者互斥，旧面板打开时关闭新全键盘。 */
    public void closeForOtherPanel() {
        if (!attached) {
            return;
        }
        closePanel(false);
    }

    public boolean handleBackPressed() {
        if (!attached || !overlay.isOpen()) {
            return false;
        }
        closePanel(true);
        return true;
    }

    public void onPageSwitch() {
        if (!attached) {
            return;
        }
        closePanel(false);
    }

    public void onActivePageStarted() {
        if (!attached) {
            return;
        }
        resetState();
    }

    public void onModalUiShown() {
        if (!attached) {
            return;
        }
        closePanel(false);
        refreshAvailability();
    }

    public void onHostPaused() {
        if (!attached) {
            return;
        }
        closePanel(false);
        refreshAvailability();
    }

    public void onHostResumed() {
        refreshAvailability();
    }

    public void refreshAvailability() {
        if (!attached) {
            return;
        }
        if (!host.canShowPanel()) {
            closePanel(false);
            overlay.setAvailable(false);
            lastAvailable = false;
            return;
        }
        if (!lastAvailable) {
            overlay.setAvailable(true);
            lastAvailable = true;
        }
        syncOverlay();
    }

    public void detach() {
        if (!attached) {
            return;
        }
        boolean wasOpen = overlay.isOpen();
        attached = false;
        lastAvailable = false;
        resetState();
        overlay.setListener(null);
        overlay.close(false);
        overlay.setAvailable(false);
        if (wasOpen) {
            host.onPanelClosed();
        }
    }

    private void closePanel(boolean animate) {
        boolean wasOpen = overlay.isOpen();
        resetState();
        overlay.close(animate);
        if (wasOpen) {
            host.onPanelClosed();
        }
    }

    private void sendLongPress(FullKeyPanelCatalog.Key key) {
        int keyCode = longPressKeyCode(key.longPress());
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            return;
        }
        int flags = state.metaFlags();
        state.noteNonShiftKey();
        state.consumeModifiers();
        syncOverlay();
        sendKeyPair(keyCode, false, flags, false);
    }

    private void sendLongPressCharacter(char chosen) {
        int flags = state.metaFlags() & ~FullKeyPanelState.META_SHIFT;
        state.noteNonShiftKey();
        state.consumeModifiers();
        syncOverlay();
        KeySpec spec = mapCharacter(chosen);
        if (spec == null) {
            return;
        }
        sendKeyPair(spec.keyCode, spec.requiresShift, flags, false);
    }

    private void sendCharacterKey(FullKeyPanelCatalog.Key key) {
        boolean shifted;
        char chosen;
        if (state.layer() == FullKeyPanelCatalog.Layer.FN) {
            shifted = state.hasModifier(FullKeyPanelState.SHIFT);
            chosen = shifted && key.shiftedChar() != 0
                    ? key.shiftedChar() : key.mainChar();
        } else {
            shifted = state.effectiveUppercase();
            chosen = shifted && key.shiftedChar() != 0
                    ? key.shiftedChar() : key.mainChar();
        }
        if (chosen == 0) {
            return;
        }
        int flags = state.metaFlags();
        if (state.layer() == FullKeyPanelCatalog.Layer.LETTERS) {
            flags &= ~FullKeyPanelState.META_SHIFT;
        }
        KeySpec spec = mapCharacter(chosen);
        state.noteNonShiftKey();
        state.consumeModifiers();
        syncOverlay();
        if (spec == null) {
            return;
        }
        sendKeyPair(spec.keyCode, spec.requiresShift, flags, false);
    }

    private void sendActionKey(FullKeyPanelCatalog.Key key) {
        int keyCode = actionKeyCode(key.action());
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            return;
        }
        int flags = state.metaFlags();
        state.noteNonShiftKey();
        state.consumeModifiers();
        syncOverlay();
        sendKeyPair(keyCode, false, flags, false);
    }

    private void sendCommandTap() {
        int flags = state.metaFlags();
        state.noteNonShiftKey();
        state.consumeModifiers();
        syncOverlay();
        sendKeyPair(KeyEvent.KEYCODE_META_LEFT, false, flags, true);
    }

    private void resetState() {
        state.resetForClose();
        syncOverlay();
    }

    private void syncOverlay() {
        overlay.setState(state);
    }

    private static int metaStateForFlags(int flags) {
        int metaState = 0;
        boolean right = (flags & FullKeyPanelState.META_RIGHT) != 0;
        if ((flags & FullKeyPanelState.META_CTRL) != 0) {
            metaState |= KeyEvent.META_CTRL_ON;
            if (right) {
                metaState |= KeyEvent.META_CTRL_RIGHT_ON;
            }
        }
        if ((flags & FullKeyPanelState.META_ALT) != 0) {
            metaState |= KeyEvent.META_ALT_ON;
            if (right) {
                metaState |= KeyEvent.META_ALT_RIGHT_ON;
            }
        }
        if ((flags & FullKeyPanelState.META_SHIFT) != 0) {
            metaState |= KeyEvent.META_SHIFT_ON;
            if (right) {
                metaState |= KeyEvent.META_SHIFT_RIGHT_ON;
            }
        }
        if ((flags & FullKeyPanelState.META_CMD) != 0) {
            metaState |= KeyEvent.META_META_ON;
        }
        return metaState;
    }

    private boolean sendKeyPair(int keyCode, boolean requiresShift, int flags,
                                boolean metaTap) {
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            return false;
        }
        WebView webView = host.activeWebView();
        if (webView == null || !host.canShowPanel()) {
            return false;
        }
        int metaState = metaStateForFlags(flags);
        if (requiresShift) {
            metaState |= KeyEvent.META_SHIFT_ON;
        }
        if (metaTap) {
            metaState |= KeyEvent.META_META_ON;
        }
        long now = SystemClock.uptimeMillis();
        webView.dispatchKeyEvent(new KeyEvent(
                now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState));
        webView.dispatchKeyEvent(new KeyEvent(
                now, now, KeyEvent.ACTION_UP, keyCode, 0, metaState));
        return true;
    }

    private static int actionKeyCode(FullKeyPanelCatalog.Action action) {
        switch (action) {
            case BACKSPACE:
                return KeyEvent.KEYCODE_DEL;
            case ENTER:
                return KeyEvent.KEYCODE_ENTER;
            case SPACE:
                return KeyEvent.KEYCODE_SPACE;
            case TAB:
                return KeyEvent.KEYCODE_TAB;
            case ESC:
                return KeyEvent.KEYCODE_ESCAPE;
            case MENU:
                return KeyEvent.KEYCODE_MENU;
            case DELETE_FORWARD:
                return KeyEvent.KEYCODE_FORWARD_DEL;
            case ARROW_LEFT:
                return KeyEvent.KEYCODE_DPAD_LEFT;
            case ARROW_RIGHT:
                return KeyEvent.KEYCODE_DPAD_RIGHT;
            case ARROW_UP:
                return KeyEvent.KEYCODE_DPAD_UP;
            case ARROW_DOWN:
                return KeyEvent.KEYCODE_DPAD_DOWN;
            default:
                return KeyEvent.KEYCODE_UNKNOWN;
        }
    }

    private static int longPressKeyCode(FullKeyPanelCatalog.LongPress longPress) {
        switch (longPress) {
            case HOME:
                return KeyEvent.KEYCODE_MOVE_HOME;
            case END:
                return KeyEvent.KEYCODE_MOVE_END;
            case PAGE_UP:
                return KeyEvent.KEYCODE_PAGE_UP;
            case PAGE_DOWN:
                return KeyEvent.KEYCODE_PAGE_DOWN;
            case INSERT:
                return KeyEvent.KEYCODE_INSERT;
            default:
                return KeyEvent.KEYCODE_UNKNOWN;
        }
    }

    private static KeySpec mapCharacter(char c) {
        KeySpec mapped = mapWithKeyCharacterMap(c);
        return mapped != null ? mapped : asciiKeySpec(c);
    }

    private static KeySpec mapWithKeyCharacterMap(char c) {
        try {
            KeyCharacterMap map = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
            KeyEvent[] events = map.getEvents(new char[] {c});
            if (events == null) {
                return null;
            }
            boolean pendingShift = false;
            for (KeyEvent event : events) {
                if (event == null) {
                    continue;
                }
                int keyCode = event.getKeyCode();
                if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT
                        || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        pendingShift = true;
                    }
                    continue;
                }
                if (keyCode <= 0 || isModifierKeyCode(keyCode)
                        || event.getAction() != KeyEvent.ACTION_DOWN) {
                    continue;
                }
                return new KeySpec(keyCode, pendingShift || event.isShiftPressed());
            }
        } catch (RuntimeException ignored) {
            // Fall back to the explicit ASCII key table.
        }
        return null;
    }

    private static boolean isModifierKeyCode(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_CTRL_LEFT
                || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT
                || keyCode == KeyEvent.KEYCODE_ALT_LEFT
                || keyCode == KeyEvent.KEYCODE_ALT_RIGHT
                || keyCode == KeyEvent.KEYCODE_META_LEFT
                || keyCode == KeyEvent.KEYCODE_META_RIGHT
                || keyCode == KeyEvent.KEYCODE_SHIFT_LEFT
                || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT
                || keyCode == KeyEvent.KEYCODE_CAPS_LOCK;
    }

    private static KeySpec asciiKeySpec(char c) {
        if (c == ' ') {
            return new KeySpec(KeyEvent.KEYCODE_SPACE, false);
        }
        if (c >= 'a' && c <= 'z') {
            return new KeySpec(KeyEvent.KEYCODE_A + (c - 'a'), false);
        }
        if (c >= 'A' && c <= 'Z') {
            return new KeySpec(KeyEvent.KEYCODE_A + (c - 'A'), true);
        }
        if (c >= '0' && c <= '9') {
            return new KeySpec(KeyEvent.KEYCODE_0 + (c - '0'), false);
        }
        switch (c) {
            case '!':
                return new KeySpec(KeyEvent.KEYCODE_1, true);
            case '"':
                return new KeySpec(KeyEvent.KEYCODE_APOSTROPHE, true);
            case '#':
                return new KeySpec(KeyEvent.KEYCODE_3, true);
            case '$':
                return new KeySpec(KeyEvent.KEYCODE_4, true);
            case '%':
                return new KeySpec(KeyEvent.KEYCODE_5, true);
            case '&':
                return new KeySpec(KeyEvent.KEYCODE_7, true);
            case '\'':
                return new KeySpec(KeyEvent.KEYCODE_APOSTROPHE, false);
            case '(':
                return new KeySpec(KeyEvent.KEYCODE_9, true);
            case ')':
                return new KeySpec(KeyEvent.KEYCODE_0, true);
            case '*':
                return new KeySpec(KeyEvent.KEYCODE_8, true);
            case '+':
                return new KeySpec(KeyEvent.KEYCODE_EQUALS, true);
            case ',':
                return new KeySpec(KeyEvent.KEYCODE_COMMA, false);
            case '-':
                return new KeySpec(KeyEvent.KEYCODE_MINUS, false);
            case '.':
                return new KeySpec(KeyEvent.KEYCODE_PERIOD, false);
            case '/':
                return new KeySpec(KeyEvent.KEYCODE_SLASH, false);
            case ':':
                return new KeySpec(KeyEvent.KEYCODE_SEMICOLON, true);
            case ';':
                return new KeySpec(KeyEvent.KEYCODE_SEMICOLON, false);
            case '<':
                return new KeySpec(KeyEvent.KEYCODE_COMMA, true);
            case '=':
                return new KeySpec(KeyEvent.KEYCODE_EQUALS, false);
            case '>':
                return new KeySpec(KeyEvent.KEYCODE_PERIOD, true);
            case '?':
                return new KeySpec(KeyEvent.KEYCODE_SLASH, true);
            case '@':
                return new KeySpec(KeyEvent.KEYCODE_2, true);
            case '[':
                return new KeySpec(KeyEvent.KEYCODE_LEFT_BRACKET, false);
            case '\\':
                return new KeySpec(KeyEvent.KEYCODE_BACKSLASH, false);
            case ']':
                return new KeySpec(KeyEvent.KEYCODE_RIGHT_BRACKET, false);
            case '^':
                return new KeySpec(KeyEvent.KEYCODE_6, true);
            case '_':
                return new KeySpec(KeyEvent.KEYCODE_MINUS, true);
            case '`':
                return new KeySpec(KeyEvent.KEYCODE_GRAVE, false);
            case '{':
                return new KeySpec(KeyEvent.KEYCODE_LEFT_BRACKET, true);
            case '|':
                return new KeySpec(KeyEvent.KEYCODE_BACKSLASH, true);
            case '}':
                return new KeySpec(KeyEvent.KEYCODE_RIGHT_BRACKET, true);
            case '~':
                return new KeySpec(KeyEvent.KEYCODE_GRAVE, true);
            default:
                return null;
        }
    }
}
