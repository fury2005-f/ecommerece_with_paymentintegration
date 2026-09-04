package com.ultimate.ecommerce.repo;

import com.ultimate.ecommerce.domain.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, String> {

    /**
     * Atomically claim a key. Returns 1 if this caller inserted the row, 0 if it already
     * existed — the DB unique index is the concurrency gate, so exactly one concurrent
     * caller wins. A plain {@code save()} can't be used: the entity has an assigned id so
     * Spring Data issues a {@code merge} (select-then-insert-or-update), which lets a
     * late-arriving duplicate turn into an UPDATE instead of failing.
     */
    @Modifying
    @Query(value = """
            INSERT INTO idempotency_key (k, request_hash, response_json, status, created_at)
            VALUES (:k, :hash, NULL, 'IN_PROGRESS', now())
            ON CONFLICT (k) DO NOTHING
            """, nativeQuery = true)
    int tryClaim(@Param("k") String k, @Param("hash") String hash);

    @Modifying
    @Query(value = """
            UPDATE idempotency_key
            SET response_json = CAST(:responseJson AS jsonb), status = 'COMPLETED'
            WHERE k = :k
            """, nativeQuery = true)
    int complete(@Param("k") String k, @Param("responseJson") String responseJson);
}
