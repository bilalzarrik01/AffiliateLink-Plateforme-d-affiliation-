package com.affiliatelink.affiliate.dto;

import java.math.BigDecimal;
import java.util.List;

public record AdvertiserDashboardItem(
        Long campaignId,
        String campaignName,
        long billableClicks,
        long nonBillableClicks,
        long conversionCount,
        BigDecimal pendingEarnings,
        BigDecimal validatedEarnings,
        BigDecimal totalBudget,
        BigDecimal committedBudget,
        List<RefusedCommissionItem> refusedCommissions) {

    public record RefusedCommissionItem(Long commissionId, BigDecimal amount, String reason) {
    }
}
