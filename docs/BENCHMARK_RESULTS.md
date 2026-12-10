# Orbit benchmark results

| Check | Result |
| --- | --- |
| Baseline at `1b77a51` | 413 JVM tests passed |
| V3 debug build | 421 JVM tests passed, app and test APKs built, lint passed |
| Android 16 emulator, x86_64, 1080 × 2400 at 420 dpi | Display Settings verified on 10 consecutive runs |
| Display Settings timing | Median 1.83 seconds, range 1.49–2.10 seconds, from the test's UI action to verified state |
| Display Settings provider usage | 0 requests across the 10 runs, checked against Orbit's request counter |
| Display Settings follow-up, normal command field | 20/20 consecutive runs. Mean 1.72 s, median 1.70 s, P95 1.90 s (nearest rank), range 1.57–2.04 s. Orbit's request counter remained unchanged. |
| Other supported Settings routes | General, Wi-Fi, Bluetooth, Storage and Apps verified with cloud mode selected and 0 provider requests |
| Human-in-the-loop | Rejection stopped navigation. Approval allowed a fresh run to finish |
| Full Access | Persisted across two workflows and backgrounding. Explicit session end restored Default Access |
| Physical RedMagic 11 Air and MLBB | No physical device was visible during the first run. The follow-up found Android 16 with Orbit dev.61 installed. No physical V3 workflow was executed. |

The emulator used English system labels and Turkish Orbit labels. An initial 20-run attempt stopped after four successful runs because the test's navigation-drawer reset assertion failed. The follow-up used the normal command field and verified each result. Physical-device performance, live cloud usage and full daily reward collection remain unverified.

Reproduce on an isolated English-language Android emulator after completing Orbit setup: `adb shell am instrument -w -e class com.universal.agent.OrbitSessionWorkflowTest com.universal.agent.test/androidx.test.runner.AndroidJUnitRunner`. Install the debug application and the test APK before running. The test uses the Android Accessibility consent UI if instrumentation startup disconnects the service.
