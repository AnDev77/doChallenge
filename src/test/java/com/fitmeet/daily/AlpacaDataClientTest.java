package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AlpacaDataClientTest {
    private final Instant now=Instant.parse("2026-12-08T02:00:00Z");
    private final List<String> urls=new ArrayList<>();
    private static final String ASSET="{\"id\":\"fixture-asset\",\"symbol\":\"CAMT\",\"class\":\"us_equity\",\"status\":\"active\"}";
    private static final String CALENDAR="[{\"date\":\"2026-12-07\",\"open\":\"09:30\",\"close\":\"16:00\"}]";
    private static final String BAR="{\"t\":\"2026-12-07T05:00:00Z\",\"o\":100.123456789,\"h\":110,\"l\":90,\"c\":105.987654321,\"v\":500000}";
    private String article(String id,String amount){return """
        {"id":%s,"source":"benzinga","url":"https://www.benzinga.com/article/%s?utm_source=fixture",
         "headline":"Synthetic company update","summary":"Synthetic source summary",
         "content":"<p>Revenue was $%s million.</p>","symbols":["CAMT"],
         "created_at":"2026-12-07T15:00:00Z","updated_at":"2026-12-07T15:01:00Z"}
        """.formatted(id,id,amount);}
    private AlpacaDataClient client(String...responses){
        var queue=new ArrayDeque<>(List.of(responses));
        return new AlpacaDataClient(uri->{urls.add(uri.toString());if(queue.isEmpty())throw new IOException("Fixture exhausted");
            return queue.remove().getBytes(StandardCharsets.UTF_8);},Clock.fixed(now,ZoneOffset.UTC));
    }
    private AlpacaDataClient.Capture capture(AlpacaDataClient client,int maxPages) throws Exception {
        return client.capture("CAMT","fixture-asset",null,LocalDate.parse("2026-12-07"),LocalDate.parse("2026-12-07"),
            Instant.parse("2026-12-06T21:00:00Z"),Instant.parse("2026-12-08T01:00:00Z"),"sip","split",true,maxPages);
    }
    @Test void allPagesAreCapturedWithExactDecimalsAndImmutableSourceBytes() throws Exception {
        var result=capture(client(ASSET,CALENDAR,"{\"bars\":{\"CAMT\":["+BAR+"]},\"next_page_token\":\"bar+/=next\"}",
            "{\"bars\":{},\"next_page_token\":null}","{\"news\":["+article("1","1.20")+"],\"next_page_token\":\"news+/=next\"}",
            "{\"news\":["+article("2","1.25")+"],\"next_page_token\":null}"),5);
        assertThat(result.bars()).hasSize(1);assertThat(result.news()).hasSize(2);assertThat(result.pages()).hasSize(6);
        assertThat(result.bars().getFirst().close()).isEqualByComparingTo("105.987654321");
        assertThat(urls.get(2)).contains("feed=sip","adjustment=split","asof=2026-12-07","2026-12-08T04%3A59%3A59.999999999Z");
        assertThat(urls.get(3)).contains("page_token=bar%2B%2F%3Dnext");
        assertThat(urls.get(5)).contains("page_token=news%2B%2F%3Dnext");
        for(var page:result.pages())assertThat(page.sha256()).isEqualTo(AlpacaDataClient.hash(page.bytes()));
        var raw=result.pages().getFirst();byte[] bytes=raw.bytes();bytes[0]=0;
        assertThat(raw.bytes()[0]).isEqualTo((byte)'{');assertThat(result.toString()).doesNotContain("Revenue","1.20");
    }
    @Test void identicalOverlapIsDeduplicatedButMidCaptureCorrectionRequiresNewSnapshot() throws Exception {
        String first="{\"news\":["+article("1","1.20")+"],\"next_page_token\":\"next\"}";
        var result=capture(client(ASSET,CALENDAR,"{\"bars\":{}}",first,"{\"news\":["+article("1","1.20")+"]}"),3);
        assertThat(result.news()).hasSize(1);
        assertThatThrownBy(()->capture(client(ASSET,CALENDAR,"{\"bars\":{}}",first,"{\"news\":["+article("1","1.25")+"]}"),3))
            .hasMessage("ALPACA_NEWS_CHANGED_DURING_CAPTURE");
    }
    @Test void pageLoopOrBudgetDoesNotBecomeSuccessfulPartialInput(){
        String loop="{\"bars\":{},\"next_page_token\":\"repeated\"}";
        assertThatThrownBy(()->capture(client(ASSET,CALENDAR,loop,loop),3)).hasMessage("ALPACA_PAGE_TOKEN_INVALID");
        assertThatThrownBy(()->capture(client(ASSET,CALENDAR,loop),1)).hasMessage("ALPACA_BAR_PAGE_BOUND");
        String news="{\"news\":[],\"next_page_token\":\"more\"}";
        assertThatThrownBy(()->capture(client(ASSET,CALENDAR,"{\"bars\":{}}",news),1)).hasMessage("ALPACA_NEWS_PAGE_BOUND");
    }
    @Test void changedSecurityUnknownSessionOtherSymbolAndMalformedNumbersFailClosed(){
        assertThatThrownBy(()->capture(client(ASSET.replace("fixture-asset","old-etf")),3)).hasMessage("ALPACA_ASSET_IDENTITY_MISMATCH");
        assertThatThrownBy(()->capture(client(ASSET,CALENDAR,"{\"bars\":{\"SPY\":[]}}"),3)).hasMessage("ALPACA_BAR_SYMBOL_MISMATCH");
        assertThatThrownBy(()->capture(client(ASSET,CALENDAR,"{\"bars\":{\"CAMT\":["+BAR.replace("T05:00:00Z","T21:00:00Z")+"]}}"),3))
            .hasMessage("ALPACA_BAR_SESSION_MISMATCH");
        assertThatThrownBy(()->capture(client(ASSET,CALENDAR,"{\"bars\":{\"CAMT\":["+BAR.replace("105.987654321","\"105.987654321\"")+"]}}"),3))
            .hasMessage("ALPACA_BAR_DECIMAL_SCHEMA");
    }
    @Test void futureOrUnrelatedNewsCannotBeUsedToExplainEarlierPrice(){
        for(String article:List.of(article("1","1.20").replace("\"CAMT\"","\"SPY\""),
                article("1","1.20").replace("2026-12-07T15:01:00Z","2026-12-08T01:01:00Z")))
            assertThatThrownBy(()->capture(client(ASSET,CALENDAR,"{\"bars\":{}}","{\"news\":["+article+"]}"),3)).hasMessage("ALPACA_NEWS_SCOPE");
    }
    @Test void emptyProviderResultIsExplicitlyEmptyAndInvalidJsonNeverBecomesNoNews() throws Exception {
        assertThat(capture(client(ASSET,CALENDAR,"{\"bars\":{}}","{\"news\":[]}"),3).news()).isEmpty();
        assertThatThrownBy(()->capture(client("{not-json"),3)).hasMessage("ALPACA_INVALID_JSON");
        assertThatThrownBy(()->capture(client("{\"id\":1,\"id\":2}"),3)).hasMessage("ALPACA_INVALID_JSON");
        assertThatThrownBy(()->capture(client(ASSET,CALENDAR,"{\"bars\":{}}","{\"news\":null}"),3)).hasMessage("ALPACA_NEWS_SCHEMA");
    }
    @Test void reusedSpcxTickerCannotCrossTheCurrentIssuerBoundary(){
        assertThatThrownBy(()->client().capture("SPCX","fixture-asset",null,LocalDate.parse("2026-01-01"),LocalDate.parse("2026-12-07"),
            now.minusSeconds(3600),now,"sip","split",true,3)).isInstanceOf(IllegalArgumentException.class);
        assertThat(urls).isEmpty();
    }
    @ParameterizedTest @ValueSource(strings={"https://example.com/news","https://data.alpaca.markets:443/news",
        "http://data.alpaca.markets/news","https://user:password@data.alpaca.markets/news","https://api.alpaca.markets/v2/assets/CAMT"})
    void credentialsCannotBeForwardedToAnotherEndpoint(String url){
        var gateway=AlpacaDataClient.authenticated("fixture-id","fixture-secret",true);
        assertThatThrownBy(()->gateway.get(java.net.URI.create(url))).isInstanceOf(IllegalArgumentException.class);
    }
}
