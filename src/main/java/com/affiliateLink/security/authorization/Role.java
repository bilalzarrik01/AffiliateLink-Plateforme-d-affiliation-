package com.affiliatelink.security.authorization;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.affiliatelink.profile.ProfileKind;

public enum Role {
    ADVERTISER,
    PUBLISHER,
    ADMIN;

    public static Role fromProfileKind(ProfileKind kind) {
        return switch (kind) {
            case ADVERTISER -> ADVERTISER;
            case PUBLISHER -> PUBLISHER;
            case ADMIN -> ADMIN;
        };
    }

    public GrantedAuthority authority() {
        return new SimpleGrantedAuthority("ROLE_" + name());
    }
}
