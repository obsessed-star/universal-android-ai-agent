# Orbit cloud planner trial

This optional Netlify function turns a short, non-personal test command into a proposed list of actions. Inference runs on OpenCode infrastructure. The function has no device access. Android must validate the plan, present it to the user, enforce its normal permissions and verify each result.

**Use synthetic commands only.** The [OpenCode model catalog and privacy terms](https://opencode.ai/docs/console/models/) list DeepSeek V4.1 Flash Free as a limited-time offering. Keep real names, contact details, health information, passwords, payment details and private messages out of commands. The handler sends the instruction template and command to the provider. It never requests screenshots, screen text or files. It does not write application logs. Infrastructure and upstream logging policies still apply.

## Private setup

1. Use a private test deployment with Node.js 22 or later. Netlify discovers `netlify/functions/orbit-plan.mjs` in the repository root. Keep credentials in the production Functions environment only. Exclude deploy previews, browser bundles, repository files and Android resources.
2. Generate a random 32-byte value and encode it as 64 hexadecimal characters. Put this secret in `ORBIT_PAIRING_TOKEN` and pair the test device over a trusted channel. It is case-sensitive. Rotate it if a device is lost.
3. Set `ORBIT_ZEN_KEY` to a separate OpenCode provider key. Only the server receives this key. Keep paid usage disabled and check the current provider terms before any live trial.
4. Leave `ORBIT_ZEN_MODEL` unset for `deepseek-v4.1-flash-free`. Any other model disables the function. It uses the [OpenCode chat completions endpoint](https://opencode.ai/docs/console/models/) and never switches providers or models on error.
5. In Orbit, open **Hafif mod** and select **Komut sunucusu**. Enter the HTTPS site origin without a path and the pairing token. The client appends `/.netlify/functions/orbit-plan` automatically. Review the outgoing text and the proposed actions separately. Select **Bağlantıyı kaldır** to disconnect.

## Wire contract

Send an HTTP POST with `Content-Type: application/json` and `Authorization: Bearer <pairing-token>`. The only input field is a nonblank command up to 240 UTF-16 code units, without control characters. The request body is limited to 2,048 bytes.

```json
{"command":"Wi-Fi açık mı, sonra ses ayarlarını göster"}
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

Accept at most three steps in order. An HTTP 200 result with `{"steps":[]}` means unsupported. Stop on an empty plan, any other HTTP status, malformed output, unexpected action, approval denial or unverified result. Never execute a partial plan from invalid input. The allowlist bounds model output but cannot guarantee that it matches the speaker's intent.

The handler responds with 400, 405, 413 or 415 for invalid requests, 401 for failed pairing, 503 for missing or disallowed configuration, 429 for quota limits, and 502 or 504 for upstream failures. An infrastructure error may have a different response body. The upstream timeout is ten seconds. Redirects, tool calls, extra fields in a plan, truncated completions and responses over 32 KiB fail closed. No automatic retry occurs.

## Verification and release limits

On 12 December 2026, an Android 16 phone running dev.79 sent synthetic commands through Orbit's Android HTTPS client to a temporary USB-forwarded instance of the server function. The upstream model response was simulated. The phone accepted the two-step Wi-Fi and storage plan, rejected an invalid pairing token (401), and rejected a plan containing an unknown action (502). No plan was applied to the device. The test certificate was scoped to the test client. A separate live provider attempt hit the free usage limit, so live inference and hosted deployment remain unverified.

Run `node --test scripts/orbit-plan.test.mjs` from the repository root. Tests replace the network and credentials with local fixtures. They check pairing, model selection, request limits, provider failures, strict output validation and unsupported requests.

The [Netlify function configuration](https://docs.netlify.com/build/functions/api/#ratelimit) requests a limit of 12 calls per IP per minute. Verify enforcement on the selected deployment tier. Before a public release, replace the trial provider with one approved for the intended data, replace the shared token with revocable per-user authentication, and enforce per-account quotas and a global spending cap. Audit hosting logs and retention before accepting real user data.
