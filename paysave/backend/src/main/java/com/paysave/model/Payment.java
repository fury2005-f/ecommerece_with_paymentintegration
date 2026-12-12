package com.paysave.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One payment attempt. `razorpayErrorCode`/`razorpayErrorReason` mirror the shape Razorpay
 * actually returns on a failed payment (see https://razorpay.com/docs/payments/payments/error-codes/)
 * so the classifier and the webhook handler use the exact same vocabulary.
 */
@Document(collection = "payments")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Payment {

    @Id
    private String id;

    /** Razorpay order id (order_xxx), created via the Orders API. */
    private String orderId;

    /** Razorpay payment id (pay_xxx) once one exists - null for a not-yet-attempted order. */
    private String razorpayPaymentId;

    private String customerId;
    private String customerName;
    private String customerEmail;
    private String customerPhone;

    /** Amount in the smallest currency unit (paise for INR), matching Razorpay's convention. */
    private long amount;
    private String currency;

    private PaymentStatus status;

    /** e.g. BAD_REQUEST_ERROR, GATEWAY_ERROR, SERVER_ERROR - Razorpay's top-level error.code. */
    private String razorpayErrorCode;
    /** e.g. insufficient_funds, card_declined, authentication_failed - Razorpay's error.reason. */
    private String razorpayErrorReason;
    private String razorpayErrorDescription;

    private String source; // "seed" | "webhook"

    private Instant createdAt;
    private Instant updatedAt;

    @Builder.Default
    private boolean recovered = false;
    private Long recoveredAmount;
    private Instant recoveredAt;

    /**
     * Demo-only escape hatch: when true, forces every simulated AUTO_RETRY for this payment
     * to fail, regardless of the normal weighted-random outcome. Used exactly once by
     * SeedService to guarantee the "exhausts all retries and gets escalated" scenario the
     * spec asks be demoed explicitly, rather than leaving it to chance.
     */
    private Boolean forceSimulatedRetryFailure;
}
