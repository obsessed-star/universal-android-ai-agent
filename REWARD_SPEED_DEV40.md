# Orbit dev.40 — smaller decisions and a complete reward frontier

27 October 2026. Groq remains the provider. No live cloud calls were made for this patch after the user disconnected the phone.

The previous reward loop repeatedly sent broad instructions and a strict union of unrelated nullable action fields. It also treated identically named task panels in different events/tabs as the same attempted claim, could consume an attempt before a stale proposal had executed, and could close catalog discovery without scrolling observed menu lists to their ends.

## Changes

- Reward instructions are 2,895 characters instead of 6,362 (54.5% less). The fixture's schema property block is 490 instead of 1,141 characters (57.1% less). These are deterministic character comparisons, **not measured live token/cost or latency percentages**.
- The strict reward response has four fields: decision, arguments encoded as a JSON object string, task_step and remaining_steps. Only the selected action's arguments are generated. Fresh IDs, required fields, evidence enums, prohibited fields and truncated/invalid output are still checked locally before execution. Complete legacy recovery replies remain supported.
- Bundled OCR also reads local button colours and red menu badges from the same current bitmap. Gold/gray/purple and attention are separate pixel hints; native enabled/selected/checkable/checked/stateDescription are not fabricated or overwritten. Unknown colours still require perception. A red badge never authorizes a claim or spending.
- A gray bulk button is excluded before planning and rejected again before execution. Known local button colour avoids a redundant full cloud screenshot on a stable task screen. No-effect actions and unclear scenes still request perception.
- Explicit task-tab navigation, pending menu navigation and bounded menu scrolling run locally when they can use the observed screen. Attention-marked pending entries are prioritized. Scope, disabled controls, current-screen checks and result verification still apply.
- Bulk-attempt identity includes the observed event and selected task tab. Rejected/stale proposals do not consume the only attempt; accepted ineffective taps cannot be repeated by OCR hash churn. Separate received-reward popups can still be acknowledged.
- Every observed menu group needs an unchanged viewport after a bounded scroll in its own pane before catalog discovery can close. New entries invalidate that end. Pending/blocked areas, unknown list ends and capacity overflow block success. A newly appearing badge reopens an audited area; an unexplained current badge cannot be marked exhausted. Paid/unmet/social requirements remain conditional, rather than being clicked to erase a dot.
- A newly observed receipt invalidates catalog closure and reopens the current previously audited event so unlocked tiers can be checked. System Home is no longer invalidated solely by animated artwork in the same app/window.

## Validation and limits

302 JVM tests, assembleDebug and lintDebug passed. Tests include real, cropped MLBB gold/gray buttons and red-marked menu pixels, schema rejection, cross-event/tab claim identity, accepted-versus-rejected attempts, menu-pane/end checks, red-badge reopening and preserved native state. Pixel fixtures are under app/src/test/resources/reward-pixels; they contain menu and button regions from this authorized device session, not a fabricated successful run.

APK: 0.2.15-dev.40, versionCode 56. **Historical build note: dev.40 was subsequently installed and live-tested; the run stopped on invalid model choices. See REWARD_LIVE_DEV41.md for the follow-up.** Live timing, actual provider token savings, all-rewards acceptance and other themes/games remain unverified. Colour hints are conservative and theme-dependent. Unlabelled category icons, unknown button themes and game modals can still need model perception; Groq output/server failures can still stop an incomplete run. No promise that every red dot can disappear: paid offers, unfulfilled matches, sharing and promotional content are outside the authorized free-claim scope.

## Actual claims before disconnection

The chat assistant collected these through freshly inspected device UI with ADB assistance, **not an autonomous dev.40 run**: 60 Cosmic Cores; 15 Task Skip Coupons; 1 Aspirants Ticket; 15 Promo Diamonds (balance 55 to 70); 120 Carnival Battle Pass EXP (3120 to 3240, level 31 to 32); 80 Flower Bracelets in two separate 40-item receipts; and reachable free battle-pass tiers including 2 Lucky Tickets, one 1-day Double EXP Card and the 10th Anniversary Spawn Effect. Login/automatic reward popups also displayed 5 Magic Dust, 1 Hero Fragment and a Castle Baron trial. The free pass currency counter rose from 550 to 620. A daily Decade memory claim raised progress from 7/23 to 8/23.

Duplicate screenshots of the same receipt are not additional claims. Payment, exchanges, ticket consumption, matches and sharing were not executed. The remaining game was not declared fully cleared.
