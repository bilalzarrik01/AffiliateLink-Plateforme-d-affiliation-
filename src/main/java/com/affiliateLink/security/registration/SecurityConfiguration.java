package com.affiliatelink.security.registration;

import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import jakarta.servlet.DispatcherType;

@Configuration(proxyBeanMethods = false)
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
    SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();

        RequestMatcher advertiser = paths.matcher(
                HttpMethod.POST,
                AuthController.REGISTER_ADVERTISER
        );

        RequestMatcher publisher = paths.matcher(
                HttpMethod.POST,
                AuthController.REGISTER_PUBLISHER
        );
        RequestMatcher login = paths.matcher(HttpMethod.POST, "/api/auth/login");

        http.sessionManagement(session ->
                session.sessionCreationPolicy(
                        SessionCreationPolicy.STATELESS
                )
        );

        http.requestCache(cache -> cache.disable());

        http.logout(logout -> logout.disable());

        http.csrf(csrf ->
                csrf.ignoringRequestMatchers(advertiser, publisher, login)
        );

        http.exceptionHandling(exceptions ->
                exceptions.authenticationEntryPoint(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)
                )
        );

        http.authorizeHttpRequests(auth -> {

            auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll();

            auth.requestMatchers(advertiser, publisher, login)
                    .permitAll();

            auth.requestMatchers(
                    HttpMethod.POST,
                    "/api/advertisers",
                    "/api/publishers",
                    "/api/auth/register/**"
            ).denyAll();

            auth.requestMatchers("/api/admin/**")
                    .hasRole("ADMIN");

            auth.anyRequest().authenticated();
        });

        return http.build();
    }
}
