package com.paysave.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Razorpay TEST-MODE credentials only. Key id/secret always start with rzp_test_ / are
 * issued from the Razorpay test-mode dashboard - never put live keys in this demo.
 */
@Component
@ConfigurationProperties(prefix = "paysave.razorpay")
@Data
public class RazorpayProperties {
    private String keyId;
    private String keySecret;
    private String webhookSecret;
}
