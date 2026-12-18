import { test } from "node:test";
import assert from "node:assert/strict";
import handler from "../netlify/functions/orbit-plan.mjs";

const token = "ab".repeat(32);
const key = "mock-provider-key";
const answer = (content, message = {}, reason = "stop") => Response.json({
  choices: [{ finish_reason: reason, message: { role: "assistant", content, ...message } }],
});
const valid = '{"steps":["WIFI_STATUS","SOUND"]}';

function setup(t, response) {
  // This test file runs in an isolated node:test worker with synthetic credentials only.
  process.env = { ORBIT_PAIRING_TOKEN: token, ORBIT_GROQ_KEY: key };
  return t.mock.method(globalThis, "fetch", async (...args) => {
    if (!response) throw new Error("Provider must not be called");
    return response(...args);
  }).mock;
}

async function invoke(status, { method = "POST", auth = "Bearer " + token, type = "application/json",
  body = '{"command":"Wi-Fi açık mı, sonra ses ayarlarını göster"}', steps = [] } = {}) {
  const result = await handler(new Request("https://test.invalid/.netlify/functions/orbit-plan", {
    method, headers: { Authorization: auth, "Content-Type": type },
    body: method === "POST" ? body : undefined,
  }));
  assert.equal(result.status, status);
  assert.equal(result.headers.get("cache-control"), "no-store");
  assert.deepEqual(await result.json(), { steps });
}

test("one HTTPS provider request with a server key, no redirects, tools or metadata", async t => {
  const mock = setup(t, () => answer(valid));
  await invoke(200, { steps: ["WIFI_STATUS", "SOUND"] });
  assert.equal(mock.callCount(), 1);
  const [url, init] = mock.calls[0].arguments;
  assert.equal(url, "https://api.groq.com/openai/v1/chat/completions");
  assert.equal(init.method, "POST");
  assert.equal(init.redirect, "error");
  assert.equal(init.headers.Authorization, "Bearer " + key);
  assert.ok(init.signal instanceof AbortSignal);
  const request = JSON.parse(init.body);
  assert.equal(request.model, "openai/gpt-oss-20b");
  assert.equal(request.tools, undefined);
  assert.equal(request.response_format.type, "json_object");
  assert.equal(request.reasoning_effort, "low");
  assert.equal(request.stream, false);
  assert.equal(request.messages.length, 2);
  assert.deepEqual(request.messages[1], { role: "user", content: "Wi-Fi açık mı, sonra ses ayarlarını göster" });
  assert.ok(!init.body.includes(token) && !init.body.includes(key));
});

test("configuration and pairing failures never reach the provider", async t => {
  const mock = setup(t);
  for (const auth of ["", "Basic "+token, "Bearer abc", "Bearer "+"0".repeat(64)]) {
    await invoke(401, { auth });
  }
  for (const model of ["", "paid", "unknown-free", "nemotron-3.5-super-vl"]) {
    process.env.ORBIT_GROQ_MODEL = model;
    await invoke(503);
  }
  delete process.env.ORBIT_GROQ_MODEL;
  delete process.env.ORBIT_GROQ_KEY;
  await invoke(503);
  process.env.ORBIT_GROQ_KEY = token;
  await invoke(503);
  process.env.ORBIT_GROQ_KEY = key;
  process.env.ORBIT_PAIRING_TOKEN = "short";
  await invoke(503);
  delete process.env.ORBIT_PAIRING_TOKEN;
  await invoke(503);
  assert.equal(mock.callCount(), 0);
});

test("rejects malformed and over-limit requests before inference", async t => {
  const mock = setup(t);
  await invoke(405, { method: "GET" });
  await invoke(415, { type: "text/plain" });
  for (const body of ["", "null", "{}", "not JSON", '{"command":null}', '{"command":2}',
    '{"command":"  "}', '{"command":"a","command":"b"}', '{"command":"a","image":"data"}',
    JSON.stringify({ command: "\u0000" }), JSON.stringify({ command: "ü".repeat(241) })]) {
    await invoke(400, { body });
  }
  await invoke(413, { body: " ".repeat(2049) });
  assert.equal(mock.callCount(), 0);
});

test("exact boundary, explicit Groq model, empty unsupported and three-step results", async t => {
  const plans = ['{"steps":[]}', '{"steps":["HOME","DISPLAY","CHROME"]}'];
  const mock = setup(t, () => answer(plans.shift()));
  process.env.ORBIT_GROQ_MODEL = "openai/gpt-oss-20b";
  await invoke(200, { body: JSON.stringify({ command: "ü".repeat(240) }), type: "application/json;charset=utf-8" });
  await invoke(200, { steps: ["HOME","DISPLAY","CHROME"] });
  assert.equal(JSON.parse(mock.calls[0].arguments[1].body).model, process.env.ORBIT_GROQ_MODEL);
});

test("keeps sensitive requests and negatives away from the provider", async t => {
  const mock = setup(t);
  for (const command of ["Şifrem", "MHRS randevum", "telefon 123", "Kartım nerede", "Ayarları açma", "Tahlillerimi göster"]) {
    await invoke(400, { body: JSON.stringify({ command }) });
  }
  assert.equal(mock.callCount(), 0);
});

test("rejects invalid or active model output as a whole", async t => {
  const results = [
    () => answer(valid, { tool_calls: [{ function: { name: "tap" } }] }),
    () => answer(valid, { function_call: { name: "tap" } }),
    () => answer(valid, { role: "user" }), () => answer(valid, { refusal: "no" }),
    () => answer(valid, {}, "length"), () => answer(valid, {}, "tool_calls"),
    () => Response.json({ choices: [] }), () => Response.json({ choices: [{}, {}] }),
    () => new Response("not JSON"), () => Response.json({ text: "a".repeat(33000) }),
    ...["not a plan", "[]", '{"steps":[null]}', '{"steps":["CHROME","CLICK"]}', '{"steps":["CHROME"],"args":[]}',
      '{"steps":[{"step":"HOME"}]}', '{"steps":["APPS","HOME","HOME","DISPLAY"]}', '{"steps":["HOME"],"steps":[]}',
      '{"steps":["HOME",]}', "Here is a plan " + valid].map(content => () => answer(content)),
  ];
  const count = results.length;
  const mock = setup(t, () => results.shift()());
  for (let i = 0; i < count; i++) await invoke(502);
  assert.equal(mock.callCount(), count);
});

test("provider failures do not trigger retries or expose errors", async t => {
  const results = [
    () => Response.json({ error: "quota" }, { status: 429 }),
    () => Response.redirect("https://example.invalid/"),
    () => new Response("secret", { status: 503 }),
    () => { throw new Error(key); },
  ];
  const mock = setup(t, () => results.shift()());
  await invoke(429);
  for (let i = 0; i < 3; i++) await invoke(502);
  assert.equal(mock.callCount(), 4);
});
