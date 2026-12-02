package dev.akanksha.bingeboard.catalogue;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The in-memory catalogue: title vectors and onboarding chips. Immutable. */
public final class Catalogue {

    private static final int CENTROID_SIZE = 50;

    private final String model;
    private final int dimensions;
    private final List<CatalogueTitle> titles;
    private final List<Chip> chips;
    private final Map<String, CatalogueTitle> byKey;
    private final Map<String, Chip> chipsByKey;
    private final Map<Bucket, float[]> centroids = new EnumMap<>(Bucket.class);

    public Catalogue(String model, int dimensions, List<CatalogueTitle> titles, List<Chip> chips) {
        this.model = model;
        this.dimensions = dimensions;
        this.titles = List.copyOf(titles);
        this.chips = List.copyOf(chips);
        this.byKey = this.titles.stream().collect(Collectors.toMap(
                CatalogueTitle::key, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        this.chipsByKey = this.chips.stream().collect(Collectors.toMap(
                Chip::key, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    public String model() {
        return model;
    }

    public int dimensions() {
        return dimensions;
    }

    public List<CatalogueTitle> titles() {
        return titles;
    }

    public List<Chip> chips() {
        return chips;
    }

    public Optional<CatalogueTitle> find(String key) {
        return Optional.ofNullable(byKey.get(key));
    }

    public Optional<Chip> chip(String key) {
        return Optional.ofNullable(chipsByKey.get(key));
    }

    /** Mean vector of the most popular titles in a bucket, or null if the bucket is empty. */
    public synchronized float[] bucketCentroid(Bucket bucket) {
        return centroids.computeIfAbsent(bucket, b -> {
            List<float[]> top = titles.stream()
                    .filter(t -> t.bucket() == b)
                    .sorted(Comparator.comparingInt(CatalogueTitle::rank))
                    .limit(CENTROID_SIZE)
                    .map(t -> VectorMath.normalise(t.vector()))
                    .toList();
            return top.isEmpty() ? null : VectorMath.mean(top);
        });
    }
}
