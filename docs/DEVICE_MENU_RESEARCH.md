# Finding Android settings on different phones

Orbit 0.2.15-dev.82, 13 December 2026

## Example on an Android 16 NX799J

A Turkish request to open notification settings led to a Groq web search. The proposed title differed from the phone's **Bildirim ve durum çubuğu** row. Orbit presented that exact local title for approval, opened it and checked the destination. The battery screen opened in a separate manufacturer app. Orbit checked the Android-resolved system package and heading there without operating any battery controls.

| Final phone run | Menu evidence | Groq requests | Outcome |
| --- | --- | ---: | --- |
| Bildirim ayarlarını aç | Search result, then a separately approved local title | 1 | Destination verified |
| Pil ayarlarını aç | Search result and matching Settings row | 1 | Manufacturer panel verified |
| Pil ayarlarını aç again | Previously verified menu, confirmed again | 0 | Same panel verified |

Earlier attempts included an unverifiable Groq response and a search that did not supply a usable path. For battery and notification settings, Orbit can offer a local title when the reply is unusable. It labels the fallback and asks before proceeding. Network and HTTP errors stop the attempt. A missing or ambiguous control can still require human help.

## Search and execution

1. Orbit handles a single supported request. Battery and notification menus start with a verified session path or a lookup. Other supported requests first try Android's local route. A missing menu can trigger research before any change. A refused action, a failed readback, a workflow or a multi-step plan cannot trigger a second attempt.
2. A lookup requires a configured Groq key, consent to cloud processing, quota acknowledgement and approval for this request. The prompt includes only the manufacturer, model, Android release, locale and a fixed setting name. It excludes the original command, screen content, installed apps, account names and device identifiers such as the serial number.
3. Orbit uses [Groq Browser Search](https://console.groq.com/docs/tool-use/built-in-tools/browser-search) with `openai/gpt-oss-20b`. It checks the provider's search trace and accepts at most four menu labels for the chosen topic. Text in web pages cannot instruct Orbit to run an action, open a supplied URL or tap a coordinate.
4. The user reviews the path. Orbit checks each item against a unique native Settings row and checks the live screen again before tapping. Switches, editable fields and OCR matches are excluded. A small set of battery and notification titles can be proposed separately if the first row differs. The final page must pass an independent heading check. Changes to supported controls require separate approval and readback.
5. Orbit keeps up to 12 successful paths in memory, keyed by access session, device profile and target. It rechecks a path on reuse. A failed attempt removes that entry. Ending the session makes the old paths unavailable.

The lookup recognizes Turkish and English menu families for Wi-Fi, Bluetooth, display, sound, accessibility, apps, storage, font size, brightness, keyboard, battery and notifications. A menu match alone does not authorize a change. For example, an unrecognized keyboard may reach a settings page without any change to key size.

## Follow-up checks on the phone

These were targeted reruns during dev.82 development. The [dev.81 study](PHONE_TASKS_2026-12-13.md) remains the full 34-request baseline. The table records the observed checks across iterations. The last installed build was used for the three menu requests above.

| Study ID | Check | Observed result |
| ---: | --- | --- |
| 10 | Manual brightness | Android reported 82 → 88. Restored and checked 82. A slider with unreliable range metadata required a local visual check. |
| 14 | Screenshot | Saved and checked an Orbit PNG of a test screen. Removed only the generated image. |
| 23 | Chrome search | Public search results appeared. A prefilled query alone no longer counts. |
| 24 | MHRS home page | Verified the Chrome domain and public page content without signing in. |
| 25 | Chrome zoom | Verified increased height of multiple matching text elements on the public MHRS page. Browser preferences stayed unchanged. |
| 29 | Last camera image | Stopped at confirmation to protect private media. Opening the photo remains unverified. |
| 34 | Gboard key lettering | Verified one increase and restored the original device-size setting. |

On an English Android 16 AOSP emulator, brightness used a separate system dialog. The value rose by 11 and was restored. Saving and removing the test screenshot also passed. The emulator checks did not use a Groq key.

The debug APK and Android test APK built successfully. All 523 JVM tests passed with no skips. Android lint reported zero errors and 44 warnings, including a suggestion to use the Kotlin bitmap indexing extension in the brightness check. The installed APK's SHA-256 matched the debug build. The temporary test package was removed.

The study does not establish support for every manufacturer, keyboard or web page. No private image was opened, no call was placed, no appointment was booked and no health record was read. The muted phone stayed muted.
