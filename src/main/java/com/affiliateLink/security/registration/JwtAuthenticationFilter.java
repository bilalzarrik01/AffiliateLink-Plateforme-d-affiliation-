package com.affiliatelink.security.registration;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import com.affiliatelink.security.postback.PostbackTokenService;

import com.affiliatelink.security.jwt.JwtTokenService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Pattern BEARER = Pattern.compile("Bearer ([A-Za-z0-9._~+/-]+=*)", Pattern.CASE_INSENSITIVE);

    private final JwtTokenService tokens;
    private final SecurityProblemHandler problems;

    private final PostbackTokenService postbackTokens;
    private final RequestMatcher postback;

    JwtAuthenticationFilter(JwtTokenService tokens, SecurityProblemHandler problems,
            PostbackTokenService postbackTokens, RequestMatcher postback) {
        this.postbackTokens = postbackTokens;
        this.postback = postback;
        this.tokens = tokens;
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (StringUtils.startsWithIgnoreCase(header, "Bearer")) {
            try {
                Matcher bearer = BEARER.matcher(header);
                if (!bearer.matches()) {
                    throw new BadCredentialsException("Invalid bearer header");
                }
                Authentication authentication = postback.matches(request)
                        ? postbackTokens.authenticate(bearer.group(1))
                        : tokens.authenticate(bearer.group(1));
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
            } catch (BadCredentialsException exception) {
                SecurityContextHolder.clearContext();
                problems.commence(request, response, exception);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
