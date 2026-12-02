package dev.akanksha.bingeboard.tmdb;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * TMDB access. The token may be a v4 "API Read Access Token" (starts with "eyJ", sent as a
 * Bearer header) or a v3 API key (sent as the api_key query parameter).
 */
@ConfigurationProperties("bingeboard.tmdb")
public record TmdbProperties(String token, String baseUrl) {

    public TmdbProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://api.themoviedb.org/3";
        }
    }

    boolean bearer() {
        return token != null && token.startsWith("eyJ");
    }
}
