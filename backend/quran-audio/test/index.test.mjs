// Run with: node --test backend/quran-audio/test/   (no dependencies; the Quran Foundation API is mocked)
import { test, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { handle, absoluteAudioUrl, resetTokenCache, isExcludedRecitation, isExcludedAudioUrl } from "../src/index.js";

const SECRET = "test-secret-value";
const env = { QF_CLIENT_ID: "test-client", QF_CLIENT_SECRET: SECRET, QF_ENV: "production" };

/** A fake upstream: records every call and answers like the documented API. */
function upstream({ chapterPages = 1, expireFirstToken = false } = {}) {
  const calls = [];
  let tokens = 0;
  const fn = async (url, init = {}) => {
    calls.push({ url, init });
    if (url === "https://oauth2.quran.foundation/oauth2/token") {
      tokens++;
      return Response.json({ access_token: `tok${tokens}`, token_type: "bearer", expires_in: 3600, scope: "content.audio.read" });
    }
    const h = init.headers || {};
    if (expireFirstToken && h["x-auth-token"] === "tok1") return new Response("{}", { status: 401 });
    if (h["x-auth-token"]?.startsWith("tok") !== true || h["x-client-id"] !== "test-client") return new Response("{}", { status: 403 });
    const u = new URL(url);
    if (u.pathname.endsWith("/resources/recitations")) {
      return Response.json({ recitations: [
        // Alafasy: the verified edition (id 7) plus hypothetical extra editions/riwayat, all of which must be excluded
        { id: 7, reciter_name: "Mishari Rashid al-Afasy", style: "Murattal", translated_name: { name: "مشاري راشد العفاسي", language_name: "arabic" } },
        { id: 901, reciter_name: "Mishari Rashid al-`Afasy", style: "Mujawwad", translated_name: { name: "Mishari Rashid al-`Afasy", language_name: "english" } },
        { id: 902, reciter_name: "Mishary Alafasy (Warsh)", style: null, translated_name: { name: "مشاري العفاسي - ورش", language_name: "arabic" } },
        { id: 2, reciter_name: "AbdulBaset AbdulSamad", style: "Murattal", translated_name: { name: "عبد الباسط عبد الصمد", language_name: "arabic" } },
        { id: 1, reciter_name: "AbdulBaset AbdulSamad", style: "Mujawwad", translated_name: { name: "AbdulBaset AbdulSamad", language_name: "english" } },
      ] });
    }
    let m = u.pathname.match(/\/recitations\/(\d+)\/by_chapter\/(\d+)$/);
    if (m) {
      const page = Number(u.searchParams.get("page") || 1);
      const files = [{ verse_key: `${m[2]}:${page}`, url: `AbdulBaset/Murattal/mp3/${String(m[2]).padStart(3, "0")}${String(page).padStart(3, "0")}.mp3` }];
      return Response.json({ audio_files: files, pagination: { per_page: 50, current_page: page, next_page: page < chapterPages ? page + 1 : null, total_pages: chapterPages, total_records: chapterPages } });
    }
    m = u.pathname.match(/\/recitations\/(\d+)\/by_ayah\/(\d+:\d+)$/);
    if (m) return Response.json({ audio_files: [{ verse_key: m[2], url: "https://verses.quran.foundation/AbdulBaset/Murattal/mp3/002255.mp3" }], pagination: {} });
    return new Response("{}", { status: 404 });
  };
  return { fn, calls, tokenCount: () => tokens };
}

const req = (path, method = "GET") => new Request(`https://worker.example${path}`, { method });

beforeEach(() => resetTokenCache());

test("token request uses client_credentials, HTTP Basic and the audio scope", async () => {
  const up = upstream();
  const res = await handle(req("/v1/recitations"), env, up.fn);
  assert.equal(res.status, 200);
  const t = up.calls[0];
  assert.equal(t.init.method, "POST");
  assert.equal(t.init.headers.Authorization, `Basic ${btoa(`test-client:${SECRET}`)}`);
  assert.equal(t.init.body, "grant_type=client_credentials&scope=content.audio.read");
  const api = up.calls[1];
  assert.equal(api.init.headers["x-auth-token"], "tok1");
  assert.equal(api.init.headers["x-client-id"], "test-client");
});

test("reciters come back trimmed, with Arabic names when the API has them", async () => {
  const res = await handle(req("/v1/recitations"), env, upstream().fn);
  const body = await res.json();
  assert.deepEqual(body.recitations[0], { id: 2, name: "عبد الباسط عبد الصمد", name_en: "AbdulBaset AbdulSamad", style: "Murattal" });
  assert.equal(body.recitations[1].name, "AbdulBaset AbdulSamad");
});

test("every Alafasy recitation entry is excluded, and no other reciter is touched", async () => {
  const body = await (await handle(req("/v1/recitations"), env, upstream().fn)).json();
  assert.deepEqual(body.recitations.map((r) => r.id), [2, 1]);
  assert.ok(!JSON.stringify(body).match(/afasy|عفاسي/i));
});

test("Alafasy audio is never looked up, by ID or by audio path", async () => {
  const up = upstream();
  assert.equal((await handle(req("/v1/recitations/7/chapters/1"), env, up.fn)).status, 404);
  assert.equal((await handle(req("/v1/recitations/7/ayahs/2:255"), env, up.fn)).status, 404);
  assert.equal(up.calls.length, 0);
  assert.ok(isExcludedAudioUrl("Alafasy/mp3/001001.mp3"));
  assert.ok(isExcludedAudioUrl("https://verses.quran.foundation/Alafasy/mp3/001001.mp3"));
  assert.ok(!isExcludedAudioUrl("https://verses.quran.foundation/AbdulBaset/Murattal/mp3/001001.mp3"));
  assert.ok(isExcludedRecitation({ id: 7 }));
  assert.ok(!isExcludedRecitation({ id: 2, reciter_name: "AbdulBaset AbdulSamad" }));
});

test("a surah merges every page and returns absolute audio URLs", async () => {
  const up = upstream({ chapterPages: 3 });
  const res = await handle(req("/v1/recitations/2/chapters/2"), env, up.fn);
  const body = await res.json();
  assert.equal(body.files.length, 3);
  assert.equal(body.files[0].url, "https://verses.quran.foundation/AbdulBaset/Murattal/mp3/002001.mp3");
  assert.ok(up.calls.some((c) => c.url.includes("per_page=50&page=3")));
});

test("the token is reused across requests", async () => {
  const up = upstream();
  await handle(req("/v1/recitations"), env, up.fn);
  await handle(req("/v1/recitations/2/ayahs/2:255"), env, up.fn);
  assert.equal(up.tokenCount(), 1);
});

test("an expired token is renewed and the call retried once", async () => {
  const up = upstream({ expireFirstToken: true });
  const res = await handle(req("/v1/recitations/2/ayahs/2:255"), env, up.fn);
  assert.equal(res.status, 200);
  assert.equal(up.tokenCount(), 2);
});

test("bad input is rejected without calling upstream", async () => {
  const up = upstream();
  assert.equal((await handle(req("/v1/recitations/2/chapters/115"), env, up.fn)).status, 400);
  assert.equal((await handle(req("/v1/recitations/2/ayahs/0:1"), env, up.fn)).status, 400);
  assert.equal((await handle(req("/v1/other"), env, up.fn)).status, 404);
  assert.equal((await handle(req("/v1/recitations", "POST"), env, up.fn)).status, 405);
  assert.equal(up.calls.length, 0);
});

test("no secret or token ever appears in a response, even on failure", async () => {
  const failing = async (url) => url.includes("oauth2") ? Response.json({ access_token: "tok-secret", expires_in: 3600 }) : new Response("boom tok-secret", { status: 500 });
  const res = await handle(req("/v1/recitations"), env, failing);
  const text = await res.text();
  assert.equal(res.status, 502);
  assert.ok(!text.includes(SECRET) && !text.includes("tok-secret") && !text.includes("test-client"));
  const ok = await (await handle(req("/v1/recitations"), env, upstream().fn)).text();
  assert.ok(!ok.includes(SECRET) && !ok.includes("tok1"));
});

test("missing configuration answers 503", async () => {
  const res = await handle(req("/v1/recitations"), {}, upstream().fn);
  assert.equal(res.status, 503);
});

test("cached responses are served without calling upstream", async () => {
  const store = new Map();
  const cache = { match: async (r) => store.get(r.url)?.clone(), put: async (r, res) => { store.set(r.url, res); } };
  const up = upstream();
  await handle(req("/v1/recitations/2/chapters/1"), env, up.fn, cache);
  const n = up.calls.length;
  const again = await handle(req("/v1/recitations/2/chapters/1?bust=1"), env, up.fn, cache);
  assert.equal(again.status, 200);
  assert.equal(up.calls.length, n);
});

test("audio URL resolution", () => {
  assert.equal(absoluteAudioUrl("Alafasy/mp3/001001.mp3"), "https://verses.quran.foundation/Alafasy/mp3/001001.mp3");
  assert.equal(absoluteAudioUrl("//mirrors.quranicaudio.com/x.mp3"), "https://mirrors.quranicaudio.com/x.mp3");
  assert.equal(absoluteAudioUrl("http://verses.quran.foundation/a.mp3"), "https://verses.quran.foundation/a.mp3");
  assert.equal(absoluteAudioUrl(null), null);
});
