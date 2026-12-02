package dev.akanksha.bingeboard.tmdb;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Card data (title, year, poster) for catalogue keys, fetched live from TMDB and kept in memory
 * for up to 24 hours (at most 4,000). Titles TMDB no longer has are remembered as empty.
 */
@Service
public class TitleSummaryService implements dev.akanksha.bingeboard.reco.CardSource {

    private static final Logger log = LoggerFactory.getLogger(TitleSummaryService.class);

    private final TmdbClient client;
    private final TtlCache<String, Optional<TitleCard>> cache =
            new TtlCache<>(4_000, Duration.ofHours(24), Clock.systemUTC());

    public TitleSummaryService(TmdbClient client) {
        this.client = client;
    }

    public Optional<TitleCard> card(String key) {
        return cache.get(key, () -> load(key));
    }

    /** Fetches many cards in parallel; the result lines up with the input keys. */
    @Override
    public List<Optional<TitleCard>> cards(List<String> keys) {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<TitleCard>>> futures = keys.stream().map(k -> pool.submit(() -> card(k))).toList();
            return futures.stream().map(f -> {
                try {
                    return f.get(15, java.util.concurrent.TimeUnit.SECONDS);
                }
                catch (Exception e) {
                    return Optional.<TitleCard>empty();
                }
            }).toList();
        }
    }

    public int cachedCount() {
        return cache.size();
    }

    private Optional<TitleCard> load(String key) {
        int colon = key.indexOf(':');
        String type = key.substring(0, colon);
        long id = Long.parseLong(key.substring(colon + 1));
        try {
            return Optional.of(TmdbMapper.card(type, client.summary(type, id)));
        }
        catch (TitleNotFoundException e) {
            return Optional.empty();
        }
        catch (RuntimeException e) {
            log.warn("TMDB summary failed for {}: {}", key, e.getMessage());
            throw e;
        }
    }
}
