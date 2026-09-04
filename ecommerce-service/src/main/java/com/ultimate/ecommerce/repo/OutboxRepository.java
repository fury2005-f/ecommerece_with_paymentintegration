package com.ultimate.ecommerce.repo;

import com.ultimate.ecommerce.domain.Outbox;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OutboxRepository extends JpaRepository<Outbox, Long> {
    List<Outbox> findTop200BySentAtIsNullOrderByIdAsc();
}
