package com.affiliatelink.affiliate.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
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

import io.micrometer.core.instrument.MeterRegistry;
import com.affiliatelink.common.BusinessTelemetry;
import com.affiliatelink.affiliate.service.PostbackRejection.Reason;
import io.micrometer.core.instrument.Timer;

@Service
public class ConversionService {

    private final ClickRepository clicks;
    private final ConversionRepository conversions;
    private final CampaignApi campaigns;
    private final JdbcTemplate jdbc;
    private final CommissionService commissions;
    private final ObservationRegistry observations;
    private final MeterRegistry meters;
    private final AffiliateRules rules;
    private final TransactionTemplate transactions;

    public ConversionService(ClickRepository clicks, ConversionRepository conversions, CampaignApi campaigns,
            JdbcTemplate jdbc, CommissionService commissions, ObservationRegistry observations,
            MeterRegistry meters, AffiliateRules rules, PlatformTransactionManager transactionManager) {
        this.clicks = clicks;
        this.conversions = conversions;
        this.campaigns = campaigns;
        this.jdbc = jdbc;
        this.commissions = commissions;
        this.observations = observations;
        this.meters = meters;
        this.rules = rules;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public Declaration declareConversion(Long advertiserId, ConversionRequest request) {
        // Les tags restent à faible cardinalité; ni orderId, ni clickId, ni advertiserId ne deviennent des tags.
        return Observation.createNotStarted("affiliate.conversion.declare", observations)
                .lowCardinalityKeyValue("operation", "declare-conversion")
                .observe(() -> measureDeclaration(advertiserId, request));
    }

    private Declaration measureDeclaration(Long advertiserId, ConversionRequest request) {
        Timer.Sample sample = Timer.start(meters);
        String outcome = "refuse";
        Reason reason = Reason.AUCUNE;
        try {
            Declaration declaration = transactions.execute(status -> declareConversionObserved(advertiserId, request));
            outcome = declaration.created() ? "accepte" : "doublon";
            return declaration;
        } catch (PostbackRejection exception) {
            reason = exception.reason();
            throw exception;
        } catch (AccessDeniedException exception) {
            reason = Reason.AUTRE_MARQUE;
            throw exception;
        } finally {
            sample.stop(meters.timer("affiliate.postbacks", "resultat", outcome, "raison", reason.name()));
            BusinessTelemetry.LOG.atInfo().addKeyValue("resultat", outcome)
                    .addKeyValue("raison", reason.name()).log("Postback traite");
        }
    }

    private Declaration declareConversionObserved(Long advertiserId, ConversionRequest request) {
        Click click = clicks.findById(request.clickId())
                .orElseThrow(() -> new PostbackRejection(HttpStatus.NOT_FOUND, Reason.CLIC_INCONNU, "Click not found"));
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
            if (insertConversion(advertiserId, request, now) == 0) {
                Conversion saved = conversions.findByAdvertiserIdAndOrderId(advertiserId, request.orderNumber())
                        .orElseThrow();
                return new Declaration(matchDeclaration(saved, request), false);
            }
        } catch (DuplicateKeyException duplicate) {
            Conversion saved = conversions.findByAdvertiserIdAndOrderId(advertiserId, request.orderNumber())
                    .orElseThrow(() -> duplicate);
            return new Declaration(matchDeclaration(saved, request), false);
        }

        Conversion saved = conversions.findByAdvertiserIdAndOrderId(advertiserId, request.orderNumber()).orElseThrow();
        commissions.recordConversion(saved, click.getParticipation().getCampaignId());
        return new Declaration(matchDeclaration(saved, request), true);
    }

    private int insertConversion(Long advertiserId, ConversionRequest request, Instant now) {
        return jdbc.update(connection -> {
            boolean postgres = connection.getMetaData().getDatabaseProductName().equals("PostgreSQL");
            String sql = postgres ? """
                    INSERT INTO affiliate_conversions (click_id, advertiser_id, order_id, type, sale_amount, converted_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT ON CONSTRAINT uk_affiliate_conversion_advertiser_order DO NOTHING
                    """ : """
                    INSERT INTO affiliate_conversions (click_id, advertiser_id, order_id, type, sale_amount, converted_at)
                    VALUES (UNHEX(REPLACE(?, '-', '')), ?, ?, ?, ?, ?)
                    """;
            var statement = connection.prepareStatement(sql);
            statement.setObject(1, postgres ? request.clickId() : request.clickId().toString());
            statement.setLong(2, advertiserId);
            statement.setString(3, request.orderNumber());
            statement.setString(4, request.type().name());
            statement.setBigDecimal(5, request.saleAmount());
            statement.setObject(6, postgres ? now.atOffset(ZoneOffset.UTC) : LocalDateTime.ofInstant(now, ZoneOffset.UTC));
            return statement;
        });
    }

    private void validateNewConversion(Click click, ConversionKind kind, ConversionType type, Instant now) {
        if (click.getClickedAt().isBefore(now.minus(rules.attributionWindow()))) {
            throw new PostbackRejection(HttpStatus.CONFLICT, Reason.FENETRE_DEPASSEE,
                    "Click is outside the attribution window");
        }

        boolean compatible = switch (kind) {
            case REGISTRATION -> type == ConversionType.REGISTRATION;
            case SALE -> type == ConversionType.SALE;
            case NONE -> false;
        };
        if (!compatible) {
            throw new PostbackRejection(HttpStatus.CONFLICT, Reason.TYPE_INCOMPATIBLE,
                    "Conversion type is incompatible with the campaign");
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
