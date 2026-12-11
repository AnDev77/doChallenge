package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.*;
import java.time.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DailyBriefingFlowTest {
    @TempDir Path directory;
    private DailyBriefingService service(DailyStore store,com.fitmeet.briefing.generation.BriefingModel model){return new DailyBriefingService(store,model,DailyTestFixture.evidence(store),DailyTestFixture.usage(),"fixture-model",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));}
    @Test void aHeadlineCannotStandInForTheQuotedNumericBodyAndUnknownQuotesAreValidated()throws Exception{
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);
        var headline=service(store,(system,data)->{
            try{var out=NewsCaptureMain.JSON.readTree(DailyTestFixture.output(data));((com.fasterxml.jackson.databind.node.ObjectNode)out.path("sections").get(0).path("claims").get(0).path("quotes").get(0)).put("text","Synthetic company update");return out.toString();}
            catch(java.io.IOException e){throw new IllegalStateException(e);}
        });
        assertThatThrownBy(()->headline.generate(input,false)).hasMessage("Numeric source fact missing from cited quote");
        var fabricated=new DailyBriefingService(store,(system,data)->{
            try{var out=NewsCaptureMain.JSON.readTree(DailyTestFixture.output(data));String id=out.path("sections").get(0).path("claims").get(0).path("evidenceIds").get(0).asText();
                var unknown=(com.fasterxml.jackson.databind.node.ObjectNode)out.path("sections").get(4).path("claims").get(0);unknown.putArray("evidenceIds").add(id);unknown.putArray("quotes").addObject().put("evidenceId",id).put("text","Invented source sentence that was never reported.");return out.toString();}
            catch(java.io.IOException e){throw new IllegalStateException(e);}
        },DailyTestFixture.evidence(store),DailyTestFixture.usage(),"unknown-quote-model",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));
        assertThatThrownBy(()->fabricated.generate(input,false)).hasMessage("Daily source quote mismatch");
    }
    @Test void realParserImportNumericExplanationApprovalAndPublicReadsReuseOneGeneration() throws Exception {
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var calls=new AtomicInteger();
        var service=service(store,(system,data)->{calls.incrementAndGet();return DailyTestFixture.output(data);});
        var draft=service.generate(input,false);String id=draft.path("publicationId").asText(),hash=draft.path("contentSha256").asText();
        assertThat(service.published(id)).isEmpty();assertThat(service.latest("CAMT",null).path("status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(draft.path("payload").path("market").path("returnPct").decimalValue()).isEqualByComparingTo("10");
        assertThat(draft.path("payload").path("sections").toString()).contains("12.5%","10%","발주 지연").doesNotContain("{{");
        assertThat(service.generate(input,false).path("publicationId").asText()).isEqualTo(id);assertThat(calls).hasValue(1);
        assertThatThrownBy(()->service.approve(id,"0".repeat(64),"fixture-reviewer")).hasMessageContaining("hash");
        service.approve(id,hash,"fixture-reviewer");
        for(int n=0;n<3;n++)assertThat(service.latest("CAMT",null).path("briefing").path("publicationId").asText()).isEqualTo(id);
        assertThat(service.published(id).orElseThrow().path("status").asText()).isEqualTo("PUBLISHED");assertThat(calls).hasValue(1);
        service.withdraw(id,hash,"Source correction");assertThat(service.published(id)).isEmpty();
    }
    @Test void guessedNumbersFailAndFailedPaidRunsRequireExplicitRetry() throws Exception {
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var calls=new AtomicInteger();
        var service=service(store,(system,data)->{calls.incrementAndGet();return DailyTestFixture.output(data).replace("{{returnPct}}","999%");});
        assertThatThrownBy(()->service.generate(input,false)).hasMessageContaining("source fact");assertThat(calls).hasValue(2);
        assertThatThrownBy(()->service.generate(input,false)).hasMessageContaining("explicit retry");assertThat(calls).hasValue(2);
        assertThat(store.jdbc.queryForObject("SELECT stage FROM daily_generation_run",String.class)).isEqualTo("REPAIR_MODEL");
        assertThat(service(store,(system,data)->DailyTestFixture.output(data)).generate(input,true).path("status").asText()).isEqualTo("REVIEW");
    }
    @Test void repairReceivesPreviousOutputExactNumericFailureAndPathWhilePreservingEvidence() throws Exception {
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var calls=new AtomicInteger();
        var service=service(store,(system,data)->{
            if(calls.incrementAndGet()==1)return DailyTestFixture.output(data).replace("{{returnPct}}","999%");
            try {var body=NewsCaptureMain.JSON.readTree(data);var feedback=body.path("repair");
                assertThat(feedback.path("validationError").asText()).contains("source fact");
                assertThat(feedback.path("path").asText()).isEqualTo("/sections/1/claims/0/text");
                assertThat(feedback.path("previousOutput").asText()).contains("999%");
                assertThat(body.path("evidence")).isNotEmpty();assertThat(body.path("numberCatalog")).isNotEmpty();
                return DailyTestFixture.output(data);
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
        });
        var draft=service.generate(input,false);assertThat(calls).hasValue(2);
        assertThat(draft.path("payload").path("sections").toString()).contains("10%","12.5%").doesNotContain("999%");
    }
    @Test void aSingleBoundedRepairReceivesErrorsAcrossAllClaims()throws Exception{
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var calls=new AtomicInteger();
        var result=service(store,(system,data)->{
            if(calls.incrementAndGet()==1)return DailyTestFixture.output(data).replaceAll("\\{\\{source-[^}]+}}","999%").replace("{{returnPct}}","998%");
            try{var feedback=NewsCaptureMain.JSON.readTree(data).path("repair").path("validationError").asText();
                assertThat(feedback).contains("/sections/0/claims/0/text","/sections/1/claims/0/text");return DailyTestFixture.output(data);
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
        }).generate(input,false);
        assertThat(calls).hasValue(2);assertThat(result.path("status").asText()).isEqualTo("REVIEW");
    }
    @Test void serverResolvesItsPriceFactProvenanceWithoutInventingNewsCitations() throws Exception {
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);
        var draft=service(store,(system,data)->{
            try {var out=NewsCaptureMain.JSON.readTree(DailyTestFixture.output(data));var price=(com.fasterxml.jackson.databind.node.ObjectNode)out.path("sections").get(1).path("claims").get(0);
                price.put("text","종가가 {{previousClose}}에서 {{close}}로 바뀌며 {{returnPct}} 상승했습니다.");price.withArray("factIds").add("previousClose").add("close");return out.toString();
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
        }).generate(input,false);
        var claim=draft.path("payload").path("sections").get(1).path("claims").get(0);
        assertThat(claim.path("text").asText()).contains("100달러","110달러","10%");
        var refs=new java.util.ArrayList<String>();claim.path("evidenceIds").forEach(x->refs.add(x.asText()));
        assertThat(refs).contains("m-current","m-previous","m-calculation");
        var missingNews=new DailyBriefingService(store,(system,data)->{
            try {var out=NewsCaptureMain.JSON.readTree(DailyTestFixture.output(data));var price=(com.fasterxml.jackson.databind.node.ObjectNode)out.path("sections").get(1).path("claims").get(0);
                price.putArray("evidenceIds").add("m-calculation");price.putArray("quotes");return out.toString();
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
        },DailyTestFixture.evidence(store),DailyTestFixture.usage(),"missing-news-source",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));
        assertThatThrownBy(()->missingNews.generate(input,false)).hasMessage("Daily source citation missing");
    }
    @Test void missingCurrentCloseStillSummarizesNewsWithoutInventingAPriceMove() throws Exception {
        var store=DailyTestFixture.store();String input=store.importCapture(directory,DailyTestFixture.save(directory,null,"2026-10-29T15:00:00Z",false,false).manifestSha256());
        var result=service(store,(system,data)->{
            try {var output=NewsCaptureMain.JSON.readTree(DailyTestFixture.output(data));
                ((com.fasterxml.jackson.databind.node.ObjectNode)output.path("sections").get(1)).putArray("claims");return output.toString();
            }catch(Exception e){throw new IllegalStateException(e);}
        }).generate(input,false);
        assertThat(result.path("payload").path("dataStatus").asText()).isEqualTo("PARTIAL");
        assertThat(result.path("payload").path("market").path("returnPct").isNull()).isTrue();
        assertThat(result.path("payload").path("sections").get(0).path("claims").toString()).contains("12.5%");
        assertThat(result.path("payload").path("sections").get(1).path("claims")).isEmpty();
    }
    @Test void afterCloseNewsCannotExplainEarlierRegularSessionMove() throws Exception {
        var store=DailyTestFixture.store();var saved=DailyTestFixture.save(directory,"110","2026-10-29T21:00:00Z",false,false);String input=store.importCapture(directory,saved.manifestSha256());
        assertThatThrownBy(()->service(store,(system,data)->DailyTestFixture.output(data)).generate(input,false)).hasMessageContaining("Post-close");
        assertThat(store.jdbc.queryForObject("SELECT COUNT(*) FROM daily_briefing",Integer.class)).isZero();
    }
    @Test void noNewNewsIsAStoredExplicitStateWithoutModelCalls() throws Exception {
        var store=DailyTestFixture.store();String input=store.importCapture(directory,DailyTestFixture.save(directory,"110","2026-10-29T15:00:00Z",false,true).manifestSha256());
        var result=service(store,(system,data)->{throw new AssertionError("No news must not call a model");}).generate(input,false);
        assertThat(result.path("payload").path("dataStatus").asText()).isEqualTo("NO_NEW_INFORMATION");
        assertThat(result.path("payload").path("market").path("returnPct").decimalValue()).isEqualByComparingTo("10");
        assertThat(result.path("payload").path("sections").get(1).path("claims").toString()).contains("10%","INSUFFICIENT","새 뉴스가 확인되지");
    }
    @Test void sourceCorrectionsCreateNewInputWhileOldApprovedRevisionRemainsFixedAndStale() throws Exception {
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var service=service(store,(system,data)->DailyTestFixture.output(data));
        var draft=service.generate(input,false);String id=draft.path("publicationId").asText();service.approve(id,draft.path("contentSha256").asText(),"fixture-reviewer");
        String corrected=store.importCapture(directory,DailyTestFixture.save(directory,"112","2026-10-29T15:00:00Z",false,false).manifestSha256());assertThat(corrected).isNotEqualTo(input);
        assertThat(service.latest("CAMT",null).path("status").asText()).isEqualTo("STALE");
        assertThat(service.published(id).orElseThrow().path("payload").path("market").path("returnPct").decimalValue()).isEqualByComparingTo("10");
        assertThat(service.generate(corrected,false).path("revision").asInt()).isEqualTo(2);
    }
    @Test void sourceAndStoredPriceTamperingStopBeforeGeneration() throws Exception {
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);
        store.jdbc.update("UPDATE market_bar SET close_value=999 WHERE input_sha256=? AND session_date=?",input,LocalDate.parse("2026-10-29"));
        assertThatThrownBy(()->service(store,(system,data)->{throw new AssertionError();}).generate(input,false)).hasMessageContaining("market fact mismatch");
    }
    @Test void quotedEvidenceMustBeExactAndAllReferencesMustBeExplained() throws Exception {
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);
        assertThatThrownBy(()->service(store,(system,data)->DailyTestFixture.output(data).replace("Customers delayed some orders.","There were no customer delays.")).generate(input,false))
            .hasMessageContaining("quote mismatch");
    }
    @Test void repeatedRawCaptureDoesNotDuplicateDocumentsBarsOrInput() throws Exception {
        var store=DailyTestFixture.store();var saved=DailyTestFixture.save(directory,"110","2026-10-29T15:00:00Z",false,false);
        String first=store.importCapture(directory,saved.manifestSha256());assertThat(store.importCapture(directory,saved.manifestSha256())).isEqualTo(first);
        assertThat(store.jdbc.queryForObject("SELECT COUNT(*) FROM daily_input_snapshot",Integer.class)).isEqualTo(1);
        assertThat(store.jdbc.queryForObject("SELECT COUNT(*) FROM news_document",Integer.class)).isEqualTo(1);
        assertThat(store.jdbc.queryForObject("SELECT COUNT(*) FROM market_bar",Integer.class)).isEqualTo(21);
    }
    @Test void fixturesCannotEnterNormalImportOrPublicApproval() throws Exception {
        var store=DailyTestFixture.store();var saved=DailyTestFixture.save(directory,"110","2026-10-29T15:00:00Z",true,false);
        assertThatThrownBy(()->store.importCapture(directory,saved.manifestSha256())).hasMessageContaining("fixture");
        String input=store.persist(VerifiedNewsCapture.read(directory,saved.manifestSha256(),true));var service=service(store,(system,data)->DailyTestFixture.output(data));var draft=service.generate(input,false);
        assertThatThrownBy(()->service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"fixture-reviewer")).hasMessageContaining("fixture");
    }
    @Test void approvedPublicReadsNeedNoModelOrProviderCredentialsInTheWebApi() throws Exception {
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var writer=service(store,(system,data)->DailyTestFixture.output(data));
        var draft=writer.generate(input,false);String id=draft.path("publicationId").asText();writer.approve(id,draft.path("contentSha256").asText(),"fixture-reviewer");
        var readOnly=new DailyBriefingService(store,(a,b)->{throw new AssertionError("Public GET must never generate");},DailyTestFixture.evidence(store),
            new DailyUsagePolicy(new org.springframework.core.env.StandardEnvironment()),"none",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));
        assertThat(readOnly.published(id)).isPresent();assertThat(readOnly.latest("CAMT",null).path("status").asText()).isEqualTo("READY");
    }
}
