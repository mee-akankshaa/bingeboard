# BingeBoard: design

Date: 2026-12-02 · Owner: Akanksha Dubey (GitHub `mee-akankshaa`) · Status: awaiting approval

## 1. Intent

BingeBoard is a portfolio web app: a "mini Pinterest" for movies and TV series.

- New visitors first say what they like.
- The app then shows a masonry grid of posters that matches their taste.
- It keeps learning from what they open, save or reject, and it keeps adding some variety so the feed doesn't narrow into one genre.

It should show off Java + Spring AI. Embeddings and a vector store do the recommending, and the system is easy to explain in an interview: why each card was shown, how the profile changes, and how variety is kept.

The previous project in the same account, Product Lens (`mee-akankshaa/product-image-recognition`), used Java 21, Spring Boot 4.2, Spring AI 2.1 and Gemini, with a static HTML/JS frontend, deployed on Render's free plan. BingeBoard follows the same stack and conventions.

## 2. Goals, non-goals, anti-goals

**Goals**
1. **Onboarding:** pick genres/moods, then pick at least 3 titles. This creates the initial taste profile.
2. **Personalised feed:** a "For you" feed ranked by similarity to the taste profile.
3. **Learning from behaviour:** opening details, dwell time, saving to a board and "Not interested" all update the profile, and recent actions count more.
4. **Variety:** every feed page mixes "For you", "Something different" (adjacent) and "Discover" (outside the profile) items, with a diversity re-ranking so similar titles don't cluster.
5. **Explainable:** every card shows why it is there, for example "Because you saved *Dark*", "Something different" or "Trending in K-drama".
6. **Mood search:** free text such as "cozy mystery series" or "dark thriller like Breaking Bad" is searched by meaning.
7. **Full title details:**
   - where it is available to watch: streaming, free, rent or buy, with platform logos (Netflix, Prime Video, JioHotstar…) for the visitor's country;
   - for series: the number of seasons and episodes, a season list (name, year, episode count), status (running or ended) and the next episode date if one is scheduled;
   - for all titles: the full description, genres, year, runtime or episode length, rating, top cast, original language and country.
8. **Self-learning "AI BingeBoard":** the app visibly learns. A "Your taste" panel shows what it has learned so far (top genres, moods and regions, computed from the profile), and that changes as the user browses.
9. **Boards:** Pinterest-style boards (create, save, remove), plus "More like this" on every title.
10. **Global catalogue:** Hollywood and global movies, Bollywood and Indian films, Hindi and Indian web series, sitcoms, K-drama, anime, J/C/Thai dramas and other global series. About 3,000 titles.
11. **Deployed** on Render free, with a polished README in the same style as Product Lens (stack and reasons, workflow, challenges, screenshots, limitations).

**Non-goals**
- User accounts or login. All user state lives in the browser.
- Playing video or trailers inside the app.
- A database. Nothing about titles or users is stored server-side beyond short-lived in-memory caches (see 5.8).
- Collaborative filtering across users. There is no shared user data.
- A mobile app (the website is responsive).

