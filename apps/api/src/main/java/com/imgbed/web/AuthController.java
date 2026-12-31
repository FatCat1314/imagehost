package com.imgbed.web;

import com.imgbed.config.AppProperties;
import com.imgbed.security.AuthUser;
import com.imgbed.service.AuthService;
import com.imgbed.service.EmailCodeService;
import com.imgbed.service.SsoService;
import com.imgbed.service.TurnstileService;
import com.imgbed.web.dto.Dtos.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final EmailCodeService emailCodes;
    private final TurnstileService turnstile;
    private final SsoService ssoService;
    private final AppProperties props;
    private final PublicUrls publicUrls;

    /** Step 1 of registration: verify the Turnstile challenge, then mail a 6-digit code. */
    @PostMapping("/send-code")
    public ResponseEntity<SendCodeRes> sendCode(@Valid @RequestBody SendCodeReq req, HttpServletRequest http) {
        authService.assertEmailDomainAllowed(req.email());
        turnstile.verify(req.turnstileToken(), clientIp(http));
        int ttl = emailCodes.issue(req.email(), clientIp(http));
        return ResponseEntity.ok(new SendCodeRes("验证码已发送，请查收邮件", ttl, props.getRegister().getResendSeconds()));
    }

    @PostMapping("/register")
    public ResponseEntity<LoginRes> register(@Valid @RequestBody RegisterReq req, HttpServletRequest http) {
        return ResponseEntity.ok(authService.register(req, clientIp(http)));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginRes> login(@Valid @RequestBody LoginReq req) {
        return ResponseEntity.ok(authService.login(req));
    }

    /** Step 1 of password recovery: Turnstile-gated mail with a uniform response to avoid enumeration. */
    @PostMapping("/reset/send-code")
    public ResponseEntity<SendCodeRes> sendResetCode(@Valid @RequestBody ResetSendCodeReq req, HttpServletRequest http) {
        turnstile.verify(req.turnstileToken(), clientIp(http));
        int ttl = emailCodes.issueResetCode(req.email(), clientIp(http));
        return ResponseEntity.ok(new SendCodeRes("如果该邮箱已注册，验证码已发送，请查收邮件",
                ttl, props.getRegister().getResendSeconds()));
    }

    @PostMapping("/reset/password")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordReq req) {
        authService.resetPassword(req);
        return ResponseEntity.ok(Map.of("message", "密码已重置，请使用新密码登录"));
    }

    // ------------------------------------------------------------- Naixi SSO

    /** Kicks off the OpenID Connect authorization-code flow from the domain the user is on. */
    @GetMapping("/sso/authorize")
    public ResponseEntity<Void> ssoAuthorize(HttpServletRequest http) {
        return redirect(ssoService.authorizeUrl(publicUrls.base(http)));
    }

    /**
     * Provider callback. The JWT never travels inside a URL: we mint a single-use code and
     * hand it to the SPA, which trades it for the token over HTTPS.
     */
    @GetMapping("/sso/callback")
    public ResponseEntity<Void> ssoCallback(@RequestParam(required = false) String code,
                                            @RequestParam(required = false) String state,
                                            @RequestParam(required = false) String iss,
                                            @RequestParam(required = false) String error,
                                            @RequestParam(name = "error_description", required = false) String errorDescription,
                                            HttpServletRequest http) {
        // Last-resort target built from the configured base only; never throws.
        String fallback = com.imgbed.web.PublicUrls.trimSlash(props.getPublicBaseUrl()) + "/login";
        try {
            return doSsoCallback(code, state, iss, error, errorDescription, http);
        } catch (Exception e) {
            return redirect(fallback + "?sso_error=" + enc("登录失败，请稍后重试"));
        }
    }

    private ResponseEntity<Void> doSsoCallback(String code, String state, String iss, String error,
                                               String errorDescription, HttpServletRequest http) {
        String target = publicUrls.base(http) + "/login";
        if (error != null && !error.isBlank()) {
            return redirect(target + "?sso_error=" + enc(errorDescription == null ? error : errorDescription));
        }
        SsoService.PendingState pending = ssoService.consumeState(state);
        if (pending == null) {
            return redirect(target + "?sso_error=" + enc("登录状态已失效，请重新发起"));
        }
        // Return the user to the domain where the flow started (state carries it; the
        // callback itself may have landed on the app's registered host).
        String origin = pending.base() != null && !pending.base().isBlank()
                ? pending.base() : publicUrls.base(http);
        target = origin + "/login";
        if (!ssoService.verifyIssuer(iss)) {
            return redirect(target + "?sso_error=" + enc("授权来源校验失败，请重新发起"));
        }
        if (code == null || code.isBlank()) {
            return redirect(target + "?sso_error=" + enc("未收到授权码，请重试"));
        }
        try {
            SsoService.SsoUser profile = ssoService.exchange(code, pending.verifier());
            LoginRes res = authService.loginWithSso(profile);
            return redirect(target + "?sso_code=" + ssoService.issueLoginCode(res.user().id()));
        } catch (com.imgbed.web.ApiException e) {
            return redirect(target + "?sso_error=" + enc(e.getMessage()));
        } catch (RuntimeException e) {
            return redirect(target + "?sso_error=" + enc("登录失败，请稍后重试"));
        }
    }

    /** Trades the one-time code for a JWT. */
    @PostMapping("/sso/exchange")
    public ResponseEntity<LoginRes> ssoExchange(@Valid @RequestBody SsoExchangeReq req) {
        Long userId = ssoService.consumeLoginCode(req.code());
        if (userId == null) {
            throw com.imgbed.web.ApiException.unauthorized("登录已过期，请重新发起");
        }
        return ResponseEntity.ok(authService.session(userId));
    }

    @GetMapping("/me")
    public ResponseEntity<UserDto> me(@AuthenticationPrincipal AuthUser user) {
        return ResponseEntity.ok(authService.me(user.id()));
    }

    @PatchMapping("/me")
    public ResponseEntity<UserDto> update(@AuthenticationPrincipal AuthUser user,
                                          @Valid @RequestBody UpdateProfileReq req) {
        return ResponseEntity.ok(authService.updateProfile(user.id(), req));
    }

    @PostMapping("/password")
    public ResponseEntity<Map<String, String>> changePassword(@AuthenticationPrincipal AuthUser user,
                                                              @Valid @RequestBody ChangePasswordReq req) {
        authService.changePassword(user.id(), req);
        return ResponseEntity.ok(Map.of("message", "密码已更新"));
    }

    /** Stateless JWT: logout is a client-side token drop. Kept for API symmetry. */
    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout() {
        return ResponseEntity.ok(Map.of("message", "已退出登录"));
    }

    /** Behaves like Express' trust proxy: honour the first X-Forwarded-For hop when present. */
    private static String clientIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = req.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return req.getRemoteAddr();
    }

    private static ResponseEntity<Void> redirect(String url) {
        return ResponseEntity.status(302).location(URI.create(url)).build();
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
