package dev.akanksha.bingeboard.tmdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class TitleDetailsServiceTest {

    @Test
    void secondCallWithinTtlHitsCache() {
        TmdbClient client = mock(TmdbClient.class);
        when(client.details("tv", 7001)).thenReturn(TmdbMapperTest.fixture("tv-details.json"));
        TitleDetailsService service = new TitleDetailsService(client);

        service.details("tv", 7001, "IN");
        TitleDetails second = service.details("tv", 7001, "IN");

        assertThat(second.title()).isEqualTo("Village Diaries");
        verify(client, times(1)).details("tv", 7001);
    }

    @Test
    void differentCountrySameTitleReusesCachedJson() {
        TmdbClient client = mock(TmdbClient.class);
        when(client.details("movie", 9001)).thenReturn(TmdbMapperTest.fixture("movie-details.json"));
        TitleDetailsService service = new TitleDetailsService(client);

        TitleDetails in = service.details("movie", 9001, "IN");
        TitleDetails us = service.details("movie", 9001, "US");

        assertThat(in.providers().stream()).isNotEmpty();
        assertThat(us.providers().stream()).isEmpty();
        verify(client, times(1)).details("movie", 9001);
    }

    @Test
    void summaryServiceCachesNotFound() {
        TmdbClient client = mock(TmdbClient.class);
        when(client.summary("movie", 1)).thenThrow(new TitleNotFoundException("movie:1"));
        when(client.summary("tv", 7001)).thenReturn(TmdbMapperTest.fixture("tv-details.json"));
        TitleSummaryService service = new TitleSummaryService(client);

        assertThat(service.cards(java.util.List.of("movie:1", "tv:7001")))
                .containsExactly(java.util.Optional.empty(), java.util.Optional.of(
                        new TitleCard(7001, "tv", "Village Diaries", 2020, "https://image.tmdb.org/t/p/w342/t.jpg")));
        service.card("movie:1");
        verify(client, times(1)).summary("movie", 1);
    }

    @Test
    void cachedJsonIsTrimmedButMapsTheSame() {
        tools.jackson.databind.JsonNode raw = TmdbMapperTest.fixture("movie-details.json");
        ((tools.jackson.databind.node.ObjectNode) raw.path("credits")).putArray("crew").addObject().put("name", "X");
        tools.jackson.databind.JsonNode trimmed = TmdbMapper.trim(raw);

        assertThat(trimmed.path("credits").path("cast").size()).isEqualTo(8);
        assertThat(trimmed.path("credits").has("crew")).isFalse();
        assertThat(TmdbMapper.details("movie", trimmed, "IN")).isEqualTo(TmdbMapper.details("movie", raw, "IN"));
    }
}
