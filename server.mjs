// Vesper Music Server — zero-dependency JioSaavn + LRCLIB proxy & static host.
// Run: node server.mjs (default port 8787, or PORT=xxxx node server.mjs)

import http from "node:http";
import { readFile } from "node:fs/promises";
import { extname, join, normalize } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import { decryptJioSaavnUrl } from "./des.mjs";

const BASE = "https://www.jiosaavn.com/api.php";
const HEADERS = {
  "User-Agent":
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36",
  Accept: "application/json",
  "Accept-Language": "en-IN,en;q=0.9",
  "X-Requested-With": "XMLHttpRequest",
  Referer: "https://www.jiosaavn.com/",
  Origin: "https://www.jiosaavn.com",
  Cookie: "explicit_content=1",
};
const PORT = Number(process.env.PORT || 4321);
const ROOT = fileURLToPath(new URL(".", import.meta.url));
const PUBLIC_DIR = join(ROOT, "public");

// ---------------------------------------------------------------- upstream cache
const cache = new Map();
async function requestJson(url, ttlMs = 10 * 60_000, extraHeaders = {}) {
  const hit = cache.get(url);
  if (hit && Date.now() - hit.at < ttlMs) return hit.json;
  let lastErr;
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      const res = await fetch(url, {
        headers: { ...HEADERS, ...extraHeaders },
        signal: AbortSignal.timeout(10_000),
      });
      if (!res.ok) {
        if ((res.status === 408 || res.status === 429 || res.status >= 500) && attempt === 0) {
          await new Promise((r) => setTimeout(r, 300));
          continue;
        }
        throw new Error(`HTTP ${res.status}`);
      }
      const json = await res.json();
      cache.set(url, { at: Date.now(), json });
      if (cache.size > 600) cache.clear();
      return json;
    } catch (e) {
      lastErr = e;
      if (attempt === 0) await new Promise((r) => setTimeout(r, 300));
    }
  }
  throw lastErr;
}

const enc = encodeURIComponent;
async function searchSongs(query, n = 40) {
  const url = `${BASE}?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=wap6dot0&q=${enc(query)}&p=1&n=${n}`;
  const root = await requestJson(url);
  const results = root.results ?? root.songs ?? [];
  return (Array.isArray(results) ? results : results.results ?? []).filter((s) => s && s.id);
}

async function getSongDetails(songId) {
  const url = `${BASE}?__call=song.getDetails&_format=json&_marker=0&api_version=4&ctx=android&pids=${enc(songId)}`;
  const root = await requestJson(url);
  if (Array.isArray(root.songs)) return root.songs[0] ?? null;
  if (root.songs && typeof root.songs === "object") return root.songs[songId] ?? Object.values(root.songs)[0] ?? null;
  return root[songId] ?? (root.more_info ? root : Object.values(root).find((v) => v && typeof v === "object") ?? null);
}

