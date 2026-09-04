package com.ultimate.ecommerce.repo;

import com.ultimate.ecommerce.domain.OrderEventLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderEventLogRepository extends JpaRepository<OrderEventLog, Long> {
    List<OrderEventLog> findByOrderIdOrderByAtAscIdAsc(String orderId);
}
