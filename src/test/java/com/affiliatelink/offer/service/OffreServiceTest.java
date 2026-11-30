package com.affiliatelink.offer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.affiliatelink.common.exception.AdvertiserNotFoundException;
import com.affiliatelink.offer.dto.CreateOffreRequest;
import com.affiliatelink.offer.dto.OffreResponse;
import com.affiliatelink.offer.entity.Offre;
import com.affiliatelink.offer.mapper.OffreMapper;
import com.affiliatelink.offer.repository.OffreRepository;
import com.affiliatelink.profile.Niche;
import com.affiliatelink.profile.ProfileApi;

@ExtendWith(MockitoExtension.class)
class OffreServiceTest {

    @Mock
    private OffreRepository offreRepository;

    @Mock
    private ProfileApi profileApi;

    @Mock
    private TagService tagService;

    @Mock
    private OffreMapper offreMapper;

    @InjectMocks
    private OffreService offreService;

    @Test
    void shouldCreateOfferWhenAdvertiserIsActive() {
        // Given
        CreateOffreRequest request = new CreateOffreRequest(
                10L,
                "Spring promotion",
                "Promotion description",
                "https://example.com",
                Niche.TECH,
                Set.of());
        OffreResponse expectedResponse = new OffreResponse(
                1L,
                10L,
                request.title(),
                request.description(),
                request.landingUrl(),
                request.niche(),
                Set.of(),
                null);

        when(profileApi.isAdvertiserActive(request.advertiserId())).thenReturn(true);
        when(offreRepository.save(any(Offre.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(offreMapper.toResponse(any(Offre.class))).thenReturn(expectedResponse);

        // When
        OffreResponse actualResponse = offreService.createOffre(request);

        // Then
        ArgumentCaptor<Offre> savedOffer = ArgumentCaptor.forClass(Offre.class);
        verify(offreRepository).save(savedOffer.capture());
        assertThat(savedOffer.getValue().getAdvertiserId()).isEqualTo(request.advertiserId());
        assertThat(savedOffer.getValue().getTitle()).isEqualTo(request.title());
        assertThat(actualResponse).isSameAs(expectedResponse);
    }

    @Test
    void shouldRejectOfferWhenAdvertiserIsInactive() {
        // Given
        CreateOffreRequest request = validRequest();
        when(profileApi.isAdvertiserActive(request.advertiserId())).thenReturn(false);

        // When / Then
        assertThatThrownBy(() -> offreService.createOffre(request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Advertiser is not active");
        verify(offreRepository, never()).save(any(Offre.class));
    }

    @Test
    void shouldRejectOfferWhenAdvertiserDoesNotExist() {
        // Given
        CreateOffreRequest request = validRequest();
        when(profileApi.isAdvertiserActive(request.advertiserId()))
                .thenThrow(new AdvertiserNotFoundException(request.advertiserId()));

        // When / Then
        assertThatThrownBy(() -> offreService.createOffre(request))
                .isInstanceOf(AdvertiserNotFoundException.class)
                .hasMessage("Advertiser not found with id: 10");
        verify(offreRepository, never()).save(any(Offre.class));
    }

    private CreateOffreRequest validRequest() {
        return new CreateOffreRequest(
                10L,
                "Spring promotion",
                "Promotion description",
                "https://example.com",
                Niche.TECH,
                Set.of());

    }

}
