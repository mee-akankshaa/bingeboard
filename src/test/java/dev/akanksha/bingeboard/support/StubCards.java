package dev.akanksha.bingeboard.support;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import dev.akanksha.bingeboard.reco.CardSource;
import dev.akanksha.bingeboard.tmdb.TitleCard;

/** Card source that names each card after its key; chosen keys can be made missing. */
public final class StubCards implements CardSource {

    private final Set<String> missing = new HashSet<>();
    public int requested;

    public StubCards missing(String key) {
        missing.add(key);
        return this;
    }

    @Override
    public List<Optional<TitleCard>> cards(List<String> keys) {
        requested += keys.size();
        return keys.stream().map(k -> {
            if (missing.contains(k)) {
                return Optional.<TitleCard>empty();
            }
            String[] parts = k.split(":");
            return Optional.of(new TitleCard(Long.parseLong(parts[1]), parts[0], "T-" + k, 2020, "https://img/" + k));
        }).toList();
    }
}
