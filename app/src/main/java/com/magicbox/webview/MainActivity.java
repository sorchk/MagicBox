package com.magicbox.webview;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.PackageInfo;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.hardware.fingerprint.FingerprintManager;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.Base64;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStructure;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.autofill.AutofillManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.SslErrorHandler;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebStorage;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebStorageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String PREFS_NAME = "magicbox_shell";
    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_SERVER_PROFILES = "server_profiles";
    private static final String KEY_SELECTED_PROFILE = "selected_server_id";
    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String WEB_PROFILE_TAG = "MagicBoxProfile";
    private static final String STATE_WEBVIEW_URL = "webview_url";
    private static final String THEME_SYSTEM = "system";
    private static final String THEME_LIGHT = "light";
    private static final String THEME_DARK = "dark";
    private static final int FILE_CHOOSER_REQUEST_CODE = 1001;
    private static final int NOTIFICATION_PERMISSION_REQUEST_CODE = 1002;
    private static final int BACKUP_EXPORT_REQUEST_CODE = 1003;
    private static final int BACKUP_IMPORT_REQUEST_CODE = 1004;
    private static final long SERVER_STATUS_REFRESH_MS = 5_000L;
    private static final int FINGERPRINT_OK = 0;
    private static final int FINGERPRINT_NOT_ENROLLED = 1;
    private static final int FINGERPRINT_UNAVAILABLE = 2;
    private static final String AUTOFILL_BRIDGE_NAME = "MagicBoxAutofill";
    private static final String DOWNLOAD_BRIDGE_NAME = "MagicBoxDownload";
    private static final String IME_BRIDGE_NAME = "MagicBoxIme";

    private interface FingerprintAuthCallback {
        void onSucceeded();

        void onFailed(boolean fatal, CharSequence message);

        void onCanceled();
    }

    private interface JsDialogCallback {
        void onConfirm(String text);

        void onCancel();
    }

    private static final class PendingHttpAuthRequest {
        final ServerProfile profile;
        final HttpAuthHandler handler;
        final String origin;
        final String displayOrigin;
        final String realm;
        final String key;
        final String prefilledUsername;
        final boolean passwordError;

        PendingHttpAuthRequest(
                ServerProfile profile,
                HttpAuthHandler handler,
                String origin,
                String displayOrigin,
                String realm,
                String key,
                String prefilledUsername,
                boolean passwordError) {
            this.profile = profile;
            this.handler = handler;
            this.origin = origin;
            this.displayOrigin = displayOrigin;
            this.realm = realm;
            this.key = key;
            this.prefilledUsername = prefilledUsername;
            this.passwordError = passwordError;
        }
    }

    private static final class ServerPage {
        final WebView webView;
        final View root;

        ServerPage(WebView webView, View root) {
            this.webView = webView;
            this.root = root;
        }
    }

    private final List<ServerProfile> profiles = new ArrayList<>();
    private final SessionIdleTracker idleTracker = new SessionIdleTracker();
    private final Handler idleHandler = new Handler(Looper.getMainLooper());
    private final Runnable idleTimeoutRunnable = this::expireIdleSessions;
    private String selectedProfileId = "";
    private boolean profilesLoadIncomplete;
    private String lastOpenedProfileId = "";
    private View serverSelector;
    private TextView serverNameView;
    private TextView serverUrlView;
    private FrameLayout webViewContainer;
    private final Map<String, ServerPage> profileWebViews = new LinkedHashMap<>();
    private WebView activeWebView;
    private PageLoadingOverlay pageLoadingOverlay;
    private final PageLoadingState pageLoadingState = new PageLoadingState();
    private final Handler pageLoadingHandler = new Handler(Looper.getMainLooper());
    private final Runnable pageLoadingFadeRunnable = this::fadeOutPageLoading;
    private KeyPanelOverlay keyPanelOverlay;
    private KeyPanelController keyPanelController;
    private FullKeyPanelOverlay fullKeyPanelOverlay;
    private FullKeyPanelController fullKeyPanelController;
    private KeyPanelSettingsStore keyPanelSettingsStore;
    private boolean keyPanelForeground = true;
    private boolean keyPanelSystemModalActive;
    private boolean fullKeyPanelImeSuppressed;
    private ViewTreeObserver.OnGlobalLayoutListener fullKeyPanelImeWatcher;
    private String autofillGuardScript;
    private String imeSuppressScript;
    private String pageZoomAdaptScript;
    private String pageDesktopViewportScript;
    private String pageSizeReportScript;
    private String downloadHookScript;
    private final Map<String, PageDownload> pageDownloads = new ConcurrentHashMap<>();
    private ValueCallback<Uri[]> filePathCallback;
    private SharedPreferences prefs;
    private boolean appliedDarkTheme;
    private AppLockStore appLockStore;
    private boolean appLocked;
    private long appPausedAt;
    private final List<Dialog> activeDialogs = new ArrayList<>();
    private final Map<String, String> pendingHttpAuthKeys = new HashMap<>();
    private final Map<String, String> pendingHttpAuthUsernames = new HashMap<>();
    private final ArrayDeque<PendingHttpAuthRequest> pendingHttpAuthRequests =
            new ArrayDeque<>();
    private Dialog activeHttpAuthDialog;
    private final Handler fingerprintHandler = new Handler(Looper.getMainLooper());
    private int fingerprintGeneration;
    private boolean fingerprintInFlight;
    private CancellationSignal fingerprintCancellationSignal;
    private FingerprintAuthCallback fingerprintCallback;
    private View appLockOverlay;
    private View passwordUnlockGroup;
    private View patternUnlockGroup;
    private View fingerprintUnlockGroup;
    private EditText lockPasswordInput;
    private View lockPasswordError;
    private PatternLockView lockPatternView;
    private TextView lockPatternHint;
    private Button unlockFingerprintButton;
    private TextView lockFingerprintHint;
    private ServerWebData serverWebData;
    private boolean webProfileBindingWarningShown;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        serverWebData = new ServerWebData(new ServerWebDataStore(
                getSharedPreferences(ServerWebDataStore.PREFS_NAME, MODE_PRIVATE)));
        keyPanelSettingsStore = new KeyPanelSettingsStore(prefs);
        applySavedTheme();
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        appLockStore = new AppLockStore(this);
        bindShellViews();
        if (appLockStore.hasAnyLockMethod()) {
            lockApp();
        }
        boolean profilesLoaded = loadServerProfiles();
        if (profilesLoaded) {
            cleanupOrphanProfiles();
        }
        clearLegacyDefaultProfileOnce();
        updateServerSelector();

        boolean restoredWebState = restoreWebState(savedInstanceState);
        if (!restoredWebState) {
            ServerProfile selected = getSelectedProfile();
            if (selected != null) {
                showProfile(selected, true);
            }
        }

        KeepAliveService.start(this);
        requestNotificationPermissionIfNeeded();
    }

    private void bindShellViews() {
        serverSelector = findViewById(R.id.serverSelector);
        serverNameView = findViewById(R.id.serverNameView);
        serverUrlView = findViewById(R.id.serverUrlView);
        View themeButton = findViewById(R.id.themeButton);
        ImageButton refreshButton = findViewById(R.id.refreshButton);
        View settingsButton = findViewById(R.id.settingsButton);
        webViewContainer = findViewById(R.id.webViewContainer);
        pageLoadingOverlay = findViewById(R.id.pageLoadingOverlay);
        pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
        pageLoadingState.reset();
        if (pageLoadingOverlay != null) {
            pageLoadingOverlay.hideImmediately();
        }
        keyPanelOverlay = findViewById(R.id.keyPanelOverlay);
        if (keyPanelController != null) {
            keyPanelController.detach();
            keyPanelController = null;
        }
        keyPanelController = new KeyPanelController(new KeyPanelController.Host() {
            @Override
            public WebView activeWebView() {
                return activeWebView;
            }

            @Override
            public KeyPanelInputConnection activeInputConnection() {
                return getKeyPanelInputConnection();
            }

            @Override
            public boolean canShowPanel() {
                return canShowKeyPanel()
                        && keyPanelSettingsStore.isFunctionKeyboardEnabled();
            }

            @Override
            public void onPanelOpened() {
                if (fullKeyPanelController != null) {
                    fullKeyPanelController.closeForOtherPanel();
                }
            }
        }, keyPanelOverlay);
        keyPanelOverlay.setHandlePositionListener(
                centerDp -> keyPanelSettingsStore.setHandleCenterDp(centerDp));
        fullKeyPanelOverlay = findViewById(R.id.fullKeyPanelOverlay);
        if (fullKeyPanelController != null) {
            fullKeyPanelController.detach();
            fullKeyPanelController = null;
        }
        if (fullKeyPanelOverlay != null) {
            fullKeyPanelController = new FullKeyPanelController(
                    new FullKeyPanelController.Host() {
                        @Override
                        public WebView activeWebView() {
                            return activeWebView;
                        }

                        @Override
                        public boolean canShowPanel() {
                            return canShowKeyPanel()
                                    && keyPanelSettingsStore.isFullKeyboardEnabled();
                        }

                        @Override
                        public void onPanelOpened() {
                            if (keyPanelController != null) {
                                keyPanelController.closeForOtherPanel();
                            }
                            setFullKeyPanelImeSuppressed(true);
                        }

                        @Override
                        public void onPanelClosed() {
                            setFullKeyPanelImeSuppressed(false);
                        }
                    }, fullKeyPanelOverlay);
            fullKeyPanelOverlay.setHandlePositionListener(
                    centerDp -> keyPanelSettingsStore.setFullKeyPanelHandleCenterDp(centerDp));
        }
        applyKeyPanelSettings();
        appliedDarkTheme = isCurrentThemeDark();
        applySystemBarAppearance();

        serverSelector.setOnClickListener(view -> showServerPicker());
        themeButton.setOnClickListener(view -> showThemeDialog());
        refreshButton.setOnClickListener(view -> refreshActivePage());
        settingsButton.setOnClickListener(view -> showCurrentServerEditDialog());
        bindAppLockOverlay();
    }

    private void refreshKeyPanelAvailability() {
        applyKeyPanelSettings();
        if (keyPanelController != null) {
            keyPanelController.refreshAvailability();
        }
        if (fullKeyPanelController != null) {
            fullKeyPanelController.refreshAvailability();
        }
    }

    private void applyKeyPanelSettings() {
        if (keyPanelSettingsStore == null) {
            return;
        }
        if (keyPanelOverlay != null) {
            keyPanelOverlay.setPanelSettings(
                    keyPanelSettingsStore.load(),
                    keyPanelSettingsStore.getHandleCenterDp());
        }
        if (fullKeyPanelOverlay != null) {
            fullKeyPanelOverlay.setHandleCenterDp(
                    keyPanelSettingsStore.getFullKeyPanelHandleCenterDp());
        }
    }

    private void setFullKeyPanelImeSuppressed(boolean suppressed) {
        fullKeyPanelImeSuppressed = suppressed;
        Window window = getWindow();
        if (window != null) {
            if (suppressed) {
                window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
                hideSystemImeForFullKeyPanel(window);
                installFullKeyPanelImeWatcher(window);
            } else {
                removeFullKeyPanelImeWatcher();
                window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            }
        }
        applyWebViewImeSuppression(suppressed);
        if (!suppressed) {
            resetWebViewImeFocus();
        }
    }

    /**
     * 清除 FLAG_ALT_FOCUSABLE_IM 后，Android 输入法服务可能仍缓存旧的焦点状态。
     * 重新走一次 WebView 的视图焦点变化，让 InputMethodManager 重新把 WebView
     * 设为可服务视图，后续点击输入框时才能重新弹出系统输入法。
     */
    private void resetWebViewImeFocus() {
        WebView target = activeWebView;
        if (target == null || !target.isAttachedToWindow()) {
            return;
        }
        target.clearFocus();
        target.requestFocus();
    }

    /**
     * 全键盘打开时让网页里的可编辑元素使用 inputmode="none"，从源头阻止
     * WebView 向系统输入法发起软键盘请求；关闭时恢复网页原来的 inputmode。
     */
    private void applyWebViewImeSuppression(boolean suppressed) {
        for (ServerPage page : profileWebViews.values()) {
            if (page == null || page.webView == null) {
                continue;
            }
            if (suppressed) {
                injectImeSuppress(page.webView);
            } else {
                setWebViewImeSuppressed(page.webView, false);
            }
        }
        if (activeWebView != null) {
            if (suppressed) {
                injectImeSuppress(activeWebView);
            } else {
                setWebViewImeSuppressed(activeWebView, false);
            }
        }
    }

    private void setWebViewImeSuppressed(WebView webView, boolean suppressed) {
        if (webView == null || TextUtils.isEmpty(getImeSuppressScript())) {
            return;
        }
        webView.evaluateJavascript(
                "window.__magicBoxSetImeSuppressed"
                        + " && window.__magicBoxSetImeSuppressed("
                        + (suppressed ? "true" : "false") + ");",
                null);
    }

    private void injectImeSuppress(WebView webView) {
        String script = getImeSuppressScript();
        if (script.isEmpty()) {
            return;
        }
        webView.evaluateJavascript(script, null);
        setWebViewImeSuppressed(webView, fullKeyPanelImeSuppressed);
    }

    /**
     * 部分 WebView/输入法组合会在已有输入连接时绕过窗口标志再次弹出系统输入法。
     * 全键盘打开期间监听布局变化，一旦系统输入法重新出现就立即隐藏。
     */
    private void installFullKeyPanelImeWatcher(Window window) {
        if (fullKeyPanelImeWatcher != null) {
            return;
        }
        View decor = window.getDecorView();
        fullKeyPanelImeWatcher = () -> {
            if (fullKeyPanelImeSuppressed && isSystemImeVisible(decor)) {
                hideSystemImeForFullKeyPanel(window);
            }
        };
        decor.getViewTreeObserver().addOnGlobalLayoutListener(fullKeyPanelImeWatcher);
    }

    private void removeFullKeyPanelImeWatcher() {
        if (fullKeyPanelImeWatcher == null) {
            return;
        }
        Window window = getWindow();
        if (window != null) {
            View decor = window.getDecorView();
            ViewTreeObserver observer = decor.getViewTreeObserver();
            if (observer.isAlive()) {
                observer.removeOnGlobalLayoutListener(fullKeyPanelImeWatcher);
            }
        }
        fullKeyPanelImeWatcher = null;
    }

    private boolean isSystemImeVisible(View decor) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsets insets = decor.getRootWindowInsets();
            return insets != null && insets.isVisible(WindowInsets.Type.ime());
        }
        Rect visibleFrame = new Rect();
        decor.getWindowVisibleDisplayFrame(visibleFrame);
        int rootHeight = decor.getRootView().getHeight();
        return rootHeight > 0 && rootHeight - visibleFrame.bottom > rootHeight / 5;
    }

    private void hideSystemImeForFullKeyPanel(Window window) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller =
                    window.getDecorView().getWindowInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.ime());
                return;
            }
        }
        InputMethodManager imm =
                (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(window.getDecorView().getWindowToken(), 0);
        }
    }

    private void beginKeyPanelSystemModal() {
        keyPanelSystemModalActive = true;
        if (keyPanelController != null) {
            keyPanelController.onModalUiShown();
        }
        if (fullKeyPanelController != null) {
            fullKeyPanelController.onModalUiShown();
        }
    }

    private void endKeyPanelSystemModal() {
        keyPanelSystemModalActive = false;
        refreshKeyPanelAvailability();
    }

    private boolean canShowKeyPanel() {
        return activeWebView != null
                && !appLocked
                && keyPanelForeground
                && !keyPanelSystemModalActive
                && !hasShowingDialog();
    }

    private boolean hasShowingDialog() {
        for (Dialog dialog : activeDialogs) {
            if (dialog.isShowing()) {
                return true;
            }
        }
        return false;
    }

    KeyPanelController getKeyPanelController() {
        return keyPanelController;
    }

    boolean isActiveKeyPanelWebView(WebView webView) {
        return webView != null && webView == activeWebView;
    }

    KeyPanelInputConnection getKeyPanelInputConnection() {
        if (activeWebView instanceof AutofillWebView) {
            return ((AutofillWebView) activeWebView).getKeyPanelInputConnection();
        }
        return null;
    }

    private void applySavedTheme() {
        int themeRes = isDarkForMode(getThemeMode())
                ? R.style.Theme_MagicBoxShell_Dark
                : R.style.Theme_MagicBoxShell_Light;
        // Rebuild the Activity theme from a brand-new Resources.Theme instead of
        // calling setTheme() again. The platform caches theme-attribute drawables
        // (ripples, selectors, shapes) under Resources.Theme.getKey(); calling
        // setTheme() repeatedly appends to the same theme key, and switching back
        // to a previously used theme reorders that key in place while keeping the
        // old hash. The cache then resolves to the other theme's bucket, so views
        // inflated after dark -> light/system kept the dark drawables (top bar
        // buttons stayed dark). A fresh theme per apply keeps the key stable.
        Resources.Theme freshTheme = getResources().newTheme();
        freshTheme.applyStyle(themeRes, true);
        getTheme().setTo(freshTheme);
    }

    private String getThemeMode() {
        String mode = prefs.getString(KEY_THEME_MODE, THEME_SYSTEM);
        if (THEME_LIGHT.equals(mode) || THEME_DARK.equals(mode)) {
            return mode;
        }
        return THEME_SYSTEM;
    }

    private boolean isDarkForMode(String mode) {
        if (THEME_DARK.equals(mode)) {
            return true;
        }
        if (THEME_LIGHT.equals(mode)) {
            return false;
        }
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private boolean isCurrentThemeDark() {
        TypedValue value = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.windowLightStatusBar, value, true)) {
            return value.data == 0;
        }
        return isDarkForMode(getThemeMode());
    }

    private void applySystemBarAppearance() {
        getWindow().setStatusBarColor(
                resolveThemeColor(android.R.attr.statusBarColor));
        getWindow().setNavigationBarColor(
                resolveThemeColor(android.R.attr.navigationBarColor));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            int lightFlags =
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                            | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (appliedDarkTheme) {
                flags &= ~lightFlags;
            } else {
                flags |= lightFlags;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    private int resolveThemeColor(int attr) {
        TypedValue value = new TypedValue();
        if (getTheme().resolveAttribute(attr, value, true)) {
            return value.data;
        }
        return Color.TRANSPARENT;
    }

    private boolean restoreWebState(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return false;
        }
        ServerProfile selected = getSelectedProfile();
        if (selected == null) {
            return false;
        }
        ServerPage page = ensureWebView(selected);
        attachWebView(page.root);
        page.root.setVisibility(View.VISIBLE);
        activeWebView = page.webView;
        selectedProfileId = selected.id;
        if (recordOpenIfChanged(selected)) {
            saveProfiles();
        }
        if (page.webView.restoreState(savedInstanceState) != null) {
            return true;
        }
        String restoredUrl = savedInstanceState.getString(STATE_WEBVIEW_URL);
        if (!TextUtils.isEmpty(restoredUrl)) {
            page.webView.loadUrl(restoredUrl);
            return true;
        }
        return false;
    }

    private void showThemeDialog() {
        final Dialog dialog = createStyledDialog(R.layout.dialog_theme);
        RadioGroup group = dialog.findViewById(R.id.themeRadioGroup);
        String mode = getThemeMode();
        int checkedId = R.id.themeSystemRadio;
        if (THEME_LIGHT.equals(mode)) {
            checkedId = R.id.themeLightRadio;
        } else if (THEME_DARK.equals(mode)) {
            checkedId = R.id.themeDarkRadio;
        }
        group.check(checkedId);
        group.setOnCheckedChangeListener((groupView, id) -> {
            String selectedMode = THEME_SYSTEM;
            if (id == R.id.themeLightRadio) {
                selectedMode = THEME_LIGHT;
            } else if (id == R.id.themeDarkRadio) {
                selectedMode = THEME_DARK;
            }
            dialog.dismiss();
            setThemeMode(selectedMode);
        });
        dialog.show();
    }

    private void setThemeMode(String mode) {
        if (mode.equals(getThemeMode())) {
            return;
        }
        prefs.edit().putString(KEY_THEME_MODE, mode).apply();
        if (isDarkForMode(mode) != appliedDarkTheme) {
            applyThemeInPlace();
        }
    }

    private void applyThemeInPlace() {
        if (keyPanelController != null) {
            keyPanelController.detach();
            keyPanelController = null;
        }
        if (fullKeyPanelController != null) {
            fullKeyPanelController.detach();
            fullKeyPanelController = null;
        }
        dismissActiveDialogs();
        cancelFingerprintAuth(false);
        for (ServerPage page : profileWebViews.values()) {
            detachWebView(page.root);
        }
        applySavedTheme();
        setContentView(R.layout.activity_main);
        bindShellViews();
        reattachWebViews();
        updateServerSelector();
        refreshKeyPanelAvailability();
        if (appLocked) {
            startLockFingerprintIfNeeded();
        }
    }

    private void detachWebView(View view) {
        if (view != null && view.getParent() instanceof ViewGroup) {
            ((ViewGroup) view.getParent()).removeView(view);
        }
    }

    private void reattachWebViews() {
        for (Map.Entry<String, ServerPage> entry : profileWebViews.entrySet()) {
            ServerPage page = entry.getValue();
            attachWebView(page.root);
            page.root.setVisibility(
                    entry.getKey().equals(selectedProfileId)
                            ? View.VISIBLE
                            : View.GONE);
            page.root.setBackgroundColor(resolveThemeColor(R.attr.mbColorSurface));
        }
        ServerPage selectedPage = profileWebViews.get(selectedProfileId);
        activeWebView = selectedPage == null ? null : selectedPage.webView;
        if (selectedPage != null) {
            selectedPage.root.bringToFront();
        }
    }

    private ServerPage createPage(ServerProfile profile) {
        WebView view = new AutofillWebView(this);
        configureWebView(view, profile);
        view.setBackgroundColor(resolveThemeColor(R.attr.mbColorSurface));
        View root = view;
        if (profile.pageScrollMode == PageScrollMode.MODE_NATIVE) {
            root = new PageScrollHost(this, view);
        }
        return new ServerPage(view, root);
    }

    private ServerPage ensureWebView(ServerProfile profile) {
        ServerPage existing = profileWebViews.get(profile.id);
        if (existing != null) {
            return existing;
        }
        ServerPage created = createPage(profile);
        profileWebViews.put(profile.id, created);
        return created;
    }

    private void attachWebView(View view) {
        if (view == null || webViewContainer == null) {
            return;
        }
        if (view.getParent() == webViewContainer) {
            return;
        }
        detachWebView(view);
        webViewContainer.addView(
                view,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void releaseWebView(String profileId) {
        if (TextUtils.isEmpty(profileId)) {
            return;
        }
        idleTracker.remove(profileId);
        ServerPage page = profileWebViews.remove(profileId);
        if (page == null) {
            return;
        }
        if (page.webView == activeWebView) {
            if (keyPanelController != null) {
                keyPanelController.onPageSwitch();
            }
            if (fullKeyPanelController != null) {
                fullKeyPanelController.onPageSwitch();
            }
        }
        detachWebView(page.root);
        detachWebView(page.webView);
        page.webView.stopLoading();
        page.webView.destroy();
        if (activeWebView == page.webView) {
            activeWebView = null;
            resetPageLoading();
            refreshKeyPanelAvailability();
        }
    }

    private void discardServerWebData(ServerProfile profile) {
        releaseWebView(profile.id);
        if (!supportsMultiProfile()) {
            return;
        }
        String previous = serverWebData.rotateGeneration(profile.id);
        try {
            if (!ProfileStore.getInstance().deleteProfile(previous)) {
                Log.w(WEB_PROFILE_TAG, "删除服务旧 WebView Profile 返回失败，留待下次启动重试: " + previous);
            }
        } catch (RuntimeException error) {
            Log.w(WEB_PROFILE_TAG, "删除服务旧 WebView Profile 失败: " + previous, error);
        }
    }

    private void clearServerWebData(ServerProfile profile) {
        discardServerWebData(profile);
        if (profile.id.equals(selectedProfileId)) {
            showProfile(profile, true);
        } else {
            scheduleNextIdleExpiry(SystemClock.elapsedRealtime());
        }
    }

    private void showClearServerDataConfirmation(final ServerProfile profile) {
        final Dialog confirm = createStyledDialog(R.layout.dialog_confirm_delete);
        TextView title = confirm.findViewById(R.id.confirmDeleteTitle);
        TextView message = confirm.findViewById(R.id.confirmDeleteMessage);
        Button cancelButton = confirm.findViewById(R.id.cancelDeleteButton);
        Button clearButton = confirm.findViewById(R.id.confirmDeleteButton);
        title.setText(R.string.server_clear_data_title);
        message.setText(getString(R.string.server_clear_data_message, profile.name));
        cancelButton.setText(R.string.server_cancel);
        clearButton.setText(R.string.server_clear_data_confirm);
        cancelButton.setOnClickListener(view -> confirm.dismiss());
        clearButton.setOnClickListener(view -> {
            clearServerWebData(profile);
            confirm.dismiss();
            Toast.makeText(this, R.string.server_clear_data_done, Toast.LENGTH_SHORT).show();
        });
        confirm.show();
    }

    private void expireIdleSessions() {
        long now = SystemClock.elapsedRealtime();
        List<String> expiredIds = idleTracker.expire(now);
        for (String profileId : expiredIds) {
            releaseWebView(profileId);
        }
        scheduleNextIdleExpiry(now);
    }

    private void scheduleNextIdleExpiry(long now) {
        idleHandler.removeCallbacks(idleTimeoutRunnable);
        long deadline = idleTracker.nextDeadline(now);
        if (deadline != Long.MAX_VALUE) {
            idleHandler.postDelayed(
                    idleTimeoutRunnable, Math.max(0L, deadline - now));
        }
    }

    private void showProfile(ServerProfile profile, boolean forceReload) {
        showProfile(profile, forceReload, null);
    }

    private void showProfile(ServerProfile profile, boolean forceReload, String initialUrl) {
        if (profile == null) {
            return;
        }
        if (keyPanelController != null) {
            keyPanelController.onPageSwitch();
        }
        if (fullKeyPanelController != null) {
            fullKeyPanelController.onPageSwitch();
        }
        expireIdleSessions();
        ServerPage page = profileWebViews.get(profile.id);
        boolean sameProfile = profile.id.equals(selectedProfileId);
        if (!sameProfile || page == null || forceReload) {
            resetPageLoading();
        }
        String previousId = selectedProfileId;
        WebView previousActive = activeWebView;
        String targetUrl = TextUtils.isEmpty(initialUrl) ? profile.url : initialUrl;
        if (page == null) {
            page = createPage(profile);
            profileWebViews.put(profile.id, page);
            attachWebView(page.root);
            page.webView.loadUrl(targetUrl);
        } else {
            attachWebView(page.root);
            if (forceReload) {
                page.webView.loadUrl(targetUrl);
            }
        }
        if (previousActive != null && previousActive != page.webView) {
            ServerProfile previous = findProfile(previousId);
            if (previous == null || !previous.keepSession) {
                releaseWebView(previousId);
            } else {
                ServerPage previousPage = profileWebViews.get(previousId);
                if (previousPage != null) {
                    previousPage.root.setVisibility(View.GONE);
                }
                idleTracker.hide(
                        previousId,
                        SystemClock.elapsedRealtime(),
                        previous.keepSessionTimeoutMinutes);
            }
        }
        page.root.setVisibility(View.VISIBLE);
        page.root.bringToFront();
        activeWebView = page.webView;
        selectedProfileId = profile.id;
        idleTracker.show(profile.id);
        recordOpenIfChanged(profile);
        saveProfiles();
        updateServerSelector();
        scheduleNextIdleExpiry(SystemClock.elapsedRealtime());
        refreshKeyPanelAvailability();
    }

    /**
     * 是否支持多 Profile；不支持时所有 Profile 相关操作都不执行。
     */
    private boolean supportsMultiProfile() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
    }

    private String activeServerWebProfileName(ServerProfile profile) {
        return serverWebData.currentProfileName(profile.id);
    }

    private List<String> activeServerWebProfileNames() {
        List<String> names = new ArrayList<>();
        for (ServerProfile profile : profiles) {
            names.add(activeServerWebProfileName(profile));
        }
        return names;
    }

    /**
     * 删除所有不属于当前服务当前代次的 mb- Profile；启动和恢复备份后调用。
     */
    private void cleanupOrphanProfiles() {
        if (!supportsMultiProfile()) {
            return;
        }
        try {
            ProfileStore profileStore = ProfileStore.getInstance();
            List<String> allNames = profileStore.getAllProfileNames();
            List<String> orphans = ServerWebData.orphanProfileNames(
                    allNames == null ? Collections.emptyList() : allNames,
                    activeServerWebProfileNames());
            for (String name : orphans) {
                try {
                    if (!profileStore.deleteProfile(name)) {
                        Log.w(WEB_PROFILE_TAG, "删除孤儿 Profile 返回失败，留待下次启动重试: " + name);
                    }
                } catch (RuntimeException error) {
                    Log.w(WEB_PROFILE_TAG, "删除孤儿 Profile 失败，继续清理其他 Profile: " + name, error);
                }
            }
        } catch (RuntimeException error) {
            Log.w(WEB_PROFILE_TAG, "读取 Profile 列表失败，跳过孤儿清理", error);
        }
    }

    /**
     * 升级到多 Profile 后只清理一次旧默认 Profile 的 Cookie 和本地数据。
     */
    private void clearLegacyDefaultProfileOnce() {
        if (!supportsMultiProfile() || serverWebData.isDefaultProfileCleared()) {
            return;
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
            try {
                WebStorageCompat.deleteBrowsingData(
                        WebStorage.getInstance(),
                        () -> serverWebData.markDefaultProfileCleared());
                return;
            } catch (RuntimeException error) {
                Log.w(WEB_PROFILE_TAG, "接口清理旧默认 Profile 数据失败，降级为手动清理", error);
            }
        }
        try {
            WebStorage.getInstance().deleteAllData();
            CookieManager.getInstance().removeAllCookies(cleared -> {
                if (Boolean.TRUE.equals(cleared)) {
                    serverWebData.markDefaultProfileCleared();
                } else {
                    Log.w(WEB_PROFILE_TAG, "清理旧默认 Profile Cookie 未成功，下次启动重试");
                }
            });
        } catch (RuntimeException error) {
            Log.w(WEB_PROFILE_TAG, "清理旧默认 Profile 数据失败，下次启动重试", error);
        }
    }

    /**
     * 在创建任何设置或加载页面之前为 WebView 绑定所属服务的 Profile。
     * 绑定失败只影响当前页面当次使用默认 Profile，并只提示一次。
     */
    private void bindWebProfile(WebView webView, ServerProfile profile) {
        if (!supportsMultiProfile()) {
            return;
        }
        try {
            WebViewCompat.setProfile(webView, serverWebData.currentProfileName(profile.id));
        } catch (RuntimeException error) {
            Log.w(WEB_PROFILE_TAG, "为页面绑定 Profile 失败，降级为默认 Profile: " + profile.id, error);
            if (!webProfileBindingWarningShown) {
                webProfileBindingWarningShown = true;
                Toast.makeText(
                                this,
                                R.string.server_web_profile_binding_failed,
                                Toast.LENGTH_LONG)
                        .show();
            }
        }
    }

    private void configureWebView(WebView webView, ServerProfile profile) {
        bindWebProfile(webView, profile);
        webView.addJavascriptInterface(new ImeBridge(webView), IME_BRIDGE_NAME);
        WebSettings settings = webView.getSettings();
        // The injected script tells us which kind of field has focus. The
        // custom WebView only exposes its autofill structure for password
        // fields, so password managers cannot attach to ordinary inputs.
        String guardScript = getAutofillGuardScript();
        webView.setImportantForAutofill(
                guardScript.isEmpty()
                        ? View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                        : View.IMPORTANT_FOR_AUTOFILL_YES);
        if (!guardScript.isEmpty() && webView instanceof AutofillWebView) {
            webView.addJavascriptInterface(
                    new AutofillBridge((AutofillWebView) webView), AUTOFILL_BRIDGE_NAME);
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                try {
                    WebViewCompat.addDocumentStartJavaScript(
                            webView, guardScript, Collections.singleton("*"));
                } catch (RuntimeException error) {
                    // The onPageFinished fallback below still applies the policy.
                }
            }
        }
        String imeSuppressScript = getImeSuppressScript();
        if (!imeSuppressScript.isEmpty()
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(
                        webView, imeSuppressScript, Collections.singleton("*"));
            } catch (RuntimeException error) {
                // onPageCommitVisible and onPageFinished still inject the script.
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            settings.setAlgorithmicDarkeningAllowed(false);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            settings.setForceDark(WebSettings.FORCE_DARK_OFF);
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            WebSettingsCompat.setWebAuthenticationSupport(
                    settings, WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER);
        }
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        String defaultUserAgent = settings.getUserAgentString();
        settings.setUserAgentString(defaultUserAgent + " MagicBoxShell/1.0");

        int pageScrollMode = profile.pageScrollMode;
        if (pageScrollMode == PageScrollMode.MODE_ZOOM
                || pageScrollMode == PageScrollMode.MODE_NATIVE) {
            settings.setSupportZoom(true);
            settings.setBuiltInZoomControls(true);
            settings.setDisplayZoomControls(false);
            settings.setLoadWithOverviewMode(false);
            webView.setHorizontalScrollBarEnabled(true);
            webView.setVerticalScrollBarEnabled(true);
            webView.setScrollbarFadingEnabled(false);
        }
        if (pageScrollMode == PageScrollMode.MODE_NATIVE) {
            settings.setUserAgentString(buildDesktopUserAgent(defaultUserAgent));
            settings.setSupportZoom(false);
            settings.setBuiltInZoomControls(false);
            webView.setHorizontalScrollBarEnabled(false);
            webView.setVerticalScrollBarEnabled(false);
        }

        List<String> pageScripts = new ArrayList<>();
        if (pageScrollMode == PageScrollMode.MODE_ZOOM) {
            pageScripts.add(getPageZoomAdaptScript());
        } else if (pageScrollMode == PageScrollMode.MODE_NATIVE) {
            pageScripts.add(getPageDesktopViewportScript());
            pageScripts.add(getPageSizeReportScript());
        }
        final List<String> pageScriptsFinal = new ArrayList<>(pageScripts);
        boolean pageScriptRegistered = false;
        if (!pageScriptsFinal.isEmpty()
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                for (String script : pageScriptsFinal) {
                    if (!script.isEmpty()) {
                        WebViewCompat.addDocumentStartJavaScript(
                                webView, script, Collections.singleton("*"));
                    }
                }
                pageScriptRegistered = true;
            } catch (RuntimeException error) {
                pageScriptRegistered = false;
            }
        }
        final boolean pageScriptRegisteredFinal = pageScriptRegistered;

        webView.addJavascriptInterface(new DownloadBridge(), DOWNLOAD_BRIDGE_NAME);
        webView.setDownloadListener(
                (url, userAgent, contentDisposition, mimeType, contentLength) ->
                        handleDownload(
                                webView, url, userAgent, contentDisposition, mimeType));
        String downloadHook = getDownloadHookScript();
        if (!downloadHook.isEmpty()
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(
                        webView, downloadHook, Collections.singleton("*"));
            } catch (RuntimeException error) {
                // onPageCommitVisible and onPageFinished inject the hook as a fallback.
            }
        }

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (view == activeWebView && keyPanelController != null) {
                    keyPanelController.onActivePageStarted();
                }
                if (view == activeWebView && fullKeyPanelController != null) {
                    fullKeyPanelController.onActivePageStarted();
                }
                if (view instanceof AutofillWebView) {
                    ((AutofillWebView) view).setPasswordFieldFocused(false);
                }
                if (profile.pageScrollMode == PageScrollMode.MODE_NATIVE) {
                    ServerPage page = profileWebViews.get(profile.id);
                    if (page != null && page.root instanceof PageScrollHost) {
                        ((PageScrollHost) page.root).resetForNewPage();
                    }
                }
                handlePageLoadStarted(view);
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                super.onPageCommitVisible(view, url);
                injectAutofillGuard(view);
                injectImeSuppress(view);
                injectDownloadHook(view);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                clearPendingHttpAuthState(profile.id);
                injectAutofillGuard(view);
                injectImeSuppress(view);
                injectDownloadHook(view);
                if (!pageScriptRegisteredFinal) {
                    for (String script : pageScriptsFinal) {
                        if (!script.isEmpty()) {
                            view.evaluateJavascript(script, null);
                        }
                    }
                }
                handlePageLoadFinished(view);
            }

            @Override
            public void onReceivedError(
                    WebView view,
                    WebResourceRequest request,
                    WebResourceError error) {
                if (request.isForMainFrame()) {
                    Toast.makeText(
                            MainActivity.this,
                            getString(
                                    R.string.load_failed,
                                    String.valueOf(error.getDescription())),
                            Toast.LENGTH_LONG).show();
                    handlePageLoadFinished(view);
                }
            }

            @Override
            public void onReceivedSslError(
                    WebView view, SslErrorHandler handler, SslError error) {
                if (profile.trustSelfSigned) {
                    handler.proceed();
                } else {
                    handler.cancel();
                }
            }

            @Override
            public void onReceivedHttpAuthRequest(
                    WebView view, HttpAuthHandler handler, String host, String realm) {
                handleHttpAuthRequest(profile, view, handler, host, realm);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                super.onProgressChanged(view, newProgress);
                handlePageLoadProgress(view, newProgress);
            }

            @Override
            public boolean onJsAlert(
                    WebView view, String url, String message, final JsResult result) {
                showJsDialog(url, message, null, false, false, new JsDialogCallback() {
                    @Override
                    public void onConfirm(String text) {
                        result.confirm();
                    }

                    @Override
                    public void onCancel() {
                        result.cancel();
                    }
                });
                return true;
            }

            @Override
            public boolean onJsConfirm(
                    WebView view, String url, String message, final JsResult result) {
                showJsDialog(url, message, null, false, true, new JsDialogCallback() {
                    @Override
                    public void onConfirm(String text) {
                        result.confirm();
                    }

                    @Override
                    public void onCancel() {
                        result.cancel();
                    }
                });
                return true;
            }

            @Override
            public boolean onJsPrompt(
                    WebView view,
                    String url,
                    String message,
                    String defaultValue,
                    final JsPromptResult result) {
                showJsDialog(url, message, defaultValue, true, true, new JsDialogCallback() {
                    @Override
                    public void onConfirm(String text) {
                        result.confirm(text);
                    }

                    @Override
                    public void onCancel() {
                        result.cancel();
                    }
                });
                return true;
            }

            @Override
            public boolean onShowFileChooser(
                    WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                if (params != null) {
                    String[] acceptTypes = params.getAcceptTypes();
                    if (acceptTypes != null
                            && acceptTypes.length == 1
                            && !TextUtils.isEmpty(acceptTypes[0])
                            && acceptTypes[0].contains("/")) {
                        intent.setType(acceptTypes[0]);
                    }
                }
                beginKeyPanelSystemModal();
                try {
                    startActivityForResult(
                            Intent.createChooser(intent, getString(R.string.choose_file)),
                            FILE_CHOOSER_REQUEST_CODE);
                } catch (RuntimeException error) {
                    endKeyPanelSystemModal();
                    filePathCallback = null;
                    callback.onReceiveValue(null);
                    return false;
                }
                return true;
            }
        });
    }

    private String getAutofillGuardScript() {
        if (autofillGuardScript == null) {
            try (InputStream input = getAssets().open("web_autofill_guard.js");
                    ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    output.write(buffer, 0, read);
                }
                autofillGuardScript = new String(
                        output.toByteArray(), StandardCharsets.UTF_8);
            } catch (IOException error) {
                autofillGuardScript = "";
            }
        }
        return autofillGuardScript;
    }

    private String getImeSuppressScript() {
        if (imeSuppressScript == null) {
            imeSuppressScript = readAsset("web_ime_suppress.js");
        }
        return imeSuppressScript;
    }

    private String readAsset(String name) {
        try (InputStream input = getAssets().open(name);
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            return "";
        }
    }

    private String getPageZoomAdaptScript() {
        if (pageZoomAdaptScript == null) {
            pageZoomAdaptScript = readAsset("page_zoom_adapt.js");
        }
        return pageZoomAdaptScript;
    }

    private String getPageDesktopViewportScript() {
        if (pageDesktopViewportScript == null) {
            pageDesktopViewportScript = readAsset("page_desktop_viewport.js");
        }
        return pageDesktopViewportScript;
    }

    private String getPageSizeReportScript() {
        if (pageSizeReportScript == null) {
            pageSizeReportScript = readAsset("page_size_report.js");
        }
        return pageSizeReportScript;
    }

    private static String buildDesktopUserAgent(String defaultUserAgent) {
        String version = "120.0.0.0";
        if (!TextUtils.isEmpty(defaultUserAgent)) {
            Matcher matcher = Pattern.compile("Chrome/(\\d+(?:\\.\\d+){0,3})")
                    .matcher(defaultUserAgent);
            if (matcher.find()) {
                version = matcher.group(1);
            }
        }
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/" + version + " Safari/537.36";
    }

    private void injectAutofillGuard(WebView webView) {
        String script = getAutofillGuardScript();
        if (!script.isEmpty()) {
            webView.evaluateJavascript(script, null);
        }
    }

    private String getDownloadHookScript() {
        if (downloadHookScript == null) {
            downloadHookScript = readAsset("download_hook.js");
        }
        return downloadHookScript;
    }

    private void injectDownloadHook(WebView webView) {
        String script = getDownloadHookScript();
        if (!script.isEmpty()) {
            webView.evaluateJavascript(script, null);
        }
    }

    private void handleDownload(
            WebView webView,
            String url,
            String userAgent,
            String contentDisposition,
            String mimeType) {
        if (TextUtils.isEmpty(url)) {
            return;
        }
        if (DownloadPolicy.needsPageFetch(url)) {
            startPageFetchDownload(webView, url, contentDisposition, mimeType);
            return;
        }
        if (!DownloadPolicy.isHttpUrl(url)) {
            showToast(getString(R.string.download_unsupported));
            return;
        }
        startSystemDownload(webView, url, userAgent, contentDisposition, mimeType);
    }

    private void startSystemDownload(
            WebView webView,
            String url,
            String userAgent,
            String contentDisposition,
            String mimeType) {
        String fileName = DownloadPolicy.fileNameFrom(url, contentDisposition, mimeType);
        try {
            DownloadManager manager =
                    (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager == null) {
                throw new IllegalStateException("download service unavailable");
            }
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setTitle(fileName);
            if (!TextUtils.isEmpty(mimeType)) {
                request.setMimeType(mimeType);
            }
            if (!TextUtils.isEmpty(userAgent)) {
                request.addRequestHeader("User-Agent", userAgent);
            }
            String cookie = downloadCookie(webView, url);
            if (!TextUtils.isEmpty(cookie)) {
                request.addRequestHeader("Cookie", cookie);
            }
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setAllowedOverMetered(true);
            request.setAllowedOverRoaming(true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                request.setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS, fileName);
            } else {
                request.setDestinationInExternalFilesDir(
                        this, Environment.DIRECTORY_DOWNLOADS, fileName);
            }
            manager.enqueue(request);
            showToast(getString(R.string.download_started, fileName));
        } catch (RuntimeException error) {
            Log.w("MagicBoxDownload", "Download request failed", error);
            showToast(getString(
                    R.string.download_failed, String.valueOf(error.getMessage())));
        }
    }

    /**
     * 按页面实际所属 Profile 读取 Cookie；不支持多 Profile 或读取失败时回退默认 Profile。
     */
    private String downloadCookie(WebView webView, String url) {
        if (webView != null && supportsMultiProfile()) {
            try {
                androidx.webkit.Profile profile = WebViewCompat.getProfile(webView);
                if (profile != null) {
                    return profile.getCookieManager().getCookie(url);
                }
            } catch (RuntimeException error) {
                Log.w(WEB_PROFILE_TAG, "读取页面 Profile 的 Cookie 失败，回退默认 Profile", error);
            }
        }
        return CookieManager.getInstance().getCookie(url);
    }

    private void startPageFetchDownload(
            WebView webView, String url, String contentDisposition, String mimeType) {
        String template = readAsset("page_download.js");
        if (template.isEmpty()) {
            showToast(getString(R.string.download_failed, "page_download.js"));
            return;
        }
        String script = template
                .replace("__MAGICBOX_ID__", JSONObject.quote(UUID.randomUUID().toString()))
                .replace("__MAGICBOX_URL__", JSONObject.quote(url))
                .replace("__MAGICBOX_NAME__", JSONObject.quote(
                        DownloadPolicy.fileNameFrom(null, contentDisposition, mimeType)))
                .replace("__MAGICBOX_MIME__", JSONObject.quote(
                        TextUtils.isEmpty(mimeType) ? "" : mimeType));
        webView.evaluateJavascript(script, null);
    }

    private void openPageDownload(String id, String fileName, String mimeType)
            throws IOException {
        String name = TextUtils.isEmpty(fileName)
                ? DownloadPolicy.fileNameFrom(null, null, mimeType)
                : DownloadPolicy.withExtension(
                        DownloadPolicy.sanitizeFileName(fileName),
                        DownloadPolicy.extensionForMime(mimeType));
        String mime = TextUtils.isEmpty(mimeType) ? "application/octet-stream" : mimeType;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, name);
            values.put(MediaStore.Downloads.MIME_TYPE, mime);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = getContentResolver()
                    .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("media store unavailable");
            }
            OutputStream stream = getContentResolver().openOutputStream(uri);
            if (stream == null) {
                getContentResolver().delete(uri, null, null);
                throw new IOException("cannot open " + name);
            }
            pageDownloads.put(id, new PageDownload(name, stream, uri, null));
            return;
        }
        File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) {
            dir = new File(getFilesDir(), "downloads");
        }
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir);
        }
        File file = uniqueDownloadFile(dir, name);
        pageDownloads.put(id, new PageDownload(
                file.getName(), new FileOutputStream(file), null, file));
    }

    private void closePageDownload(String id, boolean deletePartial) {
        PageDownload download = pageDownloads.remove(id);
        if (download == null) {
            return;
        }
        synchronized (download) {
            download.failed = true;
            try {
                download.stream.close();
            } catch (IOException error) {
                // Already failing; nothing useful left to do.
            }
        }
        if (!deletePartial) {
            return;
        }
        if (download.mediaUri != null) {
            getContentResolver().delete(download.mediaUri, null, null);
        } else if (download.file != null) {
            //noinspection ResultOfMethodCallIgnored
            download.file.delete();
        }
    }

    private static File uniqueDownloadFile(File dir, String name) {
        File candidate = new File(dir, name);
        if (!candidate.exists()) {
            return candidate;
        }
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        for (int index = 1; index < 1000; index += 1) {
            candidate = new File(dir, stem + "(" + index + ")" + extension);
            if (!candidate.exists()) {
                return candidate;
            }
        }
        return new File(dir, stem + "-" + System.currentTimeMillis() + extension);
    }

    private void showToast(String message) {
        runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }

    private static final class PageDownload {
        final String fileName;
        final OutputStream stream;
        final Uri mediaUri;
        final File file;
        boolean finished;
        boolean failed;

        PageDownload(String fileName, OutputStream stream, Uri mediaUri, File file) {
            this.fileName = fileName;
            this.stream = stream;
            this.mediaUri = mediaUri;
            this.file = file;
        }
    }

    private final class DownloadBridge {
        @JavascriptInterface
        public void begin(String id, String fileName, String mimeType, long size) {
            if (TextUtils.isEmpty(id)) {
                return;
            }
            try {
                openPageDownload(id, fileName, mimeType);
            } catch (IOException | RuntimeException error) {
                Log.w("MagicBoxDownload", "Page download failed to start", error);
                closePageDownload(id, true);
                showToast(getString(
                        R.string.download_failed, String.valueOf(error.getMessage())));
            }
        }

        @JavascriptInterface
        public void chunk(String id, String base64) {
            PageDownload download = pageDownloads.get(id);
            if (download == null) {
                return;
            }
            try {
                byte[] data = Base64.decode(base64 == null ? "" : base64, Base64.DEFAULT);
                synchronized (download) {
                    if (download.finished || download.failed) {
                        return;
                    }
                    download.stream.write(data);
                }
            } catch (IOException | IllegalArgumentException error) {
                Log.w("MagicBoxDownload", "Page download write failed", error);
                closePageDownload(id, true);
                showToast(getString(
                        R.string.download_failed, String.valueOf(error.getMessage())));
            }
        }

        @JavascriptInterface
        public void end(String id) {
            PageDownload download = pageDownloads.get(id);
            if (download == null) {
                return;
            }
            try {
                synchronized (download) {
                    if (download.finished || download.failed) {
                        return;
                    }
                    download.stream.flush();
                    download.stream.close();
                    download.finished = true;
                }
                if (download.mediaUri != null) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    getContentResolver().update(download.mediaUri, values, null, null);
                }
                pageDownloads.remove(id, download);
                showToast(getString(R.string.download_saved, download.fileName));
            } catch (IOException | RuntimeException error) {
                Log.w("MagicBoxDownload", "Page download failed to finish", error);
                closePageDownload(id, true);
                showToast(getString(
                        R.string.download_failed, String.valueOf(error.getMessage())));
            }
        }

        @JavascriptInterface
        public void fail(String id, String message) {
            closePageDownload(id, true);
            showToast(getString(
                    R.string.download_failed,
                    TextUtils.isEmpty(message) ? "?" : message));
        }
    }

    private final class AutofillWebView extends WebView {
        private volatile boolean passwordFieldFocused;
        private KeyPanelInputConnection keyPanelInputConnection;

        AutofillWebView(android.content.Context context) {
            super(context);
        }

        void setPasswordFieldFocused(boolean focused) {
            passwordFieldFocused = focused;
        }

        KeyPanelInputConnection getKeyPanelInputConnection() {
            return keyPanelInputConnection;
        }

        @Override
        public boolean onCheckIsTextEditor() {
            if (fullKeyPanelImeSuppressed) {
                return false;
            }
            return super.onCheckIsTextEditor();
        }

        @Override
        public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
            InputConnection target = super.onCreateInputConnection(outAttrs);
            if (target == null) {
                return null;
            }
            KeyPanelInputConnection previous = keyPanelInputConnection;
            if (previous != null) {
                previous.discardHeldComposition();
                if (keyPanelController != null) {
                    keyPanelController.onInputConnectionClosed(previous);
                }
            }
            KeyPanelInputConnection connection;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                connection = new KeyPanelInputConnectionApi34(this, target, MainActivity.this);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                connection = new KeyPanelInputConnectionApi33(this, target, MainActivity.this);
            } else {
                connection = new KeyPanelInputConnection(this, target, MainActivity.this);
            }
            keyPanelInputConnection = connection;
            return connection;
        }

        @Override
        public void onProvideAutofillStructure(ViewStructure structure, int flags) {
            if (!passwordFieldFocused) {
                return;
            }
            super.onProvideAutofillStructure(structure, flags);
        }

        @Override
        public void onProvideAutofillVirtualStructure(ViewStructure structure, int flags) {
            if (!passwordFieldFocused) {
                return;
            }
            super.onProvideAutofillVirtualStructure(structure, flags);
        }
    }

    private final class AutofillBridge {
        private final AutofillWebView target;

        AutofillBridge(AutofillWebView target) {
            this.target = target;
        }

        @JavascriptInterface
        public void setPasswordField(boolean isPassword) {
            target.setPasswordFieldFocused(isPassword);
            target.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                target.setImportantForAutofill(isPassword
                        ? View.IMPORTANT_FOR_AUTOFILL_YES
                        : View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
                if (!isPassword || !target.isAttachedToWindow()) {
                    return;
                }
                try {
                    AutofillManager manager =
                            getSystemService(AutofillManager.class);
                    if (manager != null) {
                        manager.requestAutofill(target);
                    }
                } catch (RuntimeException error) {
                    Log.w("MagicBoxAutofill", "requestAutofill failed", error);
                }
            });
        }
    }

    private final class ImeBridge {
        private final WebView target;

        ImeBridge(WebView target) {
            this.target = target;
        }

        /**
         * 全键盘关闭后，网页再次点击输入框时可由 JS 调用此兜底方法，
         * 防止 WebView 缓存过期的输入状态而不再主动请求系统输入法。
         */
        @JavascriptInterface
        public void showSystemIme() {
            target.post(() -> {
                if (fullKeyPanelImeSuppressed
                        || isFinishing()
                        || isDestroyed()
                        || !target.isAttachedToWindow()) {
                    return;
                }
                target.clearFocus();
                target.requestFocus();
                InputMethodManager manager =
                        (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (manager != null) {
                    manager.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private void refreshActivePage() {
        ServerProfile selected = getSelectedProfile();
        if (selected == null) {
            if (profiles.isEmpty()) {
                showEditServerDialog(null);
            } else {
                showServerCenterDialog();
            }
            return;
        }
        if (activeWebView != null) {
            activeWebView.reload();
            return;
        }
        showProfile(selected, true);
    }

    private void resetPageLoading() {
        pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
        pageLoadingState.reset();
        if (pageLoadingOverlay != null) {
            pageLoadingOverlay.hideImmediately();
        }
    }

    private void handlePageLoadStarted(WebView view) {
        if (view != activeWebView || pageLoadingOverlay == null) {
            return;
        }
        pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
        pageLoadingState.pageStarted(SystemClock.elapsedRealtime());
        pageLoadingOverlay.showLoading(pageLoadingState.progress());
    }

    private void handlePageLoadProgress(WebView view, int percent) {
        if (view != activeWebView || pageLoadingOverlay == null) {
            return;
        }
        if (!pageLoadingState.progress(percent, SystemClock.elapsedRealtime())) {
            return;
        }
        pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
        pageLoadingOverlay.showLoading(pageLoadingState.progress());
        if (!pageLoadingState.isLoading()) {
            schedulePageLoadingFade();
        }
    }

    private void handlePageLoadFinished(WebView view) {
        if (view != activeWebView || pageLoadingOverlay == null) {
            return;
        }
        if (!pageLoadingState.pageFinished()) {
            return;
        }
        pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
        pageLoadingOverlay.setProgress(pageLoadingState.progress());
        schedulePageLoadingFade();
    }

    private void schedulePageLoadingFade() {
        long delay = pageLoadingState.millisUntilFade(SystemClock.elapsedRealtime());
        if (delay < 0L) {
            return;
        }
        pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
        if (delay == 0L) {
            fadeOutPageLoading();
        } else {
            pageLoadingHandler.postDelayed(pageLoadingFadeRunnable, delay);
        }
    }

    private void fadeOutPageLoading() {
        pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
        if (pageLoadingState.isLoading() || !pageLoadingState.isVisible()) {
            return;
        }
        pageLoadingState.hide();
        if (pageLoadingOverlay != null) {
            pageLoadingOverlay.fadeOut();
        }
    }

    /**
     * 从偏好设置加载服务列表。
     *
     * @return 列表是否完整解析成功；解析异常、条目不是对象或 URL 无效时返回 false。
     */
    private boolean loadServerProfiles() {
        profiles.clear();
        String legacyGroupEmojisKey = "server_group_emojis";
        if (prefs.contains(legacyGroupEmojisKey)) {
            prefs.edit().remove(legacyGroupEmojisKey).apply();
        }
        boolean complete = true;
        String rawProfiles = prefs.getString(KEY_SERVER_PROFILES, "");
        if (!TextUtils.isEmpty(rawProfiles)) {
            try {
                JSONArray array = new JSONArray(rawProfiles);
                for (int index = 0; index < array.length(); index += 1) {
                    JSONObject item = array.optJSONObject(index);
                    if (item == null) {
                        complete = false;
                        continue;
                    }
                    String url = normalizeUrl(item.optString("url", ""));
                    if (url == null) {
                        complete = false;
                        continue;
                    }
                    String id = item.optString("id", "");
                    if (TextUtils.isEmpty(id)) {
                        id = createId();
                    }
                    String name = item.optString("name", "");
                    if (TextUtils.isEmpty(name)) {
                        name = displayNameForUrl(url);
                    }
                    long timeoutMinutes = SessionTimeoutPolicy.normalize(
                            item.optLong(
                                    "keepSessionTimeoutMinutes",
                                    SessionTimeoutPolicy.DEFAULT_MINUTES));
                    ServerProfile profile = new ServerProfile(
                            id,
                            name,
                            url,
                            item.optBoolean("keepSession", false),
                            timeoutMinutes,
                            PageScrollMode.normalize(item.optString("pageScrollMode", "")));
                    profile.favorite = item.optBoolean("favorite", false);
                    profile.trustSelfSigned = ServerProfile.readTrustSelfSigned(item);
                    profile.groups.clear();
                    profile.groups.addAll(ServerGroupStore.readGroups(item));
                    profile.lastOpenedAt = Math.max(0L, item.optLong("lastOpenedAt", 0L));
                    profile.openCount = Math.max(0, item.optInt("openCount", 0));
                    profiles.add(profile);
                }
            } catch (JSONException ignored) {
                // 保留原始配置，避免用残缺列表覆盖。
                complete = false;
            }
        }

        if (complete) {
            String legacyUrl = normalizeUrl(prefs.getString(KEY_SERVER_URL, ""));
            if (profiles.isEmpty() && legacyUrl != null) {
                ServerProfile migrated =
                        new ServerProfile(
                                createId(),
                                displayNameForUrl(legacyUrl),
                                legacyUrl,
                                false,
                                SessionTimeoutPolicy.DEFAULT_MINUTES,
                                PageScrollMode.MODE_DEFAULT);
                profiles.add(migrated);
                selectedProfileId = migrated.id;
            }
            if (!TextUtils.isEmpty(prefs.getString(KEY_SERVER_URL, ""))) {
                prefs.edit().remove(KEY_SERVER_URL).apply();
            }
        } else {
            Log.w(WEB_PROFILE_TAG, "服务列表解析不完整，保留原始配置并跳过孤儿 Profile 清理");
        }

        String storedSelected = prefs.getString(KEY_SELECTED_PROFILE, "");
        if (findProfile(storedSelected) != null) {
            selectedProfileId = storedSelected;
        } else if (selectedProfileId.isEmpty() && !profiles.isEmpty()) {
            selectedProfileId = profiles.get(0).id;
        } else if (profiles.isEmpty()) {
            selectedProfileId = "";
        }
        profilesLoadIncomplete = !complete;
        if (complete) {
            saveProfiles();
        }
        return complete;
    }

    private void saveProfiles() {
        if (profilesLoadIncomplete) {
            // 解析不完整时保留原始存储，避免用残缺列表覆盖。
            return;
        }
        JSONArray array = new JSONArray();
        for (ServerProfile profile : profiles) {
            try {
                JSONObject item = new JSONObject();
                item.put("id", profile.id);
                item.put("name", profile.name);
                item.put("url", profile.url);
                item.put("keepSession", profile.keepSession);
                item.put(
                        "keepSessionTimeoutMinutes",
                        SessionTimeoutPolicy.normalize(profile.keepSessionTimeoutMinutes));
                item.put("pageScrollMode", PageScrollMode.keyOf(profile.pageScrollMode));
                ServerProfile.writeTrustSelfSigned(item, profile.trustSelfSigned);
                item.put("favorite", profile.favorite);
                ServerGroupStore.writeGroups(item, profile.groups);
                item.put("lastOpenedAt", profile.lastOpenedAt);
                item.put("openCount", profile.openCount);
                array.put(item);
            } catch (JSONException ignored) {
                // JSONObject only throws for invalid keys; this should not happen.
            }
        }
        prefs.edit()
                .putString(KEY_SERVER_PROFILES, array.toString())
                .putString(KEY_SELECTED_PROFILE, selectedProfileId)
                .apply();
    }

    private void updateServerSelector() {
        ServerProfile selected = getSelectedProfile();
        if (selected == null) {
            serverNameView.setText(R.string.server_none);
            serverUrlView.setText("");
            serverSelector.setContentDescription(getString(R.string.server_none));
            return;
        }
        serverNameView.setText(selected.name);
        serverUrlView.setText(selected.url);
        serverSelector.setContentDescription(selected.name + ", " + selected.url);
    }

    private ServerProfile getSelectedProfile() {
        return findProfile(selectedProfileId);
    }

    private ServerProfile findProfile(String id) {
        if (TextUtils.isEmpty(id)) {
            return null;
        }
        for (ServerProfile profile : profiles) {
            if (id.equals(profile.id)) {
                return profile;
            }
        }
        return null;
    }

    private void selectServer(ServerProfile profile) {
        showProfile(profile, false);
    }

    private boolean recordOpenIfChanged(ServerProfile profile) {
        if (profile.id.equals(lastOpenedProfileId)) {
            return false;
        }
        lastOpenedProfileId = profile.id;
        ServerCatalog.markOpened(profile, System.currentTimeMillis());
        return true;
    }

    private void deleteServer(ServerProfile profile) {
        boolean wasSelected = profile.id.equals(selectedProfileId);
        discardServerWebData(profile);
        profiles.remove(profile);
        if (wasSelected) {
            selectedProfileId = profiles.isEmpty() ? "" : profiles.get(0).id;
            if (profiles.isEmpty()) {
                activeWebView = null;
                resetPageLoading();
                updateServerSelector();
            } else {
                showProfile(profiles.get(0), false);
            }
        }
        saveProfiles();
        scheduleNextIdleExpiry(SystemClock.elapsedRealtime());
    }

    private void showServerCenterDialog() {
        final Dialog dialog = createServerCenterDialog(R.layout.dialog_server_center);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                            | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }
        TextView subtitle = dialog.findViewById(R.id.centerSubtitle);
        EditText searchInput = dialog.findViewById(R.id.centerSearchInput);
        LinearLayout filterBar = dialog.findViewById(R.id.centerFilterBar);
        RecyclerView list = dialog.findViewById(R.id.centerList);
        TextView empty = dialog.findViewById(R.id.centerEmptyView);
        Button closeButton = dialog.findViewById(R.id.closeServerCenterButton);
        Button addButton = dialog.findViewById(R.id.addServerCenterButton);

        final ServerCenterAdapter adapter = new ServerCenterAdapter(
                dialog, list, empty, filterBar, subtitle);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        final ItemTouchHelper touchHelper = new ItemTouchHelper(adapter.dragCallback);
        touchHelper.attachToRecyclerView(list);
        adapter.attachTouchHelper(touchHelper);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                adapter.setQuery(s.toString());
            }
        });
        adapter.refresh();

        final Handler statusHandler = new Handler(Looper.getMainLooper());
        final Runnable statusTicker = new Runnable() {
            @Override
            public void run() {
                adapter.refreshStatuses();
                statusHandler.postDelayed(this, SERVER_STATUS_REFRESH_MS);
            }
        };
        setOnDialogDismissed(dialog, dismissed -> {
            statusHandler.removeCallbacks(statusTicker);
            touchHelper.attachToRecyclerView(null);
            adapter.saveOrderIfDirty();
        });
        statusHandler.postDelayed(statusTicker, SERVER_STATUS_REFRESH_MS);

        closeButton.setOnClickListener(view -> dialog.dismiss());
        addButton.setOnClickListener(view -> showEditServerDialog(null, new ServerEditListener() {
            @Override
            public void onServerSaved(ServerProfile saved, boolean created) {
                if (created && dialog.isShowing()) {
                    dialog.dismiss();
                }
            }

            @Override
            public void onServerDeleted(ServerProfile deleted) {
            }
        }));
        dialog.show();
    }

    private void showServerPicker() {
        if (profiles.isEmpty()) {
            showEditServerDialog(null);
        } else {
            showQuickSwitcherDialog();
        }
    }

    private void showQuickSwitcherDialog() {
        final Dialog dialog = createQuickSwitcherDialog(R.layout.dialog_server_switcher);
        View root = dialog.findViewById(R.id.switcherRoot);
        LinearLayout sheet = dialog.findViewById(R.id.switcherSheet);
        EditText searchInput = dialog.findViewById(R.id.switcherSearchInput);
        RecyclerView list = dialog.findViewById(R.id.switcherList);
        TextView empty = dialog.findViewById(R.id.switcherEmptyView);
        LinearLayout filterBar = dialog.findViewById(R.id.switcherFilterBar);
        Button manageAllButton = dialog.findViewById(R.id.manageAllServersButton);
        Button systemSettingsButton = dialog.findViewById(R.id.systemSettingsButton);
        Button closeButton = dialog.findViewById(R.id.closeSwitcherButton);

        final QuickSwitchAdapter adapter = new QuickSwitchAdapter(dialog, list, empty, filterBar);
        final int[] cardRowHeight = {0};
        final Runnable relayout = () -> updateQuickSwitcherListHeight(
                root, sheet, list, adapter.getItemCount(), cardRowHeight);
        list.setLayoutManager(new GridLayoutManager(this, ServerSwitcherLayout.COLUMNS));
        list.setAdapter(adapter);
        adapter.setOnContentChanged(relayout);
        adapter.setQuery("");
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                adapter.setQuery(s.toString());
            }
        });
        searchInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                if (!searchInput.getText().toString().trim().isEmpty()) {
                    ServerProfile first = adapter.firstResult();
                    if (first != null) {
                        if (!first.id.equals(selectedProfileId)) {
                            dialog.dismiss();
                            selectServer(first);
                        } else {
                            dialog.dismiss();
                        }
                    }
                }
                return true;
            }
            return false;
        });
        closeButton.setOnClickListener(view -> dialog.dismiss());
        manageAllButton.setOnClickListener(view -> {
            dialog.dismiss();
            showServerCenterDialog();
        });
        systemSettingsButton.setOnClickListener(view -> {
            dialog.dismiss();
            showSettingsDialog();
        });
        root.setOnClickListener(view -> dialog.dismiss());
        root.addOnLayoutChangeListener((v, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) {
                cardRowHeight[0] = 0;
            }
            if (bottom - top != oldBottom - oldTop) {
                relayout.run();
            }
        });
        dialog.show();
        searchInput.requestFocus();
        searchInput.post(() -> {
            InputMethodManager imm =
                    (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void updateQuickSwitcherListHeight(
            View root, LinearLayout sheet, RecyclerView list, int itemCount, int[] rowHeightCache) {
        int rootHeight = root.getHeight();
        if (rootHeight <= 0) {
            return;
        }
        if (rowHeightCache[0] <= 0) {
            rowHeightCache[0] = measureSwitcherCardRowHeight(list);
        }
        int chrome = quickSwitcherChromeHeight(sheet, list);
        int available = Math.max(0, rootHeight - dp(16) - chrome);
        int preferred = ServerSwitcherLayout.preferredListHeight(
                itemCount,
                ServerSwitcherLayout.COLUMNS,
                ServerSwitcherLayout.MAX_ROWS,
                rowHeightCache[0]);
        int height = ServerSwitcherLayout.fitListHeight(preferred, available);
        ViewGroup.LayoutParams params = list.getLayoutParams();
        if (params.height != height) {
            params.height = height;
            list.setLayoutParams(params);
        }
    }

    private int measureSwitcherCardRowHeight(RecyclerView listView) {
        View card = LayoutInflater.from(this).inflate(
                R.layout.item_server_switcher_card, listView, false);
        int width = listView.getWidth();
        if (width <= 0) {
            width = getResources().getDisplayMetrics().widthPixels - dp(32);
        }
        int columnWidth = Math.max(1, width / ServerSwitcherLayout.COLUMNS);
        card.measure(
                View.MeasureSpec.makeMeasureSpec(columnWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = card.getMeasuredHeight();
        ViewGroup.LayoutParams params = card.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            height += margins.topMargin + margins.bottomMargin;
        }
        return height;
    }

    private int quickSwitcherChromeHeight(LinearLayout sheet, RecyclerView list) {
        int total = sheet.getPaddingTop() + sheet.getPaddingBottom();
        for (int i = 0; i < sheet.getChildCount(); i++) {
            View child = sheet.getChildAt(i);
            if (child.getVisibility() == View.GONE) {
                continue;
            }
            if (child == list) {
                ViewGroup.LayoutParams params = child.getLayoutParams();
                if (params instanceof ViewGroup.MarginLayoutParams) {
                    total += ((ViewGroup.MarginLayoutParams) params).topMargin;
                }
                continue;
            }
            int height = child.getMeasuredHeight();
            if (height <= 0) {
                height = child.getHeight();
            }
            ViewGroup.LayoutParams params = child.getLayoutParams();
            if (params instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                height += margins.topMargin + margins.bottomMargin;
            }
            total += height;
        }
        return total;
    }

    private final class ServerCenterAdapter
            extends RecyclerView.Adapter<ServerCenterAdapter.CenterViewHolder> {
        static final int PAYLOAD_STATUS = 0;

        final Dialog dialog;
        final RecyclerView listView;
        final TextView emptyView;
        final LinearLayout filterBar;
        final TextView subtitleView;
        final List<ServerProfile> visibleProfiles = new ArrayList<>();
        ServerCatalog.Filter filter = ServerCatalog.Filter.ALL;
        String groupName = "";
        String keyword = "";
        ItemTouchHelper touchHelper;
        boolean dragging;
        boolean orderDirty;

        ServerCenterAdapter(
                Dialog dialog,
                RecyclerView listView,
                TextView emptyView,
                LinearLayout filterBar,
                TextView subtitleView) {
            this.dialog = dialog;
            this.listView = listView;
            this.emptyView = emptyView;
            this.filterBar = filterBar;
            this.subtitleView = subtitleView;
        }

        void attachTouchHelper(ItemTouchHelper helper) {
            touchHelper = helper;
        }

        void saveOrderIfDirty() {
            if (orderDirty) {
                orderDirty = false;
                saveProfiles();
            }
        }

        void setQuery(String query) {
            keyword = ServerCatalog.normalizeQuery(query);
            reload();
            scrollTop();
        }

        void setFilter(ServerCatalog.Filter newFilter, String newGroup) {
            filter = newFilter == null ? ServerCatalog.Filter.ALL : newFilter;
            groupName = newGroup == null ? "" : newGroup;
            reload();
            scrollTop();
        }

        void refresh() {
            LinearLayoutManager layoutManager =
                    (LinearLayoutManager) listView.getLayoutManager();
            int first = layoutManager == null
                    ? -1
                    : layoutManager.findFirstVisibleItemPosition();
            int offset = 0;
            if (layoutManager != null && first >= 0) {
                View firstView = layoutManager.findViewByPosition(first);
                if (firstView != null) {
                    offset = firstView.getTop();
                }
            }
            boolean fallback = normalizeFilter();
            reload();
            if (fallback || visibleProfiles.isEmpty()) {
                scrollTop();
            } else {
                restoreScroll(first, offset);
            }
        }

        void refreshStatuses() {
            if (dragging) {
                return;
            }
            if (getItemCount() > 0) {
                notifyItemRangeChanged(0, getItemCount(), PAYLOAD_STATUS);
            }
        }

        private boolean canDrag() {
            return ServerOrder.canDrag(
                    keyword,
                    filter == ServerCatalog.Filter.ALL,
                    visibleProfiles.size());
        }

        private boolean moveRow(int from, int to) {
            if (!canDrag() || !ServerOrder.move(visibleProfiles, from, to)) {
                return false;
            }
            ServerOrder.move(profiles, from, to);
            notifyItemMoved(from, to);
            orderDirty = true;
            return true;
        }

        private void scrollTop() {
            if (listView.getLayoutManager() instanceof LinearLayoutManager) {
                ((LinearLayoutManager) listView.getLayoutManager())
                        .scrollToPositionWithOffset(0, 0);
            }
        }

        private void restoreScroll(int firstPosition, int topOffset) {
            if (firstPosition < 0) {
                scrollTop();
                return;
            }
            listView.post(() -> {
                if (!(listView.getLayoutManager() instanceof LinearLayoutManager)) {
                    return;
                }
                int count = getItemCount();
                if (count <= 0) {
                    return;
                }
                ((LinearLayoutManager) listView.getLayoutManager())
                        .scrollToPositionWithOffset(
                                Math.min(firstPosition, count - 1), topOffset);
            });
        }

        private boolean normalizeFilter() {
            if (filter != ServerCatalog.Filter.ALL
                    && !ServerCatalog.isFilterAvailable(filter, groupName, profiles)) {
                filter = ServerCatalog.Filter.ALL;
                groupName = "";
                return true;
            }
            return false;
        }

        private void reload() {
            normalizeFilter();
            visibleProfiles.clear();
            visibleProfiles.addAll(ServerCatalog.filter(profiles, keyword, filter, groupName));
            notifyDataSetChanged();
            renderFilterChips();
            updateSubtitle();
            updateEmptyState();
        }

        private void renderFilterChips() {
            renderServerFilterChips(filterBar, filter, groupName, this::setFilter);
        }

        private void updateSubtitle() {
            boolean drag = canDrag();
            subtitleView.setText(drag
                    ? getString(R.string.servers_count_drag, profiles.size())
                    : getString(R.string.servers_count, profiles.size()));
        }

        private void updateEmptyState() {
            if (visibleProfiles.isEmpty()) {
                listView.setVisibility(View.GONE);
                int message;
                if (!keyword.isEmpty()) {
                    message = R.string.server_search_empty;
                } else if (filter == ServerCatalog.Filter.FAVORITES) {
                    message = R.string.server_empty_favorites;
                } else if (filter == ServerCatalog.Filter.COMMON) {
                    message = R.string.server_empty_common;
                } else if (filter == ServerCatalog.Filter.RECENT) {
                    message = R.string.server_empty_recent;
                } else {
                    message = R.string.server_empty;
                }
                emptyView.setText(message);
                emptyView.setVisibility(View.VISIBLE);
                return;
            }
            emptyView.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
        }

        @Override
        public CenterViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View row = LayoutInflater.from(MainActivity.this)
                    .inflate(R.layout.item_server_center_row, parent, false);
            return new CenterViewHolder(row);
        }

        @Override
        public void onBindViewHolder(CenterViewHolder holder, int position) {
            holder.bind(visibleProfiles.get(position));
        }

        @Override
        public void onBindViewHolder(
                CenterViewHolder holder, int position, List<Object> payloads) {
            if (payloads.contains(PAYLOAD_STATUS)) {
                bindServerStatus(visibleProfiles.get(position), holder.itemView);
                return;
            }
            super.onBindViewHolder(holder, position, payloads);
        }

        @Override
        public int getItemCount() {
            return visibleProfiles.size();
        }

        final class CenterViewHolder extends RecyclerView.ViewHolder {
            private final TextView nameView;
            private final TextView currentBadge;
            private final TextView urlView;
            private final TextView groupView;
            private final TextView starButton;
            private final TextView editButton;

            CenterViewHolder(View row) {
                super(row);
                nameView = row.findViewById(R.id.centerRowName);
                currentBadge = row.findViewById(R.id.centerRowCurrent);
                urlView = row.findViewById(R.id.centerRowUrl);
                groupView = row.findViewById(R.id.centerRowGroup);
                starButton = row.findViewById(R.id.centerRowStar);
                editButton = row.findViewById(R.id.centerRowEdit);
            }

            void bind(final ServerProfile profile) {
                nameView.setText(profile.name);
                urlView.setText(ServerCatalog.displayUrl(profile.url));
                String groupLabel = TextUtils.join(
                        " · ", ServerGroupStore.normalizeGroups(profile.groups));
                groupView.setText(groupLabel.isEmpty()
                        ? getString(R.string.server_ungrouped)
                        : groupLabel);
                itemView.setBackgroundResource(
                        profile.id.equals(selectedProfileId)
                                ? R.drawable.bg_server_card_current
                                : R.drawable.bg_server_row);
                currentBadge.setVisibility(
                        profile.id.equals(selectedProfileId) ? View.VISIBLE : View.GONE);
                starButton.setText(profile.favorite
                        ? R.string.server_favorite_on
                        : R.string.server_favorite_off);
                starButton.setContentDescription(getString(profile.favorite
                        ? R.string.server_favorite_remove
                        : R.string.server_favorite_add));
                bindServerStatus(profile, itemView);
                itemView.setOnClickListener(view -> {
                    dialog.dismiss();
                    if (!profile.id.equals(selectedProfileId)) {
                        selectServer(profile);
                    }
                });
                itemView.setOnLongClickListener(view -> {
                    if (canDrag() && touchHelper != null) {
                        touchHelper.startDrag(this);
                    } else if (!canDrag()
                            && profiles.size() > 1
                            && (filter != ServerCatalog.Filter.ALL || !keyword.isEmpty())) {
                        Toast.makeText(
                                        MainActivity.this,
                                        R.string.server_drag_filtered_hint,
                                        Toast.LENGTH_SHORT)
                                .show();
                    }
                    return true;
                });
                starButton.setOnClickListener(view -> {
                    profile.favorite = !profile.favorite;
                    saveProfiles();
                    refresh();
                });
                editButton.setOnClickListener(view -> showEditServerDialog(
                        profile, new ServerEditListener() {
                            @Override
                            public void onServerSaved(ServerProfile saved, boolean created) {
                                if (dialog.isShowing()) {
                                    refresh();
                                }
                            }

                            @Override
                            public void onServerDeleted(ServerProfile deleted) {
                                if (dialog.isShowing()) {
                                    refresh();
                                }
                            }
                        }));
            }
        }

        final ItemTouchHelper.Callback dragCallback =
                new ItemTouchHelper.SimpleCallback(
                        ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
                    @Override
                    public int getMovementFlags(
                            RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
                        if (!canDrag()) {
                            return 0;
                        }
                        return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
                    }

                    @Override
                    public boolean isLongPressDragEnabled() {
                        return false;
                    }

                    @Override
                    public boolean onMove(
                            RecyclerView recyclerView,
                            RecyclerView.ViewHolder viewHolder,
                            RecyclerView.ViewHolder target) {
                        int from = viewHolder.getBindingAdapterPosition();
                        int to = target.getBindingAdapterPosition();
                        return from >= 0 && to >= 0 && moveRow(from, to);
                    }

                    @Override
                    public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
                    }

                    @Override
                    public void onSelectedChanged(
                            RecyclerView.ViewHolder viewHolder, int actionState) {
                        super.onSelectedChanged(viewHolder, actionState);
                        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG
                                && viewHolder != null) {
                            dragging = true;
                            viewHolder.itemView.setElevation(dp(6));
                            viewHolder.itemView.setAlpha(0.96f);
                        }
                    }

                    @Override
                    public void clearView(
                            RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
                        super.clearView(recyclerView, viewHolder);
                        viewHolder.itemView.setElevation(0f);
                        viewHolder.itemView.setAlpha(1f);
                        if (dragging) {
                            dragging = false;
                            saveOrderIfDirty();
                        }
                    }
                };
    }

    private interface ServerFilterListener {
        void onFilterSelected(ServerCatalog.Filter filter, String groupName);
    }

    private void renderServerFilterChips(
            LinearLayout bar,
            ServerCatalog.Filter activeFilter,
            String activeGroup,
            ServerFilterListener listener) {
        bar.removeAllViews();
        final ServerCatalog.Filter[] fixedFilters = {
            ServerCatalog.Filter.ALL,
            ServerCatalog.Filter.FAVORITES,
            ServerCatalog.Filter.COMMON,
            ServerCatalog.Filter.RECENT
        };
        final int[] fixedLabels = {
            R.string.server_filter_all,
            R.string.server_filter_favorites,
            R.string.server_filter_common,
            R.string.server_filter_recent
        };
        for (int index = 0; index < fixedFilters.length; index += 1) {
            final ServerCatalog.Filter chipFilter = fixedFilters[index];
            addFilterChip(
                    bar,
                    getString(fixedLabels[index]),
                    activeFilter == chipFilter,
                    () -> listener.onFilterSelected(chipFilter, ""));
        }
        for (String group : ServerCatalog.groups(profiles)) {
            final String label = group;
            addFilterChip(
                    bar,
                    label,
                    activeFilter == ServerCatalog.Filter.GROUP && activeGroup.equals(label),
                    () -> listener.onFilterSelected(ServerCatalog.Filter.GROUP, label));
        }
        if (ServerCatalog.showsUngroupedFilter(profiles)) {
            addFilterChip(
                    bar,
                    getString(R.string.server_ungrouped),
                    activeFilter == ServerCatalog.Filter.UNGROUPED,
                    () -> listener.onFilterSelected(ServerCatalog.Filter.UNGROUPED, ""));
        }
    }

    private void addFilterChip(
            LinearLayout bar, CharSequence label, boolean selected, Runnable onClick) {
        TextView chip = new TextView(this, null, 0, R.style.MagicBoxFilterChip);
        chip.setText(label);
        applyFilterChipStyle(chip, selected);
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(view -> onClick.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(32));
        params.setMarginEnd(dp(8));
        bar.addView(chip, params);
    }

    private final class QuickSwitchAdapter
            extends RecyclerView.Adapter<QuickSwitchAdapter.ServiceViewHolder> {
        final Dialog dialog;
        final RecyclerView listView;
        final TextView emptyView;
        final LinearLayout filterBar;
        final List<ServerProfile> visibleProfiles = new ArrayList<>();
        String keyword = "";
        ServerCatalog.Filter filter = ServerCatalog.Filter.ALL;
        String groupName = "";
        Runnable onContentChanged;

        QuickSwitchAdapter(
                Dialog dialog, RecyclerView listView, TextView emptyView, LinearLayout filterBar) {
            this.dialog = dialog;
            this.listView = listView;
            this.emptyView = emptyView;
            this.filterBar = filterBar;
        }

        void setOnContentChanged(Runnable runnable) {
            onContentChanged = runnable;
        }

        void setQuery(String query) {
            keyword = ServerCatalog.normalizeQuery(query);
            reload();
            scrollTop();
        }

        void setFilter(ServerCatalog.Filter newFilter, String newGroup) {
            filter = newFilter == null ? ServerCatalog.Filter.ALL : newFilter;
            groupName = newGroup == null ? "" : newGroup;
            reload();
            scrollTop();
        }

        ServerProfile firstResult() {
            return visibleProfiles.isEmpty() ? null : visibleProfiles.get(0);
        }

        private void reload() {
            if (filter != ServerCatalog.Filter.ALL
                    && !ServerCatalog.isFilterAvailable(filter, groupName, profiles)) {
                filter = ServerCatalog.Filter.ALL;
                groupName = "";
            }
            visibleProfiles.clear();
            if (keyword.isEmpty()) {
                visibleProfiles.addAll(
                        ServerCatalog.filter(profiles, "", filter, groupName));
            } else {
                // 搜索时收藏在前，再按当前分组筛选
                visibleProfiles.addAll(ServerCatalog.filter(
                        ServerCatalog.quickSearch(profiles, keyword), "", filter, groupName));
            }
            notifyDataSetChanged();
            renderServerFilterChips(filterBar, filter, groupName, this::setFilter);
            updateEmptyState();
            if (onContentChanged != null) {
                onContentChanged.run();
            }
        }

        private void scrollTop() {
            if (!visibleProfiles.isEmpty()) {
                listView.scrollToPosition(0);
            }
        }

        private void updateEmptyState() {
            if (visibleProfiles.isEmpty()) {
                listView.setVisibility(View.GONE);
                int message;
                if (!keyword.isEmpty()) {
                    message = R.string.server_search_empty;
                } else if (filter == ServerCatalog.Filter.FAVORITES) {
                    message = R.string.server_empty_favorites;
                } else if (filter == ServerCatalog.Filter.COMMON) {
                    message = R.string.server_empty_common;
                } else if (filter == ServerCatalog.Filter.RECENT) {
                    message = R.string.server_empty_recent;
                } else {
                    message = R.string.server_empty;
                }
                emptyView.setText(message);
                emptyView.setVisibility(View.VISIBLE);
                return;
            }
            emptyView.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
        }

        private CharSequence highlight(String text, String keyword) {
            String source = text == null ? "" : text;
            if (keyword == null || keyword.isEmpty() || source.isEmpty()) {
                return source;
            }
            SpannableString spanned = new SpannableString(source);
            String lower = source.toLowerCase(Locale.ROOT);
            int from = 0;
            while (true) {
                int index = lower.indexOf(keyword, from);
                if (index < 0) {
                    break;
                }
                spanned.setSpan(
                        new ForegroundColorSpan(resolveThemeColor(R.attr.mbColorAccent)),
                        index,
                        index + keyword.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                from = index + keyword.length();
            }
            return spanned;
        }

        private CharSequence highlightGroups(List<String> groups) {
            SpannableStringBuilder builder = new SpannableStringBuilder();
            if (groups != null) {
                for (String group : groups) {
                    String name = ServerCatalog.cleanGroup(group);
                    if (name.isEmpty()) {
                        continue;
                    }
                    if (builder.length() > 0) {
                        builder.append(" · ");
                    }
                    builder.append(highlight(name, keyword));
                }
            }
            if (builder.length() == 0) {
                return highlight(getString(R.string.server_ungrouped), keyword);
            }
            return builder;
        }

        @Override
        public ServiceViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(MainActivity.this);
            return new ServiceViewHolder(
                    inflater.inflate(R.layout.item_server_switcher_card, parent, false));
        }

        @Override
        public void onBindViewHolder(ServiceViewHolder holder, int position) {
            holder.bind(visibleProfiles.get(position));
        }

        @Override
        public int getItemCount() {
            return visibleProfiles.size();
        }

        final class ServiceViewHolder extends RecyclerView.ViewHolder {
            private final TextView nameView;
            private final TextView groupView;

            ServiceViewHolder(View row) {
                super(row);
                nameView = row.findViewById(R.id.switcherCardName);
                groupView = row.findViewById(R.id.switcherCardGroup);
            }

            void bind(final ServerProfile profile) {
                nameView.setText(highlight(profile.name, keyword));
                groupView.setText(highlightGroups(profile.groups));
                itemView.setBackgroundResource(
                        profile.id.equals(selectedProfileId)
                                ? R.drawable.bg_server_card_current
                                : R.drawable.bg_server_row);
                itemView.setOnClickListener(view -> {
                    if (!profile.id.equals(selectedProfileId)) {
                        dialog.dismiss();
                        selectServer(profile);
                    } else {
                        dialog.dismiss();
                    }
                });
            }
        }
    }

    private void bindServerStatus(ServerProfile profile, View row) {
        TextView keepTag = row.findViewById(R.id.centerRowKeepTag);
        TextView idleTag = row.findViewById(R.id.centerRowIdleTag);
        if (!profile.keepSession) {
            keepTag.setVisibility(View.GONE);
            idleTag.setVisibility(View.GONE);
            return;
        }
        keepTag.setVisibility(View.VISIBLE);
        keepTag.setText(getString(
                R.string.server_status_keep_format,
                formatTimeout(SessionTimeoutPolicy.normalize(profile.keepSessionTimeoutMinutes))));
        if (!profile.id.equals(selectedProfileId)
                && profileWebViews.containsKey(profile.id)
                && idleTracker.isHidden(profile.id)) {
            idleTag.setVisibility(View.VISIBLE);
            idleTag.setText(getString(
                    R.string.server_status_idle_format,
                    formatDuration(Math.max(
                            0L,
                            SystemClock.elapsedRealtime() - idleTracker.hiddenAt(profile.id)))));
        } else {
            idleTag.setVisibility(View.GONE);
        }
    }

    private String formatTimeout(long minutes) {
        if (minutes == SessionTimeoutPolicy.NEVER_MINUTES) {
            return getString(R.string.duration_never);
        }
        String[] options = getResources().getStringArray(R.array.session_timeout_options);
        int index = SessionTimeoutPolicy.indexOf(minutes);
        if (index >= 0 && index < options.length) {
            return options[index];
        }
        return formatDuration(minutes * 60_000L);
    }

    private String formatDuration(long millis) {
        long totalMinutes = Math.max(0L, millis) / 60_000L;
        long days = totalMinutes / (24 * 60);
        long hours = (totalMinutes % (24 * 60)) / 60;
        long minutes = totalMinutes % 60;
        if (days > 0) {
            return hours > 0
                    ? getString(R.string.duration_days_hours, days, hours)
                    : getString(R.string.duration_days, days);
        }
        if (hours > 0) {
            return minutes > 0
                    ? getString(R.string.duration_hours_minutes, hours, minutes)
                    : getString(R.string.duration_hours, hours);
        }
        return getString(R.string.duration_minutes, minutes);
    }

    private interface ServerEditListener {
        void onServerSaved(ServerProfile profile, boolean created);

        void onServerDeleted(ServerProfile profile);
    }

    private static final class ServerGroupTag {
        final String group;
        final TextView view;

        ServerGroupTag(String group, TextView view) {
            this.group = group;
            this.view = view;
        }
    }

    private interface NewGroupListener {
        void onGroupResolved(String group);
    }

    private void showEditServerDialog(final ServerProfile profile) {
        showEditServerDialog(profile, null);
    }

    private void showCurrentServerEditDialog() {
        ServerProfile selected = getSelectedProfile();
        if (selected == null) {
            showSettingsDialog();
        } else {
            showEditServerDialog(selected);
        }
    }

    private void showEditServerDialog(
            final ServerProfile profile, final ServerEditListener listener) {
        final Dialog dialog = createStyledDialog(R.layout.dialog_edit_server);
        TextView title = dialog.findViewById(R.id.editDialogTitle);
        TextView subtitle = dialog.findViewById(R.id.editDialogSubtitle);
        EditText nameInput = dialog.findViewById(R.id.serverNameInput);
        EditText urlInput = dialog.findViewById(R.id.serverUrlInput);
        CheckBox keepSessionCheckbox = dialog.findViewById(R.id.keepSessionCheckbox);
        CheckBox trustSelfSignedCheckbox =
                dialog.findViewById(R.id.trustSelfSignedCheckbox);
        View sessionTimeoutGroup = dialog.findViewById(R.id.sessionTimeoutGroup);
        Spinner sessionTimeoutSpinner = dialog.findViewById(R.id.sessionTimeoutSpinner);
        FlowLayout pageScrollModeList = dialog.findViewById(R.id.pageScrollModeList);
        FlowLayout groupList = dialog.findViewById(R.id.serverGroupList);
        Button deleteButton = dialog.findViewById(R.id.deleteServerButton);
        Button cancelButton = dialog.findViewById(R.id.cancelEditServerButton);
        Button saveButton = dialog.findViewById(R.id.saveServerButton);
        View localWebDataGroup = dialog.findViewById(R.id.localWebDataGroup);
        Button clearServerDataButton = dialog.findViewById(R.id.clearServerDataButton);
        TextView serverLocalDataUnsupported =
                dialog.findViewById(R.id.serverLocalDataUnsupported);
        View advancedSettingsToggle = dialog.findViewById(R.id.advancedSettingsToggle);
        View advancedSettingsContainer = dialog.findViewById(R.id.advancedSettingsContainer);
        View advancedSettingsArrow = dialog.findViewById(R.id.advancedSettingsArrow);

        title.setText(profile == null ? R.string.server_add_title : R.string.server_edit_title);
        if (profile == null) {
            subtitle.setText(R.string.server_add_subtitle);
        } else {
            subtitle.setVisibility(View.GONE);
        }
        if (profile != null) {
            nameInput.setText(profile.name);
            urlInput.setText(profile.url);
            keepSessionCheckbox.setChecked(profile.keepSession);
            trustSelfSignedCheckbox.setChecked(profile.trustSelfSigned);
            deleteButton.setVisibility(View.VISIBLE);
            localWebDataGroup.setVisibility(View.VISIBLE);
            if (supportsMultiProfile()) {
                clearServerDataButton.setVisibility(View.VISIBLE);
                serverLocalDataUnsupported.setVisibility(View.GONE);
                clearServerDataButton.setOnClickListener(
                        view -> showClearServerDataConfirmation(profile));
            } else {
                clearServerDataButton.setVisibility(View.GONE);
                serverLocalDataUnsupported.setVisibility(View.VISIBLE);
            }
        }
        long initialTimeoutMinutes = profile == null
                ? SessionTimeoutPolicy.DEFAULT_MINUTES
                : SessionTimeoutPolicy.normalize(profile.keepSessionTimeoutMinutes);
        ArrayAdapter<CharSequence> timeoutAdapter = ArrayAdapter.createFromResource(
                this, R.array.session_timeout_options, android.R.layout.simple_spinner_item);
        timeoutAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        sessionTimeoutSpinner.setAdapter(timeoutAdapter);
        sessionTimeoutSpinner.setSelection(
                SessionTimeoutPolicy.indexOf(initialTimeoutMinutes), false);
        final int[] selectedPageScrollMode = {
                PageScrollMode.indexOf(
                        profile == null ? PageScrollMode.MODE_DEFAULT : profile.pageScrollMode)
        };
        String[] pageScrollOptions =
                getResources().getStringArray(R.array.page_scroll_options);
        final List<TextView> pageScrollModeTags = new ArrayList<>();
        for (int mode = 0; mode < pageScrollOptions.length; mode += 1) {
            final int tagMode = PageScrollMode.modeAt(mode);
            TextView tagView = new TextView(this, null, 0, R.style.MagicBoxFilterChip);
            tagView.setText(pageScrollOptions[mode]);
            tagView.setGravity(Gravity.CENTER);
            tagView.setSingleLine(false);
            tagView.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            boolean selected = tagMode == selectedPageScrollMode[0];
            tagView.setSelected(selected);
            tagView.setContentDescription(pageScrollOptions[mode]);
            tagView.setClickable(true);
            tagView.setFocusable(true);
            applyFilterChipStyle(tagView, selected);
            tagView.setOnClickListener(view -> {
                selectedPageScrollMode[0] = tagMode;
                for (TextView tag : pageScrollModeTags) {
                    boolean isSelected = tag == view;
                    tag.setSelected(isSelected);
                    applyFilterChipStyle(tag, isSelected);
                }
            });
            pageScrollModeList.addView(tagView);
            pageScrollModeTags.add(tagView);
        }
        updateSessionTimeoutVisibility(keepSessionCheckbox, sessionTimeoutGroup);
        keepSessionCheckbox.setOnCheckedChangeListener(
                (buttonView, isChecked) ->
                        updateSessionTimeoutVisibility(
                                keepSessionCheckbox, sessionTimeoutGroup));
        advancedSettingsToggle.setOnClickListener(view -> {
            boolean expanded =
                    advancedSettingsContainer.getVisibility() == View.VISIBLE;
            advancedSettingsContainer.setVisibility(expanded ? View.GONE : View.VISIBLE);
            advancedSettingsArrow.setRotation(expanded ? 0f : 180f);
            advancedSettingsToggle.setContentDescription(getString(
                    expanded
                            ? R.string.server_advanced_settings_expand
                            : R.string.server_advanced_settings_collapse));
        });

        final List<ServerGroupTag> groupTags = new ArrayList<>();
        ImageButton addGroupButton = createAddGroupButton();
        groupList.addView(addGroupButton);
        for (String group : ServerCatalog.groups(profiles)) {
            boolean selected = profile != null && profile.groups.contains(group);
            addServerGroupTag(groupList, groupTags, group, selected, addGroupButton);
        }
        addGroupButton.setOnClickListener(view -> {
            List<String> currentGroupNames = new ArrayList<>();
            for (ServerGroupTag tag : groupTags) {
                currentGroupNames.add(tag.group);
            }
            showNewGroupDialog(currentGroupNames, group -> {
                ServerGroupTag existing = null;
                for (ServerGroupTag tag : groupTags) {
                    if (tag.group.equalsIgnoreCase(group)) {
                        existing = tag;
                        break;
                    }
                }
                if (existing != null) {
                    setServerGroupTagSelected(existing, true);
                } else {
                    addServerGroupTag(groupList, groupTags, group, true, addGroupButton);
                }
            });
        });

        final ServerProfile[] savedProfile = {null};
        final boolean[] savedCreated = {false};
        cancelButton.setOnClickListener(view -> dialog.dismiss());
        saveButton.setOnClickListener(view -> {
            String name = nameInput.getText().toString().trim();
            String rawUrl = urlInput.getText().toString().trim();
            if (rawUrl.isEmpty()) {
                Toast.makeText(
                        this, R.string.server_url_required, Toast.LENGTH_SHORT).show();
                return;
            }
            String normalized = normalizeUrl(rawUrl);
            if (normalized == null) {
                Toast.makeText(
                        this, R.string.server_url_invalid, Toast.LENGTH_SHORT).show();
                return;
            }
            if (name.isEmpty()) {
                name = displayNameForUrl(normalized);
            }
            boolean keepSession = keepSessionCheckbox.isChecked();
            boolean trustSelfSigned = trustSelfSignedCheckbox.isChecked();
            long keepSessionTimeoutMinutes =
                    SessionTimeoutPolicy.minutesAt(
                            sessionTimeoutSpinner.getSelectedItemPosition());
            int pageScrollMode = selectedPageScrollMode[0];
            List<String> selectedGroups = new ArrayList<>();
            for (ServerGroupTag tag : groupTags) {
                if (tag.view.isSelected()) {
                    selectedGroups.add(tag.group);
                }
            }
            if (profile == null) {
                ServerProfile created =
                        new ServerProfile(
                                createId(),
                                name,
                                normalized,
                                keepSession,
                                keepSessionTimeoutMinutes,
                                pageScrollMode);
                created.trustSelfSigned = trustSelfSigned;
                created.groups.addAll(selectedGroups);
                profiles.add(created);
                showProfile(created, false);
                savedProfile[0] = created;
                savedCreated[0] = true;
            } else {
                boolean urlChanged = !profile.url.equals(normalized);
                boolean modeChanged = profile.pageScrollMode != pageScrollMode;
                profile.name = name;
                profile.url = normalized;
                profile.keepSession = keepSession;
                profile.trustSelfSigned = trustSelfSigned;
                profile.keepSessionTimeoutMinutes = keepSessionTimeoutMinutes;
                profile.pageScrollMode = pageScrollMode;
                profile.groups.clear();
                profile.groups.addAll(selectedGroups);
                if (profile.id.equals(selectedProfileId)) {
                    updateServerSelector();
                    if (urlChanged || modeChanged) {
                        String reloadUrl = urlChanged ? profile.url : currentPageUrl(profile);
                        releaseWebView(profile.id);
                        showProfile(profile, true, reloadUrl);
                    } else {
                        saveProfiles();
                    }
                } else {
                    if (urlChanged || modeChanged || !profile.keepSession) {
                        releaseWebView(profile.id);
                    } else if (profileWebViews.containsKey(profile.id)) {
                        idleTracker.updateTimeout(
                                profile.id, profile.keepSessionTimeoutMinutes);
                        expireIdleSessions();
                    }
                    saveProfiles();
                }
                scheduleNextIdleExpiry(SystemClock.elapsedRealtime());
                savedProfile[0] = profile;
                savedCreated[0] = false;
            }
            dialog.dismiss();
            if (listener != null) {
                listener.onServerSaved(savedProfile[0], savedCreated[0]);
            }
        });
        if (profile != null) {
            deleteButton.setOnClickListener(
                    view -> showDeleteConfirmation(profile, dialog, listener));
        }
        dialog.show();
    }

    private void addServerGroupTag(
            FlowLayout list, List<ServerGroupTag> tags, String group, boolean selected,
            View addButton) {
        TextView tagView = new TextView(this, null, 0, R.style.MagicBoxFilterChip);
        tagView.setText(group);
        tagView.setGravity(Gravity.CENTER);
        tagView.setSingleLine(false);
        tagView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tagView.setSelected(selected);
        tagView.setContentDescription(group);
        tagView.setClickable(true);
        tagView.setFocusable(true);
        applyFilterChipStyle(tagView, selected);
        tagView.setOnClickListener(view -> {
            boolean nextSelected = !view.isSelected();
            view.setSelected(nextSelected);
            applyFilterChipStyle((TextView) view, nextSelected);
        });
        int insertIndex = list.indexOfChild(addButton);
        if (insertIndex < 0) {
            insertIndex = list.getChildCount();
        }
        list.addView(tagView, insertIndex);
        tags.add(new ServerGroupTag(group, tagView));
    }

    private ImageButton createAddGroupButton() {
        ImageButton button = new ImageButton(this);
        button.setImageResource(R.drawable.ic_add);
        button.setImageTintList(ColorStateList.valueOf(
                resolveThemeColor(R.attr.mbColorTextSecondary)));
        button.setBackgroundResource(R.drawable.bg_filter_chip);
        button.setContentDescription(getString(R.string.server_group_new_title));
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int size = Math.round(32 * getResources().getDisplayMetrics().density);
        button.setLayoutParams(new ViewGroup.LayoutParams(size, size));
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        int padding = Math.round(7 * getResources().getDisplayMetrics().density);
        button.setPadding(padding, padding, padding, padding);
        return button;
    }

    private void setServerGroupTagSelected(ServerGroupTag tag, boolean selected) {
        tag.view.setSelected(selected);
        applyFilterChipStyle(tag.view, selected);
    }

    private void applyFilterChipStyle(TextView chip, boolean selected) {
        chip.setBackgroundResource(
                selected ? R.drawable.bg_filter_chip_selected : R.drawable.bg_filter_chip);
        chip.setTextColor(resolveThemeColor(
                selected ? R.attr.mbColorAccent : R.attr.mbColorTextSecondary));
    }

    private void showNewGroupDialog(
            final List<String> existingGroups, final NewGroupListener listener) {
        final Dialog dialog = createStyledDialog(R.layout.dialog_new_group);
        final EditText input = dialog.findViewById(R.id.newGroupNameInput);
        Button cancelButton = dialog.findViewById(R.id.cancelNewGroupButton);
        Button saveButton = dialog.findViewById(R.id.saveNewGroupButton);
        cancelButton.setOnClickListener(view -> dialog.dismiss());
        saveButton.setOnClickListener(view -> {
            String raw = input.getText().toString();
            String trimmed = ServerCatalog.cleanGroup(raw);
            if (trimmed.isEmpty()) {
                dialog.dismiss();
                return;
            }
            String resolved = ServerCatalog.resolveNewGroup(raw, existingGroups);
            if (resolved == null) {
                Toast.makeText(
                        this,
                        ServerCatalog.isReservedGroup(trimmed)
                                ? R.string.server_group_reserved
                                : R.string.server_group_too_long,
                        Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                return;
            }
            dialog.dismiss();
            listener.onGroupResolved(resolved);
        });
        dialog.show();
    }

    private String currentPageUrl(ServerProfile profile) {
        String url = activeWebView != null ? activeWebView.getUrl() : null;
        if (TextUtils.isEmpty(url) || "about:blank".equals(url)) {
            return profile.url;
        }
        return url;
    }

    private void updateSessionTimeoutVisibility(
            CheckBox keepSessionCheckbox, View sessionTimeoutGroup) {
        sessionTimeoutGroup.setVisibility(
                keepSessionCheckbox.isChecked() ? View.VISIBLE : View.GONE);
    }

    private void showJsDialog(
            String url,
            String message,
            String defaultValue,
            boolean showInput,
            boolean showCancelButton,
            final JsDialogCallback callback) {
        final Dialog dialog = createStyledDialog(R.layout.dialog_js_message);
        TextView title = dialog.findViewById(R.id.jsDialogTitle);
        TextView messageView = dialog.findViewById(R.id.jsDialogMessage);
        final EditText input = dialog.findViewById(R.id.jsDialogInput);
        Button cancelButton = dialog.findViewById(R.id.jsDialogCancel);
        Button okButton = dialog.findViewById(R.id.jsDialogOk);
        String host = jsDialogHost(url);
        if (host != null) {
            title.setText(getString(R.string.js_dialog_title_host, host));
        } else {
            title.setText(R.string.js_dialog_title);
        }
        messageView.setText(message != null ? message : "");
        if (showInput) {
            input.setVisibility(View.VISIBLE);
            input.setText(defaultValue != null ? defaultValue : "");
            input.setSelection(input.getText().length());
        } else {
            input.setVisibility(View.GONE);
        }
        cancelButton.setVisibility(showCancelButton ? View.VISIBLE : View.GONE);
        final boolean[] completed = new boolean[] {false};
        cancelButton.setOnClickListener(view -> {
            if (completed[0]) {
                return;
            }
            completed[0] = true;
            dialog.dismiss();
            callback.onCancel();
        });
        okButton.setOnClickListener(view -> {
            if (completed[0]) {
                return;
            }
            completed[0] = true;
            final String value = showInput ? input.getText().toString() : null;
            dialog.dismiss();
            callback.onConfirm(value);
        });
        setOnDialogDismissed(dialog, dismissed -> {
            if (completed[0]) {
                return;
            }
            completed[0] = true;
            callback.onCancel();
        });
        dialog.show();
    }

    private static String jsDialogHost(String url) {
        if (url == null || url.isEmpty()) {
            return null;
        }
        try {
            String host = Uri.parse(url).getHost();
            return host != null && !host.isEmpty() ? host : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private void handleHttpAuthRequest(
            final ServerProfile profile,
            WebView view,
            HttpAuthHandler handler,
            String host,
            String realm) {
        String origin = resolveHttpAuthOrigin(profile, view, host);
        String realmValue = realm == null ? "" : realm;
        String key = HttpAuthCredentialStore.keyOf(origin, realmValue);
        String json = prefs.getString(HttpAuthCredentialStore.PREFS_KEY, "");
        boolean retried = key.equals(pendingHttpAuthKeys.get(profile.id));
        HttpAuthCredentialStore.Credentials saved =
                HttpAuthCredentialStore.get(json, origin, realmValue);
        String prefilledUsername = "";
        boolean passwordError = false;
        if (retried) {
            if (saved != null) {
                json = HttpAuthCredentialStore.remove(json, origin, realmValue);
                prefs.edit().putString(HttpAuthCredentialStore.PREFS_KEY, json).apply();
                prefilledUsername = saved.username != null ? saved.username : "";
            } else {
                String lastUsername = pendingHttpAuthUsernames.get(profile.id);
                prefilledUsername = lastUsername != null ? lastUsername : "";
            }
            passwordError = true;
        } else if (saved != null) {
            String username = saved.username != null ? saved.username : "";
            String password = saved.password != null ? saved.password : "";
            pendingHttpAuthKeys.put(profile.id, key);
            pendingHttpAuthUsernames.put(profile.id, username);
            handler.proceed(username, password);
            return;
        }
        String displayOrigin =
                !origin.isEmpty() ? origin : (host == null ? "" : host);
        pendingHttpAuthRequests.addLast(
                new PendingHttpAuthRequest(
                        profile,
                        handler,
                        origin,
                        displayOrigin,
                        realmValue,
                        key,
                        prefilledUsername,
                        passwordError));
        showNextHttpAuthDialogIfNeeded();
    }

    private static String resolveHttpAuthOrigin(
            ServerProfile profile, WebView view, String host) {
        String pageUrl = view != null ? view.getUrl() : null;
        String origin = HttpAuthCredentialStore.originOf(pageUrl);
        if (!origin.isEmpty()) {
            return origin;
        }
        if (profile != null) {
            origin = HttpAuthCredentialStore.originOf(profile.url);
            if (!origin.isEmpty()) {
                return origin;
            }
        }
        if (TextUtils.isEmpty(host)) {
            return "";
        }
        String scheme = "https";
        if (pageUrl != null) {
            String lower = pageUrl.toLowerCase(Locale.ROOT);
            if (lower.startsWith("http://")) {
                scheme = "http";
            }
        }
        return HttpAuthCredentialStore.originOf(scheme + "://" + host);
    }

    private void showNextHttpAuthDialogIfNeeded() {
        if (activeHttpAuthDialog != null
                || pendingHttpAuthRequests.isEmpty()
                || isFinishing()
                || isDestroyed()) {
            return;
        }
        final PendingHttpAuthRequest request = pendingHttpAuthRequests.removeFirst();
        final Dialog dialog = createStyledDialog(R.layout.dialog_http_auth);
        activeHttpAuthDialog = dialog;
        TextView messageView = dialog.findViewById(R.id.httpAuthMessage);
        EditText usernameInput = dialog.findViewById(R.id.httpAuthUsernameInput);
        EditText passwordInput = dialog.findViewById(R.id.httpAuthPasswordInput);
        CheckBox rememberCheckbox = dialog.findViewById(R.id.httpAuthRememberCheckbox);
        Button cancelButton = dialog.findViewById(R.id.httpAuthCancel);
        Button confirmButton = dialog.findViewById(R.id.httpAuthConfirm);

        StringBuilder message =
                new StringBuilder(
                        getString(R.string.http_auth_message, request.displayOrigin));
        if (!request.realm.isEmpty()) {
            message.append('\n')
                    .append(getString(R.string.http_auth_realm, request.realm));
        }
        if (request.passwordError) {
            message.append('\n').append(getString(R.string.http_auth_retry_error));
        }
        messageView.setText(message);
        usernameInput.setText(request.prefilledUsername);
        usernameInput.setSelection(usernameInput.getText().length());
        passwordInput.setText("");
        rememberCheckbox.setChecked(true);

        final boolean[] completed = {false};
        cancelButton.setOnClickListener(view -> {
            if (completed[0]) {
                return;
            }
            completed[0] = true;
            clearPendingHttpAuthState(request.profile.id);
            request.handler.cancel();
            dialog.dismiss();
        });
        confirmButton.setOnClickListener(view -> {
            if (completed[0]) {
                return;
            }
            completed[0] = true;
            String username = usernameInput.getText().toString();
            String password = passwordInput.getText().toString();
            String json = prefs.getString(HttpAuthCredentialStore.PREFS_KEY, "");
            String updated = rememberCheckbox.isChecked()
                    ? HttpAuthCredentialStore.put(
                            json, request.origin, request.realm, username, password)
                    : HttpAuthCredentialStore.remove(json, request.origin, request.realm);
            prefs.edit().putString(HttpAuthCredentialStore.PREFS_KEY, updated).apply();
            pendingHttpAuthKeys.put(request.profile.id, request.key);
            pendingHttpAuthUsernames.put(request.profile.id, username);
            request.handler.proceed(username, password);
            dialog.dismiss();
        });
        setOnDialogDismissed(dialog, dismissed -> {
            if (!completed[0]) {
                completed[0] = true;
                clearPendingHttpAuthState(request.profile.id);
                request.handler.cancel();
            }
            if (activeHttpAuthDialog == dismissed) {
                activeHttpAuthDialog = null;
            }
            showNextHttpAuthDialogIfNeeded();
        });
        dialog.show();
    }

    private void clearPendingHttpAuthState(String profileId) {
        pendingHttpAuthKeys.remove(profileId);
        pendingHttpAuthUsernames.remove(profileId);
    }

    private void cancelPendingHttpAuth() {
        for (PendingHttpAuthRequest request : pendingHttpAuthRequests) {
            request.handler.cancel();
        }
        pendingHttpAuthRequests.clear();
        pendingHttpAuthKeys.clear();
        pendingHttpAuthUsernames.clear();
    }

    private Dialog createStyledDialog(int layoutRes) {
        final Dialog dialog = createRegisteredDialog(layoutRes);
        Window window = dialog.getWindow();
        if (window != null) {
            WindowManager.LayoutParams params = window.getAttributes();
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            params.width = Math.max(dp(260), Math.min(dp(420), screenWidth - dp(32)));
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            window.setAttributes(params);
        }
        return dialog;
    }

    private Dialog createRegisteredDialog(int layoutRes) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(layoutRes);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.6f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.setOnShowListener(shown -> {
            if (keyPanelController != null) {
                keyPanelController.onModalUiShown();
            }
            if (fullKeyPanelController != null) {
                fullKeyPanelController.onModalUiShown();
            }
        });
        dialog.setOnDismissListener(dismissed -> {
            activeDialogs.remove(dialog);
            refreshKeyPanelAvailability();
        });
        activeDialogs.add(dialog);
        return dialog;
    }

    private Dialog createServerCenterDialog(int layoutRes) {
        final Dialog dialog = createRegisteredDialog(layoutRes);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(
                    new ColorDrawable(resolveThemeColor(R.attr.mbColorSurface)));
            WindowManager.LayoutParams params = window.getAttributes();
            params.width = WindowManager.LayoutParams.MATCH_PARENT;
            params.height = WindowManager.LayoutParams.MATCH_PARENT;
            params.gravity = Gravity.CENTER;
            window.setAttributes(params);
        }
        return dialog;
    }

    private Dialog createQuickSwitcherDialog(int layoutRes) {
        final Dialog dialog = createRegisteredDialog(layoutRes);
        Window window = dialog.getWindow();
        if (window != null) {
            WindowManager.LayoutParams params = window.getAttributes();
            params.width = WindowManager.LayoutParams.MATCH_PARENT;
            params.height = WindowManager.LayoutParams.MATCH_PARENT;
            params.gravity = Gravity.BOTTOM;
            window.setAttributes(params);
            window.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                            | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        return dialog;
    }

    private void showDeleteConfirmation(
            final ServerProfile profile,
            final Dialog editDialog,
            final ServerEditListener listener) {
        final Dialog confirm = createStyledDialog(R.layout.dialog_confirm_delete);
        TextView message = confirm.findViewById(R.id.confirmDeleteMessage);
        Button cancelButton = confirm.findViewById(R.id.cancelDeleteButton);
        Button deleteButton = confirm.findViewById(R.id.confirmDeleteButton);
        message.setText(getString(R.string.server_delete_message, profile.name));
        cancelButton.setOnClickListener(view -> confirm.dismiss());
        deleteButton.setOnClickListener(view -> {
            deleteServer(profile);
            confirm.dismiss();
            editDialog.dismiss();
            if (listener != null) {
                listener.onServerDeleted(profile);
            }
        });
        confirm.show();
    }

    private String normalizeUrl(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "http://" + value;
        }
        Uri uri = Uri.parse(value);
        String host = uri.getHost();
        if (TextUtils.isEmpty(host)) {
            return null;
        }
        return value;
    }

    private String displayNameForUrl(String url) {
        Uri uri = Uri.parse(url);
        String host = uri.getHost();
        return TextUtils.isEmpty(host) ? url : host;
    }

    private String createId() {
        return UUID.randomUUID().toString();
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics()));
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            beginKeyPanelSystemModal();
            requestPermissions(
                    new String[] {Manifest.permission.POST_NOTIFICATIONS},
                    NOTIFICATION_PERMISSION_REQUEST_CODE);
        }
    }

    private void bindAppLockOverlay() {
        appLockOverlay = findViewById(R.id.appLockOverlay);
        if (appLockOverlay == null) {
            return;
        }
        passwordUnlockGroup = findViewById(R.id.passwordUnlockGroup);
        patternUnlockGroup = findViewById(R.id.patternUnlockGroup);
        fingerprintUnlockGroup = findViewById(R.id.fingerprintUnlockGroup);
        lockPasswordInput = findViewById(R.id.lockPasswordInput);
        lockPasswordError = findViewById(R.id.lockPasswordError);
        lockPatternView = findViewById(R.id.lockPatternView);
        lockPatternHint = findViewById(R.id.lockPatternHint);
        unlockFingerprintButton = findViewById(R.id.unlockFingerprintButton);
        lockFingerprintHint = findViewById(R.id.lockFingerprintHint);

        if (lockPasswordInput != null) {
            lockPasswordInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(
                        CharSequence text, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(
                        CharSequence text, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable text) {
                    if (lockPasswordError != null) {
                        lockPasswordError.setVisibility(View.GONE);
                    }
                }
            });
            lockPasswordInput.setOnFocusChangeListener((view, hasFocus) -> {
                if (hasFocus) {
                    cancelFingerprintAuth(true);
                    showLockPasswordKeyboard();
                }
            });
            lockPasswordInput.setOnClickListener(view -> showLockPasswordKeyboard());
            lockPasswordInput.setOnEditorActionListener((view, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    attemptPasswordUnlock();
                    return true;
                }
                return false;
            });
        }
        Button unlockPasswordButton = findViewById(R.id.unlockPasswordButton);
        if (unlockPasswordButton != null) {
            unlockPasswordButton.setOnClickListener(view -> attemptPasswordUnlock());
        }
        if (lockPatternView != null) {
            lockPatternView.setOnPatternListener(new PatternLockView.OnPatternListener() {
            @Override
            public void onPatternStart() {
                cancelFingerprintAuth(true);
                if (lockPatternHint != null) {
                    lockPatternHint.setText(R.string.app_lock_pattern_unlock_hint);
                }
                }

                @Override
                public void onPatternProgress(String pattern) {
                }

                @Override
                public void onPatternComplete(String pattern) {
                    attemptPatternUnlock(pattern);
                }
            });
        }
        if (unlockFingerprintButton != null) {
            unlockFingerprintButton.setOnClickListener(view -> {
                hideKeyboard();
                startLockFingerprintAuth();
            });
        }
        configureLockOverlay();
        appLockOverlay.setVisibility(appLocked ? View.VISIBLE : View.GONE);
        if (appLocked) {
            appLockOverlay.post(this::focusAppLockOverlayWithoutPassword);
        }
    }

    private void configureLockOverlay() {
        if (appLockStore == null) {
            return;
        }
        if (passwordUnlockGroup != null) {
            passwordUnlockGroup.setVisibility(
                    appLockStore.hasPassword() ? View.VISIBLE : View.GONE);
        }
        if (patternUnlockGroup != null) {
            patternUnlockGroup.setVisibility(
                    appLockStore.hasPattern() ? View.VISIBLE : View.GONE);
        }
        if (fingerprintUnlockGroup != null) {
            fingerprintUnlockGroup.setVisibility(
                    appLockStore.isFingerprintEnabled() ? View.VISIBLE : View.GONE);
        }
    }

    private void lockApp() {
        if (appLockStore == null || !appLockStore.hasAnyLockMethod()) {
            return;
        }
        appLocked = true;
        appPausedAt = 0L;
        if (keyPanelController != null) {
            keyPanelController.onModalUiShown();
        }
        if (fullKeyPanelController != null) {
            fullKeyPanelController.onModalUiShown();
        }
        ensureSystemImeAvailableForLock();
        cancelFingerprintAuth(false);
        clearLockOverlay();
        configureLockOverlay();
        if (appLockOverlay != null) {
            appLockOverlay.setVisibility(View.VISIBLE);
        }
        focusAppLockOverlayWithoutPassword();
        if (appLockOverlay != null) {
            appLockOverlay.post(() -> {
                if (!appLocked) {
                    return;
                }
                focusAppLockOverlayWithoutPassword();
                startLockFingerprintIfNeeded();
            });
        }
    }

    /**
     * 应用锁必须使用系统输入法。全键盘打开时会屏蔽系统输入法，
     * 锁屏出现前要确保屏蔽标记已清除，否则点击密码框无法弹出系统键盘。
     */
    private void ensureSystemImeAvailableForLock() {
        Window window = getWindow();
        boolean windowSuppressed = window != null
                && (window.getAttributes().flags
                        & WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM) != 0;
        if (fullKeyPanelImeSuppressed || windowSuppressed) {
            setFullKeyPanelImeSuppressed(false);
        }
    }

    /**
     * 锁屏显示或重新布局后让遮罩层持有焦点，保证密码框默认不聚焦、不弹出输入法。
     */
    private void focusAppLockOverlayWithoutPassword() {
        if (!appLocked) {
            return;
        }
        hideKeyboard();
        if (lockPasswordInput != null) {
            lockPasswordInput.clearFocus();
        }
        if (appLockOverlay != null) {
            appLockOverlay.requestFocus();
        }
    }

    /**
     * 点击密码框后显式弹出系统输入法。输入框保持 textPassword 类型：
     * 系统提供安全键盘时会自动切换为安全键盘；没有时由系统输入法提供字符数字密码键盘。
     */
    private void showLockPasswordKeyboard() {
        if (!appLocked || lockPasswordInput == null) {
            return;
        }
        ensureSystemImeAvailableForLock();
        lockPasswordInput.requestFocus();
        lockPasswordInput.post(() -> {
            if (!appLocked
                    || lockPasswordInput == null
                    || !lockPasswordInput.hasFocus()) {
                return;
            }
            InputMethodManager inputMethodManager =
                    (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (inputMethodManager != null) {
                inputMethodManager.showSoftInput(
                        lockPasswordInput, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void unlockApp() {
        appLocked = false;
        appPausedAt = 0L;
        cancelFingerprintAuth(false);
        if (appLockOverlay != null) {
            appLockOverlay.setVisibility(View.GONE);
        }
        clearLockOverlay();
        hideKeyboard();
        refreshKeyPanelAvailability();
    }

    private void lockIfPausedTooLong() {
        if (appPausedAt == 0L) {
            return;
        }
        long elapsed = SystemClock.elapsedRealtime() - appPausedAt;
        appPausedAt = 0L;
        long graceMs = appLockStore == null
                ? AppLockGracePolicy.toMillis(AppLockGracePolicy.DEFAULT_SECONDS)
                : AppLockGracePolicy.toMillis(appLockStore.getBackgroundGraceSeconds());
        if (elapsed < graceMs) {
            return;
        }
        if (appLockStore != null && appLockStore.hasAnyLockMethod()) {
            lockApp();
        }
    }

    private void clearLockOverlay() {
        if (lockPasswordInput != null) {
            lockPasswordInput.setText("");
        }
        if (lockPasswordError != null) {
            lockPasswordError.setVisibility(View.GONE);
        }
        if (lockPatternView != null) {
            lockPatternView.clearPattern();
        }
        if (lockPatternHint != null) {
            lockPatternHint.setText(R.string.app_lock_pattern_unlock_hint);
        }
        if (unlockFingerprintButton != null) {
            unlockFingerprintButton.setEnabled(true);
            unlockFingerprintButton.setText(R.string.app_lock_unlock_fingerprint);
        }
        if (lockFingerprintHint != null) {
            lockFingerprintHint.setText(R.string.app_lock_fingerprint_scan);
        }
    }

    private void attemptPasswordUnlock() {
        if (appLockStore == null
                || lockPasswordInput == null
                || !appLockStore.hasPassword()) {
            return;
        }
        if (appLockStore.verifyPassword(lockPasswordInput.getText().toString())) {
            unlockApp();
            return;
        }
        lockPasswordInput.setText("");
        if (lockPasswordError != null) {
            lockPasswordError.setVisibility(View.VISIBLE);
        }
        showLockPasswordKeyboard();
    }

    private void attemptPatternUnlock(String pattern) {
        if (appLockStore == null
                || lockPatternView == null
                || !appLockStore.hasPattern()) {
            return;
        }
        if (appLockStore.verifyPattern(pattern)) {
            unlockApp();
        } else {
            if (lockPatternHint != null) {
                lockPatternHint.setText(R.string.app_lock_pattern_wrong);
            }
            lockPatternView.clearPattern();
        }
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused == null) {
            return;
        }
        InputMethodManager inputMethodManager =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (inputMethodManager != null) {
            inputMethodManager.hideSoftInputFromWindow(
                    focused.getWindowToken(), 0);
        }
        focused.clearFocus();
    }

    private void setLockFingerprintBusy(boolean busy) {
        if (unlockFingerprintButton == null) {
            return;
        }
        unlockFingerprintButton.setEnabled(!busy);
        unlockFingerprintButton.setText(
                busy
                        ? R.string.app_lock_unlock_fingerprint_busy
                        : R.string.app_lock_unlock_fingerprint);
    }

    private void startLockFingerprintIfNeeded() {
        if (!appLocked
                || appLockStore == null
                || !appLockStore.isFingerprintEnabled()
                || fingerprintInFlight) {
            return;
        }
        if (lockPasswordInput != null && lockPasswordInput.hasFocus()) {
            return;
        }
        int availability = fingerprintAvailability();
        if (availability != FINGERPRINT_OK) {
            if (lockFingerprintHint != null) {
                lockFingerprintHint.setText(
                        availability == FINGERPRINT_NOT_ENROLLED
                                ? R.string.app_lock_fingerprint_not_enrolled
                                : R.string.app_lock_fingerprint_unavailable);
            }
            setLockFingerprintBusy(false);
            return;
        }
        startLockFingerprintAuth();
    }

    private void startLockFingerprintAuth() {
        if (!appLocked
                || appLockStore == null
                || !appLockStore.isFingerprintEnabled()
                || fingerprintInFlight) {
            return;
        }
        setLockFingerprintBusy(true);
        if (lockFingerprintHint != null) {
            lockFingerprintHint.setText(R.string.app_lock_fingerprint_scan);
        }
        startFingerprintAuth(new FingerprintAuthCallback() {
            @Override
            public void onSucceeded() {
                unlockApp();
            }

            @Override
            public void onFailed(boolean fatal, CharSequence message) {
                if (fatal) {
                    setLockFingerprintBusy(false);
                }
                if (lockFingerprintHint != null) {
                    lockFingerprintHint.setText(message);
                }
            }

            @Override
            public void onCanceled() {
                setLockFingerprintBusy(false);
                if (lockFingerprintHint != null) {
                    lockFingerprintHint.setText(R.string.app_lock_fingerprint_scan);
                }
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void startFingerprintAuth(FingerprintAuthCallback callback) {
        cancelFingerprintAuthInternal();
        FingerprintManager manager = getSystemService(FingerprintManager.class);
        if (manager == null) {
            callback.onFailed(
                    true, getString(R.string.app_lock_fingerprint_unavailable));
            return;
        }
        final int generation = fingerprintGeneration;
        fingerprintCallback = callback;
        fingerprintInFlight = true;
        fingerprintCancellationSignal = new CancellationSignal();
        try {
            manager.authenticate(
                    null,
                    fingerprintCancellationSignal,
                    0,
                    new FingerprintManager.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                FingerprintManager.AuthenticationResult result) {
                            if (generation != fingerprintGeneration) {
                                return;
                            }
                            fingerprintInFlight = false;
                            fingerprintCallback = null;
                            fingerprintCancellationSignal = null;
                            callback.onSucceeded();
                        }

                        @Override
                        public void onAuthenticationFailed() {
                            if (generation != fingerprintGeneration) {
                                return;
                            }
                            callback.onFailed(
                                    false,
                                    getString(R.string.app_lock_fingerprint_not_recognized));
                        }

                        @Override
                        public void onAuthenticationError(
                                int errorCode, CharSequence errString) {
                            if (generation != fingerprintGeneration) {
                                return;
                            }
                            fingerprintInFlight = false;
                            fingerprintCallback = null;
                            fingerprintCancellationSignal = null;
                            if (errorCode == FingerprintManager.FINGERPRINT_ERROR_CANCELED) {
                                callback.onCanceled();
                            } else {
                                callback.onFailed(
                                        true,
                                        fingerprintErrorMessage(errorCode, errString));
                            }
                        }
                    },
                    fingerprintHandler);
        } catch (RuntimeException error) {
            fingerprintInFlight = false;
            fingerprintCallback = null;
            fingerprintCancellationSignal = null;
            callback.onFailed(
                    true, getString(R.string.app_lock_fingerprint_unavailable));
        }
    }

    private void cancelFingerprintAuth(boolean notify) {
        FingerprintAuthCallback callback = fingerprintCallback;
        boolean shouldNotify = notify && fingerprintInFlight && callback != null;
        cancelFingerprintAuthInternal();
        if (shouldNotify) {
            callback.onCanceled();
        }
    }

    private void cancelFingerprintAuthInternal() {
        fingerprintGeneration += 1;
        CancellationSignal signal = fingerprintCancellationSignal;
        fingerprintCallback = null;
        fingerprintInFlight = false;
        fingerprintCancellationSignal = null;
        if (signal != null) {
            signal.cancel();
        }
    }

    @SuppressWarnings("deprecation")
    private int fingerprintAvailability() {
        FingerprintManager manager = getSystemService(FingerprintManager.class);
        if (manager == null) {
            return FINGERPRINT_UNAVAILABLE;
        }
        try {
            if (!manager.isHardwareDetected()) {
                return FINGERPRINT_UNAVAILABLE;
            }
            if (!manager.hasEnrolledFingerprints()) {
                return FINGERPRINT_NOT_ENROLLED;
            }
            return FINGERPRINT_OK;
        } catch (SecurityException error) {
            return FINGERPRINT_UNAVAILABLE;
        }
    }

    @SuppressWarnings("deprecation")
    private CharSequence fingerprintErrorMessage(int errorCode, CharSequence errString) {
        if (errorCode == FingerprintManager.FINGERPRINT_ERROR_LOCKOUT
                || errorCode == FingerprintManager.FINGERPRINT_ERROR_LOCKOUT_PERMANENT) {
            return getString(R.string.app_lock_fingerprint_locked);
        }
        if (errorCode == FingerprintManager.FINGERPRINT_ERROR_TIMEOUT) {
            return getString(R.string.app_lock_fingerprint_timeout);
        }
        if (errorCode == FingerprintManager.FINGERPRINT_ERROR_HW_UNAVAILABLE) {
            return getString(R.string.app_lock_fingerprint_unavailable);
        }
        return TextUtils.isEmpty(errString)
                ? getString(R.string.app_lock_fingerprint_error)
                : errString;
    }

    private void showSettingsDialog() {
        final Dialog dialog = createStyledDialog(R.layout.dialog_settings);
        final Switch passwordSwitch = dialog.findViewById(R.id.passwordSwitch);
        final Switch patternSwitch = dialog.findViewById(R.id.patternSwitch);
        final Switch fingerprintSwitch = dialog.findViewById(R.id.fingerprintSwitch);
        final Switch fullKeyboardSwitch = dialog.findViewById(R.id.fullKeyboardSwitch);
        final Switch functionKeyboardSwitch =
                dialog.findViewById(R.id.functionKeyboardSwitch);
        final Spinner backgroundGraceSpinner =
                dialog.findViewById(R.id.backgroundGraceSpinner);
        Button keyboardSettingsButton = dialog.findViewById(R.id.keyboardSettingsButton);
        Button backupRestoreButton = dialog.findViewById(R.id.backupRestoreButton);
        Button closeButton = dialog.findViewById(R.id.closeSettingsButton);
        TextView versionText = dialog.findViewById(R.id.versionText);
        final boolean[] syncing = {false};
        final boolean[] keyboardSyncing = {false};

        setSwitchChecked(passwordSwitch, appLockStore.hasPassword(), syncing);
        setSwitchChecked(patternSwitch, appLockStore.hasPattern(), syncing);
        setSwitchChecked(
                fingerprintSwitch, appLockStore.isFingerprintEnabled(), syncing);
        setSwitchChecked(
                fullKeyboardSwitch,
                keyPanelSettingsStore.isFullKeyboardEnabled(),
                keyboardSyncing);
        setSwitchChecked(
                functionKeyboardSwitch,
                keyPanelSettingsStore.isFunctionKeyboardEnabled(),
                keyboardSyncing);
        fullKeyboardSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (keyboardSyncing[0]) {
                return;
            }
            keyPanelSettingsStore.setFullKeyboardEnabled(isChecked);
            refreshKeyPanelAvailability();
        });
        functionKeyboardSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (keyboardSyncing[0]) {
                return;
            }
            keyPanelSettingsStore.setFunctionKeyboardEnabled(isChecked);
            refreshKeyPanelAvailability();
        });
        ArrayAdapter<CharSequence> graceAdapter = ArrayAdapter.createFromResource(
                this, R.array.app_lock_grace_options, android.R.layout.simple_spinner_item);
        graceAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        backgroundGraceSpinner.setAdapter(graceAdapter);
        backgroundGraceSpinner.setSelection(
                AppLockGracePolicy.indexOf(appLockStore.getBackgroundGraceSeconds()), false);
        backgroundGraceSpinner.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(
                            AdapterView<?> parent, View view, int position, long id) {
                        appLockStore.setBackgroundGraceSeconds(
                                AppLockGracePolicy.secondsAt(position));
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                });

        final Runnable revertPassword =
                () -> setSwitchChecked(passwordSwitch, false, syncing);
        final Runnable revertPattern =
                () -> setSwitchChecked(patternSwitch, false, syncing);
        final Runnable revertFingerprint =
                () -> setSwitchChecked(fingerprintSwitch, false, syncing);

        passwordSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncing[0]) {
                return;
            }
            if (isChecked) {
                showPasswordSetupDialog(revertPassword);
                return;
            }
            if (appLockStore.isFingerprintEnabled() && !appLockStore.hasPattern()) {
                Toast.makeText(
                                this,
                                R.string.app_lock_fingerprint_backup_keep,
                                Toast.LENGTH_LONG)
                        .show();
                revertPassword.run();
                return;
            }
            appLockStore.clearPassword();
            Toast.makeText(
                            this, R.string.app_lock_password_disabled, Toast.LENGTH_SHORT)
                    .show();
        });

        patternSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncing[0]) {
                return;
            }
            if (isChecked) {
                showPatternSetupDialog(revertPattern);
                return;
            }
            if (appLockStore.isFingerprintEnabled() && !appLockStore.hasPassword()) {
                Toast.makeText(
                                this,
                                R.string.app_lock_fingerprint_backup_keep,
                                Toast.LENGTH_LONG)
                        .show();
                revertPattern.run();
                return;
            }
            appLockStore.clearPattern();
            Toast.makeText(
                            this, R.string.app_lock_pattern_disabled, Toast.LENGTH_SHORT)
                    .show();
        });

        fingerprintSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncing[0]) {
                return;
            }
            if (!isChecked) {
                appLockStore.setFingerprintEnabled(false);
                Toast.makeText(
                                this,
                                R.string.app_lock_fingerprint_disabled,
                                Toast.LENGTH_SHORT)
                        .show();
                return;
            }
            if (!appLockStore.hasBackupLockMethod()) {
                Toast.makeText(
                                this,
                                R.string.app_lock_fingerprint_backup_required,
                                Toast.LENGTH_LONG)
                        .show();
                revertFingerprint.run();
                return;
            }
            int availability = fingerprintAvailability();
            if (availability != FINGERPRINT_OK) {
                Toast.makeText(
                                this,
                                availability == FINGERPRINT_NOT_ENROLLED
                                        ? R.string.app_lock_fingerprint_not_enrolled
                                        : R.string.app_lock_fingerprint_unavailable,
                                Toast.LENGTH_LONG)
                        .show();
                revertFingerprint.run();
                return;
            }
            showFingerprintSetupDialog(revertFingerprint);
        });

        keyboardSettingsButton.setOnClickListener(view -> showKeyboardSettingsDialog());
        backupRestoreButton.setOnClickListener(view -> showBackupRestoreDialog());
        closeButton.setOnClickListener(view -> dialog.dismiss());
        String versionLabel = appVersionLabel();
        if (versionLabel.isEmpty()) {
            versionText.setVisibility(View.GONE);
        } else {
            versionText.setVisibility(View.VISIBLE);
            versionText.setText(versionLabel);
        }
        dialog.show();
    }

    private String appVersionLabel() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode()
                    : info.versionCode;
            return getString(R.string.settings_version_format, info.versionName, versionCode);
        } catch (PackageManager.NameNotFoundException error) {
            return "";
        }
    }

    private void showBackupRestoreDialog() {
        final Dialog dialog = createStyledDialog(R.layout.dialog_backup_restore);
        Button exportButton = dialog.findViewById(R.id.backupExportButton);
        Button importButton = dialog.findViewById(R.id.backupRestoreImportButton);
        Button closeButton = dialog.findViewById(R.id.closeBackupRestoreButton);
        exportButton.setOnClickListener(view -> {
            dialog.dismiss();
            startExportBackup();
        });
        importButton.setOnClickListener(view -> {
            dialog.dismiss();
            startRestoreBackup();
        });
        closeButton.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
    }

    private String backupFileName() {
        return BackupConfig.suggestedFileName(System.currentTimeMillis());
    }

    private void startExportBackup() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, backupFileName());
        beginKeyPanelSystemModal();
        try {
            startActivityForResult(intent, BACKUP_EXPORT_REQUEST_CODE);
        } catch (RuntimeException e) {
            endKeyPanelSystemModal();
            Toast.makeText(this, R.string.backup_export_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void startRestoreBackup() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        beginKeyPanelSystemModal();
        try {
            startActivityForResult(intent, BACKUP_IMPORT_REQUEST_CODE);
        } catch (RuntimeException e) {
            endKeyPanelSystemModal();
            Toast.makeText(this, R.string.backup_restore_read_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void handleBackupExport(Uri uri) {
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) {
                throw new IOException("output stream unavailable");
            }
            byte[] bytes = BackupConfig.createBackup(
                            prefs.getAll(), System.currentTimeMillis())
                    .getBytes(StandardCharsets.UTF_8);
            out.write(bytes);
            Toast.makeText(this, R.string.backup_export_success, Toast.LENGTH_SHORT).show();
        } catch (IOException | IllegalArgumentException | SecurityException e) {
            Toast.makeText(this, R.string.backup_export_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void handleBackupImport(Uri uri) {
        final Map<String, Object> values;
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) {
                throw new IOException("input stream unavailable");
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int total = 0;
            while (total <= BackupConfig.MAX_BYTES) {
                int wanted = Math.min(buffer.length, BackupConfig.MAX_BYTES + 1 - total);
                int read = input.read(buffer, 0, wanted);
                if (read == -1) {
                    break;
                }
                output.write(buffer, 0, read);
                total += read;
            }
            if (total > BackupConfig.MAX_BYTES) {
                throw new IllegalArgumentException("backup is too large");
            }
            values = BackupConfig.parseBackup(
                    new String(output.toByteArray(), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, R.string.backup_restore_invalid, Toast.LENGTH_SHORT).show();
            return;
        } catch (IOException | SecurityException e) {
            Toast.makeText(this, R.string.backup_restore_read_failed, Toast.LENGTH_SHORT).show();
            return;
        }

        final Dialog confirm = createStyledDialog(R.layout.dialog_confirm_delete);
        TextView title = confirm.findViewById(R.id.confirmDeleteTitle);
        TextView message = confirm.findViewById(R.id.confirmDeleteMessage);
        Button cancelButton = confirm.findViewById(R.id.cancelDeleteButton);
        Button restoreButton = confirm.findViewById(R.id.confirmDeleteButton);
        title.setText(R.string.backup_restore_title);
        message.setText(R.string.backup_restore_confirm);
        cancelButton.setText(R.string.server_cancel);
        restoreButton.setText(R.string.backup_restore_confirm_button);
        cancelButton.setOnClickListener(view -> confirm.dismiss());
        restoreButton.setOnClickListener(view -> {
            applyBackup(values);
            confirm.dismiss();
            Toast.makeText(this, R.string.backup_restore_success, Toast.LENGTH_SHORT).show();
        });
        confirm.show();
    }

    private void applyBackup(Map<String, Object> values) {
        boolean darkBefore = appliedDarkTheme;
        for (String profileId : new ArrayList<>(profileWebViews.keySet())) {
            releaseWebView(profileId);
        }
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : BackupConfig.whitelistKeys()) {
            editor.remove(key);
        }
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            if (!BackupConfig.whitelistKeys().contains(entry.getKey())) {
                continue;
            }
            Object value = entry.getValue();
            if (value instanceof String) {
                editor.putString(entry.getKey(), (String) value);
            } else if (value instanceof Integer) {
                editor.putInt(entry.getKey(), (Integer) value);
            }
        }
        editor.apply();
        selectedProfileId = "";
        boolean profilesLoaded = loadServerProfiles();
        if (profilesLoaded) {
            cleanupOrphanProfiles();
        }
        updateServerSelector();
        if (isDarkForMode(getThemeMode()) != darkBefore) {
            applyThemeInPlace();
        } else {
            applyKeyPanelSettings();
            refreshKeyPanelAvailability();
        }
        ServerProfile selected = getSelectedProfile();
        if (selected != null) {
            showProfile(selected, true);
        } else {
            activeWebView = null;
            resetPageLoading();
            updateServerSelector();
            refreshKeyPanelAvailability();
        }
        scheduleNextIdleExpiry(SystemClock.elapsedRealtime());
    }

    private void showKeyboardSettingsDialog() {
        final Dialog dialog = createStyledDialog(R.layout.dialog_keyboard_settings);
        final SeekBar opacitySeekBar = dialog.findViewById(R.id.keyboardOpacitySeekBar);
        final TextView opacityValue = dialog.findViewById(R.id.keyboardOpacityValue);
        KeyPanelSettings settings = keyPanelSettingsStore.load();

        opacitySeekBar.setMax(KeyPanelSettings.MAX_OPACITY);
        opacitySeekBar.setProgress(settings.opacity());
        opacityValue.setText(getString(R.string.keyboard_opacity_value, settings.opacity()));
        opacitySeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                keyPanelSettingsStore.setOpacity(progress);
                opacityValue.setText(getString(R.string.keyboard_opacity_value, progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        bindKeyboardGroup(
                dialog,
                KeyPanelCatalog.GROUP_FUNCTION,
                R.id.keyboardGroupFunction,
                R.string.keyboard_group_function);
        bindKeyboardGroup(
                dialog,
                KeyPanelCatalog.GROUP_SYMBOL,
                R.id.keyboardGroupSymbols,
                R.string.keyboard_group_symbols);
        bindKeyboardGroup(
                dialog,
                KeyPanelCatalog.GROUP_FUNCTION_KEYS,
                R.id.keyboardGroupFkeys,
                R.string.keyboard_group_fkeys);

        Button backButton = dialog.findViewById(R.id.keyboardSettingsBackButton);
        backButton.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
    }

    private void bindKeyboardGroup(
            Dialog dialog, int group, int groupRootId, int titleRes) {
        final View groupRoot = dialog.findViewById(groupRootId);
        TextView title = groupRoot.findViewById(R.id.keyboardGroupTitle);
        title.setText(titleRes);
        refreshKeyboardGroup(groupRoot, group);

        groupRoot.findViewById(R.id.keyboardColumnsMinus).setOnClickListener(view -> {
            keyPanelSettingsStore.setColumns(
                    group, keyPanelSettingsStore.load().columns(group) - 1);
            refreshKeyboardGroup(groupRoot, group);
        });
        groupRoot.findViewById(R.id.keyboardColumnsPlus).setOnClickListener(view -> {
            keyPanelSettingsStore.setColumns(
                    group, keyPanelSettingsStore.load().columns(group) + 1);
            refreshKeyboardGroup(groupRoot, group);
        });
        groupRoot.findViewById(R.id.keyboardRowsMinus).setOnClickListener(view -> {
            keyPanelSettingsStore.setRows(
                    group, keyPanelSettingsStore.load().rows(group) - 1);
            refreshKeyboardGroup(groupRoot, group);
        });
        groupRoot.findViewById(R.id.keyboardRowsPlus).setOnClickListener(view -> {
            keyPanelSettingsStore.setRows(
                    group, keyPanelSettingsStore.load().rows(group) + 1);
            refreshKeyboardGroup(groupRoot, group);
        });
        groupRoot.findViewById(R.id.keyboardReorderButton).setOnClickListener(
                view -> showKeyReorderDialog(group, getString(titleRes)));
    }

    private void refreshKeyboardGroup(View groupRoot, int group) {
        KeyPanelSettings settings = keyPanelSettingsStore.load();
        int columns = settings.columns(group);
        int rows = settings.rows(group);

        TextView columnsValue = groupRoot.findViewById(R.id.keyboardColumnsValue);
        columnsValue.setText(String.valueOf(columns));
        TextView rowsValue = groupRoot.findViewById(R.id.keyboardRowsValue);
        rowsValue.setText(String.valueOf(rows));

        groupRoot.findViewById(R.id.keyboardColumnsMinus)
                .setEnabled(columns > KeyPanelSettings.MIN_COLUMNS);
        groupRoot.findViewById(R.id.keyboardColumnsPlus)
                .setEnabled(columns < KeyPanelSettings.MAX_COLUMNS);
        groupRoot.findViewById(R.id.keyboardRowsMinus)
                .setEnabled(rows > KeyPanelSettings.MIN_ROWS);
        groupRoot.findViewById(R.id.keyboardRowsPlus)
                .setEnabled(rows < KeyPanelSettings.MAX_ROWS);
    }

    private void showKeyReorderDialog(int group, String groupTitle) {
        final Dialog dialog = createStyledDialog(R.layout.dialog_keyboard_reorder);
        TextView title = dialog.findViewById(R.id.keyboardReorderTitle);
        title.setText(getString(R.string.keyboard_reorder_title, groupTitle));
        Window window = dialog.getWindow();
        if (window != null) {
            WindowManager.LayoutParams params = window.getAttributes();
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            params.width = Math.max(dp(260), Math.min(dp(560), screenWidth - dp(16)));
            window.setAttributes(params);
        }

        final KeyPanelSettings settings = keyPanelSettingsStore.load();
        RecyclerView list = dialog.findViewById(R.id.keyboardReorderList);
        List<KeyPanelCatalog.Key> keys = new ArrayList<>();
        for (String id : settings.order(group)) {
            KeyPanelCatalog.Key key = KeyPanelCatalog.findById(id);
            if (key != null) {
                keys.add(key);
            }
        }
        final KeyReorderAdapter adapter = new KeyReorderAdapter(
                keys, group, keyPanelSettingsStore,
                resolveThemeColor(R.attr.mbColorTextPrimary));
        list.setLayoutManager(new GridLayoutManager(this, settings.columns(group)));
        list.setAdapter(adapter);
        final ItemTouchHelper touchHelper = new ItemTouchHelper(adapter.dragCallback);
        touchHelper.attachToRecyclerView(list);
        setOnDialogDismissed(dialog, dismissed -> touchHelper.attachToRecyclerView(null));

        Button backButton = dialog.findViewById(R.id.keyboardReorderBackButton);
        backButton.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
    }

    private static final class KeyReorderAdapter
            extends RecyclerView.Adapter<KeyReorderAdapter.KeyViewHolder> {
        private final List<KeyPanelCatalog.Key> keys;
        private final int group;
        private final KeyPanelSettingsStore settingsStore;
        private final int iconTint;

        KeyReorderAdapter(
                List<KeyPanelCatalog.Key> keys,
                int group,
                KeyPanelSettingsStore settingsStore,
                int iconTint) {
            this.keys = keys;
            this.group = group;
            this.settingsStore = settingsStore;
            this.iconTint = iconTint;
        }

        @Override
        public int getItemViewType(int position) {
            return KeyPanelOverlay.keyIconResId(keys.get(position).id) != 0 ? 1 : 0;
        }

        @Override
        public KeyViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            int layout = viewType == 1
                    ? R.layout.item_keyboard_reorder_icon
                    : R.layout.item_keyboard_reorder;
            View row = LayoutInflater.from(parent.getContext())
                    .inflate(layout, parent, false);
            return new KeyViewHolder(row);
        }

        @Override
        public void onBindViewHolder(KeyViewHolder holder, int position) {
            KeyPanelCatalog.Key key = keys.get(position);
            int iconResId = KeyPanelOverlay.keyIconResId(key.id);
            if (iconResId != 0) {
                holder.icon.setImageResource(iconResId);
                holder.icon.setImageTintList(ColorStateList.valueOf(iconTint));
            } else {
                holder.label.setText(KeyPanelOverlay.displayLabel(key));
            }
        }

        @Override
        public int getItemCount() {
            return keys.size();
        }

        private boolean move(int from, int to) {
            if (from < 0 || to < 0 || from >= keys.size() || to >= keys.size()) {
                return false;
            }
            if (from == to) {
                return true;
            }
            keys.add(to, keys.remove(from));
            notifyItemMoved(from, to);
            List<String> ids = new ArrayList<>(keys.size());
            for (KeyPanelCatalog.Key key : keys) {
                ids.add(key.id);
            }
            settingsStore.setOrder(group, ids);
            return true;
        }

        private static final class KeyViewHolder extends RecyclerView.ViewHolder {
            private final TextView label;
            private final ImageView icon;

            KeyViewHolder(View row) {
                super(row);
                label = row.findViewById(R.id.keyboardReorderLabel);
                icon = row.findViewById(R.id.keyboardReorderIcon);
            }
        }

        final ItemTouchHelper.SimpleCallback dragCallback =
                new ItemTouchHelper.SimpleCallback(
                        ItemTouchHelper.UP | ItemTouchHelper.DOWN
                                | ItemTouchHelper.START | ItemTouchHelper.END, 0) {
                    @Override
                    public boolean isLongPressDragEnabled() {
                        return true;
                    }

                    @Override
                    public boolean onMove(
                            RecyclerView recyclerView,
                            RecyclerView.ViewHolder viewHolder,
                            RecyclerView.ViewHolder target) {
                        int from = viewHolder.getBindingAdapterPosition();
                        int to = target.getBindingAdapterPosition();
                        return move(from, to);
                    }

                    @Override
                    public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
                    }

                    @Override
                    public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
                        if (viewHolder != null
                                && actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                            viewHolder.itemView.setSelected(true);
                        }
                        super.onSelectedChanged(viewHolder, actionState);
                    }

                    @Override
                    public void clearView(RecyclerView recyclerView,
                            RecyclerView.ViewHolder viewHolder) {
                        super.clearView(recyclerView, viewHolder);
                        viewHolder.itemView.setSelected(false);
                    }
                };
    }

    private void showPasswordSetupDialog(Runnable revert) {
        final Dialog dialog = createStyledDialog(R.layout.dialog_set_password);
        final EditText newPassword = dialog.findViewById(R.id.newPasswordInput);
        final EditText confirmPassword = dialog.findViewById(R.id.confirmPasswordInput);
        Button cancelButton = dialog.findViewById(R.id.cancelSetPasswordButton);
        Button saveButton = dialog.findViewById(R.id.savePasswordButton);
        final boolean[] saved = {false};

        Runnable save =
                () -> {
                    String password = newPassword.getText().toString();
                    if (!LockCredentials.isValidPassword(password)) {
                        Toast.makeText(
                                        this,
                                        R.string.app_lock_password_too_short,
                                        Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    if (!password.equals(confirmPassword.getText().toString())) {
                        Toast.makeText(
                                        this,
                                        R.string.app_lock_password_mismatch,
                                        Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    saved[0] = true;
                    appLockStore.setPassword(password);
                    Toast.makeText(
                                    this, R.string.app_lock_password_saved, Toast.LENGTH_SHORT)
                            .show();
                    dialog.dismiss();
                };

        saveButton.setOnClickListener(view -> save.run());
        confirmPassword.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                save.run();
                return true;
            }
            return false;
        });
        cancelButton.setOnClickListener(view -> dialog.dismiss());
        setOnDialogDismissed(
                dialog, dismissed -> {
                    if (!saved[0]) {
                        revert.run();
                    }
                });
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }

    private void showPatternSetupDialog(Runnable revert) {
        final Dialog dialog = createStyledDialog(R.layout.dialog_set_pattern);
        final PatternLockView patternView = dialog.findViewById(R.id.setupPatternView);
        final TextView status = dialog.findViewById(R.id.patternSetupStatus);
        Button cancelButton = dialog.findViewById(R.id.cancelSetPatternButton);
        final boolean[] saved = {false};
        final String[] firstPattern = {null};

        patternView.setOnPatternListener(new PatternLockView.OnPatternListener() {
            @Override
            public void onPatternStart() {
                status.setText(
                        firstPattern[0] == null
                                ? R.string.app_lock_pattern_draw
                                : R.string.app_lock_pattern_confirm);
            }

            @Override
            public void onPatternProgress(String pattern) {
            }

            @Override
            public void onPatternComplete(String pattern) {
                if (!LockCredentials.isValidPattern(pattern)) {
                    firstPattern[0] = null;
                    status.setText(R.string.app_lock_pattern_too_short);
                    patternView.clearPattern();
                    return;
                }
                if (firstPattern[0] == null) {
                    firstPattern[0] = pattern;
                    status.setText(R.string.app_lock_pattern_confirm);
                    patternView.clearPattern();
                    return;
                }
                if (firstPattern[0].equals(pattern)) {
                    saved[0] = true;
                    appLockStore.setPattern(pattern);
                    Toast.makeText(
                                    MainActivity.this,
                                    R.string.app_lock_pattern_saved,
                                    Toast.LENGTH_SHORT)
                            .show();
                    dialog.dismiss();
                    return;
                }
                firstPattern[0] = null;
                status.setText(R.string.app_lock_pattern_mismatch);
                patternView.clearPattern();
            }
        });

        cancelButton.setOnClickListener(view -> dialog.dismiss());
        setOnDialogDismissed(
                dialog, dismissed -> {
                    if (!saved[0]) {
                        revert.run();
                    }
                });
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }

    private void showFingerprintSetupDialog(Runnable revert) {
        final Dialog dialog = createStyledDialog(R.layout.dialog_fingerprint);
        final TextView status = dialog.findViewById(R.id.fingerprintDialogStatus);
        final Button retryButton = dialog.findViewById(R.id.retryFingerprintButton);
        Button cancelButton = dialog.findViewById(R.id.cancelFingerprintButton);
        final boolean[] saved = {false};

        final FingerprintAuthCallback callback = new FingerprintAuthCallback() {
            @Override
            public void onSucceeded() {
                saved[0] = true;
                appLockStore.setFingerprintEnabled(true);
                Toast.makeText(
                                MainActivity.this,
                                R.string.app_lock_fingerprint_saved,
                                Toast.LENGTH_SHORT)
                        .show();
                if (dialog.isShowing()) {
                    dialog.dismiss();
                }
            }

            @Override
            public void onFailed(boolean fatal, CharSequence message) {
                status.setText(message);
                retryButton.setVisibility(fatal ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onCanceled() {
                status.setText(R.string.app_lock_fingerprint_canceled);
                retryButton.setVisibility(View.VISIBLE);
            }
        };

        Runnable start = () -> {
            retryButton.setVisibility(View.GONE);
            status.setText(R.string.app_lock_fingerprint_scan);
            startFingerprintAuth(callback);
        };
        retryButton.setOnClickListener(view -> start.run());
        cancelButton.setOnClickListener(view -> {
            cancelFingerprintAuthInternal();
            dialog.dismiss();
        });
        setOnDialogDismissed(
                dialog, dismissed -> {
                    cancelFingerprintAuthInternal();
                    if (!saved[0]) {
                        revert.run();
                    }
                });
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        start.run();
    }

    private void setSwitchChecked(Switch toggle, boolean checked, boolean[] syncing) {
        if (toggle == null) {
            return;
        }
        syncing[0] = true;
        toggle.setChecked(checked);
        syncing[0] = false;
    }

    private void setOnDialogDismissed(
            Dialog dialog, DialogInterface.OnDismissListener listener) {
        dialog.setOnDismissListener(dismissed -> {
            activeDialogs.remove(dismissed);
            refreshKeyPanelAvailability();
            if (listener != null) {
                listener.onDismiss(dismissed);
            }
        });
    }

    private void dismissActiveDialogs() {
        cancelPendingHttpAuth();
        List<Dialog> snapshot = new ArrayList<>(activeDialogs);
        for (int index = snapshot.size() - 1; index >= 0; index -= 1) {
            Dialog dialog = snapshot.get(index);
            if (dialog.isShowing()) {
                dialog.dismiss();
            }
        }
        activeDialogs.clear();
    }

    private void handleBackPressed() {
        if (fullKeyPanelController != null && fullKeyPanelController.handleBackPressed()) {
            return;
        }
        if (keyPanelController != null && keyPanelController.handleBackPressed()) {
            return;
        }
        if (appLocked) {
            moveTaskToBack(true);
            return;
        }
        if (activeWebView != null && activeWebView.canGoBack()) {
            activeWebView.goBack();
            return;
        }
        finish();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        handleBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        keyPanelForeground = true;
        lockIfPausedTooLong();
        if (activeWebView != null) {
            activeWebView.onResume();
            activeWebView.resumeTimers();
        }
        if (appLocked) {
            startLockFingerprintIfNeeded();
        }
        expireIdleSessions();
        if (keyPanelController != null) {
            keyPanelController.onHostResumed();
        }
        if (fullKeyPanelController != null) {
            fullKeyPanelController.onHostResumed();
        }
    }

    @Override
    protected void onPause() {
        keyPanelForeground = false;
        if (keyPanelController != null) {
            keyPanelController.onHostPaused();
        }
        if (fullKeyPanelController != null) {
            fullKeyPanelController.onHostPaused();
        }
        super.onPause();
        cancelFingerprintAuth(true);
        if (!appLocked && appLockStore != null && appLockStore.hasAnyLockMethod()) {
            appPausedAt = SystemClock.elapsedRealtime();
            dismissActiveDialogs();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == BACKUP_EXPORT_REQUEST_CODE
                || requestCode == BACKUP_IMPORT_REQUEST_CODE) {
            endKeyPanelSystemModal();
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                if (requestCode == BACKUP_EXPORT_REQUEST_CODE) {
                    handleBackupExport(data.getData());
                } else {
                    handleBackupImport(data.getData());
                }
            }
            return;
        }
        if (requestCode != FILE_CHOOSER_REQUEST_CODE) {
            return;
        }
        endKeyPanelSystemModal();
        if (filePathCallback == null) {
            return;
        }
        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null && data.getClipData().getItemCount() > 0) {
                int count = data.getClipData().getItemCount();
                results = new Uri[count];
                for (int index = 0; index < count; index += 1) {
                    results[index] = data.getClipData().getItemAt(index).getUri();
                }
            } else if (data.getData() != null) {
                results = new Uri[] {data.getData()};
            }
        }
        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST_CODE) {
            endKeyPanelSystemModal();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        if (activeWebView != null) {
            activeWebView.saveState(outState);
            String currentUrl = activeWebView.getUrl();
            if (!TextUtils.isEmpty(currentUrl)) {
                outState.putString(STATE_WEBVIEW_URL, currentUrl);
            }
        }
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (THEME_SYSTEM.equals(getThemeMode())) {
            boolean dark =
                    (newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                            == Configuration.UI_MODE_NIGHT_YES;
            if (dark != appliedDarkTheme) {
                applyThemeInPlace();
            }
        }
    }

    @Override
    protected void onDestroy() {
        removeFullKeyPanelImeWatcher();
        if (keyPanelController != null) {
            keyPanelController.detach();
            keyPanelController = null;
        }
        if (fullKeyPanelController != null) {
            fullKeyPanelController.detach();
            fullKeyPanelController = null;
        }
        cancelFingerprintAuth(false);
        dismissActiveDialogs();
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        for (String downloadId : new ArrayList<>(pageDownloads.keySet())) {
            closePageDownload(downloadId, true);
        }
        pageLoadingHandler.removeCallbacksAndMessages(null);
        if (pageLoadingOverlay != null) {
            pageLoadingOverlay.hideImmediately();
        }
        idleHandler.removeCallbacksAndMessages(null);
        List<String> profileIds = new ArrayList<>(profileWebViews.keySet());
        for (String profileId : profileIds) {
            releaseWebView(profileId);
        }
        activeWebView = null;
        if (isFinishing()) {
            KeepAliveService.stop(this);
        }
        super.onDestroy();
    }
}
