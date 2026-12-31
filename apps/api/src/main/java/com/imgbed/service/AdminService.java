package com.imgbed.service;

import com.imgbed.domain.AccessLog;
import com.imgbed.domain.Image;
import com.imgbed.domain.User;
import com.imgbed.repo.AccessLogRepository;
import com.imgbed.repo.AlbumRepository;
import com.imgbed.repo.ApiTokenRepository;
import com.imgbed.repo.EmailCodeRepository;
import com.imgbed.repo.ImageRepository;
import com.imgbed.repo.UserRepository;
import com.imgbed.support.UserAgents;
import com.imgbed.web.ApiException;
import com.imgbed.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserRepository users;
    private final ImageRepository images;
    private final AccessLogRepository logs;
    private final AlbumRepository albums;
    private final ApiTokenRepository tokens;
    private final EmailCodeRepository emailCodes;

    @Transactional(readOnly = true)
    public PageRes<UserDto> listUsers(String keyword, int page, int size) {
        PageRequest pr = PageRequest.of(Math.max(0, page - 1), Math.min(100, Math.max(1, size)),
                Sort.by(Sort.Direction.DESC, "id"));
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim();
        Page<UserDto> result = users.search(kw, pr).map(AuthService::toDto);
        return PageRes.of(result);
    }

    @Transactional
    public UserDto updateUser(Long actorId, Long id, AdminUserUpdateReq req) {
        User actor = users.findById(actorId).orElseThrow(() -> ApiException.unauthorized("用户不存在"));
        User user = users.findById(id).orElseThrow(() -> ApiException.notFound("用户不存在"));
        boolean superAdmin = actor.isSuperAdmin();
        if (!superAdmin && user.isSuperAdmin()) {
            throw ApiException.forbidden("无权修改超级管理员账号");
        }
        if (id.equals(actorId) && Boolean.FALSE.equals(req.enabled())) {
            throw ApiException.badRequest("不能禁用自己");
        }
        if (req.role() != null) {
            if (!superAdmin) {
                throw ApiException.forbidden("只有超级管理员可以设置用户角色");
            }
            if (!java.util.Set.of("USER", "ADMIN", "SUPER_ADMIN").contains(req.role())) {
                throw ApiException.badRequest("角色只能是 USER / ADMIN / SUPER_ADMIN");
            }
            if (id.equals(actorId) && !"SUPER_ADMIN".equals(req.role())) {
                throw ApiException.badRequest("不能撤销自己的超级管理员权限");
            }
            if ("SUPER_ADMIN".equals(user.getRole()) && !"SUPER_ADMIN".equals(req.role())
                    && users.countByRole("SUPER_ADMIN") <= 1) {
                throw ApiException.badRequest("不能降级最后一名超级管理员");
            }
            user.setRole(req.role());
        }
        if (Boolean.FALSE.equals(req.enabled()) && "SUPER_ADMIN".equals(user.getRole())
                && users.countByRole("SUPER_ADMIN") <= 1) {
            throw ApiException.badRequest("不能禁用最后一名超级管理员");
        }
        if (req.enabled() != null) {
            user.setEnabled(req.enabled());
        }
        if (req.quotaBytes() != null) {
            if (req.quotaBytes() < user.getUsedBytes()) {
                throw ApiException.badRequest("配额不能小于已使用容量");
            }
            user.setQuotaBytes(req.quotaBytes());
        }
        if (req.apiEnabled() != null) {
            user.setApiEnabled(req.apiEnabled());
        }
        if (req.nickname() != null && !req.nickname().isBlank()) {
            user.setNickname(req.nickname().trim());
        }
        return AuthService.toDto(users.save(user));
    }

    @Transactional
    public AdminUserDeleteRes deleteUser(Long actorId, Long id) {
        if (id.equals(actorId)) {
            throw ApiException.badRequest("不能删除自己");
        }
        User user = users.findById(id).orElseThrow(() -> ApiException.notFound("用户不存在"));
        if ("SUPER_ADMIN".equals(user.getRole()) && users.countByRole("SUPER_ADMIN") <= 1) {
            throw ApiException.badRequest("不能删除最后一名超级管理员");
        }
        // 图片刻意保留：仅删除账号及其附属数据（相册、令牌、验证码），
        // 图片的归属字段与文件保持不变，确保已上传内容仍可访问。
        long imagesKept = images.countByOwnerIdAndDeletedFalse(id);
        images.detachAllAlbums(id);
        albums.deleteByOwnerId(id);
        tokens.deleteByOwnerId(id);
        if (user.getEmail() != null) {
            emailCodes.deleteByEmail(user.getEmail());
        }
        users.deleteById(id);
        return new AdminUserDeleteRes(id, user.getUsername(), imagesKept,
                "用户已删除，其 " + imagesKept + " 张图片已保留");
    }

    @Transactional(readOnly = true)
    public StatsRes stats() {
        Instant dayAgo = Instant.now().minus(24, ChronoUnit.HOURS);
        return new StatsRes(
                users.count(),
                images.countByDeletedFalse(),
                images.sumSize(),
                images.countByDeletedFalseAndCreatedAtAfter(dayAgo),
                logs.countByCreatedAtAfter(dayAgo),
                images.sumViews());
    }

    @Transactional(readOnly = true)
    public PageRes<AccessLogDto> logs(Long ownerId, int page, int size) {
        PageRequest pr = PageRequest.of(Math.max(0, page - 1), Math.min(100, Math.max(1, size)));
        Page<AccessLog> result = ownerId == null
                ? logs.findAllByOrderByIdDesc(pr)
                : logs.findByOwnerIdOrderByIdDesc(ownerId, pr);
        Map<Long, String> imageNames = new HashMap<>();
        for (AccessLog l : result.getContent()) {
            if (l.getImageId() != null && !imageNames.containsKey(l.getImageId())) {
                imageNames.put(l.getImageId(), images.findById(l.getImageId())
                        .map(Image::getOriginalName).orElse(null));
            }
        }
        List<Long> ownerIds = result.getContent().stream().map(AccessLog::getOwnerId).distinct().toList();
        Map<Long, String> ownerNames = users.findAllById(ownerIds).stream()
                .collect(Collectors.toMap(User::getId,
                        u -> u.getNickname() == null || u.getNickname().isBlank() ? u.getUsername() : u.getNickname()));
        return PageRes.of(result.map(l -> new AccessLogDto(l.getId(), l.getImageId(), l.getOwnerId(),
                ownerNames.getOrDefault(l.getOwnerId(), "已注销用户 #" + l.getOwnerId()),
                imageNames.get(l.getImageId()), l.getHost(), l.getIp(), l.getReferer(), l.getUserAgent(),
                UserAgents.browser(l.getUserAgent()), UserAgents.os(l.getUserAgent()),
                UserAgents.device(l.getUserAgent()), l.getCreatedAt())));
    }

    @Transactional(readOnly = true)
    public UserDto user(Long id) {
        return users.findById(id).map(AuthService::toDto)
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
    }

    @Transactional(readOnly = true)
    public Image requireImage(Long id) {
        return images.findByIdAndDeletedFalse(id).orElseThrow(() -> ApiException.notFound("图片不存在"));
    }
}
