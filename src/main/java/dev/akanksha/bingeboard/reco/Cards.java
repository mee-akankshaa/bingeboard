package dev.akanksha.bingeboard.reco;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.tmdb.TitleCard;

/** Shared helpers for turning ranked titles into cards. */
final class Cards {

    private Cards() {
    }

    /**
     * Fetches cards for the titles in order and keeps those that exist and have a poster,
     * up to {@code size}.
     */
    static <T> List<T> fill(CardSource source, List<CatalogueTitle> ranked, int size,
            java.util.function.BiFunction<CatalogueTitle, TitleCard, T> make) {
        List<Optional<TitleCard>> fetched = source.cards(ranked.stream().map(CatalogueTitle::key).toList());
        List<T> out = new ArrayList<>();
        for (int i = 0; i < ranked.size() && out.size() < size; i++) {
            Optional<TitleCard> card = fetched.get(i);
            if (card.isPresent() && card.get().posterUrl() != null) {
                out.add(make.apply(ranked.get(i), card.get()));
            }
        }
        return out;
    }

    /** The display title for a key, if TMDB still has it. */
    static Optional<String> titleOf(CardSource source, String key) {
        return source.cards(List.of(key)).get(0).map(TitleCard::title);
    }
}
