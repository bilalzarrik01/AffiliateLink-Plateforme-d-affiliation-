package com.affiliatelink.affiliate.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.affiliatelink.affiliate.entity.Click;
import com.affiliatelink.affiliate.entity.Commission;
import com.affiliatelink.affiliate.entity.CommissionStatus;
import com.affiliatelink.affiliate.entity.Conversion;
import com.affiliatelink.affiliate.repository.CommissionRepository;
import com.affiliatelink.common.BudgetEpuise;
import com.affiliatelink.offer.CampaignApi;
import com.affiliatelink.offer.CampaignApi.CommissionTerms;

import io.micrometer.core.instrument.MeterRegistry;
import com.affiliatelink.common.BusinessTelemetry;
import com.affiliatelink.affiliate.service.PostbackRejection.Reason;
import com.affiliatelink.affiliate.entity.ConversionType;

@Service
public class CommissionService {
    private static final List<CommissionStatus> RESERVED = List.of(CommissionStatus.EN_ATTENTE, CommissionStatus.VALIDEE);

    private final CommissionRepository commissions;
    private final CampaignApi campaigns;
    private final ApplicationEventPublisher events;
    private final MeterRegistry meters;

    public CommissionService(CommissionRepository commissions, CampaignApi campaigns,
            ApplicationEventPublisher events, MeterRegistry meters) {
        this.commissions = commissions;
        this.campaigns = campaigns;
        this.events = events;
        this.meters = meters;
    }

    void recordClick(Click click) {
        Long campaignId = click.getParticipation().getCampaignId();
        CommissionTerms terms = lockCampaign(campaignId);
        if (!terms.cpc()) {
            return;
        }
        if (reserve(campaignId, terms, terms.payout())) {
            commissions.save(Commission.forClick(campaignId, click, terms.payout()));
            recordCreation("CPC");
        } else {
            click.markNonBillable();
        }
    }

    void recordConversion(Conversion conversion, Long campaignId) {
        CommissionTerms terms = lockCampaign(campaignId);
        BigDecimal amount = conversionAmount(terms, conversion.getSaleAmount());
        if (!reserve(campaignId, terms, amount)) {
            throw new PostbackRejection(HttpStatus.CONFLICT, Reason.BUDGET_EPUISE, "Campaign budget is insufficient");
        }
        commissions.save(Commission.forConversion(campaignId, conversion, amount));
        recordCreation(conversion.getType() == ConversionType.SALE ? "CPA" : "CPL");
    }

    private void recordCreation(String model) {
        BusinessTelemetry.countAfterCommit(meters, "affiliate.commissions", "modele", model);
        BusinessTelemetry.LOG.atInfo().addKeyValue("modele", model).log("Commission creee");
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void decide(Long advertiserId, Long commissionId, CommissionStatus decision, String reason) {
        Long campaignId = commissions.findCampaignId(commissionId)
                .orElseThrow(() -> new NoSuchElementException("Commission not found"));
        CommissionTerms terms = lockCampaign(campaignId);
        if (!terms.advertiserId().equals(advertiserId)) {
            throw new AccessDeniedException("Advertiser does not own this campaign");
        }
        Commission commission = commissions.findById(commissionId)
                .orElseThrow(() -> new NoSuchElementException("Commission not found"));
        commission.decide(decision, reason);
        String value = decision == CommissionStatus.VALIDEE ? "validee" : "refusee";
        BusinessTelemetry.countAfterCommit(meters, "affiliate.commissions.decisions", "decision", value);
        BusinessTelemetry.LOG.atInfo().addKeyValue("decision", value).log("Decision de commission");
    }

    private CommissionTerms lockCampaign(Long campaignId) {
        return campaigns.lockCommissionTerms(campaignId)
                .orElseThrow(() -> new NoSuchElementException("Campaign not found"));
    }

    private boolean reserve(Long campaignId, CommissionTerms terms, BigDecimal amount) {
        BigDecimal reserved = commissions.sumReserved(campaignId, RESERVED);
        BigDecimal remaining = terms.budget().subtract(reserved == null ? BigDecimal.ZERO : reserved);
        if (remaining.compareTo(amount) < 0) {
            events.publishEvent(new BudgetEpuise(campaignId));
            return false;
        }
        BigDecimal after = remaining.subtract(amount);
        if (amount.signum() > 0 && (terms.percentage() ? after.signum() == 0 : after.compareTo(terms.payout()) < 0)) {
            events.publishEvent(new BudgetEpuise(campaignId));
        }
        return true;
    }

    private BigDecimal conversionAmount(CommissionTerms terms, BigDecimal saleAmount) {
        if (!terms.percentage()) {
            return terms.payout();
        }
        if (saleAmount == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sale amount is required for CPA_PERCENT");
        }
        return saleAmount.multiply(terms.payout()).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
    }
}
