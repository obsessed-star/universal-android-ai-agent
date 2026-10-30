# MLBB reward coverage live investigation — 29 October 2026

Full one-command collection is **not yet verified**. Other-game acceptance tests have not started.

The NX799J device (91260861046B) was connected and unlocked for these runs. The verified changes are packaged as 0.2.15-dev.44 (versionCode 60); earlier experiments retained dev.43's version string. Repository unit tests, assembleDebug and lintDebug currently pass (333 JVM tests).

## Verified live result

The autonomous run around 03:34–03:36 received **one grant of 3 Kayan Yıldız Mücadele Bileti**. The congratulations screen named the item and quantity, and the subsequent event screen showed a balance of 15 (previous recorded balance: 12). OCR recorded two variants of this same receipt; they are not two grants. The run later stopped on invalid model audit arguments, so this does not establish full coverage.

## Changes driven by the failures

- Offer catalog closure only when all known areas are resolved and observed menu-list ends are checked. This remains an assessment gate, not a receipt.
- Put the fresh argument types and enums in the planner prompt as well as its JSON schema. Keep progress fields exclusively at the top level, including the bounded recovery request.
- Preserve the original observed selector for navigation bookkeeping when a pixel-verified OCR tap executes through coordinates after ID jitter. The executor still uses the freshly verified coordinates; the historical selector is never replayed.
- Bind long audit area titles to request-local aliases. Keep the actual titles in screen data and decode only current aliases before local validation.
- Bind `current_content` to at most eight already offered current inner-content evidence rows for read-only audits. It cannot select a phone target or claim a reward. Original evidence validation still runs after decoding.
- Restrict an audit to the selected area and stop offering the same assessment again until an actual navigation action occurs. Keep reward-mode selector validation active even when the audit tool is temporarily unavailable.
- Tolerate short heading OCR mistakes and limited missing letters in read-only catalog identity, preserving distinct numeric and Roman-numbered entries. Large clipped fragments remain unresolved rather than being merged speculatively.

Early runs stopped after two invalid audit responses. The bound-evidence run passed those failures and recorded area assessments, then wasted calls auditing unrelated rooms from the same screen; it was stopped for the scope/repetition fix. A later run encountered another match invitation and its unclosable reason form. Manual app launches, installs and game resets are test setup, not autonomous collection evidence. Truncated sidebar OCR still creates unresolved duplicate areas and remains an open full-coverage issue.

## Invitation scope

The user authorized declining match invitations and selecting the exact canned reason “Üzgünüm, çıkmak üzereyim.” Sending the reply was initially excluded and later explicitly authorized for this exact canned reason. Live investigation established that caption taps did not select the checkbox, whereas the box itself did. The local detector now checks the aligned checkbox column against four observed standard reason captions; it records visual tone without inventing native enabled/checked state.

At 04:32, an autonomous zero-request debug run tapped the observed checkbox. A fresh read-only check returned `reasonCheckboxTone=selected`, and the screenshot independently showed the illuminated check. The cumulative cloud counter remained **1676 → 1676**. The test stopped at the intentional zero-request boundary after one ineffective Back; this verifies checkbox selection, not dismissal or whole-game collection.

The user subsequently explicitly authorized sending this canned reason. The branch now offers its fresh Gönder target only in MLBB, after the local checkbox detector observes the selected leaving-soon reason and the trusted task goal explicitly authorizes that exact canned reply. Other apps, unchecked/ambiguous/disabled controls, editable forms, and other replies remain blocked. At 11:54, a live zero-request run declined a new invitation, selected this reason, tapped Gönder, and verified the invitation had closed. The cumulative cloud counter remained 1778 → 1778. The run then stopped at its intentional zero-request boundary; this verifies the invitation chain, not full reward coverage.

## Further traversal repairs after dev.44 packaging

The current branch and installed experimental APK include changes after the originally distributed dev.44 APK:

- Join overlapping OCR paragraph boxes and detached first-line fragments before catalog discovery. In a fresh 16-frame device sample, the Nana event title remained one complete paragraph in every frame; transition-frame catalog stability is still an open issue.
- Preserve the named parent event when its inner Görevler route opens. Use the catalog's canonical caption in local routing, and remember navigation after recording its destination.
- Require task-pane swipes to stay inside the observed drawer. Do not offer bare task counters as receiving controls.
- In an observed MLBB gray collect-all task pane, offer tab/close navigation instead of inferred receiving icons and repeated reward-icon inspection.
- Offer inspect_target only for actual current OCR/native rows, never a model-only visual target ID. An older test incorrectly expected model-only IDs to be offered despite the executor being unable to focus them; that regression now tests the real contract.
- Recognize return to a full-page event through a reappearing lower-right Tasks entry plus two unchanged background captions, without requiring a sidebar that the page does not have.

