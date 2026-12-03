package dev.akanksha.bingeboard.tmdb;

import java.util.Map;
import java.util.concurrent.Semaphore;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriBuilder;

import tools.jackson.databind.JsonNode;

/** Thin TMDB API client. At most 20 calls run at once to stay well inside TMDB's rate limit. */
@Component
public class TmdbClient {

    private static final int MAX_CONCURRENT = 20;
    static final java.time.Duration CONNECT_TIMEOUT = java.time.Duration.ofSeconds(3);
    static final java.time.Duration READ_TIMEOUT = java.time.Duration.ofSeconds(5);
    static final long PERMIT_WAIT_SECONDS = 5;

    private final RestClient http;
    private final TmdbProperties props;
    private final Semaphore permits = new Semaphore(MAX_CONCURRENT);

    @org.springframework.beans.factory.annotation.Autowired
    public TmdbClient(org.springframework.beans.factory.ObjectProvider<RestClient.Builder> builders, TmdbProperties props) {
        this(builders.getIfAvailable(RestClient::builder), props);
    }

    public TmdbClient(RestClient.Builder builder, TmdbProperties props) {
        this.props = props;
        org.springframework.http.client.JdkClientHttpRequestFactory factory =
                new org.springframework.http.client.JdkClientHttpRequestFactory(
                        java.net.http.HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        factory.setReadTimeout(READ_TIMEOUT);
        RestClient.Builder b = builder.requestFactory(factory).baseUrl(props.baseUrl());
        if (props.bearer()) {
            b = b.defaultHeader("Authorization", "Bearer " + props.token());
        }
        this.http = b.build();
    }

    public JsonNode get(String path, Map<String, String> query) {
        try {
            if (!permits.tryAcquire(PERMIT_WAIT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                throw new org.springframework.web.client.ResourceAccessException("TMDB busy: no free connection");
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted waiting for TMDB", e);
        }
        try {
            return http.get().uri(u -> build(u, path, query)).retrieve().body(JsonNode.class);
        }
        catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw new TitleNotFoundException(path);
            }
            throw e;
        }
        catch (org.springframework.web.client.ResourceAccessException e) {
            // I/O errors put the full request URL in the message; with a v3 key that URL holds api_key.
            throw new org.springframework.web.client.ResourceAccessException(redact(e.getMessage()));
        }
        finally {
            permits.release();
        }
    }

    private String redact(String message) {
        String token = props.token();
        if (message == null || token == null || token.isBlank()) {
            return message;
        }
        return message.replace(token, "***");
    }

    private java.net.URI build(UriBuilder u, String path, Map<String, String> query) {
        UriBuilder b = u.path(path);
        query.forEach(b::queryParam);
        if (!props.bearer() && props.token() != null && !props.token().isBlank()) {
            b.queryParam("api_key", props.token());
        }
        return b.build();
    }

    public JsonNode summary(String type, long id) {
        return get("/" + type + "/" + id, Map.of());
    }

    public JsonNode details(String type, long id) {
        String extra = "tv".equals(type) ? "watch/providers,aggregate_credits" : "watch/providers,credits";
        return get("/" + type + "/" + id, Map.of("append_to_response", extra));
    }

    public JsonNode discover(String type, Map<String, String> params, int page) {
        Map<String, String> q = new java.util.HashMap<>(params);
        q.put("page", Integer.toString(page));
        return get("/discover/" + type, q);
    }

    public JsonNode keywords(String type, long id) {
        return get("/" + type + "/" + id + "/keywords", Map.of());
    }
}
