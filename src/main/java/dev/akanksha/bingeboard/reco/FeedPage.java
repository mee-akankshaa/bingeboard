package dev.akanksha.bingeboard.reco;

import java.util.List;

public record FeedPage(List<FeedCard> cards, boolean hasMore, TasteSummary taste) {
}
