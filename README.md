# Zerage (Zero Agent)

**Zerage** is a self-learning, multi-provider Android AI agent that executes natural-language single-step and multi-step requests across installed apps and system settings. It runs on **Android 11+ (`minSdk = 30`, target `SDK 36`)** without root or a companion PC.

Zerage pairs deterministic on-device actions with a hybrid atomic micro-workflow planner, **Cloudflare Workers + D1** central workflow sync, optional **Shizuku + VirtualDisplay (`ZerageVD`)** background execution, **in-place live replanning (`REPLAN:`)**, and a privacy-safe **mistake & lesson memory**.

> **Latest Download (`v0.3.0`):**
> - **Direct APK download:** [`zerage-v0.3.0.apk`](https://github.com/obsessed-star/universal-android-ai-agent/releases/download/v0.3.0/zerage-v0.3.0.apk)
> - **Release notes:** [`v0.3.0`](https://github.com/obsessed-star/universal-android-ai-agent/releases/tag/v0.3.0) · [Always latest release](https://github.com/obsessed-star/universal-android-ai-agent/releases/latest)
>
> Warm Stone chat UI & persisted history, Cloudflare Workers + D1 central micro-workflow sync, optional Shizuku `ZerageVD` background virtual display, in-place `REPLAN:`, and privacy-safe `MistakeLessonStore`.

---

## Architecture

```text
User Request (chat thread, natural-language Turkish/English/etc.)
                         │
                         ▼
┌──────────────────────────────────────────────────────────┐
│ 1. Chat UI & Multi-Turn History                          │
│    OrbitTaskScreen + ZerageDesign + ChatHistoryStore     │
│    Warm Stone UI, saved threads, natural AI replies      │
└────────────────────────┬─────────────────────────────────┘
                         │
                         ▼
┌──────────────────────────────────────────────────────────┐
│ 2. Local-First Fast Path & Safe Shell                    │
│    Built-in Android intents / /system/bin/sh (0 API)     │
└────────────────────────┬─────────────────────────────────┘
                         │ complex / multi-step
                         ▼
┌──────────────────────────────────────────────────────────┐
│ 3. Hybrid Atomic Micro-Workflow Planner                  │
│    MissionPlanner + RemotePlan + Cloudflare D1 sync      │
│    Splits multi-subgoal tasks into atomic steps:         │
│    [local | workflow | shell | web | document | ai]      │
└────────────────────────┬─────────────────────────────────┘
                         │
                         ▼
┌──────────────────────────────────────────────────────────┐
│ 4. Workflow-First, Text-First Execution                  │
│    LocalPlanRunner + ScreenAgent (+ optional ZerageVD)   │
│    • Verified micro-workflows replay locally (0 API)     │
│    • Vision-on-demand for sparse/visual screens          │
│    • Optional Shizuku VirtualDisplay keeps main screen   │
│      completely untouched during background tasks        │
│    • In-place REPLAN: recovers from the live open screen │
│      without closing or restarting the app               │
└────────────────────────┬─────────────────────────────────┘
                         │ verified outcomes & failures
                         ▼
┌──────────────────────────────────────────────────────────┐
│ 5. Self-Learning Loop                                    │
│    • LearnedWorkflowStore + CloudWorkflowClient (D1)     │
│    • MistakeLessonStore (privacy-safe app lessons)       │
│    • WorkflowVerifier (4-layer durability & diff gates)  │
└──────────────────────────────────────────────────────────┘
```

### Key Capabilities

- **Multi-turn chat experience:** Persisted conversation history (`ChatHistoryStore`) with a minimal Warm Stone light theme (`ZerageDesign`) and natural conversational replies in the user's language.
- **Hybrid micro-workflow planning + Cloudflare D1 sync:** `MissionPlanner` fetches matching verified micro-workflows from `cloud-workflows/` (Cloudflare Workers + D1), reuses cached atomic steps (`workflow`), and uses AI only for uncached steps (`ai`). Verified new workflows are uploaded asynchronously (with PII/secret rejection), and repeated failures auto-deprecate them.
- **Optional background display (`ZerageVD` via Shizuku):** When enabled in Settings with official Shizuku running, Zerage executes app automation inside a dedicated 1:1 trusted virtual display (`FLAG_DESTROY_CONTENT_ON_REMOVAL`) so your main screen (`displayId=0`) stays free.
- **In-place live replanning (`REPLAN:`):** When an executing step encounters unexpected results or a blocked route, the model can immediately signal `REPLAN: <reason>` to replan the remaining micro-steps directly from the currently open screen without closing or restarting the app.
- **Privacy-safe mistake & lesson memory (`MistakeLessonStore`):** Records sanitized app-scoped failure patterns and `Diagnosis.lesson` rules (redacting emails, long digit runs, URL query strings, and key/token patterns), promotes verified recoveries as `[verified fix]`, and feeds relevant lessons back into planning and execution.
- **4-layer workflow verification & parametric templates:** `WorkflowVerifier` checks UI tree diffs, luma pixel diffs, target durability, and package drift; `ParametricWorkflow` generalizes variable inputs/expressions into reusable `{{text_N}}` / `{{expr_N}}` templates replayed locally with **0 API calls**.
- **Built-in utilities & full-access mode:** Local screenshots (`LocalScreenshot`), settings navigation, device status checks, photo/PDF tools, QR generation, notes, drafts, alarms/timers, and sandboxed `/system/bin/sh` execution (`LocalShellRunner`). Defaults to `Full Access` mode; during cloud vision steps, unmasked screenshots are sent to your configured provider.

---

## Supported AI Providers

Built-in local tasks require no API key. Configure whichever provider(s) you use in Settings:

| Provider | Role |
| --- | --- |
| **Google Gemini (AI Studio)** | Single-API planner, native web research, and vision executor (with multi-model fallback). |
| **Groq** | Fast vision/text execution candidate. |
| **Z.ai** | Vision failover provider. |
| **Anthropic Claude** | Vision failover & native web search provider. |
| **xAI Grok** | Vision failover & native web search provider. |
| **OpenRouter** | Vision failover & web search fallback provider. |
| **Typhoon AI** | Text-only multi-step planner. |

---

## Optional Background Virtual Display (Shizuku)

Background-screen execution is **optional** and disabled by default:

1. Install and start the official **Shizuku** app (`moe.shizuku.privileged.api`) on Android 11+ (via Wireless Debugging or ADB).
2. Open **Zerage → Settings → Background display**.
3. Grant Shizuku permission to Zerage and enable **Use background virtual display**.

When disabled or if Shizuku is stopped, Zerage falls back to controlling the main screen via Accessibility as usual.

---

## Project Structure & Key Files

| Path | Responsibility |
| --- | --- |
| [`app/src/main/java/com/universal/agent/ui/OrbitTaskScreen.kt`](app/src/main/java/com/universal/agent/ui/OrbitTaskScreen.kt) | Minimal chat screen, thread drawer, composer, and task status UI. |
| [`app/src/main/java/com/universal/agent/ui/ZerageDesign.kt`](app/src/main/java/com/universal/agent/ui/ZerageDesign.kt) | Warm Stone & Signal Terracotta design tokens, icons, and visual primitives. |
| [`app/src/main/java/com/universal/agent/storage/ChatHistoryStore.kt`](app/src/main/java/com/universal/agent/storage/ChatHistoryStore.kt) | Persisted multi-turn chat threads and message history. |
| [`app/src/main/java/com/universal/agent/core/MissionPlanner.kt`](app/src/main/java/com/universal/agent/core/MissionPlanner.kt) | Goal analysis, D1 micro-workflow pre-sync, candidate generation, and plan critic loop. |
| [`app/src/main/java/com/universal/agent/core/RemotePlan.kt`](app/src/main/java/com/universal/agent/core/RemotePlan.kt) | Hybrid planner (`planHybrid`), `diagnose` with reusable lessons, web research synthesis, plan review, and natural chat replies. |
| [`app/src/main/java/com/universal/agent/core/LocalPlanRunner.kt`](app/src/main/java/com/universal/agent/core/LocalPlanRunner.kt) | Orchestrates local tools, workflow replay, AI steps, in-place replanning, mistake tracking, and D1 uploads. |
| [`app/src/main/java/com/universal/agent/core/ScreenAgent.kt`](app/src/main/java/com/universal/agent/core/ScreenAgent.kt) | Text-first / vision-on-demand UI control loop with `REPLAN:` and `RESEARCH:` signals. |
| [`app/src/main/java/com/universal/agent/storage/MistakeLessonStore.kt`](app/src/main/java/com/universal/agent/storage/MistakeLessonStore.kt) | Privacy-safe, app-scoped mistake & verified-recovery lesson store. |
| [`app/src/main/java/com/universal/agent/storage/LearnedWorkflowStore.kt`](app/src/main/java/com/universal/agent/storage/LearnedWorkflowStore.kt) | Local micro-workflow storage, remote D1 merge, canonical/Jaccard matching, and planner summaries. |
| [`app/src/main/java/com/universal/agent/storage/CloudWorkflowClient.kt`](app/src/main/java/com/universal/agent/storage/CloudWorkflowClient.kt) | Fail-open HTTPS client for Cloudflare Workers + D1 micro-workflow search/upsert/report. |
| [`app/src/main/java/com/universal/agent/core/WorkflowVerifier.kt`](app/src/main/java/com/universal/agent/core/WorkflowVerifier.kt) | Rich UI tree check, UI + luma diff verification, and durability gates. |
| [`app/src/main/java/com/universal/agent/core/ParametricWorkflow.kt`](app/src/main/java/com/universal/agent/core/ParametricWorkflow.kt) | Generalizes verified workflows into reusable `{{text_N}}` / `{{expr_N}}` templates. |
| [`app/src/main/java/com/universal/agent/vd/VirtualDisplayController.kt`](app/src/main/java/com/universal/agent/vd/VirtualDisplayController.kt) | Lifecycle controller for Shizuku-backed `ZerageVD` background display. |
| [`app/src/main/java/com/universal/agent/vd/VirtualDisplayUserService.kt`](app/src/main/java/com/universal/agent/vd/VirtualDisplayUserService.kt) | Shizuku UserService creating `ZerageVD`, launching apps on-display, injecting input, and capturing frames. |
| [`app/src/main/java/com/universal/agent/vd/ShizukuBridge.kt`](app/src/main/java/com/universal/agent/vd/ShizukuBridge.kt) | Shizuku installation/binder/permission status helpers. |
| [`app/src/main/java/com/universal/agent/tools/AndroidToolExecutor.kt`](app/src/main/java/com/universal/agent/tools/AndroidToolExecutor.kt) | Executes taps, swipes, holds, drags, text entry, navigation, and app launches (main or virtual display). |
| [`app/src/main/java/com/universal/agent/control/AgentAccessibilityService.kt`](app/src/main/java/com/universal/agent/control/AgentAccessibilityService.kt) | Accessibility bridge across displays, UI snapshots, screenshots, and OCR fallback. |
| [`app/src/main/java/com/universal/agent/core/LocalScreenshot.kt`](app/src/main/java/com/universal/agent/core/LocalScreenshot.kt) | On-device screenshot capture helper. |
| [`app/src/main/java/com/universal/agent/core/LocalShellRunner.kt`](app/src/main/java/com/universal/agent/core/LocalShellRunner.kt) | Sandboxed `/system/bin/sh` runner with destructive-command filtering. |
| [`app/src/main/java/com/universal/agent/grok/GeminiCloud.kt`](app/src/main/java/com/universal/agent/grok/GeminiCloud.kt) | Google AI Studio Gemini client normalization and error redaction. |
| [`app/src/main/java/com/universal/agent/storage/SecureSettings.kt`](app/src/main/java/com/universal/agent/storage/SecureSettings.kt) | Encrypted provider keys, cloud sync toggle, background display toggle, and container AES fallback. |
| [`cloud-workflows/worker.js`](cloud-workflows/worker.js) | Cloudflare Worker API (`/health`, `/v1/workflows/search`, `/v1/workflows/upsert`, `/v1/workflows/report`). |
| [`cloud-workflows/schema.sql`](cloud-workflows/schema.sql) | Cloudflare D1 `micro_workflows` table schema. |
| [`cloud-workflows/wrangler.jsonc`](cloud-workflows/wrangler.jsonc) | Wrangler configuration for deploying the workflow backend. |

---

## Build, Test & Install

### Prerequisites
- **JDK 17** (or Android Studio's bundled JBR)
- **Android SDK 36**

### Build Debug APK

Windows (PowerShell):
```powershell
.\gradlew.bat :app:assembleDebug
```

Linux / macOS:
```bash
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.

### Run Core Unit Tests

```powershell
.\gradlew.bat :app:testDebugUnitTest `
  --tests com.universal.agent.storage.MistakeLessonStoreTest `
  --tests com.universal.agent.vd.VirtualDisplayControllerTest `
  --tests com.universal.agent.storage.ChatHistoryStoreTest `
  --tests com.universal.agent.core.ReviewReadingsTest `
  --tests com.universal.agent.storage.CloudWorkflowClientTest `
  --tests com.universal.agent.core.AlarmDestinationTest `
  --tests com.universal.agent.core.OrbitV5Test `
  --tests com.universal.agent.core.MissionTest `
  --tests com.universal.agent.core.MissionRepairTest `
  --tests com.universal.agent.core.LocalDecisionTest `
  --tests com.universal.agent.core.PlannerAppInventoryTest `
  --tests com.universal.agent.core.BrandCompatibilityTest `
  --tests com.universal.agent.core.AiReliabilityTest `
  --tests com.universal.agent.core.PrePlanResearchTest `
  --tests com.universal.agent.core.LocalStaticServerTest
```

### Install

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Cloudflare Workflows Backend (Optional)

The central micro-workflow sync backend lives in [`cloud-workflows/`](cloud-workflows/) and deploys to Cloudflare Workers + D1:

```bash
cd cloud-workflows
npx wrangler d1 execute zerage-workflows --remote --file=schema.sql
npx wrangler deploy
```

Configure the deployed URL and toggle sync under **Zerage → Settings**.

---

## Documentation

- [Architecture Overview](docs/ARCHITECTURE.md)
- [Security Notes](docs/SECURITY.md)
- [Agent Permissions](docs/AGENT_PERMISSIONS.md)
- [Accessibility & Licensing](docs/ACCESSIBILITY_AND_LICENSING.md)

## License

See [LICENSE](LICENSE).
