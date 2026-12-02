package dev.akanksha.bingeboard.reco;

import static dev.akanksha.bingeboard.support.TestCatalogue.COMEDY;
import static dev.akanksha.bingeboard.support.TestCatalogue.dominant;
import static dev.akanksha.bingeboard.support.TestCatalogue.firstIn;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.akanksha.bingeboard.catalogue.Bucket;
import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.support.StubCards;
import dev.akanksha.bingeboard.support.TestCatalogue;
import dev.akanksha.bingeboard.tmdb.TitleCard;

class OnboardingAndSimilarTest {

    private final Catalogue catalogue = TestCatalogue.small();
    private final OnboardingService onboarding = new OnboardingService(catalogue, new StubCards());
    private final SimilarService similar = new SimilarService(catalogue, new StubCards());

    private Bucket bucketOf(TitleCard c) {
        return catalogue.find(c.key()).orElseThrow().bucket();
    }

    @Test
    void bucketChipReturnsThatBucket() {
        List<TitleCard> titles = onboarding.titles(List.of("kdrama"));
        assertThat(titles).isNotEmpty().allSatisfy(c -> assertThat(bucketOf(c)).isEqualTo(Bucket.KDRAMA));
    }

    @Test
    void mixedChipsInterleaveWithoutDuplicates() {
        List<TitleCard> titles = onboarding.titles(List.of("kdrama", "comedy"));

        assertThat(new HashSet<>(titles)).hasSameSizeAs(titles);
        assertThat(bucketOf(titles.get(0))).isEqualTo(Bucket.KDRAMA);
        assertThat(dominant(catalogue.find(titles.get(1).key()).orElseThrow().vector())).isEqualTo(dominant(COMEDY));
        assertThat(titles).hasSizeLessThanOrEqualTo(OnboardingService.SIZE);
    }

    @Test
    void noChipsGivesTopPerBucket() {
        List<TitleCard> titles = onboarding.titles(List.of());
        assertThat(new HashSet<>(titles.stream().map(this::bucketOf).toList())).hasSize(Bucket.values().length);
        assertThat(titles).hasSizeLessThanOrEqualTo(OnboardingService.SIZE);
    }

    @Test
    void unknownChipsAreIgnored() {
        assertThat(onboarding.titles(List.of("nope"))).isEqualTo(onboarding.titles(List.of()));
    }

    @Test
    void similarExcludesSelfAndPrefersSameCluster() {
        String comedy = firstIn(catalogue, COMEDY);
        List<FeedCard> cards = similar.similar(comedy, 4);

        assertThat(cards).hasSize(4).extracting(FeedCard::key).doesNotContain(comedy);
        assertThat(dominant(catalogue.find(cards.get(0).key()).orElseThrow().vector())).isEqualTo(dominant(COMEDY));
        assertThat(cards.get(0).reason()).isEqualTo("Similar to T-" + comedy);
    }

    @Test
    void similarForUnknownTitleIsEmpty() {
        assertThat(similar.similar("movie:424242", 4)).isEmpty();
    }
}
