package com.ultimate.ecommerce.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "order_event_log")
@Getter
@Setter
public class OrderEventLog {

    public static final String IN = "IN";
    public static final String OUT = "OUT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(nullable = false)
    private String direction;

    @Column(nullable = false)
    private String lane;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "trace_id")
    private String traceId;

    @Column(name = "payload_summary", columnDefinition = "text")
    private String payloadSummary;

    @Column(nullable = false)
    private Instant at = Instant.now();
}
