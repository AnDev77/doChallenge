package com.fitmeet.briefing.retrieval.opensearch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/** Small bounded REST adapter. No redirects, response bodies or credentials in exceptions. */
public final class OpenSearchHttp {
    private final URI endpoint;
    private final String authorization;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public OpenSearchHttp(String endpoint, String username, String password, ObjectMapper mapper) {
        this.endpoint = URI.create(endpoint);
        if (this.endpoint.getHost() == null || this.endpoint.getUserInfo() != null
                || this.endpoint.getQuery() != null || this.endpoint.getFragment() != null
                || !(this.endpoint.getPath().isEmpty() || this.endpoint.getPath().equals("/")))
            throw new IllegalArgumentException("Invalid OpenSearch endpoint");
        boolean loopback = java.util.Set.of("localhost", "127.0.0.1", "[::1]").contains(this.endpoint.getHost());
        if (!"https".equals(this.endpoint.getScheme()) && !(loopback && "http".equals(this.endpoint.getScheme())))
            throw new IllegalArgumentException("OpenSearch requires HTTPS except loopback development");
        if (username.isBlank() != password.isBlank()) throw new IllegalArgumentException("Incomplete search credentials");
        authorization = username.isBlank() ? "" : "Basic " + Base64.getEncoder().encodeToString(
                (username + ":" + password).getBytes(StandardCharsets.UTF_8));
        this.mapper = mapper;
    }

    public JsonNode request(String method, String path, Object body) {
        try {return exchange(method,path,body==null?null:mapper.writeValueAsBytes(body),"application/json");}
        catch(java.io.IOException e){throw new IllegalStateException("OpenSearch JSON failure");}
    }
    public JsonNode bulk(String path,java.util.List<Object> lines){
        try {
            var buffer=new java.io.ByteArrayOutputStream();
            for(var line:lines){buffer.write(mapper.writeValueAsBytes(line));buffer.write('\n');}
            if(buffer.size()>2_000_000)throw new IllegalArgumentException("OpenSearch bulk request bound");
            return exchange("POST",path,buffer.toByteArray(),"application/x-ndjson");
        }catch(java.io.IOException e){throw new IllegalStateException("OpenSearch JSON failure");}
    }
    private JsonNode exchange(String method,String path,byte[] body,String contentType) {
        if (!path.startsWith("/") || path.startsWith("//")) throw new IllegalArgumentException("Invalid search path");
        try {
            var request = HttpRequest.newBuilder(endpoint.resolve(path)).timeout(Duration.ofSeconds(30))
                    .header("Content-Type", contentType)
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofByteArray(body));
            if (!authorization.isEmpty()) request.header("Authorization", authorization);
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            byte[] bytes;
            try (var input = response.body()) { bytes = input.readNBytes(524289); }
            if (response.statusCode() < 200 || response.statusCode() > 299)
                throw new IllegalStateException("OpenSearch HTTP " + response.statusCode());
            if (bytes.length > 524288) throw new IllegalStateException("OpenSearch response too large");
            return mapper.readTree(bytes);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("OpenSearch interrupted");
        } catch (java.io.IOException error) { throw new IllegalStateException("OpenSearch transport or JSON failure"); }
    }
}
