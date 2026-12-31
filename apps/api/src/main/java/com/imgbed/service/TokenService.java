package com.imgbed.service;

import com.imgbed.domain.ApiToken;
import com.imgbed.domain.User;
import com.imgbed.repo.ApiTokenRepository;
import com.imgbed.repo.UserRepository;
import com.imgbed.web.ApiException;
import com.imgbed.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TokenService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String PREFIX = "ih_";

    private final ApiTokenRepository tokens;
    private final UserRepository users;

    public static String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    @Transactional
    public TokenCreatedRes create(Long userId, TokenCreateReq req) {
        User user = users.findById(userId).orElseThrow(() -> ApiException.unauthorized("用户不存在"));
        if (!user.isApiEnabled()) {
            throw ApiException.forbidden("API 上传权限未开放，请联系管理员");
        }
        byte[] buf = new byte[24];
        RANDOM.nextBytes(buf);
        String raw = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(buf);

        ApiToken token = new ApiToken();
        token.setOwnerId(userId);
        token.setName(req.name().trim());
        token.setTokenHash(sha256(raw));
        token.setTokenPrefix(raw.substring(0, Math.min(12, raw.length())));
        if (req.expiresDays() != null && req.expiresDays() > 0) {
            token.setExpiresAt(Instant.now().plus(req.expiresDays(), ChronoUnit.DAYS));
        }
        tokens.save(token);
        return new TokenCreatedRes(token.getId(), token.getName(), raw, token.getExpiresAt());
    }

    @Transactional(readOnly = true)
    public List<TokenDto> list(Long userId) {
        return tokens.findByOwnerIdOrderByCreatedAtDesc(userId).stream()
                .map(t -> new TokenDto(t.getId(), t.getName(), t.getTokenPrefix(), t.isEnabled(),
                        t.getLastUsedAt(), t.getExpiresAt(), t.getCreatedAt()))
                .toList();
    }

    @Transactional
    public void delete(Long userId, Long id) {
        ApiToken token = tokens.findByIdAndOwnerId(id, userId)
                .orElseThrow(() -> ApiException.notFound("Token 不存在"));
        tokens.delete(token);
    }

    @Transactional
    public TokenVerifyRes verify(String raw) {
        ApiToken token = tokens.findByTokenHashAndEnabledTrue(sha256(raw.trim()))
                .orElse(null);
        if (token == null) {
            return new TokenVerifyRes(false, null, null, "token 无效");
        }
        if (token.getExpiresAt() != null && token.getExpiresAt().isBefore(Instant.now())) {
            return new TokenVerifyRes(false, null, null, "token 已过期");
        }
        User user = users.findById(token.getOwnerId()).orElse(null);
        if (user == null || !user.isEnabled()) {
            return new TokenVerifyRes(false, null, null, "账号不可用");
        }
        if (!user.isApiEnabled()) {
            return new TokenVerifyRes(false, null, null, "API 上传权限已被关闭");
        }
        token.setLastUsedAt(Instant.now());
        tokens.save(token);
        return new TokenVerifyRes(true, user.getId(), user.getUsername(), "ok");
    }
}
