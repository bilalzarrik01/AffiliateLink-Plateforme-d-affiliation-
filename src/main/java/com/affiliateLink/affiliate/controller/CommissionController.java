package com.affiliatelink.affiliate.controller;

import java.security.Principal;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.affiliatelink.affiliate.dto.CommissionStatusRequest;
import com.affiliatelink.affiliate.entity.CommissionStatus;
import com.affiliatelink.affiliate.service.CommissionService;

import jakarta.validation.Valid;

@RestController
public class CommissionController {
    private final CommissionService commissions;

    public CommissionController(CommissionService commissions) {
        this.commissions = commissions;
    }

    @PatchMapping("/api/commissions/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@PathVariable("id") Long id, @Valid @RequestBody CommissionStatusRequest request,
            Principal advertiser) {
        CommissionStatus status = switch (request.status()) {
            case VALIDEE -> CommissionStatus.VALIDEE;
            case REFUSEE -> CommissionStatus.REFUSEE;
        };
        commissions.decide(Long.valueOf(advertiser.getName()), id, status, request.reason());
    }
}
