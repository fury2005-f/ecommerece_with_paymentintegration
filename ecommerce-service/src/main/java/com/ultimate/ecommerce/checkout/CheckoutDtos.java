package com.ultimate.ecommerce.checkout;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

public final class CheckoutDtos {
    private CheckoutDtos() {}

    public record Line(@NotBlank String sku, int qty) {}

    public record CheckoutRequest(
            List<Line> items,
            @NotBlank String customerId,
            /** A real bank account number (e.g. {@code A0007}) — looked up + debited for real by bank-payment-service. */
            @NotBlank String bankAccountId,
            String forceFailure
    ) {}

    public record CheckoutResponse(String orderId, String traceId, String status) {}

    /** Best-effort pre-flight shown at checkout. {@code found=false} never blocks the order. */
    public record AccountPreview(String accountId, boolean found, String holderName,
                                 Long balancePaise, String note) {
        public static AccountPreview found(String accountId, String holderName, long balancePaise) {
            return new AccountPreview(accountId, true, holderName, balancePaise, null);
        }
        public static AccountPreview missing(String accountId) {
            return new AccountPreview(accountId, false, null, null, "no account with that number");
        }
        public static AccountPreview unavailable(String accountId) {
            return new AccountPreview(accountId, false, null, null,
                    "couldn't reach the bank to check — you can still place the order");
        }
    }
}
