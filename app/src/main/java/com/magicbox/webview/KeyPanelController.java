package com.magicbox.webview;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.webkit.WebView;

public final class KeyPanelController implements KeyPanelOverlay.Listener {
    public interface Host {
        WebView activeWebView();

        KeyPanelInputConnection activeInputConnection();

        boolean canShowPanel();

        void onPanelOpened();
    }

    private static final class KeySpec {
        final int keyCode;
        final boolean requiresShift;

        KeySpec(int keyCode, boolean requiresShift) {
            this.keyCode = keyCode;
            this.requiresShift = requiresShift;
        }
    }

    private final Host host;
    private final KeyPanelOverlay overlay;
    private final KeyPanelState state = new KeyPanelState();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean attached = true;
    private boolean lastAvailable;

    public KeyPanelController(Host host, KeyPanelOverlay overlay) {
        this.host = host;
        this.overlay = overlay;
        overlay.setListener(this);
        overlay.setModifiers(0);
    }

    @Override
    public void onKey(KeyPanelCatalog.Key key) {
        if (!attached || key == null) {
            return;
        }
        if (!host.canShowPanel()) {
            hardInterrupt();
            refreshAvailability();
            return;
        }
        if (key.kind == KeyPanelCatalog.Kind.MODIFIER) {
            toggleModifier(key);
        } else {
            sendPanelKey(key);
        }
    }

    @Override
    public void onPanelClosed() {
        if (!attached) {
            return;
        }
        releaseActiveHeldComposition();
        state.clear();
        syncOverlayModifiers();
        overlay.close(true);
    }

    @Override
    public void onPanelOpened() {
        if (!attached) {
            return;
        }
        state.clear();
        syncOverlayModifiers();
        host.onPanelOpened();
    }

    /** 由新全键盘调用：两者互斥，新面板打开时关闭旧面板。 */
    public void closeForOtherPanel() {
        if (!attached || !overlay.isOpen()) {
            return;
        }
        hardInterrupt();
        overlay.close(false);
    }

    public boolean handleBackPressed() {
        if (!attached || !overlay.isOpen()) {
            return false;
        }
        releaseActiveHeldComposition();
        state.clear();
        syncOverlayModifiers();
        overlay.close(true);
        return true;
    }

    public void onPageSwitch() {
        if (!attached) {
            return;
        }
        hardInterrupt();
        overlay.close(false);
    }

    public void onActivePageStarted() {
        if (!attached) {
            return;
        }
        hardInterrupt();
    }

    public void onModalUiShown() {
        if (!attached) {
            return;
        }
        hardInterrupt();
        overlay.close(false);
        refreshAvailability();
    }

