import { Profile } from "./profile.js";

const $ = (s, root = document) => root.querySelector(s);
const PAGE = 30;
const DWELL_MS = 8000;
const COUNTRIES = [
  ["IN", "India"], ["US", "United States"], ["GB", "United Kingdom"], ["CA", "Canada"], ["AU", "Australia"],
  ["KR", "South Korea"], ["JP", "Japan"], ["DE", "Germany"], ["FR", "France"], ["BR", "Brazil"],
  ["AE", "UAE"], ["SG", "Singapore"],
];
const GROUPS = [["GENRE", "Genres"], ["MOOD", "Moods"], ["BUCKET", "Formats & regions"]];

const state = {
  view: "feed",            // feed | saved | similar
  shownThisSession: [],    // keys already on the feed, sent as `exclude`
  hasMore: true,
  loading: false,
  taste: null,
  cardCache: new Map(),    // key -> TitleCard, for the Saved tab and reasons
};

/* ---------- API ---------- */

let firstRequest = true;
async function api(path, options = {}) {
  let wakeTimer;
  if (firstRequest) wakeTimer = setTimeout(() => ($("#waking").hidden = false), 3000);
  try {
    const res = await fetch(path, {
      ...options,
      headers: { "Content-Type": "application/json", ...(options.headers || {}) },
    });
    if (!res.ok) {
      let detail = "Something went wrong";
      try { detail = (await res.json()).detail || detail; } catch (_) { /* not JSON */ }
      throw Object.assign(new Error(detail), { status: res.status });
    }
    return await res.json();
  } finally {
    clearTimeout(wakeTimer);
    firstRequest = false;
    $("#waking").hidden = true;
  }
}

const keyOf = (c) => `${c.type}:${c.id}`;
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (ch) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[ch]));
const icon = (id) => `<svg class="icon" aria-hidden="true"><use href="#${id}"/></svg>`;

function toast(msg) {
  const t = $("#toast");
  t.textContent = msg;
  t.hidden = false;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => (t.hidden = true), 2200);
}

/* ---------- Onboarding ---------- */

async function startOnboarding() {
  $("#app").hidden = true;
  $("#onboarding").hidden = false;
  $("#ob-chips").hidden = false;
  $("#ob-picks").hidden = true;
  const chips = await api("/api/onboarding/chips");
  const chosen = new Set(Profile.get().chips);
  $("#chip-groups").innerHTML = GROUPS.map(([kind, label]) => {
    const list = chips.filter((c) => c.kind === kind);
    if (!list.length) return "";
    return `<div class="chip-group"><h3>${label}</h3><div class="chips">${list.map((c) =>
      `<button class="chip" data-key="${esc(c.key)}" aria-pressed="${chosen.has(c.key)}">${esc(c.label)}</button>`).join("")}</div></div>`;
  }).join("");
  const sync = () => ($("#ob-next").disabled = !$("#chip-groups").querySelector('[aria-pressed="true"]'));
  $("#chip-groups").onclick = (e) => {
    const b = e.target.closest(".chip");
    if (!b) return;
    b.setAttribute("aria-pressed", b.getAttribute("aria-pressed") !== "true");
    sync();
  };
  sync();
  $("#ob-next").onclick = () => {
    const keys = [...$("#chip-groups").querySelectorAll('[aria-pressed="true"]')].map((b) => b.dataset.key);
    Profile.setChips(keys);
    showPicks(keys);
  };
}

async function showPicks(chips) {
  $("#ob-chips").hidden = true;
  $("#ob-picks").hidden = false;
  window.scrollTo(0, 0);
  const grid = $("#pick-grid");
  grid.innerHTML = `<div class="loading"><span></span><span></span><span></span></div>`;
  let titles = [];
  try {
    titles = await api(`/api/onboarding/titles?chips=${encodeURIComponent(chips.join(","))}`);
  } catch (e) {
    grid.innerHTML = `<p class="empty">${esc(e.message)}</p>`;
    return;
  }
  titles.forEach((t) => state.cardCache.set(keyOf(t), t));
  grid.innerHTML = titles.map((t) => `
    <button class="pick" data-key="${keyOf(t)}" aria-pressed="false">
      <img src="${esc(t.posterUrl)}" alt="" loading="lazy">
      <span class="pick-title">${esc(t.title)}</span>
    </button>`).join("");
  const picked = new Set();
  const sync = () => {
    const n = picked.size;
    $("#pick-count").textContent = n >= 3 ? `${n} picked. Nice taste.` : `Pick at least 3 (${n} so far)`;
    $("#ob-done").disabled = n < 3;
  };
  grid.onclick = (e) => {
    const b = e.target.closest(".pick");
    if (!b) return;
    const k = b.dataset.key;
    picked.has(k) ? picked.delete(k) : picked.add(k);
    b.setAttribute("aria-pressed", picked.has(k));
    sync();
  };
  sync();
  $("#ob-back").onclick = startOnboarding;
  $("#ob-done").onclick = () => {
    picked.forEach((k) => Profile.record(k, "PICK"));
    Profile.finishOnboarding();
    startApp();
  };
}

