package dev.akanksha.bingeboard.tmdb;

import java.util.List;

/** Full details for the details view, including where to watch in one country. */
public record TitleDetails(
        long id,
        String type,
        String title,
        Integer year,
        String posterUrl,
        String backdropUrl,
        String overview,
        List<String> genres,
        Double rating,
        Integer runtimeMinutes,
        String status,
        String nextEpisodeDate,
        Integer seasons,
        Integer episodes,
        List<Season> seasonList,
        List<String> cast,
        String originalLanguage,
        List<String> countries,
        Providers providers,
        String country) {

    public record Season(String name, Integer year, Integer episodes, String posterUrl) {
    }

    /** Watch providers for one country (data from JustWatch, via TMDB). */
    public record Providers(String link, List<Provider> stream, List<Provider> free, List<Provider> rent,
            List<Provider> buy) {
    }

    public record Provider(String name, String logoUrl) {
    }
}
