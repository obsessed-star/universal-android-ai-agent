# Zerage (Zero Agent)

**Zerage (Zero Agent)**, formerly Orbit, is a self-learning, multi-provider Android AI agent that executes typed single-step and multi-step requests across apps and system settings. It runs on **Android 11+ phones** and **Waydroid** without root, Termux, or a companion computer.

Zerage combines deterministic on-device actions, a text-only multi-step planner, vision-guided UI automation, and a **self-learning workflow engine**. Once a vision model solves an action (such as opening an app or swiping through a feed), Zerage saves the verified steps locally and replays them with **0 API calls** in future steps and runs.

> **Latest Download (`v0.2.20`):**
> This release predates the Zerage rebrand and retains the former Orbit name and APK filename. The Android package ID is unchanged.
> - **Direct APK download:** [`orbit-v0.2.20.apk`](https://github.com/obsessed-star/universal-android-ai-agent/releases/download/v0.2.20/orbit-v0.2.20.apk)
> - **Release notes:** [`v0.2.20`](https://github.com/obsessed-star/universal-android-ai-agent/releases/tag/v0.2.20) · [Always latest release](https://github.com/obsessed-star/universal-android-ai-agent/releases/latest)
>
> Includes provider-native web search (**Gemini**, **Claude**, **OpenRouter**, **xAI**, **Z.ai**) with automatic `LocalWebLookup` fallback, on-demand technical research and environment-aware re-planning (OS/API, locale, launcher, live screen, Downloads), verified-only workflows + AI verification gate, built-in `/system/bin/sh` runner + Termux support, universal IME Enter, WebView gesture taps, and async APK download completeness checks.

---

## Architecture

Every request flows through a four-stage pipeline designed to minimize API calls while remaining flexible for unfamiliar apps and multi-step tasks:

```text
User Command (single-step or multi-step)
                 │
                 ▼
┌─────────────────────────────────────────┐
│ 1. Local-First Fast Path                │
│    Built-in intents & on-device tools   │──► Execute locally (0 API calls)
└────────────────┬────────────────────────┘
                 │ unmatched / multi-step
                 ▼
┌─────────────────────────────────────────┐
│ 2. Hybrid Text Planner                  │
│    RemotePlan.planHybrid()              │
│    (e.g. Typhoon AI + learned summary)  │
└────────────────┬────────────────────────┘
                 │ ordered steps: [local | workflow | ai]
                 ▼
┌─────────────────────────────────────────┐
│ 3. Workflow-First Execution             │
│    LocalPlanRunner                      │
│    • local    → built-in action (0 API) │
│    • workflow → replay locally  (0 API) │
│    • ai / failed replay                 │
│               → Vision AI + failover    │
└────────────────┬────────────────────────┘
                 │ verified actions recorded
                 ▼
┌─────────────────────────────────────────┐
│ 4. Self-Learning Loop                   │
│    LearnedWorkflowStore                 │
│    (learned_workflows_v1 + scaling)     │──► Available to subsequent steps
└─────────────────────────────────────────┘    and future runs (0 API calls)
```

### How Each Stage Works

1. **Local-First Fast Path**
   Recognized deterministic commands—settings navigation, device status checks, unit/date/shift calculations, photo & PDF tools, drafts, and local screenshots—run directly on-device with no model call.

2. **Hybrid Text Planner (`RemotePlan.planHybrid`)**
   For complex or multi-step requests, a fast text-only planner (such as Gemini or Typhoon AI, with backup planner failover) receives the command, ground-truth device environment (`Android` version, CPU ABI, screen size, installed apps), and a summary of **verified-only** workflows (`LearnedWorkflowStore.plannerSummary()`, including recorded action chains). It splits the task into coherent **chunked app-level phases** mixing `local`, `shell`, `workflow`, and `ai` steps. A plausibility gate (`isPlausibleHybridPlan`) rejects local-only false positives or collapsed multi-app plans, and a post-parse filter blocks unrequested `SCREENSHOT`, `PHOTOS`, volume, and brightness actions.

3. **Workflow-First, Text-First Execution (`LocalPlanRunner` & `ScreenAgent`)**
   - **`local` steps** run built-in Android actions directly—for example, `LocalScreenshot` captures the screen straight to `Pictures/Screenshots/Orbit-<timestamp>.png`, and `PHOTOS` opens the gallery—with **0 API calls**.
   - **`workflow` steps** (and any step matching a **verified** stored workflow via canonical goal normalization, **parametric template matching**, or token Jaccard similarity `>= 0.80` with critical-action checks) are first verified by an AI safety gate (`RemotePlan.verifyWorkflowSelections`) before replay. Approved workflows replay saved UI actions (`launch_app`, `swipe`, `tap`, `tap_sequence`, `hold_control`, `drag_control`, `type_text`, `press_back`, etc.) locally using live semantic node lookup and screen-resolution scaling—with **0 execution API calls**. Replay promotion (`markReplaySuccess`) is deferred until the entire run passes.
   - **`shell` steps (`LocalShellRunner`)** run safe read/inspect commands directly in Android's built-in `/system/bin/sh` sandbox (with destructive-command filtering, timeout, and output caps) without needing Termux; when Termux is installed and explicitly requested, Zerage launches Termux and supports clipboard/multi-window `Paste` + universal IME Enter (`ACTION_IME_ENTER` + `TYPE_INPUT_METHOD` keyboard Enter key lookup).
   - **WebView & Async APK Download Reliability:** `AndroidToolExecutor.shouldPreferGestureTap` dispatches real touch gestures inside WebViews and oversized clickable ancestors. `DownloadStatusProbe` inspects `/sdcard/Download` for ZIP End-Of-Central-Directory completeness so Zerage waits for active downloads instead of double-clicking or opening partial APKs, and `PackageManager` checks verify requested app installs before reporting `SUCCESS`.
   - **Parametric Workflow Learning (`ParametricWorkflow`):** Verified workflows containing variable text inputs (`type_text`, e.g., URLs or search queries) or calculator keypad expressions (`tap_sequence`) are automatically generalized into reusable templates (such as `calculate {{expr_0}}` or `go to {{text_0}} in browser`). Future commands matching the template substitute the new value locally, chunk `tap_sequence` calls to at most 8 buttons per action, and replay with **0 API calls**.
   - **Text-First, Vision-on-Demand:** During `ai` phases, `WorkflowVerifier.hasRichUiTree()` checks whether the live accessibility tree exposes rich labeled/interactive controls. If so, Zerage runs **text-only turns** (saving ~2,048 image tokens/turn and allowing text-only providers such as Typhoon AI to assist). On sparse/visual-only apps (e.g., TikTok, games), retries, or no-change actions, Zerage automatically attaches a live screenshot (or escalates to the next vision-capable provider via `VisionEscalationRequired`).
   - **Per-Provider Budgets, Working Memory & Resilience:** Each candidate provider receives its own fresh request budget (`10` / `14` for chunked phases) with a hard wall-clock `withTimeout` (`80s`/`115s`) and fast failover (**Gemini → Groq → Z.ai → Claude → xAI → OpenRouter → Typhoon**). Phase summaries flow forward via cross-step working memory (`stepMemory`), a universal loop guard escalates to vision and breaks repeated control/cycle loops (with toggle-state guidance), and a single failed `Chrome`, `Workflow`, or `Ai` step logs as incomplete without aborting unrelated remaining phases.

4. **4-Layer Workflow Verification & Self-Learning Loop (`WorkflowVerifier` & `LearnedWorkflowStore`)**
   Every action executed by the AI passes through four local verification gates before being saved to `learned_workflows_v1`:
   1. Before/after UI tree diff + `24×48` luma pixel diff (`>= 3%`).
   2. Durability filter rejecting dynamic video titles, unlabeled coordinate taps, and dynamic multi-digit counts without stable view IDs.
   3. Wrong-package/launcher drift guard and `TOO_GENERIC_KEYS` filter (while preserving single-digit tokens in `canonicalGoal`).
   4. `candidate → verified` promotion on successful replay and 2-strike auto-deletion after failed replays.

---

## Supported AI Providers & Roles

Configure only the providers you want to use in Zerage's Settings. Built-in local tasks work without any API key.

| Provider | Role | Notes |
| --- | --- | --- |
| **Google Gemini (AI Studio)** | Single-API planner & vision executor | Uses `gemini-3.8-flash` (plus `gemini-3.5-flash-lite`, legacy `gemini-2.5-flash` fallback, and `gemini-2.5-pro`) via Google's OpenAI-compatible endpoint with text + vision support and generous free-tier limits. |
| **Typhoon AI** | Text-only multi-step planner | Splits multi-step prompts into ordered `local`, `workflow`, and `ai` steps using the learned workflow summary. |
| **Groq** | Primary vision executor (+ text fallback) | Uses `qwen/qwen3.8-27b` as the first vision candidate for live UI control. |
| **Z.ai** | Vision failover | Uses `glm-4.6v-flash` automatically if Groq is unavailable or rate-limited. |
| **Anthropic Claude** | Vision failover | Secondary vision execution fallback when configured. |
| **xAI Grok** | Vision failover | Secondary vision execution fallback when configured. |
| **OpenRouter** | Vision failover | Final vision execution fallback when configured. |

---

## Capabilities & Full-Access Mode

| Area | What Zerage Does |
| --- | --- |
| **Multi-step cross-app automation** | Breaks natural-language requests into chained steps across multiple apps, combining local actions, learned replays, and vision AI. |
| **Direct screenshots & gallery** | Saves screenshots directly to `Pictures/Screenshots/Orbit-<timestamp>.png` and opens the gallery/photos folder on demand. |
| **Android settings & navigation** | Opens Accessibility, Wi-Fi, Bluetooth, sound, storage, notifications, display, and app settings with screen checks where supported. |
| **Device troubleshooting & status** | Checks charging state, available storage, network status, headphone output, and audio/ring state. |
| **Photos & PDF tools** | Combines photos side by side or vertically, resizes or rotates selected photos, creates PDFs from photos, and extracts selected PDF pages. |
| **On-device utilities & drafts** | Keeps notes, reads text aloud or in large print, generates QR codes, runs calculations, fills dialer/SMS/calendar drafts, and handles alarms/timers. |
| **Learned & recorded workflows** | Replays manually recorded or AI-learned UI sequences with resolution scaling; import/export manual recordings and manage learned workflows in the Workflow Library. |

### Full-Access & Privacy Behavior

Zerage defaults to **`Full Access`** mode with automatic execution—no per-step confirmation dialogs or restricted app/action allowlists block the agent from running tasks you ask it to perform. During `ai` vision steps, **raw, unmasked screenshots** are sent directly to your configured vision provider so the model can see and control the live screen accurately. Keep sensitive on-screen information (such as passwords, banking apps, or private messages) in mind when invoking cloud vision steps.

---

## Android & Waydroid Compatibility

- **Target:** Android 11+ (`minSdk = 30`), no root or Termux required.
- **Multi-ABI packaging:** Debug builds include native libraries for `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`.
- **Waydroid support:**
  - Software AES key fallback when `AndroidKeyStore` is unavailable or fails in containerized environments.
  - `WindowManager.currentWindowMetrics` display bounds detection for reliable coordinate scaling.
  - `HardwareBuffer` null-`colorSpace` fallback for screenshot capture.
  - Graceful ML Kit OCR fallback when on-device OCR services are unavailable.

---

## Verified End-to-End Hardware Runs

Tested live on a **RedMagic `NX799J` (Android 16)**:

- **12-step TikTok workflow:** **12/12 steps in 35s**, **4 total API calls** (Typhoon planned; Groq learned the swipe once; remaining 4 swipes replayed at **0 API calls**; 5 PNGs saved to `Pictures/Screenshots/Orbit-*.png` and Google Photos opened).
- **Complex multi-step & cross-app stress tests (after Text-First + Per-Provider Budget + Chunked Planning):**
  - **Chrome (`V01b`):** Recovered from a Step 1 menu failure, ran **51 API calls** continuously, opened `en.wikipedia.org/wiki/Mount_Everest`, and scrolled down the article.
  - **Scientific Calculator (`V02` → `W02`):** `V02` reached **20 steps / 84 API** (including 11 unrequested screenshots). After adding the loop guard, toggle-state guidance, and unrequested `SCREENSHOT`/`PHOTOS` filter, **`W02`** completed **10 real steps / 81 API** in `408s` (`timedOut=False`, **0 unrequested screenshots**), broke the `History on ↔ off` toggle cycle at 4 actions, and reached `switch to radians` (`verified`) for the first time.
  - **Notepad (`V08` → `W08`):** `V08` stalled for `485s` after `press_back`. With the hard per-candidate timeout and loop guard, **`W08`** completed **10 real steps / 74 API** in `366s` (`timedOut=False`, **0 unrequested screenshots**), reopening the note, appending `buy coffee too` (`verified`), saving, and opening the three-dot menu.
  - **6-App Cross-App (`V20`):** **19 verified steps / 90 API calls** (`521s`, no timeout) chaining **Calculator → Notepad → Chrome → Google Maps (`Kadikoy ferry terminal` verified) → Clock → Settings** with Groq keys remaining at `5467/8000` and `8000/8000`.

For historical milestones and earlier benchmark notes, see [docs/PROGRESS.md](docs/PROGRESS.md) and [GitHub Releases](https://github.com/obsessed-star/universal-android-ai-agent/releases).

---

## Key Source Files

| File | Responsibility |
| --- | --- |
| [`GeminiCloud.kt`](app/src/main/java/com/universal/agent/grok/GeminiCloud.kt) | Google AI Studio Gemini OpenAI-compatible request normalization, key validation, and error redaction. |
| [`ParametricWorkflow.kt`](app/src/main/java/com/universal/agent/core/ParametricWorkflow.kt) | Generalizes verified workflows into reusable `{{text_N}}` / `{{expr_N}}` templates and instantiates them locally (with 8-item `tap_sequence` chunking). |
| [`WorkflowVerifier.kt`](app/src/main/java/com/universal/agent/core/WorkflowVerifier.kt) | Rich UI tree check (`hasRichUiTree`), before/after UI + luma diff, and durability gates. |
| [`RemotePlan.kt`](app/src/main/java/com/universal/agent/core/RemotePlan.kt) | Chunked hybrid multi-step planner (`planHybrid`), backup failover, sanity gate, and post-parse filters. |
| [`LocalPlanRunner.kt`](app/src/main/java/com/universal/agent/core/LocalPlanRunner.kt) | Orchestrates local actions, workflow-first replay with scaling, per-provider budgets, failover, and multi-step resilience. |
| [`LearnedWorkflowStore.kt`](app/src/main/java/com/universal/agent/storage/LearnedWorkflowStore.kt) | Persists recorded AI actions (`learned_workflows_v1`), canonical/Jaccard matching, and planner summaries. |
| [`ScreenAgent.kt`](app/src/main/java/com/universal/agent/core/ScreenAgent.kt) | Runs vision-guided UI turns and emits executed actions for automatic workflow learning. |
| [`LocalScreenshot.kt`](app/src/main/java/com/universal/agent/core/LocalScreenshot.kt) | Captures and saves screenshots directly to `Pictures/Screenshots/Orbit-<timestamp>.png`. |
| [`AndroidToolExecutor.kt`](app/src/main/java/com/universal/agent/tools/AndroidToolExecutor.kt) | Executes taps, swipes, holds, drags, text input, navigation, and app launches via Accessibility. |
| [`AgentAccessibilityService.kt`](app/src/main/java/com/universal/agent/control/AgentAccessibilityService.kt) | Accessibility bridge, screen bounds, screenshot capture with Waydroid fallbacks, and OCR wrapper. |
| [`SecureSettings.kt`](app/src/main/java/com/universal/agent/storage/SecureSettings.kt) | Provider configuration, vision failover ordering, and Waydroid software AES keystore fallback. |
| [`WorkflowLibrary.kt`](app/src/main/java/com/universal/agent/ui/WorkflowLibrary.kt) | In-app UI to inspect, replay, import/export, and delete learned and recorded workflows. |

---

## Build, Install & Setup

### Prerequisites
- **JDK 17** (or Android Studio's bundled JBR)
- **Android SDK 36**

### Build from Source

On **Windows (PowerShell)**:
```powershell
.\gradlew.bat :app:assembleDebug
```

On **Linux / macOS**:
```bash
./gradlew :app:assembleDebug
```

The debug APK is output to `app/build/outputs/apk/debug/app-debug.apk`.

### Install

On an **Android phone** via ADB:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On **Waydroid**:
```bash
waydroid app install app/build/outputs/apk/debug/app-debug.apk
```

### First-Run Setup
1. Launch **Zerage** and complete onboarding.
2. Enable Zerage's **Android Accessibility Service** so it can inspect screens, capture screenshots, and execute gestures.
3. Try a local command such as `"Open Wi-Fi settings"` or `"Take a screenshot"` (no API key required).
4. Open **Settings** and add your API key(s) for **Typhoon AI** (planner) and **Groq / Z.ai / Claude / xAI / OpenRouter** (vision execution & workflow learning).
