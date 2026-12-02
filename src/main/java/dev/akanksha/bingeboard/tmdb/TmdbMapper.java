package dev.akanksha.bingeboard.tmdb;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import tools.jackson.databind.JsonNode;

/** Maps raw TMDB JSON into our records. Tolerates missing or null fields everywhere. */
public final class TmdbMapper {

    private static final String IMG = "https://image.tmdb.org/t/p/";
    private static final int CAST_LIMIT = 8;
    /** TMDB image paths look like "/abc123.jpg"; anything else is dropped so it can't break out of a URL or CSS. */
    private static final java.util.regex.Pattern SAFE_PATH = java.util.regex.Pattern.compile("/[A-Za-z0-9._-]+");

    private TmdbMapper() {
    }

    /**
     * Drops what the details view never reads (crew, cast beyond the top 8) before the response is
     * cached, so a long-running show's huge credits list doesn't sit in memory for hours.
     */
    public static JsonNode trim(JsonNode raw) {
        if (!(raw instanceof tools.jackson.databind.node.ObjectNode obj)) {
            return raw;
        }
        tools.jackson.databind.node.ObjectNode copy = obj.deepCopy();
        for (String field : List.of("credits", "aggregate_credits")) {
            if (copy.get(field) instanceof tools.jackson.databind.node.ObjectNode credits) {
                credits.remove("crew");
                if (credits.get("cast") instanceof tools.jackson.databind.node.ArrayNode cast) {
                    while (cast.size() > CAST_LIMIT) {
                        cast.remove(cast.size() - 1);
                    }
                }
            }
        }
        copy.remove(List.of("production_companies", "networks", "created_by", "spoken_languages", "belongs_to_collection"));
        return copy;
    }

    public static TitleCard card(String type, JsonNode j) {
        return new TitleCard(j.path("id").asLong(), type, title(j), year(j), image("w342", j.path("poster_path")));
    }

    public static TitleDetails details(String type, JsonNode j, String country) {
        boolean tv = "tv".equals(type);
        return new TitleDetails(
                j.path("id").asLong(),
                type,
                title(j),
                year(j),
                image("w342", j.path("poster_path")),
                image("w780", j.path("backdrop_path")),
                text(j.path("overview")),
                names(j.path("genres"), Integer.MAX_VALUE),
                j.hasNonNull("vote_average") ? j.get("vote_average").asDouble() : null,
                runtime(j, tv),
                text(j.path("status")),
                text(j.path("next_episode_to_air").path("air_date")),
                tv && j.hasNonNull("number_of_seasons") ? j.get("number_of_seasons").asInt() : null,
                tv && j.hasNonNull("number_of_episodes") ? j.get("number_of_episodes").asInt() : null,
                tv ? seasons(j.path("seasons")) : List.of(),
                names(tv ? j.path("aggregate_credits").path("cast") : j.path("credits").path("cast"), CAST_LIMIT),
                text(j.path("original_language")),
                countries(j),
                providers(j.path("watch/providers").path("results").path(country)),
                country);
    }

    private static String title(JsonNode j) {
        String t = text(j.path("title"));
        return t != null ? t : text(j.path("name"));
    }

    private static Integer year(JsonNode j) {
        String date = text(j.path("release_date"));
        if (date == null) {
            date = text(j.path("first_air_date"));
        }
        return yearOf(date);
    }

    private static Integer yearOf(String date) {
        if (date == null || date.length() < 4) {
            return null;
        }
        try {
            return Integer.parseInt(date.substring(0, 4));
        }
        catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer runtime(JsonNode j, boolean tv) {
        if (!tv) {
            return j.hasNonNull("runtime") && j.get("runtime").asInt() > 0 ? j.get("runtime").asInt() : null;
        }
        JsonNode runs = j.path("episode_run_time");
        return runs.isArray() && !runs.isEmpty() ? runs.get(0).asInt() : null;
    }

    private static List<TitleDetails.Season> seasons(JsonNode arr) {
        List<TitleDetails.Season> out = new ArrayList<>();
        for (JsonNode s : arr) {
            if (s.path("season_number").asInt(0) == 0) {
                continue; // specials
            }
            out.add(new TitleDetails.Season(
                    text(s.path("name")),
                    yearOf(text(s.path("air_date"))),
                    s.hasNonNull("episode_count") ? s.get("episode_count").asInt() : null,
                    image("w185", s.path("poster_path"))));
        }
        return out;
    }

    private static List<String> countries(JsonNode j) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (JsonNode c : j.path("origin_country")) {
            out.add(c.asString());
        }
        for (JsonNode c : j.path("production_countries")) {
            String code = text(c.path("iso_3166_1"));
            if (code != null) {
                out.add(code);
            }
        }
        return List.copyOf(out);
    }

    private static TitleDetails.Providers providers(JsonNode p) {
        List<TitleDetails.Provider> free = new ArrayList<>(providerList(p.path("free")));
        free.addAll(providerList(p.path("ads")));
        return new TitleDetails.Providers(
                safeLink(text(p.path("link"))),
                providerList(p.path("flatrate")),
                List.copyOf(free),
                providerList(p.path("rent")),
                providerList(p.path("buy")));
    }

    private static List<TitleDetails.Provider> providerList(JsonNode arr) {
        List<TitleDetails.Provider> out = new ArrayList<>();
        for (JsonNode p : arr) {
            String name = text(p.path("provider_name"));
            if (name != null) {
                out.add(new TitleDetails.Provider(name, image("w92", p.path("logo_path"))));
            }
        }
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
        return List.copyOf(out);
    }

    private static String image(String size, JsonNode path) {
        String p = text(path);
        return p == null || !SAFE_PATH.matcher(p).matches() ? null : IMG + size + p;
    }

    private static String safeLink(String link) {
        return link != null && link.startsWith("https://") && !link.contains("'") && !link.contains("\"") ? link : null;
    }

    /** Non-blank text or null. */
    private static String text(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) {
            return null;
        }
        String s = n.asString();
        return s == null || s.isBlank() ? null : s;
    }
}
