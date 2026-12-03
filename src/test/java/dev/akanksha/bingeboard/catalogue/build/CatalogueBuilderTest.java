package dev.akanksha.bingeboard.catalogue.build;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.embedding.EmbeddingModel;

import dev.akanksha.bingeboard.catalogue.Bucket;
import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.catalogue.CatalogueCodec;
import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.tmdb.TmdbClient;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class CatalogueBuilderTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SECRET_OVERVIEW = "OVERVIEW-TEXT-MUST-NOT-LEAK";

    @TempDir
    Path dir;

    /** TMDB fake: every discover page returns ids page*10..page*10+9, so buckets overlap and must dedupe. */
    private static TmdbClient fakeTmdb() {
        TmdbClient tmdb = mock(TmdbClient.class);
        when(tmdb.discover(anyString(), anyMap(), anyInt())).thenAnswer(inv -> {
            int page = inv.getArgument(2);
            ObjectNode root = JSON.createObjectNode();
            root.put("page", page);
            root.put("total_pages", 500);
            ArrayNode results = root.putArray("results");
            for (int i = 0; i < 10; i++) {
                results.addObject().put("id", page * 10L + i).put("original_language", "en");
            }
            return root;
        });
        when(tmdb.summary(anyString(), anyLong())).thenAnswer(inv -> JSON.readTree(
                "{\"title\":\"Title " + inv.getArgument(1) + "\",\"overview\":\"" + SECRET_OVERVIEW + "\"}"));
        when(tmdb.keywords(anyString(), anyLong())).thenAnswer(inv -> JSON.readTree("{}"));
        return tmdb;
    }

    /** Embedding fake: records batch sizes; returns 3-d vectors. */
    private static EmbeddingModel fakeEmbedding(List<Integer> batches, int failAfterBatches) {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(org.mockito.ArgumentMatchers.<List<String>>any())).thenAnswer(inv -> {
            List<String> texts = inv.getArgument(0);
            if (failAfterBatches >= 0 && batches.size() >= failAfterBatches) {
                throw new IllegalStateException("quota exceeded");
            }
            batches.add(texts.size());
            List<float[]> out = new ArrayList<>();
            for (String t : texts) {
                out.add(new float[] {t.length(), 1, 0});
            }
            return out;
        });
        return model;
    }

    private static Map<Bucket, Integer> targets(int each) {
        Map<Bucket, Integer> t = new EnumMap<>(Bucket.class);
        for (Bucket b : Bucket.values()) {
            t.put(b, each);
        }
        return t;
    }

    private CatalogueBuilder builder(EmbeddingModel model, Map<Bucket, Integer> targets, List<Duration> sleeps) {
        Clock fixed = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.UTC);
        return new CatalogueBuilder(fakeTmdb(), model, targets, "test-embed", 3, sleeps::add, fixed);
    }

    private Catalogue read(Path p) throws Exception {
        try (InputStream in = Files.newInputStream(p)) {
            return CatalogueCodec.read(in);
        }
    }

    @Test
    void fillsBucketsToTargetsWithoutDuplicates() throws Exception {
        List<Integer> batches = new ArrayList<>();
        Path out = dir.resolve("catalogue.json");
        builder(fakeEmbedding(batches, -1), targets(5), new ArrayList<>()).build(dir.resolve("partial.json"), out);

        Catalogue c = read(out);
        assertThat(c.titles()).hasSize(5 * Bucket.values().length);
        assertThat(new HashSet<>(c.titles().stream().map(CatalogueTitle::key).toList())).hasSize(c.titles().size());
        for (Bucket b : Bucket.values()) {
            List<CatalogueTitle> inBucket = c.titles().stream().filter(t -> t.bucket() == b).toList();
            assertThat(inBucket).extracting(CatalogueTitle::rank).containsExactly(0, 1, 2, 3, 4);
        }
        assertThat(c.chips()).isNotEmpty();
        assertThat(c.chips()).filteredOn(ch -> ch.bucket() == null).allSatisfy(ch -> assertThat(ch.vector()).isNotNull());
        assertThat(c.model()).isEqualTo("test-embed");
    }

    @Test
    void embedsInBatchesOfAtMost100AndWaitsBetweenBatches() throws Exception {
        List<Integer> batches = new ArrayList<>();
        List<Duration> sleeps = new ArrayList<>();
        // 8 buckets x 30 = 240 titles -> 3 title batches (100, 100, 40) + 1 chip batch
        builder(fakeEmbedding(batches, -1), targets(30), sleeps)
                .build(dir.resolve("partial.json"), dir.resolve("catalogue.json"));

        assertThat(batches).allSatisfy(size -> assertThat(size).isLessThanOrEqualTo(100));
        assertThat(batches.subList(0, 3)).containsExactly(100, 100, 40);
        assertThat(batches).hasSize(4);
        // with a frozen clock every batch after the first waits the full minute
        assertThat(sleeps).hasSize(3).allSatisfy(d -> assertThat(d).isEqualTo(Duration.ofSeconds(60)));
    }

    @Test
    void resumesFromPartialWithoutReEmbedding() throws Exception {
        Path partial = dir.resolve("partial.json");
        Path out = dir.resolve("catalogue.json");
        List<Integer> first = new ArrayList<>();
        assertThatThrownBy(() -> builder(fakeEmbedding(first, 1), targets(30), new ArrayList<>()).build(partial, out))
                .hasMessageContaining("quota");
        assertThat(first).containsExactly(100);
        assertThat(partial).exists();
        assertThat(out).doesNotExist();

        List<Integer> second = new ArrayList<>();
        builder(fakeEmbedding(second, -1), targets(30), new ArrayList<>()).build(partial, out);

        int titlesEmbeddedSecondTime = second.subList(0, second.size() - 1).stream().mapToInt(Integer::intValue).sum();
        assertThat(titlesEmbeddedSecondTime).isEqualTo(240 - 100);
        assertThat(read(out).titles()).hasSize(240);
    }

    @Test
    void outputContainsNoTmdbText() throws Exception {
        Path out = dir.resolve("catalogue.json");
        builder(fakeEmbedding(new ArrayList<>(), -1), targets(3), new ArrayList<>()).build(dir.resolve("p.json"), out);

        String json = Files.readString(out);
        assertThat(json).doesNotContain(SECRET_OVERVIEW).doesNotContain("Title ");
    }

    @Test
    void droppedTitleIsSkippedAndRanksStayContiguous() throws Exception {
        TmdbClient tmdb = fakeTmdb();
        AtomicInteger calls = new AtomicInteger();
        when(tmdb.summary(anyString(), anyLong())).thenAnswer(inv -> {
            long id = inv.getArgument(1);
            if (id == 12 && calls.getAndIncrement() == 0) {
                throw new dev.akanksha.bingeboard.tmdb.TitleNotFoundException("x:12");
            }
            return JSON.readTree("{\"title\":\"T\"}");
        });
        Clock fixed = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.UTC);
        Path out = dir.resolve("catalogue.json");
        new CatalogueBuilder(tmdb, fakeEmbedding(new ArrayList<>(), -1), targets(5), "m", 3, d -> { }, fixed)
                .build(dir.resolve("p.json"), out);

        for (Bucket b : Bucket.values()) {
            assertThat(read(out).titles().stream().filter(t -> t.bucket() == b).map(CatalogueTitle::rank).toList())
                    .isEqualTo(java.util.stream.IntStream.range(0,
                            (int) read(out).titles().stream().filter(t -> t.bucket() == b).count()).boxed().toList());
        }
    }

    @Test
    void fetchesTitleTextWithBoundedConcurrency() throws Exception {
        // A batch of 100 titles used to fire 100 parallel fetches; behind the client's 20 permits with a
        // 5 s wait, the queued calls failed with "TMDB busy". The builder must cap its own concurrency.
        TmdbClient tmdb = fakeTmdb();
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maxInFlight = new AtomicInteger();
        when(tmdb.summary(anyString(), anyLong())).thenAnswer(inv -> {
            maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            try {
                Thread.sleep(5);
                return JSON.readTree("{\"title\":\"T\"}");
            }
            finally {
                inFlight.decrementAndGet();
            }
        });
        Clock fixed = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.UTC);
        new CatalogueBuilder(tmdb, fakeEmbedding(new ArrayList<>(), -1), targets(30), "m", 3, d -> { }, fixed)
                .build(dir.resolve("p.json"), dir.resolve("catalogue.json"));

        // well under TmdbClient's 20 permits, so no queued call can time out waiting for one
        assertThat(maxInFlight.get()).isBetween(2, 10);
    }

    @Test
    void retriesATransientTmdbFailureInsteadOfAbortingTheBuild() throws Exception {
        TmdbClient tmdb = fakeTmdb();
        AtomicInteger failures = new AtomicInteger();
        when(tmdb.keywords(anyString(), anyLong())).thenAnswer(inv -> {
            if ((long) inv.getArgument(1) == 12 && failures.getAndIncrement() == 0) {
                throw new org.springframework.web.client.ResourceAccessException("Request cancelled");
            }
            return JSON.readTree("{}");
        });
        Clock fixed = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.UTC);
        Path out = dir.resolve("catalogue.json");
        new CatalogueBuilder(tmdb, fakeEmbedding(new ArrayList<>(), -1), targets(5), "m", 3, d -> { }, fixed)
                .build(dir.resolve("p.json"), out);

        assertThat(failures.get()).isGreaterThanOrEqualTo(2); // failed once, then the retry was answered
        assertThat(read(out).titles()).hasSize(5 * Bucket.values().length);
    }

    @Test
    void dailyBudgetSpreadsNewTitlesAcrossTheLeastFilledSectionsAndStillWritesACatalogue() throws Exception {
        // Gemini's free tier allows about 1,000 embeddings a day. A budgeted run must fill the emptiest
        // sections first, embed the chips, and write a usable catalogue from what is embedded so far.
        Path partial = dir.resolve("p.json");
        Path out = dir.resolve("catalogue.json");
        List<Integer> first = new ArrayList<>();
        // Day 1 dies on quota after one batch of 100 (all from the first sections in fill order).
        assertThatThrownBy(() -> builder(fakeEmbedding(first, 1), targets(30), new ArrayList<>()).build(partial, out))
                .hasMessageContaining("quota");

        List<Integer> second = new ArrayList<>();
        Clock fixed = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.UTC);
        new CatalogueBuilder(fakeTmdb(), fakeEmbedding(second, -1), targets(30), "test-embed", 3, d -> { }, fixed, 60)
                .build(partial, out);

        Catalogue c = read(out);
        assertThat(c.titles()).hasSize(100 + 60);
        assertThat(c.chips()).filteredOn(ch -> ch.bucket() == null).allSatisfy(ch -> assertThat(ch.vector()).isNotNull());
        Map<Bucket, Long> perBucket = new EnumMap<>(Bucket.class);
        for (Bucket b : Bucket.values()) {
            perBucket.put(b, c.titles().stream().filter(t -> t.bucket() == b).count());
        }
        assertThat(perBucket.values()).allSatisfy(n -> assertThat(n).isGreaterThan(0)); // no section left empty
        int titleEmbeds = second.subList(0, second.size() - 1).stream().mapToInt(Integer::intValue).sum();
        assertThat(titleEmbeds).isEqualTo(60); // the budget, nothing more; the last batch is the chips
    }

    @Test
    void specificBucketsWinTitlesThatAlsoMatchGlobalMovies() throws Exception {
        Path out = dir.resolve("catalogue.json");
        builder(fakeEmbedding(new ArrayList<>(), -1), targets(5), new ArrayList<>()).build(dir.resolve("p.json"), out);

        // the fake returns the same ids for every query; movie:10 must not be claimed by GLOBAL_MOVIES first
        assertThat(read(out).find("movie:10").orElseThrow().bucket()).isNotEqualTo(Bucket.GLOBAL_MOVIES);
    }

    @Test
    void rejectsVectorsOfTheWrongLength() {
        EmbeddingModel wrong = mock(EmbeddingModel.class);
        when(wrong.embed(org.mockito.ArgumentMatchers.<List<String>>any()))
                .thenAnswer(inv -> ((List<?>) inv.getArgument(0)).stream().map(x -> new float[] {1, 2, 3, 4, 5}).toList());

        assertThatThrownBy(() -> builder(wrong, targets(2), new ArrayList<>())
                .build(dir.resolve("p.json"), dir.resolve("c.json")))
                .hasMessageContaining("dimensions");
    }

    @Test
    void rejectsMissingVectors() {
        EmbeddingModel shortModel = mock(EmbeddingModel.class);
        when(shortModel.embed(org.mockito.ArgumentMatchers.<List<String>>any()))
                .thenAnswer(inv -> List.of(new float[] {1, 1, 0}));

        assertThatThrownBy(() -> builder(shortModel, targets(2), new ArrayList<>())
                .build(dir.resolve("p.json"), dir.resolve("c.json")))
                .hasMessageContaining("vectors");
    }

    @Test
    void refusesToResumeWithADifferentModel() {
        Path partial = dir.resolve("partial.json");
        assertThatThrownBy(() -> builder(fakeEmbedding(new ArrayList<>(), 1), targets(30), new ArrayList<>())
                .build(partial, dir.resolve("c.json"))).hasMessageContaining("quota");

        Clock fixed = Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.UTC);
        CatalogueBuilder other = new CatalogueBuilder(fakeTmdb(), fakeEmbedding(new ArrayList<>(), -1), targets(30),
                "other-model", 3, d -> { }, fixed);
        assertThatThrownBy(() -> other.build(partial, dir.resolve("c.json"))).hasMessageContaining("other-model");
    }

    @Test
    void resumedRunWaitsBeforeItsFirstBatch() {
        Path partial = dir.resolve("partial.json");
        assertThatThrownBy(() -> builder(fakeEmbedding(new ArrayList<>(), 1), targets(30), new ArrayList<>())
                .build(partial, dir.resolve("c.json"))).hasMessageContaining("quota");

        List<Duration> sleeps = new ArrayList<>();
        builder(fakeEmbedding(new ArrayList<>(), -1), targets(30), sleeps).build(partial, dir.resolve("c.json"));
        // 140 titles left -> 2 title batches + 1 chip batch, each preceded by a wait (the first too)
        assertThat(sleeps).hasSize(3);
    }
}
