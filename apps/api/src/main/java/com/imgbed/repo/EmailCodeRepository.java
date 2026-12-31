package com.imgbed.repo;

import com.imgbed.domain.EmailCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

public interface EmailCodeRepository extends JpaRepository<EmailCode, Long> {

    Optional<EmailCode> findFirstByEmailAndPurposeAndUsedFalseOrderByIdDesc(String email, String purpose);

    long countByEmailAndCreatedAtAfter(String email, Instant after);

    long countByIpAndCreatedAtAfter(String ip, Instant after);

    long deleteByCreatedAtBefore(Instant before);

    long deleteByEmail(String email);
}
