package com.affiliatelink.affiliate.interceptor;

import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.affiliatelink.affiliate.service.PostbackRateLimiter;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBean(PostbackRateLimiter.class)
public class PostbackRateLimitConfiguration implements WebMvcConfigurer {
    private final PostbackRateLimitInterceptor interceptor;

    public PostbackRateLimitConfiguration(PostbackRateLimiter limiter) {
        this.interceptor = new PostbackRateLimitInterceptor(limiter);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor)
                .addPathPatterns("/api/v1/postbacks", "/api/conversions/postback");
    }
}
