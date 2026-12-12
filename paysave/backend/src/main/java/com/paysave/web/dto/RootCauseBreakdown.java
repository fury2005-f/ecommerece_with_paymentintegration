package com.paysave.web.dto;

import com.paysave.model.RootCause;

public record RootCauseBreakdown(RootCause rootCause, int count, long amountAtRiskPaise,
                                  long amountRecoveredPaise, double recoveryRatePercent) {
}
