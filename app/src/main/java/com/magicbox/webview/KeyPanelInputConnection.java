package com.magicbox.webview;

import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.webkit.WebView;

public final class KeyPanelInputConnection extends InputConnectionWrapper {
    private final WebView webView;
    private final MainActivity owner;

    public KeyPanelInputConnection(
            WebView webView, InputConnection target, MainActivity owner) {
        super(target, true);
        this.webView = webView;
        this.owner = owner;
    }

    public boolean hasVisibleComposition() {
        return false;
    }

    public boolean hasHeldComposition() {
        return false;
    }

    public void releaseHeldComposition() {
    }

    public void discardHeldComposition() {
    }
}
