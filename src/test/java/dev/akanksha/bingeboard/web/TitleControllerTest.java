package dev.akanksha.bingeboard.web;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.HttpServerErrorException;

import dev.akanksha.bingeboard.reco.SimilarService;
import dev.akanksha.bingeboard.tmdb.TitleDetails;
import dev.akanksha.bingeboard.tmdb.TitleDetailsService;
import dev.akanksha.bingeboard.tmdb.TitleNotFoundException;

@WebMvcTest(TitleController.class)
@Import({WebTestConfig.class, ApiExceptionHandler.class})
class TitleControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    TitleDetailsService details;

    @MockitoBean
    SimilarService similar;

    private static TitleDetails sample(String country) {
        return new TitleDetails(7001, "tv", "Village Diaries", 2020, null, null, "story", List.of("Comedy"), 8.9, 35,
                "Returning Series", null, 3, 24, List.of(), List.of(), "hi", List.of("IN"),
                new TitleDetails.Providers(null, List.of(), List.of(), List.of(), List.of()), country);
    }

    @Test
    void detailsDefaultsCountryToIN() throws Exception {
        when(details.details("tv", 101, "IN")).thenReturn(sample("IN"));
        mvc.perform(get("/api/titles/tv/101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Village Diaries"))
                .andExpect(jsonPath("$.country").value("IN"));
        verify(details).details("tv", 101, "IN");
    }

    @Test
    void detailsUsesRequestedCountryUppercased() throws Exception {
        when(details.details("tv", 101, "US")).thenReturn(sample("US"));
        mvc.perform(get("/api/titles/tv/101").param("country", "us")).andExpect(status().isOk());
    }

    @Test
    void badCountryIs400() throws Exception {
        mvc.perform(get("/api/titles/tv/101").param("country", "INDIA")).andExpect(status().isBadRequest());
        verifyNoInteractions(details);
    }

    @Test
    void detailsTmdbFailureIs502WithSafeMessage() throws Exception {
        when(details.details(anyString(), anyLong(), anyString()))
                .thenThrow(HttpServerErrorException.create(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                        "secret upstream body api_key=abc", null, null, null));
        mvc.perform(get("/api/titles/movie/100"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("Details unavailable, try again"))
                .andExpect(content().string(not(containsString("api_key"))));
    }

    @Test
    void unknownTypeIs404() throws Exception {
        mvc.perform(get("/api/titles/person/1")).andExpect(status().isNotFound());
        verifyNoInteractions(details);
    }

    @Test
    void unknownIdIs404() throws Exception {
        when(details.details(eq("movie"), eq(100L), anyString())).thenThrow(new TitleNotFoundException("movie:100"));
        mvc.perform(get("/api/titles/movie/100")).andExpect(status().isNotFound());
    }

    @Test
    void similarReturnsCards() throws Exception {
        when(similar.similar("tv:101", 20)).thenReturn(List.of());
        mvc.perform(get("/api/titles/tv/101/similar")).andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        verify(similar).similar("tv:101", 20);
    }

    @Test
    void titleNotInCatalogueIs404WithoutCallingTmdb() throws Exception {
        mvc.perform(get("/api/titles/tv/7001")).andExpect(status().isNotFound());
        mvc.perform(get("/api/titles/movie/101")).andExpect(status().isNotFound()); // 101 is tv in the catalogue
        verifyNoInteractions(details);
    }
}
