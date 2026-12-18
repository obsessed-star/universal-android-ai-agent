package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** Native evidence for changes excludes labels already observed before the relevant action. */
internal class ReviewedAppEvidence(private val goal:String) {
    private val seen = mutableSetOf<String>()
    private var actionEvidence = emptySet<String>()
    private var exactWrite = false
    private fun labels(screen:JSONObject) =
        ReviewedAppControl.evidenceLabels(screen).map { it.lowercase(Locale.ROOT) }.toSet()

    fun observe(name:String, before:JSONObject, after:JSONObject, pkg:String, textVerified:Boolean) {
        seen += labels(before)
        if (after.optString("package")!=pkg) { actionEvidence=emptySet();exactWrite=false;return }
        val now=labels(after)
        if (name in setOf("tap","hold_control","drag_control","type_text")) {
            actionEvidence=now-seen
            exactWrite=name=="type_text" && textVerified
        } else if (name=="press_back" || name=="swipe") {
            exactWrite=false
            actionEvidence=actionEvidence.intersect(now)
        }
        seen += now
    }

    fun verifies(evidence:String, screen:JSONObject):Boolean {
        val proof=evidence.trim().lowercase(Locale.ROOT)
        if (exactWrite && proof=="exact text verified") return true
        return proof in labels(screen) &&
            (ReviewedAppControl.readOnly(goal) || proof in actionEvidence)
    }
}
