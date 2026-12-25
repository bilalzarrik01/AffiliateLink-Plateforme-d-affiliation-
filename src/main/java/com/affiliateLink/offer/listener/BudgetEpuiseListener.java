package com.affiliatelink.offer.listener;

import java.time.Instant;
import java.util.NoSuchElementException;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.affiliatelink.common.BudgetEpuise;
import com.affiliatelink.offer.CampaignStopped;
import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.CampaignStatus;
import com.affiliatelink.offer.repository.CampaignRepository;

import io.micrometer.core.instrument.MeterRegistry;
import com.affiliatelink.common.BusinessTelemetry;

@Component
public class BudgetEpuiseListener {
    private final CampaignRepository campaigns;
    private final ApplicationEventPublisher events;
    private final MeterRegistry meters;

    public BudgetEpuiseListener(CampaignRepository campaigns, ApplicationEventPublisher events, MeterRegistry meters) {
        this.campaigns = campaigns;
        this.events = events;
        this.meters = meters;
    }

    @ApplicationModuleListener
    public void on(BudgetEpuise event) {
        Campaign campaign = campaigns.findByIdForUpdate(event.campaignId())
                .orElseThrow(() -> new NoSuchElementException("Campaign not found"));
        if (campaign.getStatus() != CampaignStatus.ACTIVE) {
            return;
        }
        campaign.pause();
        campaigns.save(campaign);
        BusinessTelemetry.countAfterCommit(meters, "affiliate.campagnes.pauses", "cause", "budget_epuise");
        BusinessTelemetry.LOG.atInfo().addKeyValue("cause", "budget_epuise").log("Campagne mise en pause");
        events.publishEvent(new CampaignStopped(campaign.getId(), Instant.now()));
    }
}
