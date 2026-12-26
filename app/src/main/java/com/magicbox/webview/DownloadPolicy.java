package com.magicbox.webview;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Pure decisions behind WebView download support: which URLs the shell can
 * download and which file name each download gets.
 */
final class DownloadPolicy {
    static final String DEFAULT_FILE_NAME = "download";
    private static final int MAX_FILE_NAME_LENGTH = 120;

    private DownloadPolicy() {
    }

    static boolean isHttpUrl(String url) {
        return hasPrefix(url, "http://") || hasPrefix(url, "https://");
    }

    static boolean isBlobUrl(String url) {
        return hasPrefix(url, "blob:");
    }

    static boolean isDataUrl(String url) {
        return hasPrefix(url, "data:");
    }

    /**
     * True for URLs the shell cannot request itself: the page has to read the
     * bytes and hand them over.
     */
    static boolean needsPageFetch(String url) {
        return isBlobUrl(url) || isDataUrl(url);
    }

    static boolean isSupported(String url) {
        return isHttpUrl(url) || needsPageFetch(url);
    }

    /**
     * Picks the saved file name: the Content-Disposition header first, then the
     * URL path, then a default. The result is a single safe path segment, with
     * an extension taken from the MIME type when the name has none.
     */
    static String fileNameFrom(String url, String contentDisposition, String mimeType) {
        String name = fileNameFromDisposition(contentDisposition);
        if (name == null) {
            name = fileNameFromUrl(url);
        }
        if (name == null) {
            name = DEFAULT_FILE_NAME;
        }
        return withExtension(sanitizeFileName(name), extensionForMime(mimeType));
    }

    /** Reads filename* (RFC 5987) or filename from a Content-Disposition value. */
    static String fileNameFromDisposition(String header) {
        if (header == null || header.isEmpty()) {
            return null;
        }
        int extended = indexOfIgnoreCase(header, "filename*=");
        if (extended >= 0) {
            String value = headerValue(header, extended + "filename*=".length());
            String name = decodeExtendedValue(value);
            if (!name.isEmpty()) {
                return name;
            }
        }
        int plain = indexOfIgnoreCase(header, "filename=");
        if (plain >= 0) {
            String name = unquote(headerValue(header, plain + "filename=".length()));
            if (!name.isEmpty()) {
                return name;
            }
        }
        return null;
    }

    /** Last path segment of an http(s) URL, percent-decoded; null when absent. */
    static String fileNameFromUrl(String url) {
        if (url == null) {
            return null;
        }
        String value = url.trim();
        int cut = value.indexOf('?');
        if (cut >= 0) {
            value = value.substring(0, cut);
        }
        cut = value.indexOf('#');
        if (cut >= 0) {
            value = value.substring(0, cut);
        }
        if (needsPageFetch(value)) {
            // blob:/data: URLs carry no file name of their own.
            return null;
        }
        int scheme = value.indexOf("://");
        if (scheme >= 0) {
            value = value.substring(scheme + 3);
        }
        int slash = value.indexOf('/');
        if (slash < 0) {
            return null;
        }
        value = value.substring(slash + 1);
        int lastSlash = value.lastIndexOf('/');
        if (lastSlash >= 0) {
            value = value.substring(lastSlash + 1);
        }
        if (value.isEmpty()) {
            return null;
        }
        return percentDecode(value, StandardCharsets.UTF_8);
    }

    /** Collapses a raw name into one safe path segment. */
    static String sanitizeFileName(String raw) {
        if (raw == null) {
            return DEFAULT_FILE_NAME;
        }
        StringBuilder out = new StringBuilder(raw.length());
        for (int index = 0; index < raw.length(); index += 1) {
            char c = raw.charAt(index);
            if (c < 0x20 || c == 0x7f || "/\\:*?\"<>|".indexOf(c) >= 0) {
                out.append('_');
            } else {
                out.append(c);
            }
        }
        String name = out.toString().trim();
        while (name.startsWith(".")) {
            name = name.substring(1).trim();
        }
        if (name.isEmpty()) {
            return DEFAULT_FILE_NAME;
        }
        if (name.length() > MAX_FILE_NAME_LENGTH) {
            name = truncate(name);
        }
        return name;
    }

    static String withExtension(String name, String extension) {
        if (extension == null || extension.isEmpty() || hasExtension(name)) {
            return name;
        }
        String candidate = name + "." + extension;
        return candidate.length() <= MAX_FILE_NAME_LENGTH ? candidate : name;
    }

