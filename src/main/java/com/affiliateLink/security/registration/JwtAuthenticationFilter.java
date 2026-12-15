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

import com.affiliatelink.security.jwt.JwtTokenService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Pattern BEARER = Pattern.compile("Bearer ([A-Za-z0-9._~+/-]+=*)", Pattern.CASE_INSENSITIVE);

    private final JwtTokenService tokens;
    private final SecurityProblemHandler problems;

    JwtAuthenticationFilter(JwtTokenService tokens, SecurityProblemHandler problems) {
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
                Authentication authentication = tokens.authenticate(bearer.group(1));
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
