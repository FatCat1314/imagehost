package com.imgbed.repo;

import com.imgbed.domain.ApiToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApiTokenRepository extends JpaRepository<ApiToken, Long> {

    List<ApiToken> findByOwnerIdOrderByCreatedAtDesc(Long ownerId);

    Optional<ApiToken> findByTokenHashAndEnabledTrue(String tokenHash);

    Optional<ApiToken> findByIdAndOwnerId(Long id, Long ownerId);

    long deleteByOwnerId(Long ownerId);
}
