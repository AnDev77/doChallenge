package com.fitmeet.briefing.retrieval.opensearch;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.http.*;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

class GeminiEmbeddingRateLimitTest {
    @SuppressWarnings("unchecked")
    private HttpResponse<InputStream> response(int status, String body) {
        var response = (HttpResponse<InputStream>) mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(new ByteArrayInputStream(body.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return response;
    }
    @Test void retries429WithBoundedDelayAndNormalizesSuccessfulVector() throws Exception {
        var client = mock(HttpClient.class);
        String body = "{\"embedding\":{\"values\":[" + String.join(",", java.util.Collections.nCopies(768,"1")) + "]}}";
        var throttled = response(429,"private provider diagnostic");
        var success = response(200,body);
        when(client.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
                .thenReturn(throttled, success);
        var waits = new ArrayList<Long>();
        var model = new GeminiQueryEmbedding("test-only",new ObjectMapper(),client,waits::add);
        assertThat(model.embed("매출",false)).hasSize(768);
        assertThat(waits).containsExactly(1000L,60000L);
        verify(client,times(2)).send(any(),any());
    }
    @Test void neverRetriesAuthenticationErrorsAndCapsRepeated429() throws Exception {
        var client = mock(HttpClient.class);
        when(client.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
                .thenAnswer(i -> response(429,"secret diagnostic"));
        var waits = new ArrayList<Long>();
        var model = new GeminiQueryEmbedding("test-only",new ObjectMapper(),client,waits::add);
        assertThatThrownBy(() -> model.embed("revenue",false)).hasMessage("Gemini embedding HTTP 429");
        assertThat(waits).containsExactly(1000L,60000L,60000L);
        reset(client); waits.clear();
        var forbidden = response(403,"secret diagnostic");
        when(client.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
                .thenReturn(forbidden);
        assertThatThrownBy(() -> model.embed("revenue",false)).hasMessage("Gemini embedding HTTP 403");
        verify(client,times(1)).send(any(),any());
    }
}