**Anti-goals** (it's a failure even if it technically works when…)
- The feed collapses into one genre after a few clicks.
- A recommendation can't be explained.
- TMDB text or poster data is committed to the public repo (see §4, licensing).
- The free Gemini quota runs out from normal browsing. No LLM or embedding call may be made per feed request.
- The UI looks like a generic Bootstrap template. It should feel like Pinterest: poster-first, dense and clean.

## 3. Approaches considered

| | Approach | Trade-off | Decision |
|---|---|---|---|
| A | **Content-based embeddings + vector search** (Spring AI `EmbeddingModel` + `VectorStore`) | Works from day one with no other users, explainable, uses Spring AI for real. Quality depends on the text embedded. | **Chosen.** Proposed by me, and Rohit built on it with the onboarding and variety requirements. |
| B | Collaborative filtering (MovieLens ratings) | Classic and strong with lots of data, but weak for new users, no posters, and hardly uses Spring AI. | Rejected |
| C | Ask an LLM to recommend from the saved list | Easiest to build, but slow, uses quota on every request, and can invent titles that aren't in the catalogue. | Rejected |

## 4. Constraints

- **Stack:** Java 21, Spring Boot 4.2, Spring AI 2.1 (Rohit's choice: "using spring ai, java").
- **Hosting:** Render free, with 512 MB RAM and very little CPU. It sleeps after 15 minutes idle, and it has no persistent disk or database.
- **AI provider:** Google Gemini with a free API key, the same key already used in Render for Product Lens. Embeddings use a Gemini embedding model, to be verified as available to this key before building (Product Lens found that `gemini-2.5-flash` was retired for new keys).
- **Data source:** TMDB API, free for non-commercial use with attribution ("This product uses the TMDB API but is not endorsed or certified by TMDB" plus the logo).
  - The terms are unclear about storing TMDB data, so **the repo stores only TMDB IDs, media type, the catalogue bucket and the embedding vectors**.
  - Titles, overviews, posters, genres and years are fetched from TMDB at runtime and kept in memory.
  - The user needs to create a TMDB API key (free account).
- **Quota:** Gemini is called only (a) once, offline, to embed the catalogue, and (b) for each mood search query. Feed, onboarding, "More like this" and profile updates use only stored vectors.

## 5. Design

### 5.1 Catalogue (offline build, run once and re-run occasionally)

A separate Maven profile or main class, `CatalogueBuilder`, run locally:

1. Pull titles from TMDB `/discover/movie` and `/discover/tv`, per bucket, sorted by popularity with a minimum vote count:

| Bucket | Filter idea | Approx. count |
|---|---|---|
| Hollywood and global movies | movie, language en and others, excluding hi | 800 |
| Bollywood and Indian films | movie, `with_original_language` hi/ta/te/ml/… | 500 |
| Hindi and Indian web series | tv, language hi plus Indian origin | 300 |
| Sitcoms | tv, genre Comedy (35), en | 250 |
| K-drama | tv, language ko | 300 |
| Anime (series and films) | genre Animation + language ja | 350 |
| J, C and Thai dramas | tv, language ja/zh/th, excluding animation | 200 |
| Other global series | tv, popular, everything else | 300 |

2. For each title, build the text to embed: `title · type · genres · original language/country · overview · top keywords`.
3. Embed in batches with Spring AI `EmbeddingModel` (Gemini).
4. Write `catalogue.json` to `src/main/resources` with `[ {tmdbId, mediaType, bucket, vector} ]`. Optionally quantise to float16 or int8 to keep the file small.
5. Dedupe titles that appear in two buckets, and keep the first bucket.

### 5.2 Runtime catalogue

- On startup, load `catalogue.json` into an in-memory index. At 3,000 vectors, brute-force cosine similarity is fast, so Spring AI's `SimpleVectorStore` or a plain float matrix is enough. That is the builder's call.
- Fetch TMDB details for every ID: title, poster path, year, genres, overview, popularity and original language. Use parallel calls kept within TMDB's rate limit. Hold the details in memory and refresh them every 24 h.
- A feed request must work even if TMDB detail loading is still in progress. Fall back to showing only titles that have loaded, and keep the cold-start wait short. The time this takes on Render free is a known risk, so measure it.

### 5.3 Taste profile (lives in the browser)

The browser stores the profile in `localStorage`:

- the genres and moods chosen in onboarding;
- a list of events: `{tmdbId, type: open|dwell|save|unsave|notInterested, timestamp}`;
- boards: `{name, items[]}`.

The server is stateless. Each feed request sends the compact profile (recent events, chosen genres and seen IDs) to the server, which computes the result.

**Taste vector:**

```
taste = normalise( Σ weight(event) · decay(age) · vector(title)
                   + genreSeed )
```

- Weights: open = 1, dwell over 8 s = 1.5, save = 3, notInterested = −2, unsave = cancels the save.
- `decay(age)` uses a half-life of about 7 days, so recent behaviour matters more.
- `genreSeed` is the mean vector of titles in the chosen genres and moods. It matters most right after onboarding and fades as events accumulate.
- Use the last 200 events.

**Negative signal:** also keep a "not interested" centroid, and lower the score of candidates close to it.

### 5.4 Feed composition (per page of 30)

| Slot | Share | How candidates are picked | Card label |
|---|---|---|---|
| For you | about 70% (21) | Highest cosine similarity to `taste` | "Because you saved/liked *X*", where X is the nearest saved or opened title |
| Something different | about 20% (6) | Medium similarity (between about the 40th and 70th percentile of similarity), from buckets or genres the user has engaged with least | "Something different" |
| Discover | about 10% (3) | Popular titles from buckets the profile hasn't touched, randomised | "Trending in *bucket*" |

- **Diversity:** re-rank each slot with MMR (λ about 0.7), so near-duplicates such as several Marvel films don't sit together. Interleave the slots so variety is spread through the page rather than appended at the end.
- **Exclusions:** titles already seen (opened or saved) or marked "Not interested" are excluded. Titles shown but not opened are lowered after they have been shown 3 times.
- **Adaptive exploration:** if the user opens or saves Discover or Something-different items, those titles enter `taste` through normal events, so the profile widens on its own. The exploration share stays at a minimum of 10%.
- **Infinite scroll:** page N excludes everything shown on pages before it in the session.

### 5.5 Other features

- **More like this:** the nearest neighbours of one title, with MMR.
- **Mood search:** embed the query with Gemini, then search by similarity, nudged slightly towards `taste` (about 0.8 query + 0.2 taste) so results feel personal. This is the only per-user Gemini call. Rate-limit it per IP (for example 10 per minute) to protect the quota.
- **Onboarding:**
  - Screen 1: genre and mood chips, covering both genres (Thriller, Comedy, Romance, Sci-fi, Horror, Crime, Animation) and formats or regions (K-drama, Anime, Bollywood, Sitcom, Hindi series).
  - Screen 2: a grid of about 40 popular titles biased towards the chosen chips. The user picks at least 3.
  - Then the user lands on the feed.
  - A "Reset my taste" option is available in settings.

### 5.6 Title details and where to watch (live, never stored)

When a card is opened, the server fetches TMDB live with one call that bundles the extra data:

```
/movie/{id}?append_to_response=watch/providers,credits
/tv/{id}?append_to_response=watch/providers,aggregate_credits
```

The server returns a trimmed object with:

- overview, genres, year, runtime or episode run time, rating and top 8 cast;
- for TV: `number_of_seasons`, `number_of_episodes`, `seasons[]` (name, air year, episode count, poster), `status` and `next_episode_to_air`;
- watch providers for the visitor's country, grouped as Stream (`flatrate`), Free (`free`/`ads`), Rent and Buy, with provider logos and the TMDB "watch" link.

Rules:

- **Country:** defaults to `IN`. A country selector in the header (stored in the browser) lets visitors change it. The server can also guess the country from the `Accept-Language` header.
- **Attribution:** TMDB's watch-provider data comes from JustWatch, and JustWatch must be credited wherever providers are shown ("Streaming data by JustWatch"). TMDB attribution stays in the footer.
- **No database:** details are cached only in server memory for a short time (about 6 h, at most about 1,000 entries, least-recently-used dropped first) to protect TMDB's rate limit. Nothing is written to disk or a database. Provider availability changes often, so a short cache keeps it fresh.
- **If TMDB is down,** the modal still shows the poster and title, with "Details unavailable, try again".

### 5.7 API (stateless JSON)

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/onboarding/titles?chips=…` | Titles for screen 2 |
| POST | `/api/feed` | body: profile + page → 30 cards with a reason and a slot |
| GET | `/api/titles/{type}/{id}?country=IN` | Full details: seasons, episodes, cast and where to watch (live) |
| GET | `/api/titles/{type}/{id}/similar` | More like this |
| POST | `/api/search` | body: query + profile → results |
| GET | `/api/info` | Catalogue size, model and TMDB load status |

### 5.8 Frontend

- Static HTML, CSS and JavaScript served by Spring Boot, as in Product Lens, with no build step.
- A masonry grid (CSS columns), poster-first cards and a hover overlay with Save and More like this.
- Clicking a card opens a details modal, which records the open and dwell events.
- A boards page, a search bar, an onboarding flow, light and dark mode, and a responsive layout.
- TMDB attribution in the footer.

### 5.9 Testing

- **Unit tests:** taste vector maths (weights, decay, negatives), slot allocation, MMR, exclusions, and that the profile widens after Discover saves.
- **Details mapping:** recorded TMDB JSON fixtures for a movie and a series map correctly to seasons and episodes, and to provider groups for a given country, including a country with no providers. This is tested without a network connection.
- **Web tests:** each endpoint, with a fake catalogue of about 50 titles with small vectors. No network.
- **Browser check:** the onboarding → feed → save → feed-changes flow, with screenshots for the README.

### 5.10 Deploy

- Dockerfile and `render.yaml`, as in Product Lens.
- Environment: `GEMINI_API_KEY` (already exists) and `TMDB_API_KEY` (new).
- Check memory use: about 3,000 vectors × 768–3,072 floats must fit in 512 MB with the JVM. If the embedding dimension is large, use output-dimension reduction (Gemini supports a smaller `outputDimensionality`) or quantisation.

## 6. Decisions from the review (my calls unless marked)

1. **Vectors in the public repo:** commit only TMDB IDs, media type, bucket and vectors. Embeddings are derived numeric features, not TMDB text or images, and this is common practice. *My call.* If Rohit prefers zero risk, the fallback is to keep `catalogue.json` out of git and give it to Render as a Secret File. The loader reads from a configurable path, so both work.
2. **Waking from sleep on Render:**
   - TMDB details load on demand per title, with an in-memory cache.
   - A warm-up loads the onboarding pool and the most popular titles in each bucket first, and the rest in the background.
   - If a title's details haven't loaded yet, the feed skips it.
   - The first visit after sleep shows a short "Waking up…" state.
   - There is no keep-alive ping, because Render free allows 750 hours a month per workspace, shared with Product Lens. *My call.*
3. **Embedding model fallback:**
   - Verify a Gemini embedding model with the key first.
   - If it isn't available, or the free quota can't embed about 3,000 titles in a day, switch both the catalogue and search queries to a local ONNX model (`all-MiniLM-L6-v2` through Spring AI Transformers, 384 dimensions). It needs no quota, but uses about 100–150 MB more RAM.
   - The same model must embed both the catalogue and the queries.
   - The catalogue can be built in several runs, since the builder resumes from a partial file.
   - *My call.*
4. **Moods:** mood chips (for example Feel-good, Dark & gritty, Mind-bending, Cozy, Epic, Romantic, Funny) are short descriptive phrases. They are embedded offline and stored in `catalogue.json` next to the titles. `genreSeed` is the mean of the chosen genre and bucket centroids plus the chosen mood-phrase vectors. *My call.*
5. **Ownership:** the GitHub account is `mee-akankshaa`, using the same Render account as Product Lens. Rohit or Akanksha creates `TMDB_API_KEY`. *Answered in conversation.*
6. **Release scope (decided by Rohit): two phases.**
   - **Phase 1, released live first:** the catalogue builder; the runtime catalogue with on-demand TMDB details; onboarding (chips + pick at least 3); the "For you" feed with reason labels, MMR, exclusions and learning from open, dwell, save and not-interested events; More like this; the full details modal (where to watch with a country selector, seasons and episodes, description and cast); the "Your taste" panel; Save (a single default "Saved" list); README; deploy.
   - **Phase 2:** "Something different" and "Discover" slots with adaptive exploration, mood search with a rate limit, multiple boards, and dark mode.
   - Phase 1 code must leave room for the slot mix. The feed service returns slot-tagged cards from day one, with only the "For you" slot filled.
7. **Name (decided by Rohit):** BingeBoard. Repo: `mee-akankshaa/bingeboard`.

## 7. Left to the builder

- The exact TMDB filters and vote thresholds per bucket, and the keyword source.
- The vector index implementation (`SimpleVectorStore` or a raw matrix), and the embedding dimension.
- Final weights and thresholds, tuned by trying the app.
- The visual design details, within the Pinterest-like, poster-first direction.
