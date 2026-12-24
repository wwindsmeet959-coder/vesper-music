// Vesper — Liquid Glass Web Music Player
// Powered by JioSaavn Kit proxy + LRCLIB synced lyrics + IndexedDB Offline Vault

const CREATOR_INFO = {
  name: "Your Name Here",
  initials: "★",
  role: "Creator & Builder of Vesper",
  bio: "Built with love for music, motion, and liquid glass craft. Send your details anytime and this section will shine with your real story, links, and signature.",
  links: [
    { label: "Creator Info Coming Soon" },
    { label: "Designed in Liquid Glass" },
  ],
};

const FALLBACK_ART =
  "data:image/svg+xml;utf8," +
  encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 300">
      <defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0%" stop-color="#312e81"/><stop offset="50%" stop-color="#5b21b6"/><stop offset="100%" stop-color="#be185d"/>
      </linearGradient></defs>
      <rect width="300" height="300" fill="url(#g)"/>
      <circle cx="150" cy="150" r="82" fill="none" stroke="rgba(255,255,255,0.22)" stroke-width="2"/>
      <rect x="116" y="132" width="12" height="36" rx="6" fill="rgba(255,255,255,0.75)"/>
      <rect x="136" y="106" width="12" height="88" rx="6" fill="#fff"/>
      <rect x="156" y="122" width="12" height="56" rx="6" fill="rgba(255,255,255,0.85)"/>
      <rect x="176" y="136" width="12" height="28" rx="6" fill="rgba(255,255,255,0.65)"/>
    </svg>`
  );

const PALETTES = [
  ["#8b5cf6", "#38bdf8", "#f472b6"],
  ["#ec4899", "#8b5cf6", "#fb7185"],
  ["#0ea5e9", "#6366f1", "#2dd4bf"],
  ["#f97316", "#ec4899", "#a855f7"],
  ["#10b981", "#3b82f6", "#8b5cf6"],
  ["#6366f1", "#ec4899", "#38bdf8"],
];

const NAV_ORDER = ["home", "search", "library", "profile"];
const STORAGE_KEY = "vesper_state_v1";

// =========================================================
// PERSISTENT STATE
// =========================================================
function todayKey(offsetDays = 0) {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

function loadState() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) return JSON.parse(raw);
  } catch {}
  return {};
}

const saved = loadState();
const state = {
  userName: saved.userName || "Vesper Listener",
  quality: saved.quality || "auto",
  defaultLayout: saved.defaultLayout || "auto",
  recent: Array.isArray(saved.recent) ? saved.recent : [],
  playCounts: saved.playCounts || {}, // trackId -> { count, track }
  artistStats: saved.artistStats || {}, // artistName -> { count, image }
  likes: Array.isArray(saved.likes) ? saved.likes : [], // array of tracks
  playlists: Array.isArray(saved.playlists) ? saved.playlists : [], // { id, title, tracks: [] }
  dailyActivity: saved.dailyActivity || {}, // YYYY-MM-DD -> seconds
  streak: saved.streak || { count: 1, lastDate: todayKey() },
  totalPlays: Number(saved.totalPlays || 0),
  totalSeconds: Number(saved.totalSeconds || 0),
  dynamicArtworkTheme: saved.dynamicArtworkTheme !== false,
  themeTransition: ["smooth", "fast", "instant"].includes(saved.themeTransition) ? saved.themeTransition : "smooth",
  themeAtmosphere: ["minimal", "balanced", "immersive"].includes(saved.themeAtmosphere) ? saved.themeAtmosphere : "balanced",
  glassIntensity: ["low", "balanced", "high"].includes(saved.glassIntensity) ? saved.glassIntensity : "balanced",
  reduceMotion: Boolean(saved.reduceMotion),

  // Runtime
  homeData: null,
  offlineTracks: [],
  currentView: "home",
  libTab: "online",
  queue: [],
  queueIndex: -1,
  currentTrack: null,
  currentBitrate: null,
  isPlaying: false,
  shuffle: false,
  repeat: "off", // off | all | one
  speed: 1,
  sleepMinutes: 0,
  sleepTimerId: null,
  playerOpen: false,
  playerMode: "vertical",
  hzTab: "auto", // auto | controls | queue
  lyrics: { found: false, synced: false, lines: [], plain: null },
  activeLyricIdx: -1,
  vtDrawerMode: null, // lyrics | queue | null
};

function saveState() {
  try {
    localStorage.setItem(
      STORAGE_KEY,
      JSON.stringify({
        userName: state.userName,
        quality: state.quality,
        defaultLayout: state.defaultLayout,
        recent: state.recent.slice(0, 24),
        playCounts: state.playCounts,
        artistStats: state.artistStats,
        likes: state.likes,
        playlists: state.playlists,
        dailyActivity: state.dailyActivity,
        streak: state.streak,
        totalPlays: state.totalPlays,
        totalSeconds: state.totalSeconds,
        dynamicArtworkTheme: state.dynamicArtworkTheme,
        themeTransition: state.themeTransition,
        themeAtmosphere: state.themeAtmosphere,
        glassIntensity: state.glassIntensity,
        reduceMotion: state.reduceMotion,
      })
    );
  } catch {}
}

function updateStreak() {
  const today = todayKey();
  const yesterday = todayKey(-1);
  if (state.streak.lastDate === today) return;
  if (state.streak.lastDate === yesterday) {
    state.streak.count = (state.streak.count || 1) + 1;
  } else {
    state.streak.count = 1;
  }
  state.streak.lastDate = today;
  saveState();
}

// =========================================================
// INDEXEDDB OFFLINE VAULT
// =========================================================
const IDB_NAME = "vesper_offline_db";
const IDB_STORE = "tracks";

function openOfflineDB() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(IDB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(IDB_STORE)) {
        db.createObjectStore(IDB_STORE, { keyPath: "id" });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

async function idbSaveTrack(record) {
  const db = await openOfflineDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(IDB_STORE, "readwrite");
    tx.objectStore(IDB_STORE).put(record);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

async function idbGetAllTracks() {
  const db = await openOfflineDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(IDB_STORE, "readonly");
    const req = tx.objectStore(IDB_STORE).getAll();
    req.onsuccess = () => resolve(req.result || []);
    req.onerror = () => reject(req.error);
  });
}

async function idbDeleteTrack(id) {
  const db = await openOfflineDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(IDB_STORE, "readwrite");
    tx.objectStore(IDB_STORE).delete(id);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

async function loadOfflineTracks() {
  try {
    const records = await idbGetAllTracks();
    state.offlineTracks = records.map((r) => ({
      id: r.id,
      title: r.title,
      artist: r.artist,
      album: r.album || "Offline Vault",
      durationSec: r.durationSec || null,
      image: r.image || null,
      offline: true,
      blob: r.blob,
    }));
  } catch {
    state.offlineTracks = [];
  }
  renderOfflineList();
}

async function importOfflineFiles(fileList) {
  const files = Array.from(fileList || []).filter((f) => f.type.startsWith("audio/") || /\.(mp3|m4a|wav|ogg|flac|aac|opus)$/i.test(f.name));
  if (!files.length) return toast("Please choose audio files (MP3, M4A, WAV, FLAC, OGG).");
  let added = 0;
  for (const file of files) {
    const base = file.name.replace(/\.[^.]+$/, "").replace(/_/g, " ");
    const parts = base.split(" - ");
    const artist = parts.length > 1 ? parts[0].trim() : "Local Artist";
    const title = parts.length > 1 ? parts.slice(1).join(" - ").trim() : base.trim();
    const record = {
      id: `local-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      title: title || "Untitled Track",
      artist,
      album: "Offline Vault",
      durationSec: null,
      image: null,
      blob: file,
    };
    await idbSaveTrack(record);
    added++;
  }
  await loadOfflineTracks();
  toast(`Saved ${added} offline track${added === 1 ? "" : "s"} to vault`);
}

// =========================================================
// HELPERS & DOM
// =========================================================
const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));

const audio = $("#audioEl");
let currentObjectUrl = null;
let searchTimer = null;

function esc(s = "") {
  return String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

function fmtTime(sec) {
  if (!Number.isFinite(sec) || sec < 0) return "0:00";
  const m = Math.floor(sec / 60);
  const s = Math.floor(sec % 60);
  return `${m}:${String(s).padStart(2, "0")}`;
}

function isLiked(trackId) {
  return state.likes.some((t) => t.id === trackId);
}

function toast(msg) {
  const stack = $("#toastStack");
  const el = document.createElement("div");
  el.className = "toast";
  el.textContent = msg;
  stack.appendChild(el);
  setTimeout(() => {
    el.style.opacity = "0";
    el.style.transform = "translateY(-8px)";
    el.style.transition = "all 0.3s ease";
    setTimeout(() => el.remove(), 320);
  }, 2400);
}

const DEFAULT_THEME = ["#86A7B5", "#758B9D", "#A18F76"];
const artworkPaletteCache = new Map();
let themeRequestId = 0;
let paletteFrame = 0;

function parseHexColor(hex) {
  const value = Number.parseInt(String(hex).replace("#", ""), 16);
  return { r: (value >> 16) & 255, g: (value >> 8) & 255, b: value & 255 };
}

function colorToHex({ r, g, b }) {
  return `#${[r, g, b].map((v) => Math.round(v).toString(16).padStart(2, "0")).join("")}`;
}

function rgbToHsl({ r, g, b }) {
  r /= 255; g /= 255; b /= 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b), delta = max - min;
  let h = 0;
  const l = (max + min) / 2;
  const s = delta === 0 ? 0 : delta / (1 - Math.abs(2 * l - 1));
  if (delta) {
    if (max === r) h = ((g - b) / delta) % 6;
    else if (max === g) h = (b - r) / delta + 2;
    else h = (r - g) / delta + 4;
    h *= 60;
    if (h < 0) h += 360;
  }
  return [h, s, l];
}

function hslToHex(h, s, l) {
  const c = (1 - Math.abs(2 * l - 1)) * s;
  const x = c * (1 - Math.abs((h / 60) % 2 - 1));
  const m = l - c / 2;
  const [r, g, b] = h < 60 ? [c, x, 0] : h < 120 ? [x, c, 0] : h < 180 ? [0, c, x] : h < 240 ? [0, x, c] : h < 300 ? [x, 0, c] : [c, 0, x];
  return colorToHex({ r: (r + m) * 255, g: (g + m) * 255, b: (b + m) * 255 });
}

