# BingeBoard Phase 1 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship Phase 1 of BingeBoard live on Render. It includes onboarding, a self-learning "For you" poster feed, "More like this", full live title details (where to watch, seasons and episodes, cast), the "Your taste" panel and a single Saved list.

**Architecture:**
- A local, one-off `CatalogueBuilder` pulls about 3,000 titles from TMDB and embeds them with Spring AI and Gemini (`gemini-embedding-2`, 768 dimensions). It writes only IDs, media type, bucket, rank and float16 vectors to `catalogue.json`.
- At runtime the stateless Spring Boot app loads those vectors into memory.
- Each feed request computes a taste vector from the profile the browser sends, scores titles by cosine similarity and re-ranks them with MMR.
- Card summaries and full details are fetched live from TMDB and kept only in in-memory caches.

**Tech Stack:** Java 21, Spring Boot 4.2.0, Spring AI 2.1.0 (`spring-ai-starter-model-google-genai-embedding`), Spring Web MVC `RestClient`, JUnit 5, Mockito, MockMvc, and static HTML/CSS/JS. Deployed with Docker on Render's free plan.

**Spec:** `docs/superpowers/specs/2026-12-02-bingeboard-design.md` (approved 2026-12-02)

## Global Constraints

- Project root `/home/brain/projects/bingeboard`, Java package `dev.akanksha.bingeboard`, GitHub repo `mee-akankshaa/bingeboard` (public).
- Spring Boot `4.2.0` (not `4.2.0.RELEASE`) and Spring AI BOM `2.1.0`. JDK in `~/.local/opt/jdk21`. Use the Maven wrapper.
- Git identity for this repo only: `Akanksha Dubey <282219860+mee-akankshaa@users.noreply.github.com>`. Commits end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- **No TMDB text or images in the repo.** `catalogue.json` holds only `id`, `type`, `bucket`, `rank` and the vector. Chips hold `key`, `label`, `kind` and either a vector or a bucket.
- **No database and no disk writes at runtime.** The only caches are in memory: summaries for up to 24 h (cap 4,000), details for up to 6 h (cap 1,000, least-recently-used dropped first).
- Phase 1 makes **no Gemini calls at runtime**. Set `spring.ai.model.chat=none` and `spring.ai.model.embedding.text=none` by default. The `build-catalogue` profile sets `spring.ai.model.embedding.text=google-genai`.
- Embedding model `gemini-embedding-2`, dimensions `768`, at most 100 texts per minute (free tier is 100 requests/min).
- Taste constants (from the spec):

| Constant | Value |
|---|---|
| Weight: open | 1.0 |
| Weight: dwell (8 s or more) | 1.5 |
| Weight: save / onboarding pick | 3.0 |
| Weight: notInterested | −2.0 |
| unsave | cancels the save |
| Half-life | 7 days |
| Events used | last 200 |
| MMR λ | 0.7 |
| Page size | 30 |

- Default country `IN`. JustWatch credit "Streaming data by JustWatch" wherever providers show. TMDB attribution and logo in the footer.
- Secrets only from the environment: `TMDB_TOKEN`, `GEMINI_API_KEY`. Never commit them, log them or store them in memory files.
- Professional SVG icons, no emoji, in the UI.

## Review Focus

1. **A new visitor with an empty profile calls `/api/feed`:** they get popular titles mixed across buckets with the reason "Popular on BingeBoard", never a 500. → Task 5, `emptyProfileReturnsPopularMix`.
2. **Every candidate is excluded (the catalogue runs out):** return fewer cards plus `"hasMore": false`, with no error. → Task 5, `exhaustedCatalogueReturnsPartialPageAndNoMore`.
3. **A catalogue title is removed from TMDB (404) or has no poster:** the card is dropped and the next candidate fills its place, and the page still has 30 cards. → Task 5, `missingSummaryIsReplacedByNextCandidate`.
4. **The country has no providers, or the series has no seasons or runtime:** details show empty groups and the UI says "Not available to stream in {country}". Nulls never crash the mapping. → Task 2, `mapsMissingProvidersAndNullRuntime`.
5. **The browser sends a junk profile** (unknown IDs, 10,000 events, future timestamps, unknown event types): unknown items are ignored, events are capped at 200 and timestamps are clamped to now. → Task 4, `sanitisesHostileProfile`.

---

### Task 1: Scaffold, vector maths and catalogue file format

