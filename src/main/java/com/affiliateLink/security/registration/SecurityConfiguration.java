package com.affiliatelink.security.registration;

import java.util.Map;
import java.util.function.Supplier;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import com.affiliatelink.security.postback.PostbackTokenService;

import com.affiliatelink.security.authorization.Role;
import com.affiliatelink.security.jwt.JwtProperties;
import com.affiliatelink.security.jwt.JwtTokenService;

import jakarta.servlet.DispatcherType;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(JwtProperties.class)
class SecurityConfiguration {

    @Bean
    PasswordEncoder passwordEncoder() {

        Argon2PasswordEncoder argon2 =
                new Argon2PasswordEncoder(16, 32, 1, 19456, 2);

        return new DelegatingPasswordEncoder(
                "argon2id",
                Map.of("argon2id", argon2)
        );
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService users, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    @Bean
    @Order(1)
    SecurityFilterChain publicAuthFilterChain(HttpSecurity http) throws Exception {
        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
        RequestMatcher advertiser = paths.matcher(HttpMethod.POST, AuthController.REGISTER_ADVERTISER);
        RequestMatcher publisher = paths.matcher(HttpMethod.POST, AuthController.REGISTER_PUBLISHER);
        RequestMatcher login = paths.matcher(HttpMethod.POST, "/api/auth/login");
        RequestMatcher tracking = paths.matcher(HttpMethod.GET, "/r/{code}");
        RequestMatcher health = paths.matcher(HttpMethod.GET, "/actuator/health");
        RequestMatcher liveness = paths.matcher(HttpMethod.GET, "/actuator/health/liveness");
        RequestMatcher readiness = paths.matcher(HttpMethod.GET, "/actuator/health/readiness");

        http.securityMatchers(matchers -> matchers.requestMatchers(
                advertiser, publisher, login, tracking, health, liveness, readiness));
        configureStateless(http);
        http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtTokenService tokens, ObjectMapper mapper, PostbackTokenService postbackTokens)
            throws Exception {
        configureStateless(http);
        SecurityProblemHandler problems = new SecurityProblemHandler(mapper);
        http.exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(problems).accessDeniedHandler(problems));
        var paths = PathPatternRequestMatcher.withDefaults();
        RequestMatcher postback = new OrRequestMatcher(
                paths.matcher(HttpMethod.POST, "/api/v1/postbacks"),
                paths.matcher(HttpMethod.POST, "/api/conversions/postback"));
        http.addFilterBefore(new JwtAuthenticationFilter(tokens, problems, postbackTokens, postback),
                AnonymousAuthenticationFilter.class);

        http.authorizeHttpRequests(auth -> {
            auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
            auth.requestMatchers("/api/admin/**").hasRole("ADMIN");
            auth.requestMatchers("/actuator/**").hasRole("ADMIN");
            auth.requestMatchers(HttpMethod.GET, "/api/advertisers", "/api/publishers").hasRole("ADMIN");
            auth.requestMatchers(HttpMethod.GET, "/api/advertisers/{id}")
                    .access((user, context) -> profileAccess(user, context, Role.ADVERTISER));
            auth.requestMatchers(HttpMethod.GET, "/api/publishers/{id}")
                    .access((user, context) -> profileAccess(user, context, Role.PUBLISHER));
            auth.requestMatchers(HttpMethod.GET, "/api/offres").authenticated();
            auth.requestMatchers(HttpMethod.GET, "/api/advertisers/me/dashboard").hasRole("ADVERTISER");
            auth.requestMatchers(HttpMethod.GET, "/api/publishers/me/dashboard").hasRole("PUBLISHER");
            auth.requestMatchers(HttpMethod.POST, "/api/offres", "/api/advertisers/me/postback-tokens").hasRole("ADVERTISER");
            auth.requestMatchers(HttpMethod.PATCH, "/api/commissions/{id}/status").hasRole("ADVERTISER");
            auth.requestMatchers(postback).hasAuthority(PostbackTokenService.WRITE_AUTHORITY);
            auth.requestMatchers(HttpMethod.GET, "/api/offres/{id}", "/api/campaigns").hasAnyRole("ADVERTISER", "ADMIN");
            auth.requestMatchers(HttpMethod.PUT, "/api/offres/{id}").hasAnyRole("ADVERTISER", "ADMIN");
            auth.requestMatchers(HttpMethod.POST, "/api/offres/{id}/campaigns").hasAnyRole("ADVERTISER", "ADMIN");
            auth.requestMatchers(HttpMethod.POST, "/api/v1/campaigns/{id}/participations").hasRole("PUBLISHER");
            auth.requestMatchers(HttpMethod.PATCH, "/api/campaigns/{id}/activate", "/api/campaigns/{id}/pause",
                    "/api/campaigns/{id}/end").hasAnyRole("ADVERTISER", "ADMIN");
            auth.anyRequest().denyAll();
        });
        return http.build();
    }

    private void configureStateless(HttpSecurity http) {
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        http.requestCache(AbstractHttpConfigurer::disable);
        http.logout(AbstractHttpConfigurer::disable);
        http.csrf(AbstractHttpConfigurer::disable);
    }

    private AuthorizationDecision profileAccess(Supplier<? extends Authentication> user,
            RequestAuthorizationContext context, Role ownerRole) {
        Authentication authentication = user.get();
        boolean admin = authentication.getAuthorities().contains(Role.ADMIN.authority());
        boolean ownerRoleMatches = authentication.getAuthorities().contains(ownerRole.authority());
        String requestedId = context.getVariables().get("id");
        boolean ownsProfile = ownerRoleMatches && authentication.getName().equals(requestedId);
        return new AuthorizationDecision(admin || ownsProfile);
    }
}
