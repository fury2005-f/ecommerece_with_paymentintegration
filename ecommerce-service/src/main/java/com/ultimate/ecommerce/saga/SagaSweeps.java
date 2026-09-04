package com.ultimate.ecommerce.saga;

import com.ultimate.ecommerce.config.AppProperties;
import com.ultimate.ecommerce.domain.OrderEntity;
import com.ultimate.ecommerce.domain.OrderSaga;
import com.ultimate.ecommerce.repo.OrderRepository;
import com.ultimate.ecommerce.repo.OrderSagaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Timed saga events (ARCHITECTURE.md §13.6): fulfilment after a delay, and the
 * RECOVERING hard-timeout that cancels a stuck order and releases its inventory.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SagaSweeps {

    private final OrderSagaRepository sagaRepository;
    private final OrderRepository orderRepository;
    private final SagaService sagaService;
    private final AppProperties props;

    @Scheduled(fixedDelay = 2000)
    public void fulfilConfirmed() {
        Instant cutoff = Instant.now().minus(Duration.ofSeconds(props.getSaga().getFulfilmentDelaySeconds()));
        for (OrderSaga saga : sagaRepository.findByState(OrderSaga.CONFIRMED)) {
            if (saga.getUpdatedAt().isBefore(cutoff)) {
                String trace = orderRepository.findById(saga.getOrderId())
                        .map(OrderEntity::getTraceId).orElse(null);
                try {
                    sagaService.fulfilConfirmed(saga.getOrderId(), trace);
                } catch (Exception e) {
                    log.warn("fulfil sweep failed for {}: {}", saga.getOrderId(), e.toString());
                }
            }
        }
    }

    @Scheduled(fixedDelay = 5000)
    public void timeoutRecovering() {
        Instant cutoff = Instant.now().minus(Duration.ofSeconds(props.getSaga().getRecoveringTimeoutSeconds()));
        for (OrderSaga saga : sagaRepository.findByStateAndRecoveringSinceBefore(OrderSaga.RECOVERING, cutoff)) {
            String trace = orderRepository.findById(saga.getOrderId())
                    .map(OrderEntity::getTraceId).orElse(null);
            try {
                sagaService.timeoutRecovering(saga.getOrderId(), trace);
                log.info("cancelled {} — RECOVERING timeout", saga.getOrderId());
            } catch (Exception e) {
                log.warn("recovering-timeout sweep failed for {}: {}", saga.getOrderId(), e.toString());
            }
        }
    }

    /**
     * Orders stuck in PAYMENT_PENDING past the payment timeout (the bank never answered):
     * push them into RECOVERING and emit a synthetic PaymentFailed(gateway_timeout) so
     * paysave still gets a shot at recovery. Same restart-safe DB-sweep pattern as above.
     */
    @Scheduled(fixedDelay = 5000)
    public void timeoutPaymentPending() {
        Instant cutoff = Instant.now().minus(Duration.ofSeconds(props.getSaga().getPaymentTimeoutSeconds()));
        for (OrderSaga saga : sagaRepository.findByState(OrderSaga.PAYMENT_PENDING)) {
            if (saga.getUpdatedAt() == null || saga.getUpdatedAt().isAfter(cutoff)) continue;
            String trace = orderRepository.findById(saga.getOrderId())
                    .map(OrderEntity::getTraceId).orElse(null);
            try {
                sagaService.timeoutPaymentPending(saga.getOrderId(), trace);
            } catch (Exception e) {
                log.warn("payment-pending-timeout sweep failed for {}: {}", saga.getOrderId(), e.toString());
            }
        }
    }
}
