package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** A received-reward receipt may be acknowledged locally; eligibility/preview is never enough. */
object RewardReceiptDismissal {
    private fun normalized(value:String)=value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    private val headings=setOf("alınan ödüller", "alınan ödül", "rewards received", "reward received", "rewards claimed", "tebrikler! bu ödülü kazandın")
    private val acknowledgements=setOf("tamam", "ok", "okay")
    private val useActions=setOf("kullan","şimdi kullan","use","use now")
    private val unsafe=Regex("satın|takas|harca|onayla|emin misiniz|purchase|exchange|spend|confirm",RegexOption.IGNORE_CASE)
    private fun heading(value:String):Boolean {
        if(value in headings) return true
        val folded=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"").replace('ı','i')
        return Regex("(?<![a-z])tebrikler[!.,\\s]+bu odulu kazandin(?![a-z])").containsMatchIn(folded)
    }

    fun candidate(screen:JSONObject):JSONObject? {
        if(screen.optString("package").isBlank() || screen.optString("package")=="com.universal.agent") return null
        val array=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until array.length()).map {array.getJSONObject(it)}
        if(nodes.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        val labels=nodes.map {normalized(it.optString("text").ifBlank {it.optString("description")})}
        if(labels.none {heading(it)} || labels.any {unsafe.containsMatchIn(it)}) return null
        if(nodes.none {node->normalized(node.optString("text")).let {it.isNotBlank() && !heading(it) &&
                it !in acknowledgements && it !in useActions && !it.contains("fps") && !it.matches(Regex("[\\d\\s:./×x]+"))}}) return null
        val buttons=nodes.filter {normalized(it.optString("text").ifBlank {it.optString("description")}) in acknowledgements}
        val button=buttons.singleOrNull() ?: return null
        val bounds=button.optJSONArray("bounds") ?: return null
        if(bounds.length()!=4 || bounds.optInt(2)<=bounds.optInt(0) || bounds.optInt(3)<=bounds.optInt(1)) return null
        if(button.optString("id").isBlank() || !button.optBoolean("enabled",true)) return null
        return JSONObject().put("id",button.getString("id"))
    }

    fun unchanged(before:JSONObject,after:JSONObject,args:JSONObject):Boolean =
        candidate(after)?.toString()==args.toString() &&
            candidate(before)!=null &&
            ScreenConsistency.canExecute("tap",before,after,args)
}
