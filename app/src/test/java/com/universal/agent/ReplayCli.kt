package com.universal.agent

import com.universal.agent.routine.*
import org.json.JSONObject
import java.io.File

/** Run against private recordings, without booting a device or initializing an Android service. */
object ReplayCli {
    @JvmStatic fun main(args: Array<String>) {
        val spec = RewardPipeline.parse(File(args[0]).readText())
        val dir = File(args[1])
        val files = checkNotNull(dir.listFiles()).filter { it.isFile && it.extension == "jsonl" }.sortedBy { it.name }
        require(files.isNotEmpty()) { "No recordings in replayDir" }
        var failures = 0
        files.forEachIndexed { index, file ->
            require(file.length() in 1..12L*1024*1024)
            val start = System.nanoTime()
            val report = file.useLines { OfflineReplay.evaluate(it,spec) }
            val elapsed = (System.nanoTime()-start)/1_000_000
            val pass = report.violations == 0 && report.changed == 0
            println("REPLAY " + JSONObject().put("index",index).put("frames",report.frames)
                .put("attempts",report.attempts).put("verified",report.verified).put("receipts",report.receipts)
                .put("differences",org.json.JSONArray(report.differences)).put("changes",report.changed).put("violations",report.violations).put("durationMs",elapsed)
                .put("recordedResult",report.result).put("recordedMs",report.durationMs)
                .put("recordedCalls",report.calls).put("apiRequests",0).put("matches",pass))
            if (!pass) failures++
        }
        check(failures == 0) { "$failures recording(s) require review" }
    }
}
