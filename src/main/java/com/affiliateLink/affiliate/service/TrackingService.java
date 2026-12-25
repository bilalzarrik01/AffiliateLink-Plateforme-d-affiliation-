package com.affiliatelink.affiliate.service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.NoSuchElementException;
import java.util.StringJoiner;
import java.util.UUID;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriUtils;

import com.affiliatelink.affiliate.entity.Click;
import com.affiliatelink.affiliate.entity.Participation;
import com.affiliatelink.affiliate.repository.ClickRepository;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.offer.CampaignApi;

import com.affiliatelink.common.BusinessTelemetry;

@Service
public class TrackingService {

    private static final String CLICK_PARAMETER = "aff_click_id";

    private final ParticipationRepository participations;
    private final ClickRepository clicks;
    private final CampaignApi campaigns;
    private final IpHasher ipHasher;
    private final CommissionService commissions;
    private final MeterRegistry meters;
    private final AffiliateRules rules;

    TrackingService(ParticipationRepository participations, ClickRepository clicks, CampaignApi campaigns,
            IpHasher ipHasher, CommissionService commissions, MeterRegistry meterRegistry,
            AffiliateRules rules) {
        this.participations = participations;
        this.clicks = clicks;
        this.campaigns = campaigns;
        this.ipHasher = ipHasher;
        this.commissions = commissions;
        this.meters = meterRegistry;
        this.rules = rules;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public URI trackClick(String trackingCode, String ipAddress) {
        Participation participation = participations.findByTrackingCodeForUpdate(trackingCode)
                .orElseThrow(() -> new NoSuchElementException("Tracking link not found"));
        if (!participation.isActive()) {
            throw new NoSuchElementException("Tracking link not found");
        }

        String landingUrl = campaigns.findActiveCampaignLandingUrl(participation.getCampaignId())
                .orElseThrow(() -> new NoSuchElementException("Tracking link not found"));
        URI destination = parseDestination(landingUrl);

        String ipHash = ipHasher.hash(ipAddress);
        Instant clickedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant windowStart = clickedAt.minus(rules.billableClickInterval());
        boolean recentBillableClick = clicks.existsByParticipation_IdAndIpHashAndBillableTrueAndClickedAtAfter(
                participation.getId(), ipHash, windowStart);

        Click click = clicks.save(new Click(participation, ipHash, clickedAt, !recentBillableClick));
        if (click.isBillable()) {
            commissions.recordClick(click);
        }
        String billable = Boolean.toString(click.isBillable());
        BusinessTelemetry.countAfterCommit(meters, "affiliate.clics", "facturable", billable);
        BusinessTelemetry.LOG.atDebug().addKeyValue("facturable", billable).log("Clic traite");
        return appendClickId(destination, click.getId());
    }

    private URI parseDestination(String landingUrl) {
        URI destination;
        try {
            destination = URI.create(landingUrl);
        } catch (IllegalArgumentException exception) {
            throw new NoSuchElementException("Tracking link not found");
        }

        String scheme = destination.getScheme();
        boolean http = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
        if (!http || destination.getHost() == null || destination.getUserInfo() != null) {
            throw new NoSuchElementException("Tracking link not found");
        }
        return destination;
    }

    private URI appendClickId(URI destination, UUID clickId) {
        StringJoiner query = new StringJoiner("&");
        String originalQuery = destination.getRawQuery();
        if (originalQuery != null && !originalQuery.isEmpty()) {
            for (String parameter : originalQuery.split("&", -1)) {
                int equals = parameter.indexOf('=');
                String name = equals < 0 ? parameter : parameter.substring(0, equals);
                if (!CLICK_PARAMETER.equals(UriUtils.decode(name, StandardCharsets.UTF_8))) {
                    query.add(parameter);
                }
            }
        }
        query.add(CLICK_PARAMETER + "=" + clickId);
        String fragment = destination.getRawFragment();
        return URI.create(destination.getScheme() + "://" + destination.getRawAuthority()
                + destination.getRawPath() + "?" + query + (fragment == null ? "" : "#" + fragment));
    }
}
