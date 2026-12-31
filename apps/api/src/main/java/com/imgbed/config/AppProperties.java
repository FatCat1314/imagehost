package com.imgbed.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private Internal internal = new Internal();
    private Upload upload = new Upload();
    private Bootstrap bootstrap = new Bootstrap();
    private Turnstile turnstile = new Turnstile();
    private Mail mail = new Mail();
    private Register register = new Register();
    private Sso sso = new Sso();
    private AccessLog accessLog = new AccessLog();
    private String publicBaseUrl = "http://localhost:3000";
    /**
     * Extra public host names (comma separated) served by this deployment. When a request
     * arrives with one of these hosts, SSO callbacks and SPA redirects use that origin
     * instead of {publicBaseUrl}, so every domain keeps its own login session.
     */
    private String allowedHosts = "img.fatcattech.cn,img.maau.qzz.io";
    private String siteName = "肥喵公益图床";
    private String siteLogo = "";

    /** Third-party single sign-on via Naixi Link (OpenID Connect authorization-code flow). */
    @Getter
    @Setter
    public static class Sso {
        /** Master switch; the login button stays hidden until a client id is present too. */
        private boolean enabled = false;
        /** Stable key stored on the user row to identify the identity provider. */
        private String provider = "naixi";
        /** Human readable label used by the SPA on the login button. */
        private String name = "奶昔 SSO";
        /** https://forum.naixi.net/link per the official Naixi Link docs. */
        private String issuer = "https://forum.naixi.net/link";
        private String clientId = "";
        private String clientSecret = "";
        /** Defaults to {publicBaseUrl}/api/auth/sso/callback when blank. */
        private String redirectUri = "";
        private String scopes = "openid profile email";
        /** Optional endpoint overrides, used when discovery is unavailable. */
        private String authorizationEndpoint = "";
        private String tokenEndpoint = "";
        private String userinfoEndpoint = "";
        /** Lifetime of the anti-CSRF state value. */
        private int stateTtlSeconds = 600;
    }

    @Getter
    @Setter
    public static class Turnstile {
        /** Turnstile server-side verification is skipped when false. */
        private boolean enabled = false;
        private String siteKey = "";
        private String secretKey = "";
        private String verifyUrl = "https://challenges.cloudflare.com/turnstile/v0/siteverify";
    }

    @Getter
    @Setter
    public static class Mail {
        private boolean enabled = false;
        private String from = "";
        private String fromName = "肥喵公益图床";
    }

    @Getter
    @Setter
    public static class Register {
        /** Require a mail-delivered verification code before creating an account. */
        private boolean emailCodeRequired = false;
        /**
         * Comma separated list of mail domains allowed for self-service registration.
         * Empty means "any domain". Accounts created through SSO are never filtered here.
         */
        private String allowedEmailDomains = "qq.com,163.com,126.com";
        private int codeTtlMinutes = 10;
        private int resendSeconds = 60;
        private int maxAttempts = 5;
        /** Verification mails a single address may receive per rolling 24h. */
        private int dailyLimitPerEmail = 10;
        /** Verification mails a single IP may trigger per rolling hour. */
        private int hourlyLimitPerIp = 20;
    }

    @Getter
    @Setter
    public static class Jwt {
        private String secret = "change-me-to-a-32-byte-long-random-secret";
        private long ttlHours = 168;
    }

    @Getter
    @Setter
    public static class Internal {
        private String token = "change-me-internal-token";
    }

    @Getter
    @Setter
    public static class Upload {
        private long defaultQuotaMb = 1024;
        private long maxFileMb = 20;
        private String allowedTypes = "jpg,jpeg,png,gif,webp,bmp";
    }

    /** Access log retention for ranking; never prunes newer than 180 days. */
    @Getter
    @Setter
    public static class AccessLog {
        private int retentionDays = 180;
    }

    @Getter
    @Setter
    public static class Bootstrap {
        private boolean enabled = true;
        private String username = "admin";
        private String password = "Admin@123456";
    }
}
