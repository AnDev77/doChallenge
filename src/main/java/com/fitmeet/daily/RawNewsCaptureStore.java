package com.fitmeet.daily;

import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;

/** Separate from SEC HTML storage. Content-addressed JSON is never overwritten on a later fetch. */
public final class RawNewsCaptureStore {
    public String save(Path directory,AlpacaDataClient.RawPage page) throws IOException {
        byte[] bytes=page.bytes();
        if(bytes.length==0||bytes.length>AlpacaDataClient.MAX_CAPTURE_BYTES||!AlpacaDataClient.hash(bytes).equals(page.sha256()))
            throw new IOException("News capture digest/size mismatch");
        Path root=directory.toAbsolutePath().normalize();
        String key=page.sha256().substring(0,2)+"/"+page.sha256()+".json";
        Path destination=root.resolve(key);Files.createDirectories(destination.getParent());
        if(Files.exists(destination)){verify(destination,bytes);return key;}
        Path staging=Files.createTempFile(destination.getParent(),"alpaca-",".tmp");
        try {
            Files.write(staging,bytes);
            try {Files.move(staging,destination);}catch(FileAlreadyExistsException concurrent){verify(destination,bytes);}
        } finally {Files.deleteIfExists(staging);}
        return key;
    }
    private static void verify(Path file,byte[] expected) throws IOException {
        if(Files.size(file)!=expected.length||!MessageDigest.isEqual(Files.readAllBytes(file),expected))
            throw new IOException("Stored news capture is corrupted");
    }
}
