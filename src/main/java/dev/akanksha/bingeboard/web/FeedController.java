package dev.akanksha.bingeboard.web;

import java.util.List;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import dev.akanksha.bingeboard.reco.FeedPage;
import dev.akanksha.bingeboard.reco.FeedService;
import dev.akanksha.bingeboard.reco.TasteProfile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

@RestController
class FeedController {

    static final int DEFAULT_SIZE = 30;

    /** The browser sends its whole profile with each request; the server stores nothing. */
    record FeedRequest(@Valid TasteProfile profile, @Size(max = 5_000) List<String> exclude,
            @Min(1) @Max(60) Integer size) {
    }

    private final FeedService feed;

    FeedController(FeedService feed) {
        this.feed = feed;
    }

    @PostMapping("/api/feed")
    FeedPage feed(@Valid @RequestBody FeedRequest request) {
        TasteProfile profile = request.profile() == null ? TasteProfile.empty() : request.profile();
        List<String> exclude = request.exclude() == null ? List.of() : request.exclude();
        int size = request.size() == null ? DEFAULT_SIZE : request.size();
        return feed.feed(profile, exclude, size);
    }
}
