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
    mediaKind: "audio",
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
    mediaKind: "audio",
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

// ---------------------------------------------------------------- YouTube (InnerTube search + SABR seam)
// Third dynamic source, same pattern as Audius: search always runs in parallel and its hits fill
// whatever JioSaavn/Audius don't have. Session values are scraped from youtube.com like YMusic's
// session bootstrap (clientVersion/visitorData go stale if hardcoded).
//
// Playback seam: YouTube's WEB player is SABR-only now (no direct media URLs without the
// base.js + PO-token stack YMusic runs in QuickJS/C). resolveYouTubeStream() first asks an
// optional external SABR resolver (VESPER_YT_RESOLVER_URL, e.g. a service built on the extracted
// YMusic core: GET {base}/stream/{videoId} -> {url, bitrateKbps}), then falls back to a direct
// InnerTube player response when YouTube returns a plain audio URL for this client/IP. When both
// fail it returns null and callers fall back to the same song on Audius/JioSaavn.
let ytSessionCache = { at: 0, apiKey: "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8", clientVersion: "2.20240726.00.00", visitorData: "" };
const YT_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36";
const ytStreamCache = new Map();

async function getYouTubeSession() {
  if (ytSessionCache.visitorData && Date.now() - ytSessionCache.at < 30 * 60_000) return ytSessionCache;
  try {
    const res = await fetch("https://www.youtube.com/", {
      headers: { "User-Agent": YT_UA, Accept: "text/html", "Accept-Language": "en-IN,en;q=0.9" },
      signal: AbortSignal.timeout(10_000),
    });
    const html = await res.text();
    const pick = (re) => html.match(re)?.[1] || "";
    const apiKey = pick(/"INNERTUBE_API_KEY"\s*:\s*"([^"]+)"/);
    const clientVersion = pick(/"INNERTUBE_CONTEXT_CLIENT_VERSION"\s*:\s*"([^"]+)"/) || pick(/"clientVersion"\s*:\s*"([^"]+)"/);
    const visitorData = pick(/"VISITOR_DATA"\s*:\s*"([^"]+)"/) || pick(/"visitorData"\s*:\s*"([^"]+)"/);
    if (visitorData) {
      ytSessionCache = {
        at: Date.now(),
        apiKey: apiKey || ytSessionCache.apiKey,
        clientVersion: clientVersion || ytSessionCache.clientVersion,
        visitorData,
      };
    }
  } catch {
    // Keep last-known session; search still works with the fallback values.
  }
  return ytSessionCache;
}

async function ytPost(endpoint, payload, apiKey, extraHeaders = {}) {
  const res = await fetch(`https://www.youtube.com/youtubei/v1/${endpoint}?prettyPrint=false`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "User-Agent": YT_UA,
      Origin: "https://www.youtube.com",
      Referer: "https://www.youtube.com/",
      ...(apiKey ? { "X-Goog-Api-Key": apiKey } : {}),
      ...extraHeaders,
    },
    body: JSON.stringify(payload),
    signal: AbortSignal.timeout(12_000),
  });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return res.json();
}

function ytRunsText(node) {
  if (!node) return "";
  if (typeof node === "string") return node;
  if (Array.isArray(node.runs)) return node.runs.map((r) => r.text || "").join("");
  return String(node.simpleText || "");
}

function ytParseDuration(text) {
  const parts = String(text || "").split(":").map((p) => Number(p));
  if (!parts.length || parts.some((n) => !Number.isFinite(n))) return null;
  return parts.reduce((acc, n) => acc * 60 + n, 0) || null;
}

function collectYtVideoRenderers(node, out = []) {
  if (Array.isArray(node)) {
    for (const v of node) collectYtVideoRenderers(v, out);
  } else if (node && typeof node === "object") {
    if (node.videoRenderer && typeof node.videoRenderer === "object") out.push(node.videoRenderer);
    for (const v of Object.values(node)) collectYtVideoRenderers(v, out);
  }
  return out;
}

