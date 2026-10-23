package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Observed navigation frontier. Assessments remain model assessments, never receipts. */
class RewardCoverage {
    private val areas=linkedMapOf<String,JSONObject>()
    private val observed=linkedMapOf<String,LinkedHashSet<String>>()
    private var catalogPackage=""
    private var overflow=false
    private fun key(pkg:String,label:String)=pkg+"/"+label.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    private fun add(pkg:String,label:String) {
        val id=key(pkg,label)
        if(id in areas) return
        if(areas.size>=96) {overflow=true;return}
        areas[id]=JSONObject().put("package",pkg).put("area",label).put("status","pending")
        // Discovering another room invalidates the earlier catalog-wide assessment.
        catalogPackage=""
    }
    fun observe(screen:JSONObject) {
        val pkg=screen.getString("package")
        val labels=observed.getOrPut(pkg) {linkedSetOf()}
        val nodes=screen.getJSONArray("nodes")
        for(i in 0 until nodes.length()) {
            val node=nodes.getJSONObject(i)
            if(node.optBoolean("password") || node.optBoolean("editable")) continue
            for(text in listOf(node.optString("text"),node.optString("description"))) {
                val label=text.trim()
                if(label.isBlank() || label.length>100 || label=="[gizli alan]") continue
                labels.add(label)
                // Only navigation/category captions, never arbitrary reward receipt text.
                if(category.matches(label)) add(pkg,label)
            }
        }
        while(labels.size>600) labels.remove(labels.first())
    }
    fun audit(args:JSONObject,screen:JSONObject):JSONObject {
        val pkg=screen.getString("package")
        val area=args.getString("area").trim()
        val status=args.getString("status")
        require(status in setOf("pending","exhausted","conditional","blocked","catalog")) {"Invalid coverage status"}
        val evidence=args.getJSONArray("evidence_ids")
        val nodes=screen.getJSONArray("nodes")
        val evidenceText=JSONArray()
        for(i in 0 until evidence.length()) {
            val id=evidence.getString(i)
            val node=(0 until nodes.length()).map {nodes.getJSONObject(it)}.singleOrNull {it.optString("id")==id}
            require(node!=null && !node.optBoolean("password") && !node.optBoolean("editable")) {"Coverage evidence must identify a fresh visible row"}
            val text=(node!!.optString("text")+" "+node.optString("description")).trim()
            require(text.isNotBlank() && text!="[gizli alan]") {"Coverage needs observed labels"}
            evidenceText.put(text.take(160))
        }
        require(evidenceText.length()>0) {"Coverage evidence missing"}
        require(observed[pkg]?.contains(area)==true) {"Area name was never observed in this app"}
        val discovered=args.optJSONArray("discovered") ?: JSONArray()
        for(i in 0 until discovered.length()) {
            val label=discovered.getString(i).trim()
            require(observed[pkg]?.contains(label)==true) {"Discovered area was never observed: $label"}
        }
        for(i in 0 until discovered.length()) add(pkg,discovered.getString(i).trim())
        if(status=="catalog") {
            require(areas.values.any {it.getString("package")==pkg}) {"Discover and audit reward areas before closing the catalog"}
            catalogPackage=pkg
        } else {
            add(pkg,area)
            areas[key(pkg,area)]?.put("status",status)?.put("observedEvidence",evidenceText)
        }
        return JSONObject().put("ok",true).put("assessmentSource","model; evidence rows validated locally")
            .put("area",area).put("status",status).put("discoveredCount",discovered.length())
    }
    fun completionIssue():String? {
        if(overflow) return "Discovery exceeded the coverage ledger capacity; report incomplete."
        if(areas.isEmpty() || catalogPackage.isBlank()) return "Reward catalog discovery is not audited. Explore actual menu entries, event names, tabs, scrollable lists and follow-up rewards, then record the catalog audit."
        val unresolved=areas.values.filter {it.getString("status") in setOf("pending","blocked")}
        if(unresolved.isNotEmpty()) return "Unaudited or blocked reward areas: "+unresolved.joinToString {it.getString("area")}
        return null
    }
    fun context()=JSONObject().put("columns",JSONArray(listOf("package","area","status","observedEvidence")))
        .put("areas",JSONArray(areas.values.map {area->
            val evidence=area.optJSONArray("observedEvidence") ?: JSONArray()
            JSONArray().put(area.getString("package")).put(area.getString("area")).put(area.getString("status"))
                .put(JSONArray((0 until minOf(evidence.length(),2)).map {evidence.getString(it).take(80)}))
        })).put("catalogAudited",catalogPackage.isNotBlank())
        .put("assessmentSource","model; observed labels only").put("overflow",overflow)
    companion object {
        private val category=Regex("(?:günlük(?: görevler| ödüller)?|etkinlikler?|görevler|posta|gelen kutusu|mağaza|üyelik|daily(?: tasks| rewards)?|events?|quests?|missions?|mail|inbox|shop|rewards)",RegexOption.IGNORE_CASE)
    }
}