async function extractArtworkPalette(url) {
  if (!url || url.startsWith("data:")) return null;
  if (artworkPaletteCache.has(url)) return artworkPaletteCache.get(url);
  try {
    const image = new Image();
    image.crossOrigin = "anonymous";
    image.decoding = "async";
    image.src = url;
    await image.decode();
    const canvas = document.createElement("canvas");
    canvas.width = canvas.height = 48;
    const ctx = canvas.getContext("2d", { willReadFrequently: true });
    if (!ctx) return null;
    ctx.drawImage(image, 0, 0, 48, 48);
    const pixels = ctx.getImageData(3, 3, 42, 42).data;
    const bins = Array.from({ length: 24 }, () => ({ n: 0, h: 0, s: 0, l: 0 }));
    const neutral = [];
    for (let i = 0; i < pixels.length; i += 16) {
      const alpha = pixels[i + 3];
      if (alpha < 160) continue;
      const color = { r: pixels[i], g: pixels[i + 1], b: pixels[i + 2] };
      const [h, s, l] = rgbToHsl(color);
      if (l < 0.12 || l > 0.92) continue;
      if (s < 0.2) { neutral.push({ color, l }); continue; }
      const bin = bins[Math.floor(h / 15) % bins.length];
      bin.n++; bin.h += h; bin.s += s; bin.l += l;
    }
    const ranked = bins.filter((bin) => bin.n > 0).sort((a, b) => b.n - a.n);
    if (!ranked.length) {
      const middle = neutral.filter((sample) => sample.l > 0.2 && sample.l < 0.8);
      if (!middle.length) return null;
      const avg = middle.reduce((acc, sample) => ({ r: acc.r + sample.color.r, g: acc.g + sample.color.g, b: acc.b + sample.color.b }), { r: 0, g: 0, b: 0 });
      const palette = [colorToHex({ r: avg.r / middle.length, g: avg.g / middle.length, b: avg.b / middle.length }), ...DEFAULT_THEME.slice(1)];
      artworkPaletteCache.set(url, palette);
      return palette;
    }
    const primary = ranked[0];
    const secondary = ranked.find((bin) => {
      const hue = bin.h / bin.n;
      const diff = Math.abs(hue - primary.h / primary.n);
      return Math.min(diff, 360 - diff) > 28;
    }) || ranked[1] || primary;
    const hueA = primary.h / primary.n;
    const hueB = secondary.h / secondary.n;
    const palette = [hslToHex(hueA, 0.58, 0.64), hslToHex(hueB, 0.48, 0.56), hslToHex((hueA + hueB + 35) % 360, 0.42, 0.48)];
    artworkPaletteCache.set(url, palette);
    if (artworkPaletteCache.size > 128) artworkPaletteCache.delete(artworkPaletteCache.keys().next().value);
    return palette;
  } catch {
    return null;
  }
}

function applyPalette(palette, durationMs) {
  if (paletteFrame) cancelAnimationFrame(paletteFrame);
  paletteFrame = 0;
  const root = document.documentElement;
  const keys = ["--accent-a", "--accent-b", "--accent-c"];
  const start = keys.map((key) => parseHexColor(getComputedStyle(root).getPropertyValue(key).trim() || DEFAULT_THEME[0]));
  const end = palette.map(parseHexColor);
  if (!durationMs || state.reduceMotion) {
    keys.forEach((key, i) => root.style.setProperty(key, palette[i]));
    return;
  }
  const began = performance.now();
  const tick = (now) => {
    const progress = Math.min(1, (now - began) / durationMs);
    const eased = progress * progress * (3 - 2 * progress);
    keys.forEach((key, i) => root.style.setProperty(key, colorToHex({
      r: start[i].r + (end[i].r - start[i].r) * eased,
      g: start[i].g + (end[i].g - start[i].g) * eased,
      b: start[i].b + (end[i].b - start[i].b) * eased,
    })));
    if (progress < 1) paletteFrame = requestAnimationFrame(tick);
    else paletteFrame = 0;
  };
  paletteFrame = requestAnimationFrame(tick);
}

async function applyArtworkTheme(track) {
  const requestId = ++themeRequestId;
  const art = track?.image || "";
  const root = document.documentElement;
  const durations = { smooth: 650, fast: 220, instant: 0 };
  root.style.setProperty("--theme-transition-ms", `${durations[state.themeTransition]}ms`);
  root.dataset.reduceMotion = String(state.reduceMotion);
  const glass = {
    low: ["12px", "0.58", "0.075", "0.025", "0.10", "0.10", "0.063"],
    balanced: ["23px", "0.82", "0.12", "0.04", "0.15", "0.15", "0.095"],
    high: ["30px", "1", "0.145", "0.05", "0.19", "0.19", "0.12"],
  }[state.glassIntensity];
  root.style.setProperty("--glass-blur", glass[0]);
  root.style.setProperty("--glass-opacity", glass[1]);
  root.style.setProperty("--glass-highlight-alpha", glass[2]);
  root.style.setProperty("--glass-mid-alpha", glass[3]);
  root.style.setProperty("--glass-low-alpha", glass[4]);
  root.style.setProperty("--glass-end-alpha", glass[5]);
  root.style.setProperty("--glass-border-alpha", glass[6]);
  const atmosphere = { minimal: "0.42", balanced: "0.72", immersive: "0.88" }[state.themeAtmosphere];
  root.style.setProperty("--atmosphere-opacity", atmosphere);
  $("#auroraArtWash").style.backgroundImage = art ? `url("${art}")` : "none";
  $("#playerBgArt").style.backgroundImage = art ? `url("${art}")` : "none";
  if (!state.dynamicArtworkTheme || !art) {
    applyPalette(DEFAULT_THEME, durations[state.themeTransition]);
    return;
  }
  const cached = artworkPaletteCache.get(art);
  if (cached) applyPalette(cached, durations[state.themeTransition]);
  const palette = await extractArtworkPalette(art);
  if (requestId !== themeRequestId) return;
  applyPalette(palette || DEFAULT_THEME, cached ? 0 : durations[state.themeTransition]);
}

function renderCreatorFooters() {
  $$("[data-creator-slot]").forEach((el) => {
    el.innerHTML = `
      <div class="creator-left">
        <div class="creator-badge">${esc(CREATOR_INFO.initials)}</div>
        <div>
          <div class="creator-eyebrow">${esc(CREATOR_INFO.role)}</div>
          <h4 class="creator-name">${esc(CREATOR_INFO.name)}</h4>
          <p class="creator-bio">${esc(CREATOR_INFO.bio)}</p>
        </div>
      </div>
      <div class="creator-links">
        ${CREATOR_INFO.links.map((l) => `<span class="creator-chip">${esc(l.label)}</span>`).join("")}
      </div>
    `;
  });
}

// =========================================================
// LAUNCH ANIMATION
// =========================================================
let splashTimer = null;
function playLaunchAnimation() {
  const overlay = $("#splashOverlay");
  overlay.style.display = "flex";
  overlay.classList.remove("exit");
  // Force restart of animations by cloning center nodes
  const center = $(".splash-center", overlay);
  const clone = center.cloneNode(true);
  center.replaceWith(clone);

  clearTimeout(splashTimer);
  splashTimer = setTimeout(dismissSplash, 2500);
}

function dismissSplash() {
  clearTimeout(splashTimer);
  const overlay = $("#splashOverlay");
  if (overlay.classList.contains("exit")) return;
  overlay.classList.add("exit");
  setTimeout(() => {
    overlay.style.display = "none";
  }, 900);
}

// =========================================================
// API CLIENT
// =========================================================
async function apiGet(path, params = {}) {
  const qs = new URLSearchParams(params).toString();
  const res = await fetch(`${path}${qs ? `?${qs}` : ""}`);
  const json = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(json.error || `HTTP ${res.status}`);
  return json;
}

// =========================================================
// NAVIGATION & iOS SLIDING SWITCH
// =========================================================
const navDock = $("#navDock");
const navSlider = $("#navSlider");
const navItems = $$(".nav-item", navDock);

let navCurrentIdx = 0;
let morphTimer = null;
let morphEndTimer = null;

function positionNavSlider(index, instant = false, fromDrag = false) {
  const innerW = navDock.clientWidth - 10;
  const segW = innerW / 4;
  clearTimeout(morphTimer);
  clearTimeout(morphEndTimer);

  if (instant || segW <= 0) {
    navSlider.classList.remove("morphing", "dragging");
    navSlider.style.transition = "none";
    navSlider.style.width = `${segW || 0}px`;
    if (segW > 0) navSlider.style.transform = `translateX(${index * segW}px) scaleY(1)`;
    else {
      navSlider.style.width = `calc(25% - 2.5px)`;
      navSlider.style.transform = `translateX(${index * 100}%)`;
    }
    navSlider.offsetHeight;
    navSlider.style.transition = "";
    navCurrentIdx = index;
    return;
  }

  // If settling from a drag, smoothly glide directly from finger position to target slot
  if (fromDrag) {
    navCurrentIdx = index;
    navSlider.classList.remove("dragging");
  navSlider.style.setProperty("--lens-shift", "0px");
    navSlider.classList.add("morphing");
    navSlider.style.width = `${segW}px`;
    navSlider.style.transform = `translateX(${index * segW}px) scaleX(1) scaleY(1)`;
    morphEndTimer = setTimeout(() => navSlider.classList.remove("morphing"), 420);
    return;
  }

  // Liquid glass droplet morph: stretch horizontally across the span, then coalesce into target pill
  const fromIdx = navCurrentIdx;
  const distance = Math.abs(index - fromIdx);
  navCurrentIdx = index;

  if (distance > 0) {
    navSlider.classList.add("morphing");
    const stretchW = Math.min(segW * (1 + distance * 0.42), innerW);
    const stretchX = fromIdx < index ? fromIdx * segW + distance * segW * 0.25 : index * segW + distance * segW * 0.12;
    navSlider.style.width = `${stretchW}px`;
    navSlider.style.transform = `translateX(${Math.max(0, Math.min(innerW - stretchW, stretchX))}px) scaleY(0.92)`;

    morphTimer = setTimeout(() => {
      navSlider.style.width = `${segW}px`;
      navSlider.style.transform = `translateX(${index * segW}px) scaleY(1)`;
      morphEndTimer = setTimeout(() => navSlider.classList.remove("morphing"), 380);
    }, 115);
  } else {
    navSlider.classList.remove("morphing");
    navSlider.style.width = `${segW}px`;
    navSlider.style.transform = `translateX(${index * segW}px) scaleY(1)`;
  }
}

window.addEventListener("resize", () => positionNavSlider(navCurrentIdx, true));

// Scroll-reactive floating glass top navigation bar
$("#viewport").addEventListener(
  "scroll",
  (e) => {
    $("#topbar").classList.toggle("scrolled", e.target.scrollTop > 18);
  },
  { passive: true }
);

function switchView(viewName, { fromDrag = false } = {}) {
  if (!NAV_ORDER.includes(viewName)) return;
  state.currentView = viewName;
  $$(".view").forEach((v) => v.classList.toggle("active", v.dataset.view === viewName));
  const idx = NAV_ORDER.indexOf(viewName);
  navItems.forEach((b, i) => b.classList.toggle("active", i === idx));
  positionNavSlider(idx, false, fromDrag);
  $("#viewport").scrollTo({ top: 0, behavior: "smooth" });
  if (viewName === "profile") renderProfile();
  if (viewName === "library") renderLibrary();
}

let ignoreNextNavClick = false;
navItems.forEach((btn) => {
  btn.addEventListener("click", (e) => {
    if (ignoreNextNavClick) {
      e.preventDefault();
      e.stopPropagation();
      ignoreNextNavClick = false;
      return;
    }
    switchView(btn.dataset.nav);
  });
});

