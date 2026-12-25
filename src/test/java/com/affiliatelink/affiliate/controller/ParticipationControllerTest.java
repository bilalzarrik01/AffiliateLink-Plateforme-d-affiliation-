package com.affiliatelink.affiliate.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.affiliatelink.affiliate.dto.ParticipationResponse;
import com.affiliatelink.affiliate.service.ParticipationService;
import com.affiliatelink.security.jwt.JwtTokenService;

@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:participation-controller;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.docker.compose.enabled=false"
})
@AutoConfigureMockMvc
class ParticipationControllerTest {

    private static final String JOIN = "/api/v1/campaigns/20/participations";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtTokenService tokens;

    @MockitoBean
    private ParticipationService participations;

    @Test
    void publisherJoinsUsingIdFromJwt() throws Exception {
        givenTokenWithRole("PUBLISHER");
        when(participations.joinCampaign(10L, 20L)).thenReturn(
                new ParticipationResponse(1L, 10L, 20L, "code", "https://example.test/r/code", true));

        mockMvc.perform(post(JOIN)
                .header(HttpHeaders.AUTHORIZATION, "Bearer test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"publisherId\":99}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.publisherId").value(10))
                .andExpect(jsonPath("$.campaignId").value(20))
                .andExpect(jsonPath("$.trackingUrl").value("https://example.test/r/code"));
    }

    @Test
    void requestWithoutTokenReturnsUnauthorizedProblemDetail() throws Exception {
        mockMvc.perform(post(JOIN))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
        verifyNoInteractions(participations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADVERTISER", "ADMIN"})
    void otherRolesGetForbiddenProblemDetail(String role) throws Exception {
        givenTokenWithRole(role);

        mockMvc.perform(post(JOIN).header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
        verifyNoInteractions(participations);
    }

    @Test
    void serviceConflictUsesExistingProblemDetailHandler() throws Exception {
        givenTokenWithRole("PUBLISHER");
        when(participations.joinCampaign(10L, 20L))
                .thenThrow(new IllegalStateException("Publisher has already joined this campaign"));

        mockMvc.perform(post(JOIN).header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Publisher has already joined this campaign"));
    }

    private void givenTokenWithRole(String role) {
        var publisher = UsernamePasswordAuthenticationToken.authenticated(
                "10", null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        when(tokens.authenticate("test-token")).thenReturn(publisher);
    }
}
