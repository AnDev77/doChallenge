package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RawNewsCaptureStoreTest {
    @TempDir Path directory;
    @Test void repeatedFetchReusesOriginalBytesAndCorruptionIsNeverOverwritten() throws Exception {
        byte[] bytes="{\"news\":[]}".getBytes(StandardCharsets.UTF_8);
        var page=new AlpacaDataClient.RawPage("/v1beta1/news",Instant.EPOCH,AlpacaDataClient.hash(bytes),bytes);
        var store=new RawNewsCaptureStore();String key=store.save(directory,page);
        assertThat(store.save(directory,page)).isEqualTo(key);
        assertThat(directory.resolve(key)).hasBinaryContent(bytes);
        Files.writeString(directory.resolve(key),"corrupt");
        assertThatThrownBy(()->store.save(directory,page)).hasMessageContaining("corrupted");
        assertThat(directory.resolve(key)).hasContent("corrupt");
    }
    @Test void forgedCaptureHashIsRejectedBeforeWriting(){
        var page=new AlpacaDataClient.RawPage("/v1beta1/news",Instant.EPOCH,"0".repeat(64),new byte[]{1});
        assertThatThrownBy(()->new RawNewsCaptureStore().save(directory,page)).hasMessageContaining("digest/size");
    }
}