// Interactive left/right iOS liquid-glass tab slider (works with touch & mouse)
let navDrag = null;
let dwellTimer = null;

function navIndexAtX(clientX, rect) {
  const innerW = Math.max(1, rect.width - 10);
  const rel = Math.max(0, Math.min(innerW - 1, clientX - rect.left - 5));
  return Math.min(3, Math.max(0, Math.floor((rel / innerW) * 4)));
}

function startNavDrag(clientX, id = "mouse") {
  clearTimeout(morphTimer);
  clearTimeout(morphEndTimer);
  clearTimeout(dwellTimer);
  const rect = navDock.getBoundingClientRect();
  navDrag = { id, startX: clientX, lastX: clientX, rect, moved: false, hoverIdx: navCurrentIdx };
}

function moveNavDrag(clientX, id = "mouse") {
  if (!navDrag || navDrag.id !== id) return;
  navDrag.lastX = clientX;
  const dx = clientX - navDrag.startX;

  if (!navDrag.moved && Math.abs(dx) > 5) {
    navDrag.moved = true;
    navSlider.classList.remove("morphing");
    navSlider.classList.add("dragging");
  }
  if (!navDrag.moved) return;

  const innerW = Math.max(1, navDrag.rect.width - 10);
  const segW = innerW / 4;
  // Softly rubber-band and stretch with pointer position like iOS fluid tab bar
  const rel = Math.max(0, Math.min(innerW - segW, clientX - navDrag.rect.left - 5 - segW / 2));
  const vx = navDrag.prevX != null ? clientX - navDrag.prevX : 0;
  navDrag.prevX = clientX;
  const lensShift = Math.max(-18, Math.min(18, vx * 1.45));
  navSlider.style.setProperty("--lens-shift", `${lensShift.toFixed(1)}px`);
  navSlider.style.width = `${segW}px`;
  navSlider.style.transform = `translateX(${rel}px) scaleX(${(1.06 + Math.min(0.06, Math.abs(vx) * 0.004)).toFixed(3)}) scaleY(1.08)`;

  const hoverIdx = navIndexAtX(clientX, navDrag.rect);
  if (hoverIdx !== navDrag.hoverIdx) {
    navDrag.hoverIdx = hoverIdx;
    navItems.forEach((b, i) => b.classList.toggle("active", i === hoverIdx));
    // If user pauses ("stands") on a tab while sliding, switch to it immediately!
    clearTimeout(dwellTimer);
    dwellTimer = setTimeout(() => {
      if (navDrag && navDrag.hoverIdx === hoverIdx && state.currentView !== NAV_ORDER[hoverIdx]) {
        state.currentView = NAV_ORDER[hoverIdx];
        $$(".view").forEach((v) => v.classList.toggle("active", v.dataset.view === state.currentView));
        if (state.currentView === "profile") renderProfile();
        if (state.currentView === "library") renderLibrary();
      }
    }, 160);
  }
}

function endNavDrag(clientX, cancelled = false, id = "mouse") {
  if (!navDrag || (id !== null && navDrag.id !== id)) return;
  clearTimeout(dwellTimer);
  const drag = navDrag;
  navDrag = null;
  const finalX = Number.isFinite(clientX) ? clientX : drag.lastX;

  navSlider.classList.remove("dragging");
  navSlider.style.setProperty("--lens-shift", "0px");

  if (drag.moved) {
    ignoreNextNavClick = true;
    setTimeout(() => (ignoreNextNavClick = false), 350);
    if (cancelled) {
      const idx = NAV_ORDER.indexOf(state.currentView);
      navItems.forEach((b, i) => b.classList.toggle("active", i === idx));
      positionNavSlider(idx, false, true);
    } else {
      const idx = navIndexAtX(finalX, drag.rect);
      switchView(NAV_ORDER[idx], { fromDrag: true });
    }
  }
}

// Use Touch Events directly on touch devices (most reliable on Android WebView!) + Mouse fallback on desktop
navDock.addEventListener(
  "touchstart",
  (e) => {
    const t = e.changedTouches[0];
    if (!t) return;
    startNavDrag(t.clientX, t.identifier);
  },
  { passive: true }
);
window.addEventListener(
  "touchmove",
  (e) => {
    if (!navDrag) return;
    const t = Array.from(e.touches).find((x) => x.identifier === navDrag.id);
    if (!t) return;
    e.preventDefault();
    moveNavDrag(t.clientX, t.identifier);
  },
  { passive: false }
);
window.addEventListener("touchend", (e) => {
  if (!navDrag) return;
  const t = Array.from(e.changedTouches).find((x) => x.identifier === navDrag.id);
  endNavDrag(t ? t.clientX : navDrag.lastX, false, t ? t.identifier : null);
});
window.addEventListener("touchcancel", () => {
  if (navDrag) endNavDrag(navDrag.lastX, true, null);
});

navDock.addEventListener("mousedown", (e) => {
  if (e.button !== 0) return;
  startNavDrag(e.clientX, "mouse");
});
window.addEventListener("mousemove", (e) => {
  if (navDrag && navDrag.id === "mouse") moveNavDrag(e.clientX, "mouse");
});
window.addEventListener("mouseup", (e) => {
  if (navDrag && navDrag.id === "mouse") endNavDrag(e.clientX, false, "mouse");
});
window.addEventListener("blur", () => {
  if (navDrag) endNavDrag(navDrag.lastX, true, null);
});

// Global optical light physics: reflections & curved-edge chromatic rims respond to cursor AND phone tilt
const rootStyle = document.documentElement.style;
let lightRaf = null;
let targetLightX = 28;
let targetLightY = 12;
let targetLightAngle = 135;

function applyOpticalLight() {
  rootStyle.setProperty("--light-x", `${targetLightX.toFixed(1)}%`);
  rootStyle.setProperty("--light-y", `${targetLightY.toFixed(1)}%`);
  rootStyle.setProperty("--light-angle", `${targetLightAngle.toFixed(1)}deg`);
  lightRaf = null;
}

function scheduleOpticalLight() {
  if (!lightRaf) lightRaf = requestAnimationFrame(applyOpticalLight);
}

document.addEventListener(
  "pointermove",
  (e) => {
    const nx = e.clientX / Math.max(1, window.innerWidth);
    const ny = e.clientY / Math.max(1, window.innerHeight);
    targetLightX = Math.max(0, Math.min(100, nx * 100));
    targetLightY = Math.max(0, Math.min(100, ny * 100));
    targetLightAngle = Math.atan2(ny - 0.5, nx - 0.5) * (180 / Math.PI) + 180;
    scheduleOpticalLight();

    const el = e.target.closest?.(".liquid-glass, .frosted-rough-panel");
    if (!el) return;
    const r = el.getBoundingClientRect();
    el.style.setProperty("--mx", `${((e.clientX - r.left) / r.width) * 100}%`);
    el.style.setProperty("--my", `${((e.clientY - r.top) / r.height) * 100}%`);
  },
  { passive: true }
);

// Real phone tilt shifts glass reflections & edge dispersion like physical glass
window.addEventListener(
  "deviceorientation",
  (e) => {
    if (e.gamma == null || e.beta == null) return;
    const gx = Math.max(-45, Math.min(45, e.gamma));
    const gy = Math.max(-45, Math.min(45, e.beta - 35));
    targetLightX = 50 + (gx / 45) * 42;
    targetLightY = 50 + (gy / 45) * 42;
    targetLightAngle = 135 + gx * 1.6;
    scheduleOpticalLight();
  },
  { passive: true }
);

// =========================================================
// RENDER HELPERS
// =========================================================
function songCardHtml(t, i = 0) {
  const playing = state.currentTrack?.id === t.id;
  return `
    <article class="song-card ${playing ? "playing" : ""}" data-track-id="${esc(t.id)}" data-idx="${i}">
      <div class="song-card-art">
        <img src="${esc(t.image || FALLBACK_ART)}" alt="${esc(t.title)}" loading="lazy" onerror="this.src='${FALLBACK_ART}'" />
        <div class="card-play-fab">
          <svg viewBox="0 0 24 24" width="15" height="15" fill="currentColor"><path d="M7.5 4.5v15l12.5-7.5z"/></svg>
        </div>
      </div>
      <div class="song-card-title">${esc(t.title)}</div>
      <div class="song-card-sub">${esc(t.artist || "Unknown Artist")}</div>
    </article>
  `;
}

function trackRowHtml(t, i, { showRank = false, extraBtn = "" } = {}) {
  const playing = state.currentTrack?.id === t.id;
  const liked = isLiked(t.id);
  const count = state.playCounts[t.id]?.count || 0;
  return `
    <div class="track-row ${playing ? "playing" : ""}" data-track-id="${esc(t.id)}" data-idx="${i}">
      ${showRank ? `<span class="track-rank">${i + 1}</span>` : ""}
      <div class="track-thumb">
        <img src="${esc(t.image || FALLBACK_ART)}" alt="" loading="lazy" onerror="this.src='${FALLBACK_ART}'" />
      </div>
      <div class="track-info">
        <div class="track-title">${esc(t.title)}</div>
        <div class="track-artist">${esc(t.artist || "Unknown Artist")}${showRank && count ? ` · ${count} plays` : ""}</div>
      </div>
      <div class="track-meta-right">
        ${t.source === "audius" ? `<span class="badge-audius">AUDIUS</span>` : t.source === "youtube" ? `<span class="badge-yt">YMUSIC AUDIO</span>` : t.supports320 ? `<span class="badge-hd">320</span>` : t.offline ? `<span class="badge-hd">OFF</span>` : ""}
        ${t.durationSec ? `<span class="track-dur">${fmtTime(t.durationSec)}</span>` : ""}
        <button class="row-icon-btn ${liked ? "liked" : ""}" data-like-id="${esc(t.id)}" title="Like">
          <svg viewBox="0 0 24 24" width="16" height="16" fill="${liked ? "currentColor" : "none"}" stroke="currentColor" stroke-width="2"><path d="M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"/></svg>
        </button>
        ${extraBtn}
      </div>
    </div>
  `;
}

function bindTrackContainer(container, tracks, { onDelete } = {}) {
  container.onclick = (e) => {
    const delBtn = e.target.closest("[data-delete-id]");
    if (delBtn && onDelete) {
      e.stopPropagation();
      onDelete(delBtn.dataset.deleteId);
      return;
    }
    const likeBtn = e.target.closest("[data-like-id]");
    if (likeBtn) {
      e.stopPropagation();
      const target = tracks.find((t) => t.id === likeBtn.dataset.likeId);
      if (target) toggleLike(target);
      return;
    }
    const row = e.target.closest("[data-idx]");
    if (!row) return;
    const idx = Number(row.dataset.idx);
    if (tracks[idx]) playQueue(tracks, idx, true);
  };
}

// =========================================================
// HOME VIEW
// =========================================================
function updateGreeting() {
  const hr = new Date().getHours();
  const g = hr < 12 ? "Good morning" : hr < 17 ? "Good afternoon" : "Good evening";
  $("#greetingEyebrow").textContent = g;
  $("#homeStreakText").textContent = `${state.streak.count} day streak`;
  $("#homeQualityBadge").textContent = state.quality === "auto" ? "Best available" : `${state.quality} kbps requested`;
}

