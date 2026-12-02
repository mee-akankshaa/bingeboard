package dev.akanksha.bingeboard.reco;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.catalogue.Chip;
import dev.akanksha.bingeboard.catalogue.ChipKind;
import dev.akanksha.bingeboard.catalogue.VectorMath;

/**
 * Turns a visitor's chips and events into a taste vector.
 *
 * <pre>
 * positive = normalise( Σ weight(event) · 0.5^(ageDays/7) · vector(title)  +  seedWeight · seed )
 * seedWeight = 3 / (1 + positiveEvents/5)   (onboarding choices fade as real behaviour builds up)
 * </pre>
 * "Not interested" titles form a separate negative centroid.
 */
@Component
public class TasteVectorBuilder {

    public static final int MAX_EVENTS = 200;
    static final long MAX_AGE_MS = 365L * 86_400_000L;
    static final double HALF_LIFE_DAYS = 7;
    static final double NEGATIVE_WEIGHT = 2.0;
    private static final Map<EventType, Double> WEIGHTS = new EnumMap<>(Map.of(
            EventType.PICK, 3.0, EventType.SAVE, 3.0, EventType.OPEN, 1.0, EventType.DWELL, 1.5));

    private final Catalogue catalogue;

    public TasteVectorBuilder(Catalogue catalogue) {
        this.catalogue = catalogue;
    }

    public TasteVector build(TasteProfile profile, Instant now) {
        List<ProfileEvent> events = sanitise(profile.events(), now);
        List<String> chips = profile.chips().stream().filter(c -> catalogue.chip(c).isPresent()).distinct().toList();

        // UNSAVE cancels earlier SAVEs of the same title.
        Map<String, Long> unsavedAt = new HashMap<>();
        for (ProfileEvent e : events) {
            if (e.type() == EventType.UNSAVE) {
                unsavedAt.merge(e.key(), e.at(), Math::max);
            }
        }

        Map<String, Double> weights = new HashMap<>();
        Map<String, EventType> strongest = new HashMap<>();
        List<float[]> negatives = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int positiveEvents = 0;
        for (ProfileEvent e : events) {
            seen.add(e.key());
            if (e.type() == EventType.NOT_INTERESTED) {
                negatives.add(VectorMath.normalise(vector(e.key())));
                continue;
            }
            Double w = WEIGHTS.get(e.type());
            if (w == null) {
                continue;
            }
            if (e.type() == EventType.SAVE && e.at() <= unsavedAt.getOrDefault(e.key(), Long.MIN_VALUE)) {
                continue;
            }
            double ageDays = (now.toEpochMilli() - e.at()) / 86_400_000.0;
            weights.merge(e.key(), w * Math.pow(0.5, ageDays / HALF_LIFE_DAYS), Double::sum);
            strongest.merge(e.key(), e.type(), TasteVectorBuilder::stronger);
            positiveEvents++;
        }

        List<float[]> vectors = new ArrayList<>();
        List<Double> ws = new ArrayList<>();
        weights.forEach((key, w) -> {
            vectors.add(VectorMath.normalise(vector(key)));
            ws.add(w);
        });
        float[] seed = seed(chips);
        if (seed != null) {
            vectors.add(seed);
            ws.add(3.0 / (1 + positiveEvents / 5.0));
        }
        float[] positive = vectors.isEmpty() ? null : VectorMath.normalise(VectorMath.weightedSum(vectors, ws));
        float[] negative = negatives.isEmpty() ? null : VectorMath.normalise(VectorMath.mean(negatives));
        return new TasteVector(positive, negative, Map.copyOf(weights), Map.copyOf(strongest), Set.copyOf(seen), chips,
                events.size());
    }

    /** Drops unknown titles and event types, clamps future times to now, keeps the latest 200. */
    private List<ProfileEvent> sanitise(List<ProfileEvent> raw, Instant now) {
        long nowMs = now.toEpochMilli();
        List<ProfileEvent> valid = raw.stream()
                .filter(e -> e != null && e.type() != null && e.key() != null && e.at() != null
                        && catalogue.find(e.key()).isPresent())
                .map(e -> new ProfileEvent(e.key(), e.type(), Math.max(nowMs - MAX_AGE_MS, Math.min(nowMs, e.at()))))
                .sorted(Comparator.comparingLong(ProfileEvent::at))
                .toList();
        return valid.subList(Math.max(0, valid.size() - MAX_EVENTS), valid.size());
    }

    /** Mean of the chosen genre/mood phrases and bucket centroids, normalised. */
    private float[] seed(List<String> chipKeys) {
        List<float[]> parts = new ArrayList<>();
        for (String key : chipKeys) {
            Chip chip = catalogue.chip(key).orElseThrow();
            float[] v = chip.kind() == ChipKind.BUCKET ? catalogue.bucketCentroid(chip.bucket()) : chip.vector();
            if (v != null) {
                parts.add(VectorMath.normalise(v));
            }
        }
        return parts.isEmpty() ? null : VectorMath.normalise(VectorMath.mean(parts));
    }

    private float[] vector(String key) {
        return catalogue.find(key).map(CatalogueTitle::vector).orElseThrow();
    }

    private static EventType stronger(EventType a, EventType b) {
        return rank(a) >= rank(b) ? a : b;
    }

    private static int rank(EventType t) {
        return switch (t) {
            case SAVE, PICK -> 2;
            case DWELL -> 1;
            default -> 0;
        };
    }
}
