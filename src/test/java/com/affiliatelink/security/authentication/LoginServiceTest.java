package com.affiliatelink.security.authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;
import com.affiliatelink.security.authorization.Role;
import com.affiliatelink.security.jwt.JwtTokenService;

@ExtendWith(MockitoExtension.class)
class LoginServiceTest {

    private static final String EMAIL = "login@example.test";
    private static final String PASSWORD = "test-only login phrase";

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private ProfileIdentityApi profiles;

    @Mock
    private JwtTokenService tokens;

    @InjectMocks
    private LoginService loginService;

    @Test
    void authenticatesTheRequestAndReturnsAnAccessToken() {
        Authentication request = UsernamePasswordAuthenticationToken.unauthenticated("LOGIN@EXAMPLE.TEST", PASSWORD);
        when(authenticationManager.authenticate(request)).thenReturn(authenticatedUser());
        when(profiles.findByEmail(EMAIL)).thenReturn(Optional.of(new ProfileIdentity(7L, ProfileKind.PUBLISHER, true, 2)));
        when(tokens.issueAccessToken(7L, Role.PUBLISHER, 2)).thenReturn("test-access-token");

        LoginResult result = loginService.login("LOGIN@EXAMPLE.TEST", PASSWORD);

        assertThat(result).isEqualTo(new LoginResult(7L, Role.PUBLISHER, "test-access-token", "Bearer"));
        verify(tokens).issueAccessToken(7L, Role.PUBLISHER, 2);
    }

    @Test
    void returnsTheSameErrorForInvalidPasswordUnknownEmailAndDisabledAccount() {
        when(authenticationManager.authenticate(any(Authentication.class)))
                .thenThrow(new BadCredentialsException("Wrong password"),
                        new UsernameNotFoundException("Unknown email"),
                        new DisabledException("Inactive profile"));

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> loginService.login(EMAIL, PASSWORD))
                    .isInstanceOf(BadCredentialsException.class)
                    .hasMessage("Invalid credentials");
        }
        verifyNoInteractions(profiles);
        verifyNoInteractions(tokens);
    }

    @Test
    void rejectsAProfileThatBecameInactiveAfterPasswordVerification() {
        when(authenticationManager.authenticate(any(Authentication.class))).thenReturn(authenticatedUser());
        when(profiles.findByEmail(EMAIL)).thenReturn(Optional.of(new ProfileIdentity(7L, ProfileKind.PUBLISHER, false, 1)));

        assertThatThrownBy(() -> loginService.login(EMAIL, PASSWORD))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid credentials");
    }

    @Test
    void rejectsAProfileThatNoLongerExistsAfterPasswordVerification() {
        when(authenticationManager.authenticate(any(Authentication.class))).thenReturn(authenticatedUser());
        when(profiles.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> loginService.login(EMAIL, PASSWORD))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid credentials");
    }

    @Test
    void preservesUnexpectedAuthenticationServiceFailures() {
        InternalAuthenticationServiceException failure = new InternalAuthenticationServiceException("Database unavailable");
        when(authenticationManager.authenticate(any(Authentication.class))).thenThrow(failure);

        assertThatThrownBy(() -> loginService.login(EMAIL, PASSWORD)).isSameAs(failure);
        verifyNoInteractions(profiles);
    }

    private Authentication authenticatedUser() {
        return UsernamePasswordAuthenticationToken.authenticated(EMAIL, null, List.of(Role.PUBLISHER.authority()));
    }
}
