package dev.akanksha.bingeboard.tmdb;

import java.time.Clock;
import java.time.Duration;

import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;

/**
 * Live title details. The raw TMDB response is held in memory for up to 6 hours
 * (at most 1,000 titles) and mapped per country on every read. Nothing is stored on disk.
 */
@Service
public class TitleDetailsService {

    private final TmdbClient client;
    private final TtlCache<String, JsonNode> cache = new TtlCache<>(1_000, Duration.ofHours(6), Clock.systemUTC());

    public TitleDetailsService(TmdbClient client) {
        this.client = client;
    }

    public TitleDetails details(String type, long id, String country) {
        JsonNode json = cache.get(type + ":" + id, () -> TmdbMapper.trim(client.details(type, id)));
        return TmdbMapper.details(type, json, country);
    }
}