// ---------------------------------------------------------------- model
const decodeHtml = (s = "") =>
  String(s)
    .replace(/&amp;/gi, "&")
    .replace(/&#0*39;|&apos;/gi, "'")
    .replace(/&quot;/gi, '"')
    .replace(/&lt;/gi, "<")
    .replace(/&gt;/gi, ">");

function toTrack(song) {
  const mi = song.more_info ?? {};
  const image = String(song.image ?? "").replace("150x150", "500x500").replace("50x50", "500x500");
  return {
    id: song.id,
    title: decodeHtml(song.title),
    artist: decodeHtml(mi.singers || mi.primary_artists || song.subtitle || ""),
    album: decodeHtml(mi.album || ""),
    durationSec: Number(mi.duration || song.duration || 0) || null,
    image: image || null,
    language: song.language || null,
    year: song.year || null,
    supports320: String(mi["320kbps"] ?? "") === "true",
    pageUrl: song.perma_url || null,
    source: "jiosaavn",
    _encryptedUrl: mi.encrypted_media_url || song.encrypted_media_url || "",
    _directUrl: mi.media_url || song.media_url || "",
  };
}

// ---------------------------------------------------------------- Audius Public API
const AUDIUS_APP = "vesper_music";
let audiusHostCache = { at: 0, host: "https://discoveryprovider.audius.co" };
const audiusHeaders = { Accept: "application/json", "User-Agent": "VesperMusic/1.0" };

async function getAudiusHost() {
  if (audiusHostCache.host && Date.now() - audiusHostCache.at < 30 * 60_000) return audiusHostCache.host;
  try {
    const res = await fetch("https://api.audius.co", { headers: audiusHeaders, signal: AbortSignal.timeout(5_000) });
    if (res.ok) {
      const json = await res.json();
      const first = Array.isArray(json.data) ? json.data.find((u) => typeof u === "string" && u.startsWith("https://")) : null;
      if (first) audiusHostCache = { at: Date.now(), host: first.replace(/\/+$/, "") };
    }
  } catch {
    // Keep fallback discovery host
  }
  return audiusHostCache.host;
}

function toAudiusTrack(item, host) {
  if (!item || !item.id) return null;
  const art = item.artwork || {};
  const image = art["480x480"] || art["1000x1000"] || art["150x150"] || null;
  return {
    id: `audius:${item.id}`,
    title: String(item.title || "Untitled").trim(),
    artist: String(item.user?.name || item.user?.handle || "Audius Artist").trim(),
    album: String(item.genre || "Audius").trim(),
    durationSec: Number(item.duration || 0) || null,
    image,
    language: null,
    year: item.release_date ? String(item.release_date).slice(0, 4) : null,
    supports320: false,
    pageUrl: item.permalink ? `https://audius.co${item.permalink}` : null,
    source: "audius",
    streamUrl: `${host}/v1/tracks/${enc(item.id)}/stream?app_name=${AUDIUS_APP}`,
  };
}

async function searchAudius(query, limit = 16) {
  const host = await getAudiusHost();
  const url = `${host}/v1/tracks/search?query=${enc(query)}&app_name=${AUDIUS_APP}&limit=${limit}`;
  const json = await requestJson(url, 8 * 60_000, audiusHeaders);
  const rows = Array.isArray(json.data) ? json.data : [];
  return rows.map((r) => toAudiusTrack(r, host)).filter(Boolean);
}

async function getAudiusTrending(limit = 12) {
  const host = await getAudiusHost();
  const url = `${host}/v1/tracks/trending?app_name=${AUDIUS_APP}&time=week&limit=${limit}`;
  const json = await requestJson(url, 15 * 60_000, audiusHeaders);
  const rows = Array.isArray(json.data) ? json.data : [];
  return rows.map((r) => toAudiusTrack(r, host)).filter(Boolean);
}

async function getAudiusTrackById(rawId) {
  const host = await getAudiusHost();
  const url = `${host}/v1/tracks/${enc(rawId)}?app_name=${AUDIUS_APP}`;
  const json = await requestJson(url, 10 * 60_000, audiusHeaders);
  if (!json?.data) return null;
  return toAudiusTrack(json.data, host);
}

function mergeTracksDynamic(jioList, audiusList, maxTotal = 32) {
  const out = [];
  const seenKeys = new Set();
  const push = (t) => {
    if (!t || !t.id) return false;
    const key = `${norm(t.title)}::${norm(String(t.artist || "").split(/,|&|\bfeat\.?\b|\bft\.?\b/i)[0])}`;
    if (seenKeys.has(t.id) || (key !== "::" && seenKeys.has(key))) return false;
    seenKeys.add(t.id);
    if (key !== "::") seenKeys.add(key);
    out.push(t);
    return true;
  };
  // Prioritize JioSaavn matches first, then seamlessly fill with unique Audius tracks
  for (const t of jioList) if (out.length < maxTotal) push(t);
  for (const t of audiusList) if (out.length < maxTotal) push(t);
  return out;
}

function publicTrack(song) {
  const { _encryptedUrl, _directUrl, ...t } = toTrack(song);
  return t;
}

const RENDITION = /_(48|96|160|320)\.(mp4|aac|mp3)(?=[?#]|$)/i;
function selectRendition(track, quality = "auto") {
  const raw = track._encryptedUrl
    ? decryptJioSaavnUrl(track._encryptedUrl)
    : String(track._directUrl || "").replace(/^http:/i, "https:");
  if (!raw) return null;
  let parsed;
  try {
    parsed = new URL(raw);
  } catch {
    return null;
  }
  if (!parsed.hostname.toLowerCase().endsWith(".saavncdn.com")) return null;
  const m = raw.match(RENDITION);
  if (!m) return { url: raw, bitrateKbps: null };
  const original = Number(m[1]);
  const ext = m[2];
  let target = original;
  const q = String(quality).toLowerCase();
  if ((q === "320" || q === "auto") && track.supports320) target = 320;
  else if (["48", "96", "160", "320"].includes(q)) {
    target = Math.min(Number(q), track.supports320 ? 320 : original === 320 ? 160 : original);
  }
  if (target !== original) return { url: raw.replace(m[0], `_${target}.${ext}`), bitrateKbps: target };
  return { url: raw, bitrateKbps: original };
}

// ---------------------------------------------------------------- matching
const norm = (s = "") =>
  decodeHtml(s)
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/&/g, " and ")
    .replace(/[^\p{L}\p{N}]+/gu, " ")
    .trim()
    .replace(/\s+/g, " ");
const coreTitle = (s = "") =>
  norm(String(s).replace(/\([^)]*\)|\[[^\]]*\]/g, " ").split(" - ")[0].replace(/\s(?:feat|ft)\.?\s.*$/, ""));
