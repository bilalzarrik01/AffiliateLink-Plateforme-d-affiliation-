package com.affiliatelink.affiliate.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "affiliate_clicks")
public class Click {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(length = 16)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "participation_id", nullable = false, updatable = false)
    private Participation participation;

    @Column(name = "ip_hash", nullable = false, length = 64, updatable = false)
    private String ipHash;

    @Column(name = "clicked_at", nullable = false, updatable = false)
    private Instant clickedAt;

    @Column(nullable = false)
    private boolean billable;

    protected Click() {
    }

    public Click(Participation participation, String ipHash, Instant clickedAt, boolean billable) {
        this.participation = participation;
        this.ipHash = ipHash;
        this.clickedAt = clickedAt;
        this.billable = billable;
    }

    public UUID getId() {
        return id;
    }

    public Participation getParticipation() {
        return participation;
    }

    public String getIpHash() {
        return ipHash;
    }

    public Instant getClickedAt() {
        return clickedAt;
    }

    public void markNonBillable() {
        billable = false;
    }

    public boolean isBillable() {
        return billable;
    }
}
