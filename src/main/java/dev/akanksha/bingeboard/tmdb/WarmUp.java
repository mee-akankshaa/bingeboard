package dev.akanksha.bingeboard.tmdb;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import dev.akanksha.bingeboard.catalogue.Bucket;
import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.reco.OnboardingService;

/**
 * After startup, fetches the cards a first visitor is most likely to see (the onboarding pool and
 * the top 30 of every section) in a background virtual thread, so the first pages load fast.
 */
@Component
@ConditionalOnProperty(name = "bingeboard.warmup.enabled", havingValue = "true", matchIfMissing = true)
class WarmUp {

    static final int TOP_PER_BUCKET = 30;
    private static final Logger log = LoggerFactory.getLogger(WarmUp.class);

    private final Catalogue catalogue;
    private final TitleSummaryService summaries;
    private final OnboardingService onboarding;

    WarmUp(Catalogue catalogue, TitleSummaryService summaries, OnboardingService onboarding) {
        this.catalogue = catalogue;
        this.summaries = summaries;
        this.onboarding = onboarding;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        Thread.ofVirtual().name("tmdb-warmup").start(this::run);
    }

    void run() {
        long started = System.currentTimeMillis();
        try {
            onboarding.titles(List.of());
            List<String> keys = new ArrayList<>();
            for (Bucket b : Bucket.values()) {
                catalogue.titles().stream().filter(t -> t.bucket() == b)
                        .sorted(Comparator.comparingInt(CatalogueTitle::rank))
                        .limit(TOP_PER_BUCKET).forEach(t -> keys.add(t.key()));
            }
            summaries.cards(keys);
            log.info("Warm-up done: {} cards cached in {} ms", summaries.cachedCount(),
                    System.currentTimeMillis() - started);
        }
        catch (RuntimeException e) {
            log.warn("Warm-up stopped early: {}", e.getMessage());
        }
    }
}
