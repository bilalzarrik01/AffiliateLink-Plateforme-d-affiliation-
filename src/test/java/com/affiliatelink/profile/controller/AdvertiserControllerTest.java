package com.affiliatelink.profile.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.affiliatelink.common.exception.AdvertiserNotFoundException;
import com.affiliatelink.common.exception.EmailAlreadyExistsException;
import com.affiliatelink.profile.dto.AdvertiserResponse;
import com.affiliatelink.profile.entity.ProfileStatus;
import com.affiliatelink.profile.service.AdvertiserService;

@WebMvcTest(AdvertiserController.class)
class AdvertiserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdvertiserService advertiserService;

    @Test
    void shouldCreateAdvertiserAndReturn201() throws Exception {
        // Given
        AdvertiserResponse response = new AdvertiserResponse(1L, "contact@example.com", "Acme", "Tech",
                "https://acme.example", ProfileStatus.PENDING, LocalDateTime.now());
        when(advertiserService.createAdvertiser(any())).thenReturn(response);

        // When / Then
        mockMvc.perform(post("/api/advertisers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAdvertiserJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void shouldReturn400ProblemDetailForInvalidAdvertiser() throws Exception {
        // When / Then
        mockMvc.perform(post("/api/advertisers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Request validation failed"));
    }

    @Test
    void shouldReturn409ProblemDetailForDuplicateEmail() throws Exception {
        // Given
        when(advertiserService.createAdvertiser(any()))
                .thenThrow(new EmailAlreadyExistsException("Email already exists"));

        // When / Then
        mockMvc.perform(post("/api/advertisers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAdvertiserJson()))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("Email already exists"));
    }

    @Test
    void shouldReturn404ProblemDetailForUnknownAdvertiser() throws Exception {
        // Given
        when(advertiserService.findById(99L)).thenThrow(new AdvertiserNotFoundException(99L));

        // When / Then
        mockMvc.perform(get("/api/advertisers/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Advertiser not found with id: 99"));
    }

    private String validAdvertiserJson() {
        return """
                {"email":"contact@example.com","companyName":"Acme","sector":"Tech","website":"https://acme.example"}
                """;
    }
}
