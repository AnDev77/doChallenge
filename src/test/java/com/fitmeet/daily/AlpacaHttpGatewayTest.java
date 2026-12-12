package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;

class AlpacaHttpGatewayTest {
    private HttpServer server;
    private ExecutorService threads;
    private HttpClient http;
    private URI uri;
    @BeforeEach void start() throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        threads=Executors.newVirtualThreadPerTaskExecutor();server.setExecutor(threads);server.start();
        uri=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/news");
        http=HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    }
    @AfterEach void stop(){
        if(server!=null)server.stop(0);
        if(threads!=null)threads.shutdownNow();
        if(http!=null)http.close();
    }
    private AlpacaHttpGateway gateway(Duration deadline){return new AlpacaHttpGateway(http,Map.of(),deadline,64);}
    @Test void readsJsonWithinActualBodyBudget() throws Exception {
        server.createContext("/news",e->{byte[] bytes="{\"news\":[]}".getBytes(StandardCharsets.UTF_8);
            e.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");e.sendResponseHeaders(200,bytes.length);
            try(var out=e.getResponseBody()){out.write(bytes);}});
        assertThat(gateway(Duration.ofSeconds(5)).get(uri)).asString(StandardCharsets.UTF_8).isEqualTo("{\"news\":[]}");
    }
    @Test void rejectsWrongContentTypeBeforeParsing() {
        server.createContext("/news",e->{e.getResponseHeaders().set("Content-Type","text/html");e.sendResponseHeaders(200,0);e.close();});
        assertThatThrownBy(()->gateway(Duration.ofSeconds(5)).get(uri)).hasMessage("ALPACA_CONTENT_TYPE");
    }
    @Test void providerErrorDoesNotReadOrExposeItsBody() {
        server.createContext("/news",e->{e.sendResponseHeaders(403,0);try(var out=e.getResponseBody()){out.write("private-vendor-error-secret".getBytes(StandardCharsets.UTF_8));}});
        assertThatThrownBy(()->gateway(Duration.ofSeconds(5)).get(uri)).hasMessage("ALPACA_HTTP_403").hasNoCause();
    }
    @Test void rejectsDeclaredOversize() {
        server.createContext("/news",e->{e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,1000);e.close();});
        assertThatThrownBy(()->gateway(Duration.ofSeconds(5)).get(uri)).hasMessage("ALPACA_RESPONSE_BOUND");
    }
    @Test void chunkedBodyCannotBypassByteLimit() {
        server.createContext("/news",e->{e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,0);
            try(var out=e.getResponseBody()){out.write(new byte[65]);}});
        assertThatThrownBy(()->gateway(Duration.ofSeconds(5)).get(uri)).hasMessage("ALPACA_RESPONSE_BOUND");
    }
    @Test void deadlineIncludesAStalledBodyAfterHeaders() throws Exception {
        var received=new CountDownLatch(1);var release=new CountDownLatch(1);
        server.createContext("/news",e->{e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,0);
            try(var out=e.getResponseBody()){out.write('{');out.flush();received.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException ex){Thread.currentThread().interrupt();}}});
        try {assertThatThrownBy(()->gateway(Duration.ofMillis(700)).get(uri)).hasMessage("ALPACA_BODY_DEADLINE");
            assertThat(received.await(2,TimeUnit.SECONDS)).isTrue();}
        finally {release.countDown();}
    }
    @Test void interruptionCancelsRequestAndPreservesInterruptState() throws Exception {
        var received=new CountDownLatch(1);var release=new CountDownLatch(1);var preserved=new AtomicBoolean();var failure=new AtomicReference<Throwable>();
        server.createContext("/news",e->{e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,0);
            try(var out=e.getResponseBody()){out.write('{');out.flush();received.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException ex){Thread.currentThread().interrupt();}}});
        var caller=Thread.ofVirtual().start(()->{try{gateway(Duration.ofSeconds(5)).get(uri);}catch(InterruptedException e){preserved.set(Thread.currentThread().isInterrupted());}catch(Throwable e){failure.set(e);}});
        try {assertThat(received.await(5,TimeUnit.SECONDS)).isTrue();caller.interrupt();caller.join(2000);
            assertThat(caller.isAlive()).isFalse();assertThat(failure.get()).isNull();assertThat(preserved).isTrue();}
        finally {release.countDown();caller.interrupt();}
    }
}
