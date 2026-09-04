package com.ultimatebank.domain;

/**
 * Failure reason vocabulary. Deliberately the same words paysave's {@code RootCauseClassifier}
 * already maps, so paysave needs zero new rules — see {@code events/README.md}.
 */
public enum ReasonCode {
    INSUFFICIENT_FUNDS("insufficient_funds"),
    ACCOUNT_NOT_FOUND("account_not_found"),
    LIMIT_EXCEEDED("limit_exceeded"),
    GATEWAY_TIMEOUT("gateway_timeout"),
    RISK_BLOCK("risk_block");

    private final String wire;

    ReasonCode(String wire) {
        this.wire = wire;
    }

    public String wire() {
        return wire;
    }

    public static ReasonCode fromWire(String s) {
        for (ReasonCode r : values()) {
            if (r.wire.equalsIgnoreCase(s) || r.name().equalsIgnoreCase(s)) {
                return r;
            }
        }
        throw new IllegalArgumentException("Unknown reasonCode: " + s);
    }
}
