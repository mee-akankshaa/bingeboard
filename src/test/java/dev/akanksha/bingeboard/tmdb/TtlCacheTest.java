package dev.akanksha.bingeboard.tmdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class TtlCacheTest {

    /** A clock the test can move forward. */
    static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-02T00:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void entriesExpireAfterTtl() {
        MutableClock clock = new MutableClock();
        TtlCache<String, Integer> cache = new TtlCache<>(10, Duration.ofHours(1), clock);
        AtomicInteger loads = new AtomicInteger();

        cache.get("a", loads::incrementAndGet);
        cache.get("a", loads::incrementAndGet);
        clock.now = clock.now.plus(Duration.ofMinutes(61));
        cache.get("a", loads::incrementAndGet);

        assertThat(loads).hasValue(2);
    }

    @Test
    void leastRecentlyUsedIsDroppedPastCap() {
        TtlCache<String, String> cache = new TtlCache<>(2, Duration.ofHours(1), new MutableClock());
        AtomicInteger loads = new AtomicInteger();
        cache.get("a", () -> "A" + loads.incrementAndGet());
        cache.get("b", () -> "B" + loads.incrementAndGet());
        cache.get("a", () -> "A" + loads.incrementAndGet()); // touch a
        cache.get("c", () -> "C" + loads.incrementAndGet()); // evicts b

        assertThat(cache.get("a", () -> "new")).isEqualTo("A1");
        assertThat(cache.get("b", () -> "reloaded")).isEqualTo("reloaded");
    }

    @Test
    void sizeCountsOnlyLiveEntries() {
        MutableClock clock = new MutableClock();
        TtlCache<String, Integer> cache = new TtlCache<>(10, Duration.ofHours(1), clock);
        cache.get("a", () -> 1);
        clock.now = clock.now.plus(Duration.ofMinutes(30));
        cache.get("b", () -> 2);
        clock.now = clock.now.plus(Duration.ofMinutes(31));

        assertThat(cache.size()).isEqualTo(1);
    }

    @Test
    void concurrentLoadsOfOneKeyRunTheLoaderOnce() throws Exception {
        TtlCache<String, Integer> cache = new TtlCache<>(10, Duration.ofHours(1), new MutableClock());
        AtomicInteger loads = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            threads.add(Thread.ofVirtual().start(() -> {
                try {
                    start.await();
                }
                catch (InterruptedException e) {
                    return;
                }
                cache.get("k", () -> {
                    loads.incrementAndGet();
                    try {
                        Thread.sleep(200);
                    }
                    catch (InterruptedException ignored) {
                    }
                    return 42;
                });
            }));
        }
        start.countDown();
        for (Thread t : threads) {
            t.join();
        }
        assertThat(loads).hasValue(1);
    }

    @Test
    void failedLoadIsNotCachedAndCanBeRetried() {
        TtlCache<String, Integer> cache = new TtlCache<>(10, Duration.ofHours(1), new MutableClock());
        try {
            cache.get("k", () -> {
                throw new IllegalStateException("boom");
            });
        }
        catch (IllegalStateException expected) {
        }
        assertThat(cache.get("k", () -> 7)).isEqualTo(7);
    }
}
