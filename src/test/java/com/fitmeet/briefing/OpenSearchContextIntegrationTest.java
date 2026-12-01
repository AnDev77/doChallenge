package com.fitmeet.briefing;

import static org.assertj.core.api.Assertions.assertThat;
import com.fitmeet.briefing.retrieval.EvidenceSearch;
import com.fitmeet.briefing.retrieval.EvidenceRetriever;
import com.fitmeet.briefing.retrieval.opensearch.OpenSearchEvidenceSearch;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

/** Selecting OpenSearch does not require a live engine/key until an operator actually uses it. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.main.web-application-type=none",
        "spring.datasource.url=jdbc:h2:mem:search-context;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.briefing.search.provider=opensearch",
        "app.briefing.search.endpoint=http://localhost:19200",
        "app.briefing.search.index=sg-briefing-context-test"
})
@ActiveProfiles("integration")
class OpenSearchContextIntegrationTest {
    @Autowired ApplicationContext context;
    @Test void selectsExactlyOneRetrieverWithoutContactingAnExternalService() {
        assertThat(context.getBeansOfType(EvidenceSearch.class)).hasSize(1);
        assertThat(context.getBean(EvidenceSearch.class)).isInstanceOf(OpenSearchEvidenceSearch.class);
        assertThat(context.getBeansOfType(EvidenceRetriever.class)).isEmpty();
        assertThat(context.getBean(JavaBriefingPublication.class)).isNotNull();
    }
}
