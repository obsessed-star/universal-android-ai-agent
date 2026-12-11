package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** Receiving folders on an observed mailbox. A "Gifts" control elsewhere remains ambiguous. */
object RewardMailTabs {
    private val titles = setOf("posta", "mail", "mailbox")
    private val folders = setOf(
        "sistem", "system", "gelen kutusu", "inbox", "hediyeler", "gifts"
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
