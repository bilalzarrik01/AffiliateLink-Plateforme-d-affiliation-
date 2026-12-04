package com.affiliatelink.security.registration;

import com.affiliatelink.profile.PublisherRegistration;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterPublisherRequest(
        @NotNull @Valid PublisherRegistration profile,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        @NotBlank @Size(min = 15, max = 128) String password) {

    @Override
    public String toString() {
        return "RegisterPublisherRequest[redacted]";
    }
}
