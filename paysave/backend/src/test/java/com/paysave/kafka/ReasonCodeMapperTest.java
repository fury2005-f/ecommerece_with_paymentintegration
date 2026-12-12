package com.paysave.kafka;

import com.paysave.model.ActionType;
import com.paysave.model.RootCause;
import com.paysave.service.ClassificationResult;
import com.paysave.service.RootCauseClassifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The adapter maps ecommerce/bank {@code reasonCode}s onto Razorpay error vocabulary so the
 * EXISTING {@link RootCauseClassifier} buckets them with zero new rules. This test pins that
 * contract (events/README.md "reasonCode vocabulary").
 */
class ReasonCodeMapperTest {

    private final RootCauseClassifier classifier = new RootCauseClassifier();

    @ParameterizedTest
    @CsvSource({
            "insufficient_funds, INSUFFICIENT_FUNDS",
            "gateway_timeout,    GATEWAY_TIMEOUT",
            "risk_block,         RISK_BLOCK",
            "limit_exceeded,     BANK_DECLINED",
            "account_not_found,  BAD_REQUEST",
    })
    void reasonCode_isBucketedByExistingClassifier(String reasonCode, RootCause expected) {
        String reason = ReasonCodeMapper.razorpayReason(reasonCode);
        String code = ReasonCodeMapper.razorpayCode(reasonCode);

        ClassificationResult result = classifier.classify(code, reason, null);

        assertThat(result.rootCause()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "AUTO_RETRY,          auto_retry",
            "PAYMENT_LINK_RESEND, payment_link",
            "ALT_METHOD_NUDGE,    alt_method",
            "ESCALATE_HUMAN,      human_override",
    })
    void recoveryStrategy_mapsActionType(ActionType actionType, String expected) {
        assertThat(ReasonCodeMapper.recoveryStrategy(actionType)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "risk_block_never_retried,        risk_block_never_retried",
            "max_auto_retries_exhausted,      max_auto_retries_exhausted",
            "hard_stop_48h,                   hard_stop_48h",
            "Rejected by human reviewer.,     human_rejected",
            "unclassified_escalation,         unknown_escalated",
    })
    void stoppingRule_mapsPaysaveReason(String raw, String expected) {
        assertThat(ReasonCodeMapper.stoppingRule(raw)).isEqualTo(expected);
    }
}
