package com.ultimate.ecommerce;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Storefront backend for the Ultimate E-commerce system.
 *
 * <p>Owns the catalog (Postgres + Redis cache-aside), the Redis-first cart, and the
 * orchestrated checkout saga (a persisted state machine in {@code order_saga}). Nothing on
 * the money/event path is a synchronous call: checkout writes an {@code outbox} row and a
 * {@code @Scheduled} relay is the <b>only</b> thing that publishes to Kafka, and a
 * {@code @KafkaListener} saga consumer drives every state transition idempotently. The one
 * synchronous call to another service is {@code BankClient}'s fail-open account preview at
 * checkout — a UX confirmation only; it can be down and checkout still works.
 */
@SpringBootApplication
@EnableScheduling
public class EcommerceServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(EcommerceServiceApplication.class, args);
    }
}
