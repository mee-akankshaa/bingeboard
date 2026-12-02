package dev.akanksha.bingeboard.catalogue.build;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import tools.jackson.databind.JsonNode;

/**
 * The text a title is embedded from. Only used while building the catalogue;
 * the text itself is never written to the catalogue file.
 */
public final class EmbeddingText {

    static final int MAX_LENGTH = 1_500;
    private static final int MAX_KEYWORDS = 10;

    private EmbeddingText() {
    }

    public static String of(JsonNode details, JsonNode keywords, String type) {
        List<String> parts = new ArrayList<>();
        String title = text(details.path("title"));
        if (title == null) {
            title = text(details.path("name"));
        }
        String date = text(details.path("release_date"));
        if (date == null) {
            date = text(details.path("first_air_date"));
        }
        String year = date != null && date.length() >= 4 ? " (" + date.substring(0, 4) + ")" : "";
        parts.add((title == null ? "Untitled" : title) + year + ".");
        parts.add("tv".equals(type) ? "TV series." : "Movie.");
        add(parts, "Genres", names(details.path("genres"), Integer.MAX_VALUE));
        String lang = text(details.path("original_language"));
        if (lang != null) {
            parts.add("Language: " + lang + ".");
        }
        add(parts, "Country", countries(details));
        JsonNode kw = keywords.has("results") ? keywords.path("results") : keywords.path("keywords");
        add(parts, "Keywords", names(kw, MAX_KEYWORDS));
        String overview = text(details.path("overview"));
        if (overview != null) {
            parts.add("Story: " + overview);
        }
        String joined = String.join(" ", parts);
        return joined.length() > MAX_LENGTH ? joined.substring(0, MAX_LENGTH) : joined;
    }

    private static void add(List<String> parts, String label, List<String> values) {
        if (!values.isEmpty()) {
            parts.add(label + ": " + String.join(", ", values) + ".");
        }
    }

    private static List<String> countries(JsonNode d) {
        Set<String> out = new LinkedHashSet<>();
        d.path("origin_country").forEach(c -> out.add(c.asString()));
        d.path("production_countries").forEach(c -> {
            String code = text(c.path("iso_3166_1"));
            if (code != null) {
                out.add(code);
            }
        });
        return List.copyOf(out);
    }

    private static List<String> names(JsonNode arr, int limit) {
        List<String> out = new ArrayList<>();
        for (JsonNode n : arr) {
            String name = text(n.path("name"));
            if (name != null && out.size() < limit) {
                out.add(name);
            }
        }
        return out;
    }

    private static String text(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) {
            return null;
        }
        String s = n.asString();
        return s == null || s.isBlank() ? null : s.trim();
    }
}
