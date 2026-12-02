package dev.akanksha.bingeboard.reco;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import dev.akanksha.bingeboard.catalogue.Bucket;
import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.catalogue.Chip;
import dev.akanksha.bingeboard.catalogue.ChipKind;
import dev.akanksha.bingeboard.catalogue.VectorMath;
import dev.akanksha.bingeboard.tmdb.TitleCard;

/** The poster grid in onboarding step 2, shaped by the chips picked in step 1. */
@Service
public class OnboardingService {

    public static final int SIZE = 40;
    static final int PER_BUCKET_DEFAULT = 5;
    static final int POPULAR_RANK_LIMIT = 300;

    private final Catalogue catalogue;
    private final CardSource cards;

    public OnboardingService(Catalogue catalogue, CardSource cards) {
        this.catalogue = catalogue;
        this.cards = cards;
    }

    public List<TitleCard> titles(List<String> chipKeys) {
        List<Chip> chips = (chipKeys == null ? List.<String>of() : chipKeys).stream()
                .distinct()
                .flatMap(k -> catalogue.chip(k).stream())
                .toList();
        List<List<CatalogueTitle>> lists = new ArrayList<>();
        if (chips.isEmpty()) {
            for (Bucket b : Bucket.values()) {
                lists.add(byRank(b).stream().limit(PER_BUCKET_DEFAULT).toList());
            }
        }
        else {
            for (Chip c : chips) {
                lists.add(c.kind() == ChipKind.BUCKET ? byRank(c.bucket()) : nearest(c.vector()));
            }
        }
        Set<CatalogueTitle> picked = new LinkedHashSet<>();
        int limit = SIZE + FeedService.SPARES;
        for (int i = 0; picked.size() < limit && lists.stream().anyMatch(l -> l.size() > 0); i++) {
            boolean any = false;
            for (List<CatalogueTitle> l : lists) {
                if (i < l.size() && picked.size() < limit) {
                    picked.add(l.get(i));
                    any = true;
                }
            }
            if (!any) {
                break;
            }
        }
        return Cards.fill(cards, List.copyOf(picked), SIZE, (t, card) -> card);
    }

    private List<CatalogueTitle> byRank(Bucket b) {
        return catalogue.titles().stream().filter(t -> t.bucket() == b)
                .sorted(Comparator.comparingInt(CatalogueTitle::rank)).toList();
    }

    private List<CatalogueTitle> nearest(float[] v) {
        if (v == null) {
            return List.of();
        }
        return catalogue.titles().stream().filter(t -> t.rank() < POPULAR_RANK_LIMIT)
                .sorted(Comparator.comparingDouble((CatalogueTitle t) -> VectorMath.cosine(t.vector(), v)).reversed())
                .toList();
    }
}
