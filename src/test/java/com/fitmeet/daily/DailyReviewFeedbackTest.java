package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.*;

class DailyReviewFeedbackTest {
    @TempDir Path directory;
    DailyEvidenceSource source(DailyStore store){var base=DailyTestFixture.evidence(store);return new DailyEvidenceSource(){
        public String identity(DailyStore.Snapshot s){return "0".repeat(64);}
        public Selection select(DailyStore.Snapshot s){return base.select(s);}
    };}
    Path feedback(String input,String instructions,List<String> excluded)throws Exception{
        var file=directory.resolve("review.json");var body=NewsCaptureMain.JSON.createObjectNode().put("inputSha256",input).put("searchManifestSha256","0".repeat(64)).put("instructions",instructions);
        body.set("excludeFromPriceContext",NewsCaptureMain.JSON.valueToTree(excluded));Files.writeString(file,body.toString());return file;
    }
    Environment env(Path file){var env=new StandardEnvironment();env.getPropertySources().addFirst(new MapPropertySource("test",Map.of(
        "spring.main.web-application-type","none","app.daily.operator.action","generate","app.daily.operator.feedback-file",file.toString(),"spring.ai.google.genai.chat.options.model","fixture-review-model")));return env;}
    @Test void feedbackIsBoundToInputHasItsOwnRevisionAndReusesIdenticalGeneration()throws Exception{
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var calls=new AtomicInteger();var evidence=source(store);
        var file=feedback(input,"Keep exact source amounts",List.of());
        com.fitmeet.briefing.generation.BriefingModel model=(system,data)->{calls.incrementAndGet();assertThat(data).contains("reviewFeedback");return DailyTestFixture.output(data);};
        var first=new DailyBriefingService(store,model,evidence,DailyTestFixture.usage(),env(file));var draft=first.generate(input,false);
        assertThat(draft.path("payload").path("provenance").path("reviewFeedbackSha256").asText()).isEqualTo(com.fitmeet.briefing.retrieval.EligibleEvidenceStore.sha256(Files.readString(file)));
        assertThat(first.generate(input,false).path("publicationId").asText()).isEqualTo(draft.path("publicationId").asText());assertThat(calls).hasValue(1);
        feedback(input,"Keep exact source amounts and qualifications",List.of());
        var second=new DailyBriefingService(store,model,evidence,DailyTestFixture.usage(),env(file)).generate(input,false);
        assertThat(second.path("revision").asInt()).isEqualTo(2);assertThat(calls).hasValue(2);
    }
    @Test void aPublisherTimingFindingCanExcludeAnArticleFromPriceAttribution()throws Exception{
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var evidence=source(store);
        var excluded=evidence.select(store.load(input)).items().getFirst().id();var file=feedback(input,"This source predates the price window; do not attribute the move to it",List.of(excluded));
        var service=new DailyBriefingService(store,(system,data)->DailyTestFixture.output(data),evidence,DailyTestFixture.usage(),env(file));
        assertThatThrownBy(()->service.generate(input,false)).hasMessage("Reviewer excluded this source from price context");
        assertThat(store.jdbc.queryForObject("SELECT COUNT(*) FROM daily_briefing",Integer.class)).isZero();
    }
    @Test void mismatchedFeedbackIsRejectedBeforeAnyPaidModelCall()throws Exception{
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var calls=new AtomicInteger();var file=feedback("f".repeat(64),"review",List.of());
        var service=new DailyBriefingService(store,(a,b)->{calls.incrementAndGet();return "{}";},source(store),DailyTestFixture.usage(),env(file));
        assertThatThrownBy(()->service.generate(input,false)).hasMessage("Review feedback input binding invalid");assertThat(calls).hasValue(0);
    }
    @Test void reviewedOldPublicationUsesBackgroundWithoutRewritingTheFeedTimestamp()throws Exception{
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var base=source(store);var original=base.select(store.load(input)).items().getFirst();
        var fresh=new DailyEvidenceSource.Item("fresh-news",original.kind(),original.title(),original.publisher(),original.url(),original.sourceVersionId(),original.rawSha256(),original.publishedAt(),original.fetchedAt(),original.location(),original.text());
        DailyEvidenceSource evidence=new DailyEvidenceSource(){
            public String identity(DailyStore.Snapshot s){return "0".repeat(64);}
            public Selection select(DailyStore.Snapshot s){return new Selection("fixture-search","0".repeat(64),List.of(original,fresh));}
        };
        var file=feedback(input,"Publisher original predates this window; use only as background",List.of(original.id()));
        var f=(com.fasterxml.jackson.databind.node.ObjectNode)NewsCaptureMain.JSON.readTree(Files.readString(file));f.putArray("backgroundEvidenceIds").add(original.id());Files.writeString(file,f.toString());
        com.fitmeet.briefing.generation.BriefingModel model=(system,data)->{
            try {
                var output=(com.fasterxml.jackson.databind.node.ObjectNode)NewsCaptureMain.JSON.readTree(DailyTestFixture.output(data));
                var sections=output.path("sections");var news=(com.fasterxml.jackson.databind.node.ArrayNode)sections.get(0).path("claims");
                ((com.fasterxml.jackson.databind.node.ArrayNode)sections.get(2).path("claims")).add(news.remove(0));
                var n=news.addObject().put("text","새 기사에서도 회사 소식을 소개했어요.").put("kind","FACT").put("linkStrength","REPORTED");
                n.putArray("factIds");n.putArray("evidenceIds").add(fresh.id());n.putArray("quotes").addObject().put("evidenceId",fresh.id()).put("text","Revenue increased 12.5% after a company update.");
                var price=(com.fasterxml.jackson.databind.node.ObjectNode)sections.get(1).path("claims").get(0);price.putArray("evidenceIds").add(fresh.id()).add("m-calculation");
                ((com.fasterxml.jackson.databind.node.ObjectNode)price.path("quotes").get(0)).put("evidenceId",fresh.id());return output.toString();
            }catch(Exception e){throw new IllegalStateException(e);}
        };
        var draft=new DailyBriefingService(store,model,evidence,DailyTestFixture.usage(),env(file)).generate(input,false);
        var old=draft.path("payload").path("evidence").get(0);assertThat(old.path("publishedAt").asText()).isEqualTo(original.publishedAt().toString());
        assertThat(old.path("temporalRole").asText()).isEqualTo("BACKGROUND");assertThat(old.path("temporalRoleBasis").asText()).isEqualTo("REVIEW_FEEDBACK_BACKGROUND");
    }
}
