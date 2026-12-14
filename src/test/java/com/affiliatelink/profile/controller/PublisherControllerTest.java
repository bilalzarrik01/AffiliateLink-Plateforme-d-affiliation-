package com.affiliatelink.profile.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.affiliatelink.profile.Niche;
import com.affiliatelink.profile.dto.PublisherResponse;
import com.affiliatelink.profile.entity.ProfileStatus;
import com.affiliatelink.profile.service.PublisherService;

@WebMvcTest(PublisherController.class)
class PublisherControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PublisherService publisherService;

    @Test
    void shouldListPublishersAndReturn200() throws Exception {
        when(publisherService.getAllPublishers()).thenReturn(List.of(new PublisherResponse(
                1L, "publisher@example.com", "Jane", "Doe", Niche.TECH, "Bio", "MA",
                ProfileStatus.ACTIVE, LocalDateTime.now())));

        mockMvc.perform(get("/api/publishers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    void shouldCreatePublisherAndReturn201() throws Exception {
        // Given
        when(publisherService.createPublisher(any())).thenReturn(new PublisherResponse(
                1L, "publisher@example.com", "Jane", "Doe", Niche.TECH, "Bio", "MA",
                ProfileStatus.PENDING, LocalDateTime.now()));

        // When / Then
        mockMvc.perform(post("/api/publishers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"publisher@example.com","firstName":"Jane","lastName":"Doe","niche":"TECH","bio":"Bio","country":"MA"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }
}
