package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** Receiving folders on an observed mailbox. A "Gifts" control elsewhere remains ambiguous. */
object RewardMailTabs {
    private val titles = setOf("posta", "mail", "mailbox")
    private val folders = setOf(
        "sistem", "system", "gelen kutusu", "inbox", "hediyeler", "gifts", "rapor postası", "report mail"
    )
    private val emptyCaptions=setOf("şu anda hiçbir posta yok.","şu anda hiçbir posta yok",
        "şu anda hiç posta yok.","şu anda hiç posta yok","no mail at the moment.","there is no mail.")

    fun isSelected(folder: JSONObject): Boolean =
        folder.optString("rewardTabState") == "selected" || folder.optBoolean("selected")

    fun emptyMessage(screen:JSONObject):String? {
        if(entries(screen).isEmpty()) return null
        val nodes=screen.getJSONArray("nodes")
        val w=screen.optInt("width"); val h=screen.optInt("height")
        return (0 until nodes.length()).map(nodes::getJSONObject).singleOrNull {node ->
            val bounds=node.optJSONArray("bounds")
            caption(node) in emptyCaptions && bounds!=null &&
                bounds.optInt(0)>w*.32 && bounds.optInt(2)<w*.85 && bounds.optInt(1)>h*.39
        }?.optString("text")
    }

    fun entries(screen: JSONObject): List<JSONObject> {
        val nodes = screen.optJSONArray("nodes") ?: return emptyList()
        val width = screen.optInt("width")
        val height = screen.optInt("height")
        if (width <= 0 || height <= 0) return emptyList()
        val visible = (0 until nodes.length()).mapNotNull { nodes.optJSONObject(it) }.filter {
            !it.optBoolean("focusedLocalText") && !it.optBoolean("password") && !it.optBoolean("editable")
        }
        if (visible.none { node ->
                caption(node) in titles && node.optJSONArray("bounds")?.optInt(1)?.let { it in 0..height / 8 } == true
            }) return emptyList()
        val tabs = visible.filter { node ->
            val bounds = node.optJSONArray("bounds") ?: return@filter false
            caption(node) in folders && node.optString("id").isNotBlank() &&
                bounds.optInt(0) >= 0 && bounds.optInt(2) <= width / 4 && bounds.optInt(1) > height / 8
        }
        return if (tabs.map(::caption).distinct().size >= 2) tabs else emptyList()
    }

    // A known first-party compensation letter. Do not turn arbitrary unread text
    // or any generic "Al" control into a claim by guessed screen coordinates.
    private fun compensationTitle(node:JSONObject):Boolean =
        com.universal.agent.routine.fold(node.optString("text")).trimEnd('.', ' ') in setOf(
            "mlbb rising open para biriminin kaldirilmasi hk",
            "mlbb rising open para biriminin kaldirilmasi")
    private fun localMail(screen:JSONObject)=screen.optString("package")=="com.mobile.legends" &&
        screen.optString("observationMode")=="on-device OCR" && entries(screen).isNotEmpty()
    private fun rows(screen:JSONObject)=screen.getJSONArray("nodes").let { a -> (0 until a.length()).map(a::getJSONObject) }
    private fun located(screen:JSONObject,node:JSONObject,x:ClosedFloatingPointRange<Double>,y:ClosedFloatingPointRange<Double>):Boolean {
        val b=node.optJSONArray("bounds") ?: return false
        val w=screen.optInt("width")
        val h=screen.optInt("height")
        return w>0 && h>0 && b.length()==4 && node.optString("source")=="ocr" &&
            !node.optBoolean("focusedLocalText") && !node.optBoolean("editable") && !node.optBoolean("password") &&
            b.optInt(2)>b.optInt(0) && b.optInt(3)>b.optInt(1) &&
            (b.optInt(0)+b.optInt(2))/(2.0*w) in x && (b.optInt(1)+b.optInt(3))/(2.0*h) in y
    }
    fun compensationDetail(screen:JSONObject):Boolean {
        if(!localMail(screen)) return false
        val all=rows(screen)
        if(all.count { compensationTitle(it) && located(screen,it,.34.. .66,.075.. .15) }!=1) return false
        val body=all.filter {located(screen,it,.32.. .68,.23.. .43)}
            .joinToString(" ") {com.universal.agent.routine.fold(it.optString("text"))}
        return body.contains("200 mlbb rising open jetonunu") &&
            (body.contains("bilete donusturduk") || body.contains("bilete donusturecegiz"))
    }
    fun compensationRoute(screen:JSONObject):JSONObject? {
        if(!localMail(screen) || compensationDetail(screen) ||
           entries(screen).singleOrNull {isSelected(it)}?.let(::caption) !in setOf("sistem","system")) return null
        val all=rows(screen)
        // An exact row in the visible list, not the dialog header or a loose adjacent label.
        return all.singleOrNull { compensationTitle(it) && located(screen,it,.34.. .68,.2.. .78) &&
            it.optBoolean("enabled",true) && it.optString("id").isNotBlank() }
    }
    fun individualCompensationClaim(screen:JSONObject):JSONObject? {
        if(!compensationDetail(screen)) return null
        val all=rows(screen)
        if(all.count {caption(it)=="200" && located(screen,it,.60.. .64,.84.. .92)}!=1) return null
        return all.singleOrNull { caption(it) in setOf("al","claim") &&
            located(screen,it,.69.. .75,.83.. .89) && it.optString("rewardButtonTone")=="gold" &&
            it.optBoolean("enabled",true) && !it.optBoolean("checked") && it.optString("id").isNotBlank() }
    }

