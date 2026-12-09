package com.affiliatelink.offer.service;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

final class OfferOwnershipPolicy {

    private OfferOwnershipPolicy() {
    }

    static void requireOwner(Long ownerId) {
        Long advertiserId = currentAdvertiserId();
        if (advertiserId != null && !advertiserId.equals(ownerId)) {
            throw new AccessDeniedException("Access denied");
        }
    }

    static Long currentAdvertiserId() {
        Authentication user = SecurityContextHolder.getContext().getAuthentication();
        if (user == null || user.getAuthorities().contains(new SimpleGrantedAuthority("ROLE_ADMIN"))) {
            return null;
        }
        if (!user.getAuthorities().contains(new SimpleGrantedAuthority("ROLE_ADVERTISER"))) {
            throw new AccessDeniedException("Access denied");
        }
        try {
            return Long.valueOf(user.getName());
        } catch (NumberFormatException exception) {
            throw new AccessDeniedException("Access denied");
        }
    }
}
