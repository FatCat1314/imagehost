package com.imgbed.service;

import com.imgbed.domain.AccessLog;
import com.imgbed.domain.Image;
import com.imgbed.domain.User;
import com.imgbed.repo.AccessLogRepository;
import com.imgbed.repo.ImageRepository;
import com.imgbed.repo.UserRepository;
import com.imgbed.support.UserAgents;
import com.imgbed.web.ApiException;
import com.imgbed.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InternalService {

    private final UserRepository users;
    private final ImageRepository images;
    private final AccessLogRepository logs;
    private final ImageService imageService;
    private final TokenService tokenService;

    @Transactional(readOnly = true)
    public InternalCheckRes check(Long ownerId, String sha256) {
        User user = users.findById(ownerId).orElseThrow(() -> ApiException.unauthorized("用户不存在"));
        if (!user.isEnabled()) {
            throw ApiException.forbidden("账号已被禁用");
        }
        Image existing = images.findByOwnerIdAndSha256AndDeletedFalse(ownerId, sha256).orElse(null);
        return new InternalCheckRes(existing != null,
                existing == null ? null : imageService.toDto(existing, user.getUsername()),
                user.getUsedBytes(), user.getQuotaBytes());
    }

    @Transactional
    public ImageDto create(InternalCreateReq req) {
        User user = users.findById(req.ownerId()).orElseThrow(() -> ApiException.unauthorized("用户不存在"));
        if (!user.isEnabled()) {
            throw ApiException.forbidden("账号已被禁用");
        }
        if (user.getUsedBytes() + req.sizeBytes() > user.getQuotaBytes()) {
            throw ApiException.quotaExceeded("存储空间不足，已用 "
                    + toMb(user.getUsedBytes()) + "MB / 上限 " + toMb(user.getQuotaBytes()) + "MB");
        }
        // Re-upload of identical content is deduplicated per owner instead of charging quota twice.
        Image dup = images.findByOwnerIdAndSha256AndDeletedFalse(req.ownerId(), req.sha256()).orElse(null);
        if (dup != null) {
            return imageService.toDto(dup, user.getUsername());
        }

        Image image = new Image();
        image.setOwnerId(req.ownerId());
        image.setAlbumId(req.albumId());
        image.setOriginalName(req.originalName());
        image.setStorageKey(req.storageKey());
        image.setThumbKey(req.thumbKey());
        image.setMimeType(req.mimeType());
        image.setExt(req.ext());
        image.setSizeBytes(req.sizeBytes());
        image.setWidth(req.width());
        image.setHeight(req.height());
        image.setSha256(req.sha256());
        image.setPublicVisible(req.publicVisible() == null || req.publicVisible());
        // upload provenance: effective client IP, full forwarding chain, and a
        // readable browser/OS pair derived from the raw User-Agent
        image.setUploadIp(trim(req.uploadIp(), 64));
        image.setUploadIpChain(trim(req.uploadIpChain(), 512));
        image.setUploadUa(trim(req.uploadUa(), 512));
        image.setUploadBrowser(trim(UserAgents.browser(req.uploadUa()), 64));
        image.setUploadOs(trim(UserAgents.os(req.uploadUa()), 64));
        images.save(image);

        user.setUsedBytes(user.getUsedBytes() + req.sizeBytes());
        users.save(user);
        return imageService.toDto(image, user.getUsername());
    }

    @Transactional(readOnly = true)
    public InternalQuotaRes quota(Long ownerId) {
        User user = users.findById(ownerId).orElseThrow(() -> ApiException.unauthorized("用户不存在"));
        return new InternalQuotaRes(user.getUsedBytes(), user.getQuotaBytes(),
                user.isEnabled(), user.isApiEnabled());
    }

    @Transactional
    public TokenVerifyRes verifyToken(String raw) {
        return tokenService.verify(raw);
    }

    @Transactional(readOnly = true)
    public ImageAccessRes access(Long imageId) {
        Image image = images.findById(imageId).orElse(null);
        if (image == null) {
            return new ImageAccessRes(false, null, null, null, null, null, false, true);
        }
        return new ImageAccessRes(true, image.getId(), image.getOwnerId(), image.getStorageKey(),
                image.getThumbKey(), image.getMimeType(), image.isPublicVisible(), image.isDeleted());
    }

    @Transactional
    public void view(Long imageId, ViewReq req) {
        Image image = images.findByIdAndDeletedFalse(imageId).orElse(null);
        if (image == null) {
            return;
        }
        images.incrementViews(imageId);
        AccessLog log = new AccessLog();
        log.setImageId(imageId);
        log.setOwnerId(image.getOwnerId());
        log.setHost(trim(req.host(), 128));
        log.setIp(trim(req.ip(), 64));
        log.setReferer(trim(req.referer(), 255));
        log.setUserAgent(trim(req.userAgent(), 255));
        logs.save(log);
    }

    private static String trim(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static long toMb(long bytes) {
        return bytes / 1024 / 1024;
    }
}
