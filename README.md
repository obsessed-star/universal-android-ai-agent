# Orbit: An Android agent for typed requests

Orbit helps you find hard-to-reach settings and complete supported Android tasks by typing what you want. It can take you to the right screen, read device status, prepare drafts, and work with files you choose. The goal is to make everyday phone tasks easier, especially for people who do not know which menu to look in.

## Try the Android preview

**[Download Orbit dev.282 APK](https://github.com/obsessed-star/universal-android-ai-agent/releases/download/v0.2.15-dev.282/Orbit-dev.282.apk)** · [Release notes and checksum](https://github.com/obsessed-star/universal-android-ai-agent/releases/tag/v0.2.15-dev.282) · [Development source](https://github.com/obsessed-star/universal-android-ai-agent/tree/codex/orbit-v3)

This debug preview runs on Android 11 and later. Setup, quick tasks, approvals, and results are in English. Command support varies by language, task, and device. Try “Open Wi-Fi settings” or “How many milliliters are in 2.5 liters?” Both examples run locally.

The default branch contains the earlier prototype. The development branch and the APK above include the features described below.

## What Orbit can do

| Area | Examples and limits |
| --- | --- |
| Android navigation | Find supported settings for accessibility, Wi-Fi, Bluetooth, sound, storage, notifications, and apps. Orbit checks that it reached the expected screen where the workflow supports verification. |
| Phone troubleshooting | Check charging state, available storage, network status, headphone output, and reasons a phone may not ring. Orbit distinguishes a status check from a request to change a setting. |
| Display and audio | Help with font size, manual brightness, and volume. Changes that require confirmation ask first. Settings and controls can differ by device. |
| Everyday tasks | Open supported alarm and timer flows, fill a dialer without placing a call, and prepare SMS and calendar drafts without sending or submitting them. |
| Photos and documents | Combine two selected photos side by side or vertically, resize or rotate selected photos, make PDFs from photos, and extract selected PDF pages. Extracted pages are rendered copies; selectable text, links, and forms are not preserved. |
| On-device utilities | Keep notes, read text aloud or in large print, create QR codes, and handle calculations such as unit conversions, dates, prices, or shift hours. |
| Recorded workflows | Record, replay, import, and export supported sequences. Choose a recording from the workflow library. Groq cannot yet select one by name or create a recording from a completed task. |
| Free mobile-game rewards | Collect supported rewards that are already available to claim. Orbit does not spend money or premium currency, play matches, or complete gameplay objectives. Full unattended collection and broad game coverage remain unverified. |

## How Groq fits into Orbit

1. **Orbit checks the on-device route first.** A recognized request uses its built-in workflow without a model call. It does not need a local language model download for these commands.
2. **Groq is an optional interpreter for unfamiliar wording.** If text interpretation is configured and the unmatched request passes eligibility checks, Orbit asks before sending the command text to Groq. The direct route uses Qwen 3.8 27B (`qwen/qwen3.8-27b`). That request does not include screenshots, visible screen text, or files. Keep personal information out of command text; the filter cannot catch everything.
3. **Groq proposes an intent; Orbit controls the action.** The model returns one structured choice from a built-in catalog. Orbit validates the response, maps it to a known Android action, local tool, or preview, and shows the proposed action for approval. For example, if Orbit cannot already interpret a request to put two photos side by side, Groq can identify the photo-layout intent. Orbit still opens its own picker; the selected photos are not part of the text request.
4. **Orbit checks the outcome.** A model match is not proof that the task ran. Orbit checks results on the device where supported, stops on failed verification, and asks for clarification or stops when it cannot make a valid plan. Rejecting the send or execution confirmation stops that path. Work inside a specific app can require a separate target and consent flow; text approval does not authorize sharing a screen.
5. **Verified status queries can be reused locally.** Orbit can retain up to 64 hashes paired with verified device-status intents, not the original phrase. Reusing a stored query still requires confirmation. Clear the stored queries in Settings. This is an exact-phrase shortcut, not model training or a guarantee about new paraphrases.

[Text planner source](https://github.com/obsessed-star/universal-android-ai-agent/blob/c74ff50fec73343a6fcf8846da21f07c0a1ead96/app/src/main/java/com/universal/agent/core/RemotePlan.kt) · [Approval and execution source](https://github.com/obsessed-star/universal-android-ai-agent/blob/c74ff50fec73343a6fcf8846da21f07c0a1ead96/app/src/main/java/com/universal/agent/core/LocalPlanRunner.kt)

## Development milestones and verification

- **dev.81:** The [original 34-command phone study](https://github.com/obsessed-star/universal-android-ai-agent/blob/c74ff50fec73343a6fcf8846da21f07c0a1ead96/docs/PHONE_TASKS_2026-12-13.md) verified **23/34** outcomes. One retry reached the intended page but Orbit did not report success, so it was not counted.
- **dev.140:** A different RedMagic 11 Air / Android 16 suite verified **34/34 tested scenarios**: **30 completed actions and four help responses**. Live Caption was excluded. This does not replace the dev.81 result or establish the same coverage on other phones.
- **dev.141–227:** Orbit expanded from navigation into everyday troubleshooting, file and photo tools, drafts, and local utilities. A dev.227 device probe checked **195 scenarios across 780 phrasings**. The local interpreter produced **227 exact plans out of 780**. A standalone Qwen comparison found **479 exact intent matches among 532 valid responses**. The two denominators are different; neither figure counts device completions.
- **dev.228:** This public preview made the typed-command path local-first, added 18 Groq intents, and introduced reuse of verified status queries. The [release checks](https://github.com/obsessed-star/universal-android-ai-agent/releases/tag/v0.2.15-dev.228) passed **858 JVM tests** and covered **24 UI prompts** across three Android 16 emulator tests. Those release checks used mocked or recorded Groq responses.
- **Live multilingual follow-up on dev.228:** A separate router test called Groq for ten prompts across English, Spanish, French, German, and Arabic. **7/10** matched on the first attempt. **9/10 of the original prompts** matched after retry; the remaining Arabic example matched after removing a diacritic. It covered two intents, opening Accessibility settings and pairing photos. The test did not execute the actions on a phone or verify interface localization.
- **After dev.228** device experiments strengthened destination checks for free-reward navigation and caught an incomplete replay when a run timed out. Individual receipts were observed, but the full unattended flow still timed out.
- **dev.282** brings the English interface to the Android preview. All 920 JVM tests passed. Three Android 16 emulator tests covered 28 typed requests and local cache behavior. These checks used no live Groq calls.

## Build from source

Use the [development branch](https://github.com/obsessed-star/universal-android-ai-agent/tree/codex/orbit-v3) with JDK 17 and Android SDK 36. Run `gradlew.bat :app:assembleDebug` on Windows or `./gradlew :app:assembleDebug` on macOS or Linux. Install `app/build/outputs/apk/debug/app-debug.apk` and complete Orbit setup. Enable its Android Accessibility service for tasks that need to inspect or interact with supported screens. Routine use does not require root, Termux, or a computer.

For a first test, ask Orbit to open Wi-Fi settings, then check that it landed on the correct page. Configure Groq in Orbit only if you want to try cloud interpretation. Supported local requests work without a Groq key.

[Development test notes](https://github.com/obsessed-star/universal-android-ai-agent/blob/c74ff50fec73343a6fcf8846da21f07c0a1ead96/docs/PROGRESS.md) · [Earlier prototype test records](TEST_RESULTS.md) · [Releases](https://github.com/obsessed-star/universal-android-ai-agent/releases)
