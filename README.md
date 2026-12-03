# BingeBoard

**An AI board of movies and series that learns your taste.** It works like Pinterest, but for what to watch next. You tell it what you're in the mood for and pick a few shows you loved, then it fills a poster board for you. It keeps learning from what you open, linger on, save or reject. Every card says *why* it's there ("Because you saved Dark"), and every title shows where to watch it, its seasons and episodes, its story and its cast.

Built with **Java 21, Spring Boot 4 and Spring AI** (embeddings from the open-source `nomic-embed-text` model via Ollama). It's a portfolio project.

> **Project status**
> - **Live:** **[bingeboard-osgm.onrender.com](https://bingeboard-osgm.onrender.com)** (free Render instance: the first visit after a quiet spell takes about a minute to wake up).
> - **Phase 1:** complete. 96 automated tests pass.
> - **Catalogue:** 2,826 real titles from TMDB across 8 sections, embedded with a local open-source model.
> - **Screenshots:** taken from the real app with the real catalogue and live TMDB data, with 16 automated browser checks passing on desktop and mobile.

---

## Screenshots

| Onboarding: pick a mood | Onboarding: pick shows you loved |
|---|---|
| ![Onboarding moods](docs/screenshots/01-onboarding-moods.png) | ![Onboarding picks](docs/screenshots/02-onboarding-picks.png) |

| Your board (every card says why) | Details: where to watch, seasons, next episode |
|---|---|
| ![Feed](docs/screenshots/03-feed.png) | ![Details](docs/screenshots/04-details.png) |

| "Your taste": what the AI learned | Saved |
|---|---|
| ![Your taste](docs/screenshots/05-your-taste.png) | ![Saved](docs/screenshots/06-saved.png) |

| More like this | When the data source is down |
|---|---|
| ![More like this](docs/screenshots/07-more-like-this.png) | ![Outage fallback](docs/screenshots/10-outage-fallback.png) |

| Mobile board | Mobile details |
|---|---|
| <img src="docs/screenshots/08-mobile-feed.png" width="300"> | <img src="docs/screenshots/09-mobile-details.png" width="300"> |

---

## What it does

1. **Onboarding:** asks what you're in the mood for.
   - Pick genres (Thriller, Comedy…), moods (Feel-good, Dark & gritty, Mind-bending…) and regions (K-drama, Anime, Hindi series, Sitcoms…).
   - Then tap at least 3 posters you loved, from a grid shaped by those choices.
2. **"For you" board:** a Pinterest-style masonry of posters, ranked for you.
   - Infinite scroll.
   - Each card carries a small "ticket stub" with the reason it was picked.
3. **Learns as you go:** opening a title, staying on it 8 seconds or more, saving it, or saying *Not interested* all shift what comes next. Recent behaviour counts more than old behaviour.
4. **Variety, not an echo chamber:** results are diversified with MMR, so ten near-identical titles don't fill the board.
5. **Details, fetched live and never stored:**
   - where to watch (Stream / Free / Rent / Buy, per country, with logos);
   - seasons and episodes, with a season list;
   - whether the show is still running, and the next episode date;
   - story, cast, rating.
6. **More like this:** the nearest titles by *meaning*, not just by genre tag.
7. **Your taste panel:** shows what BingeBoard has learned ("you like Comedy · Feel-good · Thriller, mostly K-drama and Indian series").
8. **Private by design:** your profile lives in your own browser (`localStorage`). The server keeps nothing about you.

---

## Tech stack, and why

| Layer | Choice | Why |
|---|---|---|
| Language | **Java 21** | Records for clean data types, and **virtual threads** to fetch many title cards in parallel without a thread pool to tune. |
| Framework | **Spring Boot 4.2** | REST API, validation, configuration, ProblemDetail errors, and an embedded server in one runnable JAR. |
| AI | **Spring AI 2.1** + **Ollama** running **`nomic-embed-text`** (768 dimensions) | Turns each title's story, genres, keywords, language and country into a "meaning vector". The open-source model runs locally, once, at build time: free, with no rate limit and no API key. Spring AI's `EmbeddingModel` keeps the code provider-neutral, so switching provider is a dependency and two properties. |
| Recommendation maths | Plain Java (cosine similarity, weighted taste vector, MMR) | About 3,000 vectors fit in memory, so a brute-force scan takes milliseconds. No vector database to run or pay for. |
| Title data | **TMDB API** (watch providers by **JustWatch**) | The one free source with movies *and* series, posters, seasons, and where-to-watch per country. |
| JSON | **Jackson 3** | Spring Boot 4's default. |
| HTTP client | Spring `RestClient` on the JDK `HttpClient` | Simple, with explicit timeouts. |
| Frontend | **Vanilla HTML, CSS and JS** (ES modules) | No build step. CSS columns give the masonry layout, `<dialog>` the details modal, and `IntersectionObserver` the infinite scroll. |
| Design | Dark "late-night cinema" theme, *Instrument Serif* + *Manrope*, amber accent, film grain | Gives the board its own identity instead of a template look. |
| Tests | JUnit 5, AssertJ, Mockito, Spring `@WebMvcTest`, Playwright (browser checks) | 96 automated tests, plus 16 end-to-end browser checks at 1366 px and 390 px. |
| Deploy | Docker (multi-stage, non-root) + **Render** Blueprint (free plan) | Runs in about **250 MB of a 512 MB** container with the full catalogue loaded (measured). |

---

## How it works

### Workflow

```mermaid
flowchart LR
    subgraph Offline["Once, offline: build the catalogue"]
        A[TMDB discover<br/>8 sections] --> B[Title text:<br/>story, genres, keywords,<br/>language, country]
        B --> C[Spring AI + Ollama<br/>nomic-embed-text, 768-d]
        C --> D[(catalogue.json<br/>IDs + vectors only)]
    end

    subgraph Browser["In the browser"]
        P[(localStorage profile:<br/>chips, events, saves)]
    end

    subgraph Server["Spring Boot server (stateless)"]
        T[Taste vector<br/>weights + 7-day decay]
        S[Score every title<br/>cosine − penalties]
        M[MMR diversify<br/>λ = 0.7]
        F[Fill page with live cards<br/>drop missing or posterless]
    end

    D --> S
    P -- POST /api/feed --> T --> S --> M --> F
    F -- cards + reasons + taste --> Browser
    Browser -- GET /api/titles/tv/123 --> L[Live TMDB details<br/>6 h memory cache]
```

### The self-learning taste vector

Every action becomes a weighted vote for that title's meaning vector:

| Action | Weight |
|---|---|
| Picked in onboarding / Saved | 3.0 |
| Stayed on the details 8 s or more | 1.5 |
| Opened the details | 1.0 |
| Un-saved | cancels the save |
| Not interested | goes into a separate **negative** vector |

```
age weight  = 0.5 ^ (age in days / 7)        # a week-old action counts half
positive    = normalise( Σ weight · age weight · vector(title)  +  seedWeight · seed )
seedWeight  = 3 / (1 + positive events / 5)  # onboarding choices fade as real behaviour builds up
score(t)    = cos(t, positive) − 0.5 · max(0, cos(t, negative)) − 0.05 · max(0, timesShown − 2)
```

The top 200 by score are diversified with **Maximal Marginal Relevance** (λ 0.7). Each step picks the title that is relevant *and* not too similar to what's already on the page.

**Reasons:** the title you saved or opened that is nearest to the card gives "Because you saved / viewed X". With no history, the nearest chosen chip gives "Matches your taste: Thriller". With nothing at all, the reason is "Popular on BingeBoard", with titles taken round-robin across every section.

**Your taste:** the 3 genre or mood labels closest to your taste vector, and the 2 sections you engage with most.

### Data and licensing

- The repo stores **only TMDB IDs and embedding vectors**: no titles, stories or posters. Vectors are float16 and base64-encoded.
- Everything you see is fetched live and held only in memory:
  - details for 6 hours (at most 1,000 titles, trimmed to the fields the page shows);
  - cards for 24 hours (at most 4,000).
- The page credits TMDB ("This product uses the TMDB API but is not endorsed or certified by TMDB") and JustWatch for streaming data.

### Main API

| Method | Path | Returns |
|---|---|---|
| `POST` | `/api/feed` | Body `{profile, exclude, size ≤ 60}`. Returns `{cards[{title, key, slot, reason}], hasMore, taste{likes, regions}}`. |
| `GET` | `/api/onboarding/chips` | The genre, mood and region chips. |
| `GET` | `/api/onboarding/titles?chips=kdrama,comedy` | 40 posters for step 2. |
| `GET` | `/api/titles/{type}/{id}?country=IN` | Live details with where to watch. 404 if the title isn't in the catalogue, 502 "Details unavailable, try again" if TMDB fails. |
| `GET` | `/api/titles/{type}/{id}/similar` | More like this. |
| `GET` | `/api/info` | Catalogue size, model and cache stats (the health check). |

---

## Challenges and how they were solved

| # | Challenge | Fix |
|---|---|---|
| 1 | **The first embedding provider, Gemini's free tier, allows only about 1,000 embeddings a day**, and the catalogue has about 2,800 titles. The build stopped at 900 titles, all from the first four sections. | Moved the one-off build to the open-source `nomic-embed-text` model on a local Ollama: free, no limit, the whole catalogue in about 11 minutes. The builder still embeds in batches of 100 and saves progress after every batch with an atomic tmp-file-and-rename, so an interrupted build resumes where it stopped. It refuses to resume with a different model or dimension, so two vector spaces never mix. For rate-limited hosted APIs, `MAX_NEW_TITLES` caps one run and fills the emptiest sections first. |
| 2 | **TMDB's terms on storing data are unclear.** | Store only IDs and vectors. Fetch every visible detail live into memory-only caches with a time limit and a size cap. |
| 3 | **The web app crashed at startup without an AI key.** Spring AI's auto-configuration wanted provider settings even though the site never embeds anything. | Embeddings are only needed to *build* the catalogue, so the web app turns every Spring AI model off (`spring.ai.model.*=none`) and only the `build-catalogue` profile switches embeddings on. The live site needs no AI key or AI server at all. |
| 4 | **A slow TMDB could freeze the whole app** (found in code review). No timeouts and unbounded waits meant 20 stalled calls held every connection permit. | 3 s connect and 5 s read timeouts, a permit wait with a limit, and a limit on parallel card fetches. A test with a socket that never answers proves it fails fast. |
| 5 | **One giant JSON body could exhaust 512 MB of memory.** | A 256 KB request-body filter (413), size limits on events (1,000), chips (50), `shown` (2,000) and `exclude` (5,000), then the 200-event cap in the taste builder. |
| 6 | **A hostile timestamp crashed the feed.** `Long.MIN_VALUE` overflowed the age into NaN, and MMR then picked index −1. | Timestamps are clamped to the last 365 days and future times to now. MMR treats NaN scores as lowest. Events with no timestamp are ignored instead of rejecting the request. |
| 7 | **The details cache could be used to fill memory**: any TMDB ID was accepted and full raw responses were cached. | Only catalogue titles are served (otherwise 404). Cached JSON is trimmed to top-8 cast with no crew before storing. |
| 8 | **During an outage the UI said "You've seen everything, reset your taste"**, and that would wipe the user's profile. | The server returns 503 "Titles unavailable, try again" when titles remain but no card could be fetched. The UI shows that "seen it all" text only when `hasMore` is false. The details modal falls back to the poster and title it already has, with a Try again button. |
| 9 | **Infinite scroll stalled after a short page**, because the scroll sentinel never left the screen so the observer never fired again. | After each page, check the sentinel's position by hand and load again if it's still near the screen. |
| 10 | **XSS through TMDB strings.** | Every string is HTML-escaped. Image paths must match `/[A-Za-z0-9._-]+` and links must be `https://`, both checked on the server, so nothing can break out of a CSS `url()` or `href`. |
| 11 | **Popular anime films landed in "Global movies"**, because sections claimed shared titles in declaration order. | Sections fill in a fixed order, specific ones (Anime, K-drama, Indian…) first. |
| 12 | **Warm-up and the first visitor fetched the same card twice.** | The TTL cache is single-flight: concurrent requests for one key share one load, and a failed load isn't cached. |
| 13 | **Spring Initializr generated `4.2.0.RELEASE`**, which doesn't exist on Maven Central. | Pinned to `4.2.0`. |
| 14 | **A CSS `display:flex` overrode the `hidden` attribute**, so every state showed at once. | `[hidden]{display:none!important}`. |
| 15 | **The real catalogue build failed with "TMDB busy"**: each batch fired 100 parallel fetches at a client that allows 20, and queued calls gave up after 5 s. | The builder fetches at most 10 titles at a time. A test that fails without the fix checks the limit. |
| 16 | **One slow TMDB response aborted the whole build.** | I/O errors are retried up to 3 times with a short back-off. Tested. |
| 17 | **The TMDB key must never be public.** A v3 key travels in the request URL, which Spring puts into I/O error messages and so into logs. | The key is read from an environment variable or a git-ignored `.env` file, and I/O error messages have the key replaced with `***` before they are logged. |

The whole branch was also reviewed by a separate AI reviewer. It found 0 critical, 5 important and 8 minor issues, and all 13 are fixed above, each with a test that failed first. Fixes 15 and 16 also came with tests that fail without them.

---

## Limitations (honest list)

- **Where-to-watch data is only as fresh as JustWatch's data on TMDB**, and is per country.
- **Free Render instances sleep after 15 minutes**, so the first visit after a nap takes about a minute ("Waking up BingeBoard…" is shown).
- **Profiles are per browser.** There are no accounts, so clearing site data resets your taste.
- **Content-based only:** it doesn't yet learn from what *other* users like (no collaborative filtering).

## Roadmap (Phase 2)

- **Feed slots:** 70% *For you*, 20% *Something different* (near your taste but from sections you rarely see) and 10% *Discover*. The `Slot` field is already in the API.
- **Mood search:** "something like Breaking Bad but lighter", embedded with Spring AI on the fly.
- **More:** multiple boards, light/dark toggle, and a share-a-board link.

---

## Run it

**Requirements:** JDK 21 (the Maven wrapper is included) and a free TMDB key: either the v4 *API Read Access Token* (`eyJ...`, sent as a Bearer header) or the v3 *API Key* (sent as `api_key`). Both work.

Put the key in a `.env` file in the project root. It is git-ignored and Docker-ignored, and the app reads it on start:

```bash
echo "TMDB_TOKEN=your-key" > .env
```

```bash
# 1. Build the catalogue once (about 11 min; resumable). Needs a local Ollama with the embedding model:
docker run -d --name ollama -p 127.0.0.1:11434:11434 ollama/ollama
docker exec ollama ollama pull nomic-embed-text
./mvnw spring-boot:run -Dspring-boot.run.profiles=build-catalogue

# 2. Run the app
./mvnw spring-boot:run
# open http://localhost:8080

# 3. Tests (no keys needed)
./mvnw test
```

Keys come only from environment variables or the git-ignored `.env`. None is committed to this repo.

**Deploy to Render:** create a Web Service from this repo (Docker runtime, free plan) or use the `render.yaml` Blueprint, and set `TMDB_TOKEN` in the service's environment. The live site does not need Ollama or any AI key.

## Project layout

```
src/main/java/dev/akanksha/bingeboard/
  catalogue/        Catalogue, codec (float16 vectors), vector maths, config
  catalogue/build/  offline builder: TMDB discover → Spring AI (Ollama) embeddings → catalogue.json
  tmdb/             TMDB client (timeouts, rate cap), mapper, live caches, warm-up
  reco/             taste vector, feed scoring, MMR, More like this, onboarding
  web/              REST controllers, error handling, request-size filter
src/main/resources/static/   index.html, styles.css, app.js, profile.js
```

## Credits

- Title data and images: [TMDB](https://www.themoviedb.org). *This product uses the TMDB API but is not endorsed or certified by TMDB.*
- Streaming availability: JustWatch, via TMDB.
- Embeddings: [`nomic-embed-text`](https://ollama.com/library/nomic-embed-text) (Nomic AI, Apache 2.0) via Ollama and Spring AI.

Built by **Akanksha Dubey**.
