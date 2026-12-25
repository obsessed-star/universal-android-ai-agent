# Agent Permissions

## Access Modes

| Mode | Behavior |
| --- | --- |
| **Default Access** | Routine navigation and read-only actions run automatically. Long presses, batches, and sensitive writes ask for confirmation. |
| **Human-in-the-loop** | Requires confirmation before mutating actions and consented remote captures. Rejecting stops the task. |
| **Full Access** | Explicitly granted per session; skips optional per-action confirmation prompts so multi-step tasks run autonomously. Checkout/payment safety guards remain active. |

The session ID and authorization revision exist only in memory. Switching modes invalidates pending authorizations. Ending the session, closing the activity, losing the Accessibility connection, or exiting the process resets elevated grants.

## Android Permissions & Optional Integrations

- **Android Accessibility Service (`AgentAccessibilityService`):** Required to inspect window hierarchies, capture screenshots for vision-on-demand turns, and dispatch gestures (`tap`, `swipe`, `long_press`, `type_text`, navigation). Configured with `isAccessibilityTool="false"`.
- **Shizuku (`moe.shizuku.privileged.api`) — Optional:** Disabled by default. When installed, started by the user, and granted in **Zerage → Settings → Background display**, Zerage uses a Shizuku `UserService` (`VirtualDisplayUserService.kt`) to create an isolated `ZerageVD` virtual display so automation runs without disturbing the main screen.
- **Internet Access:** Used only for user-configured AI providers, optional web research (`LocalWebLookup` / provider native search), and optional Cloudflare Workers + D1 micro-workflow sync. Built-in local commands work offline with 0 API calls.

## References

- [Android AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)
- [Android Settings Provider](https://developer.android.com/reference/android/provider/Settings)
- [Shizuku Documentation](https://shizuku.rikka.app/)
