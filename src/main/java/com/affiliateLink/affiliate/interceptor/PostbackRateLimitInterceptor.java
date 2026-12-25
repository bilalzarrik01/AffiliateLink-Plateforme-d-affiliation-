package com.affiliatelink.affiliate.interceptor;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

import com.affiliatelink.common.exception.PostbackRateLimitExceededException;
import com.affiliatelink.affiliate.service.PostbackRateLimiter;
import com.affiliatelink.security.postback.PostbackTokenService;

public class PostbackRateLimitInterceptor implements HandlerInterceptor {
    private final PostbackRateLimiter rateLimiter;

    public PostbackRateLimitInterceptor(PostbackRateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @Override
    public boolean preHandle(jakarta.servlet.http.HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response, Object handler) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getAuthorities().stream()
                        .noneMatch(authority -> PostbackTokenService.WRITE_AUTHORITY.equals(authority.getAuthority()))) {
            throw new AuthenticationCredentialsNotFoundException("Authenticated advertiser required");
        }

        Long advertiserId;
        try {
            advertiserId = Long.valueOf(authentication.getName());
        } catch (NumberFormatException exception) {
            throw new AuthenticationCredentialsNotFoundException("Authenticated advertiser required", exception);
        }

        PostbackRateLimiter.Decision decision = rateLimiter.tryAcquire(advertiserId);
        if (!decision.allowed()) {
            throw new PostbackRateLimitExceededException(decision.retryAfterSeconds());
        }
        return true;
    }
}
