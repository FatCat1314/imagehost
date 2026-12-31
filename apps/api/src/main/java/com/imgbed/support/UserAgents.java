package com.imgbed.support;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minimal User-Agent parsing so each upload keeps a human-readable record of
 * which browser / OS the uploader used. Deliberately dependency-free: we only
 * need the common desktop, mobile and API-client families.
 */
public final class UserAgents {

    private UserAgents() {
    }

    private static final Pattern VERSION = Pattern.compile("(\\d+)(?:\\.\\d+)?");

    /** e.g. "Chrome 141", "Safari 18", "WeChat 8", "curl 8" */
    public static String browser(String ua) {
        if (ua == null || ua.isBlank()) {
            return "未知";
        }
        String s = ua;
        String name = null;
        String version = null;

        // Order matters: derivatives must be checked before their engines.
        if (s.contains("MicroMessenger")) {
            name = "微信";
            version = versionAfter(s, "MicroMessenger/");
        } else if (s.contains("QQBrowser")) {
            name = "QQ浏览器";
            version = versionAfter(s, "QQBrowser/");
        } else if (s.contains("Edg/") || s.contains("EdgA/")) {
            name = "Edge";
            version = versionAfter(s, s.contains("Edg/") ? "Edg/" : "EdgA/");
        } else if (s.contains("OPR/") || s.contains("Opera")) {
            name = "Opera";
            version = versionAfter(s, "OPR/");
        } else if (s.contains("Firefox/")) {
            name = "Firefox";
            version = versionAfter(s, "Firefox/");
        } else if (s.contains("Chrome/") || s.contains("CriOS/")) {
            name = "Chrome";
            version = versionAfter(s, s.contains("Chrome/") ? "Chrome/" : "CriOS/");
        } else if (s.contains("Safari/") && s.contains("Version/")) {
            name = "Safari";
            version = versionAfter(s, "Version/");
        } else if (s.contains("curl/")) {
            name = "curl";
            version = versionAfter(s, "curl/");
        } else if (s.contains("PostmanRuntime/")) {
            name = "Postman";
            version = versionAfter(s, "PostmanRuntime/");
        } else if (s.contains("python-requests/")) {
            name = "python-requests";
            version = versionAfter(s, "python-requests/");
        } else if (s.contains("okhttp/")) {
            name = "OkHttp";
            version = versionAfter(s, "okhttp/");
        } else if (s.contains("node-fetch") || s.contains("axios/") || s.contains("undici")) {
            name = "程序调用";
        }
        if (name == null) {
            return "其他";
        }
        return version == null ? name : name + " " + version;
    }

    /** e.g. "Windows 10/11", "macOS", "Android 14", "iOS 17" */
    public static String os(String ua) {
        if (ua == null || ua.isBlank()) {
            return "未知";
        }
        String s = ua;
        if (s.contains("Windows NT 10.0")) return "Windows 10/11";
        if (s.contains("Windows NT 6.3")) return "Windows 8.1";
        if (s.contains("Windows NT 6.1")) return "Windows 7";
        if (s.contains("Windows")) return "Windows";
        if (s.contains("Android")) {
            String v = versionAfter(s, "Android ");
            return v == null ? "Android" : "Android " + v;
        }
        if (s.contains("iPhone") || s.contains("iPad") || s.contains("iPod")) {
            String v = versionAfter(s, "OS ");
            return v == null ? "iOS" : "iOS " + v;
        }
        if (s.contains("Mac OS X") || s.contains("Macintosh")) return "macOS";
        if (s.contains("CrOS")) return "ChromeOS";
        if (s.contains("Linux")) return "Linux";
        if (s.contains("curl/") || s.contains("python-requests") || s.contains("okhttp")
                || s.contains("PostmanRuntime") || s.contains("node-fetch") || s.contains("axios")) {
            return "服务端";
        }
        return "其他";
    }

    /** e.g. "Desktop", "Mobile", "Tablet", "Bot", "Other" */
    public static String device(String ua) {
        if (ua == null || ua.isBlank()) {
            return "未知";
        }
        String s = ua;
        String lower = s.toLowerCase();
        if (lower.contains("bot") || lower.contains("spider") || lower.contains("crawler")
                || lower.contains("curl/") || lower.contains("python-requests") || lower.contains("okhttp")
                || lower.contains("postmanruntime") || lower.contains("node-fetch")
                || lower.contains("axios") || lower.contains("wget/")) {
            return "Bot";
        }
        if (s.contains("iPad") || s.contains("Tablet") || s.contains("PlayBook")) return "Tablet";
        if (s.contains("iPhone") || s.contains("iPod") || s.contains("Mobile")
                || s.contains("Android") || s.contains("Windows Phone")) return "Mobile";
        if (s.contains("Windows") || s.contains("Mac OS X") || s.contains("Macintosh")
                || s.contains("Linux") || s.contains("CrOS")) return "Desktop";
        return "Other";
    }

    private static String versionAfter(String source, String marker) {
        int i = source.indexOf(marker);
        if (i < 0) {
            return null;
        }
        Matcher m = VERSION.matcher(source.substring(i + marker.length()));
        return m.find() ? m.group(1) : null;
    }

    public static String trim(String s, int max) {
        if (s == null) {
            return null;
        }
        String v = s.trim();
        if (v.isEmpty()) {
            return null;
        }
        return v.length() <= max ? v : v.substring(0, max);
    }
}