function renderRecentAndFrequent() {
  const recentEl = $("#recentList");
  const secRecent = $("#sectionRecent");
  if (!state.recent.length) {
    secRecent.style.display = "none";
  } else {
    secRecent.style.display = "";
    recentEl.innerHTML = state.recent.slice(0, 12).map(songCardHtml).join("");
    bindTrackContainer(recentEl, state.recent.slice(0, 12));
  }

  const freqEntries = Object.values(state.playCounts)
    .sort((a, b) => b.count - a.count)
    .slice(0, 6)
    .map((x) => x.track);
  const secFreq = $("#sectionFrequent");
  const freqEl = $("#frequentList");
  if (!freqEntries.length) {
    secFreq.style.display = "none";
  } else {
    secFreq.style.display = "";
    freqEl.innerHTML = freqEntries.map((t, i) => trackRowHtml(t, i, { showRank: true })).join("");
    bindTrackContainer(freqEl, freqEntries);
  }
}

async function loadHome(force = false) {
  const latestGrid = $("#latestGrid");
  if (!force && state.homeData) return;
  latestGrid.innerHTML = Array.from({ length: 6 }).map(() => `<div class="skeleton-card"></div>`).join("");
  try {
    const data = await apiGet("/api/home");
    state.homeData = data;
    $("#homeStatusChip span:last-child").textContent = data.sources?.audius ? "JioSaavn + Audius" : "JioSaavn Live";
    latestGrid.innerHTML = (data.latest || []).map(songCardHtml).join("");
    bindTrackContainer(latestGrid, data.latest || []);

    const trendingEl = $("#trendingList");
    trendingEl.innerHTML = (data.trending || []).map(songCardHtml).join("");
    bindTrackContainer(trendingEl, data.trending || []);

    const globalEl = $("#globalList");
    const mix = [...(data.global || []), ...(data.chill || [])];
    globalEl.innerHTML = mix.map(songCardHtml).join("");
    bindTrackContainer(globalEl, mix);

    const featured = data.latest?.[0] || data.trending?.[0];
    if (featured && !state.currentTrack) {
      $("#heroCoverImg").src = featured.image || FALLBACK_ART;
    }
    if (state.currentView === "library") renderLibrary();
  } catch (err) {
    $("#homeStatusChip span:last-child").textContent = "Offline Mode";
    latestGrid.innerHTML = `<div class="empty-state">Couldn't reach JioSaavn right now. You can still play songs from your Offline Vault in Library!</div>`;
  }
}

// =========================================================
// SEARCH VIEW
// =========================================================
async function runSearch(query) {
  const q = String(query || "").trim();
  const statusEl = $("#searchStatus");
  const resultsEl = $("#searchResults");
  const exploreEl = $("#searchEmptyExplore");
  $("#searchClear").hidden = !q;

  if (!q) {
    statusEl.textContent = "";
    resultsEl.hidden = true;
    exploreEl.style.display = "";
    return;
  }

  exploreEl.style.display = "none";
  statusEl.textContent = `Searching "${q}"…`;
  try {
    const { results, sources } = await apiGet("/api/search", { q, n: 28 });
    if (!results.length) {
      statusEl.textContent = `No tracks found for "${q}".`;
      resultsEl.hidden = true;
      return;
    }
    const srcParts = [];
    if (sources?.jiosaavn) srcParts.push("JioSaavn");
    if (sources?.audius) srcParts.push("Audius");
    if (sources?.youtube) srcParts.push("YMusic Audio");
    const srcLabel = srcParts.length ? ` · ${srcParts.join(" + ")}` : "";
    statusEl.textContent = `${results.length} results for "${q}"${srcLabel}`;
    resultsEl.hidden = false;
    resultsEl.innerHTML = results.map((t, i) => trackRowHtml(t, i)).join("");
    bindTrackContainer(resultsEl, results);
  } catch {
    statusEl.textContent = "Search unavailable — check connection.";
    resultsEl.hidden = true;
  }
}

// =========================================================
// LIBRARY VIEW (ONLINE + OFFLINE VAULT)
// =========================================================
function setLibTab(tab) {
  state.libTab = tab;
  const btns = $$("#libSegment .segmented-btn");
  btns.forEach((b) => b.classList.toggle("active", b.dataset.libTab === tab));
  $("#libSegmentThumb").style.transform = tab === "online" ? "translateX(0%)" : "translateX(100%)";
  $("#libOnlinePanel").classList.toggle("active", tab === "online");
  $("#libOfflinePanel").classList.toggle("active", tab === "offline");
  $("#playlistDetail").hidden = true;
}

function renderLibrary() {
  const likedPl = {
    id: "pl-liked",
    title: "Liked Songs",
    subtitle: `${state.likes.length} favorite${state.likes.length === 1 ? "" : "s"}`,
    mood: "Favorites",
    gradient: "linear-gradient(135deg, #831843 0%, #be185d 50%, #312e81 100%)",
    tracks: state.likes,
  };
  const customPls = state.playlists.map((p) => ({
    ...p,
    subtitle: `${(p.tracks || []).length} tracks`,
    mood: "Custom",
    gradient: "linear-gradient(135deg, #1e3a8a 0%, #4c1d95 55%, #0f172a 100%)",
  }));
  const userAll = [likedPl, ...customPls];
  $("#libOnlineCount").textContent = `${userAll.length} playlist${userAll.length === 1 ? "" : "s"}`;

  const userGrid = $("#userPlaylistsGrid");
  userGrid.innerHTML = userAll
    .map(
      (p) => `
      <div class="playlist-card" data-open-pl="${esc(p.id)}" style="background:${p.gradient}">
        <span class="playlist-card-mood">${esc(p.mood)}</span>
        <div>
          <h4>${esc(p.title)}</h4>
          <p>${esc(p.subtitle)}</p>
        </div>
      </div>`
    )
    .join("");

  const curated = state.homeData?.playlists || [];
  const curatedGrid = $("#curatedPlaylistsGrid");
  curatedGrid.innerHTML = curated.length
    ? curated
        .map(
          (p) => `
        <div class="playlist-card" data-open-pl="${esc(p.id)}" style="background:${p.gradient}">
          <span class="playlist-card-mood">${esc(p.mood)}</span>
          <div>
            <h4>${esc(p.title)}</h4>
            <p>${esc(p.subtitle)}</p>
          </div>
        </div>`
        )
        .join("")
    : `<div class="empty-state">Loading curated playlists…</div>`;

  const allPls = [...userAll, ...curated];
  const openHandler = (e) => {
    const card = e.target.closest("[data-open-pl]");
    if (!card) return;
    const pl = allPls.find((x) => x.id === card.dataset.openPl);
    if (pl) openPlaylistDetail(pl);
  };
  userGrid.onclick = openHandler;
  curatedGrid.onclick = openHandler;

  renderOfflineList();
}

function openPlaylistDetail(pl) {
  const detail = $("#playlistDetail");
  detail.hidden = false;
  $("#plDetailTitle").textContent = pl.title;
  const tracks = pl.tracks || [];
  $("#plDetailSub").textContent = `${tracks.length} track${tracks.length === 1 ? "" : "s"}`;
  const listEl = $("#plDetailTracks");
  if (!tracks.length) {
    listEl.innerHTML = `<div class="empty-state">No tracks yet — tap the + icon in the player or heart your favorite songs!</div>`;
  } else {
    listEl.innerHTML = tracks.map((t, i) => trackRowHtml(t, i)).join("");
    bindTrackContainer(listEl, tracks);
  }
  $("#btnPlayPlaylistAll").onclick = () => {
    if (tracks.length) playQueue(tracks, 0, true);
  };
  detail.scrollIntoView({ behavior: "smooth", block: "nearest" });
}

function renderOfflineList() {
  const countEl = $("#offlineCount");
  const listEl = $("#offlineList");
  countEl.textContent = `${state.offlineTracks.length} track${state.offlineTracks.length === 1 ? "" : "s"}`;
  if (!state.offlineTracks.length) {
    listEl.innerHTML = `<div class="empty-state">Your offline vault is empty. Import local audio files above to listen completely offline.</div>`;
    return;
  }
  listEl.innerHTML = state.offlineTracks
    .map((t, i) =>
      trackRowHtml(t, i, {
        extraBtn: `<button class="row-icon-btn" data-delete-id="${esc(t.id)}" title="Remove offline file">&times;</button>`,
      })
    )
    .join("");
  bindTrackContainer(listEl, state.offlineTracks, {
    onDelete: async (id) => {
      await idbDeleteTrack(id);
      await loadOfflineTracks();
      toast("Removed from Offline Vault");
    },
  });
}

// =========================================================
// PROFILE VIEW (STREAK, BIG POSTER, TOP ARTISTS & SONGS)
// =========================================================
function renderProfile() {
  updateGreeting();
  const initial = (state.userName || "V").trim().charAt(0).toUpperCase() || "V";
  $("#topbarAvatarLetter").textContent = initial;
  $("#posterAvatar").textContent = initial;
  $("#profileListenerName").textContent = state.userName;

  $("#statStreak").textContent = state.streak.count || 1;
  $("#statMinutes").textContent = Math.floor(state.totalSeconds / 60);
  $("#statTracks").textContent = state.totalPlays;
  $("#statLikes").textContent = state.likes.length;

  // Big artist poster
  const artistsSorted = Object.entries(state.artistStats).sort((a, b) => b[1].count - a[1].count);
  const topArtist = artistsSorted[0];
  const bgImg = $("#posterBgImg");
  if (topArtist) {
    $("#posterArtistName").textContent = topArtist[0];
    $("#posterArtistSub").textContent = `${topArtist[1].count} play${topArtist[1].count === 1 ? "" : "s"} · Your #1 artist on Vesper`;
    if (topArtist[1].image) {
      bgImg.src = topArtist[1].image;
      bgImg.classList.add("loaded");
    }
  } else {
    $("#posterArtistName").textContent = "Start Listening";
    $("#posterArtistSub").textContent = "Play tracks to unlock your personalized big artist poster & listening stats.";
    bgImg.classList.remove("loaded");
  }

  // 7-day pulse bars
  const daysEl = $("#streakDaysGrid");
  const dayNames = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
  const vals = [];
  for (let i = -6; i <= 0; i++) {
    const key = todayKey(i);
    const d = new Date();
    d.setDate(d.getDate() + i);
    vals.push({ label: dayNames[d.getDay()], sec: state.dailyActivity[key] || 0, today: i === 0 });
  }
  const maxSec = Math.max(60, ...vals.map((v) => v.sec));
  daysEl.innerHTML = vals
    .map(
      (v) => `
      <div class="streak-day ${v.today ? "today" : ""}">
        <div class="streak-bar-wrap">
          <div class="streak-bar-fill" style="height:${Math.max(10, Math.round((v.sec / maxSec) * 100))}%"></div>
        </div>
        <span>${v.label}</span>
      </div>`
    )
    .join("");

  // Top artists row
  const artistsEl = $("#topArtistsRow");
  if (!artistsSorted.length) {
    artistsEl.innerHTML = `<div class="empty-state" style="width:100%">Your favorite artists will appear here as you listen.</div>`;
  } else {
    artistsEl.innerHTML = artistsSorted
      .slice(0, 10)
      .map(
        ([name, info]) => `
        <div class="artist-chip">
          <div class="artist-circle">
            ${info.image ? `<img src="${esc(info.image)}" alt="${esc(name)}" onerror="this.remove()" />` : esc(name.charAt(0).toUpperCase())}
          </div>
          <div class="artist-chip-name">${esc(name)}</div>
          <div class="artist-chip-count">${info.count} plays</div>
        </div>`
      )
      .join("");
  }

  // Mostly listened songs
  const topTracks = Object.values(state.playCounts)
    .sort((a, b) => b.count - a.count)
    .slice(0, 10)
    .map((x) => x.track);
  const topTracksEl = $("#profileTopTracks");
  if (!topTracks.length) {
    topTracksEl.innerHTML = `<div class="empty-state">No listening history yet — hit play on anything you love.</div>`;
  } else {
    topTracksEl.innerHTML = topTracks.map((t, i) => trackRowHtml(t, i, { showRank: true })).join("");
    bindTrackContainer(topTracksEl, topTracks);
  }
}

