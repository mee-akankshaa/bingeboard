package dev.akanksha.bingeboard.support;

import java.util.ArrayList;
import java.util.List;

import dev.akanksha.bingeboard.catalogue.Bucket;
import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.catalogue.Chip;
import dev.akanksha.bingeboard.catalogue.ChipKind;

/**
 * A tiny 4-dimensional catalogue with four clear clusters:
 * crime [1,0,0,0], comedy [0,1,0,0], romance [0,0,1,0], anime [0,0,0,1].
 * Titles are spread across all buckets so bucket logic can be tested.
 */
public final class TestCatalogue {

    public static final float[] CRIME = {1, 0, 0, 0};
    public static final float[] COMEDY = {0, 1, 0, 0};
    public static final float[] ROMANCE = {0, 0, 1, 0};
    public static final float[] ANIME = {0, 0, 0, 1};

    private TestCatalogue() {
    }

    public static Catalogue small() {
        List<CatalogueTitle> titles = new ArrayList<>();
        float[][] clusters = {CRIME, COMEDY, ROMANCE, ANIME};
        Bucket[] buckets = Bucket.values();
        long id = 100;
        int[] rankInBucket = new int[buckets.length];
        for (int i = 0; i < 24; i++) {
            float[] base = clusters[i % 4];
            float[] v = base.clone();
            // small, distinct offsets so titles in a cluster are near but not identical
            v[(i + 1) % 4] += 0.05f * (1 + i / 4);
            Bucket bucket = buckets[i % buckets.length];
            String type = i % 2 == 0 ? "movie" : "tv";
            titles.add(new CatalogueTitle(id++, type, bucket, rankInBucket[bucket.ordinal()]++, v));
        }
        List<Chip> chips = List.of(
                new Chip("thriller", "Thriller", ChipKind.GENRE, null, CRIME.clone()),
                new Chip("comedy", "Comedy", ChipKind.GENRE, null, COMEDY.clone()),
                new Chip("feel-good", "Feel-good", ChipKind.MOOD, null, new float[] {0, 1, 1, 0}),
                new Chip("kdrama", "K-drama", ChipKind.BUCKET, Bucket.KDRAMA, null));
        return new Catalogue("test-model", 4, titles, chips);
    }

    /** Key of the first title whose vector is closest to the given cluster. */
    public static String firstIn(Catalogue c, float[] cluster) {
        return c.titles().stream()
                .filter(t -> dominant(t.vector()) == dominant(cluster))
                .findFirst().orElseThrow().key();
    }

    public static int dominant(float[] v) {
        int best = 0;
        for (int i = 1; i < v.length; i++) {
            if (v[i] > v[best]) {
                best = i;
            }
        }
        return best;
    }
}
