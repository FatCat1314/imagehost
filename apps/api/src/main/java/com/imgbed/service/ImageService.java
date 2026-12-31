package com.imgbed.service;

import com.imgbed.config.AppProperties;
import com.imgbed.domain.Image;
import com.imgbed.domain.User;
import com.imgbed.repo.AlbumRepository;
import com.imgbed.repo.ImageRepository;
import com.imgbed.repo.UserRepository;
import com.imgbed.security.AuthUser;
import com.imgbed.web.ApiException;
import com.imgbed.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ImageService {

    private final ImageRepository images;
    private final UserRepository users;
    private final AlbumRepository albums;
    private final AppProperties props;

    public String baseUrl() {
        String b = props.getPublicBaseUrl();
        return b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }

    public ImageDto toDto(Image i, String ownerName) {
        String base = baseUrl();
        return new ImageDto(i.getId(), i.getOriginalName(), base + "/i/" + i.getId(),
                base + "/t/" + i.getId(), i.getExt(), i.getMimeType(), i.getSizeBytes(),
                i.getWidth(), i.getHeight(), i.getAlbumId(), i.isPublicVisible(), i.getViews(),
                i.getCreatedAt(), i.getOwnerId(), ownerName,
                i.getUploadIp(), i.getUploadIpChain(), i.getUploadBrowser(), i.getUploadOs(), i.getUploadUa());
    }

    @Transactional(readOnly = true)
    public PageRes<ImageDto> list(AuthUser actor, Long albumId, String keyword, int page, int size) {
        PageRequest pr = pageRequest(page, size);
        Page<Image> result = images.searchOwn(actor.id(), albumId, blankToNull(keyword), pr);
        return PageRes.of(result.map(i -> toDto(i, actor.username())));
    }

    @Transactional(readOnly = true)
    public PageRes<ImageDto> adminList(Long ownerId, String keyword, int page, int size) {
        PageRequest pr = pageRequest(page, size);
        Page<Image> result = images.searchAll(ownerId, blankToNull(keyword), pr);
        Map<Long, String> names = ownerNames(result.getContent());
        return PageRes.of(result.map(i -> toDto(i, ownerLabel(names, i.getOwnerId()))));
    }

    @Transactional(readOnly = true)
    public ImageDto get(AuthUser actor, Long id) {
        Image image = require(id);
        ApiException.requireOwner(actor.isSuperAdmin(), actor.id(), image.getOwnerId());
        return toDto(image, null);
    }

    @Transactional
    public ImageDto update(AuthUser actor, Long id, UpdateImageReq req) {
        Image image = require(id);
        ApiException.requireOwner(actor.isSuperAdmin(), actor.id(), image.getOwnerId());
        if (req.name() != null && !req.name().isBlank()) {
            image.setOriginalName(req.name().trim());
        }
        if (req.albumId() != null) {
            if (req.albumId() == 0) {
                image.setAlbumId(null);
            } else {
                albums.findByIdAndOwnerId(req.albumId(), image.getOwnerId())
                        .orElseThrow(() -> ApiException.notFound("相册不存在"));
                image.setAlbumId(req.albumId());
            }
        }
        if (req.publicVisible() != null) {
            image.setPublicVisible(req.publicVisible());
        }
        return toDto(images.save(image), null);
    }

    @Transactional
    public DeleteRes delete(AuthUser actor, Long id) {
        return batchDelete(actor, List.of(id));
    }

    @Transactional
    public DeleteRes batchDelete(AuthUser actor, List<Long> ids) {
        List<Image> found = actor.isSuperAdmin()
                ? images.findByIdInAndDeletedFalse(ids)
                : images.findByIdInAndOwnerIdAndDeletedFalse(ids, actor.id());
        if (found.isEmpty()) {
            throw ApiException.notFound("没有可删除的图片");
        }
        long freed = 0;
        List<String> keys = new ArrayList<>();
        for (Image image : found) {
            image.setDeleted(true);
            freed += image.getSizeBytes();
            keys.add(image.getStorageKey());
            if (image.getThumbKey() != null) {
                keys.add(image.getThumbKey());
            }
        }
        images.saveAll(found);
        // keep user quota in sync
        Map<Long, Long> perOwner = found.stream()
                .collect(Collectors.groupingBy(Image::getOwnerId, Collectors.summingLong(Image::getSizeBytes)));
        perOwner.forEach((ownerId, bytes) -> users.findById(ownerId).ifPresent(u -> {
            u.setUsedBytes(Math.max(0, u.getUsedBytes() - bytes));
            users.save(u);
        }));
        return new DeleteRes(found.size(), freed, keys);
    }

    public Image require(Long id) {
        return images.findByIdAndDeletedFalse(id).orElseThrow(() -> ApiException.notFound("图片不存在"));
    }

    private Map<Long, String> ownerNames(List<Image> list) {
        List<Long> ids = list.stream().map(Image::getOwnerId).distinct().toList();
        return users.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, u -> u.getNickname() == null ? u.getUsername() : u.getNickname()));
    }

    /** Uploader label for admin views; keeps meaning even after the account is removed. */
    private static String ownerLabel(Map<Long, String> names, Long ownerId) {
        String name = names.get(ownerId);
        return name != null ? name : "已注销用户 #" + ownerId;
    }

    private static PageRequest pageRequest(int page, int size) {
        int p = Math.max(1, page) - 1;
        int s = Math.min(100, Math.max(1, size));
        return PageRequest.of(p, s, Sort.by(Sort.Direction.DESC, "id"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
