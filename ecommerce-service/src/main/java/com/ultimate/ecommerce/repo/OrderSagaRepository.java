package com.ultimate.ecommerce.repo;

import com.ultimate.ecommerce.domain.OrderSaga;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface OrderSagaRepository extends JpaRepository<OrderSaga, String> {
    List<OrderSaga> findByState(String state);
    List<OrderSaga> findByStateAndRecoveringSinceBefore(String state, Instant before);
}