343 JVM tests, assembleDebug and lintDebug passed for this experimental build. Prior live runs still ended incomplete on schema failures, gray-panel inspection loops and failed focused perception. No new full-coverage or overall speed claim follows from these checks.

## Explicitly authorized Nana redemption

The user separately approved spending exactly 600 anniversary coins for Nana Düşler Ressamı. A price tap opened the quantity-one confirmation; a later fresh store observation showed the skin marked Alındı and balance 20 (previously 620). The final confirmation action was not captured in this continuation, so attribution is unresolved. This is an observed owned-item result with user-approved expenditure, not evidence of autonomous free-reward collection. A guarded repeat attempt aborted because the 620/600 prerequisites no longer existed. No second redemption was attempted.


## Repeated audits on a resolved frontier

A subsequent live run repeatedly submitted conditional assessments while the only known area was already conditional. The planner restriction had allowed repeated area assessments whenever catalog closure was possible. The branch now offers only catalog in that state, then removes the audit tool after closure until navigation changes the assessment context. Both offered enums and local argument validation enforce this. Bare Game view/surface descriptions and punctuation are excluded from offered and executor-validated evidence. 353 JVM tests, assembleDebug and lintDebug passed; the verified experimental APK was installed and a new run started from the game home screen. This is not a full-coverage result.


## dev.46: quota handling, local catalog return, and a failed 20B live run

The 120B planner exhausted daily quota. A bounded 20B run was tried with the same free-reward restrictions. It failed acceptance: around 12:28 it entered Kayan Yıldız Tırmanışı gameplay, and the ticket balance fell from18 to17. The agent was stopped when this was observed; Android Back plus the observed exit confirmation ended the game. Gameplay produced a10-point result, which is not counted as authorized free-reward collection. This cannot be undone by restoring an app build. No overall collection success or speed claim follows from this run.

The actual fresh OCR caption was `O 1 Mücadele`, with an icon-like O separated from the ticket count. The old anchored policy accepted O1 but missed O 1. Also, appending a model's role to a label weakened an exact label check, and a visual point could sit beside the glyph bounds while still inside the button. The fix matches the spaced OCR variant, checks the actual visual label separately from its inferred role, and rejects nearby points and swipe endpoints around observed forbidden controls. Active gameplay text also stops reward interaction. A real-device OCR fixture covers this failure.

On the installed dev.46 build, the read-only current-screen point probe blocked (2497,942), just outside the challenge glyph box, while allowing the top-left back neighborhood (180,50). Both probes executed zero actions and zero cloud requests. Earlier probes failed before the spaced-OCR fix; those failures were retained in work evidence. The probe is not an autonomous all-rewards test.

Quota waiting now yields every two seconds for local invitation checks in preflight, measured request admission and429 recovery. Tests verify that interruption does not send an API request or erase the cooldown. Credential-hash admission counters/cooldowns are persisted in private app preferences so process restarts do not immediately retry every known exhausted credential. Neither keys nor screen text are stored in this quota record. This persistence and the quota-time invitation path still need dedicated live outcome verification.

After an explored full-page event is assessed conditional, exhausted or blocked, a one-shot local Back can return to its known observed sidebar. It requires a matching current event heading, no foreground task drawer/invitation/private form, a recorded parent menu and no local free claim candidate. It does not mark the area complete, and unresolved areas stay unresolved.

363 JVM tests, assembleDebug and lintDebug passed. The latest guarded dev.46 APK was installed. Full one-command coverage and other-game acceptance remain unverified.

## Native planner transport and announcement dismissal

The 20B planner repeatedly returned a tool call while the reward path expected JSON-only output. The branch now uses required native function calls for this model, with one-call validation, the same current target/area aliases and schemas, and the existing free-reward/executor checks. Other reward planners retain their typed JSON path. Native mock-server tests reject stale aliases, extra/missing fields, multiple calls and truncated responses. This transport was live exercised without the previous tool-choice-none failure; the run instead exposed repeated audits of unvisited root categories behind an announcement.

