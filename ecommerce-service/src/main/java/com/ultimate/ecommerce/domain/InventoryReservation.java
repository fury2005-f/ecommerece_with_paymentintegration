package com.ultimate.ecommerce.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "inventory_reservation")
@Getter
@Setter
public class InventoryReservation {

    public static final String ACTIVE = "ACTIVE";
    public static final String RELEASED = "RELEASED";
    public static final String COMMITTED = "COMMITTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(nullable = false)
    private String sku;

    @Column(nullable = false)
    private int qty;

    @Column(nullable = false)
    private String status = ACTIVE;

    @Column(nullable = false)
    private int attempt = 1;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
