package com.affiliatelink.affiliate.entity;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "affiliate_participations", uniqueConstraints = {
        @UniqueConstraint(name = "uk_participation_publisher_campaign", columnNames = {"publisher_id", "campaign_id"}),
        @UniqueConstraint(name = "uk_participation_tracking_code", columnNames = "tracking_code")
})
public class Participation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "publisher_id", nullable = false, updatable = false)
    private Long publisherId;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "tracking_code", nullable = false, updatable = false)
    private String trackingCode;

    @Column(nullable = false)
    private boolean active = true;

    protected Participation() {
    }

    public Participation(Long publisherId, Long campaignId, String trackingCode) {
        this.publisherId = Objects.requireNonNull(publisherId, "Publisher ID is required");
        this.campaignId = Objects.requireNonNull(campaignId, "Campaign ID is required");
        if (trackingCode == null || trackingCode.isBlank()) {
            throw new IllegalArgumentException("Tracking code is required");
        }
        this.trackingCode = trackingCode;
    }

    public Long getId() {
        return id;
    }

    public Long getPublisherId() {
        return publisherId;
    }

    public Long getCampaignId() {
        return campaignId;
    }

    public String getTrackingCode() {
        return trackingCode;
    }

    public boolean isActive() {
        return active;
    }

    public void deactivate() {
        active = false;
    }
}
