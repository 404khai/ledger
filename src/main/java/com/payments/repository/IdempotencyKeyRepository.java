package com.payments.repository;

import com.payments.domain.IdempotencyKey;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, UUID> {

    Optional<IdempotencyKey> findByKey(String key);

    @Query(value = "SELECT * FROM idempotency_keys WHERE \"key\" = :key "
            + "FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<IdempotencyKey> findByKeyForUpdate(@Param("key") String key);

    @Modifying
    @Query(value = "INSERT INTO idempotency_keys "
            + "(id, \"key\", request_path, request_body_hash, status, expires_at, created_at) "
            + "VALUES (:id, :key, :requestPath, :requestBodyHash, :status, :expiresAt, :createdAt) "
            + "ON CONFLICT (\"key\") DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id,
                       @Param("key") String key,
                       @Param("requestPath") String requestPath,
                       @Param("requestBodyHash") String requestBodyHash,
                       @Param("status") String status,
                       @Param("expiresAt") Instant expiresAt,
                       @Param("createdAt") Instant createdAt);

    void deleteByExpiresAtBefore(Instant now);
}
