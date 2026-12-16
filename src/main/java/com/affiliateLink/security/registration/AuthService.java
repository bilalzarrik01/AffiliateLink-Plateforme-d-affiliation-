package com.affiliatelink.security.registration;

import java.util.Locale;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.affiliatelink.profile.AdvertiserRegistration;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.PublisherRegistration;
import com.affiliatelink.security.entity.Credentials;
import com.affiliatelink.security.repository.CredentialsRepository;

@Service
class AuthService {

    private final ProfileIdentityApi profiles;
    private final CredentialsRepository credentials;
    private final PasswordEncoder passwordEncoder;

    AuthService(ProfileIdentityApi profiles, CredentialsRepository credentials, PasswordEncoder passwordEncoder) {
        this.profiles = profiles;
        this.credentials = credentials;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public RegistrationResponse registerAdvertiser(RegisterAdvertiserRequest request) {
        AdvertiserRegistration profile = request.profile();
        String hash = passwordEncoder.encode(request.password());
        Long profileId = profiles.registerAdvertiser(new AdvertiserRegistration(
                normalizedEmail(profile.email()), profile.companyName(), profile.sector(), profile.website()));
        return saveCredentials(profileId, hash);
    }

    @Transactional
    public RegistrationResponse registerPublisher(RegisterPublisherRequest request) {
        PublisherRegistration profile = request.profile();
        String hash = passwordEncoder.encode(request.password());
        Long profileId = profiles.registerPublisher(new PublisherRegistration(
                normalizedEmail(profile.email()), profile.firstName(), profile.lastName(),
                profile.niche(), profile.bio(), profile.country()));
        return saveCredentials(profileId, hash);
    }

    private RegistrationResponse saveCredentials(Long profileId, String hash) {
        credentials.saveAndFlush(new Credentials(profileId, hash));
        return new RegistrationResponse(profileId);
    }

    private static String normalizedEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