// =========================================================
// AUDIO ENGINE & PLAYBACK
// =========================================================
function recordPlayStats(track) {
  if (!track) return;
  updateStreak();
  state.totalPlays += 1;

  // Recent
  state.recent = [track, ...state.recent.filter((t) => t.id !== track.id)].slice(0, 24);

  // Play counts
  const prev = state.playCounts[track.id];
  state.playCounts[track.id] = { count: (prev?.count || 0) + 1, track };

  // Primary artist stat
  const primary = String(track.artist || "Unknown Artist").split(/,|&|\bfeat\.?\b|\bft\.?\b/i)[0].trim();
  if (primary && primary !== "Local Artist") {
    const aPrev = state.artistStats[primary];
    state.artistStats[primary] = {
      count: (aPrev?.count || 0) + 1,
      image: track.image || aPrev?.image || null,
    };
  }
  saveState();
  renderRecentAndFrequent();
}

async function playQueue(tracks, index = 0, openPlayer = false) {
  state.queue = tracks.slice();
  state.queueIndex = index;
  await playTrack(state.queue[index], { animateDir: null });
  if (openPlayer) setPlayerOpen(true);
}

async function playTrack(track, { animateDir = null } = {}) {
  if (!track) return;
  if (track.mediaKind && track.mediaKind !== "audio") return toast("Video sources are not enabled in Vesper Music.");
  state.currentTrack = track;
  state.activeLyricIdx = -1;
  applyArtworkTheme(track);
  updatePlayerMeta(track);
  renderQueueLists();

  if (animateDir) {
    const card = $("#vtArtCard");
    card.classList.remove("switch-next", "switch-prev");
    card.offsetHeight;
    card.classList.add(animateDir === "next" ? "switch-next" : "switch-prev");

    const vStage = $("#hzVinylStage");
    if (vStage) {
      vStage.classList.remove("switch-next", "switch-prev");
      vStage.offsetHeight;
      vStage.classList.add(animateDir === "next" ? "switch-next" : "switch-prev");
    }
  }

  $("#miniPlayer").hidden = false;

  try {
    if (track.offline && track.blob) {
      if (currentObjectUrl) URL.revokeObjectURL(currentObjectUrl);
      currentObjectUrl = URL.createObjectURL(track.blob);
      audio.src = currentObjectUrl;
      state.currentBitrate = "Offline";
    } else {
      if (currentObjectUrl) {
        URL.revokeObjectURL(currentObjectUrl);
        currentObjectUrl = null;
      }
      const data = await apiGet("/api/song", { id: track.id, quality: state.quality });
      audio.src = data.url;
      state.currentBitrate = data.bitrateKbps ? `${data.bitrateKbps} kbps` : null;
      if (data.track?.image && !track.image) track.image = data.track.image;
      updatePlayerMeta(track);
    }
    audio.playbackRate = state.speed;
    await audio.play();
    state.isPlaying = true;
    syncPlayStateUI();
    recordPlayStats(track);
    updateMediaSession(track);
    loadLyricsFor(track);
  } catch (err) {
    // Dynamic fallback: a YouTube row whose stream can't be resolved (SABR-only response)
    // plays the same song from JioSaavn/Audius via /api/resolve instead of just failing.
    if (track.source === "youtube" && !track._ytFallbackTried) {
      track._ytFallbackTried = true;
      try {
        const alt = await apiGet("/api/resolve", {
          title: track.title,
          artist: track.artist,
          duration: track.durationSec || "",
        });
        if (alt?.url) {
          audio.src = alt.url;
          state.currentBitrate = alt.bitrateKbps ? `${alt.bitrateKbps} kbps` : null;
          audio.playbackRate = state.speed;
          await audio.play();
          state.isPlaying = true;
          syncPlayStateUI();
          recordPlayStats(track);
          updateMediaSession(track);
          loadLyricsFor(track);
          toast("Playing the same song from another source");
          return;
        }
      } catch {
        // Fall through to the failure toast below.
      }
    }
    state.isPlaying = false;
    syncPlayStateUI();
    toast(`Couldn't play "${track.title}"`);
  }
}

function togglePlay() {
  if (!state.currentTrack) {
    const fallback = state.homeData?.latest?.[0] || state.offlineTracks[0];
    if (fallback) playQueue([fallback], 0, false);
    return;
  }
  if (audio.paused) {
    audio.play().catch(() => toast("Tap again to resume audio"));
  } else {
    audio.pause();
  }
}

function nextTrack() {
  if (!state.queue.length) return;
  let nextIdx;
  if (state.shuffle && state.queue.length > 1) {
    do {
      nextIdx = Math.floor(Math.random() * state.queue.length);
    } while (nextIdx === state.queueIndex);
  } else {
    nextIdx = state.queueIndex + 1;
    if (nextIdx >= state.queue.length) {
      if (state.repeat === "all") nextIdx = 0;
      else return;
    }
  }
  state.queueIndex = nextIdx;
  playTrack(state.queue[nextIdx], { animateDir: "next" });
}

function prevTrack() {
  if (!state.queue.length) return;
  if (audio.currentTime > 3) {
    audio.currentTime = 0;
    return;
  }
  let prevIdx = state.queueIndex - 1;
  if (prevIdx < 0) prevIdx = state.queue.length - 1;
  state.queueIndex = prevIdx;
  playTrack(state.queue[prevIdx], { animateDir: "prev" });
}

function toggleLike(track = state.currentTrack) {
  if (!track) return;
  const idx = state.likes.findIndex((t) => t.id === track.id);
  if (idx >= 0) {
    state.likes.splice(idx, 1);
    toast("Removed from Liked Songs");
  } else {
    state.likes.unshift(track);
    toast("Added to Liked Songs");
  }
  saveState();
  syncLikeUI();
  renderRecentAndFrequent();
  if (state.currentView === "library") renderLibrary();
  if (state.currentView === "profile") renderProfile();
}

function syncLikeUI() {
  const liked = state.currentTrack ? isLiked(state.currentTrack.id) : false;
  $$('[data-action="like"], #miniLikeBtn').forEach((btn) => {
    btn.classList.toggle("liked", liked);
    const svg = btn.querySelector("svg");
    if (svg) svg.setAttribute("fill", liked ? "currentColor" : "none");
  });
}

function updatePlayerMeta(track) {
  const img = track?.image || FALLBACK_ART;
  const title = track?.title || "Ready to play";
  const artist = track?.artist || "Select a track";
  const badge = state.currentBitrate || "Unavailable";

  $("#miniCover").src = img;
  $("#miniTitle").textContent = title;
  $("#miniArtist").textContent = artist;
  $("#heroCoverImg").src = img;

  $("#vtCoverImg").src = img;
  $("#vtTitle").textContent = title;
  $("#vtArtist").textContent = artist;
  $("#vtQualityPill").textContent = badge;

  $("#hzCoverImg").src = img;
  $("#hzTitle").textContent = title;
  $("#hzArtist").textContent = artist;
  $("#hzBitrateBadge").textContent = badge;
  $("#playerSourceLabel").textContent = track?.offline ? "Offline Vault" : track?.source === "audius" ? "Audius" : track?.source === "youtube" ? "YMusic Audio" : "JioSaavn";
  $("#hzAlbumChip").textContent = track?.album || "Audio details";
  syncLikeUI();
}

function syncPlayStateUI() {
  const p = state.isPlaying;
  $$(".ic-play").forEach((el) => (el.style.display = p ? "none" : ""));
  $$(".ic-pause").forEach((el) => (el.style.display = p ? "" : "none"));
  $("#miniDisc").classList.toggle("spinning", p);
  $("#heroDisc").classList.toggle("spinning", p);
  $("#hzVinylDisc").classList.toggle("spinning", p);
  $("#hzGlassSquare").classList.toggle("playing", p);
  $("#hzTonearm").classList.toggle("engaged", p);
  $("#vinylHalo").classList.toggle("active", p);
  $("#hzEqMini").classList.toggle("active", p);
  $("#playerNowDot").classList.toggle("live", p);
  $("#playerNowLabel").textContent = p ? "Now Playing" : "Paused";
  $("#vtArtCard").classList.toggle("playing", p);
  $("#vtArtCard").classList.toggle("paused", !p);
}

function updateMediaSession(track) {
  if (!("mediaSession" in navigator) || !track) return;
  navigator.mediaSession.metadata = new MediaMetadata({
    title: track.title,
    artist: track.artist || "",
    album: track.album || "Vesper",
    artwork: track.image ? [{ src: track.image, sizes: "500x500", type: "image/jpeg" }] : [],
  });
  navigator.mediaSession.setActionHandler("play", () => audio.play());
  navigator.mediaSession.setActionHandler("pause", () => audio.pause());
  navigator.mediaSession.setActionHandler("previoustrack", prevTrack);
  navigator.mediaSession.setActionHandler("nexttrack", nextTrack);
}

// =========================================================
// LYRICS (LRCLIB) + HORIZONTAL AUTO-FALLBACK TO CONTROLS
// =========================================================
async function loadLyricsFor(track) {
  state.lyrics = { found: false, synced: false, lines: [], plain: null };
  $("#hzLyricStatus").textContent = "Searching…";
  $("#hzLyricsScroller").innerHTML = `<div class="empty-state">Looking for synced lyrics…</div>`;
  $("#hzNoLyricsNote").hidden = true;

  if (track.offline) {
    renderLyricsUI();
    return;
  }
  try {
    const out = await apiGet("/api/lyrics", {
      title: track.title,
      artist: track.artist || "",
      album: track.album || "",
      duration: track.durationSec || "",
    });
    if (state.currentTrack?.id !== track.id) return;
    state.lyrics = out;
  } catch {
    state.lyrics = { found: false, synced: false, lines: [], plain: null };
  }
  renderLyricsUI();
}

