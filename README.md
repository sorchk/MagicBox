# MagicBox

MagicBox is a generic Android WebView shell that turns any HTTP/HTTPS web app
or web service into a full-screen, app-like client. The app is a thin client:
the actual website or service keeps running on its host, while Android provides
the window, saved addresses and background keepalive.

This project is a standalone extraction of the Android WebView shell originally
built for Netcatty, with the Netcatty branding and product-specific wording
removed. It has no Netcatty runtime dependency.

## Features

- Stores multiple named web addresses and loads the selected one in a
  full-screen WebView. The top bar shows the current name and URL; tap it to
  open a keyboard-first quick switcher with search (Enter opens the first
  match). Below the search box is a horizontal filter bar (all / favorites /
  common / recent / each group / ungrouped) that switches the list; the list
  stays a two-column card grid, a card shows only the service name and its
  group tags, and the current service is outlined in blue. Searching keeps
  favorites first and respects the selected filter.
  "Manage all services" opens a full-screen service center
  with search, filters (all / favorites / common / recent / groups), star
  favorites, group editing, drag reordering (only in All with an empty search),
  and add/edit/delete. The service currently selected in the center is marked
  with a blue border while keeping its current badge. Each saved service can
  belong to several groups at once: the edit dialog selects groups with
  auto-wrapping plain-text tags (click a tag to select it, click again to
  deselect), a small plus button at the end of the tag list opens the
  new-group dialog, a service appears under every group it belongs to, and
  searching matches any of its group names. Group emoji are no longer displayed or stored;
  old backups containing the legacy `server_group_emojis` field still import
  with that field ignored. Each saved service also stores its favorite flag,
  groups, last opened time and open count; old single-group saved data loads as
  one group with defaults. A kept server's row in the center shows its keep
  time and, when hidden, idle time.
- The top-bar gear opens the edit dialog of the currently selected service
  (when no service is selected it falls back to the system settings dialog).
  The quick switcher's bottom button row has a **系统设置** (system settings)
  button that opens the app lock, keyboard settings, and backup/restore dialog.
  The system settings dialog shows the app version at the bottom as
  `MagicBox v<version> (<versionCode>)`.
- Each saved service has its own WebView profile, so two services pointing to
  the same address keep separate cookies, cache, localStorage, IndexedDB and
  service workers; signing in as a different account in one service does not
  affect the other. The add/edit dialog of an existing service shows a
  **本地数据** (local data) section under **高级设置** (advanced settings) with
  a **清除本地数据** (clear local data)
  button that wipes only that service's login state, cookies, cache and web
  data. If it is the service currently shown, the page reloads signed out; for
  any other service its page is released and loads empty the next time it is
  opened, while every other service keeps its session. Deleting a service also
  clears its browser data, and unused old profiles are removed when the app
  starts. Renaming a service, changing its URL or moving it to another group
  never clears its login state. After upgrading from a version without
  isolation, the old shared default-profile data is cleared once. WebView
  profile data is stored locally on the device and is not included in the JSON
  backup.
- Profile isolation requires a system WebView with multi-profile support. On
  older WebView builds all services fall back to the shared default profile:
  the **本地数据** section of the edit dialog hides the **清除本地数据** button
  and shows a hint that the current system WebView cannot isolate per-service
  data, so a single service cannot be cleared on its own. Adding, editing,
  switching and deleting services keep working (deleting only removes the
  saved entry). If binding a page to its profile fails at runtime, that page
  uses the default profile for that load and a hint is shown once.
- Each saved server has a **会话保持** (session keep) option in the add/edit
  dialog. When enabled, that server keeps its own WebView alive while you
  switch to another server, so switching back restores the page without
  reloading it and keeps SSH, WebSocket and other long-lived connections open.
  Servers without the option destroy their page when you switch away.
- Each kept server also has a **最长保留时间** (maximum keep time) option:
  5 minutes, 15 minutes, 30 minutes, 1 hour, 2, 4 or 8 hours, 1, 3 or 7 days, or
  never expire. The default is 8 hours. The countdown starts when you switch
  away from that server. Switching back before the deadline discards the
  countdown and shows the existing page without reloading; a server whose
  countdown has expired has its WebView destroyed, and the next time you select
  it the page loads again from its address. The server currently displayed is
  never destroyed by the timer, and changing the theme or rotating the screen
  does not reset countdowns or destroy kept pages.
