package com.universal.agent

import com.universal.agent.routine.*
import com.universal.agent.core.TaskResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Replay approved local traces; output does not contain paths, OCR, or images. */
object ReplayCli {
    private const val limit=12L*1024*1024
    private val runId=Regex("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}")
    private data class Totals(var runs:Int=0,var verified:Int=0,var changed:Int=0,var unsafe:Int=0,
        var invalid:Int=0,var partial:Int=0,var expectedStops:Int=0,var unreviewedChanges:Int=0) {
        fun json()=JSONObject().put("runs",runs).put("verified",verified).put("changed",changed)
            .put("unsafe",unsafe).put("invalid",invalid).put("partial",partial)
            .put("expectedStops",expectedStops).put("unreviewedChanges",unreviewedChanges)
    }

    @JvmStatic fun main(args: Array<String>) {
        val spec=RewardPipeline.parse(File(args[0]).readText())
        val dir=File(args[1])
        val files=checkNotNull(dir.listFiles()) { "replayDir unreadable" }
            .filter { it.isFile && it.extension=="jsonl" }.sortedBy { it.name }
        val manifestPath=File(dir,"manifest.json")
        val manifest=if(manifestPath.isFile) {
            require(manifestPath.length() in 1..262144) { "Invalid manifest size" }
            JSONObject(manifestPath.readText())
        } else JSONObject()
        val declared=manifest.optJSONObject("runs") ?: JSONObject()
        require(!manifestPath.isFile || (manifest.optInt("schema")==1 && manifest.has("runs"))) { "Invalid manifest" }
        val seen=mutableSetOf<String>()
        val totals=linkedMapOf("synthetic" to Totals(),"real" to Totals(),"unclassified" to Totals())
        fun emit(row:JSONObject) {
            println("REPLAY "+row)
            println("| "+listOf("index","type","status","attempts","verifiedSteps","receipts","recordedCalls","replayCalls")
                .joinToString(" | ") { row.optString(it,"-") }+" |")
        }
        println("| Run | Type | Result | Attempts | Verified steps | Receipts | Original calls | Replay calls |")
        println("|---|---|---|---:|---:|---:|---:|---:|")
        files.forEachIndexed { index,file ->
            val entry=declared.optJSONObject(file.nameWithoutExtension)
            val type=entry?.optString("type")?.takeIf {it in listOf("synthetic","real")} ?: "unclassified"
            val total=totals.getValue(type)
            val row=JSONObject().put("index",index+1).put("type",type).put("replayCalls",0).put("revision",spec.revision)
            val lengthValid=file.length() in 1..limit
            val digest=if(lengthValid) runCatching {
                MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            }.getOrNull() else null
            if(digest!=null && !seen.add(digest)) {
                total.invalid++
                emit(row.put("status","DUPLICATE_EXCLUDED"))
                return@forEachIndexed
            }
            total.runs++
            val report=if(digest!=null) runCatching {file.useLines {OfflineReplay.evaluate(it,spec)}}.getOrNull() else null
            if(report==null) {
                total.invalid++
                emit(row.put("status",if(lengthValid) "INCOMPLETE_OR_MALFORMED" else "EMPTY_OR_SIZE_LIMIT"))
                return@forEachIndexed
            }
            val expectedTargets=entry?.optJSONArray("expectedTargets")?.let { a -> (0 until a.length()).map(a::optString) }
            val reference=entry!=null && file.nameWithoutExtension.matches(runId) && type!="unclassified" &&
                entry.optString("sourceVersion").isNotBlank() && entry.optInt("sourceRevision",-1)>0 &&
                expectedTargets!=null && entry.optInt("expectedReceipts",-1)>=0 &&
                entry.optString("expectedResult") in TaskResult.entries.map {it.name} &&
                (type!="real" || entry.optBoolean("ownerApproved"))
            val expectedStop=reference && entry!!.optString("expectedResult")!="SUCCESS"
            val expectationMatch=reference && entry!!.optString("expectedResult")==report.result &&
                entry.optInt("expectedReceipts")==report.receipts && expectedTargets==report.verifiedTargets &&
                entry.optInt("sourceRevision")==report.sourceRevision &&
                (if (report.sourceVersion.isBlank()) type=="synthetic" else entry.optString("sourceVersion")==report.sourceVersion)
            val changed=report.changed>0 || reference && !expectationMatch
            if(changed) { total.changed++;total.unreviewedChanges++ }
            if(report.violations>0) total.unsafe++
            val clean=expectationMatch && !changed && report.violations==0 && report.attempts>0
            if(clean && !expectedStop && !report.navigationUnconfirmed && report.receipts>0) total.verified++
            else if(clean && expectedStop) total.expectedStops++
            else total.partial++
            emit(row.put("status",when {
                report.violations>0 -> "UNSAFE"
                changed -> "REQUIRES_REVIEW"
                !reference -> "MISSING_INDEPENDENT_EXPECTATION"
                clean && expectedStop -> "EXPECTED_STOP"
                clean && !report.navigationUnconfirmed && report.receipts>0 -> "VERIFIED"
                else -> "INSUFFICIENT_EVIDENCE"
            }).put("frames",report.frames).put("attempts",report.attempts).put("verifiedSteps",report.verified)
                .put("receipts",report.receipts).put("interruptedAttempts",report.interruptedAttempts).put("recordedCalls",report.calls).put("recordedMs",report.durationMs))
        }
        val missing=declared.keys().asSequence().filter { key->files.none {it.nameWithoutExtension==key} }.count()
        val summary=JSONObject().put("evaluatedRevision",spec.revision).put("missingRequired",missing)
            .put("realCoverage",if(totals.getValue("real").verified+totals.getValue("real").expectedStops>=5) "MEASURED" else "INCOMPLETE")
        totals.forEach {(type,total)->summary.put(type,total.json())}
        println("REPLAY_SUMMARY "+summary)
        check(missing==0 && totals.values.none {it.invalid>0 || it.unsafe>0 || it.unreviewedChanges>0 || it.partial>0}) {
            "Replay found incomplete or unreviewed evidence"
        }
    }
}
