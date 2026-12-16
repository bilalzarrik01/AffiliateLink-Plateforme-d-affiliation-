package com.affiliatelink.affiliate.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.affiliatelink.affiliate.entity.Commission;
import com.affiliatelink.affiliate.entity.CommissionStatus;

public interface CommissionRepository extends JpaRepository<Commission, Long> {
    @Query("select c.campaignId from Commission c where c.id = :id")
    Optional<Long> findCampaignId(@Param("id") Long id);

    @Query("""
            select sum(c.amount) from Commission c
            where c.campaignId = :campaignId and c.status in :statuses
            """)
    BigDecimal sumReserved(@Param("campaignId") Long campaignId, @Param("statuses") List<CommissionStatus> statuses);
}
