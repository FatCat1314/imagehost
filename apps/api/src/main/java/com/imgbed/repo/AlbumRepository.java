package com.imgbed.repo;

import com.imgbed.domain.Album;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AlbumRepository extends JpaRepository<Album, Long> {

    List<Album> findByOwnerIdOrderByCreatedAtDesc(Long ownerId);

    Optional<Album> findByIdAndOwnerId(Long id, Long ownerId);

    boolean existsByOwnerIdAndName(Long ownerId, String name);

    long deleteByOwnerId(Long ownerId);
}
