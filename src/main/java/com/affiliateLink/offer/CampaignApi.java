package com.affiliatelink.offer;

import java.util.Optional;

public interface CampaignApi {

    boolean isCampaignActive(Long campaignId);

    Optional<String> findActiveCampaignLandingUrl(Long campaignId);

    Optional<ConversionTerms> findConversionTerms(Long campaignId);

    record ConversionTerms(Long advertiserId, ConversionKind kind) {
    }

    enum ConversionKind {
        REGISTRATION, SALE, NONE
    }
}
