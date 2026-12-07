package com.fitmeet.briefing.retrieval.opensearch;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FrozenDocumentEmbeddingsTest {
    final String index="sg-briefing-cache-test",manifest="a".repeat(64),text="A source-specific supply chain risk paragraph.";
    final ObjectMapper mapper=new ObjectMapper();
    OpenSearchHttp http;QueryEmbedding provider;ObjectNode mapping,settings,response;
    @BeforeEach void setup(){
        http=mock(OpenSearchHttp.class);provider=mock(QueryEmbedding.class);
        when(provider.model()).thenReturn("fixed-model");when(provider.dimensions()).thenReturn(3);
        when(provider.embed(anyString(),eq(true))).thenReturn(new float[]{1,0,0});
        mapping=mapper.createObjectNode();mapping.putObject(index).putObject("mappings").putObject("_meta")
            .put("schema",1).put("ready",true).put("symbol","CAMT").put("manifest_sha256",manifest).put("embedding_model","fixed-model").put("dimensions",3);
        settings=mapper.createObjectNode();settings.putObject(index).putObject("settings").put("index.blocks.write",true);
        response=mapper.createObjectNode();var row=response.putObject("hits").putArray("hits").addObject().putObject("_source");
        row.put("text",text).put("text_hash",EligibleEvidenceStore.sha256(text));row.putArray("vector").add(0).add(1).add(0);
        when(http.request("GET","/"+index+"/_mapping",null)).thenReturn(mapping);
        when(http.request("GET","/"+index+"/_settings?flat_settings=true",null)).thenReturn(settings);
        when(http.request(eq("POST"),eq("/"+index+"/_search"),any())).thenReturn(response);
    }
    FrozenDocumentEmbeddings cache(){return new FrozenDocumentEmbeddings(http,provider,"CAMT",List.of(new FrozenDocumentEmbeddings.Source(index,manifest)));}
    @Test void matchingFrozenTextReusesTheVectorWithoutADocumentProviderCall(){
        var cache=cache();assertThat(cache.embed(text)).containsExactly(0,1,0);assertThat(cache.embed(text)).containsExactly(0,1,0);
        cache.verifyFrozen();assertThat(cache.reused()).isEqualTo(2);assertThat(cache.generated()).isZero();
        verify(provider,never()).embed(anyString(),anyBoolean());verify(http,times(1)).request(eq("POST"),anyString(),any());
    }
    @Test void cacheMissGeneratesOnlyTheNewDocumentVector(){
        ((ObjectNode)response.path("hits")).putArray("hits");var cache=cache();
        assertThat(cache.embed("New source paragraph")).containsExactly(1,0,0);assertThat(cache.generated()).isEqualTo(1);
        verify(provider).embed("New source paragraph",true);
    }
    @Test void anotherModelNeverReusesAnOldVector(){
        when(provider.model()).thenReturn("new-model");var cache=cache();cache.embed(text);
        verify(provider).embed(text,true);verify(http,never()).request(eq("POST"),anyString(),any());
    }
    @ParameterizedTest @ValueSource(strings={"manifest","unfrozen","text","dimension","nonfinite","issuer"})
    void unverifiedCacheDataIsRejected(String corruption){
        var meta=(ObjectNode)mapping.path(index).path("mappings").path("_meta");
        var row=(ObjectNode)response.path("hits").path("hits").get(0).path("_source");
        switch(corruption){
            case "manifest"->meta.put("manifest_sha256","b".repeat(64));
            case "unfrozen"->((ObjectNode)settings.path(index).path("settings")).put("index.blocks.write",false);
            case "text"->row.put("text","Modified source with a stale hash");
            case "dimension"->row.putArray("vector").add(1);
            case "nonfinite"->row.putArray("vector").add(Double.NaN).add(1).add(0);
            case "issuer"->meta.put("symbol","SPCX");
        }
        assertThatThrownBy(()->cache().embed(text)).isInstanceOf(IllegalStateException.class);
        verify(provider,never()).embed(anyString(),anyBoolean());
    }
    @Test void sourceUnfrozenDuringBuildCannotBePromoted(){
        var cache=cache();cache.embed(text);
        ((ObjectNode)settings.path(index).path("settings")).put("index.blocks.write",false);
        assertThatThrownBy(cache::verifyFrozen).hasMessageContaining("not frozen");
    }
}
