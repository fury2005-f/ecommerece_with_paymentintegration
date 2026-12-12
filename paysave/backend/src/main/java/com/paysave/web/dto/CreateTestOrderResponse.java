package com.paysave.web.dto;

public record CreateTestOrderResponse(String paymentId, String orderId, long amount, String currency,
                                       String razorpayKeyId, boolean live) {
}
