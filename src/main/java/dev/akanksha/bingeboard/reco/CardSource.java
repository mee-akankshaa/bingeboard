package dev.akanksha.bingeboard.reco;

import java.util.List;
import java.util.Optional;

import dev.akanksha.bingeboard.tmdb.TitleCard;

/** Where card data comes from (live TMDB in the app, a stub in tests). Results line up with the keys. */
public interface CardSource {

    List<Optional<TitleCard>> cards(List<String> keys);
}
