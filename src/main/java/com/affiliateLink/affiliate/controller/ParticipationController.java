package com.affiliatelink.affiliate.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.affiliatelink.affiliate.dto.ParticipationResponse;
import com.affiliatelink.affiliate.service.ParticipationService;

@RestController
public class ParticipationController {

    private final ParticipationService participationService;

    public ParticipationController(ParticipationService participationService) {
        this.participationService = participationService;
    }

    @PostMapping("/api/v1/campaigns/{id}/participations")
    @ResponseStatus(HttpStatus.CREATED)
    public ParticipationResponse joinCampaign(@PathVariable("id") Long campaignId, @AuthenticationPrincipal Jwt jwt) {
        Long publisherId = Long.valueOf(jwt.getSubject());
        return participationService.joinCampaign(publisherId, campaignId);
    }
}
