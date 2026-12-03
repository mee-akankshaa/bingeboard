package dev.akanksha.bingeboard.catalogue.build;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;

import dev.akanksha.bingeboard.catalogue.Bucket;
import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.CatalogueCodec;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.catalogue.Chip;
import dev.akanksha.bingeboard.tmdb.TitleNotFoundException;
import dev.akanksha.bingeboard.tmdb.TmdbClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Builds catalogue.json once, offline. Collects titles per bucket from TMDB, embeds them with
 * Spring AI in batches of at most 100 a minute (the free-tier limit), and saves progress after
 * every batch so an interrupted run resumes where it stopped.
 */
public class CatalogueBuilder {

    /** Pause hook, so tests don't really wait. */
    public interface Sleeper {
        void sleep(Duration d) throws InterruptedException;
    }

    static final int BATCH = 100;
    static final int TEXT_CONCURRENCY = 10;
    static final int FETCH_ATTEMPTS = 3;
    static final Duration RETRY_BACKOFF = Duration.ofMillis(500);
    static final Duration WINDOW = Duration.ofSeconds(60);
    private static final int MAX_PAGES = 500;
    private static final Logger log = LoggerFactory.getLogger(CatalogueBuilder.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    /** A collected title waiting for (or holding) its vector. */
    record Pending(String key, long id, String type, Bucket bucket) {
    }

    /** Progress saved between runs. */
    record State(String model, int dimensions, List<Pending> pending, Map<String, String> vectors,
            Set<String> dropped, Map<String, String> chipVectors) {
    }

    /**
     * Buckets are filled in this order and a title belongs to the first bucket that claims it, so the
     * specific sections (anime, K-drama, Indian…) keep their titles instead of the broad global ones.
     */
    static final List<Bucket> FILL_ORDER = List.of(Bucket.ANIME, Bucket.KDRAMA, Bucket.ASIAN_DRAMA,
            Bucket.INDIAN_MOVIES, Bucket.INDIAN_SERIES, Bucket.SITCOMS, Bucket.GLOBAL_SERIES, Bucket.GLOBAL_MOVIES);

    private final TmdbClient tmdb;
    private final EmbeddingModel embeddings;
    private final Map<Bucket, Integer> targets;
    private final String model;
    private final int dimensions;
    private final Sleeper sleeper;
    private final Clock clock;
    private final int maxNewTitles;
    private Instant lastEmbed;

    public CatalogueBuilder(TmdbClient tmdb, EmbeddingModel embeddings, Map<Bucket, Integer> targets, String model,
            int dimensions, Sleeper sleeper, Clock clock) {
        this(tmdb, embeddings, targets, model, dimensions, sleeper, clock, 0);
    }

    /**
     * @param maxNewTitles embed at most this many new titles in this run (0 = no limit). Hosted APIs such as
     *        Gemini's free tier allow about 1,000 embeddings a day, so a budgeted run fills the emptiest sections first and
     *        still writes a usable catalogue; a later run continues from the partial file.
     */
    public CatalogueBuilder(TmdbClient tmdb, EmbeddingModel embeddings, Map<Bucket, Integer> targets, String model,
            int dimensions, Sleeper sleeper, Clock clock, int maxNewTitles) {
        this.maxNewTitles = maxNewTitles;
        this.tmdb = tmdb;
        this.embeddings = embeddings;
        this.targets = new EnumMap<>(targets);
        this.model = model;
        this.dimensions = dimensions;
        this.sleeper = sleeper;
        this.clock = clock;
    }

    public static Map<Bucket, Integer> defaultTargets() {
        Map<Bucket, Integer> t = new EnumMap<>(Bucket.class);
        for (Bucket b : Bucket.values()) {
            t.put(b, b.target());
        }
        return t;
    }

    public void build(Path partial, Path output) {
        boolean resuming = Files.exists(partial);
        State state;
        if (resuming) {
            state = load(partial);
            if (!model.equals(state.model()) || dimensions != state.dimensions()) {
                throw new IllegalStateException("Partial build " + partial + " used " + state.model() + "/"
                        + state.dimensions() + " but this run uses " + model + "/" + dimensions
                        + "; delete it to start over");
            }
            lastEmbed = clock.instant(); // the previous run may have just used this minute's quota
        }
        else {
            state = new State(model, dimensions, collect(), new LinkedHashMap<>(), new LinkedHashSet<>(),
                    new LinkedHashMap<>());
        }
        save(state, partial);
        log.info("Catalogue: {} titles collected, {} already embedded", state.pending().size(), state.vectors().size());

        List<Pending> todo = state.pending().stream()
                .filter(p -> !state.vectors().containsKey(p.key()) && !state.dropped().contains(p.key()))
                .toList();
        if (maxNewTitles > 0 && todo.size() > maxNewTitles) {
            todo = leastFilledFirst(todo, state, maxNewTitles);
            log.info("Catalogue: budget of {} new titles this run, spread across the emptiest sections", maxNewTitles);
        }
        for (int from = 0; from < todo.size(); from += BATCH) {
            List<Pending> batch = todo.subList(from, Math.min(from + BATCH, todo.size()));
            Map<Pending, String> texts = texts(batch, state.dropped());
            if (!texts.isEmpty()) {
                List<float[]> vectors = embed(new ArrayList<>(texts.values()));
                int i = 0;
                for (Pending p : texts.keySet()) {
                    state.vectors().put(p.key(), CatalogueCodec.encode(vectors.get(i++)));
                }
            }
            save(state, partial);
            log.info("Catalogue: embedded {}/{}", state.vectors().size(), state.pending().size());
        }

        if (state.chipVectors().isEmpty()) {
            List<ChipPhrases.Phrase> phrases = ChipPhrases.ALL.stream().filter(p -> p.text() != null).toList();
            List<float[]> vectors = embed(phrases.stream().map(ChipPhrases.Phrase::text).toList());
            for (int i = 0; i < phrases.size(); i++) {
                state.chipVectors().put(phrases.get(i).key(), CatalogueCodec.encode(vectors.get(i)));
            }
            save(state, partial);
        }

        write(toCatalogue(state), output);
        log.info("Catalogue written to {}", output);
    }

    private List<Pending> collect() {
        List<Pending> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Bucket bucket : FILL_ORDER) {
            int target = targets.getOrDefault(bucket, 0);
            List<BucketQuery.Query> queries = BucketQuery.forBucket(bucket);
            int[] pages = new int[queries.size()];
            boolean[] exhausted = new boolean[queries.size()];
            int count = 0;
            while (count < target && !allTrue(exhausted)) {
                for (int q = 0; q < queries.size() && count < target; q++) {
                    if (exhausted[q]) {
                        continue;
                    }
                    BucketQuery.Query query = queries.get(q);
                    JsonNode page = tmdb.discover(query.type(), query.params(), ++pages[q]);
                    JsonNode results = page.path("results");
                    if (results.isEmpty() || pages[q] >= Math.min(MAX_PAGES, page.path("total_pages").asInt(1))) {
                        exhausted[q] = true;
                    }
                    for (JsonNode r : results) {
                        if (count >= target) {
                            break;
                        }
                        long id = r.path("id").asLong();
                        String key = query.type() + ":" + id;
                        if (query.excludeLanguages().contains(r.path("original_language").asString(""))
                                || !seen.add(key)) {
                            continue;
                        }
                        all.add(new Pending(key, id, query.type(), bucket));
                        count++;
                    }
                }
            }
            log.info("Catalogue: {} -> {} titles", bucket, count);
        }
        return all;
    }

