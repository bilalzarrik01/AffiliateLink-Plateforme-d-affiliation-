package com.affiliatelink.offer.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.affiliatelink.offer.entity.Offre;
import com.affiliatelink.offer.entity.Tag;
import com.affiliatelink.profile.Niche;

@ActiveProfiles("test")
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.docker.compose.enabled=false")
class OffreRepositoryIT {

    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private OffreRepository offreRepository;

    @Autowired
    private TagRepository tagRepository;

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Test
    void shouldReturnOffersMatchingNiche() {
        // Given
        offreRepository.save(new Offre(1L, "Tech Offer", "Tech details", "https://tech.example", Niche.TECH));
        offreRepository.save(new Offre(2L, "Food Offer", "Food details", "https://food.example", Niche.FOOD));

        // When
        var result = offreRepository.findAll(
                OffreSpecification.hasNiche(Niche.TECH),
                PageRequest.of(0, 10));

        // Then
        assertThat(result.getContent()).extracting(Offre::getTitle).containsExactly("Tech Offer");
    }

    @Test
    void shouldReturnNoOffersWhenNicheDoesNotMatch() {
        // Given
        offreRepository.save(new Offre(1L, "Tech Offer", "Tech details", "https://tech.example", Niche.TECH));
        offreRepository.save(new Offre(2L, "Food Offer", "Food details", "https://food.example", Niche.FOOD));

        // When
        var result = offreRepository.findAll(
                OffreSpecification.hasNiche(Niche.BEAUTY),
                PageRequest.of(0, 10));

        // Then
        assertThat(result.getContent()).isEmpty();
    }

    @Test
    void shouldFindOffersWithEachSearchCriterionAndTheirCombination() {
        // Given
        Tag techTag = tagRepository.save(new Tag("tech"));
        Offre matchingOffer = new Offre(10L, "Cloud monitoring", "Monitor production systems", "https://cloud.example", Niche.TECH);
        matchingOffer.getTags().add(techTag);
        offreRepository.save(matchingOffer);
        offreRepository.save(new Offre(20L, "Food delivery", "Fast meals", "https://food.example", Niche.FOOD));

        // When
        var byAdvertiser = offreRepository.findAll(OffreSpecification.hasAdvertiserId(10L), PageRequest.of(0, 10));
        var byTag = offreRepository.findAll(OffreSpecification.hasTag(" TECH "), PageRequest.of(0, 10));
        var byKeyword = offreRepository.findAll(OffreSpecification.hasKeyword("production"), PageRequest.of(0, 10));
        var byCombination = offreRepository.findAll(
                OffreSpecification.hasAdvertiserId(10L)
                        .and(OffreSpecification.hasNiche(Niche.TECH))
                        .and(OffreSpecification.hasTag("tech"))
                        .and(OffreSpecification.hasKeyword("cloud")),
                PageRequest.of(0, 10));

        // Then
        assertThat(byAdvertiser.getContent()).extracting(Offre::getTitle).containsExactly("Cloud monitoring");
        assertThat(byTag.getContent()).extracting(Offre::getTitle).containsExactly("Cloud monitoring");
        assertThat(byKeyword.getContent()).extracting(Offre::getTitle).containsExactly("Cloud monitoring");
        assertThat(byCombination.getContent()).extracting(Offre::getTitle).containsExactly("Cloud monitoring");
    }

    @Test
    void shouldReturnAllOffersWhenNoSearchCriterionIsProvided() {
        // Given
        offreRepository.save(new Offre(1L, "First offer", "Description", "https://first.example", Niche.TECH));
        offreRepository.save(new Offre(2L, "Second offer", "Description", "https://second.example", Niche.FOOD));

        // When
        var result = offreRepository.findAll(
                OffreSpecification.hasAdvertiserId(null)
                        .and(OffreSpecification.hasNiche(null))
                        .and(OffreSpecification.hasTag(null))
                        .and(OffreSpecification.hasKeyword(null)),
                PageRequest.of(0, 10));

        // Then
        assertThat(result.getTotalElements()).isEqualTo(2);
    }

    @Test
    void shouldPaginateAndSortOffersByTitle() {
        // Given
        offreRepository.save(new Offre(1L, "Zebra offer", "Description", "https://zebra.example", Niche.TECH));
        offreRepository.save(new Offre(1L, "Alpha offer", "Description", "https://alpha.example", Niche.TECH));
        offreRepository.save(new Offre(1L, "Middle offer", "Description", "https://middle.example", Niche.TECH));

        // When
        var firstPage = offreRepository.findAll(PageRequest.of(0, 2, Sort.by("title").ascending()));
        var secondPage = offreRepository.findAll(PageRequest.of(1, 2, Sort.by("title").ascending()));

        // Then
        assertThat(firstPage.getContent()).extracting(Offre::getTitle)
                .containsExactly("Alpha offer", "Middle offer");
        assertThat(secondPage.getContent()).extracting(Offre::getTitle)
                .containsExactly("Zebra offer");
    }
}
