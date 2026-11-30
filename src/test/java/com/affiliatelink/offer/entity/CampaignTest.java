package com.affiliatelink.offer.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.affiliatelink.profile.Niche;

class CampaignTest {

    @ParameterizedTest
    @MethodSource("allowedTransitions")
    void shouldApplyEveryAllowedStatusTransition(
            CampaignStatus currentStatus,
            Transition transition,
            CampaignStatus expectedStatus) {
        // Given
        Campaign campaign = campaignAtStatus(currentStatus, false);

        // When
        applyTransition(campaign, transition);

        // Then
        assertThat(campaign.getStatus()).isEqualTo(expectedStatus);
    }

    static Stream<Arguments> allowedTransitions() {
        return Stream.of(
                Arguments.of(CampaignStatus.DRAFT, Transition.ACTIVATE, CampaignStatus.ACTIVE),
                Arguments.of(CampaignStatus.PAUSED, Transition.ACTIVATE, CampaignStatus.ACTIVE),
                Arguments.of(CampaignStatus.ACTIVE, Transition.PAUSE, CampaignStatus.PAUSED),
                Arguments.of(CampaignStatus.ACTIVE, Transition.END, CampaignStatus.ENDED),
                Arguments.of(CampaignStatus.PAUSED, Transition.END, CampaignStatus.ENDED));
    }

    @ParameterizedTest
    @MethodSource("forbiddenTransitions")
    void shouldRejectEveryForbiddenStatusTransition(
            CampaignStatus currentStatus,
            Transition transition,
            boolean expired) {
        // Given
        Campaign campaign = campaignAtStatus(currentStatus, expired);

        // When / Then
        assertThatThrownBy(() -> applyTransition(campaign, transition))
                .isInstanceOf(IllegalStateException.class);
    }

    static Stream<Arguments> forbiddenTransitions() {
        return Stream.of(
                Arguments.of(CampaignStatus.ACTIVE, Transition.ACTIVATE, false),
                Arguments.of(CampaignStatus.ENDED, Transition.ACTIVATE, false),
                Arguments.of(CampaignStatus.DRAFT, Transition.PAUSE, false),
                Arguments.of(CampaignStatus.PAUSED, Transition.PAUSE, false),
                Arguments.of(CampaignStatus.ENDED, Transition.PAUSE, false),
                Arguments.of(CampaignStatus.DRAFT, Transition.END, false),
                Arguments.of(CampaignStatus.ENDED, Transition.END, false));
    }

    @Test
    void shouldRejectActivationOfExpiredCampaign() {
        // Given
        Campaign campaign = campaignAtStatus(CampaignStatus.DRAFT, true);

        // When / Then
        assertThatThrownBy(campaign::activate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot activate an expired campaign");
    }

    @Test
    void shouldRejectCampaignWhenEndDateIsNotAfterStartDate() {
        // When / Then
        assertThatThrownBy(() -> new Campaign(
                "Test campaign",
                LocalDate.now(),
                LocalDate.now(),
                new BigDecimal("100.00"),
                PayoutModel.CPA_FIXED,
                new BigDecimal("10.00"),
                new Offre(1L, "Test offer", "Description", "https://example.com", Niche.TECH)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("End date must be after start date");
    }

    @ParameterizedTest
    @MethodSource("invalidPayouts")
    void shouldRejectInvalidPayoutValues(PayoutModel payoutModel, BigDecimal payoutValue) {
        // When / Then
        assertThatThrownBy(() -> new Campaign(
                "Test campaign",
                LocalDate.now(),
                LocalDate.now().plusDays(1),
                new BigDecimal("100.00"),
                payoutModel,
                payoutValue,
                new Offre(1L, "Test offer", "Description", "https://example.com", Niche.TECH)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> invalidPayouts() {
        return Stream.of(
                Arguments.of(PayoutModel.CPC, BigDecimal.ZERO),
                Arguments.of(PayoutModel.CPL, new BigDecimal("-1.00")),
                Arguments.of(PayoutModel.CPA_FIXED, BigDecimal.ZERO),
                Arguments.of(PayoutModel.CPA_PERCENT, new BigDecimal("-0.01")),
                Arguments.of(PayoutModel.CPA_PERCENT, new BigDecimal("100.01")));
    }

    private static Campaign campaignAtStatus(CampaignStatus status, boolean expired) {
        LocalDate today = LocalDate.now();
        Campaign campaign = new Campaign(
                "Test campaign",
                today.minusDays(10),
                expired ? today.minusDays(1) : today.plusDays(10),
                new BigDecimal("100.00"),
                PayoutModel.CPA_FIXED,
                new BigDecimal("10.00"),
                new Offre(1L, "Test offer", "Description", "https://example.com", Niche.TECH));

        if (status == CampaignStatus.ACTIVE) {
            campaign.activate();
        } else if (status == CampaignStatus.PAUSED) {
            campaign.activate();
            campaign.pause();
        } else if (status == CampaignStatus.ENDED) {
            campaign.activate();
            campaign.end();
        }

        return campaign;
    }

    private static void applyTransition(Campaign campaign, Transition transition) {
        switch (transition) {
            case ACTIVATE -> campaign.activate();
            case PAUSE -> campaign.pause();
            case END -> campaign.end();
        }
    }

    private enum Transition {
        ACTIVATE,
        PAUSE,
        END
    }
}
