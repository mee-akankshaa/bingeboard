package dev.akanksha.bingeboard.web;

import java.util.Arrays;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.ChipKind;
import dev.akanksha.bingeboard.reco.OnboardingService;
import dev.akanksha.bingeboard.tmdb.TitleCard;

@RestController
class OnboardingController {

    record ChipView(String key, String label, ChipKind kind) {
    }

    private final Catalogue catalogue;
    private final OnboardingService onboarding;

    OnboardingController(Catalogue catalogue, OnboardingService onboarding) {
        this.catalogue = catalogue;
        this.onboarding = onboarding;
    }

    @GetMapping("/api/onboarding/chips")
    List<ChipView> chips() {
        return catalogue.chips().stream().map(c -> new ChipView(c.key(), c.label(), c.kind())).toList();
    }

    @GetMapping("/api/onboarding/titles")
    List<TitleCard> titles(@RequestParam(defaultValue = "") String chips) {
        List<String> keys = Arrays.stream(chips.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .limit(30).toList();
        return onboarding.titles(keys);
    }
}
