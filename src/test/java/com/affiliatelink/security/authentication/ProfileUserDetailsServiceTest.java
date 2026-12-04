package com.affiliatelink.security.authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;
import com.affiliatelink.security.entity.Credentials;
import com.affiliatelink.security.repository.CredentialsRepository;

@ExtendWith(MockitoExtension.class)
class ProfileUserDetailsServiceTest {

    private static final String EMAIL = "test@example.test";
    private static final Long PROFILE_ID = 7L;
    private static final String HASH = "{argon2id}test-placeholder";

    @Mock
    private ProfileIdentityApi profiles;

    @Mock
    private CredentialsRepository credentials;

    @InjectMocks
    private ProfileUserDetailsService users;

    @ParameterizedTest
    @EnumSource(ProfileKind.class)
    void loadsActiveProfileByNormalizedEmailAndMapsItsRole(ProfileKind kind) {
        when(profiles.findByEmail(EMAIL)).thenReturn(Optional.of(new ProfileIdentity(PROFILE_ID, kind, true, 0)));
        when(credentials.findById(PROFILE_ID)).thenReturn(Optional.of(new Credentials(PROFILE_ID, HASH)));

        UserDetails user = users.loadUserByUsername("  TEST@EXAMPLE.TEST  ");

        assertThat(user.getUsername()).isEqualTo(EMAIL);
        assertThat(user.getPassword()).isEqualTo(HASH);
        assertThat(user.isEnabled()).isTrue();
        assertThat(user.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_" + kind.name());
    }

    @Test
    void marksInactiveProfileDisabled() {
        ProfileIdentity profile = new ProfileIdentity(PROFILE_ID, ProfileKind.ADVERTISER, false, 1);
        when(profiles.findByEmail(EMAIL)).thenReturn(Optional.of(profile));
        when(credentials.findById(PROFILE_ID)).thenReturn(Optional.of(new Credentials(PROFILE_ID, HASH)));

        UserDetails user = users.loadUserByUsername(EMAIL);

        assertThat(user.isEnabled()).isFalse();
    }

    @Test
    void rejectsUnknownProfileWithoutLookingUpCredentials() {
        when(profiles.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> users.loadUserByUsername(EMAIL))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessage("Invalid credentials");
        verifyNoInteractions(credentials);
    }

    @Test
    void rejectsExistingProfileWithoutCredentialsWithTheSameMessage() {
        ProfileIdentity profile = new ProfileIdentity(PROFILE_ID, ProfileKind.PUBLISHER, true, 0);
        when(profiles.findByEmail(EMAIL)).thenReturn(Optional.of(profile));
        when(credentials.findById(PROFILE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> users.loadUserByUsername(EMAIL))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessage("Invalid credentials");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void rejectsMissingEmailWithoutLookingUpAnAccount(String email) {
        assertThatThrownBy(() -> users.loadUserByUsername(email))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessage("Invalid credentials");
        verifyNoInteractions(profiles, credentials);
    }
}