/* ---------- Board ---------- */

function cardHtml(card, i) {
  const t = card.title;
  const k = card.key;
  const saved = Profile.isSaved(k);
  return `
  <article class="card" data-key="${esc(k)}" style="--i:${i % PAGE}" tabindex="0" aria-label="${esc(t.title)}">
    <div class="poster">
      <img src="${esc(t.posterUrl)}" alt="" loading="lazy">
      ${saved ? `<svg class="save-flag" aria-label="Saved"><use href="#i-saved"/></svg>` : ""}
      <div class="actions">
        <button class="icon-btn ${saved ? "on" : ""}" data-act="save" aria-label="${saved ? "Remove from saved" : "Save"}" title="Save">${icon(saved ? "i-saved" : "i-save")}</button>
        <button class="icon-btn" data-act="similar" aria-label="More like this" title="More like this">${icon("i-similar")}</button>
        <button class="icon-btn" data-act="hide" aria-label="Not interested" title="Not interested">${icon("i-hide")}</button>
      </div>
    </div>
    <div class="meta">
      <h3>${esc(t.title)} ${t.year ? `<span class="year">${t.year}</span>` : ""}</h3>
      ${card.reason ? `<span class="stub">${esc(card.reason)}</span>` : ""}
    </div>
  </article>`;
}

function appendCards(cards) {
  const board = $("#board");
  const start = board.children.length;
  cards.forEach((c) => state.cardCache.set(c.key, c.title));
  board.insertAdjacentHTML("beforeend", cards.map((c, i) => cardHtml(c, start + i)).join(""));
  board.querySelectorAll("img:not([data-fb])").forEach((img) => {
    img.dataset.fb = "1";
    img.addEventListener("error", () => {
      const title = img.closest("[aria-label]")?.getAttribute("aria-label") || "";
      img.replaceWith(Object.assign(document.createElement("div"), { className: "fallback", textContent: title }));
    }, { once: true });
  });
}

function setView(view, title = "") {
  state.view = view;
  document.querySelectorAll(".tab").forEach((t) => t.setAttribute("aria-pressed", t.dataset.view === view));
  $("#view-head").hidden = view !== "similar";
  $("#view-title").textContent = title;
  $("#board").innerHTML = "";
  $("#empty").hidden = true;
  window.scrollTo(0, 0);
}

async function loadFeed(reset = false) {
  if (state.loading || (!reset && !state.hasMore) || state.view !== "feed") return;
  if (reset) {
    setView("feed");
    state.shownThisSession = [];
    state.hasMore = true;
  }
  state.loading = true;
  $("#loading").hidden = false;
  try {
    const page = await api("/api/feed", {
      method: "POST",
      body: JSON.stringify({ profile: Profile.profile(), exclude: state.shownThisSession, size: PAGE }),
    });
    if (state.view !== "feed") return;
    const keys = page.cards.map((c) => c.key);
    state.shownThisSession.push(...keys);
    Profile.markShown(keys);
    state.hasMore = page.hasMore;
    state.taste = page.taste;
    renderTaste();
    appendCards(page.cards);
    if (!$("#board").children.length && !page.hasMore) {
      $("#empty").textContent = "You've seen the whole board. Reset your taste to start over.";
      $("#empty").hidden = false;
    }
  } catch (e) {
    toast(e.status === 503 ? "Titles are slow to load right now. Scroll again in a moment." : e.message);
    state.retryAfterError = true;
  } finally {
    state.loading = false;
    $("#loading").hidden = true;
  }
  // A short page leaves the sentinel on screen, so the observer won't fire again: check by hand.
  if (!state.retryAfterError && state.hasMore && state.view === "feed" && sentinelNear()) loadFeed();
  state.retryAfterError = false;
}

