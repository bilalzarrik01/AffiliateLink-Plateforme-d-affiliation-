package com.affiliatelink.affiliate.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.affiliatelink.affiliate.entity.ConversionType;

public record ConversionResponse(
        Long id,
        UUID clickId,
        Long advertiserId,
        String orderNumber,
        ConversionType type,
        BigDecimal saleAmount,
        Instant convertedAt
) {
}
