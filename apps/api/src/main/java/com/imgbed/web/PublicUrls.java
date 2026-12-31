package com.imgbed.web;

import com.imgbed.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Resolves the public origin of the current request when its host is allow-listed,
 * falling back to {app.public-base-url}. Lets a deployment serve several domains
 * (e.g. img.fatcattech.cn and img.maau.qzz.io) with independent SSO flows.
 */
@Component
@RequiredArgsConstructor
public class PublicUrls {

    private final AppProperties props;

    /** The request's own origin when its host is allow-listed, else {publicBaseUrl}. */
    public String base(HttpServletRequest req) {
        String fallback = trimSlash(props.getPublicBaseUrl());
        if (req == null) {
            return fallback;
        }
        String host = sanitize(firstNonBlank(req.getHeader("X-Forwarded-Host"), req.getServerName()));
        if (host == null) {
            return fallback;
        }
        if (!allowedHosts().contains(host.toLowerCase(Locale.ROOT))) {
            return fallback;
        }
        // Multi-hop proxies may append values ("http,http"); keep the hop closest to us and
        // never let a malformed scheme break URI creation downstream.
        String proto = sanitize(firstNonBlank(req.getHeader("X-Forwarded-Proto"), req.getScheme()));
        if (!"http".equals(proto) && !"https".equals(proto)) {
            proto = "https";
        }
        return proto + "://" + host;
    }

    /** Keeps the last entry of a comma separated header value, trimmed and port-stripped. */
    private static String sanitize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value;
        int comma = v.lastIndexOf(',');
        if (comma >= 0) {
            v = v.substring(comma + 1);
        }
        v = v.trim();
        int colon = v.indexOf(':');
        if (colon > 0) {
            v = v.substring(0, colon);
        }
        return v.isEmpty() ? null : v;
    }

    /** Allow-listed public host names, lowercased, without scheme or port. */
    public Set<String> allowedHosts() {
        Set<String> hosts = new HashSet<>();
        String configured = props.getAllowedHosts();
        if (configured != null && !configured.isBlank()) {
            Arrays.stream(configured.split(","))
                    .map(String::trim)
                    .filter(h -> !h.isEmpty())
                    .forEach(h -> hosts.add(h.toLowerCase(Locale.ROOT)));
        }
        return hosts;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    static String trimSlash(String url) {
        if (url == null) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