function sentinelNear() {
  return $("#sentinel").getBoundingClientRect().top < window.innerHeight + 800;
}

async function showSaved() {
  setView("saved");
  const keys = Profile.get().saved;
  if (!keys.length) {
    $("#empty").textContent = "Nothing saved yet. Tap the bookmark on any poster.";
    $("#empty").hidden = false;
    return;
  }
  $("#loading").hidden = false;
  const country = Profile.get().country;
  const cards = await Promise.all(keys.map(async (k) => {
    if (state.cardCache.has(k)) return { key: k, title: state.cardCache.get(k), reason: "" };
    const [type, id] = k.split(":");
    try {
      const d = await api(`/api/titles/${type}/${id}?country=${country}`);
      return { key: k, title: { id: d.id, type: d.type, title: d.title, year: d.year, posterUrl: d.posterUrl }, reason: "" };
    } catch (_) { return null; }
  }));
  $("#loading").hidden = true;
  if (state.view === "saved") appendCards(cards.filter(Boolean));
}

async function showSimilar(key) {
  const title = state.cardCache.get(key)?.title || "this";
  setView("similar", `More like ${title}`);
  $("#loading").hidden = false;
  try {
    const [type, id] = key.split(":");
    const cards = await api(`/api/titles/${type}/${id}/similar?size=30`);
    if (state.view === "similar") appendCards(cards);
  } catch (e) {
    toast(e.message);
  } finally {
    $("#loading").hidden = true;
  }
}

function toggleSave(key) {
  const now = Profile.toggleSave(key);
  toast(now ? "Saved. BingeBoard will show more like this." : "Removed from saved");
  updateSavedCount();
  document.querySelectorAll(`.card[data-key="${CSS.escape(key)}"]`).forEach((el) => {
    const card = { key, title: state.cardCache.get(key), reason: el.querySelector(".stub")?.textContent || "" };
    const tmp = document.createElement("div");
    tmp.innerHTML = cardHtml(card, 0);
    const fresh = tmp.firstElementChild;
    fresh.style.animation = "none";
    if (state.view === "saved" && !now) fresh.classList.add("leaving");
    el.replaceWith(fresh);
    if (fresh.classList.contains("leaving")) setTimeout(() => fresh.remove(), 300);
  });
  return now;
}

function notInterested(key) {
  Profile.record(key, "NOT_INTERESTED");
  if (Profile.isSaved(key)) toggleSave(key);
  document.querySelectorAll(`.card[data-key="${CSS.escape(key)}"]`).forEach((el) => {
    el.classList.add("leaving");
    setTimeout(() => el.remove(), 300);
  });
  toast("Got it. Fewer titles like this.");
}

/* ---------- Details ---------- */

let dwellTimer;
async function openDetails(key) {
  const dialog = $("#details");
  const body = $("#d-body");
  const [type, id] = key.split(":");
  dialog.dataset.key = key;
  Profile.record(key, "OPEN");
  clearTimeout(dwellTimer);
  dwellTimer = setTimeout(() => { if (dialog.open) Profile.record(key, "DWELL"); }, DWELL_MS);
  body.innerHTML = `<div class="d-loading">Loading details…</div>`;
  if (!dialog.open) dialog.showModal();
  await renderDetails(key, type, id, Profile.get().country);
}

