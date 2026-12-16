package com.affiliatelink.affiliate.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.affiliatelink.affiliate.dto.ConversionRequest;
import com.affiliatelink.affiliate.dto.ConversionResponse;
import com.affiliatelink.affiliate.entity.Click;
import com.affiliatelink.affiliate.entity.Conversion;
import com.affiliatelink.affiliate.entity.ConversionType;
import com.affiliatelink.affiliate.repository.ClickRepository;
import com.affiliatelink.affiliate.repository.ConversionRepository;
import com.affiliatelink.offer.CampaignApi;
import com.affiliatelink.offer.CampaignApi.ConversionKind;
import com.affiliatelink.offer.CampaignApi.ConversionTerms;

@Service
public class ConversionService {

    private static final Duration CONVERSION_WINDOW = Duration.ofDays(30);

    private final ClickRepository clicks;
    private final ConversionRepository conversions;
    private final CampaignApi campaigns;
    private final JdbcTemplate jdbc;
    private final CommissionService commissions;

    public ConversionService(ClickRepository clicks, ConversionRepository conversions, CampaignApi campaigns,
            JdbcTemplate jdbc, CommissionService commissions) {
        this.clicks = clicks;
        this.conversions = conversions;
        this.campaigns = campaigns;
        this.jdbc = jdbc;
        this.commissions = commissions;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Declaration declareConversion(Long advertiserId, ConversionRequest request) {
        Click click = clicks.findById(request.clickId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Click not found"));
        ConversionTerms terms = campaigns.findConversionTerms(click.getParticipation().getCampaignId())
                .filter(campaign -> campaign.advertiserId().equals(advertiserId))
                .orElseThrow(() -> new AccessDeniedException("Advertiser does not own this campaign"));

        Optional<Conversion> existing = conversions.findByAdvertiserIdAndOrderId(advertiserId, request.orderNumber());
        if (existing.isPresent()) {
            return new Declaration(matchDeclaration(existing.get(), request), false);
        }

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        validateNewConversion(click, terms.kind(), request.type(), now);
        try {
            insertConversion(advertiserId, request, now);
        } catch (DuplicateKeyException duplicate) {
            Conversion saved = conversions.findByAdvertiserIdAndOrderId(advertiserId, request.orderNumber())
                    .orElseThrow(() -> duplicate);
            return new Declaration(matchDeclaration(saved, request), false);
        }

        Conversion saved = conversions.findByAdvertiserIdAndOrderId(advertiserId, request.orderNumber()).orElseThrow();
        commissions.recordConversion(saved, click.getParticipation().getCampaignId());
        return new Declaration(matchDeclaration(saved, request), true);
    }

    private void insertConversion(Long advertiserId, ConversionRequest request, Instant now) {
        jdbc.update("""
                INSERT INTO affiliate_conversions (click_id, advertiser_id, order_id, type, sale_amount, converted_at)
                VALUES (UNHEX(REPLACE(?, '-', '')), ?, ?, ?, ?, ?)
                """, request.clickId().toString(), advertiserId, request.orderNumber(),
                request.type().name(), request.saleAmount(), LocalDateTime.ofInstant(now, ZoneOffset.UTC));
    }

    private void validateNewConversion(Click click, ConversionKind kind, ConversionType type, Instant now) {
        if (click.getClickedAt().isBefore(now.minus(CONVERSION_WINDOW))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Click is older than 30 days");
        }

        boolean compatible = switch (kind) {
            case REGISTRATION -> type == ConversionType.REGISTRATION;
            case SALE -> type == ConversionType.SALE;
            case NONE -> false;
        };
        if (!compatible) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Conversion type is incompatible with the campaign");
        }
    }

    private ConversionResponse matchDeclaration(Conversion conversion, ConversionRequest request) {
        if (!conversion.getClick().getId().equals(request.clickId())
                || conversion.getType() != request.type()
                || !conversion.getOrderId().equals(request.orderNumber())
                || !sameAmount(conversion.getSaleAmount(), request.saleAmount())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Order number is already used by another conversion");
        }

        return new ConversionResponse(conversion.getId(), conversion.getClick().getId(), conversion.getAdvertiserId(),
                conversion.getOrderId(), conversion.getType(), conversion.getSaleAmount(), conversion.getConvertedAt());
    }

    private boolean sameAmount(BigDecimal stored, BigDecimal requested) {
        return stored == null ? requested == null : requested != null && stored.compareTo(requested) == 0;
    }

    public record Declaration(ConversionResponse conversion, boolean created) {
    }
}
