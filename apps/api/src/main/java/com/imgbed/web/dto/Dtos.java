package com.imgbed.web.dto;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

/** All request/response payloads in one place to keep the contract easy to scan. */
public final class Dtos {

    private Dtos() {
    }

    // ---------- auth ----------

    public record RegisterReq(
            @NotBlank @Pattern(regexp = "^[a-zA-Z0-9_]{3,32}$", message = "需为 3-32 位字母数字下划线") String username,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 64, message = "长度需为 6-64 位") String password,
            @Size(max = 60) String nickname,
            @Size(max = 6) String code,
            String turnstileToken) {
    }

    /** Sends a registration verification code (guarded by Turnstile). */
    public record SendCodeReq(@NotBlank @Email String email, String turnstileToken) {
    }

    public record SendCodeRes(String message, int ttlSeconds, int resendSeconds) {
    }

    /** Step 1 of password recovery: mail a 6-digit code to a registered address. */
    public record ResetSendCodeReq(@NotBlank @Email String email, String turnstileToken) {
    }

    /** Step 2 of password recovery: exchange the mailed code for a new password. */
    public record ResetPasswordReq(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 6) String code,
            @NotBlank @Size(min = 6, max = 64, message = "长度需为 6-64 位") String newPassword) {
    }

    public record LoginReq(@NotBlank String account, @NotBlank String password) {
    }

    /** One-time code handed to the SPA after a successful SSO round-trip. */
    public record SsoExchangeReq(@NotBlank String code) {
    }

    public record LoginRes(String token, UserDto user) {
    }

    public record UserDto(Long id, String username, String email, String nickname, String role,
                          boolean enabled, boolean apiEnabled, long quotaBytes, long usedBytes,
                          Instant createdAt, String avatarUrl, String ssoProvider, String copyFormat) {
    }

    public record UpdateProfileReq(@Size(max = 60) String nickname, @Email String email,
                                   @Pattern(regexp = "url|markdown|html|bbcode|thumb",
                                           message = "复制格式仅支持 url / markdown / html / bbcode / thumb")
                                   String copyFormat) {
    }

    /** Result of deleting an account: images are intentionally kept. */
    public record AdminUserDeleteRes(Long id, String username, long imagesKept, String message) {
    }

    public record ChangePasswordReq(@NotBlank String oldPassword,
                                    @NotBlank @Size(min = 6, max = 64, message = "长度需为 6-64 位") String newPassword) {
    }

    // ---------- image ----------

    public record ImageDto(Long id, String name, String url, String thumbUrl, String ext, String mimeType,
                           long sizeBytes, Integer width, Integer height, Long albumId,
                           boolean publicVisible, long views, Instant createdAt,
                           Long ownerId, String ownerName,
                           String uploadIp, String uploadIpChain, String uploadBrowser,
                           String uploadOs, String uploadUa) {
    }

    public record UpdateImageReq(@Size(max = 255) String name, Long albumId, Boolean publicVisible) {
    }

    public record BatchDeleteReq(@NotEmpty List<Long> ids) {
    }

    public record DeleteRes(int deleted, long freedBytes, List<String> keys) {
    }

    // ---------- album ----------

    public record AlbumDto(Long id, String name, String description, String coverUrl,
                           long imageCount, Instant createdAt) {
    }

    public record AlbumReq(@NotBlank @Size(max = 80) String name, @Size(max = 255) String description) {
    }

    // ---------- token ----------

    public record TokenDto(Long id, String name, String prefix, boolean enabled,
                           Instant lastUsedAt, Instant expiresAt, Instant createdAt) {
    }

    public record TokenCreateReq(@NotBlank @Size(max = 80) String name,
                                 @Min(0) @Max(3650) Integer expiresDays) {
    }

    public record TokenCreatedRes(Long id, String name, String token, Instant expiresAt) {
    }

    // ---------- admin ----------

    public record AdminUserUpdateReq(Boolean enabled, String role, Long quotaBytes,
                                     Boolean apiEnabled, String nickname) {
    }

    public record StatsRes(long users, long images, long totalBytes, long todayUploads,
                           long todayViews, long totalViews) {
    }

    public record AccessLogDto(Long id, Long imageId, Long ownerId, String ownerName,
                               String imageName, String host, String ip, String referer,
                               String userAgent, String browser, String os, String device,
                               Instant createdAt) {
    }

    public record RankItem(String label, long count, String url) {
    }

    public record RanksRes(int days, int retentionDays, long totalViews,
                           List<RankItem> host, List<RankItem> ip, List<RankItem> referer,
                           List<RankItem> image, List<RankItem> browser, List<RankItem> device,
                           List<RankItem> os, List<RankItem> userAgent) {
    }

    // ---------- internal (edge -> core) ----------

    public record InternalCheckReq(@NotBlank String sha256) {
    }

    public record InternalCheckRes(boolean exists, ImageDto image, long usedBytes, long quotaBytes) {
    }

    public record InternalCreateReq(
            @NotNull Long ownerId,
            Long albumId,
            @NotBlank String originalName,
            @NotBlank String storageKey,
            String thumbKey,
            @NotBlank String mimeType,
            @NotBlank String ext,
            @Min(1) long sizeBytes,
            Integer width,
            Integer height,
            @NotBlank String sha256,
            Boolean publicVisible,
            String uploadIp,
            String uploadIpChain,
            String uploadUa) {
    }

    public record InternalQuotaRes(long usedBytes, long quotaBytes, boolean enabled, boolean apiEnabled) {
    }

    public record TokenVerifyReq(@NotBlank String token) {
    }

    public record TokenVerifyRes(boolean valid, Long userId, String username, String reason) {
    }

    public record ImageAccessRes(boolean found, Long imageId, Long ownerId, String storageKey,
                                  String thumbKey, String mimeType, boolean publicVisible,
                                  boolean deleted) {
    }

    public record ViewReq(String ip, String referer, String userAgent, String host) {
    }

    // ---------- page ----------

    public record PageRes<T>(List<T> items, long total, int page, int size) {
        public static <T> PageRes<T> of(org.springframework.data.domain.Page<T> page) {
            return new PageRes<>(page.getContent(), page.getTotalElements(),
                    page.getNumber() + 1, page.getSize());
        }
    }
}