- The shell UI (top bar, server list, edit and delete dialogs) is in Chinese and
  uses a custom rounded style in light and dark variants instead of the platform
  defaults.
- The add/edit service dialog keeps the name, address, group, **显示模式**
  (display mode) and **会话保持** (session keep) fields visible, and collects
  **信任自签名证书** (trust self-signed certificates) and the **本地数据**
  (local data) controls into a **高级设置** (advanced settings) section. That
  section is collapsed by default and expands or collapses when its header is
  tapped; it starts collapsed again every time the dialog is opened. The edit
  dialog omits helper descriptions below its title, group tags and local-data
  heading; new groups are added with a small plus button after the last tag.
- Supports switching between light, dark and system-following themes from the
  top-bar theme button; the shell UI and system bars update together. The
  system option follows Android's day/night resources, and WebView algorithmic
  darkening is disabled so a light system does not auto-darken pages. Theme
  changes re-skin the shell in place without recreating the Activity, so kept
  sessions survive theme switches.
- Starts a foreground service with a persistent notification, partial wake lock
  and Wi-Fi low-latency lock so a screen-off/backgrounded app keeps WebSocket
  connections alive.
- Supports WebView file uploads and Android back navigation inside page history.
- Supports page downloads: HTTP/HTTPS download links (for example a
  `Content-Disposition: attachment` link) are handed to Android's
  DownloadManager together with the page's cookies and user agent, so the file
  is saved to the system Downloads folder and shown in the notification shade;
  `blob:` and `data:` links are streamed out of the page through a JavaScript
  bridge and saved the same way.
- Provides a floating key panel opened from the right edge of the page: three
  swipeable groups (function, symbol, `F1`–`F12`) with configurable columns,
  rows, panel opacity and per-group key order. Key caps follow the input-method
  keyboard style: rounded white keys on a light grey panel (dark colours in the
  dark theme), bold 11sp centred labels, centred icons and a compact 36dp row
  height with 4dp gaps between rows and equal left/right margins that keep the
  keys centred. Common keys such as Shift, Cmd, Enter, Backspace, Space, CM,
  Home and End use icons instead of text, and a slim accent grip on the panel's
  left and right edges closes the panel with a tap (dragging the left grip right
  or the right grip left also closes it, while dragging either grip up or down
  moves the panel vertically and remembers its position). Per-group key order
  is edited in a grid that mirrors the configured column count: long press a key
  and drag it to another cell, and each move is saved immediately. The
  right-edge handle that opens the panel is 6dp wide with a 40dp touch area.
- Adds an independent floating full keyboard that is mutually exclusive with
  the original key panel: opening either one closes the other. While the new
  panel is open, the system input method is not allowed to become the input
  target, any visible system keyboard is hidden, and editable elements in the
  page are given `inputmode="none"` and `virtualkeyboardpolicy="manual"` so
  WebView does not request the system keyboard at all; closing it restores
  normal system keyboard behavior and the page's original `inputmode` and
  `virtualkeyboardpolicy` values, blurs the currently focused page field so the
  restored values are picked up on the next tap, and the original panel never
  suppresses the system keyboard. The WebView also stops reporting itself as a text editor
  while the panel is open, and if a WebView/IME combination still shows the
  system keyboard it is hidden again immediately. It has a fixed four-row layout: a QWERTY letter layer
  and an Fn layer with digits, 32 standard half-width symbols, Tab/Esc/Del,
  four directional keys and right-side Ctrl/Shift/Alt modifiers. Its bottom row
  contains Ctrl, Alt, Cmd, Space, Fn, Menu and Enter; the 123 key is removed and
  comma/period move to the Fn layer. The Fn-layer Cmd sends one momentary Meta
  press/release instead of staying latched. Long-press left/right/up/down for
  Home/End/PgUp/PgDn, long-press Del for Insert, and double-tap Shift for Caps
  Lock. Long-pressing a letter in the letter layer outputs its uppercase form;
  in the Fn layer, long-pressing a character key outputs the character shown
  above it. The new panel has its own cyan handle and close grips, its own
  handle position preference (default one third of the available height), uses
  the same available screen width as the original panel, and does not change
  the original panel's groups, layout or input behavior.
