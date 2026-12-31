package com.imgbed.service;

import com.imgbed.domain.Album;
import com.imgbed.domain.Image;
import com.imgbed.repo.AlbumRepository;
import com.imgbed.repo.ImageRepository;
import com.imgbed.web.ApiException;
import com.imgbed.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AlbumService {

    private final AlbumRepository albums;
    private final ImageRepository images;
    private final ImageService imageService;

    @Transactional(readOnly = true)
    public List<AlbumDto> list(Long ownerId) {
        return albums.findByOwnerIdOrderByCreatedAtDesc(ownerId).stream()
                .map(a -> toDto(ownerId, a))
                .toList();
    }

    @Transactional
    public AlbumDto create(Long ownerId, AlbumReq req) {
        if (albums.existsByOwnerIdAndName(ownerId, req.name().trim())) {
            throw ApiException.conflict("同名相册已存在");
        }
        Album album = new Album();
        album.setOwnerId(ownerId);
        album.setName(req.name().trim());
        album.setDescription(req.description());
        return toDto(ownerId, albums.save(album));
    }

    @Transactional
    public AlbumDto update(Long ownerId, Long id, AlbumReq req) {
        Album album = albums.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> ApiException.notFound("相册不存在"));
        album.setName(req.name().trim());
        album.setDescription(req.description());
        return toDto(ownerId, albums.save(album));
    }

    @Transactional
    public void delete(Long ownerId, Long id) {
        Album album = albums.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> ApiException.notFound("相册不存在"));
        images.detachAlbum(ownerId, id);
        albums.delete(album);
    }

    private AlbumDto toDto(Long ownerId, Album a) {
        long count = images.countByAlbum(ownerId, a.getId());
        String cover = images.findFirstByOwnerIdAndAlbumIdAndDeletedFalseOrderByIdDesc(ownerId, a.getId())
                .map(Image::getId)
                .map(id -> imageService.baseUrl() + "/t/" + id)
                .orElse(null);
        return new AlbumDto(a.getId(), a.getName(), a.getDescription(), cover, count, a.getCreatedAt());
    }
}
