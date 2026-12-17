package com.affiliatelink.affiliate.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.affiliatelink.affiliate.entity.Participation;

import jakarta.persistence.LockModeType;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    boolean existsByPublisherIdAndCampaignId(Long publisherId, Long campaignId);

    Optional<Participation> findByTrackingCode(String trackingCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select participation from Participation participation where participation.trackingCode = :trackingCode")
    Optional<Participation> findByTrackingCodeForUpdate(@Param("trackingCode") String trackingCode);

    boolean existsByTrackingCode(String trackingCode);

    List<Participation> findAllByPublisherId(Long publisherId);

    Page<Participation> findAllByPublisherId(Long publisherId, Pageable pageable);

    @Modifying
    @Query("update Participation p set p.active = false where p.campaignId = :campaignId and p.active = true")
    int deactivateByCampaignId(@Param("campaignId") Long campaignId);
}
