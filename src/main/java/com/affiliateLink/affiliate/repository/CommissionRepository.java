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

    @Query("""
            select c.campaignId as groupId, c.status as status, sum(c.amount) as amount
            from Commission c
            where c.campaignId in :campaignIds
            group by c.campaignId, c.status
            """)
    List<StatusTotals> summarizeByCampaignIds(@Param("campaignIds") List<Long> campaignIds);

    @Query("""
            select coalesce(click.participation.id, conversionClick.participation.id) as groupId,
                   c.status as status, sum(c.amount) as amount
            from Commission c
            left join c.click click
            left join c.conversion conversion
            left join conversion.click conversionClick
            where coalesce(click.participation.id, conversionClick.participation.id) in :participationIds
            group by coalesce(click.participation.id, conversionClick.participation.id), c.status
            """)
    List<StatusTotals> summarizeByParticipationIds(@Param("participationIds") List<Long> participationIds);

    @Query("""
            select c.campaignId as groupId, c.id as commissionId, c.amount as amount, c.refusalReason as reason
            from Commission c
            where c.status = com.affiliatelink.affiliate.entity.CommissionStatus.REFUSEE
              and c.campaignId in :campaignIds
            """)
    List<RefusedCommission> findRefusedByCampaignIds(@Param("campaignIds") List<Long> campaignIds);

    @Query("""
            select coalesce(click.participation.id, conversionClick.participation.id) as groupId,
                   c.id as commissionId, c.amount as amount, c.refusalReason as reason
            from Commission c
            left join c.click click
            left join c.conversion conversion
            left join conversion.click conversionClick
            where c.status = com.affiliatelink.affiliate.entity.CommissionStatus.REFUSEE
              and coalesce(click.participation.id, conversionClick.participation.id) in :participationIds
            """)
    List<RefusedCommission> findRefusedByParticipationIds(@Param("participationIds") List<Long> participationIds);

    interface StatusTotals {
        Long getGroupId();

        CommissionStatus getStatus();

        BigDecimal getAmount();
    }

    interface RefusedCommission {
        Long getGroupId();

        Long getCommissionId();

        BigDecimal getAmount();

        String getReason();
    }
}
