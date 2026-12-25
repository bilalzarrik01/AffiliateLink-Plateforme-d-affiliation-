package com.affiliatelink.affiliate.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "affiliate_commissions")
public class Commission {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long campaignId;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "click_id", unique = true, updatable = false)
    private Click click;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversion_id", unique = true, updatable = false)
    private Conversion conversion;

    @Column(nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CommissionStatus status = CommissionStatus.EN_ATTENTE;

    @Column(length = 255)
    private String refusalReason;

    protected Commission() {
    }

    private Commission(Long campaignId, Click click, Conversion conversion, BigDecimal amount) {
        this.campaignId = campaignId;
        this.click = click;
        this.conversion = conversion;
        this.amount = amount;
    }

    public static Commission forClick(Long campaignId, Click click, BigDecimal amount) {
        return new Commission(campaignId, click, null, amount);
    }

    public static Commission forConversion(Long campaignId, Conversion conversion, BigDecimal amount) {
        return new Commission(campaignId, null, conversion, amount);
    }

    public Long getCampaignId() {
        return campaignId;
    }

    public void decide(CommissionStatus decision, String reason) {
        if (status != CommissionStatus.EN_ATTENTE) {
            throw new IllegalStateException("Commission has already been decided");
        }
        status = decision;
        refusalReason = reason;
    }
}
