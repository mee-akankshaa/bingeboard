package dev.akanksha.bingeboard.catalogue.build;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class EmbeddingTextTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode node(String json) {
        return JSON.readTree(json);
    }

    @Test
    void includesTitleYearTypeGenresKeywordsAndStory() {
        JsonNode details = node("""
                {"name":"Village Diaries","first_air_date":"2020-04-03","genres":[{"name":"Comedy"},{"name":"Drama"}],
                 "original_language":"hi","origin_country":["IN"],"overview":"An engineer takes a village job."}""");
        JsonNode keywords = node("""
                {"results":[{"name":"village"},{"name":"bureaucracy"}]}""");

        String text = EmbeddingText.of(details, keywords, "tv");

        assertThat(text).isEqualTo("Village Diaries (2020). TV series. Genres: Comedy, Drama. Language: hi. "
                + "Country: IN. Keywords: village, bureaucracy. Story: An engineer takes a village job.");
    }

    @Test
    void readsMovieKeywordsUnderKeywordsField() {
        JsonNode details = node("""
                {"title":"Harbour","release_date":"2019-05-03","genres":[],"original_language":"en","overview":"x"}""");
        JsonNode keywords = node("""
                {"keywords":[{"name":"smuggling"}]}""");

        assertThat(EmbeddingText.of(details, keywords, "movie"))
                .startsWith("Harbour (2019). Movie.")
                .contains("Keywords: smuggling.");
    }

    @Test
    void capsAt1500Chars() {
        JsonNode details = node("{\"title\":\"Long\",\"overview\":\"" + "a".repeat(5000) + "\"}");
        assertThat(EmbeddingText.of(details, node("{}"), "movie")).hasSize(1500);
    }

    @Test
    void handlesMissingOverviewAndKeywords() {
        JsonNode details = node("{\"title\":\"Bare\"}");
        assertThat(EmbeddingText.of(details, node("{}"), "movie")).isEqualTo("Bare. Movie.");
    }
}
