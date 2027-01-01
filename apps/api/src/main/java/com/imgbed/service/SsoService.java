package com.imgbed.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.imgbed.config.AppProperties;
import com.imgbed.web.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Generic OpenID Connect authorization-code client. The effective configuration comes from
 * {@link SettingsService} (admin-panel values override the {@code app.sso.*} environment defaults),
 * so any standard OIDC provider can be plugged in without a redeploy.
 *
 * <p>Endpoints come from {@code {issuer}/.well-known/openid-configuration} and are cached; if discovery
 * is unreachable, {@code {issuer}/oauth/authorize|token|userinfo}-style fallbacks are used, and explicit
 * endpoint overrides always win. PKCE (S256) and the one-time {@code state} are always sent.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SsoService {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration DISCOVERY_TTL = Duration.ofMinutes(10);

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final AppProperties props;
    private final SettingsService settings;
    private final ObjectMapper json;

    private final SecureRandom random = new SecureRandom();

    /** Anti-CSRF values handed to the provider, together with their PKCE verifier. */
    private final Map<String, PendingState> states = new ConcurrentHashMap<>();
    /** One-time codes that carry a finished SSO login back to the SPA. */
    private final Map<String, PendingLogin> pendingLogins = new ConcurrentHashMap<>();

    private volatile Endpoints endpoints;
    private volatile Instant endpointsAt = Instant.EPOCH;

    // ---------------------------------------------------------------- lifecycle

    public boolean ready() {
        SettingsService.EffectiveSso sso = settings.effectiveSso();
        return sso.enabled() && !sso.clientId().isBlank() && !sso.clientSecret().isBlank();
    }

    public String provider() {
        return props.getSso().getProvider();
    }

    public String label() {
        return settings.effectiveSso().name();
    }

    /** Absolute callback URL derived from {publicBaseUrl}. */
    public String redirectUri() {
        return redirectUriFor(trimTrailingSlash(props.getPublicBaseUrl()));
    }

    /** Callback for the given public base, honouring an explicitly pinned {sso.redirect-uri}. */
    public String redirectUriFor(String publicBase) {
        String pinned = settings.effectiveSso().redirectUri();
        if (pinned != null && !pinned.isBlank()) {
            return pinned;
        }
        return trimTrailingSlash(publicBase) + "/api/auth/sso/callback";
    }

    // ------------------------------------------------------------------ flow

    /** Builds the provider authorization URL together with a fresh {@code state} + PKCE challenge. */
    public String authorizeUrl() {
        return authorizeUrl(props.getPublicBaseUrl());
    }

    /** Same as {@link #authorizeUrl()} but remembering the request's own (allow-listed) public base. */
    public String authorizeUrl(String publicBase) {
        if (!ready()) {
            throw ApiException.badRequest("SSO 登录尚未配置");
        }
        Instant now = Instant.now();
        prune(now);
        String state = randomToken(24);
        String verifier = randomToken(32);
        // The callback host must match the registered app host, so the redirect_uri always
        // derives from {publicBaseUrl}; the caller's own base rides inside the state and
        // decides where the user is sent back after login.
        states.put(state, new PendingState(verifier, trimTrailingSlash(publicBase),
                now.plusSeconds(props.getSso().getStateTtlSeconds())));

        SettingsService.EffectiveSso sso = settings.effectiveSso();
        Map<String, String> q = new LinkedHashMap<>();
        q.put("client_id", sso.clientId());
        q.put("response_type", "code");
        q.put("redirect_uri", redirectUri());
        q.put("scope", sso.scopes());
        q.put("state", state);
        q.put("code_challenge", s256(verifier));
        q.put("code_challenge_method", "S256");
        return endpoints().authorize() + (endpoints().authorize().contains("?") ? "&" : "?") + form(q);
    }

    /** Validates and burns a {@code state} value, returning its pending flow data. */
    public PendingState consumeState(String state) {
        if (state == null || state.isBlank()) {
            return null;
        }
        PendingState pending = states.remove(state);
        if (pending == null || pending.expiresAt().isBefore(Instant.now())) {
            return null;
        }
        return pending;
    }

    /** The provider echoes the issuer on the callback; accept only our own. */
    public boolean verifyIssuer(String iss) {
        if (iss == null || iss.isBlank()) {
            return true;
        }
        return trimTrailingSlash(iss).equals(trimTrailingSlash(settings.effectiveSso().issuer()));
    }

    /** Exchanges an authorization code for the user's profile. */
    public SsoUser exchange(String code, String codeVerifier) {
        if (!ready()) {
            throw ApiException.badRequest("SSO 登录尚未配置");
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("grant_type", "authorization_code");
        params.put("code", code);
        params.put("redirect_uri", redirectUri());
        if (codeVerifier != null && !codeVerifier.isBlank()) {
            params.put("code_verifier", codeVerifier);
        }
        String body = form(params);

        HttpResponse<String> tokenRes = postToken(body, true);
        if (tokenRes.statusCode() == 401 || tokenRes.statusCode() == 400) {
            // Zitadel accepts client_secret_basic and client_secret_post; fall back to the latter.
            tokenRes = postToken(body, false);
        }
        if (tokenRes.statusCode() / 100 != 2) {
            log.warn("[sso] token exchange failed: {} {}", tokenRes.statusCode(), abbreviate(tokenRes.body()));
            throw ApiException.unauthorized("SSO 授权失败，请重试");
        }

        JsonNode token = read(tokenRes.body());
        String accessToken = token.path("access_token").asText("");
        String idToken = token.path("id_token").asText("");

        SsoUser fromUserInfo = accessToken.isBlank() ? null : fetchUserInfo(accessToken);
        if (fromUserInfo != null && fromUserInfo.subject() != null && !fromUserInfo.subject().isBlank()) {
            return fromUserInfo;
        }
        SsoUser fromIdToken = idToken.isBlank() ? null : fromIdToken(idToken);
        if (fromIdToken != null && !fromIdToken.subject().isBlank()) {
            return fromIdToken;
        }
        throw ApiException.unauthorized("SSO 未返回可用的用户信息");
    }

    /** Hands the SPA a short lived code so the JWT never travels in a redirect URL. */
    public String issueLoginCode(Long userId) {
        Instant now = Instant.now();
        prune(now);
        String code = randomToken(32);
        pendingLogins.put(code, new PendingLogin(userId, now.plusSeconds(120)));
        return code;
    }

    /** Resolves and burns a login code. */
    public Long consumeLoginCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        PendingLogin pending = pendingLogins.remove(code);
        if (pending == null || pending.expiresAt().isBefore(Instant.now())) {
            return null;
        }
        return pending.userId();
    }

    // ------------------------------------------------------------- internals

    private HttpResponse<String> postToken(String body, boolean basicAuth) {
        SettingsService.EffectiveSso sso = settings.effectiveSso();
        String payload = basicAuth
                ? body
                : body + "&client_id=" + enc(sso.clientId()) + "&client_secret=" + enc(sso.clientSecret());

        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(endpoints().token()))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
        if (basicAuth) {
            String creds = sso.clientId() + ":" + sso.clientSecret();
            b.header("Authorization", "Basic " + Base64.getEncoder()
                    .encodeToString(creds.getBytes(StandardCharsets.UTF_8)));
        }
        return send(b.build());
    }

    private SsoUser fetchUserInfo(String accessToken) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(endpoints().userinfo()))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> res = send(req);
            if (res.statusCode() / 100 != 2) {
                log.warn("[sso] userinfo failed: {} {}", res.statusCode(), abbreviate(res.body()));
                return null;
            }
            return toUser(read(res.body()));
        } catch (RuntimeException e) {
            log.warn("[sso] userinfo error: {}", e.getMessage());
            return null;
        }
    }

    /** Fallback: read the claims embedded in the ID token (already received over TLS from the provider). */
    private SsoUser fromIdToken(String idToken) {
        try {
            String[] parts = idToken.split("\\.");
            if (parts.length < 2) {
                return null;
            }
            String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            return toUser(read(payload));
        } catch (RuntimeException e) {
            log.warn("[sso] id_token parse error: {}", e.getMessage());
            return null;
        }
    }

    private SsoUser toUser(JsonNode n) {
        String subject = text(n, "sub");
        String email = text(n, "email");
        boolean emailVerified = n.path("email_verified").asBoolean(false);
        String username = firstNonBlank(
                text(n, "preferred_username"),
                text(n, "nickname"),
                email == null ? null : email.substring(0, Math.max(0, email.indexOf('@'))),
                text(n, "name"));
        String nickname = firstNonBlank(text(n, "name"), text(n, "preferred_username"), username);
        String avatar = firstNonBlank(text(n, "picture"), text(n, "avatar_url"));
        return new SsoUser(subject, email, emailVerified, username, nickname, avatar);
    }

    private Endpoints endpoints() {
        SettingsService.EffectiveSso sso = settings.effectiveSso();
        if (!sso.authorizeEndpoint().isBlank()
                && !sso.tokenEndpoint().isBlank()
                && !sso.userinfoEndpoint().isBlank()) {
            return new Endpoints(sso.authorizeEndpoint(), sso.tokenEndpoint(), sso.userinfoEndpoint());
        }
        Endpoints cached = endpoints;
        if (cached != null && Instant.now().isBefore(endpointsAt.plus(DISCOVERY_TTL))) {
            return cached;
        }
        Endpoints discovered = discover();
        endpoints = discovered;
        endpointsAt = Instant.now();
        return discovered;
    }

    /** Forces re-discovery after the admin panel changes the SSO configuration. */
    public void invalidateEndpoints() {
        endpoints = null;
        endpointsAt = Instant.EPOCH;
    }

    /**
     * Probes an issuer's discovery document without saving anything. Used by the admin
     * panel "test" button so a mis-typed issuer is caught before it breaks login.
     */
    public Map<String, Object> probeIssuer(String issuer) {
        Map<String, Object> out = new LinkedHashMap<>();
        String base = trimTrailingSlash(issuer);
        out.put("issuer", base);
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/.well-known/openid-configuration"))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> res = send(req);
            out.put("status", res.statusCode());
            if (res.statusCode() / 100 == 2) {
                JsonNode doc = read(res.body());
                String authorize = doc.path("authorization_endpoint").asText("");
                String token = doc.path("token_endpoint").asText("");
                String userinfo = doc.path("userinfo_endpoint").asText("");
                out.put("authorizationEndpoint", authorize);
                out.put("tokenEndpoint", token);
                out.put("userinfoEndpoint", userinfo);
                boolean ok = !authorize.isBlank() && !token.isBlank();
                out.put("ok", ok);
                out.put("message", ok ? "发现文档正常，可以直接保存启用" : "发现文档缺少端点，请手工填写端点覆盖");
            } else {
                out.put("ok", false);
                out.put("message", "发现文档返回 HTTP " + res.statusCode() + "，请核对 Issuer 地址");
            }
        } catch (RuntimeException e) {
            out.put("ok", false);
            out.put("status", 0);
            out.put("message", "无法连接该 Issuer：" + e.getMessage());
        }
        return out;
    }

    private Endpoints discover() {
        SettingsService.EffectiveSso sso = settings.effectiveSso();
        String issuer = trimTrailingSlash(sso.issuer());
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(issuer + "/.well-known/openid-configuration"))
                    .timeout(Duration.ofSeconds(6))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> res = send(req);
            if (res.statusCode() / 100 == 2) {
                JsonNode doc = read(res.body());
                String authorize = pick(doc.path("authorization_endpoint").asText(""), sso.authorizeEndpoint());
                String token = pick(doc.path("token_endpoint").asText(""), sso.tokenEndpoint());
                String userinfo = pick(doc.path("userinfo_endpoint").asText(""), sso.userinfoEndpoint());
                if (!authorize.isBlank() && !token.isBlank() && !userinfo.isBlank()) {
                    return new Endpoints(authorize, token, userinfo);
                }
                log.warn("[sso] discovery document incomplete, using issuer-relative defaults");
            } else {
                log.warn("[sso] discovery returned {}", res.statusCode());
            }
        } catch (RuntimeException e) {
            log.warn("[sso] discovery unavailable ({}), using issuer-relative defaults", e.getMessage());
        }
        // Documented Naixi Link paths, still overridable through configuration.
        return new Endpoints(
                pick(sso.authorizeEndpoint(), issuer + "/oauth/authorize"),
                pick(sso.tokenEndpoint(), issuer + "/oauth/token"),
                pick(sso.userinfoEndpoint(), issuer + "/userinfo"));
    }

    private HttpResponse<String> send(HttpRequest req) {
        try {
            return HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.badRequest("SSO 请求被中断");
        } catch (Exception e) {
            throw ApiException.badRequest("无法连接 SSO 服务商：" + e.getMessage());
        }
    }

    private JsonNode read(String body) {
        try {
            return json.readTree(body);
        } catch (Exception e) {
            throw ApiException.badRequest("SSO 返回内容无法解析");
        }
    }

    private void prune(Instant now) {
        states.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
        pendingLogins.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
    }

    private static String s256(String verifier) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String randomToken(int bytes) {
        byte[] buf = new byte[bytes];
        random.nextBytes(buf);
        StringBuilder sb = new StringBuilder();
        for (byte b : buf) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static String form(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        params.forEach((k, v) -> {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(enc(k)).append('=').append(enc(v));
        });
        return sb.toString();
    }

    private static String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }

    private static String trimTrailingSlash(String v) {
        return v != null && v.endsWith("/") ? v.substring(0, v.length() - 1) : v;
    }

    private static String pick(String preferred, String fallback) {
        return preferred != null && !preferred.isBlank() ? preferred : fallback;
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return v == null || v.isNull() ? null : v.asText(null);
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= 300 ? s : s.substring(0, 300) + "...";
    }

    public record Endpoints(String authorize, String token, String userinfo) {
    }

    public record PendingState(String verifier, String base, Instant expiresAt) {
    }

    private record PendingLogin(Long userId, Instant expiresAt) {
    }

    /** Minimal profile as returned by the provider. */
    public record SsoUser(String subject, String email, boolean emailVerified,
                          String username, String nickname, String avatar) {
    }
}
