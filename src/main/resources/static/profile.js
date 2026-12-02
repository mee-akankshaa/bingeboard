// Everything BingeBoard knows about you lives here, in this browser. The server keeps nothing.
const KEY = "bingeboard.v1";
const MAX_EVENTS = 200;
const MAX_SHOWN = 600;

function blank() {
  return { chips: [], events: [], shown: {}, saved: [], country: "IN", onboarded: false };
}

function load() {
  try {
    const p = JSON.parse(localStorage.getItem(KEY));
    if (p && typeof p === "object") return { ...blank(), ...p };
  } catch (_) { /* corrupt storage: start over */ }
  return blank();
}

let state = load();

function save() {
  try { localStorage.setItem(KEY, JSON.stringify(state)); } catch (_) { /* storage full or blocked */ }
}

export const Profile = {
  get: () => state,

  /** What the server needs to rank the feed. */
  profile() {
    return { chips: state.chips, events: state.events, shown: state.shown, country: state.country };
  },

  record(key, type) {
    state.events.push({ key, type, at: Date.now() });
    if (state.events.length > MAX_EVENTS) state.events = state.events.slice(-MAX_EVENTS);
    save();
  },

  isSaved: (key) => state.saved.includes(key),

  /** Returns true if the title is now saved. */
  toggleSave(key) {
    const saved = state.saved.includes(key);
    state.saved = saved ? state.saved.filter((k) => k !== key) : [key, ...state.saved];
    this.record(key, saved ? "UNSAVE" : "SAVE");
    return !saved;
  },

  markShown(keys) {
    for (const k of keys) state.shown[k] = (state.shown[k] || 0) + 1;
    const entries = Object.entries(state.shown);
    if (entries.length > MAX_SHOWN) state.shown = Object.fromEntries(entries.slice(-MAX_SHOWN));
    save();
  },

  setChips(chips) { state.chips = chips; save(); },
  setCountry(c) { state.country = c; save(); },
  finishOnboarding() { state.onboarded = true; save(); },

  reset() {
    state = blank();
    try { localStorage.removeItem(KEY); } catch (_) { /* ignore */ }
  },
};