function renderLyricsUI() {
  const scroller = $("#hzLyricsScroller");
  const status = $("#hzLyricStatus");
  const noNote = $("#hzNoLyricsNote");
  const { found, synced, lines, plain } = state.lyrics;

  if (found && synced && lines.length) {
    status.textContent = "Synced";
    noNote.hidden = true;
    scroller.innerHTML = lines
      .map((l, i) => `<div class="lyric-line" data-lyric-idx="${i}" data-time="${l.time}">${esc(l.text)}</div>`)
      .join("");
    scroller.onclick = (e) => {
      const line = e.target.closest("[data-time]");
      if (!line) return;
      audio.currentTime = Number(line.dataset.time);
    };
    if (state.hzTab === "auto") setHzPane("lyrics");
  } else if (found && plain) {
    status.textContent = "Lyrics";
    noNote.hidden = true;
    scroller.innerHTML = plain
      .split(/\r?\n/)
      .filter((l) => l.trim())
      .map((l) => `<div class="lyric-line plain">${esc(l)}</div>`)
      .join("");
    if (state.hzTab === "auto") setHzPane("lyrics");
  } else {
    status.textContent = "No lyrics";
    noNote.hidden = false;
    scroller.innerHTML = `<div class="empty-state">Lyrics aren't available for this track yet — switched to the Glass Control Deck.</div>`;
    // Prompt spec: in Horizontal mode, if lyrics not available show music controls on the right!
    if (state.hzTab === "auto") setHzPane("controls");
  }

  const livePill = $("#vtLiveLyric");
  if (found && synced && lines.length) {
    livePill.hidden = false;
    $("#vtLiveLyricText").textContent = lines[0]?.text || "♪";
  } else {
    livePill.hidden = true;
  }

  if (state.vtDrawerMode === "lyrics") renderVtDrawer();
}

