# Accessibility and licensing review

**Release status, 13 December 2026.** Zerage remains a general-purpose Android assistant. This review identifies release blockers. It grants no rights and establishes no Google Play approval.

## What users authorize

The [manifest](../app/src/main/AndroidManifest.xml) registers a system-bound service. Its [configuration](../app/src/main/res/xml/accessibility_service.xml) allows reading window content, performing gestures and taking screenshots. Keep `isAccessibilityTool=false`. The larger task buttons, screen reader headings and spoken status updates can help people who struggle with typing. [Google Play](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) reserves the accessibility tool designation for products whose primary purpose is disability support.

[Setup](../app/src/main/java/com/universal/agent/MainActivity.kt) explains screen access and directs users to Android settings. Cloud processing can send commands and screen text to Groq or xAI. Image consent can cover an entire task. A paired planner can receive command text. An authorized local MCP client can access screen data and issue actions. Misread controls can change the wrong setting. Provider quotas and charges may apply.

[Replay recording](../app/src/main/java/com/universal/agent/routine/RoutineFiles.kt) starts disabled. Enabling it can retain game screenshots, player names, recognized text and actions in private storage excluded from backup. Turning recording off leaves earlier files in place. Use the separate deletion control. Keep raw traces out of public issues and commits.

## Before a Google Play submission

1. **Limit execution.** [Play’s automation policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) permits narrow, deterministic rules defined by people and prohibits autonomous agents that initiate, plan and execute actions in a general assistant. Review each fixed command and JSON routine against that scope. A start button, purchase guard or constrained model vocabulary alone cannot establish eligibility. Exclude autonomous screen-agent execution and unreviewed MCP control from a Play build. Keep model suggestions advisory until each resulting operation has a reviewed, explicit user action. Use [narrower Android APIs](https://support.google.com/googleplay/android-developer/answer/16558241?hl=en) wherever possible.
2. **Separate consent.** The current setup combines several disclosures behind a generic Continue button. Add a dedicated explanation of accessibility data, purpose, sharing and retention before every first-time activation path. Provide explicit acceptance, refusal and a way to reconsider. Test refusal, revocation, stopping, TalkBack and enlarged fonts.
3. **Document the release.** Complete the AccessibilityService declaration, record a review video showing consent and refusal, explain the feature in the store listing and obtain review. Publish a privacy policy and reconcile Data safety answers with actual SDK and provider traffic under [Play’s User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en).

## Distribution and source rights

Orbit-owned code and documentation are covered by the [MIT license](../LICENSE). Third-party code, dependencies and assets retain their own terms. Obtain reuse permission before incorporating external material that does not carry a compatible license. Emanuele Di Luzio granted permission on 14 December 2026 to adapt his routine sketch code and tests and publish the adaptations in Zerage under MIT, with credit. Zerage ships its own implementation and does not include the original archive, source files, or test fixtures.

MaaFramework and MaaMCP are design references. Neither appears in [app dependencies](../app/build.gradle.kts). Before linking [MaaFramework under LGPL v3](https://github.com/MaaXYZ/MaaFramework/blob/main/LICENSE.md), review section 4 for notices, license copies, modification rights and relinking or shared-library requirements. [MaaMCP metadata](https://github.com/MaaXYZ/MaaMCP/blob/main/pyproject.toml) specifies AGPL-3.0-or-later. [Section 13](https://github.com/MaaXYZ/MaaMCP/blob/main/LICENSE#L478-L488) requires a corresponding-source offer to remote users of a modified network-interactive program.

Inventory the exact APK dependencies and ship required notices. [ML Kit terms](https://developers.google.com/ml-kit/terms) govern OCR and its models, including restrictions on reverse engineering and source extraction subject to applicable law. Keep these components outside any future Zerage license grant. For a fully open build, evaluate a separately licensed OCR implementation and model. Recognition runs on device, while Google receives SDK metrics. Check [Google’s disclosure guidance](https://developers.google.com/ml-kit/android-data-disclosure) and distinguish SDK diagnostics from Zerage’s optional image uploads.
