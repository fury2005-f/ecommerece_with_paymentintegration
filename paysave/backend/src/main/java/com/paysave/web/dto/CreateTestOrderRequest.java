package com.paysave.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/** Amount in the smallest currency unit (paise for INR), matching Razorpay's convention. */
public record CreateTestOrderRequest(@Min(100) long amount, @NotBlank String currency,
                                      String customerName, String customerEmail, String customerPhone) {
}
