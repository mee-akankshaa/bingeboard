package dev.akanksha.bingeboard.reco;

import dev.akanksha.bingeboard.tmdb.TitleCard;

/** One card in the feed, with the reason it was picked. */
public record FeedCard(TitleCard title, String key, Slot slot, String reason) {
}
