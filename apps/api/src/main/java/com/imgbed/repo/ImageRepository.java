package com.imgbed.repo;

import com.imgbed.domain.Image;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ImageRepository extends JpaRepository<Image, Long> {

    Optional<Image> findByIdAndDeletedFalse(Long id);

    Optional<Image> findByOwnerIdAndSha256AndDeletedFalse(Long ownerId, String sha256);

    List<Image> findByIdInAndOwnerIdAndDeletedFalse(List<Long> ids, Long ownerId);

    List<Image> findByIdInAndDeletedFalse(List<Long> ids);

    long countByOwnerIdAndDeletedFalse(Long ownerId);

    long countByDeletedFalse();

    long countByDeletedFalseAndCreatedAtAfter(Instant after);

    @Query("select coalesce(sum(i.sizeBytes), 0) from Image i where i.ownerId = :ownerId and i.deleted = false")
    long sumSizeByOwner(@Param("ownerId") Long ownerId);

    @Query("select coalesce(sum(i.sizeBytes), 0) from Image i where i.deleted = false")
    long sumSize();

    @Query("select coalesce(sum(i.views), 0) from Image i where i.deleted = false")
    long sumViews();

    @Query("""
            select i from Image i
            where i.ownerId = :ownerId and i.deleted = false
              and (:albumId is null or i.albumId = :albumId)
              and (:keyword is null or lower(i.originalName) like lower(concat('%', :keyword, '%')))
            """)
    Page<Image> searchOwn(@Param("ownerId") Long ownerId,
                          @Param("albumId") Long albumId,
                          @Param("keyword") String keyword,
                          Pageable pageable);

    @Query("""
            select i from Image i
            where i.deleted = false
              and (:ownerId is null or i.ownerId = :ownerId)
              and (:keyword is null or lower(i.originalName) like lower(concat('%', :keyword, '%')))
            """)
    Page<Image> searchAll(@Param("ownerId") Long ownerId,
                          @Param("keyword") String keyword,
                          Pageable pageable);

    @Query("select count(i) from Image i where i.ownerId = :ownerId and i.deleted = false and i.albumId = :albumId")
    long countByAlbum(@Param("ownerId") Long ownerId, @Param("albumId") Long albumId);

    Optional<Image> findFirstByOwnerIdAndAlbumIdAndDeletedFalseOrderByIdDesc(Long ownerId, Long albumId);

    @Modifying
    @Query("update Image i set i.albumId = null where i.ownerId = :ownerId and i.albumId = :albumId")
    int detachAlbum(@Param("ownerId") Long ownerId, @Param("albumId") Long albumId);

    @Modifying
    @Query("update Image i set i.views = i.views + 1 where i.id = :id")
    int incrementViews(@Param("id") Long id);

    long countByOwnerId(Long ownerId);

    @Modifying
    @Query("update Image i set i.albumId = null where i.ownerId = :ownerId")
    int detachAllAlbums(@Param("ownerId") Long ownerId);
}