function toYouTubeTrack(vr) {
  const videoId = vr.videoId;
  if (!videoId) return null;
  if (vr.isLiveNow) return null;
  const badges = Array.isArray(vr.badges) ? vr.badges : [];
  if (badges.some((b) => /live/i.test(ytRunsText(b?.metadataBadgeRenderer?.label) || b?.metadataBadgeRenderer?.style || ""))) return null;
  const durationSec = ytParseDuration(ytRunsText(vr.lengthText));
  if (durationSec == null) return null;
  // Skip streams/jukeboxes/live-length dumps that pollute song search.
  if (durationSec != null && (durationSec < 30 || durationSec > 1200)) return null;
  const title = ytRunsText(vr.title).trim();
  if (!title) return null;
  return {
    id: `yt:${videoId}`,
    title,
    artist: ytRunsText(vr.ownerText).trim() || "YouTube",
    album: "YouTube",
    durationSec,
    image: `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`,
    language: null,
    year: null,
    supports320: false,
    pageUrl: `https://www.youtube.com/watch?v=${videoId}`,
    source: "youtube",
    mediaKind: "audio",
  };
}

async function searchYouTube(query, limit = 14) {
  const session = await getYouTubeSession();
  const json = await ytPost(
    "search",
    {
      context: {
        client: {
          clientName: "WEB",
          clientVersion: session.clientVersion,
          visitorData: session.visitorData,
          hl: "en",
          gl: "IN",
          platform: "DESKTOP",
        },
      },
      query,
    },
    session.apiKey,
    { "X-Youtube-Client-Name": "1", "X-Youtube-Client-Version": session.clientVersion }
  );
  const seen = new Set();
  const out = [];
  for (const vr of collectYtVideoRenderers(json)) {
    const track = toYouTubeTrack(vr);
    if (!track || seen.has(track.id)) continue;
    seen.add(track.id);
    out.push(track);
    if (out.length >= limit) break;
  }
  return out;
}

async function getYouTubeMeta(videoId) {
  try {
    const json = await requestJson(
      `https://www.youtube.com/oembed?url=${enc(`https://www.youtube.com/watch?v=${videoId}`)}&format=json`,
      30 * 60_000
    );
    return {
      id: `yt:${videoId}`,
      title: String(json.title || "YouTube track"),
      artist: String(json.author_name || "YouTube"),
      album: "YouTube",
      durationSec: null,
      image: `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`,
      language: null,
      year: null,
      supports320: false,
      pageUrl: `https://www.youtube.com/watch?v=${videoId}`,
      source: "youtube",
      mediaKind: "audio",
    };
  } catch {
    return null;
  }
}

async function resolveYouTubeStream(videoId) {
  const cached = ytStreamCache.get(videoId);
  if (cached && Date.now() - cached.at < 15 * 60_000) return cached.value;

  let resolved = null;
  const resolverBase = String(process.env.VESPER_YT_RESOLVER_URL || "").replace(/\/+$/, "");
  if (resolverBase) {
    try {
      const res = await fetch(`${resolverBase}/stream/${enc(videoId)}?mediaKind=audio&audioOnly=true`, { signal: AbortSignal.timeout(15_000) });
      if (res.ok) {
        const json = await res.json();
        if (json?.mediaKind === "audio" && json?.url) resolved = { url: String(json.url), bitrateKbps: json.bitrateKbps ?? null };
      }
    } catch {
      // Fall through to direct InnerTube below.
    }
  }

  if (!resolved) {
    const session = await getYouTubeSession();
    const attempts = [
      {
        apiKey: "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w",
        ua: "com.google.android.youtube/19.29.37 (Linux; U; Android 14; en_IN; SM-G991B) gzip",
        client: { clientName: "ANDROID", clientVersion: "19.29.37", androidSdkVersion: 34, deviceMake: "Samsung", deviceModel: "SM-G991B", osName: "Android", osVersion: "14", hl: "en", gl: "IN" },
        headers: { "X-Youtube-Client-Name": "3", "X-Youtube-Client-Version": "19.29.37" },
      },
      {
        apiKey: session.apiKey,
        ua: YT_UA,
        client: { clientName: "WEB", clientVersion: session.clientVersion, visitorData: session.visitorData, hl: "en", gl: "IN", platform: "DESKTOP" },
        headers: { "X-Youtube-Client-Name": "1", "X-Youtube-Client-Version": session.clientVersion },
      },
    ];
    for (const attempt of attempts) {
      try {
        const res = await fetch(`https://www.youtube.com/youtubei/v1/player?key=${attempt.apiKey}&prettyPrint=false`, {
          method: "POST",
          headers: { "Content-Type": "application/json", "User-Agent": attempt.ua, Origin: "https://www.youtube.com", Referer: "https://www.youtube.com/", "X-Goog-Api-Key": attempt.apiKey, ...attempt.headers },
          body: JSON.stringify({
            context: { client: attempt.client },
            videoId,
            playbackContext: { contentPlaybackContext: { vis: 0, splay: false } },
            racyCheckOk: true,
            contentCheckOk: true,
          }),
          signal: AbortSignal.timeout(12_000),
        });
        if (!res.ok) continue;
        const json = await res.json();
        const formats = (json?.streamingData?.adaptiveFormats || []).filter(
          (f) => String(f.mimeType || "").startsWith("audio/") && f.url
        );
        if (!formats.length) continue;
        formats.sort((a, b) => Number(b.bitrate || 0) - Number(a.bitrate || 0));
        resolved = { url: String(formats[0].url), bitrateKbps: formats[0].bitrate ? Math.round(Number(formats[0].bitrate) / 1000) : null };
        break;
      } catch {
        // Try the next client.
      }
    }
  }

  if (resolved) {
    ytStreamCache.set(videoId, { at: Date.now(), value: resolved });
    if (ytStreamCache.size > 200) ytStreamCache.clear();
  }
  return resolved;
}

