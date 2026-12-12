# Orbit dev.81 phone task study

On 13 December 2026 we entered all 34 [original Turkish commands](local-task-replay-2026-12-12.csv) through Orbit on a physical NX799J running Android 16. Orbit verified **23 of 34** outcomes. A separate check observed one additional destination on a retry. The [command-level results](phone-tasks-2026-12-13.csv) include the first valid UI attempt and separate columns for three constrained agent runs.

| Outcome | Count | Command IDs |
|---|---:|---|
| Verified by Orbit with matching device or output evidence | 23 | 1–9, 11–13, 15–22, 26–28 |
| Destination observed on retry, reported as failure by Orbit | 1 | 24 |
| Stopped for a user decision, setup or private data | 6 | 29–34 |
| Requested outcome unverified | 4 | 10, 14, 23, 25 |

### What worked

- The phone opened the requested settings pages, reported Wi-Fi state and available storage, returned home, and opened alarms, camera, photos and contacts. Opening an app was sufficient only for commands that requested a launch.
- A confirmed one-step font increase changed the Android font scale. The test restored the original scale of 1.0. Brightness and the muted ringer level were unchanged at the end.
- Chrome opened, created a tab, found one instance of **randevu**, scrolled down and returned to the previous page. Those five of eight browser tasks were verified by Orbit. On a retry of command 24, the address bar showed the MHRS domain and the page exposed the appointment control. Orbit still reported failure. The municipal search query was visible on retries, but the test could not confirm a results page.

### What remains

| ID | Stopping point |
|---|---|
| 10 | A scoped Settings run reached a quota message. Brightness did not change. |
| 14 | The text planner returned no usable screenshot action. Its action list lacks a screenshot operation. |
| 25 | The agent finished without evidence that the test page text was enlarged. |
| 29 | Testing stopped at app approval to keep personal photos private. No photo was shared. |
| 30 | Standard WhatsApp opened at setup. No terms were accepted and no call was made. |
| 31–32 | Chrome reached the official MHRS and e-Nabız addresses. The test did not sign in, book an appointment or read records. |
| 33 | Orbit opened Sound settings and preserved the muted mode. The phone did not ring louder. |
| 34 | The active keyboard had no separate launcher entry. A scoped Settings test stopped at a control outside the test's approved actions. |

### Method and limits

The installed app was [71ddb6a](https://github.com/obsessed-star/universal-android-ai-agent/commit/71ddb6a829ab6f8cfeb5c956093666b2bd57d0fb). Temporary Android instrumentation entered commands, observed app reports and checked selected device state, output labels and browser controls. UI duration covers the controller run only. Rows with WAIT_SCOPE had no controller run at that stage. A harness setup failure before submitting a command was discarded and repeated. The aggregate excludes retries and counts each original ID once.

For IDs 25–28, the test served the [static fixture](../scripts/test-pages/start.html) on loopback over ADB reverse, followed the link to [the second page](../scripts/test-pages/randevu.html) and reset that state for each command. This supplied known search text, scroll distance and browser history. On IDs 23 and 24, repeat checks inspected the address bar and public page markers. The public MHRS homepage in 24 is separate from the appointment workflow in 31.

For 10, 25, 29 and 34, the UI required a target app. For 10, 25 and 34, additional runs used Orbit's controller with the real Groq provider and an instrumented privacy filter. The filter passed the test command, selected public UI labels, control geometry and relevant brightness state. It removed screenshots, private text and prior interaction history. The test limited model requests and allowed only reviewed controls. These constrained results do not establish unrestricted agent performance. The text planner made one request for 14 and the scoped checks made five requests in total. No gallery, contacts or health records were sent to Groq.

One phone was evaluated. No older adults took part in this test. The [earlier study](LOCAL_TASK_RESEARCH_2026-12-12.md) verified 7 of 34 in dev.78. The command list is unchanged, but the current build uses automatic routing and controlled browser content for four requests. The counts are descriptive.