**Files:**
- Create: `pom.xml`, `mvnw`, `.mvn/`, `.gitignore`, `src/main/java/dev/akanksha/bingeboard/BingeBoardApplication.java`, `src/main/resources/application.properties`
- Create: `src/main/java/dev/akanksha/bingeboard/catalogue/{Bucket.java, ChipKind.java, CatalogueTitle.java, Chip.java, Catalogue.java, CatalogueCodec.java, VectorMath.java}`
- Test: `src/test/java/dev/akanksha/bingeboard/catalogue/{VectorMathTest.java, CatalogueCodecTest.java}` and `src/test/java/dev/akanksha/bingeboard/support/TestCatalogue.java`

**Interfaces:**
- Produces:
  - `enum Bucket { GLOBAL_MOVIES, INDIAN_MOVIES, INDIAN_SERIES, SITCOMS, KDRAMA, ANIME, ASIAN_DRAMA, GLOBAL_SERIES }`, each with `String label()` and `int target()`:

    | Bucket | Label | Target |
    |---|---|---|
    | GLOBAL_MOVIES | "Global movies" | 800 |
    | INDIAN_MOVIES | "Bollywood & Indian films" | 500 |
    | INDIAN_SERIES | "Hindi & Indian series" | 300 |
    | SITCOMS | "Sitcoms" | 250 |
    | KDRAMA | "K-drama" | 300 |
    | ANIME | "Anime" | 350 |
    | ASIAN_DRAMA | "J, C & Thai dramas" | 200 |
    | GLOBAL_SERIES | "Global series" | 300 |

  - `enum ChipKind { GENRE, MOOD, BUCKET }`
  - `record CatalogueTitle(long id, String type /* "movie"|"tv" */, Bucket bucket, int rank, float[] vector)`, where `key()` returns `type + ":" + id`.
  - `record Chip(String key, String label, ChipKind kind, Bucket bucket /* BUCKET only */, float[] vector /* GENRE/MOOD only */)`
  - `final class Catalogue` with:
    - `Catalogue(String model, int dimensions, List<CatalogueTitle> titles, List<Chip> chips)`
    - `Optional<CatalogueTitle> find(String key)`
    - `List<CatalogueTitle> titles()`, `List<Chip> chips()`, `Optional<Chip> chip(String key)`, `int dimensions()`, `String model()`
  - `final class CatalogueCodec` with `static Catalogue read(InputStream)` and `static void write(Catalogue, OutputStream)`. Vectors are stored as base64 of little-endian float16 (`Float.floatToFloat16`).
  - `final class VectorMath` with `static float[] normalise(float[])`, `static double cosine(float[] a, float[] b)` (0 if either is a zero vector), `static float[] weightedSum(List<float[]> vs, List<Double> ws)`, `static float[] mean(List<float[]>)`
  - Test helper `TestCatalogue.small()`: a 4-dimensional catalogue of about 24 titles across all buckets, in clusters (crime `[1,0,0,0]`, comedy `[0,1,0,0]`, romance `[0,0,1,0]`, anime `[0,0,0,1]` with small offsets), plus chips `thriller` (GENRE, crime vector), `comedy` (GENRE), `feel-good` (MOOD, comedy+romance) and `kdrama` (BUCKET).

- [ ] **Step 1: Scaffold.** Generate with Spring Initializr (bootVersion 4.2.0, Java 21, groupId `dev.akanksha`, artifactId `bingeboard`, deps `web,validation`). Set the parent to `4.2.0`. Add the `spring-ai-bom` 2.1.0 import and the dependency `org.springframework.ai:spring-ai-starter-model-google-genai-embedding`. Set the git identity locally.

  `application.properties`:
  - `spring.ai.model.chat=none`, `spring.ai.model.embedding.text=none`, `spring.ai.model.embedding=none`, `spring.ai.model.image=none`, `spring.ai.model.audio.speech=none`, `spring.ai.model.audio.transcription=none`, `spring.ai.model.moderation=none`, `spring.ai.model.decision=none`
  - `server.port=${PORT:8080}`
  - `bingeboard.tmdb.token=${TMDB_TOKEN:}`
  - `bingeboard.catalogue.location=${CATALOGUE_LOCATION:classpath:catalogue/catalogue.json}`

