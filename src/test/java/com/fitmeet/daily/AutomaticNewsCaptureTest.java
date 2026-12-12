package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AutomaticNewsCaptureTest {
    @TempDir Path directory;
    @Test void currentIssuerAndAuthoritativeLatestCompletedSessionAreSelectedWithoutManualDates() throws Exception {
        var saved=DailyTestFixture.save(directory,"110","2026-10-29T15:00:00Z",false,false);
        var root=NewsCaptureMain.JSON.readTree(java.nio.file.Files.readAllBytes(directory.resolve(saved.manifestKey())));
        String asset="{\"id\":\""+DailyTestFixture.ASSET_ID+"\",\"symbol\":\"CAMT\",\"name\":\"Camtek Ltd.\",\"exchange\":\"NASDAQ\",\"class\":\"us_equity\",\"status\":\"active\"}";
        var queue=new ArrayDeque<String>();queue.add("[{\"date\":\"2026-10-28\",\"open\":\"09:30\",\"close\":\"16:00\"},{\"date\":\"2026-10-29\",\"open\":\"09:30\",\"close\":\"16:00\"}]");queue.add(asset);
        for(int n=0;n<4;n++){String raw=java.nio.file.Files.readString(directory.resolve(root.path("pages").get(n).path("rawKey").asText()));queue.add(n==0?asset:raw);}
        var clock=Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC);var client=new AlpacaDataClient(uri->queue.remove().getBytes(StandardCharsets.UTF_8),clock);
        var collected=NewsCaptureMain.captureLatest(client,"CAMT",directory,clock,true);
        var verified=VerifiedNewsCapture.read(directory,collected.manifestSha256(),false);
        assertThat(verified.scope().end()).isEqualTo(LocalDate.parse("2026-10-29"));assertThat(verified.scope().feed()).isEqualTo("sip");
        assertThat(directory.resolve("CAMT-capture.json")).exists();assertThat(queue).isEmpty();
    }
}
