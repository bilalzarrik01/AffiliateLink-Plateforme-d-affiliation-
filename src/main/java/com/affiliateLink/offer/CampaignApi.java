package com.affiliatelink.offer;

import java.math.BigDecimal;
import java.util.Optional;

public interface CampaignApi {

    boolean isCampaignActive(Long campaignId);

    Optional<String> findActiveCampaignLandingUrl(Long campaignId);

    Optional<ConversionTerms> findConversionTerms(Long campaignId);

    Optional<CommissionTerms> lockCommissionTerms(Long campaignId);

    record CommissionTerms(Long advertiserId, BigDecimal budget, BigDecimal payout, boolean cpc, boolean percentage) {
    }

    record ConversionTerms(Long advertiserId, ConversionKind kind) {
    }

    enum ConversionKind {
        REGISTRATION, SALE, NONE
    }
}
