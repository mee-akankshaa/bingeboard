package dev.akanksha.bingeboard.web;

import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import dev.akanksha.bingeboard.reco.FeedCard;
import dev.akanksha.bingeboard.reco.SimilarService;
import dev.akanksha.bingeboard.tmdb.TitleDetails;
import dev.akanksha.bingeboard.tmdb.TitleDetailsService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

@RestController
@Validated
class TitleController {

    private static final Set<String> TYPES = Set.of("movie", "tv");

    private final TitleDetailsService details;
    private final SimilarService similar;
    private final dev.akanksha.bingeboard.catalogue.Catalogue catalogue;

    TitleController(TitleDetailsService details, SimilarService similar,
            dev.akanksha.bingeboard.catalogue.Catalogue catalogue) {
        this.details = details;
        this.similar = similar;
        this.catalogue = catalogue;
    }

    /** Live details from TMDB, including where to watch in {@code country}. Nothing is stored. */
    @GetMapping("/api/titles/{type}/{id}")
    TitleDetails details(@PathVariable String type, @PathVariable long id,
            @RequestParam(defaultValue = "IN") @Pattern(regexp = "[A-Za-z]{2}") String country) {
        return details.details(check(type, id), id, country.toUpperCase());
    }

    @GetMapping("/api/titles/{type}/{id}/similar")
    List<FeedCard> similar(@PathVariable String type, @PathVariable long id,
            @RequestParam(defaultValue = "20") @Min(1) @Max(60) int size) {
        return similar.similar(check(type, id) + ":" + id, size);
    }

    /** Only catalogue titles are served, so nobody can use this API to fetch (and cache) all of TMDB. */
    private String check(String type, long id) {
        if (!TYPES.contains(type) || catalogue.find(type + ":" + id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Title not found");
        }
        return type;
    }
}
