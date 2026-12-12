package com.paysave.web.dto;

import java.util.List;

public record MetricsSummaryResponse(
        long totalRevenueAtRiskPaise,
        long totalRecoveredPaise,
        double recoveryRatePercent,
        int totalFailures,
        int recoveredCount,
        int escalatedCount,
        int inProgressCount,
        double avgTimeToRecoveryMinutes,
        List<RootCauseBreakdown> byRootCause,
        List<DailyTrendPoint> trend
) {
    public record DailyTrendPoint(String date, long amountAtRiskPaise, long amountRecoveredPaise) {}
}
