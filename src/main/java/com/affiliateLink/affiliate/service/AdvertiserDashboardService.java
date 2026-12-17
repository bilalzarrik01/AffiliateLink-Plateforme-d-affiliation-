package com.affiliatelink.affiliate.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.affiliatelink.affiliate.dto.AdvertiserDashboardItem;
import com.affiliatelink.affiliate.dto.AdvertiserDashboardItem.RefusedCommissionItem;
import com.affiliatelink.affiliate.entity.CommissionStatus;
import com.affiliatelink.affiliate.repository.ClickRepository;
import com.affiliatelink.affiliate.repository.CommissionRepository;
import com.affiliatelink.affiliate.repository.CommissionRepository.RefusedCommission;
import com.affiliatelink.affiliate.repository.CommissionRepository.StatusTotals;
import com.affiliatelink.affiliate.repository.ConversionRepository;
import com.affiliatelink.offer.CampaignApi;
import com.affiliatelink.offer.CampaignApi.DashboardCampaign;

@Service
public class AdvertiserDashboardService {
    private final CampaignApi campaigns;
    private final ClickRepository clicks;
    private final ConversionRepository conversions;
    private final CommissionRepository commissions;

    public AdvertiserDashboardService(CampaignApi campaigns, ClickRepository clicks,
            ConversionRepository conversions, CommissionRepository commissions) {
        this.campaigns = campaigns;
        this.clicks = clicks;
        this.conversions = conversions;
        this.commissions = commissions;
    }

    @Transactional(readOnly = true)
    public Page<AdvertiserDashboardItem> getDashboard(Long advertiserId, Pageable pageable) {
        Page<DashboardCampaign> page = campaigns.findDashboardCampaigns(advertiserId, pageable);
        Map<Long, ClickRepository.ClickTotals> clickTotals = new HashMap<>();
        Map<Long, Long> conversionCounts = new HashMap<>();
        Map<Long, Map<CommissionStatus, BigDecimal>> earnings = new HashMap<>();
        Map<Long, List<RefusedCommissionItem>> refusals = new HashMap<>();

        if (page.hasContent()) {
            List<Long> campaignIds = page.getContent().stream().map(DashboardCampaign::id).toList();
            clicks.summarizeByCampaignIds(campaignIds).forEach(totals -> clickTotals.put(totals.getGroupId(), totals));
            conversions.countByCampaignIds(campaignIds)
                    .forEach(totals -> conversionCounts.put(totals.getGroupId(), totals.getConversionCount()));
            collectEarnings(commissions.summarizeByCampaignIds(campaignIds), earnings);
            commissions.findRefusedByCampaignIds(campaignIds).forEach(item ->
                    refusals.computeIfAbsent(item.getGroupId(), id -> new ArrayList<>())
                            .add(new RefusedCommissionItem(item.getCommissionId(), item.getAmount(), item.getReason())));
        }

        return page.map(campaign -> {
            ClickRepository.ClickTotals totals = clickTotals.get(campaign.id());
            Map<CommissionStatus, BigDecimal> amounts = earnings.getOrDefault(campaign.id(), Map.of());
            BigDecimal pending = amount(amounts, CommissionStatus.EN_ATTENTE);
            BigDecimal validated = amount(amounts, CommissionStatus.VALIDEE);
            return new AdvertiserDashboardItem(
                    campaign.id(),
                    campaign.name(),
                    totals == null ? 0 : totals.getBillableClicks(),
                    totals == null ? 0 : totals.getNonBillableClicks(),
                    conversionCounts.getOrDefault(campaign.id(), 0L),
                    pending,
                    validated,
                    campaign.budget(),
                    pending.add(validated),
                    refusals.getOrDefault(campaign.id(), List.of()));
        });
    }

    private void collectEarnings(List<StatusTotals> totals, Map<Long, Map<CommissionStatus, BigDecimal>> earnings) {
        for (StatusTotals total : totals) {
            earnings.computeIfAbsent(total.getGroupId(), id -> new HashMap<>())
                    .put(total.getStatus(), total.getAmount());
        }
    }

    private BigDecimal amount(Map<CommissionStatus, BigDecimal> amounts, CommissionStatus status) {
        return amounts.getOrDefault(status, BigDecimal.ZERO);
    }
}
