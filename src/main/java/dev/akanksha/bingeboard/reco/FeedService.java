package dev.akanksha.bingeboard.reco;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import dev.akanksha.bingeboard.catalogue.Bucket;
import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.catalogue.Chip;
import dev.akanksha.bingeboard.catalogue.ChipKind;
import dev.akanksha.bingeboard.catalogue.VectorMath;

/**
 * The "For you" feed. Scores every catalogue title against the visitor's taste:
 * <pre>score = cos(t, positive) − 0.5·max(0, cos(t, negative)) − 0.05·max(0, shown − 2)</pre>
 * then diversifies the top 200 with MMR (λ 0.7) and fills the page with live cards.
 */
@Service
public class FeedService {

    static final int TOP = 200;
    static final int SPARES = 10;
    static final double LAMBDA = 0.7;
    static final String POPULAR = "Popular on BingeBoard";

    private final Catalogue catalogue;
    private final TasteVectorBuilder tasteBuilder;
    private final CardSource cards;
    private final Clock clock;

    public FeedService(Catalogue catalogue, TasteVectorBuilder tasteBuilder, CardSource cards, Clock clock) {
        this.catalogue = catalogue;
        this.tasteBuilder = tasteBuilder;
        this.cards = cards;
        this.clock = clock;
    }

    public FeedPage feed(TasteProfile profile, List<String> exclude, int size) {
        TasteVector taste = tasteBuilder.build(profile, clock.instant());
        Set<String> skip = new HashSet<>(taste.seen());
        skip.addAll(exclude == null ? List.of() : exclude);
        List<CatalogueTitle> eligible = catalogue.titles().stream().filter(t -> !skip.contains(t.key())).toList();

        List<CatalogueTitle> ranked;
        if (taste.positive() == null) {
            ranked = popular(eligible).stream().limit(size + SPARES).toList();
        }
        else {
            List<Mmr.Scored> scored = eligible.stream()
                    .map(t -> new Mmr.Scored(t, score(t, taste, profile.shown())))
                    .sorted(Comparator.comparingDouble(Mmr.Scored::score).reversed())
                    .limit(TOP)
                    .toList();
            ranked = Mmr.select(scored, size + SPARES, LAMBDA).stream().map(Mmr.Scored::t).toList();
        }

        Map<String, String> anchorTitles = new java.util.HashMap<>();
        List<FeedCard> page = Cards.fill(cards, ranked, size,
                (t, card) -> new FeedCard(card, t.key(), Slot.FOR_YOU, reason(t, taste, anchorTitles)));
        if (page.isEmpty() && !ranked.isEmpty()) {
            throw new TitlesUnavailableException();
        }
        int examined = page.isEmpty() ? ranked.size() : ranked.indexOf(catalogue.find(page.getLast().key()).orElseThrow()) + 1;
        boolean hasMore = eligible.size() > examined;
        return new FeedPage(page, hasMore, summary(taste));
    }

    private static double score(CatalogueTitle t, TasteVector taste, Map<String, Integer> shown) {
        double s = VectorMath.cosine(t.vector(), taste.positive());
        if (taste.negative() != null) {
            s -= 0.5 * Math.max(0, VectorMath.cosine(t.vector(), taste.negative()));
        }
        Integer times = shown.get(t.key());
        if (times != null) {
            s -= 0.05 * Math.max(0, times - 2);
        }
        return s;
    }

    /** Round-robin across buckets by rank, so a newcomer sees the whole catalogue's range. */
    private static List<CatalogueTitle> popular(List<CatalogueTitle> eligible) {
        Map<Bucket, List<CatalogueTitle>> byBucket = new EnumMap<>(Bucket.class);
        for (CatalogueTitle t : eligible) {
            byBucket.computeIfAbsent(t.bucket(), b -> new ArrayList<>()).add(t);
        }
        byBucket.values().forEach(l -> l.sort(Comparator.comparingInt(CatalogueTitle::rank)));
        List<CatalogueTitle> out = new ArrayList<>();
        for (int i = 0; out.size() < eligible.size(); i++) {
            for (List<CatalogueTitle> l : byBucket.values()) {
                if (i < l.size()) {
                    out.add(l.get(i));
                }
            }
        }
        return out;
    }

    private String reason(CatalogueTitle t, TasteVector taste, Map<String, String> anchorTitles) {
        if (!taste.titleWeights().isEmpty()) {
            String anchor = taste.titleWeights().keySet().stream()
                    .max(Comparator.comparingDouble((String k) -> VectorMath.cosine(t.vector(), vector(k)))
                            .thenComparing(Comparator.naturalOrder()))
                    .orElseThrow();
            String name = anchorTitles.computeIfAbsent(anchor, k -> Cards.titleOf(cards, k).orElse(""));
            if (!name.isEmpty()) {
                EventType type = taste.strongest().get(anchor);
                boolean saved = type == EventType.SAVE || type == EventType.PICK;
                return (saved ? "Because you saved " : "Because you viewed ") + name;
            }
        }
        Optional<Chip> chip = taste.chips().stream()
                .map(k -> catalogue.chip(k).orElseThrow())
                .filter(c -> chipVector(c) != null)
                .max(Comparator.comparingDouble(c -> VectorMath.cosine(t.vector(), chipVector(c))));
        if (chip.isPresent()) {
            return "Matches your taste: " + chip.get().label();
        }
        return taste.positive() == null ? POPULAR : "Picked for you";
    }

    private TasteSummary summary(TasteVector taste) {
        if (taste.positive() == null) {
            return TasteSummary.empty();
        }
        List<String> likes = catalogue.chips().stream()
                .filter(c -> c.kind() == ChipKind.GENRE || c.kind() == ChipKind.MOOD)
                .filter(c -> c.vector() != null)
                .map(c -> Map.entry(c.label(), VectorMath.cosine(c.vector(), taste.positive())))
                .filter(e -> e.getValue() > 0)
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(3)
                .map(Map.Entry::getKey)
                .toList();
        Map<Bucket, Double> share = new EnumMap<>(Bucket.class);
        taste.titleWeights().forEach((k, w) -> share.merge(catalogue.find(k).orElseThrow().bucket(), w, Double::sum));
        List<String> regions = share.entrySet().stream()
                .sorted(Map.Entry.<Bucket, Double>comparingByValue().reversed())
                .limit(2)
                .map(e -> e.getKey().label())
                .toList();
        return new TasteSummary(likes, regions);
    }

    private float[] chipVector(Chip c) {
        return c.kind() == ChipKind.BUCKET ? catalogue.bucketCentroid(c.bucket()) : c.vector();
    }

    private float[] vector(String key) {
        return catalogue.find(key).orElseThrow().vector();
    }
}
