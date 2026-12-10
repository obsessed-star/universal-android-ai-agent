# Orbit benchmark results

| Check | Result |
| --- | --- |
| Baseline at `1b77a51` | 413 JVM tests passed |
| V3 debug build | 421 JVM tests passed, app and test APKs built, lint passed |
| Android 16 emulator, x86_64, 1080 × 2400 at 420 dpi | Display Settings verified on 10 consecutive runs |
| Display Settings timing | Median 1.83 seconds, range 1.49–2.10 seconds, from the test's UI action to verified state |
| Display Settings provider usage | 0 requests across the 10 runs, checked against Orbit's request counter |
| Other supported Settings routes | General, Wi-Fi, Bluetooth, Storage and Apps verified with cloud mode selected and 0 provider requests |
| Human-in-the-loop | Rejection stopped navigation. Approval allowed a fresh run to finish |
| Full Access | Persisted across two workflows and backgrounding. Explicit session end restored Default Access |
| Physical RedMagic 11 Air and MLBB | No physical device exposed to ADB during this run |

The emulator used English system labels and Turkish Orbit labels. Device performance, live cloud usage, 20 consecutive physical runs and full daily reward collection remain unverified.

Reproduce on an isolated English-language Android emulator after completing Orbit setup: `adb shell am instrument -w -e class com.universal.agent.OrbitSessionWorkflowTest com.universal.agent.test/androidx.test.runner.AndroidJUnitRunner`. Install the debug application and the test APK before running. The test uses the Android Accessibility consent UI if instrumentation startup disconnects the service.
