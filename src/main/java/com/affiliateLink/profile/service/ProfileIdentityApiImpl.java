package com.affiliatelink.profile.service;

import java.util.Optional;
import java.util.function.Supplier;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.affiliatelink.common.exception.EmailAlreadyExistsException;
import com.affiliatelink.profile.AdvertiserRegistration;
import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;
import com.affiliatelink.profile.PublisherRegistration;
import com.affiliatelink.profile.dto.CreateAdvertiserRequest;
import com.affiliatelink.profile.dto.CreatePublisherRequest;
import com.affiliatelink.profile.entity.AdminProfile;
import com.affiliatelink.profile.entity.Advertiser;
import com.affiliatelink.profile.entity.Profile;
import com.affiliatelink.profile.entity.ProfileStatus;
import com.affiliatelink.profile.entity.Publisher;
import com.affiliatelink.profile.repository.ProfileRepository;

@Service
class ProfileIdentityApiImpl implements ProfileIdentityApi {

    private final ProfileRepository profileRepository;
    private final AdvertiserService advertiserService;
    private final PublisherService publisherService;

    ProfileIdentityApiImpl(ProfileRepository profileRepository, AdvertiserService advertiserService,
            PublisherService publisherService) {
        this.profileRepository = profileRepository;
        this.advertiserService = advertiserService;
        this.publisherService = publisherService;
    }

    @Override
    @Transactional
    public Long registerAdvertiser(AdvertiserRegistration data) {
        return createProfile(() -> advertiserService.createAdvertiser(new CreateAdvertiserRequest(
                data.email(), data.companyName(), data.sector(), data.website())).id());
    }

    @Override
    @Transactional
    public Long registerPublisher(PublisherRegistration data) {
        return createProfile(() -> publisherService.createPublisher(new CreatePublisherRequest(
                data.email(), data.firstName(), data.lastName(), data.niche(), data.bio(), data.country())).id());
    }

    @Override
    @Transactional
    public Long provisionAdmin(String email) {
        return profileRepository.save(newAdminProfile(email)).getId();
    }

    @Override
    @Transactional
    public Long provisionActiveAdmin(String email) {
        AdminProfile profile = newAdminProfile(email);
        profile.activate();
        return profileRepository.save(profile).getId();
    }

    private AdminProfile newAdminProfile(String email) {
        if (profileRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException("Email already exists");
        }
        return new AdminProfile(email);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProfileIdentity> findByEmail(String email) {
        return profileRepository.findByEmail(email).map(ProfileIdentityApiImpl::toIdentity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProfileIdentity> findById(Long profileId) {
        return profileRepository.findById(profileId).map(ProfileIdentityApiImpl::toIdentity);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ProfileIdentity> lockById(Long profileId) {
        return profileRepository.findLockedById(profileId).map(ProfileIdentityApiImpl::toIdentity);
    }

    private static Long createProfile(Supplier<Long> create) {
        try {
            return create.get();
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && violation.getConstraintName() != null) {
                String name = violation.getConstraintName().replace("\"", "").replace("`", "");
                if ("uk_profile_email".equalsIgnoreCase(name.substring(name.lastIndexOf('.') + 1))) {
                    throw new EmailAlreadyExistsException("Email already exists");
                }
            }
            throw exception;
        }
    }

    private static ProfileIdentity toIdentity(Profile profile) {
        ProfileKind kind;
        if (profile instanceof Advertiser) {
            kind = ProfileKind.ADVERTISER;
        } else if (profile instanceof Publisher) {
            kind = ProfileKind.PUBLISHER;
        } else if (profile instanceof AdminProfile) {
            kind = ProfileKind.ADMIN;
        } else {
            throw new IllegalStateException("Unsupported profile type");
        }
        return new ProfileIdentity(profile.getId(), kind, profile.getStatus() == ProfileStatus.ACTIVE,
                profile.getSecurityVersion());
    }
}
