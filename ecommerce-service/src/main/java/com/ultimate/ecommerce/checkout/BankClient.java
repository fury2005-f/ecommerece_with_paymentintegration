package com.ultimate.ecommerce.checkout;

import com.ultimate.ecommerce.checkout.CheckoutDtos.AccountPreview;
import com.ultimate.ecommerce.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

/**
 * The one synchronous call ecommerce-service makes to bank-payment-service: a best-effort
 * account lookup so the shopper gets confirmation they typed a real account number before
 * placing the order.
 *
 * <p><b>Fail-open by design.</b> A 404, a timeout, or the bank being unreachable all resolve
 * to "not confirmed" — never an error — and checkout proceeds. A genuinely bad account then
 * fails for real via {@code PaymentFailed(account_not_found)} through the existing recovery
 * pipeline; there is no second failure path here. The actual debit stays 100% event-driven.
 */
@Component
@Slf4j
public class BankClient {

    private final RestClient http;

    public BankClient(AppProperties props) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(2));
        this.http = RestClient.builder()
                .baseUrl(props.getBank().getBaseUrl())
                .requestFactory(factory)
                .build();
    }

    public AccountPreview preview(String accountId) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> body = http.get()
                    .uri("/accounts/{id}", accountId)
                    .retrieve()
                    .body(Map.class);
            if (body == null || body.get("balancePaise") == null) {
                return AccountPreview.unavailable(accountId);
            }
            long balancePaise = ((Number) body.get("balancePaise")).longValue();
            String holder = String.valueOf(body.getOrDefault("holderName", ""));
            return AccountPreview.found(accountId, holder, balancePaise);
        } catch (HttpClientErrorException.NotFound nf) {
            return AccountPreview.missing(accountId);
        } catch (Exception e) {
            log.warn("account preview for {} failed ({}) — failing open", accountId, e.toString());
            return AccountPreview.unavailable(accountId);
        }
    }
}
