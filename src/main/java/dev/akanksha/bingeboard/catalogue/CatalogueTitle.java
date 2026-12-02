package dev.akanksha.bingeboard.catalogue;

/**
 * One title in the catalogue. Only the TMDB id, media type, our own bucket and rank,
 * and the embedding vector are kept; names, posters and text are fetched live.
 *
 * @param type "movie" or "tv"
 * @param rank position within its bucket by popularity when the catalogue was built (0 = most popular)
 */
public record CatalogueTitle(long id, String type, Bucket bucket, int rank, float[] vector) {

    public String key() {
        return type + ":" + id;
    }
}
