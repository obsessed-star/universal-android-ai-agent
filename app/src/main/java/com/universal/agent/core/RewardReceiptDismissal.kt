package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** A received-reward receipt may be acknowledged locally; eligibility/preview is never enough. */
object RewardReceiptDismissal {
    private fun normalized(value:String)=value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    private val headings=setOf("alınan ödüller", "alınan ödül", "rewards received", "reward received", "rewards claimed", "tebrikler! bu ödülü kazandın")
    private val acknowledgements=setOf("tamam", "ok", "okay")
    private val unsafe=Regex("satın|takas|harca|onayla|emin misiniz|purchase|exchange|spend|confirm|use now|şimdi kullan",RegexOption.IGNORE_CASE)

    fun candidate(screen:JSONObject):JSONObject? {
        if(screen.optString("package").isBlank() || screen.optString("package")=="com.universal.agent") return null
        val array=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until array.length()).map {array.getJSONObject(it)}
        if(nodes.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        val labels=nodes.map {normalized(it.optString("text").ifBlank {it.optString("description")})}
        if(labels.none {it in headings} || labels.any {unsafe.containsMatchIn(it)}) return null
        if(labels.none {it.isNotBlank() && it !in headings && it !in acknowledgements && !it.matches(Regex("[\\d\\s:./×x]+"))}) return null
        val buttons=nodes.filter {normalized(it.optString("text").ifBlank {it.optString("description")}) in acknowledgements}
        val button=buttons.singleOrNull() ?: return null
        val bounds=button.optJSONArray("bounds") ?: return null
        if(bounds.length()!=4 || bounds.optInt(2)<=bounds.optInt(0) || bounds.optInt(3)<=bounds.optInt(1)) return null
        if(button.optString("id").isBlank() || !button.optBoolean("enabled",true)) return null
        return JSONObject().put("id",button.getString("id"))
    }

    fun unchanged(before:JSONObject,after:JSONObject,args:JSONObject):Boolean =
        candidate(after)?.toString()==args.toString() &&
            ScreenConsistency.signature(before)==ScreenConsistency.signature(after) &&
            ScreenConsistency.canExecute("tap",before,after,args)
}
