package com.affiliatelink.affiliate.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CommissionStatusRequest(
        @NotNull Decision status,
        @Size(max = 255) String reason
) {
    public enum Decision {
        VALIDEE, REFUSEE
    }

    @AssertTrue(message = "A reason is required for refusal and only allowed for refusal")
    public boolean isReasonValid() {
        return status == null || (status == Decision.REFUSEE ? reason != null && !reason.isBlank() : reason == null);
    }
}
