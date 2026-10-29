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

The user authorized declining match invitations and selecting the exact canned reason “Üzgünüm, çıkmak üzereyim.” Sending the reply is not part of this implementation. Live investigation established that caption taps did not select the checkbox, whereas the box itself did. The local detector now checks the aligned checkbox column against four observed standard reason captions; it records visual tone without inventing native enabled/checked state.

At 04:32, an autonomous zero-request debug run tapped the observed checkbox. A fresh read-only check returned `reasonCheckboxTone=selected`, and the screenshot independently showed the illuminated check. The cumulative cloud counter remained **1676 → 1676**. The test stopped at the intentional zero-request boundary after one ineffective Back; this verifies checkbox selection, not dismissal or whole-game collection. Sending the canned reason requires the pending explicit user authorization. No canned reply was sent.
