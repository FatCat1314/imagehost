package com.imgbed.service;

import com.imgbed.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Site-level dynamic settings stored in the {@code settings} table, editable from the
 * admin panel. Values stored here <b>override</b> the {@code application.yml} / environment
 * defaults; an absent row falls back to the environment value, so existing deployments
 * configured via env vars keep working unchanged.
 *
 * <p>Reads are cached for a few seconds (SQLite is cheap but the login page hits this on
 * every request); writes invalidate the cache immediately.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettingsService {

    public static final String KEY_SSO_ENABLED = "sso.enabled";
    public static final String KEY_SSO_NAME = "sso.name";
    public static final String KEY_SSO_ISSUER = "sso.issuer";
    public static final String KEY_SSO_CLIENT_ID = "sso.client-id";
    public static final String KEY_SSO_CLIENT_SECRET = "sso.client-secret";
    public static final String KEY_SSO_SCOPES = "sso.scopes";
    public static final String KEY_SSO_REDIRECT_URI = "sso.redirect-uri";
    public static final String KEY_SSO_AUTHORIZE_ENDPOINT = "sso.authorize-endpoint";
    public static final String KEY_SSO_TOKEN_ENDPOINT = "sso.token-endpoint";
    public static final String KEY_SSO_USERINFO_ENDPOINT = "sso.userinfo-endpoint";

    public static final String KEY_TURNSTILE_ENABLED = "turnstile.enabled";
    public static final String KEY_TURNSTILE_SITE_KEY = "turnstile.site-key";
    public static final String KEY_TURNSTILE_SECRET_KEY = "turnstile.secret-key";

    private static final long CACHE_TTL_MS = 5_000;

    private final JdbcTemplate jdbc;
    private final AppProperties props;

    private final Map<String, String> cache = new ConcurrentHashMap<>();
    private volatile long cacheAt = 0;

    /** Stored override for a key, or empty when unset (caller falls back to env). */
    public Optional<String> get(String key) {
        Map<String, String> snap = snapshot();
        String v = snap.get(key);
        return v == null || v.isBlank() ? Optional.empty() : Optional.of(v);
    }

    public Map<String, String> allSso() {
        Map<String, String> out = new LinkedHashMap<>();
        snapshot().forEach((k, v) -> {
            if (k.startsWith("sso.") && v != null && !v.isBlank()) {
                out.put(k, v);
            }
        });
        return out;
    }

    public void put(String key, String value) {
        jdbc.execute("INSERT INTO settings(key,value,updated_at) VALUES('" + esc(key) + "','" + esc(value == null ? "" : value) + "','" + Instant.now() + "') "
                + "ON CONFLICT(key) DO UPDATE SET value=excluded.value, updated_at=excluded.updated_at");
        invalidate();
    }

    public void invalidate() {
        cacheAt = 0;
        cache.clear();
    }

    /** Effective SSO config: DB overrides win over environment/application.yml defaults. */
    public EffectiveSso effectiveSso() {
        AppProperties.Sso s = props.getSso();
        Map<String, String> snap = snapshot();
        return new EffectiveSso(
                bool(snap.get(KEY_SSO_ENABLED), s.isEnabled()),
                text(snap.get(KEY_SSO_NAME), s.getName()),
                text(snap.get(KEY_SSO_ISSUER), s.getIssuer()),
                text(snap.get(KEY_SSO_CLIENT_ID), s.getClientId()),
                text(snap.get(KEY_SSO_CLIENT_SECRET), s.getClientSecret()),
                text(snap.get(KEY_SSO_SCOPES), s.getScopes()),
                text(snap.get(KEY_SSO_REDIRECT_URI), s.getRedirectUri()),
                text(snap.get(KEY_SSO_AUTHORIZE_ENDPOINT), s.getAuthorizationEndpoint()),
                text(snap.get(KEY_SSO_TOKEN_ENDPOINT), s.getTokenEndpoint()),
                text(snap.get(KEY_SSO_USERINFO_ENDPOINT), s.getUserinfoEndpoint()));
    }

    /** Effective Turnstile config: DB overrides win over environment defaults. */
    public EffectiveTurnstile effectiveTurnstile() {
        AppProperties.Turnstile t = props.getTurnstile();
        Map<String, String> snap = snapshot();
        return new EffectiveTurnstile(
                bool(snap.get(KEY_TURNSTILE_ENABLED), t.isEnabled()),
                text(snap.get(KEY_TURNSTILE_SITE_KEY), t.getSiteKey()),
                text(snap.get(KEY_TURNSTILE_SECRET_KEY), t.getSecretKey()));
    }

    private Map<String, String> snapshot() {
        long now = System.currentTimeMillis();
        Map<String, String> cached = cache;
        if (now - cacheAt < CACHE_TTL_MS && !cached.isEmpty()) {
            return cached;
        }
        synchronized (this) {
            if (System.currentTimeMillis() - cacheAt < CACHE_TTL_MS && !cache.isEmpty()) {
                return cache;
            }
            Map<String, String> fresh = new ConcurrentHashMap<>();
            try {
                jdbc.query("SELECT key, value FROM settings", rs -> {
                    fresh.put(rs.getString(1), rs.getString(2));
                });
            } catch (Exception e) {
                log.warn("[settings] read failed, using env defaults: {}", e.getMessage());
            }
            cache.clear();
            cache.putAll(fresh);
            cacheAt = System.currentTimeMillis();
            return cache;
        }
    }

    private static boolean bool(String v, boolean fallback) {
        return v == null || v.isBlank() ? fallback : v.trim().equalsIgnoreCase("true") || v.trim().equals("1");
    }

    private static String text(String v, String fallback) {
        return v == null || v.isBlank() ? fallback : v;
    }

    private static String esc(String v) {
        return v == null ? "" : v.replace("'", "''");
    }

    /** Fully resolved SSO configuration used by {@link SsoService}. */
    public record EffectiveSso(boolean enabled, String name, String issuer, String clientId,
                               String clientSecret, String scopes, String redirectUri,
                               String authorizeEndpoint, String tokenEndpoint, String userinfoEndpoint) {
    }

    /** Fully resolved Turnstile configuration used by {@link TurnstileService}. */
    public record EffectiveTurnstile(boolean enabled, String siteKey, String secretKey) {
    }
}
