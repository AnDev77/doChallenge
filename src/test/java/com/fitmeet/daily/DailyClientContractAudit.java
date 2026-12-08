package com.fitmeet.daily;

import java.nio.file.*;
import java.time.*;

/** Explicit synthetic Java→web contract export, never a production application entry point. */
public final class DailyClientContractAudit {
    public static void main(String[] args) throws Exception {
        if(args.length!=1)throw new IllegalArgumentException("Output path required");
        var store=DailyTestFixture.store();Path source=Files.createTempDirectory("daily-contract-fixture-");
        String input=DailyTestFixture.seed(store,source);
        var service=new DailyBriefingService(store,(instruction,data)->DailyTestFixture.output(data),DailyTestFixture.evidence(store),DailyTestFixture.usage(),"synthetic-contract-model",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));
        var draft=service.generate(input,false);service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"synthetic-fixture-reviewer");
        Path output=Path.of(args[0]);Files.createDirectories(output.toAbsolutePath().getParent());
        Files.writeString(output,service.latest("CAMT",null).toString());System.out.println("SYNTHETIC_DAILY_CLIENT_CONTRACT_WRITTEN");
    }
}