const VERSION_TERMS = [
  "live", "remix", "cover", "karaoke", "instrumental", "slowed", "reverb", "sped",
  "nightcore", "8d", "lofi", "lo fi", "tribute", "version", "female", "male",
  "mashup", "acoustic", "radio edit", "extended",
];
const hasTerm = (text, term) => new RegExp(`(?:^|\\s)${norm(term)}(?:\\s|$)`).test(text);

function scoreMatch(want, track) {
  const title = norm(track.title);
  const artist = norm(track.artist);
  if (!title || !artist) return null;
  const wantTitleCore = coreTitle(want.title);
  const candCore = coreTitle(track.title);
  const sameTitle = (wantTitleCore && wantTitleCore === candCore) || norm(want.title) === title;
  if (!sameTitle) return null;
  const wantArtists = String(want.artist || "")
    .split(/\s*(?:,|&|\/|\bx\b|\band\b|feat\.?|ft\.?|with)\s*/i)
    .map(norm)
    .filter(Boolean);
  const artistWords = new Set(artist.split(" "));
  const sameArtist = wantArtists.some((a) => a && a.split(" ").every((w) => w.length < 2 || artistWords.has(w)));
  if (!sameArtist) return null;
  const wantIdentity = norm(`${want.title} ${want.album ?? ""}`);
  const candIdentity = norm(`${track.title} ${track.album}`);
  const wantHas = (t) => hasTerm(wantIdentity, t);
  if (VERSION_TERMS.some((t) => !wantHas(t) && hasTerm(candIdentity, t))) return null;
  if (VERSION_TERMS.some((t) => hasTerm(norm(want.title), t) && !hasTerm(candIdentity, t))) return null;
  let score = 50;
  if (want.durationSec && track.durationSec) {
    const delta = Math.abs(want.durationSec - track.durationSec);
    if (delta > 15) return null;
    score += delta <= 5 ? 10 : delta <= 12 ? 4 : -5;
  }
  if (want.album && norm(want.album) === norm(track.album)) score += 12;
  return score;
}

async function resolveBest(want, quality) {
  const candidates = [];
  const seen = new Set();
  const add = (songs) => {
    for (const s of songs) {
      const t = toTrack(s);
      if (!seen.has(t.id)) {
        seen.add(t.id);
        candidates.push(t);
      }
    }
  };
  add(await searchSongs(`${want.title} ${want.artist}`));
  let best = null;
  for (const t of candidates) {
    const score = scoreMatch(want, t);
    if (score != null && (!best || score > best.score)) best = { track: t, score };
  }
  if (!best || best.score < 55) {
    add(await searchSongs(want.title));
    for (const t of candidates) {
      const score = scoreMatch(want, t);
      if (score != null && (!best || score > best.score)) best = { track: t, score };
    }
  }
  if (!best) return null;
  const details = (await getSongDetails(best.track.id)) ?? null;
  let track = best.track;
  if (details) {
    const dt = toTrack(details);
    track = {
      ...dt,
      artist: dt.artist || best.track.artist,
      title: dt.title || best.track.title,
      durationSec: dt.durationSec ?? best.track.durationSec,
    };
  }
  const rendition = selectRendition(track, quality);
  if (!rendition) return null;
  const { _encryptedUrl, _directUrl, ...pub } = track;
  return { track: pub, url: rendition.url, bitrateKbps: rendition.bitrateKbps, score: best.score };
}

