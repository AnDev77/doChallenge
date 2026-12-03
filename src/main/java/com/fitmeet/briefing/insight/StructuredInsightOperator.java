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
    public StructuredInsightOperator(StructuredInsightService service, Environment env) { this.service = service; this.env = env; }
    @Override public void run(ApplicationArguments args) {
        if (!"none".equals(env.getProperty("spring.main.web-application-type"))
                || env.containsProperty("app.briefing.operator.action")
                || env.getProperty("app.briefing.ingestion.run-once", Boolean.class, false))
            throw new IllegalStateException("Run the insight operator separately in non-web mode");
        var result = switch (required("action")) {
            case "generate" -> {
                if ("none".equals(env.getProperty("spring.ai.model.chat", "none"))) throw new IllegalStateException("Configure chat provider");
                yield service.generate(Long.parseLong(required("document-id")));
            }
            case "inspect" -> service.inspect(required("id"));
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
