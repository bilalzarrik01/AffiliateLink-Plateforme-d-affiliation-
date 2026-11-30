package com.affiliatelink.offer.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.affiliatelink.offer.dto.OffreDetailResponse;
import com.affiliatelink.offer.dto.OffreResponse;
import com.affiliatelink.offer.service.CampaignService;
import com.affiliatelink.offer.service.OffreService;
import com.affiliatelink.profile.Niche;

@WebMvcTest(OffreController.class)
class OffreControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OffreService offreService;

    @MockitoBean
    private CampaignService campaignService;

    @Test
    void shouldCreateOfferAndReturn201() throws Exception {
        // Given
        when(offreService.createOffre(any())).thenReturn(new OffreResponse(
                1L, 10L, "Cloud monitoring", "Description", "https://cloud.example", Niche.TECH,
                Set.of("tech"), LocalDateTime.now()));

        // When / Then
        mockMvc.perform(post("/api/offres")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validOfferJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.tags[0]").value("tech"));
    }

    @Test
    void shouldReturn400ProblemDetailForInvalidOffer() throws Exception {
        // When / Then
        mockMvc.perform(post("/api/offres")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void shouldReturn404ProblemDetailForUnknownOffer() throws Exception {
        // Given
        when(offreService.getOffreById(99L)).thenThrow(new java.util.NoSuchElementException("Offre not found"));

        // When / Then
        mockMvc.perform(get("/api/offres/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Offre not found"));
    }

    private String validOfferJson() {
        return """
                {"advertiserId":10,"title":"Cloud monitoring","description":"Description","landingUrl":"https://cloud.example","niche":"TECH","tags":["tech"]}
                """;
    }
}
