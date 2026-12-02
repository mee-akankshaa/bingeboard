package dev.akanksha.bingeboard.reco;

import static dev.akanksha.bingeboard.support.TestCatalogue.COMEDY;
import static dev.akanksha.bingeboard.support.TestCatalogue.CRIME;
import static dev.akanksha.bingeboard.support.TestCatalogue.firstIn;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.VectorMath;
import dev.akanksha.bingeboard.support.TestCatalogue;

class TasteVectorBuilderTest {

    private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");

    private final Catalogue catalogue = TestCatalogue.small();
    private final TasteVectorBuilder builder = new TasteVectorBuilder(catalogue);

    private static ProfileEvent ev(String key, EventType type, Duration ago) {
        return new ProfileEvent(key, type, NOW.minus(ago).toEpochMilli());
    }

    private static TasteProfile profile(List<String> chips, List<ProfileEvent> events) {
        return new TasteProfile(chips, events, Map.of(), "IN");
    }

    @Test
    void onlyChipsGivesSeedDirection() {
        TasteVector t = builder.build(profile(List.of("thriller"), List.of()), NOW);

        assertThat(VectorMath.cosine(t.positive(), CRIME)).isGreaterThan(0.95);
        assertThat(t.negative()).isNull();
        assertThat(t.seen()).isEmpty();
    }

    @Test
    void emptyProfileHasNoDirection() {
        TasteVector t = builder.build(profile(List.of(), List.of()), NOW);
        assertThat(t.positive()).isNull();
    }

    @Test
    void savesOutweighOpens() {
        String comedy = firstIn(catalogue, COMEDY);
        String crime = firstIn(catalogue, CRIME);
        TasteVector t = builder.build(profile(List.of(), List.of(
                ev(comedy, EventType.SAVE, Duration.ZERO),
                ev(crime, EventType.OPEN, Duration.ZERO))), NOW);

        assertThat(VectorMath.cosine(t.positive(), COMEDY)).isGreaterThan(VectorMath.cosine(t.positive(), CRIME));
        assertThat(t.seen()).containsExactlyInAnyOrder(comedy, crime);
    }

    @Test
    void oldEventsDecay() {
        String comedy = firstIn(catalogue, COMEDY);
        String crime = firstIn(catalogue, CRIME);
        TasteVector t = builder.build(profile(List.of(), List.of(
                ev(crime, EventType.SAVE, Duration.ofDays(28)),
                ev(comedy, EventType.SAVE, Duration.ZERO))), NOW);

        assertThat(VectorMath.cosine(t.positive(), COMEDY)).isGreaterThan(VectorMath.cosine(t.positive(), CRIME));
    }

    @Test
    void unsaveCancelsSave() {
        String comedy = firstIn(catalogue, COMEDY);
        TasteVector t = builder.build(profile(List.of("thriller"), List.of(
                ev(comedy, EventType.SAVE, Duration.ofHours(2)),
                ev(comedy, EventType.UNSAVE, Duration.ofHours(1)))), NOW);

        assertThat(VectorMath.cosine(t.positive(), CRIME)).isGreaterThan(0.9);
        assertThat(t.titleWeights()).doesNotContainKey(comedy);
    }

    @Test
    void notInterestedBuildsNegativeCentroid() {
        String crime = firstIn(catalogue, CRIME);
        TasteVector t = builder.build(profile(List.of("comedy"), List.of(
                ev(crime, EventType.NOT_INTERESTED, Duration.ZERO))), NOW);

        assertThat(VectorMath.cosine(t.negative(), CRIME)).isGreaterThan(0.95);
        assertThat(VectorMath.cosine(t.positive(), COMEDY)).isGreaterThan(0.95);
        assertThat(t.seen()).contains(crime);
    }

    @Test
    void seedFadesAsEventsGrow() {
        List<ProfileEvent> events = new ArrayList<>();
        catalogue.titles().stream()
                .filter(x -> TestCatalogue.dominant(x.vector()) == 1)
                .limit(5)
                .forEach(x -> {
                    events.add(ev(x.key(), EventType.SAVE, Duration.ZERO));
                    events.add(ev(x.key(), EventType.DWELL, Duration.ZERO));
                });
        TasteVector t = builder.build(profile(List.of("thriller"), events), NOW);

        assertThat(VectorMath.cosine(t.positive(), COMEDY)).isGreaterThan(VectorMath.cosine(t.positive(), CRIME));
    }

    @Test
    void bucketChipSeedsTowardsThatBucket() {
        TasteVector t = builder.build(profile(List.of("kdrama"), List.of()), NOW);
        float[] centroid = catalogue.bucketCentroid(dev.akanksha.bingeboard.catalogue.Bucket.KDRAMA);
        assertThat(VectorMath.cosine(t.positive(), centroid)).isGreaterThan(0.99);
    }

    @Test
    void sanitisesHostileProfile() {
        String comedy = firstIn(catalogue, COMEDY);
        List<ProfileEvent> events = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            events.add(new ProfileEvent("movie:999999" + i, EventType.OPEN, NOW.toEpochMilli()));
        }
        events.add(new ProfileEvent(comedy, EventType.SAVE, NOW.plus(Duration.ofDays(365)).toEpochMilli()));
        events.add(new ProfileEvent(comedy, null, NOW.toEpochMilli()));

        TasteVector t = builder.build(new TasteProfile(List.of("no-such-chip"), events, null, null), NOW);

        assertThat(t.seen()).containsExactly(comedy);
        assertThat(VectorMath.cosine(t.positive(), COMEDY)).isGreaterThan(0.95);
        assertThat(t.eventsUsed()).isLessThanOrEqualTo(TasteVectorBuilder.MAX_EVENTS);
    }

    @Test
    void ancientOrOverflowingTimestampIsClamped() {
        String comedy = firstIn(catalogue, COMEDY);
        TasteVector t = builder.build(profile(List.of(), List.of(
                new ProfileEvent(comedy, EventType.OPEN, Long.MIN_VALUE))), NOW);

        assertThat(t.positive()).isNotNull();
        for (float x : t.positive()) {
            assertThat(Float.isFinite(x)).isTrue();
        }
        assertThat(VectorMath.cosine(t.positive(), COMEDY)).isGreaterThan(0.95);
    }

    @Test
    void eventWithoutTimestampIsIgnored() {
        String comedy = firstIn(catalogue, COMEDY);
        String crime = firstIn(catalogue, CRIME);
        TasteVector t = builder.build(profile(List.of(), List.of(
                new ProfileEvent(crime, EventType.SAVE, null),
                new ProfileEvent(comedy, EventType.SAVE, NOW.toEpochMilli()))), NOW);

        assertThat(t.seen()).containsExactly(comedy);
    }
}
