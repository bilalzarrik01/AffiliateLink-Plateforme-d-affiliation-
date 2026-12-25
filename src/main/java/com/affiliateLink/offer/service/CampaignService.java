
package com.affiliatelink.offer.service;

import java.time.Instant;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.affiliatelink.offer.CampaignStopped;
import com.affiliatelink.offer.CampaignApi;
import com.affiliatelink.offer.dto.CreateCampaignRequest;
import com.affiliatelink.offer.dto.CampaignResponse;
import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.PayoutModel;
import com.affiliatelink.offer.entity.Offre;
import com.affiliatelink.offer.mapper.OffreMapper;
import com.affiliatelink.offer.repository.CampaignRepository;
import com.affiliatelink.offer.repository.OffreRepository;
import com.affiliatelink.profile.ProfileApi;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import com.affiliatelink.offer.entity.CampaignStatus;

@Service
public class CampaignService implements CampaignApi {

    private final CampaignRepository campaignRepository;
    private final OffreRepository offreRepository;
    private final OffreMapper offreMapper;
    private final ProfileApi profileApi;
    private final ApplicationEventPublisher events;

    public CampaignService(
            CampaignRepository campaignRepository,
            OffreRepository offreRepository,
            OffreMapper offreMapper,
            ProfileApi profileApi,
            ApplicationEventPublisher events) {

        this.campaignRepository = campaignRepository;
        this.offreRepository = offreRepository;
        this.offreMapper = offreMapper;
        this.profileApi = profileApi;
        this.events = events;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isCampaignActive(Long campaignId) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new NoSuchElementException("Campaign not found"));
        return campaign.getStatus() == CampaignStatus.ACTIVE;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findActiveCampaignLandingUrl(Long campaignId) {
        Campaign campaign = campaignRepository.findById(campaignId).orElse(null);
        if (campaign == null || campaign.getStatus() != CampaignStatus.ACTIVE) {
            return Optional.empty();
        }
        return Optional.of(campaign.getOffre().getLandingUrl());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ConversionTerms> findConversionTerms(Long campaignId) {
        return campaignRepository.findById(campaignId).map(campaign -> {
            ConversionKind kind = switch (campaign.getPayoutModel()) {
                case CPL -> ConversionKind.REGISTRATION;
                case CPA_FIXED, CPA_PERCENT -> ConversionKind.SALE;
                case CPC -> ConversionKind.NONE;
            };
            return new ConversionTerms(campaign.getOffre().getAdvertiserId(), kind);
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<CommissionTerms> lockCommissionTerms(Long campaignId) {
        return campaignRepository.findByIdForUpdate(campaignId).map(campaign ->
                new CommissionTerms(campaign.getOffre().getAdvertiserId(), campaign.getBudget(),
                        campaign.getPayoutValue(), campaign.getPayoutModel() == PayoutModel.CPC,
                        campaign.getPayoutModel() == PayoutModel.CPA_PERCENT));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CampaignApi.DashboardCampaign> findDashboardCampaigns(Long advertiserId, Pageable pageable) {
        return campaignRepository.findByOffre_AdvertiserId(advertiserId, pageable)
                .map(campaign -> new CampaignApi.DashboardCampaign(
                        campaign.getId(), campaign.getName(), campaign.getBudget()));
    }

    @Transactional
    public CampaignResponse createCampaign(Long offreId, CreateCampaignRequest req) {

        Offre offre = offreRepository.findById(offreId)
                .orElseThrow(() -> new NoSuchElementException("Offre not found"));

        OfferOwnershipPolicy.requireOwner(offre.getAdvertiserId());
        if (!profileApi.isAdvertiserActive(offre.getAdvertiserId())) {
            throw new IllegalStateException("Advertiser is not active");
        }

        Campaign campaign = new Campaign(
                req.name(),
                req.startDate(),
                req.endDate(),
                req.budget(),
                req.payoutModel(),
                req.payoutValue(),
                offre);

        Campaign savedCampaign = campaignRepository.save(campaign);

        return offreMapper.toCampaignResponse(savedCampaign);
    }

    @Transactional(readOnly = true)

    public List<CampaignResponse> getCampaigns(CampaignStatus status) {
        Long advertiserId = OfferOwnershipPolicy.currentAdvertiserId();
        List<Campaign> campaigns;
        if (advertiserId == null && status == null) {
            campaigns = campaignRepository.findAll();
        } else if (advertiserId == null) {
            campaigns = campaignRepository.findByStatus(status);
        } else if (status == null) {
            campaigns = campaignRepository.findByOffre_AdvertiserId(advertiserId);
        } else {
            campaigns = campaignRepository.findByOffre_AdvertiserIdAndStatus(advertiserId, status);
        }
        return campaigns.stream().map(offreMapper::toCampaignResponse).toList();

    }

    @Transactional
public CampaignResponse activateCampaign(Long id) {
    Campaign campaign = campaignRepository.findById(id)
            .orElseThrow(() ->new NoSuchElementException("Offre not found"));

    OfferOwnershipPolicy.requireOwner(campaign.getOffre().getAdvertiserId());
    List<Campaign> activeCampaigns = campaignRepository
            .findByOffre_IdAndStatusAndIdNot(
                    campaign.getOffre().getId(),
                    CampaignStatus.ACTIVE,
                    id);

    for (Campaign activeCampaign : activeCampaigns) {
        activeCampaign.pause();
        campaignRepository.save(activeCampaign);
        publishStopped(activeCampaign);
    }

    campaign.activate();

    return offreMapper.toCampaignResponse(campaignRepository.save(campaign));
}
    @Transactional
    public CampaignResponse pauseCampaign(Long id) {
        Campaign campaign = campaignRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Campaign not found") );

        OfferOwnershipPolicy.requireOwner(campaign.getOffre().getAdvertiserId());
        campaign.pause();

        Campaign saved = campaignRepository.save(campaign);
        publishStopped(saved);
        return offreMapper.toCampaignResponse(saved);
    }

    @Transactional
    public CampaignResponse endCampaign(Long id) {
        Campaign campaign = campaignRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Campaign not found"));

        OfferOwnershipPolicy.requireOwner(campaign.getOffre().getAdvertiserId());
        campaign.end();

        Campaign saved = campaignRepository.save(campaign);
        publishStopped(saved);
        return offreMapper.toCampaignResponse(saved);
    }

    private void publishStopped(Campaign campaign) {
        events.publishEvent(new CampaignStopped(campaign.getId(), Instant.now()));
    }

}
