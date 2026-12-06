/**
 * El-Muezzin Quran audio metadata backend (Cloudflare Worker).
 *
 * Holds the Quran Foundation client credentials, gets an access token with the OAuth2 client_credentials grant
 * (HTTP Basic, scope content.audio.read) and answers the app's three metadata questions:
 *
 *   GET /v1/recitations                         -> the ayah-by-ayah recitations (reciters)
 *   GET /v1/recitations/{id}/chapters/{1..114}  -> every ayah audio URL of one surah (all API pages merged)
 *   GET /v1/recitations/{id}/ayahs/{s}:{a}      -> the audio URL of one ayah
 *
 * It never proxies the audio itself: the app downloads the mp3 files straight from the official audio host.
 * Credentials and tokens never leave this file: they are not logged and never appear in a response.
 * Responses are cached at the edge for a day (well inside the Developer Terms' one-week limit).
 */

const HOSTS = {
  production: { oauth: "https://oauth2.quran.foundation", api: "https://apis.quran.foundation/content/api/v4" },
  prelive: { oauth: "https://prelive-oauth2.quran.foundation", api: "https://apis-prelive.quran.foundation/content/api/v4" },
};

/** Ayah audio `url` values in the API are relative to this host (verified: it serves audio/mpeg with Range support). */
export const AUDIO_BASE = "https://verses.quran.foundation/";

/**
 * Product decision: Mishary Rashid Alafasy is permanently excluded from every reciter list and every audio lookup.
 * Primary key: recitation_id 7, verified in the official Content API v4 spec ("Mishari Rashid al-Afasy", Murattal).
 * Any other edition/riwayah of his whose ID is not known in advance is caught by the API's own reciter name, and
 * his recordings by their audio path ("Alafasy/..."), so a new edition cannot slip through.
 */
export const EXCLUDED_RECITATION_IDS = new Set([7]);
const EXCLUDED_NAME = /afasy|عفاسي/i;
const EXCLUDED_AUDIO_PATH = /(^|\/)alafasy(_[a-z0-9]+)?\//i;

