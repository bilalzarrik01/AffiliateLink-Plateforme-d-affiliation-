package com.affiliatelink.affiliate.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.affiliatelink.affiliate.entity.Click;

public interface ClickRepository extends JpaRepository<Click, UUID> {

    boolean existsByParticipation_IdAndIpHashAndBillableTrueAndClickedAtAfter(
            Long participationId, String ipHash, Instant windowStart);

    @Query("""
            select click.participation.id as groupId,
                   sum(case when click.billable = true then 1 else 0 end) as billableClicks,
                   sum(case when click.billable = false then 1 else 0 end) as nonBillableClicks
            from Click click
            where click.participation.id in :participationIds
            group by click.participation.id
            """)
    List<ClickTotals> summarizeByParticipationIds(@Param("participationIds") List<Long> participationIds);

    @Query("""
            select click.participation.campaignId as groupId,
                   sum(case when click.billable = true then 1 else 0 end) as billableClicks,
                   sum(case when click.billable = false then 1 else 0 end) as nonBillableClicks
            from Click click
            where click.participation.campaignId in :campaignIds
            group by click.participation.campaignId
            """)
    List<ClickTotals> summarizeByCampaignIds(@Param("campaignIds") List<Long> campaignIds);

    interface ClickTotals {
        Long getGroupId();

        Long getBillableClicks();

        Long getNonBillableClicks();
    }
}
