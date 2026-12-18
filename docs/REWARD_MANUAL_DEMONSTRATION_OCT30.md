# Manual reward demonstrations, October30

The user requested a change of method: manually discover and collect the current earned rewards first, then teach the agent generalized behavior. They explicitly rejected hardcoded event tours. Automated Groq task trials were stopped. The manual phase used fresh on-device OCR and screenshots; its cumulative Groq counter remained1973 throughout the verified receipt snapshots.

## Verified manual outcomes

| Receiving outcome | Independent result evidence | Local evidence labels |
| --- | --- | --- |
|55 promo diamonds | Event balance70→125; collected total55/825→110/825; completed tasks checked and bulk gray | `teach-carnival-claim`, `teach-carnival-daily-list-2` |
|1 Şanlı On Yıl (3 Günlük) | Explicit named receipt; earned milestone subsequently checked | `teach-legends-tier8-receipt`, `teach-legends-tier8-confirm` |
|1 weekly MRO challenge right | Explicit Alınan Ödüller receipt; free weekly offer became exhausted0/1 | `teach-mro-weekly-receipt`, `teach-mro-store-list-2` |
|15 task-skip coupons | Explicit quantity15 receipt; inventory45→60; daily card checked | `teach-daily-skip-coupons-receipt`, `teach-daily-skip-ack` |
|2 previously earned help coupons | Explicit quantity2 receipt; inventory60→62; completed row checked and claimed allowance0/30→2/30 | `teach-earned-help-receipt`, `teach-earned-help-ack` |

These are assisted demonstrations, not proof of autonomous single-command collection. The MRO ticket header stayed6; no6→7 change is claimed. No matches, ticket use, spending, reaction, sharing or new help-request message was performed. The help-reward guide was read first: its request symbol sends a message, whereas the distinct receiving symbol follows already completed help. Only the latter was used.

## Observations that affect the general algorithm

- Already checked task rows and a gray collect-all control must not be retried. Separate tabs, list ends and parent milestones still require coverage.
- An earned parent milestone remained after task collection. Receiving a task reward must reopen discovery of follow-up rewards.
- A paid requirement can be one branch of an OR condition whose free branch is already completed. Receiving that earned reward does not authorize the paid branch.
- A store can contain one explicitly free offer among priced items. Recheck its foreground confirmation and verify the receipt; never infer that a discount alone is free.
- Task tabs can be inline panes or modal drawers. A failed backdrop dismissal is evidence against assuming a modal drawer.
- Repeated grid rows can have identical allowance counters. The manual scanner was strengthened to require content-pixel stability as well as counters across two further swipes in the actual pane.
- A fresh catalog read exposed different titles and more entries below the first viewport. The anniversary sidebar was scanned to its actual end, revealing additional reward sources and overview links. A shared page heading is not a complete catalog.
- The in-game schedule still highlighted10/29 while the phone's local date was10/30. A newly observed login event showed0/x and a gray bulk control; eligibility must follow current app evidence rather than an assumed midnight reset.
- Reading an unread survey cleared its badge but produced no reward. Receiving mail tabs were empty; no survey submission, deletion or mail was sent.

Screenshots and full OCR recordings remain in the local chat workspace because some contain account and player details. This document references their evidence labels without publishing those details.

## Teaching artifact and remaining work

`reward-demonstrations-v1.json` contains fourteen event-independent state-transition examples. It contains no reusable device selectors, coordinates or event-name routing table. As of dev.47 it is packaged as a Java resource and connected to both native 20B and typed 120B reward decisions. Local retrieval selects at most two complete examples from current visible state, within 2600 characters, without copying screen text into system instructions. Fresh-action checks remain authoritative. Mock-provider tests cover both transports and renamed/reordered events; these checks do not establish autonomous live acceptance.

