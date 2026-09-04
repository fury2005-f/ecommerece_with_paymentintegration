package com.ultimatebank;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The payment / ledger rail for the Ultimate E-commerce system.
 *
 * <p>It talks to the <b>same MySQL {@code bank} database</b> the original Java Swing
 * admin app uses (tables {@code customer}, {@code account}). It adds an append-only
 * {@code payment_transaction} ledger and a {@code payment_idempotency} table, then
 * consumes {@code PaymentRequested} events off Kafka and emits {@code PaymentSucceeded} /
 * {@code PaymentFailed}. A real MySQL balance mutation + a ledger row happen in one ACID
 * transaction; the idempotency key is written in that same transaction so a redelivered
 * request never double-charges.
 */
@SpringBootApplication
@EnableScheduling
public class BankPaymentServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(BankPaymentServiceApplication.class, args);
    }
}
