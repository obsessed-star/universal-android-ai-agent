# Emanuele Di Luzio’s Orbit routine sketch

Reviewed on 13 December 2026. Thanks to Emanuele Di Luzio for the prototype and the suggestions about declarative routines and replay.

The reviewed `orbit-routine-sketch.zip` has SHA-256 `e974bcecf557cf0e574e4f8e72fb312a786409f11ebe30eeb8d0ff3fa304c2df`. It contains a README, two Gradle files, three Kotlin classes and one JUnit class. I found no license file, SPDX identifier or explicit redistribution grant in the archive. On 14 December 2026, Emanuele granted permission to adapt the code and tests and publish those adaptations in Orbit under MIT, with credit. This branch contains Orbit’s own implementation, informed by his sketch. It does not include the original archive, source files, or tests.

In Orbit, [RewardPipeline](../app/src/main/java/com/universal/agent/routine/RewardPipeline.kt) validates the JSON routine, [ScreenAgent](../app/src/main/java/com/universal/agent/core/ScreenAgent.kt) hosts the screen execution loop, and [RoutineTrace](../app/src/main/java/com/universal/agent/routine/RoutineTrace.kt) contains offline replay. [AgentController](../app/src/main/java/com/universal/agent/core/AgentController.kt) coordinates the task lifecycle and delegates local execution to [LocalPlanRunner](../app/src/main/java/com/universal/agent/core/LocalPlanRunner.kt).

## Standalone result

All **12 original tests passed** in 0.2 seconds as reported by JUnit. The unmodified source and tests ran in isolation using the cached Kotlin 2.2.10 compiler, Temurin 17.0.20.1, org.json 20250517, JUnit 4.13.2 and Hamcrest Core 1.3. The test run used zero model calls and no Android device. The time is for the JVM suite only. It excludes compilation and gives no estimate of task latency or the live MLBB success rate.

To reproduce, extract the same archive, open PowerShell at its project root and use Kotlin 2.2.10 and JDK 17. The following uses the standard compiler launcher. Put `json-20250517.jar`, `junit-4.13.2.jar`, `hamcrest-core-1.3.jar` and `kotlin-stdlib-2.2.10.jar` in a separate directory named by `ORBIT_TEST_LIBS`.

```powershell
$library = $env:ORBIT_TEST_LIBS
$dependencies = @("json-20250517.jar", "junit-4.13.2.jar", "hamcrest-core-1.3.jar", "kotlin-stdlib-2.2.10.jar")
$cp = ($dependencies | ForEach-Object { Join-Path $library $_ }) -join [IO.Path]::PathSeparator
$files = Get-ChildItem src -File -Recurse -Filter *.kt | Select-Object -ExpandProperty FullName
$out = Join-Path $env:TEMP ([guid]::NewGuid().ToString())
kotlinc -no-stdlib -no-reflect -jvm-target 17 -cp $cp -d $out @files
if ($LASTEXITCODE) { throw "Compilation failed" }
java -cp "$out;$cp" org.junit.runner.JUnitCore com.universal.agent.RoutineEngineTest
```

## What the original tests leave open

The useful ideas are explicit successor lists, positive and negative recognition terms, unique targets, per-step limits, interrupt handling and replay of recorded decisions. The prototype keeps receipt state in the same method that proposes an action. That makes a proposed action easy to confuse with one that actually ran.

Four additional **synthetic JVM probes** reproduced the behaviors below. These are observations about the standalone sketch, separate from the 12 original tests and Orbit's own test results.

For reproduction, use the same screen shape as the sketch tests. Use a single package, distinct enabled nodes, and one label per node. Start at a step recognizing `Reward` and tapping `Free`. Its successor recognizes `Received`, records a receipt and taps `OK`. The final step recognizes `Home` and finishes. An interrupt recognizes and taps `Close`.

| Probe | Observed behavior | Required check for Orbit |
| --- | --- | --- |
| Send `Reward` without a target, then `Received` and `OK`, then `Home` directly to the same engine. | A fallback advanced the expected step. The final decision was verified despite no claim. | Commit progress only after a successful action and a matching successor. |
| Show `Reward`, `Free` and `Close` together. | The regular tap won over the interrupt. | Resolve an overlay or stop when it obscures the target. |
| Use a single starting step that recognizes `Home`, marks a receipt and finishes. | The first screen immediately reported verified success. | Bind proof to a prior action and to a fresh screen. |
| Replay a normal three-screen run. Mark the claim outcome as failed and record a tap at (999, 999) instead of (50, 140) with the same label. | Replay counted one verified run and zero changed decisions. | Compare target and outcome, preserve failed actions and distinguish incomplete runs from successes. |

The sample game's labels are illustrative. They do not establish which actions are safe on a current MLBB screen. The archive's text blocklist also includes the bare Turkish word for diamonds. A production decision needs to distinguish a free reward from a purchase using the target, surrounding pricing and the current screen. Keep the purchase policy outside editable routine data.
