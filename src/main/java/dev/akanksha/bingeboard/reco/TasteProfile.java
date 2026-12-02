package dev.akanksha.bingeboard.reco;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Everything the browser knows about the visitor. The server keeps none of it.
 *
 * @param chips onboarding chip keys
 * @param events recent actions (the server uses at most the last 200)
 * @param shown how many times each title has been shown in the feed
 * @param country two-letter country code for where-to-watch
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TasteProfile(List<String> chips, List<ProfileEvent> events, Map<String, Integer> shown, String country) {

    public TasteProfile {
        chips = chips == null ? List.of() : chips;
        events = events == null ? List.of() : events;
        shown = shown == null ? Map.of() : shown;
        country = country == null || !country.matches("[A-Za-z]{2}") ? "IN" : country.toUpperCase();
    }

    public static TasteProfile empty() {
        return new TasteProfile(List.of(), List.of(), Map.of(), "IN");
    }
}
