package com.universal.agent.core

import org.json.JSONObject

object ScreenConsistency {
    private fun performanceOverlay(node:JSONObject):Boolean {
        if(node.optString("source")!="ocr") return false
        val value=node.optString("text").trim()
        return Regex("^(?:[\\p{L}\\p{So}]\\s*)?[0-9]{1,3}\\s*fps(?:\\s+new)?$",RegexOption.IGNORE_CASE).matches(value) ||
            (value.length<=180 && Regex("[0-9]{1,3}\\s*fps",RegexOption.IGNORE_CASE).containsMatchIn(value) &&
                Regex("[0-9.,]+\\s*[km]b/s",RegexOption.IGNORE_CASE).containsMatchIn(value) &&
                Regex("[0-9]{1,3}\\s*%").containsMatchIn(value))
    }
    /** OCR jitter must not make an unchanged menu look like progress after a tap. */
    fun sameProgressContext(name:String,args:JSONObject,before:JSONObject,after:JSONObject):Boolean {
        if(before.optString("package")!=after.optString("package") || before.optInt("windowId",-1)!=after.optInt("windowId",-1)) return false
        if(name=="swipe") return actionSignature(name,args,before)==actionSignature(name,args,after)
        if(before.optString("observationMode")!="on-device OCR" || after.optString("observationMode")!="on-device OCR") return signature(before)==signature(after)
        if(name=="tap" && args.optString("id").isNotBlank()) {
            val old=com.universal.agent.control.UiElements.find(before.getJSONArray("nodes"),args.getString("id")) ?: return false
            val current=com.universal.agent.control.UiElements.find(after.getJSONArray("nodes"),args.getString("id")) ?: return false
            if(old.optString("text")!=current.optString("text")) return false
            val a=old.getJSONArray("bounds");val b=current.getJSONArray("bounds")
            if((0..3).any {kotlin.math.abs(a.getInt(it)-b.getInt(it))>12}) return false
        }
        fun labels(screen:JSONObject):Set<String> {
            val nodes=screen.getJSONArray("nodes")
            return (0 until nodes.length()).map {nodes.getJSONObject(it)}.filterNot {performanceOverlay(it)}.flatMap {listOf(it.optString("text"),it.optString("description"))}
                .map {it.trim().lowercase(java.util.Locale.ROOT).replace(Regex("\\s+")," ")}
                .filter {it.isNotBlank() && !it.matches(Regex("\\d{1,3}\\s*fps(?:\\s+new)?|\\d{1,2}:\\d{2}(?::\\d{2})?"))}.toSet()
        }
        val old=labels(before);val current=labels(after)
        if(old.isEmpty() || current.isEmpty()) return false
        // OCR can corrupt artwork words around an unchanged number, or append a stray
        // digit to a timer. Compare actual counter values/context, not "any changed line
        // containing a digit" (which re-armed disabled buttons on the real game screen).
        val number=Regex("[0-9]+(?:[.,][0-9]+)*")
        fun counters(values:Set<String>)=values.filter {it.matches(Regex("[0-9]+(?:[.,][0-9]+)*"))}.toSet() +
            values.flatMap {Regex("[0-9]+\\s*/\\s*[0-9]+").findAll(it).map {m->m.value.replace(" ","")}.toList()}
        if(counters(old)!=counters(current)) return false
        fun contextual(values:Set<String>)=values.filter {number.containsMatchIn(it)}.associateBy {number.replace(it,"#")}
        val oldContexts=contextual(old);val newContexts=contextual(current)
        if(oldContexts.keys.intersect(newContexts.keys).any {key->
            number.findAll(oldContexts.getValue(key)).map {it.value}.toList()!=number.findAll(newContexts.getValue(key)).map {it.value}.toList()
        }) return false
        val receipt=Regex("alınan ödül|tebrikler|rewards? (?:received|claimed|obtained)",RegexOption.IGNORE_CASE)
        if(old.filter {receipt.containsMatchIn(it)}.toSet()!=current.filter {receipt.containsMatchIn(it)}.toSet()) return false
        return old.intersect(current).size.toDouble()/old.union(current).size>=0.75
    }
    /** Detect a stuck scroll in its own pane; animations elsewhere are not progress. */
    fun actionSignature(name:String,args:JSONObject,screen:JSONObject):String {
        if(name!="swipe") return signature(screen)
        val vertical=kotlin.math.abs(args.optInt("endY")-args.optInt("y"))>=kotlin.math.abs(args.optInt("endX")-args.optInt("x"))
        val center=if(vertical) (args.optInt("x")+args.optInt("endX"))/2 else (args.optInt("y")+args.optInt("endY"))/2
        val radius=if(vertical) screen.optInt("width")/8 else screen.optInt("height")/8
        val nodes=screen.getJSONArray("nodes")
        return screen.getString("package")+(0 until nodes.length()).map {nodes.getJSONObject(it)}.mapNotNull {n->
            val bounds=n.optJSONArray("bounds") ?: return@mapNotNull null
            val x=(bounds.getInt(0)+bounds.getInt(2))/2;val y=(bounds.getInt(1)+bounds.getInt(3))/2
            if(kotlin.math.abs((if(vertical)x else y)-center)>radius) return@mapNotNull null
            if(y<80 && n.optString("source")=="ocr") return@mapNotNull null
            val text=(n.optString("text")+" "+n.optString("description")).trim()
            if(text.isBlank()) return@mapNotNull null
            "$text@${kotlin.math.round(x/64f)},${kotlin.math.round(y/64f)}"
        }.sorted().joinToString("|")
    }
    fun canExecute(name: String, before: JSONObject, after: JSONObject, args: JSONObject = JSONObject()): Boolean {
        if(before.optString("package") != after.optString("package")) return false
        if(before.optInt("windowId",-1) != after.optInt("windowId",-1)) return false
        // Scrolling a still-visible list does not rely on old row IDs or labels.
        if(name in setOf("swipe","finish_task","press_back","press_home","get_screen","inspect_target","inspect_navigation","get_ui_hierarchy","get_screen_text","find_element","get_device_info","list_installed_apps","list_files","wait")) return true
        if(name in setOf("tap", "type_text") && args.optString("id").isNotBlank()) {
            fun target(screen: JSONObject): JSONObject? {
                return com.universal.agent.control.UiElements.find(screen.getJSONArray("nodes"),args.getString("id"))
            }
            val old=target(before) ?: return false
            val current=target(after) ?: return false
            if(old.optString("source") in setOf("ocr","local-shape") || current.optString("source") in setOf("ocr","local-shape")) {
                if(old.optString("source")!=current.optString("source") || old.optString("text")!=current.optString("text")) return false
                if(listOf("rewardButtonTone","rewardTabState").any {old.opt(it)!=current.opt(it)}) return false
                val a=old.getJSONArray("bounds");val b=current.getJSONArray("bounds")
                return (0..3).all { kotlin.math.abs(a.getInt(it)-b.getInt(it))<=12 }
            }
            return listOf("text", "description", "viewId", "bounds", "editable", "clickable", "actionId",
                "checked", "checkable", "enabled", "selected", "stateDescription").all { old.opt(it)?.toString() == current.opt(it)?.toString() }
        }
        return signature(before) == signature(after)
    }
    /** Clock ticks must not invalidate a plan, but a changed app, target or list must. */
    fun signature(screen: JSONObject): String {
        val nodes=screen.getJSONArray("nodes")
        return screen.getString("package") + (0 until nodes.length()).map { nodes.getJSONObject(it) }
            .filterNot { it.optString("text").matches(Regex("\\d{1,2}:\\d{2}(?::\\d{2})?")) &&
                !it.optBoolean("clickable") && !it.optBoolean("checkable") && !it.optBoolean("editable") }
            .filterNot {performanceOverlay(it)}
            .joinToString { node -> listOf("id","text","description","bounds","clickable","checked","checkable","enabled","selected","stateDescription")
                .map {node.opt(it)?.toString()}.toString() }
    }
}
