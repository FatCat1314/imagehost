package com.imgbed.web;

import com.imgbed.security.AuthUser;
import com.imgbed.config.AppProperties;
import com.imgbed.service.AdminService;
import com.imgbed.service.ImageService;
import com.imgbed.service.RankService;
import com.imgbed.service.SettingsService;
import com.imgbed.service.SsoService;
import com.imgbed.service.TurnstileService;
import com.imgbed.web.dto.Dtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Admin endpoints. SSO settings under {@code /settings/**} are SUPER_ADMIN-only
 * (see SecurityConfig) since they change how the whole site authenticates.
 */
@Slf4j
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final ImageService imageService;
    private final RankService rankService;
    private final SettingsService settings;
    private final SsoService sso;
    private final TurnstileService turnstile;
    private final AppProperties props;

    @GetMapping("/stats")
    public ResponseEntity<StatsRes> stats() {
        return ResponseEntity.ok(adminService.stats());
    }

    @GetMapping("/users")
    public ResponseEntity<PageRes<UserDto>> users(@RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.listUsers(keyword, page, size));
    }

    @GetMapping("/users/{id}")
    public ResponseEntity<UserDto> user(@PathVariable Long id) {
        return ResponseEntity.ok(adminService.user(id));
    }

    @PatchMapping("/users/{id}")
    public ResponseEntity<UserDto> updateUser(@AuthenticationPrincipal AuthUser actor, @PathVariable Long id,
                                              @Valid @RequestBody AdminUserUpdateReq req) {
        return ResponseEntity.ok(adminService.updateUser(actor.id(), id, req));
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<AdminUserDeleteRes> deleteUser(@AuthenticationPrincipal AuthUser actor,
                                                         @PathVariable Long id) {
        return ResponseEntity.ok(adminService.deleteUser(actor.id(), id));
    }

    @GetMapping("/images")
    public ResponseEntity<PageRes<ImageDto>> images(@RequestParam(required = false) Long ownerId,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "24") int size) {
        return ResponseEntity.ok(imageService.adminList(ownerId, keyword, page, size));
    }

    @GetMapping("/logs")
    public ResponseEntity<PageRes<AccessLogDto>> logs(@RequestParam(required = false) Long ownerId,
                                                      @RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.logs(ownerId, page, size));
    }

    @GetMapping("/ranks")
    public ResponseEntity<RanksRes> ranks(@RequestParam(defaultValue = "180") int days,
                                          @RequestParam(defaultValue = "20") int limit,
                                          @RequestParam(required = false) Long from,
                                          @RequestParam(required = false) Long to) {
        return ResponseEntity.ok(rankService.ranks(days, limit, from, to));
    }

    // ------------------------------------------------------------ SSO settings    /** Current SSO settings (DB overrides + env fallbacks). The secret is never returned. */
    @GetMapping("/settings/sso")
    public ResponseEntity<Map<String, Object>> ssoSettings() {
        SettingsService.EffectiveSso s = settings.effectiveSso();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", s.enabled());
        body.put("name", s.name());
        body.put("issuer", s.issuer());
        body.put("clientId", s.clientId());
        body.put("hasClientSecret", !s.clientSecret().isBlank());
        body.put("scopes", s.scopes());
        body.put("redirectUri", sso.redirectUri());
        body.put("authorizeEndpoint", s.authorizeEndpoint());
        body.put("tokenEndpoint", s.tokenEndpoint());
        body.put("userinfoEndpoint", s.userinfoEndpoint());
        body.put("ready", sso.ready());
        body.put("provider", props.getSso().getProvider());
        return ResponseEntity.ok(body);
    }

    /**
     * Updates SSO settings. Blank/absent {@code clientSecret} keeps the stored value;
     * {@code clearClientSecret=true} removes it. Takes effect immediately (no restart).
     */
    @PutMapping("/settings/sso")
    public ResponseEntity<Map<String, Object>> updateSsoSettings(@RequestBody Map<String, Object> req) {
        String issuer = str(req.get("issuer")).trim();
        if (!issuer.isEmpty() && !issuer.startsWith("http://") && !issuer.startsWith("https://")) {
            throw ApiException.badRequest("Issuer 必须是 http(s) 地址");
        }

        if (req.containsKey("enabled")) {
            settings.put(SettingsService.KEY_SSO_ENABLED, String.valueOf(Boolean.TRUE.equals(req.get("enabled")) || "true".equalsIgnoreCase(str(req.get("enabled")))));
        }
        if (req.containsKey("name")) {
            String name = str(req.get("name")).trim();
            settings.put(SettingsService.KEY_SSO_NAME, name.isEmpty() ? "SSO 登录" : name);
        }
        if (req.containsKey("issuer")) {
            settings.put(SettingsService.KEY_SSO_ISSUER, issuer);
        }
        if (req.containsKey("clientId")) {
            settings.put(SettingsService.KEY_SSO_CLIENT_ID, str(req.get("clientId")).trim());
        }
        if (req.containsKey("clientSecret") && !str(req.get("clientSecret")).isBlank()) {
            settings.put(SettingsService.KEY_SSO_CLIENT_SECRET, str(req.get("clientSecret")).trim());
        }
        if (Boolean.TRUE.equals(req.get("clearClientSecret"))) {
            settings.put(SettingsService.KEY_SSO_CLIENT_SECRET, "");
        }
        if (req.containsKey("scopes")) {
            String scopes = str(req.get("scopes")).trim();
            settings.put(SettingsService.KEY_SSO_SCOPES, scopes.isEmpty() ? "openid profile email" : scopes);
        }
        if (req.containsKey("authorizeEndpoint")) {
            settings.put(SettingsService.KEY_SSO_AUTHORIZE_ENDPOINT, str(req.get("authorizeEndpoint")).trim());
        }
        if (req.containsKey("tokenEndpoint")) {
            settings.put(SettingsService.KEY_SSO_TOKEN_ENDPOINT, str(req.get("tokenEndpoint")).trim());
        }
        if (req.containsKey("userinfoEndpoint")) {
            settings.put(SettingsService.KEY_SSO_USERINFO_ENDPOINT, str(req.get("userinfoEndpoint")).trim());
        }

        sso.invalidateEndpoints();
        log.info("[admin] SSO settings updated, enabled-ready={}", sso.ready());
        return ssoSettings();
    }

    // -------------------------------------------------------- Turnstile settings

    /** Current Turnstile settings. The secret key is never returned. */
    @GetMapping("/settings/turnstile")
    public ResponseEntity<Map<String, Object>> turnstileSettings() {
        SettingsService.EffectiveTurnstile t = settings.effectiveTurnstile();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", t.enabled());
        body.put("siteKey", t.siteKey());
        body.put("hasSecretKey", !t.secretKey().isBlank());
        body.put("ready", turnstile.enabled());
        return ResponseEntity.ok(body);
    }

    /** Updates Turnstile settings. Blank/absent {@code secretKey} keeps the stored value. */
    @PutMapping("/settings/turnstile")
    public ResponseEntity<Map<String, Object>> updateTurnstileSettings(@RequestBody Map<String, Object> req) {
        if (req.containsKey("enabled")) {
            settings.put(SettingsService.KEY_TURNSTILE_ENABLED,
                    String.valueOf(Boolean.TRUE.equals(req.get("enabled")) || "true".equalsIgnoreCase(str(req.get("enabled")))));
        }
        if (req.containsKey("siteKey")) {
            settings.put(SettingsService.KEY_TURNSTILE_SITE_KEY, str(req.get("siteKey")).trim());
        }
        if (req.containsKey("secretKey") && !str(req.get("secretKey")).isBlank()) {
            settings.put(SettingsService.KEY_TURNSTILE_SECRET_KEY, str(req.get("secretKey")).trim());
        }
        if (Boolean.TRUE.equals(req.get("clearSecretKey"))) {
            settings.put(SettingsService.KEY_TURNSTILE_SECRET_KEY, "");
        }
        log.info("[admin] Turnstile settings updated, ready={}", turnstile.enabled());
        return turnstileSettings();
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

    /** Probes {@code {issuer}/.well-known/openid-configuration} without saving anything. */
    @PostMapping("/settings/sso/test")
    public ResponseEntity<Map<String, Object>> testSso(@RequestBody Map<String, Object> req) {
        String issuer = String.valueOf(req.getOrDefault("issuer", "")).trim();
        if (issuer.endsWith("/")) {
            issuer = issuer.substring(0, issuer.length() - 1);
        }
        if (!issuer.startsWith("http://") && !issuer.startsWith("https://")) {
            throw ApiException.badRequest("Issuer 必须是 http(s) 地址");
        }
        return ResponseEntity.ok(sso.probeIssuer(issuer));
    }
}
