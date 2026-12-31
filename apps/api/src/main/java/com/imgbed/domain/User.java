package com.imgbed.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "sys_user")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    @Column(nullable = false, unique = true, length = 120)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(length = 60)
    private String nickname;

    @Column(nullable = false, length = 20)
    private String role = "USER";

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "api_enabled", nullable = false)
    private boolean apiEnabled = false;

    @Column(name = "quota_bytes", nullable = false)
    private long quotaBytes = 1024L * 1024 * 1024;

    @Column(name = "used_bytes", nullable = false)
    private long usedBytes = 0;

    /** "naixi" once the account is linked to an external identity provider, null for local-only accounts. */
    @Column(name = "sso_provider", length = 32)
    private String ssoProvider;

    /** Stable subject ("sub"/uuid) returned by the provider; the pair (provider, subject) is unique. */
    @Column(name = "sso_subject", length = 128)
    private String ssoSubject;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    /**
     * Preferred link format used by every "copy" action: one of
     * {@code url}, {@code markdown}, {@code html}, {@code bbcode}, {@code thumb}.
     */
    @Column(name = "copy_format", nullable = false, length = 16)
    private String copyFormat = "url";

    @JdbcTypeCode(SqlTypes.BIGINT)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @JdbcTypeCode(SqlTypes.BIGINT)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public boolean isAdmin() {
        return "ADMIN".equals(role) || "SUPER_ADMIN".equals(role);
    }

    public boolean isSuperAdmin() {
        return "SUPER_ADMIN".equals(role);
    }
}