- [ ] **Step 2: Write the failing tests.**
  - `VectorMathTest`:
    - `cosineOfIdenticalIsOne`
    - `cosineOfOrthogonalIsZero`
    - `cosineWithZeroVectorIsZero`
    - `normaliseHasUnitLength`
    - `weightedSumHonoursNegativeWeights` (e.g. `[1,0]·2 + [0,1]·−1 = [2,−1]`)
  - `CatalogueCodecTest`:
    - `roundTripKeepsIdsBucketsRanksAndChips`
    - `roundTripVectorsWithinFloat16Error` (each component within `1e-3` after normalising)
    - `writtenJsonHasNoTextFieldsBesidesChipLabels` (the serialised JSON keys are exactly `model, dimensions, builtAt, titles[id,type,bucket,rank,v], chips[key,label,kind,bucket?,v?]`)

- [ ] **Step 3: Run them.** `./mvnw -q test -Dtest='VectorMathTest,CatalogueCodecTest'`. Expected: compilation FAIL.

- [ ] **Step 4: Implement** the records, enums, `VectorMath`, `CatalogueCodec` (Jackson `ObjectMapper`) and `TestCatalogue`.

- [ ] **Step 5: Run them again.** The same command now PASSes.

- [ ] **Step 6: Commit.** `chore: scaffold BingeBoard with vector maths and catalogue codec`

### Task 2: TMDB client, mapping and in-memory caches

**Files:**
- Create: `src/main/java/dev/akanksha/bingeboard/tmdb/{TmdbProperties.java, TmdbClient.java, TitleCard.java, TitleDetails.java, TmdbMapper.java, TitleSummaryService.java, TitleDetailsService.java}`
- Test: `src/test/java/dev/akanksha/bingeboard/tmdb/{TmdbMapperTest.java, TitleDetailsServiceTest.java}` and fixtures `src/test/resources/tmdb/{movie-details.json, tv-details.json, tv-no-providers.json}`. Fixtures are small hand-written JSON in TMDB's shape with made-up values, not copied TMDB data.

**Interfaces:**
- Produces:
  - `TmdbClient` (Spring bean, `RestClient`, base `https://api.themoviedb.org/3`):
    - Auth: if the token starts with `eyJ`, send `Authorization: Bearer`. Otherwise use the `api_key` query parameter.
    - At most 20 concurrent calls (`Semaphore`).
    - Methods, each returning a Jackson `JsonNode`:
      - `JsonNode get(String path, Map<String,String> query)`
      - `JsonNode summary(String type, long id)` (`/{type}/{id}`)
      - `JsonNode details(String type, long id)` (`/{type}/{id}?append_to_response=watch/providers,credits` for movies, `…,aggregate_credits` for TV)
      - `JsonNode discover(String type, Map<String,String> params, int page)`
      - `JsonNode keywords(String type, long id)`
    - It throws `TitleNotFoundException` on 404.
  - `record TitleCard(long id, String type, String title, Integer year, String posterUrl)`. The poster is `https://image.tmdb.org/t/p/w342` + `poster_path`, or null when there is no poster.
  - `record TitleDetails(...)` with these fields:
    - `long id, String type, String title, Integer year, String posterUrl, String backdropUrl, String overview, List<String> genres`
    - `Double rating, Integer runtimeMinutes /* movie runtime or first episode_run_time */, String status, String nextEpisodeDate`
    - `Integer seasons, Integer episodes, List<Season> seasonList, List<String> cast /* top 8 */`
    - `String originalLanguage, List<String> countries, Providers providers, String country`
    - `record Season(String name, Integer year, Integer episodes, String posterUrl)`
    - `record Providers(String link, List<Provider> stream, List<Provider> free /* free+ads */, List<Provider> rent, List<Provider> buy)`
    - `record Provider(String name, String logoUrl /* w92 */)`
  - `TmdbMapper`: `static TitleCard card(String type, JsonNode)`, `static TitleDetails details(String type, JsonNode, String country)`. It skips specials (season 0) in `seasonList`.
  - `TitleSummaryService.card(String key)` returns `Optional<TitleCard>`. It caches for 24 h with a cap of 4,000, and also caches "not found" for 24 h. `cards(List<String> keys)` fetches in parallel with virtual threads and keeps the order.
  - `TitleDetailsService.details(String type, long id, String country)` returns `TitleDetails`. It caches the raw `JsonNode` for 6 h (least-recently-used dropped first, cap 1,000) and maps it for the requested country on each read.

