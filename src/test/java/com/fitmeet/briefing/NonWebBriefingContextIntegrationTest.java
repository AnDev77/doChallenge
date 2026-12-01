package com.fitmeet.briefing;

import static org.assertj.core.api.Assertions.assertThat;

import com.fitmeet.briefing.generation.BriefingGenerationService;
import com.fitmeet.briefing.ingestion.FilingIngestionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.context.WebApplicationContext;

/** Reproduces the full application bootstrap used by the real one-shot ECR container. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.main.web-application-type=none",
        "spring.datasource.url=jdbc:h2:mem:briefing-nonweb;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@ActiveProfiles("integration")
class NonWebBriefingContextIntegrationTest {
    @Autowired ApplicationContext context;

    @Test void nonWebCommandsDoNotRequireServletSecurityOrCors() {
        assertThat(context).isNotInstanceOf(WebApplicationContext.class);
        assertThat(context.getBeansOfType(SecurityFilterChain.class)).isEmpty();
    }

    @Test void actualIngestionAndGenerationServicesAreAvailableWithoutAWebServer() {
        assertThat(context.getBean(FilingIngestionService.class)).isNotNull();
        assertThat(context.getBean(BriefingGenerationService.class)).isNotNull();
    }
}
