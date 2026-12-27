package com.magicbox.webview;

/** HttpAuthCredentialStore 的纯 Java 校验。 */
public final class HttpAuthCredentialStoreCheck {
    private HttpAuthCredentialStoreCheck() {
    }

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
    }

    public static void main(String[] args) {
        String json = HttpAuthCredentialStore.put(
                "", "https://xdev:8444", "Websockify", "u", "p");
        HttpAuthCredentialStore.Credentials credentials =
                HttpAuthCredentialStore.get(json, "https://xdev:8444", "Websockify");
        check(credentials != null, "round trip exists");
        check("u".equals(credentials.username), "round trip username");
        check("p".equals(credentials.password), "round trip password");
        check(HttpAuthCredentialStore.get(json, "https://xdev:8444", "") == null,
                "missing realm");
        check(HttpAuthCredentialStore.get(json, "https://other", "Websockify") == null,
                "missing origin");
        String removed = HttpAuthCredentialStore.remove(
                json, "https://xdev:8444", "Websockify");
        check(HttpAuthCredentialStore.get(removed, "https://xdev:8444", "Websockify") == null,
                "remove deletes credential");

        String specialUser = "a\"b\\c";
        String specialPassword = "密码\n\"\\";
        String special = HttpAuthCredentialStore.put(
                "", "https://example.com", "", specialUser, specialPassword);
        HttpAuthCredentialStore.Credentials specialCredentials =
                HttpAuthCredentialStore.get(special, "https://example.com", "");
        check(specialCredentials != null, "empty realm round trip");
        check(specialUser.equals(specialCredentials.username), "quote/backslash username");
        check(specialPassword.equals(specialCredentials.password), "unicode/quote password");

        String emptyCreds = HttpAuthCredentialStore.put(
                special, "https://example.com", "R2", "", "");
        HttpAuthCredentialStore.Credentials empty = HttpAuthCredentialStore.get(
                emptyCreds, "https://example.com", "R2");
        check(empty != null && empty.username.isEmpty() && empty.password.isEmpty(),
                "empty username and password allowed");
        check(HttpAuthCredentialStore.get(emptyCreds, "https://example.com", "").username
                .equals(specialUser), "other realm preserved");

        String corrupt = "{not json";
        String fromCorrupt = HttpAuthCredentialStore.put(
                corrupt, "https://example.com", "R", "u", "p");
        check(HttpAuthCredentialStore.get(fromCorrupt, "https://example.com", "R") != null,
                "corrupt json resets store");
        check(HttpAuthCredentialStore.get(corrupt, "https://example.com", "R") == null,
                "corrupt json reads as empty");
        String missing = HttpAuthCredentialStore.remove(corrupt, "https://example.com", "R");
        check(HttpAuthCredentialStore.get(missing, "https://example.com", "R") == null,
                "remove on corrupt json is safe");

        String emptyOrigin = HttpAuthCredentialStore.put("", "", "R", "u", "p");
        check(HttpAuthCredentialStore.get(emptyOrigin, "", "R") == null,
                "empty origin not saved");
        check(HttpAuthCredentialStore.get(
                HttpAuthCredentialStore.put("", "https://a.com", "R", "u", "p"),
                "https://a.com", "other") == null, "different realm not saved");

        check("https://xdev:8444".equals(HttpAuthCredentialStore.originOf(
                "https://XDEV:8444/path?q=1")), "uppercase host + path");
        check("http://example.com".equals(HttpAuthCredentialStore.originOf(
                "HTTP://Example.com:80/")), "default http port omitted");
        check("https://example.com".equals(HttpAuthCredentialStore.originOf(
                "https://example.com:443/")), "default https port omitted");
        check("https://example.com:8443".equals(HttpAuthCredentialStore.originOf(
                "https://example.com:8443/a")), "non-default port kept");
        check("".equals(HttpAuthCredentialStore.originOf("")), "empty url");
        check("".equals(HttpAuthCredentialStore.originOf("not a url")), "invalid url");
        check("".equals(HttpAuthCredentialStore.originOf("ftp://example.com")),
                "non-http scheme");

        check(!HttpAuthCredentialStore.keyOf("https://a.com", "R")
                .equals(HttpAuthCredentialStore.keyOf("https://a.com", "R2")),
                "key includes realm");
        check(!HttpAuthCredentialStore.keyOf("https://a.com", null)
                .equals(HttpAuthCredentialStore.keyOf("https://b.com", null)),
                "key includes origin");

        System.out.println("HttpAuthCredentialStoreCheck passed");
    }
}