- The system settings dialog (opened from the quick switcher) provides
  independent **全键盘** (full keyboard) and **功能键盘** (function keyboard)
  switches. Each switch controls only its own keyboard: when enabled, that
  keyboard's right-edge handle is shown and the panel can be opened; when
  disabled, the handle is hidden and the panel cannot be opened. Both switches
  can be turned on or off separately or together, and changes are saved
  immediately and persist across restarts.
- While the full keyboard is open, editable web fields suppress the system
  keyboard with `inputmode="none"` so it does not flash up on tap. Closing the
  full keyboard restores the fields, blurs the active input, and adds a native
  fallback that shows the system IME when an editable field is tapped again.
- Adds `MagicBoxShell/1.0` to the WebView user agent so a web app can detect the
  shell if it needs to.
- Each saved server has a **信任自签名证书** (trust self-signed certificates)
  switch in the add/edit dialog, off by default. When enabled, that server's
  WebView accepts self-signed or otherwise untrusted server certificates;
  other saved servers keep normal certificate validation.
- Supports HTTP Basic authentication: when a server challenges with Basic auth,
  MagicBox shows a login dialog with username and password fields and a
  **记住密码** (remember password) checkbox (checked by default). Remembered
  credentials are matched by site address (scheme, host and port) and realm,
  used automatically on later visits, and removed with a retry prompt if the
  server rejects them. Credentials are kept in private app storage and are not
  included in backup exports.

## Requirements

- Android Studio, or JDK 17 + Android SDK Platform 35 + Gradle 8.7+.
- Android Gradle Plugin `8.6.1` (declared in `build.gradle`).
- AndroidX WebKit, Credential Manager, and RecyclerView libraries are declared
  in `app/build.gradle` for passkey support and the service list; everything
  else is framework-only.

## Build

Open the project directory in Android Studio, or run:

```bash
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. For a release
build, provide your own signing config and run `gradle assembleRelease`.

Debug builds are signed with `keystore/magicbox-debug.keystore` (alias
`androiddebugkey`, password `android`). Keep this file with the project: using
the same key lets a new APK replace the installed app. If the key is lost or a
build uses a different key, Android refuses the update and asks you to
uninstall the old app first. This key is for debug builds only.

If `gradle` is not installed, install Gradle 8.7+ or create a Gradle wrapper from
Android Studio. A `local.properties` file with `sdk.dir=/path/to/Android/Sdk`
is required when building outside Android Studio.

## Run

1. Start the web app or web service you want to open. Any HTTP or HTTPS URL
   served by a browser works.
2. Install the APK on a phone.
3. Tap the top-bar server selector. With no saved service it opens the
   add-service dialog; enter a name and the address (for example
   `http://192.168.1.10:8080`), then save to connect. Add more addresses later
   from the same selector’s quick switcher (tap **管理服务**). The quick
   switcher shows up to five rows (ten services) at a time, scrolls vertically
   when there are more, and can be closed with **关闭**.
4. Sign in to the web app if it requires authentication, and press Home to test
   background keepalive.

Use an HTTPS reverse proxy (or a VPN) when the service is not on a trusted LAN.
The manifest permits cleartext traffic because many local web services listen on
plain HTTP; prefer HTTPS for any public network.

## Passwords, OTP and passkeys

MagicBox does not store website passwords or OTP secrets itself. The only
exception is HTTP Basic authentication: if you check **记住密码** in the
built-in HTTP Basic login dialog, those credentials are saved in private app
storage (not included in backups). For all other passwords, OTP secrets and
passkeys, use the Bitwarden Android app:

