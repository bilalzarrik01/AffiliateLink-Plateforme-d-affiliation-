package com.affiliatelink.profile;

import java.util.Optional;

public interface ProfileIdentityApi {

    Long registerAdvertiser(AdvertiserRegistration data);

    Long registerPublisher(PublisherRegistration data);

    /**
     * Intended for trusted operator provisioning.
     */
    Long provisionAdmin(String email);

    Long provisionActiveAdmin(String email);

    Optional<ProfileIdentity> findByEmail(String email);

    Optional<ProfileIdentity> findById(Long profileId);

    /**
     * Requires an active transaction. The lock is held until that transaction ends.
     */
    Optional<ProfileIdentity> lockById(Long profileId);
}
