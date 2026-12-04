package com.fitmeet.briefing.insight;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Internal operator workflow, no HTTP mutation endpoint or automatic approval. */
@Component
@ConditionalOnProperty(name="app.insight.operator.action")
public class StructuredInsightOperator implements ApplicationRunner {
    private final StructuredInsightService service;
    private final Environment env;
    private final InsightSearchSnapshots snapshots;
    public StructuredInsightOperator(StructuredInsightService service, Environment env,InsightSearchSnapshots snapshots) { this.service = service; this.env = env; this.snapshots=snapshots; }
    @Override public void run(ApplicationArguments args) throws Exception {
        if (!"none".equals(env.getProperty("spring.main.web-application-type"))
                || env.containsProperty("app.briefing.operator.action")
                || env.getProperty("app.briefing.ingestion.run-once", Boolean.class, false))
            throw new IllegalStateException("Run the insight operator separately in non-web mode");
        if(required("action").equals("index")) {
            String id=snapshots.build(Long.parseLong(required("document-id")),java.time.Instant.parse(required("as-of")),env.getProperty("app.insight.operator.days",Integer.class,365));
            System.out.println("Registered frozen insight snapshot: "+id);return;
        }
        if(required("action").equals("evaluate")) {
            var path=java.nio.file.Path.of(required("evaluation-file"));
            if(java.nio.file.Files.size(path)>1000000) throw new IllegalArgumentException("Evaluation input exceeds bound");
            var cases=new com.fasterxml.jackson.databind.ObjectMapper().readTree(java.nio.file.Files.readAllBytes(path));
            System.out.println(snapshots.evaluate(Long.parseLong(required("document-id")),cases).toPrettyString());return;
        }
        var result = switch (required("action")) {
            case "generate" -> {
                if ("none".equals(env.getProperty("spring.ai.model.chat", "none"))) throw new IllegalStateException("Configure chat provider");
                yield service.generate(Long.parseLong(required("document-id")),env.getProperty("app.insight.operator.retry",Boolean.class,false));
            }
            case "withdraw" -> {
                String id=required("id"),hash=required("sha256");
                if(!required("confirmation").equals("WITHDRAW:"+id+":"+hash)) throw new IllegalArgumentException("Confirm publication ID and hash");
                yield service.withdraw(id,hash,required("reason"));
            }
            case "inspect" -> service.inspect(required("id"));
            case "run" -> service.inspectRun(required("input-sha256"));
            case "approve" -> {
                String id = required("id"), hash = required("sha256");
                if (!required("confirmation").equals("APPROVE:"+id+":"+hash)) throw new IllegalArgumentException("Confirm inspected ID and hash");
                yield service.approve(id, hash, required("reviewer"));
            }
            default -> throw new IllegalArgumentException("Unsupported insight action");
        };
        System.out.println(result.toPrettyString());
    }
    private String required(String key) { return env.getRequiredProperty("app.insight.operator."+key); }
}
