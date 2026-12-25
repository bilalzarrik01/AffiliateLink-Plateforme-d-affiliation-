package com.affiliatelink.affiliate.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AffiliateRules.class)
class AffiliateConfiguration {
}
