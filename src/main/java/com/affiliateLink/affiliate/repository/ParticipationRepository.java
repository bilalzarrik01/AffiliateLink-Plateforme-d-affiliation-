package com.affiliatelink.affiliate.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.affiliatelink.affiliate.entity.Participation;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    boolean existsByPublisherIdAndCampaignId(Long publisherId, Long campaignId);

    Optional<Participation> findByTrackingCode(String trackingCode);

    boolean existsByTrackingCode(String trackingCode);

    List<Participation> findAllByPublisherId(Long publisherId);
}
