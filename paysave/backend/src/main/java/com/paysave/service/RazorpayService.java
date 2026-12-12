package com.paysave.service;

import com.paysave.config.RazorpayProperties;
import com.paysave.model.Payment;
import com.razorpay.Order;
import com.razorpay.PaymentLink;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Thin wrapper around the Razorpay Java SDK, TEST MODE ONLY (key ids must start with
 * rzp_test_ - see README). Every call is defensive: if credentials aren't configured
 * yet, or the API is unreachable, we fall back to a clearly-labelled mock so the rest of
 * the pipeline (classification, stopping rules, audit trail, dashboard) still runs end
 * to end without requiring live Razorpay keys just to see a demo.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class RazorpayService {

    private final RazorpayProperties properties;

    public record OrderResult(String orderId, boolean live) {}
    public record PaymentLinkResult(String paymentLinkId, String orderId, String shortUrl, boolean live) {}

    private boolean credentialsConfigured() {
        return properties.getKeyId() != null && properties.getKeyId().startsWith("rzp_test_")
                && properties.getKeySecret() != null && !properties.getKeySecret().isBlank()
                && !properties.getKeySecret().equals("REPLACE_ME");
    }

    private RazorpayClient client() throws RazorpayException {
        return new RazorpayClient(properties.getKeyId(), properties.getKeySecret());
    }

    /** Creates a real Razorpay test-mode Order, or a mock order id if test keys aren't configured/reachable. */
    public OrderResult createOrder(long amountPaise, String currency, String receipt) {
        if (!credentialsConfigured()) {
            log.warn("Razorpay test keys not configured - creating a MOCK order instead of a real test-mode order.");
            return new OrderResult("order_mock_" + shortId(), false);
        }
        try {
            JSONObject request = new JSONObject();
            request.put("amount", amountPaise);
            request.put("currency", currency == null ? "INR" : currency);
            request.put("receipt", receipt);
            Order order = client().orders.create(request);
            String orderId = order.get("id");
            return new OrderResult(orderId, true);
        } catch (RazorpayException e) {
            log.warn("Razorpay order creation failed ({}), falling back to a MOCK order.", e.getMessage());
            return new OrderResult("order_mock_" + shortId(), false);
        }
    }

    /** Creates a real Razorpay test-mode Payment Link for a recovery attempt, or a mock link as a fallback. */
    public PaymentLinkResult createPaymentLink(Payment payment) {
        if (!credentialsConfigured()) {
            log.warn("Razorpay test keys not configured - creating a MOCK payment link instead of a real one.");
            String id = shortId();
            return new PaymentLinkResult("plink_mock_" + id, "order_mock_" + id,
                    "https://rzp.io/i/mock-" + id, false);
        }
        try {
            JSONObject request = new JSONObject();
            request.put("amount", payment.getAmount());
            request.put("currency", payment.getCurrency() == null ? "INR" : payment.getCurrency());
            request.put("description", "PaySave recovery link for payment " + payment.getId());
            request.put("reminder_enable", true);

            JSONObject customer = new JSONObject();
            customer.put("name", payment.getCustomerName() == null ? "Customer" : payment.getCustomerName());
            if (payment.getCustomerEmail() != null) customer.put("email", payment.getCustomerEmail());
            if (payment.getCustomerPhone() != null) customer.put("contact", payment.getCustomerPhone());
            request.put("customer", customer);

            JSONObject notify = new JSONObject();
            notify.put("sms", payment.getCustomerPhone() != null);
            notify.put("email", payment.getCustomerEmail() != null);
            request.put("notify", notify);

            PaymentLink link = client().paymentLink.create(request);
            String linkId = link.get("id");
            String shortUrl = link.get("short_url");
            String orderId = link.has("order_id") ? link.get("order_id") : null;
            return new PaymentLinkResult(linkId, orderId, shortUrl, true);
        } catch (RazorpayException e) {
            log.warn("Razorpay payment link creation failed ({}), falling back to a MOCK link.", e.getMessage());
            String id = shortId();
            return new PaymentLinkResult("plink_mock_" + id, "order_mock_" + id,
                    "https://rzp.io/i/mock-" + id, false);
        }
    }

    /**
     * Verifies the X-Razorpay-Signature header against the raw request body. If no webhook
     * secret has been configured yet, verification is skipped (with a loud warning) so the
     * webhook path can still be exercised in a fresh demo checkout before keys are wired up.
     */
    public boolean verifyWebhookSignature(String rawPayload, String signatureHeader) {
        if (properties.getWebhookSecret() == null || properties.getWebhookSecret().isBlank()
                || properties.getWebhookSecret().equals("REPLACE_ME")) {
            log.warn("RAZORPAY_WEBHOOK_SECRET not configured - accepting webhook WITHOUT signature verification (demo only).");
            return true;
        }
        try {
            return Utils.verifyWebhookSignature(rawPayload, signatureHeader, properties.getWebhookSecret());
        } catch (RazorpayException e) {
            log.warn("Webhook signature verification failed: {}", e.getMessage());
            return false;
        }
    }

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
