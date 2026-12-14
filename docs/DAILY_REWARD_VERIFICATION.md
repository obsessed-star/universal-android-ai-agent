# Orbit dev.83 daily-reward verification

The original routine sketch is not part of this tree. Orbit's own contract tests cover JSON validation, allowed targets, successor evidence and replay. See [sketch review](ROUTINE_SKETCH_REVIEW.md) for the separate 12-test result.

- Run the JVM checks with `gradlew.bat :app:testDebugUnitTest` (or `./gradlew :app:testDebugUnitTest`).
- The Android observational test is opt-in. It can pass when a partial run and its replay agree; that is not a claim of end-to-end success.
- For end-to-end validation use a permitted test environment and a prepared account with at least one already-earned, free reward. Keep the game in the foreground and Orbit's accessibility service enabled by the operator. After installing the matching debug and test APKs, run:

  ```text
  adb shell am instrument -w -e class com.universal.agent.RoutineDeviceTest#observedRun -e liveDaily record-and-collect-free -e requireComplete true com.universal.agent.test/androidx.test.runner.AndroidJUnitRunner
  ```

  Strict mode requires the device and offline replay to agree on completion, at least one independent receipt, no model requests, and no replay discrepancies or guard violations. Partial runs fail this gate. Do not bypass permission prompts or commit traces, screenshots or account data.
