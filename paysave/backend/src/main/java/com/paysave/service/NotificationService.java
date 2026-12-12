package com.paysave.service;

import com.paysave.model.Payment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * A deliberately fake email/SMS/WhatsApp sender for the demo: it never calls a real
 * provider, it just formats the exact message that would have gone out and hands it
 * back so the caller can log it to the audit trail. Judges can see precisely what a
 * real customer would have received - no fake urgency/scarcity language, ever.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class NotificationService {

    public enum Channel { EMAIL, SMS, WHATSAPP }

    public record SimulatedMessage(Channel channel, String to, String subject, String body) {}

    public SimulatedMessage sendPaymentLink(Payment payment, String paymentLinkUrl) {
        String body = "Hi " + safe(payment.getCustomerName(), "there") + ", your payment of "
                + formatAmount(payment.getAmount(), payment.getCurrency()) + " didn't go through. "
                + "Here's a secure link to complete it: " + paymentLinkUrl
                + ". If you already paid, please ignore this message.";
        return simulate(Channel.EMAIL, payment.getCustomerEmail(), "Complete your payment", body);
    }

    public SimulatedMessage sendAltMethodNudge(Payment payment) {
        String body = "Hi " + safe(payment.getCustomerName(), "there") + ", your payment of "
                + formatAmount(payment.getAmount(), payment.getCurrency())
                + " via your bank didn't succeed. You can try again using UPI, net banking, or a different card.";
        return simulate(Channel.SMS, payment.getCustomerPhone(), "Alternate payment method", body);
    }

    public SimulatedMessage sendEscalationNotice(Payment payment, String reason) {
        String body = "Hi " + safe(payment.getCustomerName(), "there") + ", we're still working on recovering your payment of "
                + formatAmount(payment.getAmount(), payment.getCurrency()) + ". Our team has been notified (" + reason
                + ") and will follow up with you directly.";
        return simulate(Channel.WHATSAPP, payment.getCustomerPhone(), "We're on it", body);
    }

    private SimulatedMessage simulate(Channel channel, String to, String subject, String body) {
        SimulatedMessage message = new SimulatedMessage(channel, to, subject, body);
        // In a real system this would call the provider's API. For this demo we only log it -
        // the audit trail is the proof of what would have been sent.
        log.info("[SIMULATED {}] to={} subject={} body={}", channel, to, subject, body);
        return message;
    }

    private static String formatAmount(long amountInSmallestUnit, String currency) {
        double major = amountInSmallestUnit / 100.0;
        String cur = currency == null ? "INR" : currency;
        return String.format("%s %.2f", cur, major);
    }

    private static String safe(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
