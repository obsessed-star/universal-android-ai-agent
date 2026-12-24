# Groq command planning

In `0.2.15-dev.80`, Zerage checks built-in commands first. When a short phone task uses unfamiliar wording, Zerage can request a text-only plan. Tasks that require screen access inside an app have a separate target and consent flow.

## Direct Groq setup

Save a Groq API key in Zerage settings and review the data and quota terms. No server deployment or on-device language model is required. Zerage asks before sending the command, validates the reply and asks again before applying the proposed steps. Declining either prompt stops the request or plan.

The planner sends a fixed instruction and the command to `https://api.groq.com/openai/v1/chat/completions` using `openai/gpt-oss-20b`, low reasoning effort and a 384-token completion limit. It sends no screenshots, screen text or files. Keep names, contact details, medical information, passwords, payments and private messages out of commands. Input filters cannot detect all sensitive data.

## Optional private relay

This repository includes a Netlify function for private testing. No hosted relay is provided. Pairing routes eligible planning requests through the configured server, which receives the command and uses its own Groq key.

1. Deploy `netlify/functions/orbit-plan.mjs` privately with Node.js 22 or later. Keep secrets in the production Functions environment. Exclude deploy previews, browser bundles, repository files and Android resources.
2. Generate 32 random bytes and encode them as 64 hexadecimal characters. Store this case-sensitive value in `ORBIT_PAIRING_TOKEN`. Share it with the test device over a trusted channel and rotate it if a device is lost.
3. Set `ORBIT_GROQ_KEY` to a separate Groq key. Leave `ORBIT_GROQ_MODEL` unset or set it to `openai/gpt-oss-20b`. Other values disable the function.
4. In the Zerage drawer, open **Sunucu bağlantısı**. Enter the HTTPS site origin without a path and the pairing token. Zerage appends `/.netlify/functions/orbit-plan` automatically.

## Relay wire contract

Send an HTTP POST with `Content-Type: application/json` and `Authorization: Bearer <pairing-token>`. The only input is a nonblank command up to 240 UTF-16 code units. The service accepts letters, spaces and limited punctuation. It rejects common sensitive terms and limits the request body to 2,048 bytes.

```json
{"command":"Kablosuz bağlantının durumunu söyle ve ses ayarlarına git"}
```

A valid response has exactly one field. An example follows.

```json
{"steps":["WIFI_STATUS","SOUND"]}
```

| Codes | Meaning |
| --- | --- |
| `SETTINGS`, `DISPLAY`, `WIFI`, `BLUETOOTH`, `STORAGE`, `APPS`, `SOUND`, `ACCESSIBILITY` | Open a Settings page |
| `HOME` | Return to the Android launcher |
| `WIFI_STATUS`, `STORAGE_FREE` | Read the Wi-Fi state or available internal storage |
| `CHROME`, `NEW_TAB` | Open Chrome or create a new Chrome tab |

Accept up to three distinct steps in order. An HTTP 200 result with `{"steps":[]}` means unsupported. Stop on an empty plan, any other HTTP status, malformed output, unexpected action, approval denial or unverified result. Never execute a partial plan from invalid input. The allowlist bounds model output but cannot guarantee that it matches the speaker's intent.

The handler responds with 400, 405, 413 or 415 for invalid requests, 401 for failed pairing, 503 for missing or disallowed configuration, 429 for quota limits, and 502 or 504 for upstream failures. An infrastructure error may have a different response body. The upstream timeout is ten seconds. Redirects, tool calls, extra fields in a plan, truncated completions and responses over 32 KiB fail closed. No automatic retry occurs.

## Verification and release limits

On 12 December 2026, a physical Android 16 NX799J running dev.80 received `WIFI_STATUS` and `STORAGE_FREE` in order from a single direct Groq request in 784 ms. This timing covers planning only. The test used a synthetic paraphrase and did not execute the proposed steps.

Run `node --test scripts/orbit-plan.test.mjs` from the repository root. The relay tests use simulated Groq responses and local fixtures for pairing, model selection, request limits, provider failures, output validation and unsupported requests. Hosted deployment has not been verified.

The [Netlify function configuration](https://docs.netlify.com/build/functions/api/#ratelimit) requests a limit of 12 calls per IP per minute. Verify enforcement on the selected deployment tier. Before a public release, replace the shared token with revocable per-user authentication, and enforce per-account quotas and a global spending cap. Audit hosting logs and retention before accepting real user data.
