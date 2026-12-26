package com.magicbox.webview;

import android.annotation.TargetApi;
import android.os.Build;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.TextAttribute;
import android.webkit.WebView;

@TargetApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
final class KeyPanelInputConnectionApi34 extends KeyPanelInputConnectionApi33 {
    KeyPanelInputConnectionApi34(WebView webView, InputConnection target, MainActivity owner) {
        super(webView, target, owner);
    }

    @Override
    public boolean replaceText(
            int start,
            int end,
            CharSequence text,
            int newCursorPosition,
            TextAttribute textAttribute) {
        prepareCommittedTextAction();
        return super.replaceText(start, end, text, newCursorPosition, textAttribute);
    }
}
