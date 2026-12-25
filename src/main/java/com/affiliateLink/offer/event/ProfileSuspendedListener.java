package com.affiliatelink.offer.event;

import java.util.List;
import java.time.Instant;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.affiliatelink.offer.CampaignStopped;
import com.affiliatelink.profile.ProfileSuspended;
import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.CampaignStatus;
import com.affiliatelink.offer.repository.CampaignRepository;

import io.micrometer.core.instrument.MeterRegistry;
import com.affiliatelink.common.BusinessTelemetry;

@Component
public class ProfileSuspendedListener {

    private final CampaignRepository campaignRepository;
    private final ApplicationEventPublisher events;
    private final MeterRegistry meters;

    public ProfileSuspendedListener(CampaignRepository campaignRepository, ApplicationEventPublisher events, MeterRegistry meters) {
        this.campaignRepository = campaignRepository;
        this.events = events;
        this.meters = meters;
    }

    @ApplicationModuleListener
    public void on(ProfileSuspended event) {
        List<Campaign> campaigns = campaignRepository
                .findByOffre_AdvertiserIdAndStatus(
                        event.profileId(),
                        CampaignStatus.ACTIVE
                );

        for (Campaign campaign : campaigns) {
            campaign.pause();
            campaignRepository.save(campaign);
            BusinessTelemetry.countAfterCommit(meters, "affiliate.campagnes.pauses", "cause", "advertiser_suspendu");
            BusinessTelemetry.LOG.atInfo().addKeyValue("cause", "advertiser_suspendu").log("Campagne mise en pause");
            events.publishEvent(new CampaignStopped(campaign.getId(), Instant.now()));
        }
    }
}