# Why Orbit stops before a phone task starts

Device study and proposed changes, 12 December 2026. Tested code [fb96d2e](https://github.com/obsessed-star/universal-android-ai-agent/commit/fb96d2eac220d39c956c00af097568dee4c55d68) on Android 16, NX799J, Turkish UI, Chrome 158.0.8127.44. The experiment below did not change the installed app.

## What the phone actually did

The same 34 Turkish requests were entered through Orbit in local mode on each build. Each request had one scored run per build. The [command-level results](local-task-replay-2026-12-12.csv) exclude personal screen content, account identifiers and the two additional phrasings of the browser launch request.

| Measure | dev.77 | dev.78 |
| --- | ---: | ---: |
| Tasks with a verified outcome | 5 | 7 |
| Correct page visible but verification failed | 1 | 1 |
| Requests declined before a task started | 28 | 26 |
| Verified Chrome requests, included in the totals | 0 of 8 | 2 of 8 |

On dev.78 the two new successes were opening Chrome and creating a tab. Five Settings pages were verified. Opening display settings does not demonstrate larger text. Viewing a public appointment page would not establish that a booking was made.

Separately, a test harness specified ten operations on a local test page in Chrome. Orbit's tools launched Chrome, read text, found an element, revealed hours, enlarged text with the page's own button, followed a link, returned, opened the browser menu, opened Find in page and scrolled. The harness chose the steps. A separate text entry request reached human confirmation and was cancelled. No general web search or browser zoom was established by these checks.

The tasks draw on difficulties with reading, screenshots, search, communication and health services reported by [330 older adults in Konya, Table 2](https://dergipark.org.tr/en/download/article-file/3670717#page=4), and on [Li and Luximon's findings on menus and icons](https://www.ijdesign.org/index.php/IJDesign/article/view/2869/837). This was a device evaluation. No older adults participated in the Orbit tests.

## Where the requests stop

1. [AgentController.start](../app/src/main/java/com/universal/agent/core/AgentController.kt#L99-L133) rejects unrecognized local requests before creating a task run. The 26 rejected commands never reached a tool. Counting only stored runs would hide most of the failures.
2. [LocalTaskPlanner](../app/src/main/java/com/universal/agent/core/LocalTaskPlanner.kt) matches six Settings destinations. [ChromeTask](../app/src/main/java/com/universal/agent/core/ChromeTask.kt) matches launch and new tab. [BrowserSuggestion](../app/src/main/java/com/universal/agent/ui/BrowserSuggestion.kt) only preselects an app in the cloud confirmation dialog. [LocalModelProvider](../app/src/main/java/com/universal/agent/grok/AiProvider.kt#L17-L18) currently returns an error if called.
3. [AndroidToolExecutor](../app/src/main/java/com/universal/agent/tools/AndroidToolExecutor.kt) already has actions such as sound settings, Home and Back. Reaching them from a user's sentence requires an explicit route, an authorized scope and evidence that the requested result occurred.

## Small experiment with real Android headings

Android launched the system Settings activities directly. Orbit read the following non-clickable titles. All three exposed the same resource ID, `com.android.settings:id/base_sink_page_primary_title`. No setting was changed.

| Request | Android Settings action | Title on this device | Change to test in the app |
| --- | --- | --- | --- |
| Uygulama ayarlarını aç | ACTION_APPLICATION_SETTINGS | Tüm uygulamalar | Allow this title and its English equivalent on trusted app-list headings. |
| Ses ayarlarını aç | ACTION_SOUND_SETTINGS | Ses ve titreşim | Connect the existing sound action to the local parser and title verifier. |
| Erişilebilirlik ayarlarını aç | ACTION_ACCESSIBILITY_SETTINGS | Erişilebilirlik | Add the system intent, package visibility query, supported destination and verification. Do not enable a service. |

The current verifier recognizes “Tüm uygulamalar” only on a title **without** a resource ID and with two sibling controls. This device supplies an ID. Keep the existing ID-less rule and extend only the list of labels accepted for the trusted Apps heading. Continue rejecting clickable list rows, wrong packages and unrelated resource IDs.

**JVM replay.** A temporary copy of the planner added only the two Turkish destination tokens, their section mappings and the observed title aliases. The same 34 strings produced 8 recognized commands on dev.78 and 10 with the candidate. Rows 9 and 20 gained routes. Row 6 already had a route and gained correct verification. The candidate recognized all three recorded titles and rejected 15 incorrect screen variants and six unrelated, negative or compound commands. The focused run passed 10 tests, including one temporary replay test. The CSV's candidate column records recognition only. A new device run is required to measure completion.

## Recommended implementation order

1. **Use one local resolver.** Have both the UI and controller call a pure resolver returning a supported task with typed parameters, a clarification, a help request or an unsupported result. Separate “show the sound settings”, “how do I increase the volume?” and “increase the volume”. Reuse [Android Settings intents](https://developer.android.com/reference/android/provider/Settings) and [Home](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#GLOBAL_ACTION_HOME) for the appropriate requests. Check the target heading or launcher before reporting success. Keep saved Settings workflows compatible.
2. **Send explicit web operations to Chrome.** For a user-approved search, build `ACTION_WEB_SEARCH` with `SearchManager.QUERY`. For a validated HTTPS destination use `ACTION_VIEW`. Restrict both with `setPackage("com.android.chrome")`. On the test phone, Android resolved both to Chrome. An unrestricted search resolved to the system chooser. These were resolver checks only. No live search was sent. Preview the exact query or destination, preserve text disclosure approval, handle a missing browser and verify the intended result in Chrome. Never silently switch providers or apps. See [common intents](https://developer.android.com/guide/components/intents-common), [package restrictions](https://developer.android.com/reference/android/content/Intent#setPackage(java.lang.String)) and [missing handlers](https://developer.android.com/training/basics/intents/sending).
3. **Define success for each step.** For “Chrome'da sayfada randevu kelimesini bul”, open Find, verify the native field, request approval to enter the term and read the match count. Report zero matches distinctly. For scroll, require a changed position or visible content. For Back, check that a previous page appeared inside Chrome. Refresh stale nodes, keep retries bounded and stop when scope changes. See [Android accessibility actions](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo.AccessibilityAction) and [node refresh](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo#refresh()).
4. **Measure the requested change.** For larger phone text, observe the previous font scale, change one step through the visible system UI on a test device, check the new scale and offer undo. Treat browser zoom and keyboard sizing separately. For brightness, use [DeviceObservation](../app/src/main/java/com/universal/agent/core/DeviceObservation.kt). Do not claim success from a tap or an open settings page. See [Android font scale](https://developer.android.com/reference/android/provider/Settings.System#FONT_SCALE).
5. **Test a local model only for unclear wording.** Compare a small on-device classifier with the deterministic resolver on unseen Turkish paraphrases, including negation and requests for instructions. A possible runtime is [LiteRT-LM on Android](https://developers.google.com/edge/litert-lm/android) with `automaticToolCalling = false`. Accept only a known task identifier and validated arguments. Keep authorization, execution and verification in Orbit. No model was installed or benchmarked here. Measure wrong actions, latency, peak memory and battery use before choosing one.

For a Google Play release, review [the AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en). It distinguishes narrow deterministic automation from autonomous planning and execution. Do not assume that an app qualifies for the verified accessibility tool exception.

## Retest criteria

Run the 34 commands again after integration, then add unseen variants, missing Chrome, locked device, interrupted navigation, ambiguous requests and denied approvals. Track recognized, started, waiting for approval, verified, failed verification and unsupported separately. Store only outcome codes and durations by default. Compare outcomes against independent device state, following [AndroidWorld's approach to task initialization, checks and cleanup](https://arxiv.org/abs/2405.14573). Verify that a declined prompt sends no query and that help requests never change settings. Keep the phone, local-mode selection and confirmation controls in their original state after the run.
