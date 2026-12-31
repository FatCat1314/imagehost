package com.imgbed.service;

import com.imgbed.config.AppProperties;
import com.imgbed.domain.EmailCode;
import com.imgbed.repo.EmailCodeRepository;
import com.imgbed.repo.UserRepository;
import com.imgbed.web.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Issues and checks the mail verification code used by the registration flow.
 * Codes are stored as salted SHA-256 digests, single-use, with per-email / per-IP throttling.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailCodeService {

    public static final String PURPOSE_REGISTER = "register";
    public static final String PURPOSE_RESET = "reset";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmailCodeRepository codes;
    private final UserRepository users;
    private final MailService mailService;
    private final AppProperties props;

    public boolean required() {
        return props.getRegister().isEmailCodeRequired();
    }

    /** Issues a registration code and mails it. Returns the TTL in seconds for the client countdown. */
    @Transactional
    public int issue(String rawEmail, String ip) {
        return issue(rawEmail, ip, PURPOSE_REGISTER);
    }

    /** Issues a password-reset code; unknown mailboxes get the same response without receiving mail. */
    @Transactional
    public int issueResetCode(String rawEmail, String ip) {
        return issue(rawEmail, ip, PURPOSE_RESET);
    }

    @Transactional
    public int issue(String rawEmail, String ip, String purpose) {
        String email = normalize(rawEmail);
        if (PURPOSE_REGISTER.equals(purpose) && !required()) {
            throw ApiException.badRequest("当前未开启邮箱验证码注册");
        }
        if (!mailService.enabled()) {
            throw new ApiException(503, "邮件服务未配置，请联系管理员");
        }
        boolean registered = users.existsByEmail(email);
        if (PURPOSE_REGISTER.equals(purpose) && registered) {
            throw ApiException.conflict("该邮箱已被注册");
        }

        AppProperties.Register cfg = props.getRegister();
        Instant now = Instant.now();

        codes.deleteByCreatedAtBefore(now.minus(Duration.ofDays(2)));

        codes.findFirstByEmailAndPurposeAndUsedFalseOrderByIdDesc(email, purpose)
                .ifPresent(last -> {
                    long elapsed = Duration.between(last.getCreatedAt(), now).toSeconds();
                    if (elapsed < cfg.getResendSeconds()) {
                        throw new ApiException(429,
                                "发送过于频繁，请 " + (cfg.getResendSeconds() - elapsed) + " 秒后再试");
                    }
                });

        long emailToday = codes.countByEmailAndCreatedAtAfter(email, now.minus(Duration.ofDays(1)));
        if (emailToday >= cfg.getDailyLimitPerEmail()) {
            throw new ApiException(429, "该邮箱今日获取验证码次数已达上限");
        }
        if (ip != null && !ip.isBlank()) {
            long ipHour = codes.countByIpAndCreatedAtAfter(ip, now.minus(Duration.ofHours(1)));
            if (ipHour >= cfg.getHourlyLimitPerIp()) {
                throw new ApiException(429, "当前网络获取验证码过于频繁，请稍后再试");
            }
        }

        // Anti-enumeration: do not reveal whether a mailbox exists, never mint a usable code for it.
        if (PURPOSE_RESET.equals(purpose) && !registered) {
            return cfg.getCodeTtlMinutes() * 60;
        }

        String code = randomCode();
        EmailCode row = new EmailCode();
        row.setEmail(email);
        row.setCodeHash(hash(email, code));
        row.setPurpose(purpose);
        row.setIp(ip);
        row.setExpiresAt(now.plus(Duration.ofMinutes(cfg.getCodeTtlMinutes())));
        row.setCreatedAt(now);
        codes.save(row);

        if (PURPOSE_RESET.equals(purpose)) {
            mailService.sendPasswordResetCode(email, code, cfg.getCodeTtlMinutes());
        } else {
            mailService.sendVerificationCode(email, code, cfg.getCodeTtlMinutes());
        }
        return cfg.getCodeTtlMinutes() * 60;
    }

    /** Validates and consumes a registration code. */
    @Transactional
    public void consume(String rawEmail, String rawCode) {
        consume(rawEmail, rawCode, PURPOSE_REGISTER);
    }

    /** Validates and consumes a password-reset code. */
    @Transactional
    public void consumeResetCode(String rawEmail, String rawCode) {
        consume(rawEmail, rawCode, PURPOSE_RESET);
    }

    /** Validates and consumes a code. Throws ApiException(400) with a user-facing message on failure. */
    @Transactional
    public void consume(String rawEmail, String rawCode, String purpose) {
        String email = normalize(rawEmail);
        String code = rawCode == null ? "" : rawCode.trim();
        if (code.length() != 6 || !code.chars().allMatch(Character::isDigit)) {
            throw ApiException.badRequest("验证码为 6 位数字");
        }

        EmailCode row = codes.findFirstByEmailAndPurposeAndUsedFalseOrderByIdDesc(email, purpose)
                .orElseThrow(() -> ApiException.badRequest("请先获取邮箱验证码"));

        if (row.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.badRequest("验证码已过期，请重新获取");
        }
        if (row.getAttempts() >= props.getRegister().getMaxAttempts()) {
            throw ApiException.badRequest("验证码错误次数过多，请重新获取");
        }

        if (!hash(email, code).equals(row.getCodeHash())) {
            row.setAttempts(row.getAttempts() + 1);
            codes.save(row);
            int left = Math.max(0, props.getRegister().getMaxAttempts() - row.getAttempts());
            throw ApiException.badRequest("验证码不正确" + (left > 0 ? "，还可尝试 " + left + " 次" : "，请重新获取"));
        }

        row.setUsed(true);
        codes.save(row);
    }

    /** Housekeeping: drop rows older than two days (called opportunistically on issue). */
    @Transactional
    public void purgeExpired() {
        codes.deleteByCreatedAtBefore(Instant.now().minus(Duration.ofDays(2)));
    }

    private static String randomCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    private String hash(String email, String code) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((email + ":" + code + ":" + props.getJwt().getSecret())
                    .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("hash unavailable", e);
        }
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }
}