The phone disconnected before the additional battle-pass EXP source could be inspected. That attempted navigation did not execute. Full manual discovery remains incomplete: outer categories and remaining home reward roots still need inspection. Agent teaching, complete one-command MLBB acceptance, and the requested more complex tasks in other games remain pending. None of these are replaced by the five receipts above or the389 JVM tests that passed before the manual phase.

## Resumed session and attribution limits

After reconnection the game had reset its daily login state. The human later confirmed simultaneous phone input during this interval. These are observed account outcomes and shared manual demonstrations, not isolated Codex causation or autonomous Orbit acceptance. Some receipts disappeared or parent milestones became checked outside the logged taps. No runtime task was running; the cumulative Groq counter remained1973 in the saved diagnostics.

| Observed outcome | Evidence labels and limits |
| --- | --- |
| Layla progress960 to1000, plus later20 cosmic cores | `teach-r2-layla-daily-claim`, `teach-r2-cosmic20-receipt`; later parent total must be freshly rechecked |
| Four completed pre-download tiles checked | `teach-r2-predownload-art100-receipt`; named receipts include S.A.B.E.R. Avci trial,16 Magic Dust,2 Lucky Tickets; art60 item identity was not captured immediately |
| Weekly login receiving reward:3 Magic Dust | `teach-r2-weekly-login-receipt`; no content submission or vote |
| Four earned Battle Challenge chests:159 Magic Dust,4 Hero Fragments,one Olumsuz Kral trial | `teach-r2-battle-challenge-receipt`; both task lists scanned to stationary ends |
| Three free daily falling-star tickets, balance17 to20 | `teach-r2-falling-settled`; no ticketed challenge performed |
| Nana daily80EXP opened tier35;50 anniversary coins, wallet50 to100 | `teach-r2-nana-login80`, `teach-r2-nana-tier35-receipt`; prior600coin costume exchange not repeated |
| Daily15 task-skip coupons,62 to77 | `teach-r2-skip15-receipt`; no coupon-use action |
| Daily20 promo diamonds, collected110/825 to130/825 | `teach-r2-promo20-claim`; both alternative extra requirements now unmet |
| Special costume progress190 to220 and Gece Kuzgunu receipt | `teach-r2-special30-claim`, `teach-r2-special30-receipt`; parent became checked during shared control, not an isolated agent milestone claim |
| Main store free daily source | `teach-r2-store-daily-free`; duplicate trial automatically converted to4 battle points |
| Explicit free lucky-wheel allowance gave5 Magic Dust | `teach-r2-lucky-free-claim`, `teach-r2-lucky-free-ack`;22 tickets unchanged, next action costs a ticket and free cooldown is48h |
| Free membership privilege50 points | `teach-r3-perks-gift-inspect`; named quantity50 receipt; adjacent privilege items remained locked |

A further delayed automatically opened chest receipt showed Aydinlik ve Karanlik (1day). Its originating claim was not established, so it is not counted as another independent claim. Automatic opening by the game is distinct from choosing an inventory Use Now action.

The outer Daily and News categories were visited. Daily catalog exposed8 sources, including2 below the initial viewport; News exposed additional informational, survey, community-follow and Twitch entries. Their sidebar ends have local pixel/counter proofs. The extra battle-pass EXP source was finally inspected and explicitly requires spending battle points; no exchange was made. Star-member chance draws cost diamonds; weekly diamond pass is unsubscribed. Collection thresholds through22000 were checked, current25280 is below44000. These observations do not close the remaining roots.

The prediction login task showed1/1 and an Al control, but one tap produced no receipt, claimed-state change or wallet increase. Its200 points remain UNRESOLVED, not collected. Repeated match invitations were declined, selecting and sending only the human-authorized exit reason after checking its selected state.

