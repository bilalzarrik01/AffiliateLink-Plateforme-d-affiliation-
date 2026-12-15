package com.affiliatelink.affiliate.entity;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "affiliate_conversions", uniqueConstraints = @UniqueConstraint(
        name = "uk_affiliate_conversion_advertiser_order", columnNames = {"advertiser_id", "order_id"}))
public class Conversion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "click_id", nullable = false, updatable = false)
    private Click click;

    @Column(name = "advertiser_id", nullable = false, updatable = false)
    private Long advertiserId;

    @Column(name = "order_id", nullable = false, updatable = false)
    private String orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12, updatable = false)
    private ConversionType type;

    @Column(name = "sale_amount", precision = 15, scale = 2, updatable = false)
    private BigDecimal saleAmount;

    @Column(name = "converted_at", nullable = false, updatable = false)
    private Instant convertedAt;

    protected Conversion() {
    }

    public Conversion(Click click, Long advertiserId, String orderId, ConversionType type,
            BigDecimal saleAmount, Instant convertedAt) {
        this.click = click;
        this.advertiserId = advertiserId;
        this.orderId = orderId;
        this.type = type;
        this.saleAmount = saleAmount;
        this.convertedAt = convertedAt;
    }

    public Long getId() {
        return id;
    }

    public Click getClick() {
        return click;
    }

    public Long getAdvertiserId() {
        return advertiserId;
    }

    public String getOrderId() {
        return orderId;
    }

    public ConversionType getType() {
        return type;
    }

    public BigDecimal getSaleAmount() {
        return saleAmount;
    }

    public Instant getConvertedAt() {
        return convertedAt;
    }
}
