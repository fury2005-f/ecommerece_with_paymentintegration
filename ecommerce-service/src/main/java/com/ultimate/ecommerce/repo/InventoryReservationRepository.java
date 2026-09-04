package com.ultimate.ecommerce.repo;

import com.ultimate.ecommerce.domain.InventoryReservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InventoryReservationRepository extends JpaRepository<InventoryReservation, Long> {
    List<InventoryReservation> findByOrderId(String orderId);
    List<InventoryReservation> findByOrderIdAndStatus(String orderId, String status);
}
