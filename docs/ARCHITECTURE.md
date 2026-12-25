# Zerage Architecture

```mermaid
flowchart LR
    U["User Chat Message"] --> UI["OrbitTaskScreen + ZerageDesign<br/>(ChatHistoryStore)"]
    UI --> R{"Deterministic<br/>local action?"}
    R -->|Yes| L["Built-in Android Action /<br/>Safe /system/bin/sh (0 API)"]
    R -->|No| D1["Cloudflare Workers + D1<br/>(CloudWorkflowClient)"]
    D1 --> P["MissionPlanner + RemotePlan<br/>(Hybrid Micro-Workflow Plan)"]
    P --> E["LocalPlanRunner + ScreenAgent"]
    E -->|Optional Shizuku| VD["ZerageVD VirtualDisplay<br/>(displayId != 0)"]
    E -->|Default| A["Main Display AccessibilityService"]
    E -->|"REPLAN: (in-place)"| P
    E --> V["WorkflowVerifier (4-Layer Gate)"]
    V --> S1["LearnedWorkflowStore + D1 Upload"]
    V --> S2["MistakeLessonStore<br/>(Sanitized Lessons + Verified Fixes)"]
    L --> REPLY["Natural Reply in Chat Thread"]
    V --> REPLY
```

## Pipeline Overview

1. **Chat UI & Persisted History**
   - `OrbitTaskScreen.kt` and `ZerageDesign.kt` provide a minimal Warm Stone light UI with a single composer, thread drawer, and natural conversational replies (`RemotePlan.composeChatReply`).
   - `ChatHistoryStore.kt` persists multi-turn threads locally in app-private storage.

2. **Local-First Fast Path & Safe Shell**
   - Deterministic utilities (settings pages, device status checks, screenshots via `LocalScreenshot.kt`, drafts, unit/PDF/photo tools) execute directly on-device with **0 API calls**.
   - `LocalShellRunner.kt` runs safe `/system/bin/sh` commands inside the unprivileged app sandbox with destructive-command filtering, timeouts, and output caps.

3. **Hybrid Micro-Workflow Planning & Cloudflare D1 Sync**
   - Before planning, `MissionPlanner.kt` queries the optional central Cloudflare Workers + D1 backend (`cloud-workflows/worker.js`, `schema.sql`) via `CloudWorkflowClient.kt` (fail-open, 3.5s timeout) and merges matching verified micro-workflows into `LearnedWorkflowStore.kt`.
   - `RemotePlan.planHybrid()` decomposes multi-subgoal requests into atomic micro-steps mixing `local`, `workflow`, `shell`, `web`, `document`, and `ai` steps.

4. **Execution, Background Virtual Display & In-Place Replanning**
   - `LocalPlanRunner.kt` replays verified workflows locally (with semantic node resolution and screen scaling) before falling back to `ScreenAgent.kt`.
   - `ScreenAgent.kt` runs **text-first, vision-on-demand**: sparse/visual screens or retries automatically attach a live screenshot or escalate across configured vision providers.
   - When Shizuku is running and enabled in Settings, `VirtualDisplayController.kt` + `VirtualDisplayUserService.kt` run automation inside a dedicated 1:1 `ZerageVD` virtual display (`FLAG_DESTROY_CONTENT_ON_REMOVAL`) so the user's main display remains untouched.
   - If the current screen goes off-track or stalls, the executor emits `REPLAN: <reason>` (`LiveReplanRequested`) to replan remaining micro-steps **in-place from the currently open screen** without closing or restarting the app.

5. **Verification & Self-Learning Loop**
   - `WorkflowVerifier.kt` applies UI-tree diff, luma pixel diff, durability, and package-drift checks before saving reusable actions; `ParametricWorkflow.kt` generalizes variable inputs into `{{text_N}}` / `{{expr_N}}` templates.
   - `MistakeLessonStore.kt` stores privacy-sanitized app failure patterns and `Diagnosis.lesson` rules, promotes successful recoveries as `[verified fix]`, and injects relevant lessons into future planning and execution.
   - Verified reusable micro-workflows are uploaded asynchronously to Cloudflare D1 (after PII/secret checks), and repeated failures auto-deprecate them.
