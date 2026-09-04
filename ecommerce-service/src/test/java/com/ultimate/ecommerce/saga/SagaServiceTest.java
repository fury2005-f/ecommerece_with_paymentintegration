package com.ultimate.ecommerce.saga;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimate.ecommerce.catalog.CacheService;
import com.ultimate.ecommerce.domain.*;
import com.ultimate.ecommerce.event.EventEnvelope;
import com.ultimate.ecommerce.event.Events;
import com.ultimate.ecommerce.event.OutboxWriter;
import com.ultimate.ecommerce.repo.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SagaServiceTest {

    private OrderRepository orderRepository;
    private OrderItemRepository orderItemRepository;
    private OrderSagaRepository sagaRepository;
    private InventoryRepository inventoryRepository;
    private InventoryReservationRepository reservationRepository;
    private ProcessedEventRepository processedEventRepository;
    private OutboxWriter outbox;
    private CacheService cache;
    private final ObjectMapper mapper = new ObjectMapper();

    private SagaService saga;

    private static final String ORDER = "ord_01HTESTULID0000000000000A";

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        orderItemRepository = mock(OrderItemRepository.class);
        sagaRepository = mock(OrderSagaRepository.class);
        inventoryRepository = mock(InventoryRepository.class);
        reservationRepository = mock(InventoryReservationRepository.class);
        processedEventRepository = mock(ProcessedEventRepository.class);
        outbox = mock(OutboxWriter.class);
        cache = mock(CacheService.class);
        when(processedEventRepository.existsById(any())).thenReturn(false);
        saga = new SagaService(orderRepository, orderItemRepository, sagaRepository, inventoryRepository,
                reservationRepository, processedEventRepository, outbox, cache, mapper);
    }

    private String envelope(String type, Map<String, Object> payload) throws Exception {
        return mapper.writeValueAsString(EventEnvelope.create(type, "trace-1", ORDER, payload));
    }

    private OrderEntity order(long total, int attempt) {
        OrderEntity o = new OrderEntity();
        o.setId(ORDER);
        o.setCustomerId("CUST-1");
        o.setBankAccountId("A0001");
        o.setStatus("PENDING");
        o.setTotalPaise(total);
        o.setCurrentAttempt(attempt);
        o.setTraceId("trace-1");
        return o;
    }

    private OrderSaga sagaRow(String state) {
        OrderSaga s = new OrderSaga();
        s.setOrderId(ORDER);
        s.setState(state);
        return s;
    }

    private OrderItem item(String sku, int qty) {
        OrderItem i = new OrderItem();
        i.setOrderId(ORDER);
        i.setSku(sku);
        i.setQty(qty);
        i.setUnitPaise(2500);
        return i;
    }

    private Inventory inv(String sku, int available, int reserved) {
        Inventory inv = new Inventory();
        inv.setSku(sku);
        inv.setAvailable(available);
        inv.setReserved(reserved);
        return inv;
    }

    @Test
    void orderCreated_reservesInventory_andEmitsInventoryReserved() throws Exception {
        when(sagaRepository.findById(ORDER)).thenReturn(Optional.of(sagaRow(OrderSaga.PENDING)));
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(5000, 0)));
        when(orderItemRepository.findByOrderId(ORDER)).thenReturn(List.of(item("SKU-1", 2)));
        Inventory inventory = inv("SKU-1", 10, 0);
        when(inventoryRepository.lockBySku("SKU-1")).thenReturn(Optional.of(inventory));

        saga.handle(Events.T_ORDER, envelope(Events.ORDER_CREATED, Map.of("orderId", ORDER)));

        assertThat(inventory.getReserved()).isEqualTo(2);
        verify(reservationRepository).save(argThat(r -> r.getStatus().equals(InventoryReservation.ACTIVE) && r.getQty() == 2));
        verify(outbox).enqueue(eq(Events.T_INVENTORY), eq(Events.INVENTORY_RESERVED), eq(ORDER), any(), any());
        verify(processedEventRepository).save(any(ProcessedEvent.class));
        ArgumentCaptor<OrderSaga> sc = ArgumentCaptor.forClass(OrderSaga.class);
        verify(sagaRepository, atLeastOnce()).save(sc.capture());
        assertThat(sc.getValue().getState()).isEqualTo(OrderSaga.INVENTORY_RESERVED);
    }

    @Test
    void orderCreated_shortfall_cancelsAndEmitsFailure() throws Exception {
        when(sagaRepository.findById(ORDER)).thenReturn(Optional.of(sagaRow(OrderSaga.PENDING)));
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(5000, 0)));
        when(orderItemRepository.findByOrderId(ORDER)).thenReturn(List.of(item("SKU-LOW", 3)));
        when(inventoryRepository.lockBySku("SKU-LOW")).thenReturn(Optional.of(inv("SKU-LOW", 1, 0)));

        saga.handle(Events.T_ORDER, envelope(Events.ORDER_CREATED, Map.of("orderId", ORDER)));

        verify(outbox).enqueue(eq(Events.T_INVENTORY), eq(Events.INVENTORY_RESERVATION_FAILED), eq(ORDER), any(), any());
        verify(outbox).enqueue(eq(Events.T_ORDER), eq(Events.ORDER_CANCELLED), eq(ORDER), any(), any());
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void inventoryReserved_emitsPaymentRequested_attempt1() throws Exception {
        when(sagaRepository.findById(ORDER)).thenReturn(Optional.of(sagaRow(OrderSaga.INVENTORY_RESERVED)));
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(5000, 0)));

        saga.handle(Events.T_INVENTORY, envelope(Events.INVENTORY_RESERVED, Map.of("orderId", ORDER)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(outbox).enqueue(eq(Events.T_PAYMENT), eq(Events.PAYMENT_REQUESTED), eq(ORDER), any(), payload.capture());
        assertThat(payload.getValue().get("idempotencyKey")).isEqualTo(ORDER + ":1");
        assertThat(payload.getValue().get("attempt")).isEqualTo(1);
        assertThat(payload.getValue().get("amountPaise")).isEqualTo(5000L);
    }

    @Test
    void paymentFailed_holdsInventory_movesToRecovering() throws Exception {
        when(sagaRepository.findById(ORDER)).thenReturn(Optional.of(sagaRow(OrderSaga.PAYMENT_PENDING)));
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(5000, 1)));

        saga.handle(Events.T_PAYMENT, envelope(Events.PAYMENT_FAILED,
                Map.of("orderId", ORDER, "idempotencyKey", ORDER + ":1", "attempt", 1, "reasonCode", "insufficient_funds")));

        ArgumentCaptor<OrderSaga> sc = ArgumentCaptor.forClass(OrderSaga.class);
        verify(sagaRepository, atLeastOnce()).save(sc.capture());
        assertThat(sc.getValue().getState()).isEqualTo(OrderSaga.RECOVERING);
        assertThat(sc.getValue().getRecoveringSince()).isNotNull();
        // inventory HELD — nothing released, nothing emitted
        verify(outbox, never()).enqueue(any(), eq(Events.INVENTORY_RELEASED), any(), any(), any());
        verify(outbox, never()).enqueue(any(), eq(Events.ORDER_CANCELLED), any(), any(), any());
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void paymentRecovered_reservationsStillCover_emitsPaymentRequestedAttempt2() throws Exception {
        when(sagaRepository.findById(ORDER)).thenReturn(Optional.of(sagaRow(OrderSaga.RECOVERING)));
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(5000, 1)));
        when(orderItemRepository.findByOrderId(ORDER)).thenReturn(List.of(item("SKU-1", 2)));
        InventoryReservation active = new InventoryReservation();
        active.setOrderId(ORDER);
        active.setSku("SKU-1");
        active.setQty(2);
        active.setStatus(InventoryReservation.ACTIVE);
        active.setAttempt(1);
        when(reservationRepository.findByOrderIdAndStatus(ORDER, InventoryReservation.ACTIVE)).thenReturn(List.of(active));

        saga.handle(Events.T_RECOVERY, envelope(Events.PAYMENT_RECOVERED,
                Map.of("orderId", ORDER, "originalIdempotencyKey", ORDER + ":1",
                        "recoveryStrategy", "auto_retry", "paysaveFailureEventId", "fe_1")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(outbox).enqueue(eq(Events.T_PAYMENT), eq(Events.PAYMENT_REQUESTED), eq(ORDER), any(), payload.capture());
        assertThat(payload.getValue().get("idempotencyKey")).isEqualTo(ORDER + ":2");
        assertThat(payload.getValue().get("attempt")).isEqualTo(2);
        ArgumentCaptor<OrderSaga> sc = ArgumentCaptor.forClass(OrderSaga.class);
        verify(sagaRepository, atLeastOnce()).save(sc.capture());
        assertThat(sc.getValue().getState()).isEqualTo(OrderSaga.PAYMENT_PENDING);
    }

    @Test
    void paymentRecoveryFailed_releasesInventory_andCancels() throws Exception {
        when(sagaRepository.findById(ORDER)).thenReturn(Optional.of(sagaRow(OrderSaga.RECOVERING)));
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(5000, 1)));
        InventoryReservation active = new InventoryReservation();
        active.setOrderId(ORDER);
        active.setSku("SKU-1");
        active.setQty(2);
        active.setStatus(InventoryReservation.ACTIVE);
        active.setAttempt(1);
        when(reservationRepository.findByOrderIdAndStatus(ORDER, InventoryReservation.ACTIVE)).thenReturn(List.of(active));
        Inventory inventory = inv("SKU-1", 10, 2);
        when(inventoryRepository.lockBySku("SKU-1")).thenReturn(Optional.of(inventory));

        saga.handle(Events.T_RECOVERY, envelope(Events.PAYMENT_RECOVERY_FAILED,
                Map.of("orderId", ORDER, "paysaveFailureEventId", "fe_1", "stoppingRule", "max_auto_retries_exhausted")));

        assertThat(inventory.getReserved()).isZero();
        assertThat(active.getStatus()).isEqualTo(InventoryReservation.RELEASED);
        verify(outbox).enqueue(eq(Events.T_INVENTORY), eq(Events.INVENTORY_RELEASED), eq(ORDER), any(), any());
        verify(outbox).enqueue(eq(Events.T_ORDER), eq(Events.ORDER_CANCELLED), eq(ORDER), any(), any());
        ArgumentCaptor<OrderSaga> sc = ArgumentCaptor.forClass(OrderSaga.class);
        verify(sagaRepository, atLeastOnce()).save(sc.capture());
        assertThat(sc.getValue().getState()).isEqualTo(OrderSaga.CANCELLED);
    }

    @Test
    void paymentRefunded_fromReturning_restocksCommitted_marksReturnedAndRecordsRefund() throws Exception {
        OrderEntity o = order(5000, 1);
        o.setStatus("RETURNING");
        when(sagaRepository.findById(ORDER)).thenReturn(Optional.of(sagaRow(OrderSaga.RETURNING)));
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(o));
        InventoryReservation committed = new InventoryReservation();
        committed.setOrderId(ORDER);
        committed.setSku("SKU-1");
        committed.setQty(2);
        committed.setStatus(InventoryReservation.COMMITTED);
        when(reservationRepository.findByOrderId(ORDER)).thenReturn(List.of(committed));
        Inventory inventory = inv("SKU-1", 8, 0);
        when(inventoryRepository.lockBySku("SKU-1")).thenReturn(Optional.of(inventory));

        saga.handle(Events.T_PAYMENT, envelope(Events.PAYMENT_REFUNDED,
                Map.of("orderId", ORDER, "refundKey", ORDER + ":refund", "refunded", true,
                        "amountPaise", 5000, "bankAccountId", "A0001")));

        assertThat(inventory.getAvailable()).isEqualTo(10);       // committed stock put back
        assertThat(committed.getStatus()).isEqualTo(InventoryReservation.RELEASED);
        assertThat(o.getRefundedPaise()).isEqualTo(5000L);
        assertThat(o.getStatus()).isEqualTo(OrderSaga.RETURNED);
        verify(outbox).enqueue(eq(Events.T_INVENTORY), eq(Events.INVENTORY_RELEASED), eq(ORDER), any(), any());
        verify(outbox).enqueue(eq(Events.T_ORDER), eq(Events.ORDER_RETURNED), eq(ORDER), any(), any());
        ArgumentCaptor<OrderSaga> sc = ArgumentCaptor.forClass(OrderSaga.class);
        verify(sagaRepository, atLeastOnce()).save(sc.capture());
        assertThat(sc.getValue().getState()).isEqualTo(OrderSaga.RETURNED);
    }

    @Test
    void paymentRefunded_ignoredWhenNotInAHoldingState() throws Exception {
        when(sagaRepository.findById(ORDER)).thenReturn(Optional.of(sagaRow(OrderSaga.FULFILLED)));

        saga.handle(Events.T_PAYMENT, envelope(Events.PAYMENT_REFUNDED,
                Map.of("orderId", ORDER, "refundKey", ORDER + ":refund", "refunded", true, "amountPaise", 5000)));

        verify(orderRepository, never()).save(any());
        verify(outbox, never()).enqueue(any(), eq(Events.ORDER_RETURNED), any(), any(), any());
        verify(outbox, never()).enqueue(any(), eq(Events.ORDER_CANCELLED), any(), any(), any());
    }

    @Test
    void duplicateEvent_isSkipped() throws Exception {
        when(processedEventRepository.existsById(any())).thenReturn(true);

        saga.handle(Events.T_ORDER, envelope(Events.ORDER_CREATED, Map.of("orderId", ORDER)));

        verifyNoInteractions(sagaRepository, inventoryRepository, outbox);
    }

    @Test
    void paymentSucceeded_confirmsAndCommitsReservations() throws Exception {
        when(sagaRepository.findById(ORDER)).thenReturn(Optional.of(sagaRow(OrderSaga.PAYMENT_PENDING)));
        when(orderRepository.findById(ORDER)).thenReturn(Optional.of(order(5000, 1)));
        InventoryReservation active = new InventoryReservation();
        active.setOrderId(ORDER);
        active.setSku("SKU-1");
        active.setQty(2);
        active.setStatus(InventoryReservation.ACTIVE);
        when(reservationRepository.findByOrderIdAndStatus(ORDER, InventoryReservation.ACTIVE)).thenReturn(List.of(active));
        Inventory inventory = inv("SKU-1", 10, 2);
        when(inventoryRepository.lockBySku("SKU-1")).thenReturn(Optional.of(inventory));

        saga.handle(Events.T_PAYMENT, envelope(Events.PAYMENT_SUCCEEDED,
                Map.of("orderId", ORDER, "idempotencyKey", ORDER + ":1", "transactionId", "txn_1",
                        "amountPaise", 5000, "attempt", 1)));

        assertThat(inventory.getReserved()).isZero();
        assertThat(inventory.getAvailable()).isEqualTo(8);
        assertThat(active.getStatus()).isEqualTo(InventoryReservation.COMMITTED);
        verify(outbox).enqueue(eq(Events.T_ORDER), eq(Events.ORDER_CONFIRMED), eq(ORDER), any(), any());
    }
}
