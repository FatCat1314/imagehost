package com.imgbed.service;

import com.imgbed.config.AppProperties;
import com.imgbed.web.ApiException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;

@Slf4j
@Service
@RequiredArgsConstructor
public class MailService {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final AppProperties props;

    public boolean enabled() {
        return props.getMail().isEnabled() && mailSenderProvider.getIfAvailable() != null
                && !props.getMail().getFrom().isBlank();
    }

    /**
     * Sends the registration verification code. Throws ApiException(503) when mail is not configured
     * so the client can show a meaningful message instead of silently waiting.
     */
    public void sendVerificationCode(String to, String code, int ttlMinutes) {
        String siteName = props.getSiteName();
        String subject = siteName + " 注册验证码：" + code;
        String html = """
                <div style="font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'Helvetica Neue',Arial,sans-serif;max-width:520px;margin:0 auto;padding:28px;background:#ffffff;border:1px solid #eceff5;border-radius:14px">
                  <h2 style="margin:0 0 8px;font-size:19px;color:#1f2430">%s 账号注册</h2>
                  <p style="margin:0 0 20px;font-size:14px;color:#5b6472;line-height:1.6">您正在注册账号，请在页面中输入下面的验证码完成验证：</p>
                  <div style="margin:0 0 20px;padding:16px 0;text-align:center;background:#f5f7fb;border-radius:10px">
                    <span style="font-size:30px;font-weight:700;letter-spacing:8px;color:#2563eb">%s</span>
                  </div>
                  <p style="margin:0 0 6px;font-size:13px;color:#5b6472">验证码 %d 分钟内有效，仅可使用一次。</p>
                  <p style="margin:0;font-size:13px;color:#8b94a3">如果这不是您本人的操作，请忽略本邮件，您的邮箱不会被注册。</p>
                </div>
                """.formatted(escape(siteName), code, ttlMinutes);
        send(to, subject, html, "verification code");
    }

    /** Sends the password-reset verification code for the forgot-password flow. */
    public void sendPasswordResetCode(String to, String code, int ttlMinutes) {
        String siteName = props.getSiteName();
        String subject = siteName + " 找回密码验证码：" + code;
        String html = """
                <div style="font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'Helvetica Neue',Arial,sans-serif;max-width:520px;margin:0 auto;padding:28px;background:#ffffff;border:1px solid #eceff5;border-radius:14px">
                  <h2 style="margin:0 0 8px;font-size:19px;color:#1f2430">%s 找回密码</h2>
                  <p style="margin:0 0 20px;font-size:14px;color:#5b6472;line-height:1.6">我们收到了重置该邮箱账号密码的请求，请在页面中输入下面的验证码：</p>
                  <div style="margin:0 0 20px;padding:16px 0;text-align:center;background:#f5f7fb;border-radius:10px">
                    <span style="font-size:30px;font-weight:700;letter-spacing:8px;color:#2563eb">%s</span>
                  </div>
                  <p style="margin:0 0 6px;font-size:13px;color:#5b6472">验证码 %d 分钟内有效，仅可使用一次。</p>
                  <p style="margin:0;font-size:13px;color:#8b94a3">如果这不是您本人的操作，请忽略本邮件，您的密码不会被修改。</p>
                </div>
                """.formatted(escape(siteName), code, ttlMinutes);
        send(to, subject, html, "password reset code");
    }

    private void send(String to, String subject, String html, String logTag) {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        AppProperties.Mail cfg = props.getMail();
        if (sender == null || !cfg.isEnabled() || cfg.getFrom().isBlank()) {
            throw new ApiException(503, "邮件服务未配置，请联系管理员");
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            String fromName = cfg.getFromName() == null || cfg.getFromName().isBlank()
                    ? props.getSiteName() : cfg.getFromName();
            helper.setFrom(cfg.getFrom(), fromName);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(html, true);
            sender.send(message);
            log.info("[mail] {} sent to {}", logTag, mask(to));
        } catch (Exception e) {
            log.error("[mail] failed to send {} to {}: {}", logTag, mask(to), e.getMessage());
            throw new ApiException(503, "验证码邮件发送失败，请稍后重试");
        }
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("<", "&lt;").replace(">", "&gt;").replace("&", "&amp;");
    }

    public static String mask(String email) {
        if (email == null || email.isBlank()) return "-";
        int at = email.indexOf('@');
        if (at <= 1) return email;
        String head = email.substring(0, Math.min(2, at));
        return head + "***" + email.substring(at);
    }
}