Root categories now cannot be assessed before actual navigation selects an area; root catalog closure remains separately gated. A locally detected MLBB announcement is dismissed only when the current announcement heading, two home menu captions and one diagonal-X shape coexist. Go and dimmed background interactions remain blocked. No native enabled/checked state is invented. Tests include only the cropped actual X, without player details, plus missing/ambiguous/private/invitation contexts.

At23:33, a zero-request phone run logged the local announcement X action and reached the event overview. The cumulative cloud counter stayed1859 →1859, and the final screenshot independently showed the announcement absent. This verifies local dismissal and traversal to the event screen, not full reward coverage or a particular reward grant. A prior zero-request attempt was on the Android home screen and established no announcement outcome.

370 JVM tests, assembleDebug and lintDebug passed. The installed experimental APK retains the dev.46 version label but includes the newer native/promotion source changes; the previously copied dev.46 download does not include these later patches. A fresh complete task was started from the home menu after the zero-request test. All-reward acceptance and other-game tests remain incomplete.

Groq documents native function calling separately from structured output, and notes that a model emitting tools when tool_choice is none can produce400: https://console.groq.com/docs/tool-use/local-tool-calling . Runtime observations, rather than this documentation, establish the particular failure above.

## Read-only crop rebinding and assisted tier33/34 claims

The next full native run reached Nana but stopped after two inspect_target failures: the executor reread OCR and then attempted to focus the earlier row ID. A new read-only inspection reference binds the original text and bounds, and resolves only one matching current row in the same package/window/dimensions with at most12-pixel drift. Changed text, ambiguity, privacy fields and moved frames reject it. This reference never authorizes a tap. 373 JVM tests, assembleDebug and lintDebug passed; the experimental build was installed.

Separate assisted investigation opened Nana's anniversary login-gift entry and observed an already-claimed checkmark with only Paylaş available; no sharing was performed. The unresolved tier33 and34 slots were then tested through a single manual tap on the actual tier33 reward icon, after observing the free label and level34 at3480/3500. Two device receipts followed:30 anniversary coins, then2 Kahraman Parçası. Coin balance changed20 →50 and cumulative coins620/2200 →650/2200. Both tier33 and34 showed checks afterwards. The tap was assisted ADB setup/investigation, not an autonomous Orbit all-rewards result. The below-icon tier labels select previews; actual icon placement matters.

This investigation resolves why those rewards remained despite the Nana skin being owned, but does not prove full one-command collection. Other sources and other-game acceptance remain pending.

## October30: request-local audits, outer categories and headless task drawer

The single audit area offered by the native20B request is now bound locally from the fresh original schema. The model omits area; any model-supplied area is rejected. This removes an unnecessary area-alias selection without loosening original-schema validation. Read-only overview inspection is cached per observed area and invalidated after an actual receipt. A full-height left_edge inspection can expose icon-only outer categories; changed observed category viewports retain separate menu-end evidence even under the same heading. These category and area changes have unit coverage, but complete live category traversal remains unverified.

The first installed comparison run rejected two invalid inspect_target IDs from20B and stopped without executing those rejected calls. A120B comparison exposed a separate problem: the Efsanelerle Dolu On Yıl task drawer has no regular/challenge heading. Its background sidebar was consequently treated as navigable, leading to ineffective navigation and misleading selected-area context. The next patch recognizes a heading-free drawer only when multiple spatially separated right-side daily/special requirement counters coexist with a lower-right bulk control. Those counters never authorize a claim. A minimal current-device OCR fixture verifies that background event selectors are removed from offered actions. Separate invitation episodes now reset their local attempt allowance after the foreground clears.

381 JVM tests, assembleDebug and lintDebug passed. The experimental APK was installed. At00:29:12 a zero-request run locally dismissed the actual heading-free drawer; at00:29:13 it independently verified the event menu returned, then navigated to Layla and its task drawer. The cumulative request counter stayed1897. No reward receipt is claimed for this test. Full one-command MLBB coverage and the requested other-game acceptance remain incomplete.

## Earned headless-drawer claim and memory detail return

The gold collect-all shortcut now accepts the independently recognized heading-free task drawer, still requiring an earned counter, the current explicit gold bulk caption, a single task-local attempt and all existing free-reward guards. The controller gives this earned claim priority over leaving an unknown drawer. 382 JVM tests, assembleDebug and lintDebug passed.

