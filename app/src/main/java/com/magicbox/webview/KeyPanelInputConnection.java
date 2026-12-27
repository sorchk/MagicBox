package com.magicbox.webview;

import android.os.Bundle;
import android.text.SpannableString;
import android.view.KeyEvent;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.CorrectionInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputContentInfo;
import android.webkit.WebView;

public class KeyPanelInputConnection extends InputConnectionWrapper {
    private final WebView webView;
    private final MainActivity owner;

    private volatile boolean visibleComposition;
    private volatile CharSequence heldText;
    private volatile int heldCursor;
    private volatile int pendingUpModifierMask;
    private volatile int pendingUpKeyCode = -1;
    private volatile boolean swallowNextKeyUp;

    public KeyPanelInputConnection(
            WebView webView, InputConnection target, MainActivity owner) {
        super(target, true);
        this.webView = webView;
        this.owner = owner;
    }

    public boolean hasVisibleComposition() {
        return visibleComposition;
    }

    public boolean hasHeldComposition() {
        return heldText != null;
    }

    public void releaseHeldComposition() {
        if (heldText == null) {
            return;
        }
        CharSequence text = heldText;
        int cursor = heldCursor;
        heldText = null;
        heldCursor = 0;
        visibleComposition = true;
        super.setComposingText(text, cursor);
    }

    public void discardHeldComposition() {
        heldText = null;
        heldCursor = 0;
    }

    @Override
    public boolean setComposingText(CharSequence text, int newCursorPosition) {
        if (!prepareSetComposingText(text, newCursorPosition)) {
            return true;
        }
        return super.setComposingText(text, newCursorPosition);
    }

    protected boolean prepareSetComposingText(CharSequence text, int newCursorPosition) {
        KeyPanelController controller = activeController();
        if (controller != null && controller.hasModifiers()) {
            if (visibleComposition) {
                controller.clearModifiers();
                visibleComposition = !isEmpty(text);
                return true;
            }
            if (!isEmpty(text)) {
                heldText = new SpannableString(text);
                heldCursor = newCursorPosition;
                return false;
            }
            heldText = null;
            heldCursor = 0;
            return true;
        }
        visibleComposition = !isEmpty(text);
        return true;
    }

    @Override
    public boolean commitText(CharSequence text, int newCursorPosition) {
        if (!prepareCommitText(text)) {
            return true;
        }
        return super.commitText(text, newCursorPosition);
    }

    protected boolean prepareCommitText(CharSequence text) {
        KeyPanelController controller = activeController();
        if (controller != null && controller.hasModifiers()) {
            if (visibleComposition) {
                controller.clearModifiers();
                heldText = null;
                heldCursor = 0;
                visibleComposition = false;
                return true;
            }
            if (isEmpty(text)) {
                heldText = null;
                heldCursor = 0;
                visibleComposition = false;
                return true;
            }
            int code = KeyPanelInput.singlePrintableAsciiCode(text);
            heldText = null;
            heldCursor = 0;
            visibleComposition = false;
            if (code >= 0) {
                if (controller.sendCharacter((char) code)) {
                    return false;
                }
                // sendCharacter consumes the modifiers it tried to use.
                return true;
            }
            controller.clearModifiers();
            return true;
        }
        visibleComposition = false;
        return true;
    }

    @Override
    public boolean finishComposingText() {
        KeyPanelController controller = activeController();
        if (controller != null && controller.hasModifiers()) {
            if (heldText != null) {
                CharSequence text = heldText;
                int cursor = heldCursor;
                heldText = null;
                heldCursor = 0;
                visibleComposition = false;
                int code = KeyPanelInput.singlePrintableAsciiCode(text);
                if (code >= 0) {
                    if (controller.sendCharacter((char) code)) {
                        return true;
                    }
                    // sendCharacter consumed the modifiers; give the text back unchanged.
                    return super.commitText(text, cursor);
                }
                controller.clearModifiers();
                return super.commitText(text, cursor);
            }
            if (visibleComposition) {
                controller.clearModifiers();
                boolean handled = super.finishComposingText();
                visibleComposition = false;
                return handled;
            }
            return super.finishComposingText();
        }
        boolean handled = super.finishComposingText();
        visibleComposition = false;
        return handled;
    }

    @Override
    public boolean sendKeyEvent(KeyEvent event) {
        if (event == null) {
            return super.sendKeyEvent(null);
        }
        int action = event.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) {
            return super.sendKeyEvent(event);
        }
        if (action == KeyEvent.ACTION_UP) {
            if (swallowNextKeyUp) {
                swallowNextKeyUp = false;
                return true;
            }
            if (pendingUpModifierMask != 0
                    && event.getKeyCode() == pendingUpKeyCode) {
                int mask = pendingUpModifierMask;
                pendingUpModifierMask = 0;
                pendingUpKeyCode = -1;
                return super.sendKeyEvent(withMetaState(event, mask));
            }
        }