// ---------------------------------------------------------------- lyrics (LRCLIB)
function parseLrc(lrc = "") {
  const lines = [];
  const re = /\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]/g;
  for (const raw of String(lrc).split(/\r?\n/)) {
    const text = raw.replace(re, "").trim();
    if (!text) continue;
    let m;
    re.lastIndex = 0;
    while ((m = re.exec(raw)) !== null) {
      const min = Number(m[1]);
      const sec = Number(m[2]);
      const frac = m[3] ? Number(m[3].padEnd(3, "0")) / 1000 : 0;
      lines.push({ time: +(min * 60 + sec + frac).toFixed(2), text });
    }
  }
  return lines.sort((a, b) => a.time - b.time);
}

async function fetchLyrics({ title, artist, album, duration }) {
  const cleanTitle = String(title || "").replace(/\([^)]*\)|\[[^\]]*\]/g, "").trim();
  const primaryArtist = String(artist || "").split(/,|&|\bfeat\.?\b|\bft\.?\b/i)[0].trim();
  const lrcHeaders = {
    "User-Agent": "VesperMusic/1.0 (https://localhost)",
    Accept: "application/json",
  };
  try {
    const params = new URLSearchParams({
      track_name: cleanTitle || title,
      artist_name: primaryArtist || artist,
    });
    if (album) params.set("album_name", album);
    if (duration) params.set("duration", String(Math.round(duration)));
    const hit = await requestJson(`https://lrclib.net/api/get?${params.toString()}`, 30 * 60_000, lrcHeaders);
    if (hit && (hit.syncedLyrics || hit.plainLyrics)) {
      return {
        found: true,
        source: "lrclib",
        synced: Boolean(hit.syncedLyrics),
        lines: hit.syncedLyrics ? parseLrc(hit.syncedLyrics) : [],
        plain: hit.plainLyrics || null,
      };
    }
  } catch {
    // Fall through to search
  }
  try {
    const q = `${cleanTitle || title} ${primaryArtist || artist}`.trim();
    const results = await requestJson(`https://lrclib.net/api/search?q=${enc(q)}`, 30 * 60_000, lrcHeaders);
    if (Array.isArray(results) && results.length) {
      const pick = results.find((r) => r.syncedLyrics) || results.find((r) => r.plainLyrics);
      if (pick) {
        return {
          found: true,
          source: "lrclib",
          synced: Boolean(pick.syncedLyrics),
          lines: pick.syncedLyrics ? parseLrc(pick.syncedLyrics) : [],
          plain: pick.plainLyrics || null,
        };
      }
    }
  } catch {
    // Return graceful empty response
  }
  return { found: false, source: null, synced: false, lines: [], plain: null };
}

// ---------------------------------------------------------------- curated home feed
function dedupeTracks(list) {
  const seen = new Set();
  const out = [];
  for (const t of list) {
    if (!t || !t.id || seen.has(t.id)) continue;
    seen.add(t.id);
    out.push(t);
  }
  return out;
}