    /** Lower-case extension for a MIME type, or "" when unknown. */
    static String extensionForMime(String mimeType) {
        if (mimeType == null) {
            return "";
        }
        String mime = mimeType.trim().toLowerCase(Locale.ROOT);
        int cut = mime.indexOf(';');
        if (cut >= 0) {
            mime = mime.substring(0, cut).trim();
        }
        switch (mime) {
            case "application/vnd.android.package-archive":
                return "apk";
            case "application/pdf":
                return "pdf";
            case "application/zip":
            case "application/x-zip-compressed":
                return "zip";
            case "application/gzip":
            case "application/x-gzip":
                return "gz";
            case "application/x-tar":
                return "tar";
            case "application/x-7z-compressed":
                return "7z";
            case "application/json":
                return "json";
            case "application/javascript":
            case "text/javascript":
                return "js";
            case "application/xml":
            case "text/xml":
                return "xml";
            case "text/plain":
                return "txt";
            case "text/html":
                return "html";
            case "text/css":
                return "css";
            case "text/csv":
                return "csv";
            case "image/png":
                return "png";
            case "image/jpeg":
                return "jpg";
            case "image/gif":
                return "gif";
            case "image/webp":
                return "webp";
            case "image/svg+xml":
                return "svg";
            case "audio/mpeg":
                return "mp3";
            case "audio/mp4":
                return "m4a";
            case "video/mp4":
                return "mp4";
            case "video/webm":
                return "webm";
            default:
                return "";
        }
    }

    private static boolean hasExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot < name.length() - 1;
    }

    private static String truncate(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0) {
            return name.substring(0, MAX_FILE_NAME_LENGTH);
        }
        String extension = name.substring(dot);
        if (extension.length() >= MAX_FILE_NAME_LENGTH) {
            return name.substring(0, MAX_FILE_NAME_LENGTH);
        }
        int keep = MAX_FILE_NAME_LENGTH - extension.length();
        if (Character.isHighSurrogate(name.charAt(keep - 1))) {
            keep -= 1;
        }
        return name.substring(0, keep) + extension;
    }

    private static String headerValue(String header, int start) {
        StringBuilder out = new StringBuilder();
        boolean quoted = false;
        for (int index = start; index < header.length(); index += 1) {
            char c = header.charAt(index);
            if (c == '"') {
                quoted = !quoted;
                out.append(c);
            } else if (c == ';' && !quoted) {
                break;
            } else {
                out.append(c);
            }
        }
        return out.toString().trim();
    }

    private static String decodeExtendedValue(String value) {
        String text = unquote(value);
        String charsetName = "UTF-8";
        String encoded = text;
        int separator = text.indexOf("''");
        if (separator >= 0) {
            charsetName = text.substring(0, separator).trim();
            encoded = text.substring(separator + 2);
        }
        Charset charset = charsetOrNull(charsetName);
        if (charset == null) {
            charset = StandardCharsets.UTF_8;
        }
        return percentDecode(encoded, charset).trim();
    }

    private static Charset charsetOrNull(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        try {
            return Charset.forName(name);
        } catch (RuntimeException error) {
            return null;
        }
    }

    private static String percentDecode(String text, Charset charset) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int index = 0; index < text.length(); index += 1) {
            char c = text.charAt(index);
            if (c == '%' && index + 2 < text.length()) {
                int high = Character.digit(text.charAt(index + 1), 16);
                int low = Character.digit(text.charAt(index + 2), 16);
                if (high >= 0 && low >= 0) {
                    bytes.write((high << 4) | low);
                    index += 2;
                    continue;
                }
            }
            if (Character.isHighSurrogate(c) && index + 1 < text.length()) {
                byte[] encoded = text.substring(index, index + 2).getBytes(charset);
                bytes.write(encoded, 0, encoded.length);
                index += 1;
                continue;
            }
            byte[] encoded = String.valueOf(c).getBytes(charset);
            bytes.write(encoded, 0, encoded.length);
        }
        return new String(bytes.toByteArray(), charset);
    }

    private static String unquote(String value) {
        String text = value.trim();
        if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            return text.substring(1, text.length() - 1);
        }
        return text;
    }

    private static int indexOfIgnoreCase(String text, String needle) {
        return text.toLowerCase(Locale.ROOT).indexOf(needle);
    }

    private static boolean hasPrefix(String url, String prefix) {
        return url != null
                && url.length() >= prefix.length()
                && url.regionMatches(true, 0, prefix, 0, prefix.length());
    }
}
