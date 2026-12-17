package com.affiliatelink.offer.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.CampaignStatus;


public interface CampaignRepository extends JpaRepository<Campaign , Long> {
    
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Campaign c where c.id = :id")
    Optional<Campaign> findByIdForUpdate(@Param("id") Long id);

    List<Campaign> findByStatus(CampaignStatus status);

    List<Campaign> findByOffre_AdvertiserId(Long advertiserId);

    Page<Campaign> findByOffre_AdvertiserId(Long advertiserId, Pageable pageable);

    boolean existsByOffre_IdAndStatusAndIdNot(
        Long offreId,
        CampaignStatus status,
        Long campaignId

    );
    List<Campaign> findByOffre_IdAndStatusAndIdNot(
        Long offreId,
        CampaignStatus status,
        Long campaignId
    );
    List<Campaign> findByOffre_AdvertiserIdAndStatus(
        Long advertiserId,
        CampaignStatus status
);
}