let homeCache = { at: 0, data: null };
async function getHomeFeed() {
  if (homeCache.data && Date.now() - homeCache.at < 15 * 60_000) return homeCache.data;
  const safeSearch = async (q, n = 12) => {
    try {
      return (await searchSongs(q, n)).map(publicTrack);
    } catch {
      return [];
    }
  };
  const safeAudius = async (fn) => {
    try {
      return await fn();
    } catch {
      return [];
    }
  };
  const [latest, trending, globalHits, chill, punjabi, arijit, audiusTrend] = await Promise.all([
    safeSearch("latest hindi songs 2025 2026", 14),
    safeSearch("top trending songs india", 14),
    safeSearch("english pop hits", 12),
    safeSearch("late night lofi chill vibes", 12),
    safeSearch("ap dhillon karan aujla diljit", 12),
    safeSearch("arijit singh best songs", 12),
    safeAudius(() => getAudiusTrending(12)),
  ]);
  const data = {
    latest: dedupeTracks(latest).slice(0, 12),
    trending: mergeTracksDynamic(dedupeTracks(trending), audiusTrend.slice(0, 4), 14),
    global: mergeTracksDynamic(dedupeTracks(globalHits), audiusTrend.slice(0, 8), 14),
    chill: dedupeTracks(chill).slice(0, 10),
    audiusTrending: audiusTrend.slice(0, 12),
    playlists: [
      {
        id: "pl-midnight-glass",
        title: "Midnight Glass",
        subtitle: "Velvet beats & late-night echoes",
        mood: "Chill",
        gradient: "linear-gradient(135deg, #2b1d5e 0%, #5b2c82 50%, #162447 100%)",
        tracks: dedupeTracks(chill).slice(0, 10),
      },
      {
        id: "pl-audius-wave",
        title: "Audius Underground",
        subtitle: "Fresh indie, phonk & global drops",
        mood: "Audius",
        gradient: "linear-gradient(135deg, #4c1d95 0%, #7e22ce 50%, #0f172a 100%)",
        tracks: audiusTrend.slice(0, 12),
      },
      {
        id: "pl-arijit-gold",
        title: "Arijit After Hours",
        subtitle: "Timeless vocals & soul melodies",
        mood: "Romance",
        gradient: "linear-gradient(135deg, #7f1d44 0%, #b84a62 50%, #24193c 100%)",
        tracks: dedupeTracks(arijit).slice(0, 10),
      },
      {
        id: "pl-punjabi-pulse",
        title: "Punjabi Pulse",
        subtitle: "Bass-forward anthems & fresh heat",
        mood: "Energy",
        gradient: "linear-gradient(135deg, #134e5e 0%, #2b7a78 50%, #1b1f3b 100%)",
        tracks: dedupeTracks(punjabi).slice(0, 10),
      },
      {
        id: "pl-global-prism",
        title: "Global Prism",
        subtitle: "Pop, R&B & worldwide charts",
        mood: "Global",
        gradient: "linear-gradient(135deg, #1d3557 0%, #457b9d 50%, #2b2d42 100%)",
        tracks: mergeTracksDynamic(dedupeTracks(globalHits), audiusTrend, 12),
      },
    ],
    sources: { jiosaavn: true, audius: audiusTrend.length > 0 },
    updatedAt: new Date().toISOString(),
  };
  homeCache = { at: Date.now(), data };
  return data;
}

// ---------------------------------------------------------------- http
function sendJson(res, code, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(code, {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type",
    "Cache-Control": "no-store",
  });
  res.end(body);
}

const MIME = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".mjs": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".webp": "image/webp",
  ".ico": "image/x-icon",
  ".woff2": "font/woff2",
};