function mergeTracksDynamic(lists, maxTotal = 32) {
  const out = [];
  const seenKeys = new Set();
  const push = (t) => {
    if (!t || !t.id) return false;
    // YouTube rows carry the channel as "artist", so title+artist dedupe misses the same song
    // already found on JioSaavn/Audius. Dedupe those by core title + close duration instead.
    if (t.source === "youtube") {
      const dup = out.some((e) => {
        const sameTitle = coreTitle(e.title) && coreTitle(e.title) === coreTitle(t.title);
        const durClose = !e.durationSec || !t.durationSec || Math.abs(e.durationSec - t.durationSec) <= 20;
        return sameTitle && durClose;
      });
      if (dup) return false;
    }
    const key = `${norm(t.title)}::${norm(String(t.artist || "").split(/,|&|\bfeat\.?\b|\bft\.?\b/i)[0])}`;
    if (seenKeys.has(t.id) || (key !== "::" && seenKeys.has(key))) return false;
    seenKeys.add(t.id);
    if (key !== "::") seenKeys.add(key);
    out.push(t);
    return true;
  };
  // Lists are priority order: earlier sources win duplicates, later ones fill the gaps
  // (e.g. a song missing from JioSaavn still shows from Audius or YouTube).
  for (const list of lists) {
    for (const t of list || []) {
      if (out.length >= maxTotal) return out;
      push(t);
    }
  }
  return out;
}

// Search should expose each registered provider in the result list. The home feed uses
// mergeTracksDynamic's global dedupe, while search keeps provider variants so users can see
// which catalog returned a track and choose that source explicitly.
function mergeSearchTracks(lists, maxTotal = 28) {
  const out = [];
  const seenByProvider = new Set();
  for (let index = 0; out.length < maxTotal && lists.some((list) => index < list.length); index += 1) {
    for (const list of lists) {
      const track = list[index];
      if (!track) continue;
      const key = `${track.source}:${norm(track.title)}::${norm(String(track.artist || ""))}`;
      if (!norm(track.title) || seenByProvider.has(key)) continue;
      seenByProvider.add(key);
      out.push(track);
      if (out.length >= maxTotal) break;
    }
  }
  return out;
}

function publicTrack(song) {
  const { _encryptedUrl, _directUrl, ...t } = toTrack(song);
  return t;
}

