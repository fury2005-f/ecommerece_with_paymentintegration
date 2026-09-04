package com.ultimate.ecommerce.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app")
@Getter
@Setter
public class AppProperties {

    private boolean kafkaEnabled = true;
    private final Kafka kafka = new Kafka();
    private final Catalog catalog = new Catalog();
    private final Saga saga = new Saga();
    private final RateLimit ratelimit = new RateLimit();
    private final Bank bank = new Bank();

    /**
     * bank-payment-service, reached synchronously for one thing only: the fail-open account
     * preview at checkout. The actual charge stays 100% event-driven over Kafka.
     */
    @Getter @Setter
    public static class Bank {
        private String baseUrl = "http://localhost:8083";
    }

    @Getter @Setter
    public static class Kafka {
        private boolean enabled = true;
    }

    @Getter @Setter
    public static class Catalog {
        private long cacheTtlSeconds = 60;
    }

    @Getter @Setter
    public static class Saga {
        private int paymentTimeoutSeconds = 120;
        private int fulfilmentDelaySeconds = 5;
        private int recoveringTimeoutSeconds = 900;
    }

    @Getter @Setter
    public static class RateLimit {
        private final Bucket checkout = new Bucket(5, 1, 10000);
        private final Bucket read = new Bucket(20, 5, 1000);

        @Getter @Setter
        public static class Bucket {
            private long capacity;
            private long refillTokens;
            private long refillPeriodMs;

            public Bucket() {}
            public Bucket(long capacity, long refillTokens, long refillPeriodMs) {
                this.capacity = capacity;
                this.refillTokens = refillTokens;
                this.refillPeriodMs = refillPeriodMs;
            }
        }
    }
}