async function serveStatic(res, pathname) {
  const rel = pathname === "/" ? "index.html" : pathname.replace(/^\/+/, "");
  const path = normalize(join(PUBLIC_DIR, rel));
  if (!path.startsWith(PUBLIC_DIR)) return sendJson(res, 404, { error: "not found" });
  try {
    const data = await readFile(path);
    res.writeHead(200, { "Content-Type": MIME[extname(path).toLowerCase()] || "application/octet-stream" });
    res.end(data);
  } catch {
    // SPA fallback
    try {
      const indexData = await readFile(join(PUBLIC_DIR, "index.html"));
      res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
      res.end(indexData);
    } catch {
      sendJson(res, 404, { error: "not found" });
    }
  }
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, "http://localhost");
  try {
    if (req.method === "OPTIONS") {
      res.writeHead(204, {
        "Access-Control-Allow-Origin": "*",
        "Access-Control-Allow-Methods": "GET, OPTIONS",
        "Access-Control-Allow-Headers": "Content-Type",
      });
      return res.end();
    }
    if (url.pathname === "/api/health") return sendJson(res, 200, { ok: true, app: "vesper" });
    if (url.pathname === "/api/home") return sendJson(res, 200, await getHomeFeed());
    if (url.pathname === "/api/search") {
      const q = url.searchParams.get("q") || "";
      if (!q.trim()) return sendJson(res, 400, { error: "q is required" });
      const n = Number(url.searchParams.get("n") || 28);
      const [jioRes, audiusRes] = await Promise.allSettled([
        searchSongs(q, n).then((rows) => rows.map(publicTrack)),
        searchAudius(q, Math.min(18, Math.max(10, Math.round(n * 0.6)))),
      ]);
      const jioTracks = jioRes.status === "fulfilled" ? jioRes.value : [];
      const audiusTracks = audiusRes.status === "fulfilled" ? audiusRes.value : [];
      const merged = mergeTracksDynamic(jioTracks, audiusTracks, Math.max(n, 28));
      return sendJson(res, 200, {
        results: merged,
        sources: {
          jiosaavn: merged.filter((t) => t.source !== "audius").length,
          audius: merged.filter((t) => t.source === "audius").length,
        },
      });
    }
    if (url.pathname === "/api/audius/trending") {
      const limit = Number(url.searchParams.get("n") || 16);
      const results = await getAudiusTrending(limit);
      return sendJson(res, 200, { results });
    }
    if (url.pathname === "/api/song") {
      const id = url.searchParams.get("id") || "";
      if (!id) return sendJson(res, 400, { error: "id is required" });
      if (id.startsWith("audius:")) {
        const rawId = id.slice("audius:".length);
        const track = await getAudiusTrackById(rawId);
        if (!track || !track.streamUrl) return sendJson(res, 404, { error: "audius track not found" });
        return sendJson(res, 200, { track, url: track.streamUrl, bitrateKbps: 320, source: "audius" });
      }
      const song = await getSongDetails(id);
      if (!song) return sendJson(res, 404, { error: "song not found" });
      const track = toTrack(song);
      const rendition = selectRendition(track, url.searchParams.get("quality") || "auto");
      if (!rendition) return sendJson(res, 502, { error: "no playable URL" });
      const { _encryptedUrl, _directUrl, ...pub } = track;
      return sendJson(res, 200, { track: pub, url: rendition.url, bitrateKbps: rendition.bitrateKbps, source: "jiosaavn" });
    }
    if (url.pathname === "/api/resolve") {
      const title = url.searchParams.get("title") || "";
      const artist = url.searchParams.get("artist") || "";
      if (!title || !artist) return sendJson(res, 400, { error: "title and artist are required" });
      const duration = Number(url.searchParams.get("duration") || 0) || null;
      const album = url.searchParams.get("album") || null;
      const quality = url.searchParams.get("quality") || "auto";
      const out = await resolveBest({ title, artist, album, durationSec: duration }, quality);
      if (!out) return sendJson(res, 404, { error: "no confident match" });
      return sendJson(res, 200, out);
    }
    if (url.pathname === "/api/lyrics") {
      const title = url.searchParams.get("title") || "";
      const artist = url.searchParams.get("artist") || "";
      if (!title) return sendJson(res, 400, { error: "title is required" });
      const out = await fetchLyrics({
        title,
        artist,
        album: url.searchParams.get("album") || "",
        duration: Number(url.searchParams.get("duration") || 0) || null,
      });
      return sendJson(res, 200, out);
    }
    if (url.pathname.startsWith("/api/")) return sendJson(res, 404, { error: "not found" });
    return serveStatic(res, url.pathname);
  } catch (e) {
    return sendJson(res, 502, { error: String(e?.message || e) });
  }
});

export function startServer(port = PORT) {
  return new Promise((resolve, reject) => {
    const onError = (error) => reject(error);
    server.once("error", onError);
    server.listen(port, "127.0.0.1", () => {
      server.off("error", onError);
      resolve(server.address().port);
    });
  });
}

export function stopServer() {
  if (server.listening) server.close();
}

const entryPath = process.argv[1] ? pathToFileURL(process.argv[1]).href : "";
if (entryPath === import.meta.url) {
  startServer(PORT).then((port) => {
    console.log(`Vesper Music server listening on http://127.0.0.1:${port}`);
  }).catch((error) => {
    console.error("Vesper Music server failed to start:", error);
    process.exitCode = 1;
  });
}