        KeyPanelController controller = activeController();
        if (controller != null && controller.hasModifiers()) {
            if (heldText != null) {
                releaseHeldComposition();
                controller.clearModifiers();
                return super.sendKeyEvent(event);
            }
            if (visibleComposition) {
                controller.clearModifiers();
                return super.sendKeyEvent(event);
            }
            if (action == KeyEvent.ACTION_DOWN) {
                int keyCode = event.getKeyCode();
                if (keyCode > 0) {
                    int modifiers = controller.consumeModifiers();
                    int mask = KeyPanelController.metaStateForModifiers(modifiers);
                    pendingUpModifierMask = mask;
                    pendingUpKeyCode = keyCode;
                    return super.sendKeyEvent(withMetaState(event, mask));
                }
                int unicode = event.getUnicodeChar(event.getMetaState());
                if (unicode >= 0x20 && unicode <= 0x7e) {
                    if (controller.sendCharacter((char) unicode)) {
                        swallowNextKeyUp = true;
                        return true;
                    }
                    // sendCharacter consumes the modifiers it tried to use.
                    return super.sendKeyEvent(event);
                }
                controller.clearModifiers();
                return super.sendKeyEvent(event);
            }
            return super.sendKeyEvent(event);
        }
        return super.sendKeyEvent(event);
    }

    @Override
    public boolean deleteSurroundingText(int beforeLength, int afterLength) {
        if (handleKeyPanelDelete(beforeLength, afterLength)) {
            return true;
        }
        return super.deleteSurroundingText(beforeLength, afterLength);
    }

    @Override
    public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
        if (handleKeyPanelDelete(beforeLength, afterLength)) {
            return true;
        }
        return super.deleteSurroundingTextInCodePoints(beforeLength, afterLength);
    }

    private boolean handleKeyPanelDelete(int beforeLength, int afterLength) {
        KeyPanelController controller = activeController();
        if (controller == null) {
            return false;
        }
        if (heldText != null) {
            releaseHeldComposition();
            controller.clearModifiers();
            return false;
        }
        if (!controller.hasModifiers()) {
            return false;
        }
        if (visibleComposition) {
            controller.clearModifiers();
            return false;
        }
        int action = KeyPanelInput.deleteActionFor(beforeLength, afterLength);
        if (action == KeyPanelInput.DELETE_BACKSPACE) {
            if (controller.sendKeyCode(KeyEvent.KEYCODE_DEL)) {
                return true;
            }
            controller.clearModifiers();
            return false;
        }
        if (action == KeyPanelInput.DELETE_FORWARD) {
            if (controller.sendKeyCode(KeyEvent.KEYCODE_FORWARD_DEL)) {
                return true;
            }
            controller.clearModifiers();
            return false;
        }
        controller.clearModifiers();
        return false;
    }

    @Override
    public boolean performEditorAction(int editorAction) {
        prepareForEditAction();
        return super.performEditorAction(editorAction);
    }

    @Override
    public boolean commitCompletion(CompletionInfo text) {
        prepareCommittedTextAction();
        return super.commitCompletion(text);
    }

    @Override
    public boolean commitCorrection(CorrectionInfo correctionInfo) {
        prepareCommittedTextAction();
        return super.commitCorrection(correctionInfo);
    }

    @Override
    public boolean setComposingRegion(int start, int end) {
        prepareSetComposingRegion(start, end);
        return super.setComposingRegion(start, end);
    }

    @Override
    public boolean performContextMenuAction(int id) {
        prepareForEditAction();
        return super.performContextMenuAction(id);
    }

    @Override
    public boolean commitContent(InputContentInfo inputContentInfo, int flags, Bundle opts) {
        prepareForEditAction();
        return super.commitContent(inputContentInfo, flags, opts);
    }

    protected void prepareForEditAction() {
        KeyPanelController controller = activeController();
        if (controller == null) {
            return;
        }
        if (heldText != null) {
            releaseHeldComposition();
            controller.clearModifiers();
        } else if (controller.hasModifiers()) {
            controller.clearModifiers();
        }
    }

    /**
     * Keeps visibleComposition in sync with calls that end the target's composing text.
     */
    protected void prepareCommittedTextAction() {
        prepareForEditAction();
        visibleComposition = false;
    }

    /**
     * A zero-sized composing region clears the target's composing text; a non-empty
     * region keeps composition visible even though the indices may be in either order.
     */
    protected void prepareSetComposingRegion(int start, int end) {
        prepareForEditAction();
        visibleComposition = start != end;
    }

    @Override
    public void closeConnection() {
        discardHeldComposition();
        pendingUpModifierMask = 0;
        pendingUpKeyCode = -1;
        swallowNextKeyUp = false;
        visibleComposition = false;
        KeyPanelController controller = owner.getKeyPanelController();
        if (controller != null) {
            controller.onInputConnectionClosed(this);
        }
        super.closeConnection();
    }

    private KeyPanelController activeController() {
        if (owner == null || webView == null || !owner.isActiveKeyPanelWebView(webView)) {
            return null;
        }
        return owner.getKeyPanelController();
    }

    private static boolean isEmpty(CharSequence text) {
        return text == null || text.length() == 0;
    }

    private static KeyEvent withMetaState(KeyEvent event, int metaState) {
        return new KeyEvent(
                event.getDownTime(),
                event.getEventTime(),
                event.getAction(),
                event.getKeyCode(),
                event.getRepeatCount(),
                event.getMetaState() | metaState,
                event.getDeviceId(),
                event.getScanCode(),
                event.getFlags(),
                event.getSource());
    }
}
