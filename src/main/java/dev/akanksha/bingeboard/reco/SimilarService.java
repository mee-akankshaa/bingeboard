package dev.akanksha.bingeboard.reco;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.catalogue.VectorMath;

/** "More like this": nearest titles by meaning, lightly diversified (MMR λ 0.8). */
@Service
public class SimilarService {

    static final double LAMBDA = 0.8;

    private final Catalogue catalogue;
    private final CardSource cards;

    public SimilarService(Catalogue catalogue, CardSource cards) {
        this.catalogue = catalogue;
        this.cards = cards;
    }

    public List<FeedCard> similar(String key, int size) {
        Optional<CatalogueTitle> self = catalogue.find(key);
        if (self.isEmpty()) {
            return List.of();
        }
        float[] v = self.get().vector();
        List<Mmr.Scored> scored = catalogue.titles().stream()
                .filter(t -> !t.key().equals(key))
                .map(t -> new Mmr.Scored(t, VectorMath.cosine(t.vector(), v)))
                .sorted(Comparator.comparingDouble(Mmr.Scored::score).reversed())
                .limit(FeedService.TOP)
                .toList();
        List<CatalogueTitle> ranked = Mmr.select(scored, size + FeedService.SPARES, LAMBDA).stream()
                .map(Mmr.Scored::t).toList();
        String reason = Cards.titleOf(cards, key).map(n -> "Similar to " + n).orElse("Similar titles");
        return Cards.fill(cards, ranked, size, (t, card) -> new FeedCard(card, t.key(), Slot.FOR_YOU, reason));
    }
}
