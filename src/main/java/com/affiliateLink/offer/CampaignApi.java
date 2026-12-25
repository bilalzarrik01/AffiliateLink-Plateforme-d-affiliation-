package com.affiliatelink.offer;

import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface CampaignApi {

    boolean isCampaignActive(Long campaignId);

    Optional<String> findActiveCampaignLandingUrl(Long campaignId);

    Optional<ConversionTerms> findConversionTerms(Long campaignId);

    Optional<CommissionTerms> lockCommissionTerms(Long campaignId);

    Page<DashboardCampaign> findDashboardCampaigns(Long advertiserId, Pageable pageable);

    record DashboardCampaign(Long id, String name, BigDecimal budget) {
    }

    record CommissionTerms(Long advertiserId, BigDecimal budget, BigDecimal payout, boolean cpc, boolean percentage) {
    }

    record ConversionTerms(Long advertiserId, ConversionKind kind) {
    }

    enum ConversionKind {
        REGISTRATION, SALE, NONE
    }
}