- [ ] **Step 1: Write the failing tests.**
  - `TmdbMapperTest`:
    - `mapsMovieCardAndDetails`: title, year from `release_date`, poster URL, runtime, top 8 cast, IN stream providers mapped with w92 logos.
    - `mapsSeriesSeasonsEpisodesAndNextEpisode`: season 0 skipped, counts, `next_episode_to_air.air_date`.
    - `groupsProvidersByCountry`: the US country gives different groups from IN.
    - `mapsMissingProvidersAndNullRuntime` (Review Focus 4): `tv-no-providers.json` with an empty `episode_run_time` gives `runtimeMinutes == null` and empty provider lists, with no exception.
  - `TitleDetailsServiceTest` (with a mocked `TmdbClient`):
    - `secondCallWithinTtlHitsCache`
    - `differentCountrySameTitleReusesCachedJson`

- [ ] **Step 2: Run them.** `./mvnw -q test -Dtest='TmdbMapperTest,TitleDetailsServiceTest'`. Expected: FAIL.

- [ ] **Step 3: Implement** the classes above. Use a small `LinkedHashMap` access-order LRU with timestamps for caching, and no new dependency.

- [ ] **Step 4: Run them again.** The tests PASS.

- [ ] **Step 5: Commit.** `feat: TMDB client with live details, providers and in-memory caches`

### Task 3: Catalogue builder (offline, resumable, throttled)

**Files:**
- Create: `src/main/java/dev/akanksha/bingeboard/catalogue/build/{BucketQuery.java, EmbeddingText.java, ChipPhrases.java, CatalogueBuilder.java, BuildRunner.java}` and `src/main/resources/application-build-catalogue.properties`
- Test: `src/test/java/dev/akanksha/bingeboard/catalogue/build/{EmbeddingTextTest.java, CatalogueBuilderTest.java}`

**Interfaces:**
- Consumes: `TmdbClient`, `CatalogueCodec`, `Bucket`, `Chip`, and Spring AI `EmbeddingModel`.
- Produces:
  - `BucketQuery.forBucket(Bucket)` returns `List<Query(String type, Map<String,String> params)>`. Every query uses `sort_by=popularity.desc` and `vote_count.gte=50` (`20` for INDIAN_SERIES, ASIAN_DRAMA and KDRAMA). The builder can tune the thresholds.

    | Bucket | Query |
    |---|---|
    | GLOBAL_MOVIES | movie, `without_original_language` cannot be expressed, so filter `original_language != hi,ta,te,ml,kn,bn,mr` in code |
    | INDIAN_MOVIES | movie, `with_original_language=hi\|ta\|te\|ml\|kn\|bn\|mr` |
    | INDIAN_SERIES | tv, `with_origin_country=IN` |
    | SITCOMS | tv, `with_genres=35`, `with_original_language=en` |
    | KDRAMA | tv, `with_original_language=ko`, `without_genres=16` |
    | ANIME | tv + movie, `with_genres=16`, `with_original_language=ja` |
    | ASIAN_DRAMA | tv, `with_original_language=ja\|zh\|th`, `without_genres=16` |
    | GLOBAL_SERIES | tv, everything not already taken |

  - `EmbeddingText.of(JsonNode details, JsonNode keywords, String type)` returns a `String` in this format: `"{title} ({year}). {Movie|TV series}. Genres: {a, b}. Language: {lang}. Country: {c}. Keywords: {k1..k10}. Story: {overview}"`. The total is capped at 1,500 characters.
  - `ChipPhrases.ALL` is a `List<Chip>` without vectors:
    - GENRE: Thriller, Comedy, Romance, Sci-fi, Horror, Crime, Action, Fantasy, Drama, Mystery, Documentary, Family. Each phrase is like "gripping suspenseful thriller with twists".
    - MOOD: Feel-good, Dark & gritty, Mind-bending, Cozy, Epic, Romantic, Funny, Emotional.
    - BUCKET: one chip per `Bucket`, with no vector.
  - `CatalogueBuilder.build(Path partial, Path output)`:
    - Fills each bucket up to its target, deduplicating by `key` (the first bucket wins). `rank` is the order within the bucket.
    - Embeds in batches of at most 100 with `EmbeddingModel.embed(List<String>)`, then waits until 60 s have passed since the previous batch.
    - Embeds the chip phrases last.
    - After every batch it writes progress to `partial`, so a rerun continues from where it stopped.
    - At the end it writes `output` with `CatalogueCodec`.
  - `BuildRunner` (`CommandLineRunner`, `@Profile("build-catalogue")`, web application type none) calls `build(Path.of("target/catalogue-partial.json"), Path.of("src/main/resources/catalogue/catalogue.json"))`.
  - `application-build-catalogue.properties`:
    - `spring.main.web-application-type=none`
    - `spring.ai.model.embedding.text=google-genai`
    - `spring.ai.google.genai.embedding.api-key=${GEMINI_API_KEY}`
    - `spring.ai.google.genai.embedding.text.options.model=gemini-embedding-2`
    - `spring.ai.google.genai.embedding.text.options.dimensions=768`

