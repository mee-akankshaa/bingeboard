package dev.akanksha.bingeboard.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.tmdb.TitleSummaryService;

@RestController
class InfoController {

    record Info(int titles, int chips, String model, int dimensions, int summariesCached) {
    }

    private final Catalogue catalogue;
    private final TitleSummaryService summaries;

    InfoController(Catalogue catalogue, TitleSummaryService summaries) {
        this.catalogue = catalogue;
        this.summaries = summaries;
    }

    @GetMapping("/api/info")
    Info info() {
        return new Info(catalogue.titles().size(), catalogue.chips().size(), catalogue.model(),
                catalogue.dimensions(), summaries.cachedCount());
    }
}
