package com.affiliatelink.affiliate.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.affiliatelink.affiliate.entity.Conversion;

public interface ConversionRepository extends JpaRepository<Conversion, Long> {

    Optional<Conversion> findByAdvertiserIdAndOrderId(Long advertiserId, String orderNumber);
}
