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
@Table(name = "image")
public class Image {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "album_id")
    private Long albumId;

    @Column(name = "original_name", nullable = false)
    private String originalName;

    @Column(name = "storage_key", nullable = false, unique = true)
    private String storageKey;

    @Column(name = "thumb_key")
    private String thumbKey;

    @Column(name = "mime_type", nullable = false, length = 80)
    private String mimeType;

    @Column(nullable = false, length = 16)
    private String ext;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    private Integer width;

    private Integer height;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(name = "public_visible", nullable = false)
    private boolean publicVisible = true;

    @Column(nullable = false)
    private long views = 0;

    @Column(nullable = false)
    private boolean deleted = false;

    /** Effective client IP at upload time (real IP when direct, VPN/proxy exit IP otherwise). */
    @Column(name = "upload_ip", length = 64)
    private String uploadIp;

    /** Raw forwarding chain (cf-connecting-ip / x-forwarded-for / peer) kept for auditing. */
    @Column(name = "upload_ip_chain", length = 512)
    private String uploadIpChain;

    /** Raw User-Agent string as sent by the uploader. */
    @Column(name = "upload_ua", length = 512)
    private String uploadUa;

    /** Parsed browser name + major version, e.g. "Chrome 141". */
    @Column(name = "upload_browser", length = 64)
    private String uploadBrowser;

    /** Parsed operating system, e.g. "Windows 10/11", "macOS". */
    @Column(name = "upload_os", length = 64)
    private String uploadOs;

    @JdbcTypeCode(SqlTypes.BIGINT)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
}
