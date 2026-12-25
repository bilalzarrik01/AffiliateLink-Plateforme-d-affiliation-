package com.affiliatelink.affiliate.dto;

public record ParticipationResponse(
        Long id,
        Long publisherId,
        Long campaignId,
        String trackingCode,
        String trackingUrl,
        boolean active
) {
}
