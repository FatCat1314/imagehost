package com.imgbed.service;

import com.imgbed.config.AppProperties;
import com.imgbed.domain.User;
import com.imgbed.repo.UserRepository;
import com.imgbed.security.JwtService;
import com.imgbed.web.ApiException;
import com.imgbed.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwtService;
    private final AppProperties props;
    private final TurnstileService turnstile;
    private final EmailCodeService emailCodes;
    private final SsoService sso;

    @Transactional
    public LoginRes register(RegisterReq req, String clientIp) {
        String email = req.email().trim().toLowerCase();
        assertEmailDomainAllowed(email);
        if (users.existsByUsername(req.username())) {
            throw ApiException.conflict("用户名已被占用");
        }
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("邮箱已被占用");
        }
        if (emailCodes.required()) {
            // The human check already gated /send-code; a fresh token is still honoured when present
            // (the SPA may hold one), but the mailed code is what proves mailbox ownership here.
            if (req.turnstileToken() != null && !req.turnstileToken().isBlank()) {
                turnstile.verify(req.turnstileToken(), clientIp);
            }
            emailCodes.consume(email, req.code());
        } else {
            turnstile.verify(req.turnstileToken(), clientIp);
        }
        User user = new User();
        user.setUsername(req.username());
        user.setEmail(email);
        user.setPasswordHash(encoder.encode(req.password()));
        user.setNickname(req.nickname() == null || req.nickname().isBlank() ? req.username() : req.nickname());
        user.setRole("USER");
        user.setQuotaBytes(props.getUpload().getDefaultQuotaMb() * 1024 * 1024);
        users.save(user);
        return new LoginRes(jwtService.issue(user), toDto(user));
    }

    @Transactional(readOnly = true)
    public LoginRes login(LoginReq req) {
        String account = req.account().trim();
        User user = users.findByUsername(account)
                .or(() -> users.findByEmail(account.toLowerCase()))
                .orElseThrow(() -> ApiException.unauthorized("账号或密码错误"));
        if (!encoder.matches(req.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("账号或密码错误");
        }
        if (!user.isEnabled()) {
            throw ApiException.forbidden("账号已被禁用，请联系管理员");
        }
        return new LoginRes(jwtService.issue(user), toDto(user));
    }

    /**
     * Password-less sign-in through the Naixi SSO. Unknown identities are provisioned on the fly:
     * the mailbox handed over by the provider becomes the account email and is <em>not</em> subject
     * to the qq/163/126 restriction that governs self-service signup.
     */
    @Transactional
    public LoginRes loginWithSso(SsoService.SsoUser profile) {
        if (profile == null || profile.subject() == null || profile.subject().isBlank()) {
            throw ApiException.unauthorized("奶昔 SSO 未返回用户标识");
        }
        String provider = sso.provider();
        String subject = profile.subject().trim();
        String email = normalizeEmail(profile.email());

        User user = users.findBySsoProviderAndSsoSubject(provider, subject).orElse(null);

        if (user == null && email != null) {
            User existing = users.findByEmail(email).orElse(null);
            if (existing != null) {
                if (existing.getSsoSubject() != null && !existing.getSsoSubject().equals(subject)) {
                    throw ApiException.conflict("该邮箱已绑定其他奶昔账号，请使用原账号登录");
                }
                if (existing.getSsoSubject() == null && !profile.emailVerified()) {
                    throw ApiException.conflict("该邮箱已被注册，请先用原账号密码登录");
                }
                existing.setSsoProvider(provider);
                existing.setSsoSubject(subject);
                if (profile.avatar() != null && !profile.avatar().isBlank()) {
                    existing.setAvatarUrl(profile.avatar());
                }
                user = users.save(existing);
            }
        }

        if (user == null) {
            user = users.save(newSsoUser(profile, provider, subject, email));
        }

        if (!user.isEnabled()) {
            throw ApiException.forbidden("账号已被禁用，请联系管理员");
        }
        if (profile.avatar() != null && !profile.avatar().isBlank()
                && !profile.avatar().equals(user.getAvatarUrl())) {
            user.setAvatarUrl(profile.avatar());
            user = users.save(user);
        }
        return new LoginRes(jwtService.issue(user), toDto(user));
    }

    /** Rejects self-service signups whose mailbox is not on the allow list. */
    public void assertEmailDomainAllowed(String email) {
        List<String> allowed = allowedEmailDomains();
        if (allowed.isEmpty()) {
            return;
        }
        String normalized = normalizeEmail(email);
        String domain = normalized == null || !normalized.contains("@")
                ? "" : normalized.substring(normalized.lastIndexOf('@') + 1);
        boolean ok = allowed.stream()
                .anyMatch(d -> domain.equals(d) || domain.endsWith("." + d));
        if (!ok) {
            throw ApiException.badRequest("仅支持 " + String.join(" / ", allowed.stream().map(d -> "@" + d).toList())
                    + " 邮箱注册，也可以使用 " + sso.label() + " 一键登录");
        }
    }

    public List<String> allowedEmailDomains() {
        String raw = props.getRegister().getAllowedEmailDomains();
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .map(String::toLowerCase)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private User newSsoUser(SsoService.SsoUser profile, String provider, String subject, String email) {
        User user = new User();
        user.setUsername(uniqueUsername(profile, email, provider));
        user.setEmail(uniqueEmail(email, subject, provider));
        // SSO accounts carry an unusable random password so password login can never succeed.
        user.setPasswordHash(encoder.encode(randomSecret()));
        user.setNickname(firstNonBlank(profile.nickname(), profile.username(), user.getUsername()));
        user.setRole("USER");
        user.setQuotaBytes(props.getUpload().getDefaultQuotaMb() * 1024 * 1024);
        user.setSsoProvider(provider);
        user.setSsoSubject(subject);
        user.setAvatarUrl(profile.avatar());
        return user;
    }

    private String uniqueUsername(SsoService.SsoUser profile, String email, String provider) {
        String base = slug(firstNonBlank(profile.username(), localPart(email), provider));
        if (base.length() > 24) {
            base = base.substring(0, 24);
        }
        String candidate = base;
        for (int i = 0; i < 30 && users.existsByUsername(candidate); i++) {
            candidate = base + "_" + (1000 + RANDOM.nextInt(9000));
        }
        if (users.existsByUsername(candidate)) {
            candidate = base + "_" + System.currentTimeMillis() % 100000;
        }
        return candidate;
    }

    private String uniqueEmail(String email, String subject, String provider) {
        if (email != null) {
            return email;
        }
        String safeSubject = subject.replaceAll("[^a-zA-Z0-9]", "");
        if (safeSubject.length() > 40) {
            safeSubject = safeSubject.substring(0, 40);
        }
        String fallback = safeSubject + "@" + provider + "-sso.local";
        if (users.existsByEmail(fallback)) {
            fallback = safeSubject + "+" + System.currentTimeMillis() + "@" + provider + "-sso.local";
        }
        return fallback;
    }

    private static String slug(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase().replaceAll("[^a-z0-9_]", "_").replaceAll("_+", "_");
        s = s.replaceAll("^_+|_+$", "");
        if (s.length() > 32) {
            s = s.substring(0, 32);
        }
        if (s.length() < 3) {
            s = "u" + s + Integer.toHexString(RANDOM.nextInt(0xFFFF));
        }
        if (!Character.isLetterOrDigit(s.charAt(0))) {
            s = "u" + s;
        }
        return s.length() > 32 ? s.substring(0, 32) : s;
    }

    private static String randomSecret() {
        byte[] buf = new byte[24];
        RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static String normalizeEmail(String email) {
        return email == null || email.isBlank() ? null : email.trim().toLowerCase();
    }

    private static String localPart(String email) {
        if (email == null || !email.contains("@")) {
            return email;
        }
        return email.substring(0, email.lastIndexOf('@'));
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    @Transactional(readOnly = true)
    public UserDto me(Long userId) {
        return toDto(require(userId));
    }

    /** Issues a fresh JWT for an already authenticated user (used by the SSO code exchange). */
    @Transactional(readOnly = true)
    public LoginRes session(Long userId) {
        User user = require(userId);
        if (!user.isEnabled()) {
            throw ApiException.forbidden("账号已被禁用，请联系管理员");
        }
        return new LoginRes(jwtService.issue(user), toDto(user));
    }

    @Transactional
    public UserDto updateProfile(Long userId, UpdateProfileReq req) {
        User user = require(userId);
        if (req.nickname() != null && !req.nickname().isBlank()) {
            user.setNickname(req.nickname().trim());
        }
        if (req.email() != null && !req.email().equals(user.getEmail())) {
            assertEmailDomainAllowed(req.email());
            if (users.existsByEmail(req.email())) {
                throw ApiException.conflict("邮箱已被占用");
            }
            user.setEmail(req.email());
        }
        if (req.copyFormat() != null && !req.copyFormat().isBlank()) {
            user.setCopyFormat(normalizeCopyFormat(req.copyFormat()));
        }
        return toDto(users.save(user));
    }

    /** Accepted values for {@code User.copyFormat}; anything else falls back to the plain URL. */
    private static final Set<String> COPY_FORMATS = Set.of("url", "markdown", "html", "bbcode", "thumb");

    private static String normalizeCopyFormat(String raw) {
        String v = raw.trim().toLowerCase(Locale.ROOT);
        if (!COPY_FORMATS.contains(v)) {
            throw ApiException.badRequest("不支持的复制格式：" + raw);
        }
        return v;
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordReq req) {
        User user = require(userId);
        if (!encoder.matches(req.oldPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("原密码不正确");
        }
        user.setPasswordHash(encoder.encode(req.newPassword()));
        users.save(user);
    }

    /** Resets a forgotten password after the mailbox has been verified by a single-use code. */
    @Transactional
    public void resetPassword(ResetPasswordReq req) {
        String email = req.email().trim().toLowerCase();
        User user = users.findByEmail(email).orElse(null);
        if (user == null) {
            // Same wording as a bad code so callers cannot enumerate registered addresses.
            throw ApiException.badRequest("邮箱或验证码不正确");
        }
        if (!user.isEnabled()) {
            throw ApiException.forbidden("账号已被禁用，请联系管理员");
        }
        if (encoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("新密码不能与原密码相同");
        }
        emailCodes.consumeResetCode(email, req.code());
        user.setPasswordHash(encoder.encode(req.newPassword()));
        users.save(user);
    }

    public User require(Long userId) {
        return users.findById(userId).orElseThrow(() -> ApiException.unauthorized("用户不存在"));
    }

    public static UserDto toDto(User u) {
        return new UserDto(u.getId(), u.getUsername(), u.getEmail(), u.getNickname(), u.getRole(),
                u.isEnabled(), u.isApiEnabled(), u.getQuotaBytes(), u.getUsedBytes(), u.getCreatedAt(),
                u.getAvatarUrl(), u.getSsoProvider(),
                u.getCopyFormat() == null ? "url" : u.getCopyFormat());
    }
}
