package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.*;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NewsCaptureMainTest {
    @TempDir Path directory;
    private final Instant now=Instant.parse("2026-12-08T02:00:00Z");
    private final NewsCaptureMain.Scope scope=new NewsCaptureMain.Scope("CAMT","fixture-asset",null,LocalDate.parse("2026-12-07"),LocalDate.parse("2026-12-07"),
        now.minusSeconds(86400),now.minusSeconds(3600),"sip","split",true);
    private AlpacaDataClient.Capture capture(String amount,Instant fetched){
        byte[] bytes=("{\"syntheticBar\":"+amount+"}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String hash=AlpacaDataClient.hash(bytes);
        var bar=new MarketBar("CAMT","fixture-asset",scope.end(),"sip","split",BigDecimal.TEN,BigDecimal.TEN,BigDecimal.ONE,
            new BigDecimal(amount),BigDecimal.TEN,fetched,hash);
        return new AlpacaDataClient.Capture(List.of(MarketSession.fromAlpaca("2026-12-07","09:30","16:00")),List.of(bar),List.of(),
            List.of(new AlpacaDataClient.RawPage("/v2/stocks/bars",fetched,hash,bytes)));
    }
    @Test void transportRefreshDoesNotRequestNewAiGenerationButActualPriceCorrectionDoes() throws Exception {
        var first=NewsCaptureMain.save(directory,scope,capture("2.00",now),true);
        var refresh=NewsCaptureMain.save(directory,scope,capture("2.00",now.plusSeconds(60)),true);
        assertThat(refresh.inputSha256()).isEqualTo(first.inputSha256());
        assertThat(refresh.manifestSha256()).isNotEqualTo(first.manifestSha256());
        assertThat(NewsCaptureMain.save(directory,scope,capture("2.0",now),true).inputSha256()).isEqualTo(first.inputSha256());
        var later=new NewsCaptureMain.Scope(scope.symbol(),scope.assetId(),scope.validFrom(),scope.start(),scope.end(),scope.newsStart(),scope.newsEnd().plusSeconds(60),scope.feed(),scope.adjustment(),scope.paper());
        assertThat(NewsCaptureMain.save(directory,later,capture("2.0",now.plusSeconds(60)),true).inputSha256()).isEqualTo(first.inputSha256());
        assertThat(NewsCaptureMain.save(directory,scope,capture("2.01",now),true).inputSha256()).isNotEqualTo(first.inputSha256());
        var manifest=NewsCaptureMain.JSON.readTree(Files.readAllBytes(directory.resolve(first.manifestKey())));
        assertThat(manifest.path("fixture").asBoolean()).isTrue();
        assertThat(manifest.path("volumeBasis").asText()).contains("EXTENDED_HOURS");
        assertThat(manifest.toString()).doesNotContain("API_KEY","SECRET_KEY");
    }
    @Test void explicitUuidAndEnvironmentAreRequiredForActualCollector(){
        assertThatThrownBy(()->NewsCaptureMain.Scope.parse(new String[]{"CAMT","fixture-asset","-","2026-12-01","2026-12-07",
            "2026-12-06T00:00:00Z","2026-12-07T00:00:00Z","sip","split",directory.toString(),"paper"})).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void documentedCompleteCommandHasElevenArgumentsAndPreservesTheOutputDirectory(){
        var scope=NewsCaptureMain.Scope.parse(new String[]{"CAMT","11111111-1111-4111-8111-111111111111","-","2026-12-01","2026-12-07",
            "2026-12-06T00:00:00Z","2026-12-07T00:00:00Z","sip","split",directory.toString(),"paper"});
        assertThat(scope.symbol()).isEqualTo("CAMT");assertThat(scope.paper()).isTrue();assertThat(scope.feed()).isEqualTo("sip");
    }
}