    public void onHostPaused() {
        if (!attached) {
            return;
        }
        hardInterrupt();
        overlay.close(false);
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
            hardInterrupt();
            overlay.close(false);
            overlay.setAvailable(false);
            lastAvailable = false;
            return;
        }
        if (!lastAvailable) {
            overlay.setAvailable(true);
            lastAvailable = true;
        }
        syncOverlayModifiers();
    }

    public void detach() {
        if (!attached) {
            return;
        }
        attached = false;
        lastAvailable = false;
        KeyPanelInputConnection input = host.activeInputConnection();
        if (input != null) {
            input.discardHeldComposition();
        }
        state.clear();
        overlay.setListener(null);
        overlay.setModifiers(0);
        overlay.close(false);
        overlay.setAvailable(false);
    }

    /** Called by an input connection that is closing or being replaced. */
    public void onInputConnectionClosed(KeyPanelInputConnection connection) {
        if (!attached) {
            return;
        }
        if (connection != null && connection != host.activeInputConnection()) {
            return;
        }
        state.clear();
        syncOverlayModifiers();
    }

    public boolean hasModifiers() {
        return state.hasAny();
    }

    public int consumeModifiers() {
        int modifiers = state.consume();
        syncOverlayModifiers();
        return modifiers;
    }

    public void clearModifiers() {
        state.clear();
        syncOverlayModifiers();
    }

    public boolean sendCharacter(char c) {
        if (!attached) {
            return false;
        }
        int modifiers = state.consume();
        syncOverlayModifiers();
        KeySpec spec = mapCharacter(c);
        if (spec == null) {
            return false;
        }
        if (isMainThread()) {
            return sendKeyPair(spec.keyCode, spec.requiresShift, modifiers);
        }
        // Android 15+ 的输入法回调可能运行在 InputConnectionHandlerThread 上，
        // 派发按键与面板视图更新都必须回到主线程。
        mainHandler.post(() -> sendKeyPair(spec.keyCode, spec.requiresShift, modifiers));
        return true;
    }

    /**
     * Sends a native key as the next panel key, consuming the lit modifiers. Used by the
     * soft-keyboard connection when a one-character delete becomes Backspace or Delete.
     */
    boolean sendKeyCode(int keyCode) {
        if (!attached) {
            return false;
        }
        int modifiers = state.consume();
        syncOverlayModifiers();
        if (isMainThread()) {
            return sendKeyPair(keyCode, false, modifiers);
        }
        mainHandler.post(() -> sendKeyPair(keyCode, false, modifiers));
        return true;
    }

    public static int metaStateForModifiers(int modifiers) {
        int metaState = 0;
        if ((modifiers & KeyPanelState.CTRL) != 0) {
            metaState |= KeyEvent.META_CTRL_ON;
        }
        if ((modifiers & KeyPanelState.ALT) != 0) {
            metaState |= KeyEvent.META_ALT_ON;
        }
        if ((modifiers & KeyPanelState.SHIFT) != 0) {
            metaState |= KeyEvent.META_SHIFT_ON;
        }
        if ((modifiers & KeyPanelState.CMD) != 0) {
            metaState |= KeyEvent.META_META_ON;
        }
        return metaState;
    }

    private void toggleModifier(KeyPanelCatalog.Key key) {
        int bit = KeyPanelCatalog.modifierMask(key.id);
        if (bit == 0) {
            return;
        }
        boolean turningOn = (state.modifiers() & bit) == 0;
        if (turningOn) {
            KeyPanelInputConnection input = host.activeInputConnection();
            if (input != null && input.hasVisibleComposition()) {
                return;
            }
        }
        state.toggle(bit);
        syncOverlayModifiers();
        if (!state.hasAny()) {
            KeyPanelInputConnection input = host.activeInputConnection();
            if (input != null) {
                input.releaseHeldComposition();
            }
        }
    }

    private void sendPanelKey(KeyPanelCatalog.Key key) {
        KeyPanelInputConnection input = host.activeInputConnection();
        int modifiers;
        if (input != null && input.hasHeldComposition()) {
            input.releaseHeldComposition();
            state.clear();
            syncOverlayModifiers();
            modifiers = 0;
        } else if (input != null && input.hasVisibleComposition()) {
            state.clear();
            syncOverlayModifiers();
            modifiers = 0;
        } else {
            modifiers = state.consume();
            syncOverlayModifiers();
        }

        int keyCode;
        boolean requiresShift = false;
        if (key.action == KeyPanelCatalog.Action.FUNCTION) {
            keyCode = functionKeyCode(key);
        } else if (key.kind == KeyPanelCatalog.Kind.SYMBOL) {
            if (key.label == null || key.label.length() != 1) {
                clearModifiers();
                return;
            }
            KeySpec spec = mapCharacter(key.label.charAt(0));
            if (spec == null) {
                clearModifiers();
                return;
            }
            keyCode = spec.keyCode;
            requiresShift = spec.requiresShift;
        } else {
            keyCode = actionKeyCode(key.action);
        }
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            clearModifiers();
            return;
        }
        sendKeyPair(keyCode, requiresShift, modifiers);
    }

    private void releaseActiveHeldComposition() {
        KeyPanelInputConnection input = host.activeInputConnection();
        if (input != null) {
            input.releaseHeldComposition();
        }
    }

    private void hardInterrupt() {
        KeyPanelInputConnection input = host.activeInputConnection();
        if (input != null) {
            input.discardHeldComposition();
        }
        state.clear();
        syncOverlayModifiers();
    }

    private void syncOverlayModifiers() {
        int modifiers = state.modifiers();
        if (isMainThread()) {
            overlay.setModifiers(modifiers);
        } else {
            mainHandler.post(() -> overlay.setModifiers(modifiers));
        }
    }

    private static boolean isMainThread() {
        return Looper.myLooper() == Looper.getMainLooper();
    }

    private boolean sendKeyPair(int keyCode, boolean requiresShift, int modifiers) {
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            return false;
        }
        WebView webView = host.activeWebView();
        if (webView == null || !host.canShowPanel()) {
            return false;
        }
        int metaState = metaStateForModifiers(modifiers);
        if (requiresShift) {
            metaState |= KeyEvent.META_SHIFT_ON;
        }
        long now = SystemClock.uptimeMillis();
        webView.dispatchKeyEvent(new KeyEvent(
                now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState));
        webView.dispatchKeyEvent(new KeyEvent(
                now, now, KeyEvent.ACTION_UP, keyCode, 0, metaState));
        return true;
    }

    private static int actionKeyCode(KeyPanelCatalog.Action action) {
        switch (action) {
            case ESC:
                return KeyEvent.KEYCODE_ESCAPE;
            case TAB:
                return KeyEvent.KEYCODE_TAB;
            case ENTER:
                return KeyEvent.KEYCODE_ENTER;
            case BACKSPACE:
                return KeyEvent.KEYCODE_DEL;
            case SPACE:
                return KeyEvent.KEYCODE_SPACE;
            case CONTEXT_MENU:
                return KeyEvent.KEYCODE_MENU;
            case HOME:
                return KeyEvent.KEYCODE_MOVE_HOME;
            case END:
                return KeyEvent.KEYCODE_MOVE_END;
            case LEFT:
                return KeyEvent.KEYCODE_DPAD_LEFT;
            case UP:
                return KeyEvent.KEYCODE_DPAD_UP;
            case DOWN:
                return KeyEvent.KEYCODE_DPAD_DOWN;
            case RIGHT:
                return KeyEvent.KEYCODE_DPAD_RIGHT;
            case DELETE_FORWARD:
                return KeyEvent.KEYCODE_FORWARD_DEL;
            case INSERT:
                return KeyEvent.KEYCODE_INSERT;
            case PAGE_UP:
                return KeyEvent.KEYCODE_PAGE_UP;
            case PAGE_DOWN:
                return KeyEvent.KEYCODE_PAGE_DOWN;
            default:
                return KeyEvent.KEYCODE_UNKNOWN;
        }
    }

    private static int functionKeyCode(KeyPanelCatalog.Key key) {
        if (key.id == null || !key.id.startsWith("f")) {
            return KeyEvent.KEYCODE_UNKNOWN;
        }
        try {
            int number = Integer.parseInt(key.id.substring(1));
            if (number >= 1 && number <= 12) {
                return KeyEvent.KEYCODE_F1 + number - 1;
            }
        } catch (NumberFormatException ignored) {
            // Fall through to unknown.
        }
        return KeyEvent.KEYCODE_UNKNOWN;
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