async function renderDetails(key, type, id, country) {
  const body = $("#d-body");
  let d;
  try {
    d = await api(`/api/titles/${type}/${id}?country=${country}`);
  } catch (e) {
    // TMDB is down: still show what we know from the card (spec 5.6), with a retry.
    const c = state.cardCache.get(key);
    body.innerHTML = c ? `
      <div class="d-main d-fallback">
        <div>${c.posterUrl ? `<img class="d-poster" src="${esc(c.posterUrl)}" alt="">` : `<div class="d-poster"></div>`}</div>
        <div>
          <h2 id="d-title" class="d-title">${esc(c.title)}</h2>
          <div class="d-facts">${c.year ? `<span>${c.year}</span>` : ""}<span>${type === "tv" ? "Series" : "Movie"}</span></div>
          <p class="cast">${esc(e.message)}</p>
          <div class="d-buttons"><button class="btn" id="d-retry">Try again</button></div>
        </div>
      </div>` : `<div class="d-loading">${esc(e.message)}<br><br><button class="btn" id="d-retry">Try again</button></div>`;
    $("#d-retry").onclick = () => renderDetails(key, type, id, country);
    return;
  }
  if ($("#details").dataset.key && $("#details").dataset.key !== key) return;
  state.cardCache.set(key, { id: d.id, type: d.type, title: d.title, year: d.year, posterUrl: d.posterUrl });
  const saved = Profile.isSaved(key);
  const facts = [
    d.year,
    type === "tv" ? "Series" : "Movie",
    d.seasons ? `${d.seasons} season${d.seasons > 1 ? "s" : ""} · ${d.episodes} episodes` : null,
    d.runtimeMinutes ? (type === "tv" ? `~${d.runtimeMinutes} min/ep` : `${Math.floor(d.runtimeMinutes / 60)}h ${d.runtimeMinutes % 60}m`) : null,
  ].filter(Boolean);
  const p = d.providers || {};
  const groups = [["Stream", p.stream], ["Free", p.free], ["Rent", p.rent], ["Buy", p.buy]].filter(([, l]) => l && l.length);
  const countryName = (COUNTRIES.find(([c]) => c === country) || [country, country])[1];
  body.innerHTML = `
    <div class="d-hero" style="${d.backdropUrl ? `background-image:url('${esc(d.backdropUrl)}')` : ""}"></div>
    <div class="d-main">
      <div>${d.posterUrl ? `<img class="d-poster" src="${esc(d.posterUrl)}" alt="">` : `<div class="d-poster"></div>`}</div>
      <div>
        <h2 id="d-title" class="d-title">${esc(d.title)}</h2>
        <div class="d-facts">
          ${d.rating ? `<span class="rating">${icon("i-star")}${d.rating.toFixed(1)}</span>` : ""}
          ${facts.map((f) => `<span>${esc(f)}</span>`).join("<span aria-hidden='true'>·</span>")}
          ${(d.genres || []).map((g) => `<span class="pill">${esc(g)}</span>`).join("")}
        </div>
        <div class="d-buttons">
          <button class="btn ${saved ? "on" : ""}" data-act="save">${icon(saved ? "i-saved" : "i-save")}${saved ? "Saved" : "Save"}</button>
          <button class="btn" data-act="similar">${icon("i-similar")}More like this</button>
          <button class="btn btn-ghost" data-act="hide">${icon("i-hide")}Not interested</button>
        </div>

        <div class="d-section">
          <h4>Where to watch
            <select id="d-country" aria-label="Country">${COUNTRIES.map(([c, n]) =>
              `<option value="${c}" ${c === country ? "selected" : ""}>${n}</option>`).join("")}</select>
          </h4>
          ${groups.length ? `<div class="providers">${groups.map(([label, list]) => `
            <div class="prov-row"><span class="label">${label}</span>${list.map((pr) => `
              <a class="prov" href="${esc(p.link || "#")}" target="_blank" rel="noopener">
                ${pr.logoUrl ? `<img src="${esc(pr.logoUrl)}" alt="">` : ""}${esc(pr.name)}</a>`).join("")}</div>`).join("")}</div>`
            : `<p class="cast">Not available to stream in ${esc(countryName)}.</p>`}
          <p class="credit">Streaming data by JustWatch</p>
        </div>

        ${type === "tv" && d.seasonList && d.seasonList.length ? `
        <div class="d-section">
          <h4>${d.seasons} season${d.seasons > 1 ? "s" : ""} · ${d.episodes} episodes
            ${d.status ? `<span>${esc(d.status)}${d.nextEpisodeDate ? ` · Next episode ${esc(formatDate(d.nextEpisodeDate))}` : ""}</span>` : ""}</h4>
          <div class="seasons">${d.seasonList.map((s) => `
            <div class="season">${s.posterUrl ? `<img src="${esc(s.posterUrl)}" alt="" loading="lazy">` : `<span class="ph"></span>`}
              <strong>${esc(s.name)}</strong>${[s.year, s.episodes ? `${s.episodes} eps` : null].filter(Boolean).join(" · ")}</div>`).join("")}</div>
        </div>` : ""}

        ${d.overview ? `<div class="d-section"><h4>Story</h4><p class="story">${esc(d.overview)}</p></div>` : ""}
        ${d.cast && d.cast.length ? `<div class="d-section"><h4>Cast</h4><p class="cast">${d.cast.map(esc).join(", ")}</p></div>` : ""}
      </div>
    </div>`;
  $("#d-country").onchange = (e) => {
    Profile.setCountry(e.target.value);
    $("#country").value = e.target.value;
    renderDetails(key, type, id, e.target.value);
  };
  body.querySelector(".d-buttons").onclick = (e) => {
    const act = e.target.closest("[data-act]")?.dataset.act;
    if (act === "save") {
      const now = toggleSave(key);
      const b = e.target.closest("button");
      b.classList.toggle("on", now);
      b.innerHTML = `${icon(now ? "i-saved" : "i-save")}${now ? "Saved" : "Save"}`;
    } else if (act === "similar") {
      closeDetails();
      showSimilar(key);
    } else if (act === "hide") {
      closeDetails();
      notInterested(key);
    }
  };
}

