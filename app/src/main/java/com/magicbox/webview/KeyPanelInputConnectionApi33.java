package com.magicbox.webview;

import android.annotation.TargetApi;
import android.os.Build;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.TextAttribute;
import android.webkit.WebView;

/**
 * Intercepts the Android 13 text-attribute overloads that would otherwise bypass
 * {@link KeyPanelInputConnection}'s two-argument overrides.
 */
@TargetApi(Build.VERSION_CODES.TIRAMISU)
class KeyPanelInputConnectionApi33 extends KeyPanelInputConnection {
    KeyPanelInputConnectionApi33(WebView webView, InputConnection target, MainActivity owner) {
        super(webView, target, owner);
    }

    @Override
    public boolean setComposingText(
            CharSequence text, int newCursorPosition, TextAttribute textAttribute) {
        if (!prepareSetComposingText(text, newCursorPosition)) {
            return true;
        }
        return super.setComposingText(text, newCursorPosition, textAttribute);
    }

    @Override
    public boolean commitText(
            CharSequence text, int newCursorPosition, TextAttribute textAttribute) {
        if (!prepareCommitText(text)) {
            return true;
        }
        return super.commitText(text, newCursorPosition, textAttribute);
    }

    @Override
    public boolean setComposingRegion(int start, int end, TextAttribute textAttribute) {
        prepareSetComposingRegion(start, end);
        return super.setComposingRegion(start, end, textAttribute);
    }
}
