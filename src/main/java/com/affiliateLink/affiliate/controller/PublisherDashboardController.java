package com.affiliatelink.affiliate.controller;

import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.affiliatelink.affiliate.dto.PublisherDashboardItem;
import com.affiliatelink.affiliate.service.PublisherDashboardService;

@RestController
public class PublisherDashboardController {
    private final PublisherDashboardService dashboard;

    public PublisherDashboardController(PublisherDashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/api/publishers/me/dashboard")
    public Page<PublisherDashboardItem> getDashboard(Principal publisher,
            @PageableDefault(size = 10, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return dashboard.getDashboard(Long.valueOf(publisher.getName()), pageable);
    }
}
