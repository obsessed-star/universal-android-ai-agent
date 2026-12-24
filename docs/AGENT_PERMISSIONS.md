# Agent permissions

| Mode | Workflow actions |
| --- | --- |
| Default Access | Routine actions run automatically. Long presses, batches and sensitive writes require confirmation. |
| Human-in-the-loop | Confirms each mutation, including individual taps in a sequence, and each consented remote capture. Rejecting stops the task. For a Settings action, the review can select another approved page. Zerage verifies that page and reports a partial result for the original task. |
| Full Access | Requires an explicit grant for this session and skips optional action confirmations. Sensitive writes and image consent keep their own gates. |

The session ID and authorization revision exist only in memory. A mode change invalidates pending authorization. An action already sent to Android may finish. Stopping a task keeps the current mode. Ending the session, finishing the activity, removing an active task from Recents, losing the accessibility connection or exiting the process resets it. Backgrounding and configuration changes may retain the session.

The executor validates tools and checks authorization before dispatch. Settings navigation resolves a system handler and verifies the requested screen. The daily rewards workflow stays within the game package. Checkout and diamond safeguards apply in every mode. MCP has its own approval checks.

Each cloud task has a user-selected app scope. Full screen and element allowlists for arbitrary third-party tasks remain pending. Optional on-device review records can be enabled and deleted in the workflow library.

[Android AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) · [Settings actions](https://developer.android.com/reference/android/provider/Settings)
