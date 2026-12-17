package com.affiliatelink.affiliate.repository;

import java.util.Optional;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.affiliatelink.affiliate.entity.Conversion;

public interface ConversionRepository extends JpaRepository<Conversion, Long> {

    Optional<Conversion> findByAdvertiserIdAndOrderId(Long advertiserId, String orderNumber);

    @Query("""
            select conversion.click.participation.id as groupId, count(conversion.id) as conversionCount
            from Conversion conversion
            where conversion.click.participation.id in :participationIds
            group by conversion.click.participation.id
            """)
    List<ConversionTotals> countByParticipationIds(@Param("participationIds") List<Long> participationIds);

    @Query("""
            select conversion.click.participation.campaignId as groupId, count(conversion.id) as conversionCount
            from Conversion conversion
            where conversion.click.participation.campaignId in :campaignIds
            group by conversion.click.participation.campaignId
            """)
    List<ConversionTotals> countByCampaignIds(@Param("campaignIds") List<Long> campaignIds);

    interface ConversionTotals {
        Long getGroupId();

        Long getConversionCount();
    }
}
