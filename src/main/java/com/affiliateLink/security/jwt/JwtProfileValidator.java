package com.affiliatelink.security.jwt;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.security.authorization.Role;

class JwtProfileValidator implements OAuth2TokenValidator<Jwt> {

    private final ProfileIdentityApi profiles;

    JwtProfileValidator(ProfileIdentityApi profiles) {
        this.profiles = profiles;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        String subject = jwt.getSubject();
        Long profileId;
        try {
            profileId = Long.valueOf(subject);
        } catch (NumberFormatException exception) {
            return invalidToken();
        }

        Object version = jwt.getClaim("securityVersion");
        if (profileId <= 0 || !profileId.toString().equals(subject)
                || !(version instanceof Integer || version instanceof Long)) {
            return invalidToken();
        }

        ProfileIdentity profile = profiles.findById(profileId).orElse(null);
        if (profile == null || !profile.active() || profile.securityVersion() != ((Number) version).longValue()) {
            return invalidToken();
        }

        Role role = Role.fromProfileKind(profile.kind());
        if (!role.name().equals(jwt.getClaim("role"))) {
            return invalidToken();
        }
        return OAuth2TokenValidatorResult.success();
    }

    private OAuth2TokenValidatorResult invalidToken() {
        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid access token", null));
    }
}
