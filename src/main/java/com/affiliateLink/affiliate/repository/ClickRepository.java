package com.affiliatelink.affiliate.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.affiliatelink.affiliate.entity.Click;

public interface ClickRepository extends JpaRepository<Click, UUID> {

    boolean existsByParticipation_IdAndIpHashAndBillableTrueAndClickedAtAfter(
            Long participationId, String ipHash, Instant windowStart);
}
