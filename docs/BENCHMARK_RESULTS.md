# Zerage benchmark results

Historical test records below were collected under the former Orbit name. Test results and identifiers are unchanged.

| Check | Result |
| --- | --- |
| Baseline at `1b77a51` | 413 JVM tests passed |
| First V3 debug build | 421 JVM tests passed, app and test APKs built, lint passed |
| Dev.63 debug build | 426 JVM tests passed, app and test APKs built, lint passed |
| Dev.64 offline reward collection | An owned Android test fixture exercised the actual accessibility executor on two eligible reward panels. The balance went from 0 to 5 test coupons, two item receipts were observed, and the provider request counter stayed at zero. Direct and bundled diamond actions were both rejected, with the fixture diamond balance unchanged. |
| Dev.65 reward and payment regression | 428 JVM tests and lint passed. Android instrumentation verified 5 test coupons from two panels and two observed receipts with 0 provider requests. The executor allowed free diamonds on the same screen as paid options, blocked diamond spending, a priced purchase button and checkout confirmation, and left the simulated payment count at zero. |
| Android 16 emulator, x86_64, 1080 × 2400 at 420 dpi | Display Settings verified on 10 consecutive runs |
| Display Settings timing | Median 1.83 seconds, range 1.49–2.10 seconds, from the test's UI action to verified state |
| Display Settings provider usage | 0 requests across the 10 runs, checked against Orbit's request counter |
| Display Settings follow-up, normal command field | 20/20 consecutive runs. Mean 1.72 s, median 1.70 s, P95 1.90 s (nearest rank), range 1.57–2.04 s. Orbit's request counter remained unchanged. |
| Other supported Settings routes | General, Wi-Fi, Bluetooth, Storage and Apps verified with cloud mode selected and 0 provider requests |
| Human-in-the-loop | Rejection stopped navigation. Approval allowed a fresh run to finish |
| Full Access | Persisted across two workflows and backgrounding. Explicit session end restored Default Access |
| Saved Settings workflow | Recorded Display and Wi-Fi, saved and loaded the sequence, and verified two replayed steps with 0 model requests on the emulator |
| Physical RedMagic 11 Air, Android 16, Turkish, 1216 × 2688 | Dev.63 Display and Wi-Fi verified, 0 requests each. Orbit measured 350 ms and 289 ms from task initialization through verification. |
| RedMagic Human-in-the-loop | Changed a Display proposal to Wi-Fi, waited for approval, verified Wi-Fi and reported a partial result for the original request. Ending the session returned the visible mode to Default Access. |
| Direct Android intent baseline, emulator | 5/5 successful Display launches. Median 1.14 seconds from intent dispatch to a visible Display control. Orbit's 1.70-second median also includes UI command submission and runtime reporting. |

The emulator used English system labels and Turkish Orbit labels. An initial 20-run attempt stopped after four successful runs when the navigation-drawer reset assertion failed. The follow-up used the normal command field and verified each result. On RedMagic, initial launches exposed OEM heading differences for Display and Wi-Fi. The tests passed after adding the observed system title resource and the localized Wi-Fi heading to the verifier. The physical times use a narrower measurement boundary than emulator instrumentation. Live cloud usage and real game reward collection remain unverified. [Moonton terms](https://mlbbesports.com/legal/terms)

Reproduce on an isolated English-language Android emulator after completing Orbit setup: `adb shell am instrument -w -e class com.universal.agent.OrbitSessionWorkflowTest com.universal.agent.test/androidx.test.runner.AndroidJUnitRunner`. Install the debug application and the test APK before running. The test uses the Android Accessibility consent UI if instrumentation startup disconnects the service. The reward check launches a native fixture in the test APK. No live game or real currency is involved in that check.
