package com.affiliatelink.security.authentication;

import java.util.Locale;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.security.authorization.Role;
import com.affiliatelink.security.entity.Credentials;
import com.affiliatelink.security.repository.CredentialsRepository;

@Service
class ProfileUserDetailsService implements UserDetailsService {

    private static final String INVALID_CREDENTIALS = "Invalid credentials";

    private final ProfileIdentityApi profiles;
    private final CredentialsRepository credentials;

    ProfileUserDetailsService(ProfileIdentityApi profiles, CredentialsRepository credentials) {
        this.profiles = profiles;
        this.credentials = credentials;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) {
        if (email == null || email.isBlank()) {
            throw new UsernameNotFoundException(INVALID_CREDENTIALS);
        }

        String normalizedEmail = email.strip().toLowerCase(Locale.ROOT);
        ProfileIdentity profile = profiles.findByEmail(normalizedEmail)
                .orElseThrow(() -> new UsernameNotFoundException(INVALID_CREDENTIALS));
        Credentials account = credentials.findById(profile.profileId())
                .orElseThrow(() -> new UsernameNotFoundException(INVALID_CREDENTIALS));
        Role role = Role.fromProfileKind(profile.kind());

        return User.withUsername(normalizedEmail)
                .password(account.getPasswordHash())
                .authorities(role.authority())
                .disabled(!profile.active())
                .build();
    }
}
