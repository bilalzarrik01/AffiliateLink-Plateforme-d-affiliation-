package com.affiliatelink.security.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.affiliatelink.security.entity.Credentials;

public interface CredentialsRepository extends JpaRepository<Credentials, Long> {
}