    /** Fetches details and keywords in parallel; titles TMDB no longer has are marked dropped. */
    private Map<Pending, String> texts(List<Pending> batch, Set<String> dropped) {
        Map<Pending, String> out = new LinkedHashMap<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Map<Pending, Future<Optional<String>>> futures = new LinkedHashMap<>();
            // Each title makes two sequential TMDB calls. Keep in-flight calls below the client's
            // permit pool, so queued calls never hit its fail-fast permit wait (offline build only).
            java.util.concurrent.Semaphore inFlight = new java.util.concurrent.Semaphore(TEXT_CONCURRENCY);
            for (Pending p : batch) {
                futures.put(p, pool.submit(() -> {
                    inFlight.acquire();
                    try {
                        return text(p);
                    }
                    finally {
                        inFlight.release();
                    }
                }));
            }
            for (Map.Entry<Pending, Future<Optional<String>>> e : futures.entrySet()) {
                Optional<String> text;
                try {
                    text = e.getValue().get();
                }
                catch (Exception ex) {
                    throw new IllegalStateException("TMDB failed for " + e.getKey().key(), ex);
                }
                if (text.isPresent()) {
                    out.put(e.getKey(), text.get());
                }
                else {
                    dropped.add(e.getKey().key());
                }
            }
        }
        return out;
    }

    private Optional<String> text(Pending p) {
        // One slow or dropped TMDB call must not abort a 35-minute build: retry I/O errors a few times.
        for (int attempt = 1; ; attempt++) {
            try {
                JsonNode details = tmdb.summary(p.type(), p.id());
                JsonNode keywords = tmdb.keywords(p.type(), p.id());
                return Optional.of(EmbeddingText.of(details, keywords, p.type()));
            }
            catch (TitleNotFoundException e) {
                return Optional.empty();
            }
            catch (org.springframework.web.client.ResourceAccessException e) {
                if (attempt >= FETCH_ATTEMPTS) {
                    throw e;
                }
                log.warn("TMDB fetch for {} failed (attempt {}/{}), retrying: {}", p.key(), attempt, FETCH_ATTEMPTS,
                        e.getMessage());
                try {
                    Thread.sleep(RETRY_BACKOFF.multipliedBy(attempt));
                }
                catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    /** Embeds one batch, first waiting so batches are at least a minute apart. */
    private List<float[]> embed(List<String> texts) {
        if (lastEmbed != null) {
            Duration wait = WINDOW.minus(Duration.between(lastEmbed, clock.instant()));
            if (!wait.isNegative() && !wait.isZero()) {
                try {
                    sleeper.sleep(wait);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted", e);
                }
            }
        }
        List<float[]> vectors = embeddings.embed(texts);
        lastEmbed = clock.instant();
        if (vectors.size() != texts.size()) {
            throw new IllegalStateException("Embedding model returned " + vectors.size() + " vectors for "
                    + texts.size() + " texts");
        }
        for (float[] v : vectors) {
            if (v.length != dimensions) {
                throw new IllegalStateException("Embedding model returned " + v.length + " dimensions, expected "
                        + dimensions);
            }
        }
        return vectors;
    }

    /** Picks up to {@code budget} titles, one at a time from whichever section has the fewest so far. */
    private static List<Pending> leastFilledFirst(List<Pending> todo, State state, int budget) {
        Map<Bucket, java.util.ArrayDeque<Pending>> queues = new EnumMap<>(Bucket.class);
        for (Pending p : todo) {
            queues.computeIfAbsent(p.bucket(), b -> new java.util.ArrayDeque<>()).add(p);
        }
        Map<Bucket, Integer> filled = new EnumMap<>(Bucket.class);
        for (Pending p : state.pending()) {
            if (state.vectors().containsKey(p.key())) {
                filled.merge(p.bucket(), 1, Integer::sum);
            }
        }
        Set<Pending> chosen = new HashSet<>();
        while (chosen.size() < budget) {
            Bucket next = null;
            for (Map.Entry<Bucket, java.util.ArrayDeque<Pending>> e : queues.entrySet()) {
                if (!e.getValue().isEmpty() && (next == null
                        || filled.getOrDefault(e.getKey(), 0) < filled.getOrDefault(next, 0))) {
                    next = e.getKey();
                }
            }
            if (next == null) {
                break;
            }
            chosen.add(queues.get(next).poll());
            filled.merge(next, 1, Integer::sum);
        }
        return todo.stream().filter(chosen::contains).toList(); // keep rank order within each section
    }

    private Catalogue toCatalogue(State state) {
        Map<Bucket, Integer> ranks = new HashMap<>();
        List<CatalogueTitle> titles = new ArrayList<>();
        for (Pending p : state.pending()) {
            String v = state.vectors().get(p.key());
            if (v == null) {
                continue;
            }
            int rank = ranks.merge(p.bucket(), 1, Integer::sum) - 1;
            titles.add(new CatalogueTitle(p.id(), p.type(), p.bucket(), rank, CatalogueCodec.decode(v)));
        }
        List<Chip> chips = new ArrayList<>();
        for (ChipPhrases.Phrase ph : ChipPhrases.ALL) {
            float[] v = ph.text() == null ? null : CatalogueCodec.decode(state.chipVectors().get(ph.key()));
            chips.add(new Chip(ph.key(), ph.label(), ph.kind(), ph.bucket(), v));
        }
        return new Catalogue(model, dimensions, titles, chips);
    }

    private static boolean allTrue(boolean[] flags) {
        for (boolean f : flags) {
            if (!f) {
                return false;
            }
        }
        return true;
    }

    private static State load(Path partial) {
        State s = JSON.readValue(partial.toFile(), State.class);
        return new State(s.model(), s.dimensions(), new ArrayList<>(s.pending()), new LinkedHashMap<>(s.vectors()),
                new LinkedHashSet<>(s.dropped()), new LinkedHashMap<>(s.chipVectors()));
    }

    private static void save(State state, Path partial) {
        try {
            if (partial.getParent() != null) {
                Files.createDirectories(partial.getParent());
            }
            Path tmp = partial.resolveSibling(partial.getFileName() + ".tmp");
            JSON.writeValue(tmp.toFile(), state);
            Files.move(tmp, partial, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void write(Catalogue catalogue, Path output) {
        try {
            if (output.getParent() != null) {
                Files.createDirectories(output.getParent());
            }
            try (OutputStream out = Files.newOutputStream(output)) {
                CatalogueCodec.write(catalogue, out);
            }
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