- [ ] **Step 1: Write the failing tests.**
  - `EmbeddingTextTest`:
    - `includesTitleYearTypeGenresKeywordsAndStory`
    - `capsAt1500Chars`
    - `handlesMissingOverviewAndKeywords`
  - `CatalogueBuilderTest` (with a fake `TmdbClient` returning 3 pages of generated IDs, and a fake `EmbeddingModel` counting calls; inject a `Clock` and a `Sleeper` so tests don't wait):
    - `fillsBucketsToTargetsWithoutDuplicates` (use targets scaled down through a constructor parameter)
    - `embedsInBatchesOfAtMost100AndWaitsBetweenBatches`
    - `resumesFromPartialWithoutReEmbedding`
    - `outputContainsNoTmdbText`

- [ ] **Step 2: Run them.** `./mvnw -q test -Dtest='EmbeddingTextTest,CatalogueBuilderTest'`. Expected: FAIL.

- [ ] **Step 3: Implement** the classes. In the first real run, check that Spring AI's `GoogleGenAiTextEmbeddingModel` accepts `gemini-embedding-2` with 768 dimensions. If it doesn't, the spec's fallback applies: stop and report before switching to ONNX.

- [ ] **Step 4: Run them again.** The tests PASS.

- [ ] **Step 5: Commit.** `feat: resumable, rate-limited catalogue builder using Spring AI embeddings`

### Task 4: Taste profile and taste vector

**Files:**
- Create: `src/main/java/dev/akanksha/bingeboard/reco/{TasteProfile.java, ProfileEvent.java, EventType.java, TasteVector.java, TasteVectorBuilder.java}`
- Test: `src/test/java/dev/akanksha/bingeboard/reco/TasteVectorBuilderTest.java`

**Interfaces:**
- Consumes: `Catalogue`, `VectorMath`.
- Produces:
  - `enum EventType { PICK, OPEN, DWELL, SAVE, UNSAVE, NOT_INTERESTED }`
  - `record ProfileEvent(String key, EventType type, long at /* epoch ms */)`
  - `record TasteProfile(List<String> chips, List<ProfileEvent> events, Map<String,Integer> shown, String country)`. JSON comes from the browser, and unknown enum values are ignored through `@JsonIgnoreProperties` plus a lenient enum.
  - `record TasteVector(float[] positive /* null if nothing */, float[] negative /* null if none */, Map<String,Double> titleWeights /* key → net positive weight, for reasons */, Set<String> seen)`
  - `TasteVectorBuilder.build(TasteProfile, Instant now)` returns a `TasteVector`:
    - `sanitise`: drop keys not in the catalogue and unknown chips; keep the last 200 events by `at`; clamp `at` to `now`.
    - Weights: PICK and SAVE 3.0, OPEN 1.0, DWELL 1.5. NOT_INTERESTED goes into the negative centroid with weight 2.0. UNSAVE removes earlier SAVEs of the same key.
    - Decay: `0.5^(ageDays/7)`.
    - `seed` = normalised mean of the chosen GENRE and MOOD chip vectors and the centroids of the chosen BUCKET chips (the mean of the top 50 by rank in each bucket).
    - `seedWeight = 3.0 / (1 + positiveEventCount / 5.0)`.
    - `positive = normalise(Σ wᵢ·decayᵢ·vᵢ + seedWeight·seed)`
    - `seen` = every key with any event.

- [ ] **Step 1: Write the failing tests** (with `TestCatalogue.small()`):
  - `onlyChipsGivesSeedDirection` (chip `thriller` gives positive ≈ crime)
  - `savesOutweighOpens` (save comedy + open crime gives cosine to comedy > cosine to crime)
  - `oldEventsDecay` (a crime save 28 days old + a comedy save today points towards comedy)
  - `unsaveCancelsSave`
  - `notInterestedBuildsNegativeCentroid`
  - `seedFadesAsEventsGrow` (10 comedy saves + chip `thriller` is closer to comedy)
  - `sanitisesHostileProfile` (Review Focus 5: 10,000 events, unknown keys, a future `at` and an unknown chip give 200 events used, no exception and no unknown keys in `seen`)

- [ ] **Step 2: Run them.** `./mvnw -q test -Dtest=TasteVectorBuilderTest`. Expected: FAIL.

- [ ] **Step 3: Implement** as above.

- [ ] **Step 4: Run them again.** The tests PASS.

- [ ] **Step 5: Commit.** `feat: taste vector from onboarding chips and decayed, weighted events`

### Task 5: Feed, More like this, onboarding pool and taste summary

**Files:**
- Create: `src/main/java/dev/akanksha/bingeboard/reco/{Slot.java, FeedCard.java, FeedPage.java, TasteSummary.java, FeedService.java, SimilarService.java, OnboardingService.java, Mmr.java}`
- Test: `src/test/java/dev/akanksha/bingeboard/reco/{FeedServiceTest.java, MmrTest.java, OnboardingServiceTest.java, SimilarServiceTest.java}`

**Interfaces:**
- Consumes: `Catalogue`, `TasteVectorBuilder`, `TitleSummaryService.cards(...)`.
- Produces:
  - `enum Slot { FOR_YOU, SOMETHING_DIFFERENT, DISCOVER }`. Phase 1 only fills FOR_YOU, so Phase 2 can add the other slots without changing the API.
  - `record FeedCard(TitleCard title, String key, Slot slot, String reason)`
  - `record TasteSummary(List<String> likes /* top 3 GENRE/MOOD chip labels by cosine to positive */, List<String> regions /* top 2 bucket labels by event weight share */)`
  - `record FeedPage(List<FeedCard> cards, boolean hasMore, TasteSummary taste)`
  - `Mmr.select(List<Scored> candidates, int k, double lambda)` returns `List<Scored>`, where `record Scored(CatalogueTitle t, double score)`. Diversity uses cosine similarity between titles.
  - `FeedService.feed(TasteProfile profile, List<String> exclude, int size)` returns `FeedPage`:
    - Score: `cos(t, positive) − 0.5·max(0, cos(t, negative)) − 0.05·max(0, shown−2)`.
    - Exclude `seen` and `exclude`.
    - Take the top 200, run MMR with λ 0.7, and select `size + 10` spares.
    - Fetch the cards in order and drop any that are empty or have no poster, until `size` cards are filled.
    - Reason:
      - If the nearest positively weighted title is a SAVE or PICK: `"Because you saved {title}"`. If it is an OPEN or DWELL: `"Because you viewed {title}"`.
      - With no events: `"Matches your taste: {chip label}"`, using the nearest chosen chip.
      - With no chips and no events: `"Popular on BingeBoard"`, with candidates ordered round-robin across buckets by rank.
  - `SimilarService.similar(String key, int size)` returns `List<FeedCard>`, with reason `"Similar to {title}"` and MMR λ 0.8, excluding the title itself.
  - `OnboardingService.titles(List<String> chipKeys)` returns `List<TitleCard>`, 40 titles:
    - BUCKET chips: top by rank in that bucket.
    - GENRE/MOOD chips: nearest to the chip vector, among titles with rank < 300.
    - Interleave round-robin and dedupe. With no chips, take the top 5 per bucket.

- [ ] **Step 1: Write the failing tests** (with `TestCatalogue.small()` and a stub `TitleSummaryService` that returns cards titled by key):
  - `FeedServiceTest`:
    - `savedComedyRanksComedyFirst`
    - `excludesSeenAndPreviousPages`
    - `notInterestedPushesClusterDown`
    - `reasonNamesNearestSavedTitle`
    - `chipsOnlyReasonUsesChipLabel`
    - `emptyProfileReturnsPopularMix` (Review Focus 1: cards come from at least 4 buckets, reason "Popular on BingeBoard")
    - `exhaustedCatalogueReturnsPartialPageAndNoMore` (Review Focus 2)
    - `missingSummaryIsReplacedByNextCandidate` (Review Focus 3: the stub returns empty for one key, and the page still has the requested size)
    - `tasteSummaryListsTopChipsAndRegions`
    - `allCardsAreForYouSlotInPhase1`
  - `MmrTest`:
    - `lambdaOneIsPureRelevance`
    - `lowerLambdaSpreadsClusters` (with λ 0.7, the top 4 of two tight clusters alternate)
  - `OnboardingServiceTest`:
    - `bucketChipReturnsThatBucket`
    - `mixedChipsInterleaveWithoutDuplicates`
    - `noChipsGivesTopPerBucket`
  - `SimilarServiceTest`:
    - `similarExcludesSelfAndPrefersSameCluster`

- [ ] **Step 2: Run them.** `./mvnw -q test -Dtest='FeedServiceTest,MmrTest,OnboardingServiceTest,SimilarServiceTest'`. Expected: FAIL.

- [ ] **Step 3: Implement.** A brute-force scan over the catalogue is enough for about 3,000 vectors.

- [ ] **Step 4: Run them again.** The tests PASS.

- [ ] **Step 5: Commit.** `feat: For-you feed with MMR, exclusions, reasons, More like this and onboarding pool`

### Task 6: Web API, startup loading and warm-up

**Files:**
- Create: `src/main/java/dev/akanksha/bingeboard/web/{FeedController.java, TitleController.java, OnboardingController.java, InfoController.java, ApiExceptionHandler.java}`, `src/main/java/dev/akanksha/bingeboard/catalogue/CatalogueConfig.java`, `src/main/java/dev/akanksha/bingeboard/tmdb/WarmUp.java`
- Test: `src/test/java/dev/akanksha/bingeboard/web/{FeedControllerTest.java, TitleControllerTest.java, OnboardingControllerTest.java}` and `src/test/java/dev/akanksha/bingeboard/BingeBoardApplicationTests.java`

**Interfaces:**
- Consumes: the services from Tasks 2, 4 and 5.
- Produces (JSON):
  - `POST /api/feed`, body `{profile: TasteProfile, exclude: [key], size?: int ≤ 60}`, returns `FeedPage`.
  - `GET /api/onboarding/titles?chips=a,b` returns `[TitleCard]`, and `GET /api/onboarding/chips` returns `[{key,label,kind}]`.
  - `GET /api/titles/{type}/{id}?country=IN` returns `TitleDetails`. It returns 404 for an unknown type or ID, and 502 with the detail "Details unavailable, try again" when TMDB fails.
  - `GET /api/titles/{type}/{id}/similar?size=20` returns `[FeedCard]`.
  - `GET /api/info` returns `{titles, chips, model, dimensions, summariesCached}`.
  - `CatalogueConfig` loads a `Catalogue` bean from `bingeboard.catalogue.location`. If the file is missing, startup fails with a clear message ("Catalogue not found at …, run the build-catalogue profile").
  - `WarmUp` runs on `ApplicationReadyEvent`. In virtual threads, it fetches cards for the default onboarding pool and the top 30 per bucket, without blocking startup.
  - Errors are returned as `ProblemDetail`, and TMDB or provider errors are never shown to the client, as in Product Lens.

- [ ] **Step 1: Write the failing tests.**
  - `@WebMvcTest` tests with mocked services:
    - `feedReturnsCardsAndTaste`
    - `feedRejectsSizeOver60`
    - `detailsDefaultsCountryToIN`
    - `detailsTmdbFailureIs502WithSafeMessage`
    - `unknownTypeIs404`
    - `onboardingChipsListed`
  - `BingeBoardApplicationTests`, a `@SpringBootTest` with `bingeboard.catalogue.location=classpath:test-catalogue.json` (a codec-written copy of `TestCatalogue.small()` in `src/test/resources`):
    - `contextLoadsWithoutGeminiOrTmdbKeys`

- [ ] **Step 2: Run them.** `./mvnw -q test`. Expected: the new tests FAIL.

- [ ] **Step 3: Implement** the controllers, config, warm-up and handler.

- [ ] **Step 4: Run them again.** `./mvnw -q test`. All tests PASS.

- [ ] **Step 5: Commit.** `feat: REST API, catalogue loading and TMDB warm-up`

### Task 7: Frontend (onboarding, masonry feed, details, Saved, Your taste)

**Files:**
- Create: `src/main/resources/static/{index.html, styles.css, app.js, profile.js}`

**Interfaces:**
- Consumes: the Task 6 API.
- Produces:
  - `profile.js` keeps everything in `localStorage` under the key `"bingeboard.v1"`: `{chips, events (≤200), shown, saved: [key], country: "IN", onboarded: bool}`.
  - It exposes `record(key, type)`, `toggleSave(key)`, `markShown(keys)`, `profile()` and `reset()`.

**Behaviour:**
- **Onboarding (first visit):**
  - Screen 1: chip groups Genres / Moods / Formats & regions, with Next enabled once 1 or more chips are chosen.
  - Screen 2: a grid of 40 posters from `/api/onboarding/titles` with "Pick at least 3", recording `PICK` events.
  - Then it goes to the feed.
- **Feed:**
  - A CSS-columns masonry of poster cards with the title, year and the reason as a small label.
  - On hover: Save, More like this, Not interested.
  - Infinite scroll asks for the next page with `exclude` = keys already shown, and stops on `hasMore: false`.
- **Details modal:**
  - Records OPEN, and DWELL once 8 s or more have passed while the modal is open.
  - Shows where to watch (Stream / Free / Rent / Buy logos), the country selector, "Not available to stream in {country}" when every group is empty, the line "Streaming data by JustWatch", seasons and episodes with the season list, the next episode, the story, cast and rating.
  - Buttons: Save / More like this / Not interested.
- **Header:**
  - Logo, tabs (For you · Saved), the "Your taste" button that opens a panel from `FeedPage.taste` showing "BingeBoard AI has learned you like: …", the country selector and "Reset my taste".
- **Waking-up state:** if the first request takes more than 3 s, show "Waking up BingeBoard…".
- **Footer:** TMDB logo and the notice "This product uses the TMDB API but is not endorsed or certified by TMDB."
- **Look:** responsive (2 columns on phones), professional SVG icons, `[hidden]{display:none!important}`, and `prefers-reduced-motion` respected.

- [ ] **Step 1: Implement** `profile.js`, then `index.html`, `styles.css` and `app.js`.
- [ ] **Step 2: Verify with a browser script** against `./mvnw spring-boot:run` using `test-catalogue.json` and a real `TMDB_TOKEN`. Run a headless Playwright script in the scratchpad that:
  - completes onboarding;
  - checks there are at least 20 cards;
  - opens a card and checks that seasons or runtime and the JustWatch line are visible;
  - saves 3 titles in one cluster and reloads the feed, checking that the first 10 cards lean towards that cluster;
  - checks that "Your taste" lists a label;
  - checks there are no console errors;
  - repeats at a 390 px width.

  Expected: every check passes and screenshots are saved.
- [ ] **Step 3: Commit.** `feat: Pinterest-style UI with onboarding, live details, Saved and Your taste`

### Task 8: Real catalogue, README, deploy

**Files:**
- Create: `src/main/resources/catalogue/catalogue.json` (generated), `Dockerfile`, `.dockerignore`, `render.yaml`, `README.md`, `docs/screenshots/*.png`

- [ ] **Step 1: Build the catalogue.** Needs `TMDB_TOKEN` from Rohit, and uses the existing Gemini key. Run `TMDB_TOKEN=… GEMINI_API_KEY=… ./mvnw spring-boot:run -Dspring-boot.run.profiles=build-catalogue`, about 35 minutes because of the throttle.

  Expected: `catalogue.json` with about 3,000 titles and all chips, `grep -c '"overview"'` returning 0, and a file size under 10 MB.
- [ ] **Step 2: Sanity-check recommendations** with the real catalogue. Use `/api/titles/tv/{Panchayat id}/similar` and `/api/titles/tv/{Dark id}/similar`, which should return plausible neighbours. Use a feed with chip `kdrama` plus one save, which should be mostly K-drama. Note the real results for the README.
- [ ] **Step 3: Docker and Render.**
  - Multi-stage Dockerfile as in Product Lens.
  - `render.yaml`: service `bingeboard`, plan free, `healthCheckPath: /api/info`, environment `TMDB_TOKEN` with `sync: false`.
  - Run locally with `--memory=512m` and check that memory use stays under about 350 MB.
- [ ] **Step 4: Browser screenshots** of onboarding 1 and 2, the feed, the details modal for a series with providers, Your taste, Saved and mobile. Use them in the README.
- [ ] **Step 5: README** in Product Lens's style:
  - what it does, screenshots;
  - tech stack and why;
  - how the self-learning works (taste vector, decay, MMR, reasons) with a mermaid flow;
  - data and licensing (only IDs and vectors stored, TMDB and JustWatch attribution);
  - challenges and fixes;
  - real results and limitations;
  - Phase 2 roadmap;
  - run, deploy, API and tests;
  - credits.
- [ ] **Step 6: Commit and push.** Create the repo with `gh repo create mee-akankshaa/bingeboard --public`. Rohit applies the Blueprint at `https://render.com/deploy?repo=https://github.com/mee-akankshaa/bingeboard` and enters `TMDB_TOKEN`. Then verify the live URL with the same browser script.
