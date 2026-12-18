# Orbit live test • MLBB free rewards

**12 December 2026 · Physical Android device · Local mode**

The account owner confirmed that all free rewards available to them that day had been collected. Orbit handled the task panels and the resource milestones. The last reward required a manual visit to the upper lobby banner.

## What changed on the account

| Area | Observed result |
| --- | --- |
| Daily shop | The game awarded and automatically used a one-day Jade Path trial. |
| Login tasks | The milestone counter rose from 180 to 190. The separate two-day Friend Token task showed a check mark. |
| Team event | Adventure Points increased from 1 to 2. |
| Weekly elimination effect task | The event counter rose from 10 to 12. The completed row disappeared, **Collect All** turned gray, and the badge cleared. |
| Season 42 | A receipt confirmed four Star Protection Card fragments. The balance rose from 27 to 31. |
| Update preview | Orbit collected the 30%, 60%, and 100% art resource milestones. Three receipts showed nine Magic Dust after emblem conversion, a V.E.N.O.M. Komodo trial, and Lucky Tickets. All three tiles showed check marks. |
| Upper lobby banner | Opening **Daily Surprise** manually awarded a Chou trial card. The game converted it to 30 Battle Points. The banner badge cleared on return to the lobby. |

## Why a red dot remained

The Season 42 event shop offered a card for 15 fragments and a chest for one fragment. The account owner chose to keep all 31 fragments. The exchange reminder remained visible. No diamonds, real money, or event fragments were spent.

## How Orbit handled the missed rewards

- OCR read three consecutive progress labels as `212`, `2/3`, and `214`. Orbit recovered the completed fraction only after checking the neighboring tiers, active task tab, marked gift icon, and gold **Collect All** button.
- The update page showed a future login condition beside a separate, completed resource track. Orbit checked the filled bar and each marked icon on a fresh frame before tapping. It did not tap the percentage text.
- Repeated readings of the same open receipt are grouped to limit duplicate evidence.

## Verification and limits

| Development build | Verified steps | Model API requests | Recorded run result |
| --- | ---: | ---: | --- |
| 0.2.15-dev.73 | 5 | 0 | Partial |
| 0.2.15-dev.74 | 1 | 0 | Partial |
| 0.2.15-dev.76 | 3 | 0 | Stopped after the three resource receipts to inspect the lobby banner |

The final debug build, lint, and 462 JVM tests passed. The step counts describe actions that Orbit verified. They are not item totals.

The completion finding covers this account and date. An unattended end-to-end run remains unverified. The next acceptance test should start in the lobby, discover the marked banner, collect its free daily item, verify the receipt, and return without touching either paid draw.
