package com.affiliatelink.security.authentication;

import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.security.authorization.Role;
import com.affiliatelink.security.jwt.JwtTokenService;

@Service
class LoginService {

    private static final String INVALID_CREDENTIALS = "Invalid credentials";

    private final AuthenticationManager authenticationManager;
    private final ProfileIdentityApi profiles;
    private final JwtTokenService tokens;

    LoginService(AuthenticationManager authenticationManager, ProfileIdentityApi profiles, JwtTokenService tokens) {
        this.authenticationManager = authenticationManager;
        this.profiles = profiles;
        this.tokens = tokens;
    }

    LoginResult login(String email, String password) {
        Authentication request = UsernamePasswordAuthenticationToken.unauthenticated(email, password);
        Authentication authenticatedUser;

        try {
            authenticatedUser = authenticationManager.authenticate(request);
        } catch (BadCredentialsException | UsernameNotFoundException | AccountStatusException exception) {
            throw new BadCredentialsException(INVALID_CREDENTIALS);
        }

        ProfileIdentity profile = profiles.findByEmail(authenticatedUser.getName())
                .orElseThrow(() -> new BadCredentialsException(INVALID_CREDENTIALS));
        if (!profile.active()) {
            throw new BadCredentialsException(INVALID_CREDENTIALS);
        }

        Role role = Role.fromProfileKind(profile.kind());
        String accessToken = tokens.issueAccessToken(profile.profileId(), role, profile.securityVersion());
        return new LoginResult(profile.profileId(), role, accessToken, "Bearer");
    }
}