- **Passwords**: in Android Settings, set Bitwarden as the system autofill
  service (in Bitwarden: Settings → Autofill → Autofill services). In
  Bitwarden's Autofill settings, choose **Popup** unless your keyboard supports
  **Inline**. Unlock the vault, and make sure the login item has a URI that
  matches the website (Bitwarden shows its popup only for a matching login).
  MagicBox marks its WebView as important for autofill so Android can offer the
  saved login over the password field. For a single-label hostname such as
  `http://xdev:8787`, Bitwarden's default **Base domain** match does not work;
  edit the login item and change its URI match detection to **Host**. Android's
  autofill API does not expose the port or path, so services sharing one host
  (for example `xdev:8787` and `xdev:3080`) match the same login items.
- **OTP/TOTP**: keep TOTP secrets in Bitwarden and use its built-in code
  generator. On Android, Bitwarden does not automatically fill TOTP codes into
  WebView fields yet, so copy the current code from Bitwarden and paste it into
  the website manually. Generating TOTP codes requires Bitwarden Premium or a
  paid organization.
- **Passkeys**: MagicBox enables WebView WebAuthn so a website's passkey prompt
  is handed to Android Credential Manager. Set up Bitwarden first:
  1. Open Bitwarden → Settings → Autofill → **Passkey management** and follow
     the Android prompt to make Bitwarden a passkey provider. Android Credential
     Manager only queries providers enabled in system settings; without this
     step Bitwarden is never offered and the website receives
     `NotAllowedError`.
  2. Keep the Bitwarden vault unlocked and make sure a passkey for the website
     is stored in the vault (create one from the site's account settings if
     needed).
  3. In MagicBox, choose the passkey login. The Android sheet should list
     Bitwarden. After selecting a Bitwarden entry, Bitwarden may show a
     "browser is not recognized" prompt because MagicBox is not in Bitwarden's
     built-in allowlist; tap **Trust** to add `com.magicbox.webview`. The
     trusted entry then appears under Bitwarden → Settings → Autofill →
     **Privileged apps**.

  The website must support passkeys, and Android Bitwarden currently supports
  passkeys only as a primary sign-in credential, not as a second factor.
  Passkeys also need a recent Android System WebView and a device with Android
  Credential Manager support. MagicBox declares
  `android.permission.CREDENTIAL_MANAGER_SET_ORIGIN` (a normal install-time
  permission) because WebView's browser-mode WebAuthn passes the website origin
  to Credential Manager on Android 14 and newer; without this declaration the
  passkey request throws a `SecurityException` through WebView's JNI bridge and
  crashes the app. Credential providers may still restrict which apps are
  allowed to request passkeys on behalf of other websites, so a provider such
  as Bitwarden must support passkeys and accept MagicBox as a caller.

WebView cannot install Chrome extensions, so the Bitwarden browser extension is
not used; the Bitwarden Android app and Android's system services provide the
autofill and passkey prompts.

## Limits

- The shell is Android-only and loads the existing Web UI; it does not provide a
  separate mobile-native UI.
- Background keepalive works while the task remains alive. Swiping the app away,
  force-stopping it, or an aggressive OEM battery policy can still end a
  WebSocket. A killed WebView cannot resume in-flight client-side work, and
  kept sessions are not restored after the app process is killed; the current
  server reloads and other kept servers reconnect when selected again.
- Each kept server holds a live WebView in memory. Enable session keep only for
  servers that need long-lived connections.
- The keep-time timeout is enforced by a main-thread Handler. If the app process
  is killed, all kept sessions and their countdowns are lost. While the app stays
  in the background, the device may delay the Handler (for example during deep
  sleep); when the app returns to the foreground it immediately checks and
  destroys any expired pages. A kept server's countdown does not run while its
  page is the one currently displayed.
- The top-bar refresh icon reloads the currently displayed page; use it if a
  page needs a manual reconnect.
- The foreground service uses Android's `specialUse` type with the required
  subtype property. If you publish on Google Play, review the FGS policy for that
  declaration.
- Password autofill and passkey prompts depend on the phone's Android version,
  ROM, installed Android System WebView and Bitwarden app; the website must
  support passkeys for passkey sign-in.
- Downloads are saved to the system Downloads folder (on Android 10+ through
  MediaStore, on older versions to the app's own Downloads folder under its
  external files directory) and the shell does not install APKs itself; open
  the saved file from the notification or the system Files app to install it.

## License

GPL-3.0. See [LICENSE](LICENSE). The shell is derived from the Netcatty Android
WebView shell.
