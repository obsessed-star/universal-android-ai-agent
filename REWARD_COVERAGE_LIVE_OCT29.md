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

