package com.imgbed.repo;

import com.imgbed.domain.AccessLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccessLogRepository extends JpaRepository<AccessLog, Long> {

    Page<AccessLog> findByOwnerIdOrderByIdDesc(Long ownerId, Pageable pageable);

    Page<AccessLog> findAllByOrderByIdDesc(Pageable pageable);

    long countByCreatedAtAfter(java.time.Instant after);
}