function updateActiveLyric(currentTime) {
  if (!state.lyrics.synced || !state.lyrics.lines.length) return;
  let idx = -1;
  for (let i = 0; i < state.lyrics.lines.length; i++) {
    if (currentTime >= state.lyrics.lines[i].time - 0.15) idx = i;
    else break;
  }
  if (idx === state.activeLyricIdx) return;
  state.activeLyricIdx = idx;

  if (idx >= 0 && state.lyrics.lines[idx]) {
    $("#vtLiveLyricText").textContent = state.lyrics.lines[idx].text;
  }

  $$("#hzLyricsScroller .lyric-line, #vtDrawerBody .lyric-line").forEach((el) => {
    const active = Number(el.dataset.lyricIdx) === idx;
    el.classList.toggle("active", active);
    if (active && el.closest("#hzLyricsPane.active, #vtDrawer:not([hidden])")) {
      el.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  });
}

function setHzPane(pane) {
  $("#hzLyricsPane").classList.toggle("active", pane === "lyrics");
  $("#hzControlsPane").classList.toggle("active", pane === "controls");
  $("#hzQueuePane").classList.toggle("active", pane === "queue");
  $("#hzEqPane").classList.toggle("active", pane === "eq");
  $("#hzMiniDock").style.display = pane === "controls" ? "none" : "";

  $$(".hz-tab").forEach((t) => {
    const m = t.dataset.hzTab;
    const isAct = (m === "auto" && pane === "lyrics") || m === pane;
    t.classList.toggle("active", isAct);
  });
}

function renderQueueLists() {
  const html = state.queue.length
    ? state.queue.map((t, i) => trackRowHtml(t, i, { showRank: true })).join("")
    : `<div class="empty-state">Queue is empty.</div>`;
  const hzQ = $("#hzQueueList");
  hzQ.innerHTML = html;
  bindTrackContainer(hzQ, state.queue);
  if (state.vtDrawerMode === "queue") renderVtDrawer();
}

// =========================================================
// 5-BAND GLASS EQUALIZER (SAFE WEB AUDIO ENHANCEMENT)
// =========================================================
const EQ_FREQS = [60, 230, 910, 3600, 14000];
const EQ_PRESETS = {
  flat: [0, 0, 0, 0, 0],
  bass: [7, 4, 0, 1, 2],
  vocal: [-2, 1, 5, 4, 1],
  night: [4, 2, 0, -2, -3],
  hall: [5, 2, -1, 3, 5],
  electronic: [6, 3, 0, 4, 6],
};
let audioCtx = null;
let eqFilters = [];
let analyserNode = null;
let frequencyData = null;
let eqGains = [0, 0, 0, 0, 0];

function ensureAudioEQ() {
  if (audioCtx) {
    if (audioCtx.state === "suspended") audioCtx.resume().catch(() => {});
    return true;
  }
  try {
    const AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return false;
    audioCtx = new AC();
    const src = audioCtx.createMediaElementSource(audio);
    analyserNode = audioCtx.createAnalyser();
    analyserNode.fftSize = 256;
    analyserNode.smoothingTimeConstant = 0.78;
    frequencyData = new Uint8Array(analyserNode.frequencyBinCount);
    eqFilters = EQ_FREQS.map((freq, idx) => {
      const f = audioCtx.createBiquadFilter();
      f.type = idx === 0 ? "lowshelf" : idx === EQ_FREQS.length - 1 ? "highshelf" : "peaking";
      f.frequency.value = freq;
      f.Q.value = 1.1;
      f.gain.value = eqGains[idx];
      return f;
    });
    src.connect(eqFilters[0]);
    for (let i = 0; i < eqFilters.length - 1; i++) eqFilters[i].connect(eqFilters[i + 1]);
    eqFilters[eqFilters.length - 1].connect(analyserNode);
    analyserNode.connect(audioCtx.destination);
    animateViz();
    return true;
  } catch {
    return false;
  }
}

function applyEqGains(gains, presetName = null) {
  eqGains = gains.slice();
  eqFilters.forEach((f, i) => {
    try {
      f.gain.value = eqGains[i];
    } catch {}
  });
  $$(".eq-range").forEach((inp) => {
    const i = Number(inp.dataset.band);
    if (Number.isFinite(eqGains[i])) inp.value = eqGains[i];
  });
  if (presetName) {
    $$(".eq-preset").forEach((b) => b.classList.toggle("active", b.dataset.preset === presetName));
  }
}

function buildEqMarkup() {
  return `
    <div class="eq-stage">
      <div class="eq-presets">
        ${Object.keys(EQ_PRESETS)
          .map(
            (k) => `<button class="eq-preset ${k === "flat" ? "active" : ""}" data-preset="${k}">${
              k === "bass" ? "Bass Boost" : k === "night" ? "Late Night" : k === "hall" ? "Concert" : k.charAt(0).toUpperCase() + k.slice(1)
            }</button>`
          )
          .join("")}
      </div>
      <div class="eq-sliders">
        ${EQ_FREQS.map(
          (f, i) => `<div class="eq-band"><input type="range" min="-12" max="12" step="1" value="${eqGains[i]}" data-band="${i}" class="eq-range" /><span>${
            f >= 1000 ? `${(f / 1000).toFixed(f % 1000 ? 1 : 0)}k` : f
          }Hz</span></div>`
        ).join("")}
      </div>
      <p class="eq-note">5-band glass equalizer · applies live on supported streams &amp; offline files.</p>
    </div>`;
}

function bindEqControls(root = document) {
  $$(".eq-preset", root).forEach((btn) => {
    btn.onclick = () => {
      ensureAudioEQ();
      const key = btn.dataset.preset;
      if (EQ_PRESETS[key]) {
        applyEqGains(EQ_PRESETS[key], key);
        toast(`EQ: ${btn.textContent}`);
      }
    };
  });
  $$(".eq-range", root).forEach((inp) => {
    inp.oninput = () => {
      ensureAudioEQ();
      const i = Number(inp.dataset.band);
      eqGains[i] = Number(inp.value);
      if (eqFilters[i]) eqFilters[i].gain.value = eqGains[i];
      $$(".eq-preset").forEach((b) => b.classList.remove("active"));
    };
  });
}

// =========================================================
// PLAYER OVERLAY — PURE ORIENTATION-DRIVEN LAYOUT
// =========================================================
const landscapeMQ = window.matchMedia("(orientation: landscape) and (min-width: 520px)");

function syncOrientation() {
  // Desktop windows keep the full horizontal artwork + controls layout even
  // when the user resizes the window into a tall shape.
  const isLand = Boolean(window.vesperDesktop?.isDesktop) || landscapeMQ.matches;
  state.playerMode = isLand ? "horizontal" : "vertical";
  $("#playerOverlay").dataset.orientation = isLand ? "landscape" : "portrait";
}

if (landscapeMQ.addEventListener) landscapeMQ.addEventListener("change", syncOrientation);
window.addEventListener("resize", syncOrientation);
window.addEventListener("orientationchange", syncOrientation);

function setPlayerOpen(open) {
  state.playerOpen = open;
  const ov = $("#playerOverlay");
  ov.classList.toggle("open", open);
  ov.setAttribute("aria-hidden", String(!open));
  if (open) { syncOrientation(); animateViz(); }
  else if (vizFrame) { cancelAnimationFrame(vizFrame); vizFrame = 0; }
}

function renderVtDrawer() {
  const drawer = $("#vtDrawer");
  const body = $("#vtDrawerBody");
  if (!state.vtDrawerMode) {
    drawer.hidden = true;
    $$(".vt-extras .extra-btn").forEach((b) => b.classList.remove("active"));
    return;
  }
  drawer.hidden = false;
  $("#btnVtLyrics").classList.toggle("active", state.vtDrawerMode === "lyrics");
  $("#btnVtQueue").classList.toggle("active", state.vtDrawerMode === "queue");
  $("#btnVtEq").classList.toggle("active", state.vtDrawerMode === "eq");

  if (state.vtDrawerMode === "lyrics") {
    $("#vtDrawerTitle").textContent = state.lyrics.synced ? "Synced Lyrics" : "Lyrics";
    body.innerHTML = $("#hzLyricsScroller").outerHTML;
    body.onclick = (e) => {
      const line = e.target.closest("[data-time]");
      if (line) audio.currentTime = Number(line.dataset.time);
    };
  } else if (state.vtDrawerMode === "eq") {
    $("#vtDrawerTitle").textContent = "Equalizer & FX";
    body.innerHTML = buildEqMarkup();
    bindEqControls(body);
  } else {
    $("#vtDrawerTitle").textContent = "Up Next Queue";
    body.innerHTML = state.queue.length
      ? state.queue.map((t, i) => trackRowHtml(t, i, { showRank: true })).join("")
      : `<div class="empty-state">Queue is empty.</div>`;
    bindTrackContainer(body, state.queue);
  }
}

// Artwork gestures complement the visible player controls.
const swipeStage = $("#vtSwipeStage");
let artDrag = null;
let artLongPress = null;
let lastArtworkTap = 0;
swipeStage.addEventListener("pointerdown", (e) => {
  artDrag = { x: e.clientX, y: e.clientY, dx: 0, dy: 0, longPressed: false };
  clearTimeout(artLongPress);
  artLongPress = setTimeout(() => {
    if (!artDrag) return;
    artDrag.longPressed = true;
    if (state.currentTrack) openAddToPlaylistModal(state.currentTrack);
  }, 560);
});
swipeStage.addEventListener("pointermove", (e) => {
  if (!artDrag) return;
  artDrag.dx = e.clientX - artDrag.x;
  artDrag.dy = e.clientY - artDrag.y;
  if (Math.hypot(artDrag.dx, artDrag.dy) > 12) clearTimeout(artLongPress);
  const card = $("#vtArtCard");
  if (Math.abs(artDrag.dy) > Math.abs(artDrag.dx)) return;
  card.style.transition = "none";
  card.style.transform = `translateX(${artDrag.dx * 0.45}px) rotate(${artDrag.dx * 0.03}deg) scale(0.96)`;
});
const endArtSwipe = () => {
  if (!artDrag) return;
  clearTimeout(artLongPress);
  const { dx, dy, longPressed } = artDrag;
  const card = $("#vtArtCard");
  card.style.transition = "";
  card.style.transform = "";
  artDrag = null;
  if (longPressed) return;
  if (Math.abs(dx) < 26 && Math.abs(dy) < 26) {
    const now = performance.now();
    if (now - lastArtworkTap < 320) {
      toggleLike();
      toast("Favorite updated");
      lastArtworkTap = 0;
    } else lastArtworkTap = now;
    return;
  }
  if (dx < -65) nextTrack();
  else if (dx > 65) prevTrack();
  else if (dy < -65) {
    if (state.playerMode === "vertical") { state.vtDrawerMode = "lyrics"; renderVtDrawer(); }
    else setHzPane("lyrics");
    toast("Lyrics");
  } else if (dy > 65) {
    if (state.playerMode === "vertical") { state.vtDrawerMode = "queue"; renderVtDrawer(); }
    else setHzPane("queue");
    toast("Queue");
  }
};
swipeStage.addEventListener("pointerup", endArtSwipe);
swipeStage.addEventListener("pointercancel", endArtSwipe);

// =========================================================
// SMOOTH AUDIO SPECTRUM VISUALIZER (BOTH MODES)
// =========================================================
function drawVisualizer(canvas, barCount, heightScale = 1) {
  if (!canvas) return;
  const ctx = canvas.getContext("2d");
  const w = canvas.width;
  const h = canvas.height;
  ctx.clearRect(0, 0, w, h);
  const gap = 4;
  const bw = (w - gap * (barCount - 1)) / barCount;
  if (!analyserNode || !frequencyData || !state.isPlaying) {
    ctx.fillStyle = "rgba(220,225,235,0.34)";
    ctx.fillRect(0, h / 2 - 1, w, 2);
    return;
  }
  analyserNode.getByteFrequencyData(frequencyData);
  for (let i = 0; i < barCount; i++) {
    const bin = Math.min(frequencyData.length - 1, Math.floor((i / barCount) * frequencyData.length * 0.78));
    const wave = frequencyData[bin] / 255;
    const bh = Math.max(4, wave * (h - 6) * heightScale);
    const x = i * (bw + gap);
    const y = (h - bh) / 2;
    const grad = ctx.createLinearGradient(0, y, 0, y + bh);
    grad.addColorStop(0, getComputedStyle(document.documentElement).getPropertyValue("--accent-a").trim() || "#86A7B5");
    grad.addColorStop(0.5, getComputedStyle(document.documentElement).getPropertyValue("--accent-b").trim() || "#758B9D");
    grad.addColorStop(1, getComputedStyle(document.documentElement).getPropertyValue("--accent-c").trim() || "#A18F76");
    ctx.fillStyle = grad;
    ctx.beginPath();
    ctx.roundRect ? ctx.roundRect(x, y, bw, bh, bw / 2) : ctx.rect(x, y, bw, bh);
    ctx.fill();
  }
}

let vizFrame = 0;
function animateViz() {
  if (!state.playerOpen || document.hidden || vizFrame) return;
  const render = () => {
    if (!state.playerOpen || document.hidden) { vizFrame = 0; return; }
    if (state.playerMode === "vertical") drawVisualizer($("#vtVizCanvas"), 32, 0.95);
    else drawVisualizer($("#hzVizCanvas"), 38, 0.92);
    if (state.isPlaying && analyserNode) vizFrame = requestAnimationFrame(render);
    else vizFrame = 0;
  };
  render();
}

// =========================================================
// MODALS (PLAYLISTS & PROFILE)
// =========================================================
function openModal(title, html) {
  $("#modalTitle").textContent = title;
  $("#modalBody").innerHTML = html;
  $("#modalBackdrop").hidden = false;
}
function closeModal() {
  $("#modalBackdrop").hidden = true;
}

function showAudioDetails() {
  if (!state.currentTrack) return toast("Play a track to view audio details.");
  const streamQuality = state.currentBitrate && /kbps|offline/i.test(state.currentBitrate) ? state.currentBitrate : "Unavailable";
  const source = state.currentTrack.offline ? "Local file" : state.currentTrack.source === "audius" ? "Audius stream" : state.currentTrack.source === "youtube" ? "YMusic audio stream" : "JioSaavn stream";
  openModal("Audio details", `
    <div class="audio-detail-list">
      <div class="setting-row"><strong>Source</strong><span>${esc(source)}</span></div>
      <div class="setting-row"><strong>Stream quality</strong><span>${esc(streamQuality)}</span></div>
      <div class="setting-row"><strong>Codec</strong><span>Unavailable</span></div>
      <div class="setting-row"><strong>Sample rate / bit depth</strong><span>Unavailable</span></div>
      <div class="setting-row"><strong>Output route</strong><span>Not exposed by this player</span></div>
    </div>
    <div class="modal-actions"><button class="pill-btn primary-glass compact" id="closeAudioDetails">Done</button></div>`);
  $("#closeAudioDetails").onclick = closeModal;
}

function openNewPlaylistModal() {
  openModal(
    "Create Playlist",
    `
    <input class="modal-input" id="newPlInput" placeholder="e.g. Late Night Drives" maxlength="40" />
    <div class="modal-actions">
      <button class="pill-btn subtle-glass compact" id="cancelModalBtn">Cancel</button>
      <button class="pill-btn primary-glass compact" id="confirmNewPl">Create</button>
    </div>`
  );
  $("#cancelModalBtn").onclick = closeModal;
  $("#confirmNewPl").onclick = () => {
    const name = $("#newPlInput").value.trim();
    if (!name) return;
    state.playlists.unshift({ id: `pl-${Date.now()}`, title: name, tracks: [] });
    saveState();
    renderLibrary();
    closeModal();
    toast(`Created "${name}"`);
  };
  $("#newPlInput").focus();
}

function openAddToPlaylistModal(track = state.currentTrack) {
  if (!track) return toast("Play a song first to save it.");
  const items = state.playlists
    .map(
      (p) => `<button class="modal-pl-item" data-add-pl="${esc(p.id)}">
        <span>${esc(p.title)}</span>
        <span class="muted small">${p.tracks.length} tracks</span>
      </button>`
    )
    .join("");
  openModal(
    "Add to Playlist",
    `
    <p class="muted small" style="margin-bottom:12px">Save <strong>${esc(track.title)}</strong> to:</p>
    ${items || `<div class="empty-state" style="margin-bottom:12px">No custom playlists yet.</div>`}
    <div class="modal-actions">
      <button class="pill-btn primary-glass compact" id="quickCreatePl">+ New Playlist</button>
    </div>`
  );
  $$("[data-add-pl]").forEach((btn) => {
    btn.onclick = () => {
      const pl = state.playlists.find((p) => p.id === btn.dataset.addPl);
      if (!pl) return;
      if (!pl.tracks.some((t) => t.id === track.id)) {
        pl.tracks.push(track);
        saveState();
        toast(`Added to "${pl.title}"`);
      } else {
        toast(`Already in "${pl.title}"`);
      }
      renderLibrary();
      closeModal();
    };
  });
  $("#quickCreatePl").onclick = openNewPlaylistModal;
}

function openEditProfileModal() {
  openModal(
    "Edit Listener Name",
    `
    <input class="modal-input" id="editNameInput" value="${esc(state.userName)}" maxlength="30" />
    <div class="modal-actions">
      <button class="pill-btn subtle-glass compact" id="cancelModalBtn">Cancel</button>
      <button class="pill-btn primary-glass compact" id="saveNameBtn">Save</button>
    </div>`
  );
  $("#cancelModalBtn").onclick = closeModal;
  $("#saveNameBtn").onclick = () => {
    const val = $("#editNameInput").value.trim();
    if (!val) return;
    state.userName = val;
    saveState();
    renderProfile();
    closeModal();
    toast("Profile updated");
  };
}

// =========================================================
// WIRE EVENTS
// =========================================================
audio.addEventListener("play", () => {
  state.isPlaying = true;
  syncPlayStateUI();
  animateViz();
});
audio.addEventListener("pause", () => {
  state.isPlaying = false;
  syncPlayStateUI();
  animateViz();
});
audio.addEventListener("ended", () => {
  if (state.repeat === "one") {
    audio.currentTime = 0;
    audio.play();
  } else {
    nextTrack();
  }
});

let lastStatTick = Date.now();
audio.addEventListener("timeupdate", () => {
  const cur = audio.currentTime || 0;
  const dur = audio.duration || state.currentTrack?.durationSec || 0;
  const pct = dur ? Math.min(100, (cur / dur) * 100) : 0;

  $("#miniProgress").style.width = `${pct}%`;
  $("#vtSeekSlider").value = pct;
  $("#hzSeekSlider").value = pct;
  $("#hzDockSeek").value = pct;
  $("#vtCurTime").textContent = fmtTime(cur);
  $("#vtDurTime").textContent = fmtTime(dur);
  $("#hzCurTime").textContent = fmtTime(cur);
  $("#hzDurTime").textContent = fmtTime(dur);
  $("#hzDockCur").textContent = fmtTime(cur);
  $("#hzDockDur").textContent = fmtTime(dur);

  updateActiveLyric(cur);

  // Accumulate listening time every ~4s
  const now = Date.now();
  if (state.isPlaying && now - lastStatTick > 4000) {
    const delta = Math.round((now - lastStatTick) / 1000);
    lastStatTick = now;
    if (delta > 0 && delta < 15) {
      state.totalSeconds += delta;
      const tk = todayKey();
      state.dailyActivity[tk] = (state.dailyActivity[tk] || 0) + delta;
      saveState();
    }
  }
});

["#vtSeekSlider", "#hzSeekSlider", "#hzDockSeek"].forEach((sel) => {
  $(sel).addEventListener("input", (e) => {
    const dur = audio.duration || state.currentTrack?.durationSec || 0;
    if (dur) audio.currentTime = (Number(e.target.value) / 100) * dur;
  });
});

$("#hzVolumeSlider").addEventListener("input", (e) => {
  const v = Number(e.target.value);
  audio.volume = v;
  $("#hzVolPct").textContent = `${Math.round(v * 100)}%`;
});

$$('[data-action="toggle"], #miniPlayBtn').forEach((b) => b.addEventListener("click", togglePlay));
$$('[data-action="next"], #miniNextBtn').forEach((b) => b.addEventListener("click", nextTrack));
$$('[data-action="prev"]').forEach((b) => b.addEventListener("click", prevTrack));
$$('[data-action="like"], #miniLikeBtn').forEach((b) => b.addEventListener("click", () => toggleLike()));
$$('[data-action="shuffle"]').forEach((b) =>
  b.addEventListener("click", () => {
    state.shuffle = !state.shuffle;
    $$('[data-action="shuffle"]').forEach((x) => x.classList.toggle("active", state.shuffle));
    toast(state.shuffle ? "Shuffle on" : "Shuffle off");
  })
);
$$('[data-action="repeat"]').forEach((b) =>
  b.addEventListener("click", () => {
    state.repeat = state.repeat === "off" ? "all" : state.repeat === "all" ? "one" : "off";
    $$('[data-action="repeat"]').forEach((x) => x.classList.toggle("active", state.repeat !== "off"));
    $$(".repeat-one-dot").forEach((d) => (d.hidden = state.repeat !== "one"));
    toast(`Repeat: ${state.repeat}`);
  })
);

// Tap glass square / vinyl disc to play or pause
$("#hzGlassSquare").addEventListener("click", togglePlay);
$("#hzGlassSquare").addEventListener("keydown", (e) => {
  if (e.code === "Space" || e.code === "Enter") {
    e.preventDefault();
    togglePlay();
  }
});

// Swipe down on player header to collapse
let hdrDragY = null;
$("#playerHeader").addEventListener("pointerdown", (e) => {
  if (e.target.closest("button")) return;
  hdrDragY = e.clientY;
});
window.addEventListener("pointerup", (e) => {
  if (hdrDragY === null) return;
  if (e.clientY - hdrDragY > 55 && state.playerOpen) setPlayerOpen(false);
  hdrDragY = null;
});

// Share track
$("#btnPlayerShare").onclick = async () => {
  const t = state.currentTrack;
  if (!t) return toast("Nothing playing to share yet.");
  const text = `Listening to "${t.title}" by ${t.artist || "Unknown"} on Vesper`;
  if (navigator.share) {
    try {
      await navigator.share({ title: t.title, text });
      return;
    } catch {}
  }
  try {
    await navigator.clipboard.writeText(text);
    toast("Track copied to clipboard");
  } catch {
    toast(text);
  }
};

$("#btnHeroPlay").onclick = () => {
  const list = state.homeData?.latest?.length ? state.homeData.latest : state.offlineTracks;
  if (list.length) playQueue(list, 0, true);
  else toast("No tracks ready yet.");
};
$("#btnHeroShuffle").onclick = () => {
  const list = [...(state.homeData?.trending || []), ...(state.homeData?.latest || [])];
  if (!list.length) return;
  state.shuffle = true;
  $$('[data-action="shuffle"]').forEach((x) => x.classList.add("active"));
  playQueue(list, Math.floor(Math.random() * list.length), true);
};
$("#btnClearRecent").onclick = () => {
  state.recent = [];
  saveState();
  renderRecentAndFrequent();
  toast("Recently listened cleared");
};
$("#btnRefreshHome").onclick = () => loadHome(true);

$("#btnReplayIntro").onclick = playLaunchAnimation;
$("#splashSkip").onclick = dismissSplash;
$("#splashOverlay").addEventListener("click", (e) => {
  if (e.target === $("#splashOverlay")) dismissSplash();
});
$("#btnOpenPlayerTop").onclick = () => setPlayerOpen(true);
$("#btnQuickProfile").onclick = () => switchView("profile");
$("#brandLockup").onclick = () => switchView("home");
$("#miniExpandArea").onclick = () => setPlayerOpen(true);
$("#btnClosePlayer").onclick = () => setPlayerOpen(false);
$("#btnPlayerAddPl").onclick = () => openAddToPlaylistModal();

$$(".hz-tab").forEach((t) => {
  t.addEventListener("click", () => {
    const mode = t.dataset.hzTab;
    state.hzTab = mode;
    if (mode === "controls") setHzPane("controls");
    else if (mode === "queue") setHzPane("queue");
    else if (mode === "eq") setHzPane("eq");
    else setHzPane(state.lyrics.found ? "lyrics" : "controls");
  });
});

bindEqControls($("#hzEqStage"));

function cycleSpeed() {
  const speeds = [1, 1.25, 1.5, 0.75];
  state.speed = speeds[(speeds.indexOf(state.speed) + 1) % speeds.length];
  audio.playbackRate = state.speed;
  $("#speedLabel").textContent = `${state.speed}x`;
  $("#hzSpeedLabel").textContent = `${state.speed}x`;
  toast(`Speed ${state.speed}x`);
}

function cycleSleepTimer() {
  clearTimeout(state.sleepTimerId);
  const steps = [0, 15, 30, 60];
  state.sleepMinutes = steps[(steps.indexOf(state.sleepMinutes) + 1) % steps.length];
  const label = state.sleepMinutes ? `${state.sleepMinutes}m` : "Timer";
  $("#sleepLabel").textContent = label;
  $("#hzSleepLabel").textContent = label;
  if (state.sleepMinutes) {
    state.sleepTimerId = setTimeout(() => {
      audio.pause();
      state.sleepMinutes = 0;
      $("#sleepLabel").textContent = "Timer";
      $("#hzSleepLabel").textContent = "Timer";
      toast("Sleep timer paused playback");
    }, state.sleepMinutes * 60_000);
    toast(`Sleep timer set for ${state.sleepMinutes} min`);
  } else {
    toast("Sleep timer off");
  }
}

$("#vtLiveLyric").onclick = () => {
  state.vtDrawerMode = "lyrics";
  renderVtDrawer();
};
$("#btnVtLyrics").onclick = () => {
  state.vtDrawerMode = state.vtDrawerMode === "lyrics" ? null : "lyrics";
  renderVtDrawer();
};
$("#btnVtEq").onclick = () => {
  state.vtDrawerMode = state.vtDrawerMode === "eq" ? null : "eq";
  renderVtDrawer();
};
$("#btnVtQueue").onclick = () => {
  state.vtDrawerMode = state.vtDrawerMode === "queue" ? null : "queue";
  renderVtDrawer();
};
$("#btnCloseVtDrawer").onclick = () => {
  state.vtDrawerMode = null;
  renderVtDrawer();
};
$("#btnVtSpeed").onclick = cycleSpeed;
$("#hzSpeedChip").onclick = cycleSpeed;
$("#btnVtSleep").onclick = cycleSleepTimer;
$("#hzSleepChip").onclick = cycleSleepTimer;

// Search wiring
$("#searchInput").addEventListener("input", (e) => {
  clearTimeout(searchTimer);
  const val = e.target.value;
  $("#searchClear").hidden = !val;
  searchTimer = setTimeout(() => runSearch(val), 280);
});
$("#searchClear").onclick = () => {
  $("#searchInput").value = "";
  runSearch("");
};
$$("#searchChips .chip-glass, .mood-tile").forEach((el) => {
  el.addEventListener("click", () => {
    $("#searchInput").value = el.dataset.q;
    runSearch(el.dataset.q);
  });
});

// Library wiring
$$("#libSegment .segmented-btn").forEach((b) => b.addEventListener("click", () => setLibTab(b.dataset.libTab)));
$("#btnNewPlaylist").onclick = openNewPlaylistModal;
$("#btnClosePlaylistDetail").onclick = () => ($("#playlistDetail").hidden = true);
$("#offlineFileInput").addEventListener("change", (e) => {
  importOfflineFiles(e.target.files);
  e.target.value = "";
});
const dropZone = $("#offlineDrop");
dropZone.addEventListener("dragover", (e) => {
  e.preventDefault();
  dropZone.classList.add("dragover");
});
dropZone.addEventListener("dragleave", () => dropZone.classList.remove("dragover"));
dropZone.addEventListener("drop", (e) => {
  e.preventDefault();
  dropZone.classList.remove("dragover");
  importOfflineFiles(e.dataTransfer.files);
});

// Profile wiring
$("#btnEditProfile").onclick = openEditProfileModal;
$("#qualitySelect").value = state.quality;
$("#qualitySelect").addEventListener("change", (e) => {
  state.quality = e.target.value;
  saveState();
  updateGreeting();
  toast(`Streaming quality: ${state.quality}`);
});
$("#vtQualityPill").addEventListener("click", showAudioDetails);
$("#hzAlbumChip").addEventListener("click", showAudioDetails);

function syncThemeControls() {
  $("#dynamicThemeToggle").checked = state.dynamicArtworkTheme;
  $("#themeTransitionSelect").value = state.themeTransition;
  $("#themeAtmosphereSelect").value = state.themeAtmosphere;
  $("#glassIntensitySelect").value = state.glassIntensity;
  $("#reduceMotionToggle").checked = state.reduceMotion;
}

function updateThemePreference(key, value, message) {
  state[key] = value;
  saveState();
  applyArtworkTheme(state.currentTrack);
  if (message) toast(message);
}

$("#dynamicThemeToggle").addEventListener("change", (e) => updateThemePreference("dynamicArtworkTheme", e.target.checked, e.target.checked ? "Artwork theme on" : "Artwork theme off"));
$("#themeTransitionSelect").addEventListener("change", (e) => updateThemePreference("themeTransition", e.target.value));
$("#themeAtmosphereSelect").addEventListener("change", (e) => updateThemePreference("themeAtmosphere", e.target.value));
$("#glassIntensitySelect").addEventListener("change", (e) => updateThemePreference("glassIntensity", e.target.value));
$("#reduceMotionToggle").addEventListener("change", (e) => updateThemePreference("reduceMotion", e.target.checked, e.target.checked ? "Reduced motion on" : "Reduced motion off"));

$("#modalClose").onclick = closeModal;
$("#modalBackdrop").addEventListener("click", (e) => {
  if (e.target === $("#modalBackdrop")) closeModal();
});

// Keyboard shortcuts
document.addEventListener("keydown", (e) => {
  if (["INPUT", "TEXTAREA", "SELECT"].includes(e.target.tagName)) return;
  if (e.code === "Space") {
    e.preventDefault();
    togglePlay();
  } else if (e.code === "ArrowRight") nextTrack();
  else if (e.code === "ArrowLeft") prevTrack();
  else if (e.code === "Escape" && state.playerOpen) setPlayerOpen(false);
});

// =========================================================
// BOOT
// =========================================================
function boot() {
  renderCreatorFooters();
  updateStreak();
  updateGreeting();
  renderRecentAndFrequent();
  renderProfile();
  renderLibrary();
  loadOfflineTracks();
  positionNavSlider(0, true);
  syncOrientation();
  syncThemeControls();
  applyArtworkTheme(state.currentTrack);
  animateViz();
  playLaunchAnimation();
  loadHome();
}

boot();

document.addEventListener("visibilitychange", () => {
  if (document.hidden && vizFrame) { cancelAnimationFrame(vizFrame); vizFrame = 0; }
  else animateViz();
});
