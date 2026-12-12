# Orbit V3 progress

## Dev.80 — 12 December 2026

Orbit now chooses between on-device execution, a text-only Groq proposal and an app-scoped agent. The task screen and daily reward confirmation no longer ask the user to choose a mode. Data sharing and action approvals still apply.

On a physical NX799J, a typed Wi-Fi and storage request completed two verified steps with zero API calls. A paraphrase reached the Groq text disclosure and an in-app Chrome request reached the scope dialog. The test stopped before sharing data and dismissed the reward dialog without launching the game. A separate [direct Groq planning check](CLOUD_PLANNER.md) returned both expected steps in 784 ms.

## 10 December 2026

- P0. 413 JVM tests passed on the starting commit. The [audit](PROJECT_AUDIT.md) records the initial findings.
- P1/P3. Supported Android Settings tasks run locally first. A system handler opens the requested page and Orbit verifies the foreground package and page evidence. Tasks using a model have a default limit of 48 provider requests.
- P2/P8. [Session permissions](AGENT_PERMISSIONS.md) now govern action execution and can be selected from the home screen. The home screen starts the Display or Wi-Fi Settings workflow directly.
- P6/P7. The [benchmark](BENCHMARK_RESULTS.md) records completed checks and outstanding device coverage.

## Dev.63

- Versioned Settings workflow recording, replay, import and export. The workflow library also displays recent run results.
- Cloud tasks require a user-selected app scope. Provider copies redact known identifier patterns and block recognizable sensitive screens.
- Human-in-the-loop can replace a proposed Settings destination. Optional feedback records can be exported or cleared.
- The Netlify-ready site, architecture, security, research plan and outreach roadmap are in the repository. Publication and recruitment are pending.
- The small local perception experiment uses synthetic layouts. Its metrics do not establish real-device perception accuracy.

## Dev.65 — 11 December 2026

Daily rewards offer **Yerelde başlat**. Observed and eligible claims run before provider setup. Optional model support starts only when a local decision is unavailable. Orbit retains observed receipts and reports partial progress when later areas remain unresolved. Earned free or promotional diamonds can be collected. Diamond spending and real-money purchases are independently blocked by the action executor.

## Remaining acceptance work

- P3/P4. Extend scope checks to additional apps, screens and roles. Compare native UI, OCR and a small local detector against the same consented test cases, including cases where Orbit should stop.
- P5/P6. Collect consented, redacted examples with before/after evidence. Split by app and workflow. Compare deterministic replay and OCR against a small model before fine-tuning. Published detector metrics describe the authors’ implementation. [Research abstract](https://goldncloudpublications.com/index.php/irjaem/article/view/1378)
- P7. Dev.63 is installed on the RedMagic phone. See the [benchmark](BENCHMARK_RESULTS.md) for measured routes. More Android versions, orientation, font scale, theme and multiwindow cases remain open. Live game interaction requires platform authorization. [Moonton terms](https://mlbbesports.com/legal/terms)
- P9. Build and installation examples and the responsive website are ready for preview. External publication remains pending.
- P10. Interview 10–20 users about their last repeated Android workflow. Observe five users installing Orbit and trying a controlled workflow for one to two weeks. Measure independent setup, verified success, time saved, chosen permission mode and repeat usage. [Early user research](https://paulgraham.com/startupideas.html), [Manual pilots](https://paulgraham.com/ds.html), [Startup School](https://www.startupschool.org/)

## V3 prompt coverage

| Prompt section | Coverage after the first V3 commit |
| --- | --- |
| §§4–6, baseline and Android architecture | Partial. The audit and six verified Settings routes are available. Model latency, API cost and failure-rate baselines are pending. The existing native tree, OCR and optional images remain in use. Generalized routing and browser DOM evaluation are pending. |
| §§7–9, computer vision and routing | Partial. Known Settings requests use the deterministic route and model calls have a default request ceiling. The consented dataset, classifiers and detectors, model training/deployment, measured model comparison, routing between model tiers, cache comparison and task cost ceiling are pending. LLM fine-tuning requires evidence of a bottleneck. |
| §10, workflow memory | Pending. Existing reward evidence records and fixed Settings routes cover specific purposes. General recording, versioned storage, state-based replay and import/export are unimplemented. |
| §§11–13, safety and verification | Partial. The three runtime modes, expiring approvals and explicit Settings evidence are implemented. The reward action executor is scoped to the game package. Human review lacks proposal editing, alternatives and consented correction capture. General app/screen/element allowlists, broad sensitive-content masking, systematic prompt injection tests, a unified recovery taxonomy and structured result statuses remain pending. |
| §§14–16, benchmark and testing | Partial. The original commit proved 10 consecutive runs on one emulator and tested approval and session behavior. See the [benchmark](BENCHMARK_RESULTS.md) for subsequent results. Real hardware, popup/failure scenarios and comparison with manual use, scripts, baseline and model tiers remain pending. |
| §§17–18, logs and UX | Partial. The permission menu and existing activity history are usable. Per-run structured logs, user correction records, benchmark dashboards, optional dataset controls and unassisted onboarding validation are pending. |
| §§19–24, product and documentation | Partial. The progress, permissions, audit and benchmark notes are available. The full English README, architecture and mentor material, alternatives assessment, Netlify site, interview and pilot materials, marketing and real user validation are pending. No external publication or outreach occurred. |