At the final checkpoint the phone entered its charging screensaver, Android reported keyguard showing/inputRestricted, and Orbit's accessibility connection was absent. Live actions stopped; unlock was requested. Remaining work includes ordinary daily/activity/free-chest roots, complete news/overview follow-up coverage, unresolved prediction delivery, final root recheck, and later independent single-command acceptance. This was the earlier checkpoint; dev.47 subsequently connected the casebook to runtime. Complete autonomous coverage remains a separate live acceptance requirement.

## October31: separate actionable achievement source

The phone was reconnected and unlocked. Orbit's existing control accessibility service was restored through the Android settings UI; diagnostics confirmed enabled/connected and no running task. No new model request was initiated during this manual phase.

The home hourglass/card control opens Bang Bang Cards. All3 reward-preview tabs were inspected: progress19/45, zero further rewards today and an approximately8h cooldown. Its rules require matches to earn flip points; none was started. The fresh mail audit found informational report/esport notices with no reward attachment; receiving tabs were empty.

The main home Collection entry exposes actionable season achievement controls, whereas the previously inspected public profile view did not. Its upgrade navigation opens an earned-reward grid with6 current categories. This is evidence against treating matching page headings as equivalent coverage.

| Actual manual receipt | Quantity and follow-up |
| --- | --- |
| `oct31-season-slayer-claim` |40 Style Points; progress0 to40/120; grid end independently verified |
| `oct31-season-titan-claim` |120 Style Points; first parent threshold reached; grid end verified, parent milestone remains to inspect |
| `oct31-season-mage-claim` |470 Style Points plus20 bonus; explicit receipt; acknowledgement, grid end and parent rewards remain pending |

Total650 Style Points were received in these3 manual actions. This is not autonomous agent acceptance. The USB connection disappeared before the last receipt could be acknowledged; the guard aborted the next action. The other3 current categories remain uninspected. Fresh observation is required before resuming the open receipt.


## November 1 runtime integration (dev.47)

Reviewed examples now enter the actual reward provider request, selected locally from the latest screen only. Retrieval uses generic bilingual state terms, not event titles, package-specific routes or saved coordinates. Evidence filenames, archived target IDs and raw current text are excluded from teaching instructions. The shipped casebook is generated from this documentation source at build time. The model is guided with examples at inference time; its weights are not fine-tuned.

An explicit zero-red-badge goal now blocks verified completion while known attention areas remain, including conditional areas. Normal free-reward goals can still explain paid/unmet conditions without spending. Badge observations remain perception-dependent; this is not proof that every visual badge has been detected.

The first live run spent repeated perception calls on a membership announcement and quota waits, without a verified reward receipt. The current screenshot/OCR exposed a too-large caption-height threshold in announcement detection (about 5.4% of display height versus the previous 7% minimum). The threshold is now 2% to cover the subsequently observed smaller caption too, retaining the existing two dimmed-root captions, announcement wording, position, unique locally detected X and fresh-frame execution checks. A regression covers the smaller caption; no coordinates or announcement event title were added as a route.

Validation: 396 JVM tests, assembleDebug and lintDebug passed for dev.48. Distinct successive announcement headlines each allow one local close; OCR-near-identical headlines do not rearm it, with a maximum of eight distinct announcements per task. APK installation and packaged-casebook presence were verified. A fresh single-command run is in progress; no all-rewards or zero-badge success is asserted here.


Dev.48 passed 396 tests and was installed. The autonomous run reached the event catalog and Layla overview, but stopped after two read-only inspection binding errors; it did not verify all rewards. The receipt ledger for this run was empty, so accepted local collect actions are not counted as delivered rewards. Dev.49 adds OCR-tolerant read-only inspection binding with unchanged numeric tokens, same window/dimensions, 12-pixel bounds tolerance and uniqueness; executable tap matching stays unchanged. Numeric threshold tracks also retrieve the milestone lesson without using fixed thresholds. All 398 JVM tests, assembleDebug and lintDebug passed, and dev.49 installed successfully. USB disconnected before its fresh autonomous run could start. Full all-reward / zero-badge acceptance and other-game testing remain unverified.
