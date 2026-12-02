package dev.akanksha.bingeboard.reco;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.akanksha.bingeboard.catalogue.Bucket;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;

class MmrTest {

    private static CatalogueTitle t(long id, float... v) {
        return new CatalogueTitle(id, "movie", Bucket.GLOBAL_MOVIES, (int) id, v);
    }

    // Two tight clusters: A = {1,2,3}, B = {4,5}. Pure relevance takes 1,2 first; MMR alternates.
    private final List<Mmr.Scored> candidates = List.of(
            new Mmr.Scored(t(1, 1, 0.01f), 0.90),
            new Mmr.Scored(t(2, 1, 0.02f), 0.89),
            new Mmr.Scored(t(3, 1, 0.03f), 0.82),
            new Mmr.Scored(t(4, 0.01f, 1), 0.86),
            new Mmr.Scored(t(5, 0.02f, 1), 0.85));

    @Test
    void lambdaOneIsPureRelevance() {
        assertThat(Mmr.select(candidates, 4, 1.0)).extracting(s -> s.t().id()).containsExactly(1L, 2L, 4L, 5L);
    }

    @Test
    void lowerLambdaSpreadsClusters() {
        assertThat(Mmr.select(candidates, 4, 0.7)).extracting(s -> s.t().id()).containsExactly(1L, 4L, 2L, 5L);
    }

    @Test
    void returnsAllWhenFewerThanK() {
        assertThat(Mmr.select(candidates.subList(0, 2), 10, 0.7)).hasSize(2);
    }

    @Test
    void nonFiniteScoresDoNotCrash() {
        List<Mmr.Scored> bad = List.of(new Mmr.Scored(t(1, 1, 0), Double.NaN), new Mmr.Scored(t(2, 0, 1), 0.5));
        assertThat(Mmr.select(bad, 2, 0.7)).extracting(s -> s.t().id()).containsExactly(2L, 1L);
    }
}
