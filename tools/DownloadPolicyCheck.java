package com.magicbox.webview;

public final class DownloadPolicyCheck {
    public static void main(String[] args) {
        check(DownloadPolicy.isHttpUrl("http://192.168.1.10:8080/a"), "http");
        check(DownloadPolicy.isHttpUrl("https://xdev.example.ts.net:3082/sidebar/file?download=1"),
                "https");
        check(!DownloadPolicy.isHttpUrl("blob:https://xdev.example.ts.net/abc"), "blob is not http");
        check(!DownloadPolicy.isHttpUrl(null), "null is not http");
        check(DownloadPolicy.isBlobUrl("blob:https://host/uuid"), "blob");
        check(DownloadPolicy.isDataUrl("data:application/pdf;base64,AAA"), "data");
        check(DownloadPolicy.isSupported("https://host/f"), "https supported");
        check(DownloadPolicy.isSupported("blob:https://host/uuid"), "blob supported");
        check(!DownloadPolicy.isSupported("ftp://host/f"), "ftp unsupported");
        check(!DownloadPolicy.isSupported("content://media/1"), "content unsupported");
        check(DownloadPolicy.needsPageFetch("blob:https://host/uuid"), "blob needs page fetch");
        check(DownloadPolicy.needsPageFetch("data:text/plain,hi"), "data needs page fetch");
        check(!DownloadPolicy.needsPageFetch("https://host/f"), "https does not need page fetch");

        check("app-debug.apk".equals(DownloadPolicy.fileNameFrom(
                        "https://host/sidebar/file?download=1",
                        "attachment; filename*=UTF-8''app-debug.apk",
                        "application/vnd.android.package-archive")),
                "RFC 5987 name wins over URL path");
        check("我的文件.pdf".equals(DownloadPolicy.fileNameFrom(
                        "https://host/file",
                        "attachment; filename*=UTF-8''%E6%88%91%E7%9A%84%E6%96%87%E4%BB%B6.pdf",
                        "application/pdf")),
                "percent-decoded UTF-8 name");
        check("report.pdf".equals(DownloadPolicy.fileNameFrom(
                        "https://host/file", "attachment; filename=\"report.pdf\"", "application/pdf")),
                "quoted filename");
        check("plain.apk".equals(DownloadPolicy.fileNameFrom(
                        "https://host/file", "attachment; filename=plain.apk", null)),
                "unquoted filename");
        check("archive.zip".equals(DownloadPolicy.fileNameFrom(
                        "https://host/a/b/archive.zip?x=1#y", null, "application/zip")),
                "URL last segment");
        check("download.apk".equals(DownloadPolicy.fileNameFrom(
                        "https://host/", null,
                        "application/vnd.android.package-archive")),
                "default name gains MIME extension");
        check("file.apk".equals(DownloadPolicy.fileNameFrom(
                        "https://host/sidebar/file?path=x", null,
                        "application/vnd.android.package-archive")),
                "URL segment gains MIME extension");
        check("download".equals(DownloadPolicy.fileNameFrom(
                        "https://host/", null, "application/octet-stream")),
                "unknown MIME leaves the default name");
        check("download.pdf".equals(DownloadPolicy.fileNameFrom(
                        "blob:https://host/1234", null, "application/pdf")),
                "blob URL carries no name");
        check("download.txt".equals(DownloadPolicy.fileNameFrom(
                        "data:text/plain;base64,aGk=", null, "text/plain")),
                "data URL carries no name");

        check("_a_b_c_d.txt".equals(DownloadPolicy.sanitizeFileName("../a/b\\c:d.txt")),
                "path separators and colon are neutralised");
        check("download".equals(DownloadPolicy.sanitizeFileName("..")),
                "dot names become the default");
        check("download".equals(DownloadPolicy.sanitizeFileName("   ")), "blank name");
        check("download".equals(DownloadPolicy.sanitizeFileName(null)), "null name");
        String longName = DownloadPolicy.sanitizeFileName(repeat("a", 200) + ".apk");
        check(longName.length() <= 120 && longName.endsWith(".apk"), "long name keeps extension");
        check("apk".equals(DownloadPolicy.extensionForMime(
                        "application/vnd.android.package-archive; charset=x")),
                "MIME parameter is ignored");
        check("pdf".equals(DownloadPolicy.extensionForMime(" Application/PDF ")), "MIME is normalised");
        check("".equals(DownloadPolicy.extensionForMime("application/octet-stream")),
                "octet-stream has no extension");
        check("".equals(DownloadPolicy.extensionForMime(null)), "null MIME");
        check("file.v2".equals(DownloadPolicy.withExtension("file.v2", "pdf")),
                "existing extension is kept");
        check("README.pdf".equals(DownloadPolicy.withExtension("README", "pdf")),
                "extension is appended");
        System.out.println("DownloadPolicyCheck passed");
    }

    private static String repeat(String text, int count) {
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < count; index += 1) {
            out.append(text);
        }
        return out.toString();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
