package com.instantmechanic.repository;

import com.instantmechanic.entity.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {

    Optional<IdempotencyRecord> findByIdempotencyKeyAndScopeAndOwnerEmail(
            String idempotencyKey,
            String scope,
            String ownerEmail
    );
}
