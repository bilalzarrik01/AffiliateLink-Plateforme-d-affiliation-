package com.affiliatelink.affiliate.dto;

import java.math.BigDecimal;
import java.util.List;

public record PublisherDashboardItem(
        Long participationId,
        Long campaignId,
        long billableClicks,
        long nonBillableClicks,
        long conversionCount,
        BigDecimal pendingEarnings,
        BigDecimal validatedEarnings,
        List<RefusedCommissionItem> refusedCommissions) {

    public record RefusedCommissionItem(Long commissionId, BigDecimal amount, String reason) {
    }
}
