# Authoring daily reward routines

The built-in routine is schema 1, revision 3. It has 14 rules, four ordered interrupts and 12 rules using `next: "start"`. `start` is a set of eligible steps, not a forced tap sequence. A verified interrupt does not change the normal pending steps. See [the sketch review](ROUTINE_SKETCH_REVIEW.md) for the original design.

| Can change in an imported routine | Requires Kotlin and a rebuilt APK |
| --- | --- |
| Allowed headings, task entry variants and lobby order | New detectors, tools or supported games |
| `anyText`, `allText`, `noneText`, `start`, `next`, bounded attempts and brief waits | Recognition, action execution, proof of arrival and reward receipt |
| Order among already allowed interrupts | Purchase protection, package and authorization checks, permission changes |

- **Accepted:** Set the existing `bulk` rule’s `maxHits` to 12 instead of 48.
- **Rejected:** Set the same rule’s `verify` to `changed`. A changed frame is not reward evidence.
- **Rejected:** Set its `action` to `launch_app`. Imports cannot add new actions.
- Old schema 1 ROUTE/CATEGORY rules can retain `verify: "changed"`: Kotlin still requires the expected destination and rejects unrelated changes.
- Imports are limited to 64 KiB. Captions are case-folded, diacritics removed, and repeated whitespace collapsed. Keep a private JSON backup before importing and use the app’s restore-built-in control to revert. Do not edit or publish the only copy of a private trace.

## Replay

Run `gradlew.bat :app:replayOrbit "-PreplayDir=<private-folder>"` on Windows or use `./gradlew` on Linux/macOS. Replay uses recorded observations, not JPEG OCR, Android actions or live API calls. Never commit real JSONL/JPEG files.

Place a separate `manifest.json` beside approved recordings, keyed by opaque JSONL basename:

```json
{"schema":1,"runs":{"synthetic-01":{"type":"synthetic","sourceVersion":"0.2.15-dev.229","sourceRevision":3,"expectedResult":"SUCCESS","expectedTargets":["MAIL:mail"],"expectedReceipts":1}}}
```

For a real record, set `type` to `real` and `ownerApproved` to `true` only after approval. Record the source version and revision independently. List verified target identities in action order: the target kind and normalized label, or `CATEGORY:2` for the second observed control. The manifest values must come from human-checked evidence, not from the old trace’s `verified` flag. Older traces without required provenance may be inspected but not counted as real verified coverage. Missing, malformed, duplicated, unsafe and changed cases require review; fewer than five qualifying real runs is incomplete coverage, not a failed APK build. Keep at least one independently reviewed safe-stop case where applicable.
