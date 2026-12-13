package com.affiliatelink.affiliate.service;

import java.util.Locale;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import com.affiliatelink.affiliate.dto.ParticipationResponse;
import com.affiliatelink.affiliate.entity.Participation;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.common.exception.PublisherNotFoundException;
import com.affiliatelink.offer.CampaignApi;
import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;

@Service
public class ParticipationService {

    private static final String ALREADY_JOINED = "Publisher has already joined this campaign";

    private final ParticipationRepository participations;
    private final ProfileIdentityApi profiles;
    private final CampaignApi campaigns;
    private final String trackingBaseUrl;

    public ParticipationService(ParticipationRepository participations, ProfileIdentityApi profiles,
            CampaignApi campaigns, @Value("${app.affiliate.tracking-base-url}") String trackingBaseUrl) {
        this.participations = participations;
        this.profiles = profiles;
        this.campaigns = campaigns;
        this.trackingBaseUrl = trackingBaseUrl;
    }

    @Transactional
    public ParticipationResponse joinCampaign(Long publisherId, Long campaignId) {
        requireActivePublisher(publisherId);

        if (!campaigns.isCampaignActive(campaignId)) {
            throw new IllegalStateException("Campaign is not active");
        }
        if (participations.existsByPublisherIdAndCampaignId(publisherId, campaignId)) {
            throw new IllegalStateException(ALREADY_JOINED);
        }

        String trackingCode = generateTrackingCode();
        Participation saved = saveParticipation(new Participation(publisherId, campaignId, trackingCode));
        String trackingUrl = UriComponentsBuilder.fromUriString(trackingBaseUrl)
                .pathSegment("r", trackingCode)
                .toUriString();
        return new ParticipationResponse(saved.getId(), saved.getPublisherId(), saved.getCampaignId(),
                saved.getTrackingCode(), trackingUrl, saved.isActive());
    }

    private void requireActivePublisher(Long publisherId) {
        ProfileIdentity publisher = profiles.findById(publisherId)
                .orElseThrow(() -> new PublisherNotFoundException(publisherId));
        if (publisher.kind() != ProfileKind.PUBLISHER) {
            throw new AccessDeniedException("Only publishers can join campaigns");
        }
        if (!publisher.active()) {
            throw new IllegalStateException("Publisher is not active");
        }
    }

    private String generateTrackingCode() {
        String trackingCode;
        do {
            trackingCode = UUID.randomUUID().toString();
        } while (participations.existsByTrackingCode(trackingCode));
        return trackingCode;
    }

    private Participation saveParticipation(Participation participation) {
        try {
            return participations.saveAndFlush(participation);
        } catch (DataIntegrityViolationException e) {

            if (e.getCause() instanceof ConstraintViolationException violation) {
                String name = violation.getConstraintName();

                if (name != null) {
                    name = name.toUpperCase(Locale.ROOT);

                    if (name.contains("UK_PARTICIPATION_PUBLISHER_CAMPAIGN")) {
                        throw new IllegalStateException(ALREADY_JOINED, e);
                    }

                    if (name.contains("UK_PARTICIPATION_TRACKING_CODE")) {
                        throw new IllegalStateException("Tracking code already exists. Try again.", e);
                    }
                }
            }

            throw e;
        }
    }
}