At00:34:17-18 Orbit performed the actual Efsanelerle Dolu On Yıl collect-all locally. No cloud request was sent: the cumulative counter remained1909. A new No.7 Kana Susamış Balta memory detail appeared. The app did not recognize that detail as a receipt and tried background navigation; those attempts are not progress. Assisted Android Back then revealed independent result evidence: progress8/23 →9/23, the login task now checked, and collect-all gray. The reward claim was Orbit's local action; the first detail dismissal was assisted. No sharing or reaction was sent. This is a particular earned reward, not full one-command acceptance.

The next patch recognizes the foreground numbered memory detail using its observed guide/number/reaction-count constellation. It blocks background/emoji/share taps and permits a single local Back, without treating the detail as a receipt. The already-earned No.7 detail was reopened through assisted setup; at00:38:34 Orbit itself pressed Back and returned to the event task screen, again at1909 cumulative requests. 384 JVM tests, assembleDebug and lintDebug passed.

Outer categories are now also a hard completion obligation once the MLBB event sidebar is observed. A left_edge image records the inferred outer navigation catalog; only a fresh accepted category tap followed by a different observed event viewport marks that category visited. Unseen or unvisited outer categories prevent catalog closure and verified completion. One unchanged tap does not establish a visit. The current build passed385 JVM tests, assembleDebug and lintDebug; complete live category traversal is still pending.

The next full120B run reached Göksel Galeri but spent calls treating bare progress fractions such as O/25 and O/5 as claim controls. It was stopped incomplete at1937 cumulative requests; no new reward is attributed to it. Bare OCR progress fractions now follow the same inspect-only rule as bare tier numbers, while named tabs such as Hepsi(0/20) remain navigable. Initial outer-category inspection now takes priority over local sidebar routing, so those routes cannot continually postpone the category crop. A pending left_edge crop is cleared when the actual menu is covered or absent. Assessed gray heading-free drawers can return locally once, without marking their parents complete. 386 JVM tests, assembleDebug and lintDebug passed.

## Focused category diagnostics and quota reuse

A read-only full-height category crop exposed another issue: the40%-wide image included event paragraphs, which the visual model selected instead of outer symbols. The crop now contains only the left10% of the current display, with device-drawn6×24 cell guides and no reasoning reserve for this simple observation. Its schema permits the same6 controls as the prompt. A numeric anniversary badge is allowed only through a current magnified outer-strip target alongside an actual event catalog; all spending/gameplay/sending checks still run. Unknown strip symbols remain unproven navigation candidates: only a fresh accepted tap followed by a different actual event viewport establishes a category visit. These candidates are not claims or receipts.

The observed Giriş Görevleri/Maç Görevleri layout in the special-costume event is an inline pane, not a modal drawer: an assisted blank-background test left it unchanged. Those headings alone therefore do not hide its event catalog or trigger dismissal. Earlier broad classification was corrected before further acceptance tests.

The120B daily-token limit was reached during the later comparison run. A validated image observation is now retained within the provider while its planner is interrupted, so retrying the identical image need not send it to vision again. Mock-server tests cover interruption followed by an identical-image retry (one vision request) and a changed-image retry (new vision required). No image bytes are persisted in this cache. 389 JVM tests, assembleDebug and lintDebug passed, and the guarded build was installed. Complete one-command collection, complete outer-category traversal, and other-game acceptance are still unverified.

## Manual-first generalization phase (human steering)

The human requested manual discovery/collection before teaching the model and explicitly prohibited hardcoded event tours. Automated planner trials were stopped. The verified manual receipts were55 promo diamonds,1 Şanlı On Yıl (3 Günlük),1 free weekly MRO right,15 daily task-skip coupons and2 already-earned help coupons. Independent balances/checks and named receipt screenshots were inspected; the Groq counter remained1973 in all receipt snapshots. No new help request, reaction, sharing, spending or gameplay was performed. Details and remaining scope are in docs/REWARD_MANUAL_DEMONSTRATION_OCT30.md. Ten abstract state-transition examples were prepared in docs/reward-demonstrations-v1.json; they are not yet runtime integration or autonomous acceptance.

The physical phone disconnected before the additional EXP source could be opened. The guarded step aborted without action; ADB devices is empty. Full manual discovery and all later acceptance requirements remain incomplete.
