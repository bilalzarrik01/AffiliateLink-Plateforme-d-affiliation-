package com.affiliatelink.affiliate.dto;

import java.util.UUID;

import com.affiliatelink.affiliate.entity.ConversionType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ConversionRequest(
        @NotNull UUID clickId,
        @NotBlank @Size(max = 255) String orderNumber,
        @NotNull ConversionType type
) {
}
