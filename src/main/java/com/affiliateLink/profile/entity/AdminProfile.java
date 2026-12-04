package com.affiliatelink.profile.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "profile_admins")
public class AdminProfile extends Profile {

    protected AdminProfile() {
    }

    public AdminProfile(String email) {
        super(email);
    }
}
