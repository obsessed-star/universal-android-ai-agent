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

`reward-demonstrations-v1.json` contains ten event-independent state-transition examples. It contains no reusable device selectors, coordinates or event-name routing table. It is preparation only and is not yet connected to the runtime. After manual discovery is complete, integration should select a small relevant example from current observed facts, preserve all fresh-action checks, and verify the behavior on renamed, reordered and unseen events. Including the entire casebook on every model call would work against the user's token-cost requirement.

The phone disconnected before the additional battle-pass EXP source could be inspected. That attempted navigation did not execute. Full manual discovery remains incomplete: outer categories and remaining home reward roots still need inspection. Agent teaching, complete one-command MLBB acceptance, and the requested more complex tasks in other games remain pending. None of these are replaced by the five receipts above or the389 JVM tests that passed before the manual phase.
