package com.affiliatelink.security.registration;

import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;
import com.affiliatelink.security.entity.Credentials;
import com.affiliatelink.security.repository.CredentialsRepository;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Component
class AdminBootstrap implements ApplicationRunner {

    @NotBlank
    @Email
    @Size(max = 255)
    private final String email;

    @NotBlank
    @Size(min = 15, max = 128)
    private final String password;

    private final ProfileIdentityApi profiles;
    private final CredentialsRepository credentials;
    private final PasswordEncoder passwordEncoder;
    private final Validator validator;

    AdminBootstrap(@Value("${app.security.admin.email:}") String email,
            @Value("${app.security.admin.password:}") String password, ProfileIdentityApi profiles,
            CredentialsRepository credentials, PasswordEncoder passwordEncoder, Validator validator) {
        this.email = email.strip().toLowerCase(Locale.ROOT);
        this.password = password;
        this.profiles = profiles;
        this.credentials = credentials;
        this.passwordEncoder = passwordEncoder;
        this.validator = validator;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (email.isEmpty() && password.isEmpty()) {
            return;
        }
        if (!validator.validate(this).isEmpty()) {
            throw new IllegalStateException("Admin provisioning requires a valid email and a password of 15 to 128 characters");
        }

        ProfileIdentity existingProfile = profiles.findByEmail(email).orElse(null);
        if (existingProfile != null) {
            if (existingProfile.kind() != ProfileKind.ADMIN || !credentials.existsById(existingProfile.profileId())) {
                throw new IllegalStateException("The configured admin email belongs to an existing profile");
            }
            return;
        }

        String passwordHash = passwordEncoder.encode(password);
        Long profileId = profiles.provisionActiveAdmin(email);
        credentials.saveAndFlush(new Credentials(profileId, passwordHash));
    }
}
