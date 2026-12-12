package com.paysave.service;

import com.paysave.model.RootCause;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class RootCauseClassifierTest {

    private final RootCauseClassifier classifier = new RootCauseClassifier();

    @ParameterizedTest(name = "{0}/{1} -> {2}")
    @CsvSource({
            "BAD_REQUEST_ERROR, insufficient_funds,      INSUFFICIENT_FUNDS",
            "GATEWAY_ERROR,     card_declined,            BANK_DECLINED",
            "BAD_REQUEST_ERROR, authentication_failed,    BANK_DECLINED",
            "GATEWAY_ERROR,     gateway_timeout,           GATEWAY_TIMEOUT",
            "SERVER_ERROR,      network_error,             GATEWAY_TIMEOUT",
            "BAD_REQUEST_ERROR, invalid_card_number,       BAD_REQUEST",
            "BAD_REQUEST_ERROR, input_validation_failed,   BAD_REQUEST",
            "BAD_REQUEST_ERROR, risk_check_failed,         RISK_BLOCK",
            "BAD_REQUEST_ERROR, fraudulent,                RISK_BLOCK",
            "BAD_REQUEST_ERROR, some_totally_new_reason,   UNKNOWN",
    })
    void classifiesKnownRazorpayErrorsIntoTheRightBucket(String code, String reason, RootCause expected) {
        ClassificationResult result = classifier.classify(code, reason, null);
        assertThat(result.rootCause()).isEqualTo(expected);
        assertThat(result.reasoning()).isNotBlank();
        assertThat(result.confidence()).isBetween(0.0, 1.0);
    }

    @Test
    void riskBlockAlwaysWinsEvenIfOtherSignalsArePresentInDescription() {
        ClassificationResult result = classifier.classify("BAD_REQUEST_ERROR", "risk_block",
                "insufficient_funds mentioned in description too");
        assertThat(result.rootCause()).isEqualTo(RootCause.RISK_BLOCK);
    }

    @Test
    void unknownReasonGetsLowConfidenceAndIsHonestAboutIt() {
        ClassificationResult result = classifier.classify("WEIRD_CODE", "totally_unmapped_reason", null);
        assertThat(result.rootCause()).isEqualTo(RootCause.UNKNOWN);
        assertThat(result.confidence()).isLessThan(0.5);
    }
}
