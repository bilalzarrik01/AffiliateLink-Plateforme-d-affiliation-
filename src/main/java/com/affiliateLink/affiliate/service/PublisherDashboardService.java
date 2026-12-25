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

import com.affiliatelink.affiliate.dto.PublisherDashboardItem;
import com.affiliatelink.affiliate.dto.PublisherDashboardItem.RefusedCommissionItem;
import com.affiliatelink.affiliate.entity.CommissionStatus;
import com.affiliatelink.affiliate.entity.Participation;
import com.affiliatelink.affiliate.repository.ClickRepository;
import com.affiliatelink.affiliate.repository.CommissionRepository;
import com.affiliatelink.affiliate.repository.CommissionRepository.RefusedCommission;
import com.affiliatelink.affiliate.repository.CommissionRepository.StatusTotals;
import com.affiliatelink.affiliate.repository.ConversionRepository;
import com.affiliatelink.affiliate.repository.ParticipationRepository;

@Service
public class PublisherDashboardService {
    private final ParticipationRepository participations;
    private final ClickRepository clicks;
    private final ConversionRepository conversions;
    private final CommissionRepository commissions;

    public PublisherDashboardService(ParticipationRepository participations, ClickRepository clicks,
            ConversionRepository conversions, CommissionRepository commissions) {
        this.participations = participations;
        this.clicks = clicks;
        this.conversions = conversions;
        this.commissions = commissions;
    }

    @Transactional(readOnly = true)
    public Page<PublisherDashboardItem> getDashboard(Long publisherId, Pageable pageable) {
        Page<Participation> page = participations.findAllByPublisherId(publisherId, pageable);
        Map<Long, ClickRepository.ClickTotals> clickTotals = new HashMap<>();
        Map<Long, Long> conversionCounts = new HashMap<>();
        Map<Long, Map<CommissionStatus, BigDecimal>> earnings = new HashMap<>();
        Map<Long, List<RefusedCommissionItem>> refusals = new HashMap<>();

        if (page.hasContent()) {
            List<Long> participationIds = page.getContent().stream().map(Participation::getId).toList();
            clicks.summarizeByParticipationIds(participationIds)
                    .forEach(totals -> clickTotals.put(totals.getGroupId(), totals));
            conversions.countByParticipationIds(participationIds)
                    .forEach(totals -> conversionCounts.put(totals.getGroupId(), totals.getConversionCount()));
            collectEarnings(commissions.summarizeByParticipationIds(participationIds), earnings);
            commissions.findRefusedByParticipationIds(participationIds).forEach(item ->
                    refusals.computeIfAbsent(item.getGroupId(), id -> new ArrayList<>())
                            .add(new RefusedCommissionItem(item.getCommissionId(), item.getAmount(), item.getReason())));
        }

        return page.map(participation -> {
            ClickRepository.ClickTotals totals = clickTotals.get(participation.getId());
            Map<CommissionStatus, BigDecimal> amounts = earnings.getOrDefault(participation.getId(), Map.of());
            return new PublisherDashboardItem(
                    participation.getId(),
                    participation.getCampaignId(),
                    totals == null ? 0 : totals.getBillableClicks(),
                    totals == null ? 0 : totals.getNonBillableClicks(),
                    conversionCounts.getOrDefault(participation.getId(), 0L),
                    amount(amounts, CommissionStatus.EN_ATTENTE),
                    amount(amounts, CommissionStatus.VALIDEE),
                    refusals.getOrDefault(participation.getId(), List.of()));
        });
    }

    static void collectEarnings(List<StatusTotals> totals, Map<Long, Map<CommissionStatus, BigDecimal>> earnings) {
        for (StatusTotals total : totals) {
            earnings.computeIfAbsent(total.getGroupId(), id -> new HashMap<>())
                    .put(total.getStatus(), total.getAmount());
        }
    }

    static BigDecimal amount(Map<CommissionStatus, BigDecimal> amounts, CommissionStatus status) {
        return amounts.getOrDefault(status, BigDecimal.ZERO);
    }
}
