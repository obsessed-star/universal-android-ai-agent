# Orbit — Android AI Agent

Orbit runs user-started Android tasks for mobile QA, accessibility research, and repeatable workflows. It can open and verify Android Settings pages, record and replay supported actions, and collect eligible free rewards in Mobile Legends: Bang Bang (MLBB).

## Install and try it

**[Download Orbit dev.282 for Android](https://github.com/obsessed-star/universal-android-ai-agent/releases/download/v0.2.15-dev.282/Orbit-dev.282.apk)** · [Release notes](https://github.com/obsessed-star/universal-android-ai-agent/releases/tag/v0.2.15-dev.282) · Debug APK for Android 11 and later

Orbit uses English for setup, task suggestions, approvals and results. Try “Open Wi-Fi settings” or “How many milliliters are in 2.5 liters?” Commands can still be written in other languages. Coverage varies by language and task.

Orbit tries supported commands on the phone first. When Groq text interpretation is enabled, Orbit asks before sending an eligible unmatched command. For up to 64 verified device status queries, it stores a hash of the phrase and an intent on the device. Repeating one of these queries still requires confirmation. You can clear the saved queries in Settings.

### Build from source

1. Build the debug APK with JDK 17 and Android SDK 36. Run `gradlew.bat :app:assembleDebug` on Windows or `./gradlew :app:assembleDebug` on Linux or macOS.
2. Install `app/build/outputs/apk/debug/app-debug.apk` on Android 11 or later, then enable the Orbit service in Android Accessibility settings and complete Orbit's setup.
3. Choose **Open display settings** or **Open Wi-Fi settings**. Orbit confirms which Settings page opened without requiring an API key.
4. To record a reusable Settings workflow, open **Workflows**, choose **Start recording**, perform the supported steps, and save the sequence. The library supports replay, import, and export. You choose recorded workflows from the library. Groq can suggest built-in actions, but it cannot yet select a recording by name or turn an arbitrary task into a new recording.

## How Orbit handles a task

The [13 December phone study](docs/PHONE_TASKS_2026-12-13.md) tested all 34 Turkish requests on dev.81. Orbit verified 23 outcomes. The [results by command](docs/phone-tasks-2026-12-13.csv) distinguish verified tasks, pending user actions and failures to verify.

The [dev.82 follow-up](docs/DEVICE_MENU_RESEARCH.md) covers device-specific Settings menus, Chrome, brightness, screenshots and Gboard. It keeps the original study results separate.

Type a request and press **Start task**. Orbit picks how to handle it. Common Turkish commands run directly on the phone, including older devices, without a model download or API call. Join up to three supported steps with **sonra**. Orbit checks the whole plan before starting, verifies each action and stops if a step fails. Data from the screen cannot add instructions to a plan.

If neither on-device matching nor Groq's built-in task list fits a clear in-app request, Orbit can offer to continue with Groq in one approved app. This is a separate approval: permitted screen text can be sent to Groq, but screenshots are not shared by this fallback. Ambiguous or unsupported requests do not start it.

| Type this in Orbit | Expected result |
| --- | --- |
| Wi-Fi açık mı, sonra boş alanı göster | Show the Wi-Fi state and available storage |
| Ses ayarlarını aç sonra ana ekrana dön | Open sound settings, verify the page and return home |
| Uygulama ayarlarını aç | Recognize the All apps heading, including the Turkish OEM title |
| Erişilebilirlik ayarlarını aç | Open the accessibility page without changing permissions |

On 12 December 2026 all four commands above passed through the task controller on an Android 16 NX799J with zero model requests. A separate AOSP emulator run submitted 24 typed requests. Orbit completed 17 actions or sequences, displayed four help responses and stopped on three cases involving an unknown second step, an app permission prompt and missing Chrome. These checks cover a different set from the earlier 34-command study. The Clock permission supports Android's alarm list intent. Orbit does not create alarms or grant app permissions.

For unfamiliar wording, Orbit can ask [Groq to suggest up to three steps](docs/CLOUD_PLANNER.md) using the saved API key or a paired private server. You approve sending the command text, then review the proposed steps before anything runs. This request excludes screenshots and screen text. Tasks that need an agent to work inside an app require approval for the target app and data sharing.

### Finding a setting on a different phone

Try **Pil ayarlarını aç** or **Bildirim ayarlarını aç**. Orbit reads the manufacturer, model, Android release and language on the device. With approval, it sends those fields and a fixed setting name to [Groq Browser Search](https://console.groq.com/docs/tool-use/built-in-tools/browser-search). This lookup excludes screen content and your original wording. It requires a direct Groq key and uses quota.

Review the proposed menu titles before Orbit opens Settings. Orbit matches each title against the live system interface and checks the final page. It can reuse a verified path in the same session after confirmation. For other supported settings, Orbit tries the built-in route first. If that route is missing, a single request can use the same lookup before any change. See [supported menus and limits](docs/DEVICE_MENU_RESEARCH.md).

### Requests that start a phone action

Orbit handles the following single requests on the phone. These actions are unavailable to the remote planner. A request phrased as a question can open a screen. Changes to sound or font size require a separate confirmation.

| Example | What Orbit can verify |
|---|---|
| **Yazı boyutu ayarlarını aç** | Opens the system font page and checks its title. |
| **Yazıları nasıl büyütürüm?** | Offers one larger size on a recognized control and checks the resulting Android font scale. |
| **Ekran parlaklığını artır** | Asks before increasing manual brightness and reads the resulting value. Leaves adaptive brightness enabled. |
| **Klavye harflerini büyüt** | Checks the active keyboard. On a supported Gboard screen, offers one increase and checks the displayed size. |
| **Ekran görüntüsü al** | Asks before saving a local PNG and checks that the target screen stayed stable. |
| **Son çektiğim fotoğrafı paylaşmadan göster** | Asks before opening the system camera and checking its preview control. The user confirms the photo. |
| **Zil sesini yükselt** | Offers one increment, then checks the ringtone level. A muted phone or Do Not Disturb opens sound settings and preserves the mode. |
| **WhatsApp'ta görüntülü arama nasıl yapılır?** | Opens standard WhatsApp and looks for its Calls tab. Setup, contact selection and the call itself stay with the user. |
| **MHRS'den nasıl randevu alırım?** or **Tahlil sonuçlarıma nereden bakabilirim?** | Asks to open the [MHRS portal](https://mhrs.gov.tr/vatandas/) or [e-Nabız](https://enabiz.gov.tr/) in Chrome. Checks the address bar and stops for the user. |

Orbit records an unfinished call, booking or records request as requiring user action. It does not sign in, read test results or submit a booking. See [device checks](docs/PROGRESS.md) for the tested paths.

## Use Chrome in Orbit

Starting with `0.2.15-dev.78`, **Chrome'u aç** opens Google Chrome from Orbit. Type **Tarayıcıyı aç** to use the same browser or **Chrome'da yeni sekme aç** to open a new tab. These commands run locally without a model. Orbit checks the foreground package and verifies a new tab using Chrome's own interface. The menu action supports Turkish and English labels. Chrome must be installed and enabled.

Orbit also handles explicit Chrome searches, HTTPS links, Find in page, scrolling and Back locally. Search, URL navigation, text entry and Back require confirmation. Searches use Chrome's search provider and need network access. Success depends on readable Chrome controls and visible outcome evidence. **Chrome'da bu sayfadaki yazıyı büyüt** asks before zooming the current page and checks that multiple pieces of text grew. This gesture leaves browser preferences unchanged. Form filling remains outside these commands. For browser tasks that need an agent, Orbit suggests Chrome in the app picker. Orbit leaves the Android default browser unchanged.

## Collect free MLBB rewards

**[Live test report · 12 December 2026](docs/MLBB_FREE_REWARDS_2026-12-12.md)** — The account owner confirmed that all available free rewards were collected that day. Orbit claimed the weekly task and three resource milestones. The upper lobby banner required a manual visit. All 31 Season 42 fragments were retained.

Tap **Collect daily rewards** and confirm the run. Orbit checks Mobile Legends using on-device OCR and current screen visuals first. This works without an API key. If the local checks need help, Orbit can use the configured provider only with saved credentials and the required data and quota approvals. A computer is only needed for developer installation and diagnostics.

- Orbit reads the currently displayed menus, tries each detected outer event category, checks task tabs and mailbox sections, and scrolls event lists to look for further entries. It recognizes a visibly selected mailbox folder without opening it again and records an empty-folder result only when the screen shows the empty message. The behavior demonstrated in the training videos is expressed as screen recognition rules. Event routes and tap targets come from the live UI.
- The MLBB lobby scan uses the two neighboring shop and event labels to handle small OCR errors. During a local reward run, Orbit gives an incoming match invitation time to expire before trying the dismissal controls.
- On eligible task panels, Orbit prefers an enabled **Claim All** button. It skips a gray button, can read verified counter changes, and looks for newly available rewards after a claim. Red badges prioritize navigation. A remaining red badge keeps the daily reward result incomplete. Eligibility comes from the current control and the surrounding screen.
- Orbit can claim a clearly free daily shop offer and make a free reward draw when the current draw control shows a price of zero. It distinguishes free controls from neighboring paid options and records the resulting item receipt before dismissing it.
- Spending diamonds, using real-money checkout, paid draws, and exchanges that consume other in-game resources are blocked. Receiving an explicitly free diamond reward is allowed. The reward flow also excludes joining matches, sending gifts or messages, and making uncertain item selections.

### Physical-device verification

On a physical Android phone, the local flow claimed the daily shop box containing the one-day **Light and Darkness** item, **6 Celestial Fragments** from a free draw, and **5 Magic Dust** from the Lucky Wheel. Other live receipts included **4 Season 42 Star Protection Card Fragments** and **3 Magic Dust** after an emblem fragment was converted by the game. The verified local runs made zero Groq requests, with no diamonds or real money spent.

The `0.2.15-dev.67` coverage run visited all three observed outer event categories, discovered 48 menu records, and reported partial success. In a follow-up `0.2.15-dev.68` run, Orbit recognized the open System mailbox, then verified that Inbox and Gifts were empty. That run confirmed no new claim and left System and some event panels unresolved. Orbit reports individual verified claims separately from the overall result.

The `0.2.15-dev.69` run reached all three observed event categories from the lobby and discovered 52 menu records with zero Groq requests. It confirmed no new claim, and full catalog verification remains open. No invitation appeared during that run to exercise the expiry wait.

In `0.2.15-dev.70`, Orbit opened Adventure Point tasks and collected the earned daily login point. A separate live screen check confirmed the total increased from 0 to 1 and the login reward left the task list. The collector now recognizes both Standard and Cumulative task tabs and can use that balance change as proof when the game skips an item receipt.

In `0.2.15-dev.71`, Orbit scrolled the Friend Token Bonus task list to its end and confirmed that **Claim All** was disabled. That evidence applies to the observed free task list. The local flow also received 6 more Celestial Fragments from a free draw. Orbit can now read the full-screen quantity receipt and dismiss it while blocking the repeat draw.

In `0.2.15-dev.72`, Orbit continued through a scrolled event selector containing both single-line and multiline labels. The live run reached all three categories, discovered 54 menu records, and verified two event-list ends with zero Groq requests. OCR recorded two spellings of the same Friend Token Bonus entry. No new reward was confirmed during that run, and the full catalog remains unresolved.

In `0.2.15-dev.73`, Orbit uses neighboring list entries to recognize a title that OCR has merged with its description. It keeps the mailbox out of event-list coverage and requires a clear red-badge check before reporting a complete MLBB daily reward run.

### Weekly task recovery on a live device

The local daily run in `0.2.15-dev.73` recorded five verified steps and zero API calls. The shop displayed a one-day Jade Path reward, the login milestone rose from 180 to 190, adventure points rose from 1 to 2, and the S42 fragment balance rose from 27 to 31. The S42 exchange still had a red badge. Orbit left the fragments untouched after collection.

One weekly reward remained available. OCR read the three progress labels as `212`, `2/3`, and `214`. In `0.2.15-dev.74`, Orbit checks the selected task tab, evenly spaced tiers, a readable neighboring fraction, a marked gift icon, and the active gold **Collect All** control. It keeps the raw OCR text and attaches the recovered fraction separately. A three-digit number alone cannot trigger a claim.

In the next local run, Orbit opened Events from the lobby and claimed that weekly reward. The visible count rose from **10 to 12**, the completed row disappeared, the button turned gray, and the event badge cleared. These observations verify that claim only. Orbit also groups consecutive OCR readings of the same receipt when item text wraps differently. A later claim can still produce a separate record.

### Resource download rewards

Versions `0.2.15-dev.75` and `0.2.15-dev.76` track red badges on outer event categories and mixed single-line and multiline sidebars. Orbit checks the current game frame again before choosing a reward. A red dot can also indicate an exchange, a tutorial, or a future event.

On a resource update page, the download milestones can be ready while a separate login reward still requires a future update. Orbit looks for the two resource headings, a complete progress bar, increasing percentages, and a red marker on each item. It checks the same marked icon on a fresh frame and attempts each tier at most once per run. It skips purchase and exchange prompts.

On the live phone, Orbit claimed all three marked art resource tiers at **30%, 60%, and 100%**. The game showed three receipts and a check mark on every tile. The rewards included nine Magic Dust after automatic emblem conversion, a V.E.N.O.M. Komodo trial, and Lucky Tickets. The S42 exchange remained available with 31 fragments. No fragments were spent.

### Upper lobby banner and Daily Surprise

In `0.2.15-dev.77`, the daily run checks the two stacked banners above the lobby shop. A red badge on the upper card can open its event. On the collection page, Orbit locates the **Daily Surprise** chest between **Total Rewards** and **Premium Supply**. The chest needs its own badge. Orbit checks both targets again on a fresh screen, skips nearby prices, and attempts each target only once per run. The existing reward receipt check still determines whether a claim succeeded.

The phone showed both badges clear after the manual claim on 12 December. A local replay with simulated badges selected the upper card and the chest and rejected stale targets. A new live claim with both badges present remains unverified.

## Permissions and providers

**Default Access** runs routine actions within scope. **Human-in-the-loop** lets the user review planned actions and change a proposed Settings destination. **Full Access** skips optional confirmations for the current session. Ending the session or losing the Android service connection resets access.

General cloud tasks require an app selection and consent for the chosen provider. Groq and xAI use separate credentials and consent settings. From Orbit's settings, select a provider, list the models available to your account, and test the connection. The connection test consumes one model request. Supported local Settings and reward workflows run without a model.

The Accessibility service can observe and interact with the selected app during a task. End the task with **Stop**. Screen capture uses Android Accessibility and excludes supported sensitive fields. App content drawn on a custom canvas may contain information the Accessibility tree cannot identify. Use the Android Storage Access Framework picker to grant access to a specific folder when running file workflows. [Permission details](docs/AGENT_PERMISSIONS.md), [security design](docs/SECURITY.md).

### Local MCP

Open the MCP session from Orbit's tools screen and authorize it. The session exposes `http://127.0.0.1:8766/mcp` on the phone. The client sends an `Authorization: Bearer TOKEN` header with the session token. Close the session to invalidate the token. The adapter implements Streamable HTTP requests for initialization, ping, tool discovery, and tool calls. Use `tools/list` to obtain the current schemas. [Architecture](docs/ARCHITECTURE.md).

## Development and evaluation

The [local task study](docs/LOCAL_TASK_RESEARCH_2026-12-12.md) compares 34 Turkish phone requests across two builds, explains the Chrome and Settings results, and outlines the next implementation steps. The [command matrix](docs/local-task-replay-2026-12-12.csv) separates device results from an offline routing experiment.

The app package is `com.universal.agent`. The debug APK is signed with a development key. Run this from the repository root to build it and verify the JVM tests and lint.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Run `connectedDebugAndroidTest` on a dedicated emulator because device tests change Accessibility settings. The Netlify-compatible site can be previewed by serving the `site` directory.

- [Architecture](docs/ARCHITECTURE.md), [implementation status](docs/PROGRESS.md), and [roadmap](docs/ROADMAP.md)
- [Benchmarks and device coverage](docs/BENCHMARK_RESULTS.md), [local perception experiment](docs/LOCAL_PERCEPTION.md), and [pilot plan](docs/PILOT_PLAN.md)
- [Reward demonstrations](docs/REWARD_MANUAL_DEMONSTRATION_OCT30.md), [earlier live coverage](REWARD_COVERAGE_LIVE_OCT29.md), [earlier live tests](REWARD_LIVE_DEV41.md), and [test history](TEST_RESULTS.md)

Contributions should include the task scope, expected observable result, and a reproducible test. Use original or owner-authorized fixtures. Orbit-owned code and documentation are licensed under the [MIT License](LICENSE). Third-party components and assets retain their own terms. Orbit’s routine and replay design was informed by a [sketch by Emanuele Di Luzio](docs/ROUTINE_SKETCH_REVIEW.md), who granted permission to adapt the code and tests under MIT. The original archive and source files are not included. See [routine authoring and replay](docs/ROUTINE_AUTHORING.md).

<details>
<summary>Earlier development history</summary>

- **dev.49** ranked a small set of human-verified demonstrations against the current screen, kept event names and old coordinates out of navigation, and tightened zero-badge verification. [Demonstration report](docs/REWARD_MANUAL_DEMONSTRATION_OCT30.md)
- **dev.46** tightened task-entry guards after a live test entered a ticket-consuming mini-game. A later read-only device check confirmed the risky target was blocked before a tap. Local invitation handling and navigation could continue while waiting for provider rate limits. [Device report](REWARD_COVERAGE_LIVE_OCT29.md)
- **dev.43–45** added detected match invitation dismissal, an explicitly authorized preset reply path, and safeguards around task-panel and overview assessment. [Invitation report](MATCH_INVITE_DEV43.md), [device report](REWARD_COVERAGE_LIVE_OCT29.md)
- **dev.38–42** added the observed event catalog, smaller structured model requests, local visual reads for gray and gold buttons, and independent task-panel dismissal verification. [Exploration](REWARD_EXPLORATION_DEV38.md), [decision budget](REWARD_SPEED_DEV40.md), [live tests](REWARD_LIVE_DEV41.md), [panel verification](REWARD_PANEL_DEV42.md)
- **dev.3–4** bound visually identified controls to current OCR labels, recognized the exact cancel control on exit prompts, and kept ambiguous close icons and paid controls out of the reward path. [Test history](TEST_RESULTS.md)
- **0.2.15** introduced reward-scoped commands, closer inspection of navigation controls, and receipt recording. Earlier single-command MLBB acceptance tests reported incomplete coverage. [Test history](TEST_RESULTS.md)
- **0.2.13–0.2.14** added top-up and checkout guards, separated receiving gifts from sending them, and added encrypted backup keys for optional cloud workflows. [Test history](TEST_RESULTS.md)
- **0.2.11–0.2.12** tracked discovered sections, rejected premature completion, and moved unambiguous task claims and receipt dismissal on-device. [Discovery report](REWARD_DISCOVERY_DEV12.md)
- **0.2.8–0.2.10** used fresh local OCR for close inspection and improved cloud rate-limit handling. A targeted physical-device test verified a three-ticket milestone claim. [Test history](TEST_RESULTS.md)
- **0.2.5–0.2.7** introduced the Orbit interface, on-device OCR for custom app canvases, shorter cloud requests, and checks for ineffective actions. [Development plan](DEVELOPMENT_PLAN.md), [test history](TEST_RESULTS.md)
- **0.2.0–0.2.3** separated Groq and xAI settings and consent, improved Accessibility connection diagnostics, and verified stale targets before acting. [Start button report](START_BUTTON_FIX.md), [test history](TEST_RESULTS.md)

</details>
