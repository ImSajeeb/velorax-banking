package com.velorax.transaction.repository;

import com.velorax.transaction.entity.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, Long> {

    Optional<IdempotencyKey> findByUserIdAndIdempotencyKeyAndEndpoint(
            Long userId, String idempotencyKey, String endpoint);
}
