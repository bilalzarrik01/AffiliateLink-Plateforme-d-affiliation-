package com.affiliatelink.profile;

public record ProfileIdentity(Long profileId, ProfileKind kind, boolean active, long securityVersion) {
}
