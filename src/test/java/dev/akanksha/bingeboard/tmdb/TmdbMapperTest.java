package dev.akanksha.bingeboard.tmdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class TmdbMapperTest {

    static JsonNode fixture(String name) {
        try (InputStream in = TmdbMapperTest.class.getResourceAsStream("/tmdb/" + name)) {
            return new ObjectMapper().readTree(in);
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void mapsMovieCardAndDetails() {
        JsonNode json = fixture("movie-details.json");

        TitleCard card = TmdbMapper.card("movie", json);
        assertThat(card).isEqualTo(new TitleCard(9001, "movie", "The Quiet Harbour", 2019,
                "https://image.tmdb.org/t/p/w342/p1.jpg"));

        TitleDetails d = TmdbMapper.details("movie", json, "IN");
        assertThat(d.title()).isEqualTo("The Quiet Harbour");
        assertThat(d.year()).isEqualTo(2019);
        assertThat(d.runtimeMinutes()).isEqualTo(118);
        assertThat(d.genres()).containsExactly("Drama", "Thriller");
        assertThat(d.cast()).hasSize(8).startsWith("Actor 0");
        assertThat(d.seasons()).isNull();
        assertThat(d.country()).isEqualTo("IN");
        assertThat(d.providers().stream()).containsExactly(
                new TitleDetails.Provider("Netflix", "https://image.tmdb.org/t/p/w92/n.jpg"));
        assertThat(d.providers().rent()).extracting(TitleDetails.Provider::name).containsExactly("Apple TV");
        assertThat(d.providers().link()).contains("locale=IN");
    }

    @Test
    void mapsSeriesSeasonsEpisodesAndNextEpisode() {
        TitleDetails d = TmdbMapper.details("tv", fixture("tv-details.json"), "IN");

        assertThat(d.title()).isEqualTo("Village Diaries");
        assertThat(d.year()).isEqualTo(2020);
        assertThat(d.seasons()).isEqualTo(3);
        assertThat(d.episodes()).isEqualTo(24);
        assertThat(d.runtimeMinutes()).isEqualTo(35);
        assertThat(d.status()).isEqualTo("Returning Series");
        assertThat(d.nextEpisodeDate()).isEqualTo("2027-01-15");
        assertThat(d.seasonList()).extracting(TitleDetails.Season::name)
                .containsExactly("Season 1", "Season 2", "Season 3");
        assertThat(d.seasonList().get(1)).isEqualTo(new TitleDetails.Season("Season 2", 2022, 8,
                "https://image.tmdb.org/t/p/w185/s2.jpg"));
        assertThat(d.cast()).containsExactly("Lead A", "Lead B");
        assertThat(d.providers().free()).extracting(TitleDetails.Provider::name).containsExactly("MX Player");
        assertThat(d.countries()).containsExactly("IN");
        assertThat(d.originalLanguage()).isEqualTo("hi");
    }

    @Test
    void groupsProvidersByCountry() {
        JsonNode json = fixture("movie-details.json");

        TitleDetails us = TmdbMapper.details("movie", json, "US");
        assertThat(us.providers().stream()).isEmpty();
        assertThat(us.providers().buy()).extracting(TitleDetails.Provider::name).containsExactly("Google Play Movies");
        assertThat(us.country()).isEqualTo("US");
    }

    @Test
    void mapsMissingProvidersAndNullRuntime() {
        TitleDetails d = TmdbMapper.details("tv", fixture("tv-no-providers.json"), "IN");

        assertThat(d.runtimeMinutes()).isNull();
        assertThat(d.year()).isNull();
        assertThat(d.posterUrl()).isNull();
        assertThat(d.nextEpisodeDate()).isNull();
        assertThat(d.providers().stream()).isEmpty();
        assertThat(d.providers().free()).isEmpty();
        assertThat(d.providers().rent()).isEmpty();
        assertThat(d.providers().buy()).isEmpty();
        assertThat(d.providers().link()).isNull();
        assertThat(d.seasonList()).singleElement().extracting(TitleDetails.Season::year).isNull();
        assertThat(d.cast()).isEmpty();
    }

    @Test
    void unsafeImagePathsAndLinksAreDropped() {
        tools.jackson.databind.node.ObjectNode j = (tools.jackson.databind.node.ObjectNode) fixture("movie-details.json");
        j.put("poster_path", "/x.jpg') ;background:url(javascript:alert(1)");
        j.put("backdrop_path", "/ok_b-1.jpg");
        ((tools.jackson.databind.node.ObjectNode) j.path("watch/providers").path("results").path("IN"))
                .put("link", "javascript:alert(1)");

        TitleDetails d = TmdbMapper.details("movie", j, "IN");

        assertThat(d.posterUrl()).isNull();
        assertThat(d.backdropUrl()).isEqualTo("https://image.tmdb.org/t/p/w780/ok_b-1.jpg");
        assertThat(d.providers().link()).isNull();
        assertThat(TmdbMapper.card("movie", j).posterUrl()).isNull();
    }
}
