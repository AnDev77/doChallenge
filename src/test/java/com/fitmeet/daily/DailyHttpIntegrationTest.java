package com.fitmeet.daily;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("integration")
class DailyHttpIntegrationTest {
    @Autowired MockMvc mvc;@MockBean DailyBriefingService service;
    @Test void publicReadsUseApprovedStoredResultsAndDoNotExposeAnApprovalEndpoint() throws Exception {
        when(service.latest("CAMT",null)).thenReturn(NewsCaptureMain.JSON.createObjectNode().put("schemaVersion",1).put("symbol","CAMT").put("status","UNAVAILABLE").putNull("briefing"));
        when(service.published("missing")).thenReturn(Optional.empty());
        mvc.perform(get("/api/v1/daily-briefings/CAMT").header("Origin","http://localhost:5173")).andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin","http://localhost:5173")).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.status").value("UNAVAILABLE"));
        mvc.perform(get("/api/v1/daily-publications/missing")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/daily-publications/missing")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/daily-briefings/CAMT").header("Origin","https://unexpected.example")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/daily-briefings/UNKNOWN")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/daily-briefings/CAMT").param("sessionDate","invalid")).andExpect(status().isBadRequest());
        verify(service,never()).generate(anyString(),anyBoolean());verify(service,never()).approve(anyString(),anyString(),anyString());
    }
}
