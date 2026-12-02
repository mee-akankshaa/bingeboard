package dev.akanksha.bingeboard.reco;

import java.util.List;

/**
 * What the "Your taste" panel shows.
 *
 * @param likes up to 3 genre/mood labels closest to the visitor's taste
 * @param regions up to 2 catalogue sections the visitor engages with most
 */
public record TasteSummary(List<String> likes, List<String> regions) {

    public static TasteSummary empty() {
        return new TasteSummary(List.of(), List.of());
    }
}
