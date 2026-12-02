package dev.akanksha.bingeboard.tmdb;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Small in-memory cache: entries expire after a TTL; least-recently-used dropped past the cap. */
final class TtlCache<K, V> {

    private record Entry<V>(V value, long expiresAt) {
    }

    private final Duration ttl;
    private final Clock clock;
    private final LinkedHashMap<K, Entry<V>> map;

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

    /** Returns the cached value, or loads it outside the lock and caches it. */
    V get(K key, Supplier<V> loader) {
        synchronized (map) {
            Entry<V> e = map.get(key);
            if (e != null && e.expiresAt() > clock.millis()) {
                return e.value();
            }
        }
        V value = loader.get();
        synchronized (map) {
            map.put(key, new Entry<>(value, clock.millis() + ttl.toMillis()));
        }
        return value;
    }

    int size() {
        synchronized (map) {
            return map.size();
        }
    }
}