    internal fun selectedUnreadFolder(screen:JSONObject):JSONObject? =
        entries(screen).singleOrNull {isSelected(it) && it.opt("attentionBadge")==true}

    internal fun markReadTarget(screen:JSONObject):JSONObject? {
        if(!localMail(screen) || selectedUnreadFolder(screen)==null || compensationDetail(screen) ||
            com.universal.agent.routine.RewardInterruption.blocked(screen)) return null
        val all=rows(screen)
        // Only when the mailbox itself displays the disabled collect-all control.
        // Missing/ambiguous attachment availability is not permission to hide a badge.
        if(all.count { FreeRewardGuard.bulkClaimCaption(caption(it)) &&
                located(screen,it,.81.. .92,.84.. .94) && it.optString("rewardButtonTone")=="gray" }!=1) return null
        return all.singleOrNull { com.universal.agent.routine.fold(it.optString("text")) in
            setOf("tumunu okundu isaretle","tumunu okundu olarak isaretle","mark all as read") &&
            located(screen,it,.64.. .77,.84.. .94) && it.optString("id").isNotBlank() &&
            it.optBoolean("enabled",true) && !it.optBoolean("checked") }
    }

    fun collectButton(screen:JSONObject):JSONObject? {
        if(entries(screen).isEmpty() || emptyMessage(screen)!=null) return null
        val nodes=screen.getJSONArray("nodes")
        val rows=(0 until nodes.length()).map(nodes::getJSONObject)
        val width=screen.optInt("width"); val height=screen.optInt("height")
        val attachmentLabels=setOf("ekli ödül","ekli ödüller","alınabilir ödül","alınabilir ödüller","unclaimed rewards","reward attachment")
        if(rows.none {row->
            val bounds=row.optJSONArray("bounds")
            caption(row) in attachmentLabels && bounds!=null && bounds.optInt(0)>width*.25 &&
                bounds.optInt(1) in (height*.12).toInt()..(height*.79).toInt()
        }) return null
        return rows.singleOrNull {row->
            val bounds=row.optJSONArray("bounds")
            FreeRewardGuard.bulkClaimCaption(caption(row)) && bounds!=null && bounds.optInt(1)>height*.75 &&
                bounds.optInt(0)>width*.65 && row.optBoolean("enabled",true) && !row.optBoolean("checked") &&
                if(row.optString("source")=="ocr") row.optString("rewardButtonTone") in setOf("gold","cyan") else row.optBoolean("clickable")
        }
    }

    private fun caption(node: JSONObject) =
        node.optString("text").ifBlank { node.optString("description") }.trim().lowercase(Locale.ROOT)
}