function formatDate(iso) {
  const d = new Date(iso + "T00:00:00");
  return isNaN(d) ? iso : d.toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" });
}

function closeDetails() {
  clearTimeout(dwellTimer);
  const dialog = $("#details");
  if (dialog.open) dialog.close();
}

/* ---------- Taste panel ---------- */

function renderTaste() {
  const t = state.taste;
  const text = $("#taste-text");
  if (!t || !t.likes.length) {
    text.textContent = "Open and save a few titles and I'll start learning what you like.";
    $("#taste-regions").textContent = "";
    return;
  }
  text.innerHTML = `BingeBoard AI has learned you like: ${t.likes.map((l) => `<strong>${esc(l)}</strong>`).join(" · ")}`;
  $("#taste-regions").textContent = t.regions.length ? `Mostly from: ${t.regions.join(" and ")}` : "";
}

function updateSavedCount() {
  const n = Profile.get().saved.length;
  $("#saved-count").textContent = n ? n : "";
}

/* ---------- Wiring ---------- */

function startApp() {
  $("#onboarding").hidden = true;
  $("#app").hidden = false;
  updateSavedCount();
  renderTaste();
  loadFeed(true);
}

function init() {
  const sel = $("#country");
  sel.innerHTML = COUNTRIES.map(([c, n]) => `<option value="${c}">${c} · ${n}</option>`).join("");
  sel.value = Profile.get().country;
  sel.onchange = () => Profile.setCountry(sel.value);

  $("#board").addEventListener("click", (e) => {
    const card = e.target.closest(".card");
    if (!card) return;
    const act = e.target.closest("[data-act]")?.dataset.act;
    const key = card.dataset.key;
    if (act === "save") toggleSave(key);
    else if (act === "similar") showSimilar(key);
    else if (act === "hide") notInterested(key);
    else openDetails(key);
  });
  $("#board").addEventListener("keydown", (e) => {
    if (e.key === "Enter" && e.target.classList.contains("card")) openDetails(e.target.dataset.key);
  });

  document.querySelectorAll(".tab").forEach((tab) => (tab.onclick = () => {
    if (tab.dataset.view === "saved") showSaved(); else loadFeed(true);
  }));
  $("#view-back").onclick = () => loadFeed(true);
  $("#logo").onclick = (e) => { e.preventDefault(); loadFeed(true); };

  $("#taste-btn").onclick = () => {
    const panel = $("#taste-panel");
    panel.hidden = !panel.hidden;
    $("#taste-btn").setAttribute("aria-expanded", !panel.hidden);
  };
  document.addEventListener("click", (e) => {
    const panel = $("#taste-panel");
    if (!panel.hidden && !panel.contains(e.target) && !e.target.closest("#taste-btn")) {
      panel.hidden = true;
      $("#taste-btn").setAttribute("aria-expanded", "false");
    }
  });
  $("#reset").onclick = () => {
    Profile.reset();
    $("#taste-panel").hidden = true;
    state.taste = null;
    startOnboarding();
  };

  $("#d-close").onclick = closeDetails;
  $("#details").addEventListener("close", () => clearTimeout(dwellTimer));
  $("#details").addEventListener("click", (e) => { if (e.target.id === "details") closeDetails(); });

  new IntersectionObserver((entries) => {
    if (entries.some((en) => en.isIntersecting) && state.view === "feed") loadFeed();
  }, { rootMargin: "800px" }).observe($("#sentinel"));

  if (Profile.get().onboarded) startApp(); else startOnboarding().catch((e) => toast(e.message));
}

init();