// Provider registry is music-only. Keep the video slot separate and empty so a future
// implementation cannot leak video renderers into search or the current playback route.
const MUSIC_SOURCE_PROVIDERS = Object.freeze([
  { id: "jiosaavn", mediaKind: "audio", search: (query, limit) => searchSongs(query, limit).then((rows) => rows.map(publicTrack)) },
  { id: "audius", mediaKind: "audio", search: searchAudius },
  { id: "youtube", displayName: "YMusic Audio", mediaKind: "audio", search: searchYouTube },
]);
const FUTURE_VIDEO_SOURCE_SLOT = Object.freeze({ enabled: false, mediaKind: "video", providers: Object.freeze([]) });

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
  if (!best) {
    // Dynamic fallback: no confident JioSaavn match — try YouTube. Its "artist" is the upload
    // channel and the real artist usually sits in the title, so the strict scoreMatch artist
    // rule can't apply; title + duration agreement is the guard instead.
    try {
      const wantCore = coreTitle(want.title);
      const ytTracks = await searchYouTube(`${want.title} ${want.artist}`, 10);
      let ytBest = null;
      for (const t of ytTracks) {
        const candCore = coreTitle(t.title);
        const titleHit = wantCore && (candCore === wantCore || norm(t.title).includes(wantCore));
        if (!titleHit) continue;
        let score = 55;
        if (want.durationSec && t.durationSec) {
          const delta = Math.abs(want.durationSec - t.durationSec);
          if (delta > 20) continue;
          score += delta <= 5 ? 10 : delta <= 12 ? 4 : -5;
        }
        if (!ytBest || score > ytBest.score) ytBest = { track: t, score };
      }
      if (ytBest) {
        const resolved = await resolveYouTubeStream(ytBest.track.id.slice("yt:".length));
        if (resolved) {
          return { track: ytBest.track, url: resolved.url, bitrateKbps: resolved.bitrateKbps, score: ytBest.score, source: "youtube" };
        }
      }
    } catch {
      // No YouTube fallback available; fall through to no-match.
    }
    return null;
  }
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
    trending: mergeTracksDynamic([dedupeTracks(trending), audiusTrend.slice(0, 4)], 14),
    global: mergeTracksDynamic([dedupeTracks(globalHits), audiusTrend.slice(0, 8)], 14),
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
        tracks: mergeTracksDynamic([dedupeTracks(globalHits), audiusTrend], 12),
      },
    ],
    sources: { jiosaavn: true, audius: audiusTrend.length > 0, youtube: true },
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
    if (url.pathname === "/api/health") return sendJson(res, 200, {
      ok: true,
      app: "vesper",
      musicSources: MUSIC_SOURCE_PROVIDERS.map(({ id, displayName, mediaKind }) => ({ id, displayName: displayName || id, mediaKind })),
      videoSourceSlot: { enabled: FUTURE_VIDEO_SOURCE_SLOT.enabled, mediaKind: FUTURE_VIDEO_SOURCE_SLOT.mediaKind },
    });
    if (url.pathname === "/api/home") return sendJson(res, 200, await getHomeFeed());
    if (url.pathname === "/api/search") {
      const q = url.searchParams.get("q") || "";
      if (!q.trim()) return sendJson(res, 400, { error: "q is required" });
      const n = Number(url.searchParams.get("n") || 28);
      const perSourceLimit = Math.min(18, Math.max(10, Math.round(n * 0.6)));
      const providerResults = await Promise.allSettled(MUSIC_SOURCE_PROVIDERS.map((provider) =>
        provider.search(q, provider.id === "jiosaavn" ? n : perSourceLimit)
      ));
      const lists = providerResults.map((result) => result.status === "fulfilled"
        ? result.value.filter((track) => track.mediaKind === "audio")
        : []);
      // Interleave sources so a full JioSaavn response cannot hide Audius or YMusic Audio.
      const merged = mergeSearchTracks(lists, Math.max(n, 28));
      return sendJson(res, 200, {
        results: merged,
        sources: Object.fromEntries(MUSIC_SOURCE_PROVIDERS.map((provider) => [provider.id, merged.filter((t) => t.source === provider.id).length])),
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
        return sendJson(res, 200, { track, url: track.streamUrl, bitrateKbps: null, source: "audius" });
      }
      if (id.startsWith("yt:")) {
        const videoId = id.slice("yt:".length);
        const resolved = await resolveYouTubeStream(videoId);
        if (!resolved) return sendJson(res, 404, { error: "youtube stream unavailable" });
        const track = await getYouTubeMeta(videoId);
        return sendJson(res, 200, { track, url: resolved.url, bitrateKbps: resolved.bitrateKbps, source: "youtube" });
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
