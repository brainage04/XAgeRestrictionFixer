const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

const root = path.join(__dirname, "..");
const manifest = JSON.parse(fs.readFileSync(path.join(root, "manifest.json"), "utf8"));
const script = fs.readFileSync(path.join(root, manifest.content_scripts[0].js[0]), "utf8");

const TIMELINE_URL = "https://x.com/i/api/graphql/abc/HomeTimeline";
const MEDIA = { media: [{ type: "photo", media_url_https: "https://pbs.twimg.com/media/a.jpg" }] };

const post = (id, extra = {}) => ({
  __typename: "Tweet",
  rest_id: id,
  legacy: { possibly_sensitive_editable: true, extended_entities: MEDIA },
  ...extra
});
const restricted = (id, extra = {}) => ({
  __typename: "TweetWithVisibilityResults",
  tweet: {
    rest_id: id,
    legacy: { possibly_sensitive_editable: false, extended_entities: MEDIA },
    ...extra
  },
  mediaVisibilityResults: { blurred_image_interstitial: {} }
});
const timeline = (...results) => ({
  data: { entries: results.map((result) => ({ tweet_results: { result } })) }
});

function openX(respond) {
  const page = {
    fetch: async () => respond(),
    Headers,
    Response,
    URL,
    location: new URL(TIMELINE_URL)
  };
  page.window = page;
  vm.createContext(page);
  page.JSON = vm.runInContext("JSON", page);
  vm.runInContext(script, page);
  return page;
}

const json = (body, init = {}) =>
  new Response(typeof body === "string" ? body : JSON.stringify(body), {
    headers: { "content-type": "application/json; charset=utf-8" },
    ...init
  });

const RESTRICTED_TIMELINE = timeline(
  post("1"),
  restricted("2", { quoted_status_result: { result: restricted("3") } })
);
const READABLE_TIMELINE = timeline(
  post("1"),
  post("2", { quoted_status_result: { result: post("3") } })
);

test("restricted posts and the posts they quote reach X as ordinary posts with their media", async () => {
  const page = openX(() =>
    json(RESTRICTED_TIMELINE, {
      headers: { "content-type": "application/json", "x-rate-limit-remaining": "49" }
    })
  );
  for (const request of [TIMELINE_URL, new URL(TIMELINE_URL), new Request(TIMELINE_URL)]) {
    const response = await page.fetch(request);
    assert.equal(response.headers.get("x-rate-limit-remaining"), "49");
    assert.deepEqual(await response.json(), READABLE_TIMELINE);
  }
});

test("a restricted timeline that X parses itself is repaired too", () => {
  const page = openX();
  const parsed = page.JSON.parse(JSON.stringify(RESTRICTED_TIMELINE));
  assert.deepEqual(JSON.parse(JSON.stringify(parsed)), READABLE_TIMELINE);
});

test("JSON revivers retain ownership of their returned objects", () => {
  const page = openX();
  const value = { record: restricted("7") };
  const snapshot = structuredClone(value);
  const parsed = page.JSON.parse('"TweetWithVisibilityResults"', () => value);
  assert.equal(parsed, value);
  assert.deepEqual(value, snapshot);
});

test("every other response reaches X untouched", async () => {
  const wrapped = JSON.stringify(RESTRICTED_TIMELINE);
  const cases = {
    "a timeline without restricted posts": [TIMELINE_URL, json(timeline(post("1")))],
    "a post that only mentions the wrapper": [
      TIMELINE_URL,
      json(timeline(post("1", { full_text: "TweetWithVisibilityResults" })))
    ],
    "a cut-off answer": [TIMELINE_URL, json(wrapped.slice(0, -5))],
    "a file outside the API": ["https://x.com/manifest.json", json(wrapped)],
    "a foreign graph endpoint": ["https://other.example/graphql/data", json(wrapped)],
    "an API path in a query": ["https://x.com/?return=/i/api/status", json(wrapped)],
    "a failed API request": [TIMELINE_URL, json(wrapped, { status: 403 })],
    "a redirected API request": [
      TIMELINE_URL,
      Object.defineProperty(json(wrapped), "redirected", { value: true })
    ],
    "a video": [TIMELINE_URL, new Response(wrapped, { headers: { "content-type": "video/mp4" } })]
  };
  for (const [name, [url, response]] of Object.entries(cases)) {
    const sent = await response.clone().text();
    const received = await openX(() => response).fetch(url);
    assert.equal(received, response, name);
    assert.equal(await received.text(), sent, name);
  }
});
