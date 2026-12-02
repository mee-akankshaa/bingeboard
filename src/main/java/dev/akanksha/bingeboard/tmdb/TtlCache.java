package dev.akanksha.bingeboard.tmdb;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

/**
 * Small in-memory cache: entries expire after a TTL; least-recently-used dropped past the cap.
 * Concurrent requests for the same missing key share one load.
 */
final class TtlCache<K, V> {

    private record Entry<V>(V value, long expiresAt) {
    }

    private final Duration ttl;
    private final Clock clock;
    private final LinkedHashMap<K, Entry<V>> map;
    private final Map<K, CompletableFuture<V>> loading = new HashMap<>();

    TtlCache(int maxSize, Duration ttl, Clock clock) {
        this.ttl = ttl;
        this.clock = clock;
        this.map = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, Entry<V>> eldest) {
                return size() > maxSize;
            }
        };
    }

    /** Returns the cached value, or loads it (outside the lock, once per key) and caches it. */
    V get(K key, Supplier<V> loader) {
        CompletableFuture<V> mine;
        CompletableFuture<V> theirs;
        synchronized (map) {
            Entry<V> e = map.get(key);
            if (e != null && e.expiresAt() > clock.millis()) {
                return e.value();
            }
            theirs = loading.get(key);
            mine = theirs == null ? new CompletableFuture<>() : null;
            if (mine != null) {
                loading.put(key, mine);
            }
        }
        if (theirs != null) {
            try {
                return theirs.join();
            }
            catch (CompletionException ex) {
                throw ex.getCause() instanceof RuntimeException r ? r : ex;
            }
        }
        try {
            V value = loader.get();
            synchronized (map) {
                map.put(key, new Entry<>(value, clock.millis() + ttl.toMillis()));
                loading.remove(key);
            }
            mine.complete(value);
            return value;
        }
        catch (RuntimeException ex) {
            synchronized (map) {
                loading.remove(key);
            }
            mine.completeExceptionally(ex);
            throw ex;
        }
    }

    /** Entries that have not expired yet. */
    int size() {
        long now = clock.millis();
        synchronized (map) {
            return (int) map.values().stream().filter(e -> e.expiresAt() > now).count();
        }
    }
}
