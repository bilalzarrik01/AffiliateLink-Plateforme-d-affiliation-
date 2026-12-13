package com.affiliatelink.affiliate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.affiliatelink.affiliate.dto.ParticipationResponse;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.offer.CampaignApi;
import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.docker.compose.enabled=false",
        "app.affiliate.tracking-base-url=https://affiliate.example.test"
})
@Import(ParticipationService.class)
class ParticipationServiceTest {

    @Autowired
    private ParticipationService service;

    @MockitoBean
    private ProfileIdentityApi profiles;

    @MockitoBean
    private CampaignApi campaigns;

    @MockitoSpyBean
    private ParticipationRepository participations;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rejectsDuplicateEvenWhenTheExistenceCheckMissesIt() {
        Long publisherId = 10L;
        Long campaignId = 20L;
        when(profiles.findById(publisherId))
                .thenReturn(Optional.of(new ProfileIdentity(publisherId, ProfileKind.PUBLISHER, true, 0)));
        when(campaigns.isCampaignActive(campaignId)).thenReturn(true);

        ParticipationResponse first = service.joinCampaign(publisherId, campaignId);
        assertThat(first.id()).isNotNull();
        assertThat(first.active()).isTrue();
        assertThat(UUID.fromString(first.trackingCode()).version()).isEqualTo(4);
        assertThat(first.trackingUrl()).isEqualTo("https://affiliate.example.test/r/" + first.trackingCode());

        doReturn(false).when(participations).existsByPublisherIdAndCampaignId(publisherId, campaignId);

        assertThatThrownBy(() -> service.joinCampaign(publisherId, campaignId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Publisher has already joined this campaign");
        assertThat(participations.findAllByPublisherId(publisherId)).hasSize(1);
    }
}
