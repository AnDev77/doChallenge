package com.fitmeet.daily;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.Flow;

/** Bounded response subscriber; the deadline includes headers AND all body bytes. */
final class AlpacaHttpGateway implements AlpacaDataClient.Gateway {
    private final HttpClient client;
    private final Map<String,String> headers;
    private final Duration deadline;
    private final int byteLimit;

    AlpacaHttpGateway(HttpClient client, Map<String,String> headers, Duration deadline, int byteLimit) {
        if (deadline.isNegative() || deadline.isZero() || byteLimit < 1 || byteLimit > AlpacaDataClient.MAX_RESPONSE_BYTES)
            throw new IllegalArgumentException("Invalid Alpaca HTTP budget");
        this.client=client; this.headers=Map.copyOf(headers); this.deadline=deadline; this.byteLimit=byteLimit;
    }

    @Override public byte[] get(URI uri) throws IOException, InterruptedException {
        var builder=HttpRequest.newBuilder(uri).timeout(deadline).header("Accept","application/json").GET();
        headers.forEach(builder::header);
        var pending=client.sendAsync(builder.build(), info -> {
            IOException error=null;
            if (info.statusCode()!=200) error=new AlpacaResponseException(info.statusCode(),info.headers().firstValue("Retry-After").orElse(null));
            else if (!info.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT)
                    .matches("application/(?:json|[a-z0-9.+-]+\\+json)(?:\\s*;\\s*charset=\"?utf-8\"?\\s*)?"))
                error=new IOException("ALPACA_CONTENT_TYPE");
            else if (info.headers().firstValueAsLong("Content-Length").orElse(0)>byteLimit)
                error=new IOException("ALPACA_RESPONSE_BOUND");
            return new BoundedBody(byteLimit,error);
        });
        try {
            return pending.get(deadline.toNanos(),TimeUnit.NANOSECONDS).body();
        } catch (TimeoutException e) {
            pending.cancel(true); throw new IOException("ALPACA_BODY_DEADLINE");
        } catch (InterruptedException e) {
            pending.cancel(true); Thread.currentThread().interrupt(); throw e;
        } catch (ExecutionException e) {
            Throwable cause=e.getCause();
            while (cause instanceof CompletionException && cause.getCause()!=null) cause=cause.getCause();
            if(cause instanceof AlpacaResponseException response)throw response;
            String code=cause.getMessage();
            if (code!=null && code.matches("ALPACA_(HTTP_[0-9]{3}|CONTENT_TYPE|RESPONSE_BOUND)")) throw new IOException(code);
            if (cause instanceof HttpTimeoutException) throw new IOException("ALPACA_BODY_DEADLINE");
            throw new IOException("ALPACA_TRANSPORT_FAILURE");
        }
    }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> body=new CompletableFuture<>();
        private final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        private final int limit;
        private final IOException rejected;
        private Flow.Subscription subscription;
        BoundedBody(int limit,IOException rejected) {this.limit=limit;this.rejected=rejected;}
        @Override public CompletionStage<byte[]> getBody(){return body;}
        @Override public void onSubscribe(Flow.Subscription value){
            subscription=value;
            if(rejected!=null){value.cancel();body.completeExceptionally(rejected);}
            else value.request(1);
        }
        @Override public void onNext(List<ByteBuffer> buffers){
            for(var buffer:buffers){
                if(buffer.remaining()>limit-bytes.size()){
                    subscription.cancel();body.completeExceptionally(new IOException("ALPACA_RESPONSE_BOUND"));return;
                }
                byte[] part=new byte[buffer.remaining()];buffer.get(part);bytes.writeBytes(part);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable error){body.completeExceptionally(error);}
        @Override public void onComplete(){body.complete(bytes.toByteArray());}
    }
}
