package dev.akanksha.bingeboard.catalogue.build;

import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.akanksha.bingeboard.catalogue.Bucket;

/** The TMDB discover queries that fill each bucket, most popular first. */
public final class BucketQuery {

    /** Indian languages, kept out of GLOBAL_MOVIES so they land in INDIAN_MOVIES. */
    static final Set<String> INDIAN_LANGUAGES = Set.of("hi", "ta", "te", "ml", "kn", "bn", "mr");

    /**
     * @param excludeLanguages results whose original_language is in this set are skipped
     */
    public record Query(String type, Map<String, String> params, Set<String> excludeLanguages) {
    }

    private BucketQuery() {
    }

    public static List<Query> forBucket(Bucket bucket) {
        return switch (bucket) {
            case GLOBAL_MOVIES -> List.of(q("movie", 200, Map.of(), INDIAN_LANGUAGES));
            case INDIAN_MOVIES -> List.of(q("movie", 50, Map.of("with_original_language", "hi|ta|te|ml|kn|bn|mr"), Set.of()));
            case INDIAN_SERIES -> List.of(q("tv", 20, Map.of("with_origin_country", "IN"), Set.of()));
            case SITCOMS -> List.of(q("tv", 50, Map.of("with_genres", "35", "with_original_language", "en"), Set.of()));
            case KDRAMA -> List.of(q("tv", 20, Map.of("with_original_language", "ko", "without_genres", "16"), Set.of()));
            case ANIME -> List.of(
                    q("tv", 50, Map.of("with_genres", "16", "with_original_language", "ja"), Set.of()),
                    q("movie", 50, Map.of("with_genres", "16", "with_original_language", "ja"), Set.of()));
            case ASIAN_DRAMA -> List.of(q("tv", 20, Map.of("with_original_language", "ja|zh|th", "without_genres", "16"), Set.of()));
            case GLOBAL_SERIES -> List.of(q("tv", 100, Map.of(), Set.of()));
        };
    }

    private static Query q(String type, int minVotes, Map<String, String> filters, Set<String> exclude) {
        Map<String, String> params = new java.util.HashMap<>(filters);
        params.put("sort_by", "popularity.desc");
        params.put("vote_count.gte", Integer.toString(minVotes));
        params.put("include_adult", "false");
        return new Query(type, Map.copyOf(params), exclude);
    }
}
