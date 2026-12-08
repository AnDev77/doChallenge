package com.fitmeet.daily;

import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** No HTTP mutations. Scheduled output is identifiers only; inspect is an explicit private operator action. */
@Component
@ConditionalOnProperty(name="app.daily.operator.action")
public class DailyOperator implements ApplicationRunner {
    private final DailyStore store;private final DailyBriefingService service;private final Environment env;
    public DailyOperator(DailyStore store,DailyBriefingService service,Environment env){this.store=store;this.service=service;this.env=env;}
    public void run(ApplicationArguments args) throws Exception {
        if(!"none".equals(env.getProperty("spring.main.web-application-type"))||env.containsProperty("app.insight.operator.action")
                ||env.getProperty("app.insight.refresh",Boolean.class,false)||env.getProperty("app.briefing.ingestion.run-once",Boolean.class,false))
            throw new IllegalStateException("Daily operator requires isolated non-web mode");
        var action=required("action");
        if(action.equals("import")){String hash=store.importCapture(java.nio.file.Path.of(required("directory")),required("manifest-sha256"));System.out.println("DAILY_IMPORTED_V1 inputSha256="+hash);return;}
        var result=switch(action){
            case "generate"->service.generate(required("input-sha256"),env.getProperty("app.daily.operator.retry",Boolean.class,false));
            case "inspect"->service.inspect(required("id"));
            case "approve"->{String id=required("id"),hash=required("sha256");if(!required("confirmation").equals("APPROVE:"+id+":"+hash))throw new IllegalArgumentException("Confirm inspected daily ID/hash");yield service.approve(id,hash,required("reviewer"));}
            case "withdraw"->{String id=required("id"),hash=required("sha256");if(!required("confirmation").equals("WITHDRAW:"+id+":"+hash))throw new IllegalArgumentException("Confirm daily withdrawal ID/hash");yield service.withdraw(id,hash,required("reason"));}
            default->throw new IllegalArgumentException("Unsupported daily action");
        };
        if(action.equals("inspect"))System.out.println(result.toPrettyString());
        else System.out.println("DAILY_RESULT_V1 publicationId="+result.path("publicationId").asText()+" contentSha256="+result.path("contentSha256").asText()+" status="+result.path("status").asText());
    }
    private String required(String key){return env.getRequiredProperty("app.daily.operator."+key);}
}
