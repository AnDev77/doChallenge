package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VerifiedNewsCaptureTest {
    @TempDir Path directory;
    @Test void normalizedNumbersCannotBeForgedEvenWithARehashedManifest() throws Exception {
        var saved=DailyTestFixture.save(directory,"110","2026-10-29T15:00:00Z",false,false);
        var root=NewsCaptureMain.JSON.readTree(Files.readAllBytes(directory.resolve(saved.manifestKey())));
        ((com.fasterxml.jackson.databind.node.ObjectNode)root.path("bars").get(0)).put("close",999);
        byte[] bytes=NewsCaptureMain.JSON.writeValueAsBytes(root);String hash=AlpacaDataClient.hash(bytes);
        new RawNewsCaptureStore().save(directory,new AlpacaDataClient.RawPage("manifest",Instant.EPOCH,hash,bytes));
        assertThatThrownBy(()->VerifiedNewsCapture.read(directory,hash,false)).hasMessageContaining("Normalized capture mismatch");
    }
    @Test void rawByteCorruptionIsDetectedWithoutTrustingTheStoredNormalizedArticle() throws Exception {
        var saved=DailyTestFixture.save(directory,"110","2026-10-29T15:00:00Z",false,false);
        var root=NewsCaptureMain.JSON.readTree(Files.readAllBytes(directory.resolve(saved.manifestKey())));
        String key=root.path("pages").get(3).path("rawKey").asText();Files.writeString(directory.resolve(key),"{\"news\":[]}");
        assertThatThrownBy(()->VerifiedNewsCapture.read(directory,saved.manifestSha256(),false)).hasMessageContaining("hash mismatch");
    }
}
