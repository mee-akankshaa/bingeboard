package dev.akanksha.bingeboard.reco;

import static dev.akanksha.bingeboard.support.TestCatalogue.COMEDY;
import static dev.akanksha.bingeboard.support.TestCatalogue.CRIME;
import static dev.akanksha.bingeboard.support.TestCatalogue.dominant;
import static dev.akanksha.bingeboard.support.TestCatalogue.firstIn;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.support.StubCards;
import dev.akanksha.bingeboard.support.TestCatalogue;

class FeedServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");

    private final Catalogue catalogue = TestCatalogue.small();
    private StubCards cards = new StubCards();

    private FeedService service() {
        return new FeedService(catalogue, new TasteVectorBuilder(catalogue), cards, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static TasteProfile profile(List<String> chips, List<ProfileEvent> events) {
        return new TasteProfile(chips, events, Map.of(), "IN");
    }

    private static ProfileEvent now(String key, EventType type) {
        return new ProfileEvent(key, type, NOW.toEpochMilli());
    }

    private int clusterOf(String key) {
        return dominant(catalogue.find(key).orElseThrow().vector());
    }

    @Test
    void savedComedyRanksComedyFirst() {
        FeedPage page = service().feed(profile(List.of(), List.of(now(firstIn(catalogue, COMEDY), EventType.SAVE))),
                List.of(), 10);

        assertThat(clusterOf(page.cards().get(0).key())).isEqualTo(dominant(COMEDY));
        assertThat(page.cards()).hasSize(10);
    }

    @Test
    void excludesSeenAndPreviousPages() {
        String saved = firstIn(catalogue, COMEDY);
        FeedService s = service();
        FeedPage first = s.feed(profile(List.of(), List.of(now(saved, EventType.SAVE))), List.of(), 8);
        List<String> shown = first.cards().stream().map(FeedCard::key).toList();
        FeedPage second = s.feed(profile(List.of(), List.of(now(saved, EventType.SAVE))), shown, 8);

        assertThat(first.cards()).extracting(FeedCard::key).doesNotContain(saved);
        assertThat(second.cards()).extracting(FeedCard::key).doesNotContainAnyElementsOf(shown).doesNotContain(saved);
    }

    @Test
    void notInterestedPushesClusterDown() {
        String crime = firstIn(catalogue, CRIME);
        FeedPage page = service().feed(profile(List.of("thriller"), List.of(now(crime, EventType.NOT_INTERESTED))),
                List.of(), 6);

        long crimeInTop = page.cards().stream().filter(c -> clusterOf(c.key()) == dominant(CRIME)).count();
        FeedPage control = service().feed(profile(List.of("thriller"), List.of()), List.of(), 6);
        long crimeInControl = control.cards().stream().filter(c -> clusterOf(c.key()) == dominant(CRIME)).count();
        assertThat(crimeInTop).isLessThan(crimeInControl);
    }

    @Test
    void reasonNamesNearestSavedTitle() {
        String saved = firstIn(catalogue, COMEDY);
        FeedPage page = service().feed(profile(List.of(), List.of(now(saved, EventType.SAVE))), List.of(), 3);

        assertThat(page.cards().get(0).reason()).isEqualTo("Because you saved T-" + saved);
    }

    @Test
    void viewedTitleGivesViewedReason() {
        String opened = firstIn(catalogue, COMEDY);
        FeedPage page = service().feed(profile(List.of(), List.of(now(opened, EventType.OPEN))), List.of(), 3);

        assertThat(page.cards().get(0).reason()).isEqualTo("Because you viewed T-" + opened);
    }

    @Test
    void chipsOnlyReasonUsesChipLabel() {
        FeedPage page = service().feed(profile(List.of("thriller"), List.of()), List.of(), 3);

        assertThat(page.cards().get(0).reason()).isEqualTo("Matches your taste: Thriller");
    }

    @Test
    void emptyProfileReturnsPopularMix() {
        FeedPage page = service().feed(TasteProfile.empty(), List.of(), 12);

        assertThat(page.cards()).hasSize(12)
                .allSatisfy(c -> assertThat(c.reason()).isEqualTo("Popular on BingeBoard"));
        assertThat(new HashSet<>(page.cards().stream()
                .map(c -> catalogue.find(c.key()).orElseThrow().bucket()).toList())).hasSizeGreaterThanOrEqualTo(4);
        assertThat(page.cards().get(0).key()).isEqualTo(catalogue.titles().stream()
                .filter(t -> t.rank() == 0).findFirst().orElseThrow().key());
    }

    @Test
    void exhaustedCatalogueReturnsPartialPageAndNoMore() {
        List<String> allButThree = catalogue.titles().stream().map(CatalogueTitle::key).skip(3).toList();
        FeedPage page = service().feed(profile(List.of("comedy"), List.of()), allButThree, 30);

        assertThat(page.cards()).hasSize(3);
        assertThat(page.hasMore()).isFalse();
    }

    @Test
    void hasMoreWhenCandidatesRemain() {
        assertThat(service().feed(profile(List.of("comedy"), List.of()), List.of(), 5).hasMore()).isTrue();
    }

    @Test
    void missingSummaryIsReplacedByNextCandidate() {
        FeedPage normal = service().feed(profile(List.of("comedy"), List.of()), List.of(), 10);
        String dropped = normal.cards().get(2).key();
        cards = new StubCards().missing(dropped);

        FeedPage page = service().feed(profile(List.of("comedy"), List.of()), List.of(), 10);

        assertThat(page.cards()).hasSize(10).extracting(FeedCard::key).doesNotContain(dropped);
    }

    @Test
    void tasteSummaryListsTopChipsAndRegions() {
        String saved = firstIn(catalogue, COMEDY);
        FeedPage page = service().feed(profile(List.of("comedy"), List.of(now(saved, EventType.SAVE))), List.of(), 5);

        assertThat(page.taste().likes()).first().isEqualTo("Comedy");
        assertThat(page.taste().likes()).hasSizeLessThanOrEqualTo(3);
        assertThat(page.taste().regions()).containsExactly(catalogue.find(saved).orElseThrow().bucket().label());
    }

    @Test
    void emptyProfileHasEmptyTaste() {
        FeedPage page = service().feed(TasteProfile.empty(), List.of(), 5);
        assertThat(page.taste().likes()).isEmpty();
        assertThat(page.taste().regions()).isEmpty();
    }

    @Test
    void allCardsAreForYouSlotInPhase1() {
        FeedPage page = service().feed(profile(List.of("comedy"), List.of()), List.of(), 10);
        assertThat(page.cards()).allSatisfy(c -> assertThat(c.slot()).isEqualTo(Slot.FOR_YOU));
    }

    @Test
    void allCardsMissingWhileTitlesRemainIsUnavailableNotEmpty() {
        StubCards outage = new StubCards();
        catalogue.titles().forEach(t -> outage.missing(t.key()));
        cards = outage;

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service().feed(profile(List.of("comedy"), List.of()), List.of(), 10))
                .isInstanceOf(TitlesUnavailableException.class);
    }
}
