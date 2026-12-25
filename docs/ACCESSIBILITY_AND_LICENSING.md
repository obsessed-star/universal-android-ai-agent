# Accessibility and Licensing Review

Zerage is a general-purpose Android AI agent. This note summarizes what users authorize, Google Play policy considerations, and third-party dependency licensing. It grants no legal rights and does not constitute Google Play approval.

## What Users Authorize

- The [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) registers `AgentAccessibilityService` (`isAccessibilityTool="false"`). Its configuration allows reading window content, performing touch gestures, and taking screenshots when tasks run.
- **Cloud AI providers:** When a task uses cloud planning or vision, the prompt and relevant screen text/screenshots are sent to whichever provider(s) the user configured in Settings (Google Gemini, Groq, Z.ai, Anthropic Claude, xAI Grok, OpenRouter, or Typhoon AI).
- **Optional Cloudflare D1 sync:** When enabled, verified non-sensitive micro-workflows are synced with the configured `cloud-workflows/` API endpoint after PII/secret filtering.
- **Optional Shizuku integration:** Disabled by default. Only when enabled by the user does Zerage request Shizuku permission to create the temporary `ZerageVD` background virtual display.

## Before Any Google Play Submission

1. **Accessibility policy review:** [Google Play's Accessibility API policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) reserves `isAccessibilityTool="true"` for disability-support tools and restricts autonomous agents inside general assistants. A Play build would need to keep execution within policy-compliant, user-initiated deterministic scope and use narrower Android APIs wherever possible.
2. **Prominent disclosure & consent:** Provide a dedicated, explicit Accessibility disclosure (data collected, purpose, cloud sharing, retention) with clear Accept/Decline controls before enabling the service.
3. **Store documentation:** Complete the AccessibilityService declaration form, publish a privacy policy, and align Data Safety answers with actual SDK and provider traffic under [Google Play's User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en).

## Distribution and Third-Party Licenses

- Zerage-owned source code and documentation are licensed under the [MIT License](../LICENSE).
- Third-party dependencies, SDKs, and assets retain their own licenses:
  - **Shizuku API / Provider (`dev.rikka.shizuku`):** Apache License 2.0.
  - **Google ML Kit OCR:** Governed by the [ML Kit Terms of Service](https://developers.google.com/ml-kit/terms). Recognition runs on-device, while Google may collect SDK diagnostics; see [ML Kit data disclosure guidance](https://developers.google.com/ml-kit/android-data-disclosure).
  - **AndroidX, Jetpack Compose, Kotlin, OkHttp, ZXing:** Retain their respective open-source licenses. See `app/src/main/assets/third_party/` for bundled license notices.