export function isExcludedRecitation(r) {
  if (!r) return false;
  if (EXCLUDED_RECITATION_IDS.has(Number(r.id))) return true;
  const names = [r.reciter_name, r.name, r.translated_name && r.translated_name.name];
  return names.some((n) => typeof n === "string" && EXCLUDED_NAME.test(n.replace(/[`'’]/g, "")));
}

export function isExcludedAudioUrl(u) {
  if (typeof u !== "string") return false;
  const path = u.replace(/^https?:\/\/[^/]+/i, "").replace(/^\/+/, "");
  return EXCLUDED_AUDIO_PATH.test(path);
}

const CACHE_SECONDS = 24 * 60 * 60;
const PER_PAGE = 50; // the API's maximum for the by_chapter / by_ayah endpoints
const TOKEN_MARGIN_MS = 30_000; // renew ~30 s before expiry, as the token-management guide advises

let token = null; // { value, expiresAt, key }
let tokenInFlight = null;

/** Test hook: forget the cached token. */
export function resetTokenCache() { token = null; tokenInFlight = null; }

function hosts(env) { return HOSTS[env.QF_ENV === "prelive" ? "prelive" : "production"]; }

async function fetchToken(env, fetchFn) {
  const h = hosts(env);
  const basic = btoa(`${env.QF_CLIENT_ID}:${env.QF_CLIENT_SECRET}`);
  const res = await fetchFn(`${h.oauth}/oauth2/token`, {
    method: "POST",
    headers: { Authorization: `Basic ${basic}`, "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "client_credentials", scope: env.QF_SCOPE || "content.audio.read" }).toString(),
  });
  if (!res.ok) throw new UpstreamError(`token ${res.status}`);
  const j = await res.json();
  if (typeof j.access_token !== "string" || !j.access_token) throw new UpstreamError("token missing");
  const ttl = Number(j.expires_in) > 0 ? Number(j.expires_in) : 3600;
  return { value: j.access_token, expiresAt: Date.now() + ttl * 1000 };
}

/** One shared token per isolate; a single request in flight at a time. */
export async function getToken(env, fetchFn, force = false) {
  const key = `${env.QF_ENV || "production"}:${env.QF_CLIENT_ID}`;
  if (!force && token && token.key === key && Date.now() < token.expiresAt - TOKEN_MARGIN_MS) return token.value;
  if (!tokenInFlight) {
    tokenInFlight = fetchToken(env, fetchFn)
      .then((t) => { token = { ...t, key }; return t.value; })
      .finally(() => { tokenInFlight = null; });
  }
  return tokenInFlight;
}

class UpstreamError extends Error {
  constructor(msg, status = 502) { super(msg); this.status = status; }
}

/** GET a Content API path with the two required headers; on 401 renew the token and retry exactly once. */
async function api(env, fetchFn, path) {
  const url = `${hosts(env).api}${path}`;
  for (let attempt = 0; attempt < 2; attempt++) {
    const t = await getToken(env, fetchFn, attempt > 0);
    const res = await fetchFn(url, { headers: { "x-auth-token": t, "x-client-id": env.QF_CLIENT_ID, Accept: "application/json" } });
    if (res.status === 401 && attempt === 0) { token = null; continue; }
    if (res.status === 404) throw new UpstreamError("not found", 404);
    if (res.status === 429) throw new UpstreamError("rate limited", 503);
    if (!res.ok) throw new UpstreamError(`api ${res.status}`);
    return res.json();
  }
  throw new UpstreamError("unauthorized");
}

/** A relative audio path becomes an absolute URL on the official host; absolute ones are kept. */
export function absoluteAudioUrl(u) {
  if (typeof u !== "string" || !u) return null;
  if (u.startsWith("//")) return `https:${u}`;
  if (/^https?:\/\//i.test(u)) return u.replace(/^http:/i, "https:");
  return AUDIO_BASE + u.replace(/^\/+/, "");
}

function cleanFiles(list) {
  const out = [];
  for (const f of list || []) {
    const url = absoluteAudioUrl(f && f.url);
    if (url && !isExcludedAudioUrl(url) && typeof f.verse_key === "string" && /^\d{1,3}:\d{1,3}$/.test(f.verse_key)) out.push({ verse_key: f.verse_key, url });
  }
  return out;
}

export async function recitations(env, fetchFn) {
  const j = await api(env, fetchFn, "/resources/recitations?language=ar");
  return {
    recitations: (j.recitations || [])
      .filter((r) => Number.isInteger(r.id) && !isExcludedRecitation(r))
      .map((r) => {
        const tn = r.translated_name || {};
        const arabic = typeof tn.language_name === "string" && tn.language_name.toLowerCase() === "arabic" && tn.name;
        return { id: r.id, name: arabic || r.reciter_name || tn.name || `#${r.id}`, name_en: r.reciter_name || null, style: r.style || null };
      }),
  };
}

/** Every page of the by_chapter listing merged into one list (Al-Baqarah has 286 ayahs: 6 pages of 50). */
export async function chapterFiles(env, fetchFn, id, chapter) {
  const files = [];
  for (let page = 1; page <= 20; page++) {
    const j = await api(env, fetchFn, `/recitations/${id}/by_chapter/${chapter}?per_page=${PER_PAGE}&page=${page}`);
    files.push(...cleanFiles(j.audio_files));
    const next = j.pagination && j.pagination.next_page;
    if (!next) break;
  }
  return { recitation_id: id, chapter, files };
}

export async function ayahFiles(env, fetchFn, id, key) {
  const j = await api(env, fetchFn, `/recitations/${id}/by_ayah/${key}?per_page=${PER_PAGE}`);
  return { recitation_id: id, verse_key: key, files: cleanFiles(j.audio_files).filter((f) => f.verse_key === key) };
}

const json = (body, status = 200, cache = false) => new Response(JSON.stringify(body), {
  status,
  headers: {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": cache ? `public, max-age=${CACHE_SECONDS}` : "no-store",
    "X-Content-Type-Options": "nosniff",
  },
});

/** Routes a request; [fetchFn] and [cache] are injectable for tests. */
export async function handle(request, env, fetchFn = fetch, cache = null) {
  if (request.method !== "GET") return json({ error: "method_not_allowed" }, 405);
  if (!env.QF_CLIENT_ID || !env.QF_CLIENT_SECRET) return json({ error: "not_configured" }, 503);
  const url = new URL(request.url);
  const p = url.pathname;
  let m;
  let work = null;
  if (p === "/v1/recitations") work = () => recitations(env, fetchFn);
  else if ((m = p.match(/^\/v1\/recitations\/(\d{1,5})\/chapters\/(\d{1,3})$/))) {
    const id = Number(m[1]); const ch = Number(m[2]);
    if (ch < 1 || ch > 114) return json({ error: "bad_chapter" }, 400);
    work = () => chapterFiles(env, fetchFn, id, ch);
  } else if ((m = p.match(/^\/v1\/recitations\/(\d{1,5})\/ayahs\/(\d{1,3}):(\d{1,3})$/))) {
    const id = Number(m[1]); const s = Number(m[2]); const a = Number(m[3]);
    if (s < 1 || s > 114 || a < 1 || a > 286) return json({ error: "bad_ayah" }, 400);
    work = () => ayahFiles(env, fetchFn, id, `${s}:${a}`);
  } else return json({ error: "not_found" }, 404);
  // An excluded reciter's audio is never looked up (answered before any upstream call or cache)
  if (m && EXCLUDED_RECITATION_IDS.has(Number(m[1]))) return json({ error: "not_found" }, 404);

  // The cache key is the normalized path only (query strings are ignored), so callers cannot bust the cache.
  const cacheKey = new Request(`https://cache.invalid${p}`);
  if (cache) {
    const hit = await cache.match(cacheKey);
    if (hit) return hit;
  }
  try {
    const res = json(await work(), 200, true);
    if (cache) await cache.put(cacheKey, res.clone());
    return res;
  } catch (e) {
    const status = e instanceof UpstreamError ? (e.status === 404 ? 404 : e.status === 503 ? 503 : 502) : 502;
    // Only the status and a short reason are logged: never a token, credential or header.
    console.log(`upstream failure ${status}: ${e instanceof UpstreamError ? e.message : "error"}`);
    return json({ error: status === 404 ? "not_found" : "upstream_unavailable" }, status);
  }
}

export default {
  async fetch(request, env, ctx) {
    return handle(request, env, fetch, typeof caches !== "undefined" ? caches.default : null);
  },
};
