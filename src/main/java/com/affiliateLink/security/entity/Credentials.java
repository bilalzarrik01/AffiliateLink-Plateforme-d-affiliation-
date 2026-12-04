package com.affiliatelink.security.entity;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "security_credentials")
public class Credentials {

    @Id
    @Column(name = "profile_id")
    private Long profileId;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    protected Credentials() {
    }

    /**
     * Accepts an encoded password produced by the caller's password encoder.
     */
    public Credentials(Long profileId, String passwordHash) {
        this.profileId = Objects.requireNonNull(profileId, "Profile ID is required");
        if (passwordHash == null || passwordHash.isBlank()) {
            throw new IllegalArgumentException("Encoded password is required");
        }
        this.passwordHash = passwordHash;
    }

    public Long getProfileId() {
        return profileId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }
}
