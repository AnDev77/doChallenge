package com.fitmeet.briefing.insight;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
class StructuredInsightHttpTest {
    @Autowired MockMvc mvc;
    @MockBean StructuredInsightService service;
    @Test void anonymousPublicReadsAndAllowedOriginWorkWithoutOpeningMutationEndpoints() throws Exception {
        when(service.list("CAMT")).thenReturn(List.of());
        when(service.published("missing")).thenReturn(Optional.empty());
        mvc.perform(get("/api/v2/instruments/CAMT/insights").header("Origin", "http://localhost:5173"))
            .andExpect(status().isOk()).andExpect(content().json("[]"))
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
            .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("/api/v2/insights/missing")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v2/insights/missing")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v2/instruments/CAMT/insights").header("Origin", "https://unexpected.example"))
            .andExpect(status().isForbidden());
    }
}
