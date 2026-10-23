package com.universal.agent.core

import com.universal.agent.control.UiElements
import org.json.JSONObject
import java.util.Locale

/** Reward collection never authorizes an exchange or purchase. Restricts observed labels only. */
object FreeRewardGuard {
    private val spending=Regex("sat[ıi]n\\s*al|takas|\\b(?:purchase|buy|exchange|redeem|spend)\\b",RegexOption.IGNORE_CASE)
    private fun gameplay(label:String)=Regex("^\\s*(?:s[ıi]ral[ıi]|ranked|klasik|classic|oyna|play|başlat|start|maç bul|find match)\\b",RegexOption.IGNORE_CASE).containsMatchIn(label) &&
        !Regex("ödül|reward|görev|task|kılavuz|guide",RegexOption.IGNORE_CASE).containsMatchIn(label)
    fun rejectionForLabel(goal:String,label:String):String? {
        val screen=JSONObject().put("nodes",org.json.JSONArray().put(JSONObject().put("id","target").put("text",label)))
        return rejection(goal,"tap",JSONObject().put("id","target"),screen)
    }
    fun rejection(goal:String,name:String,args:JSONObject,screen:JSONObject):String? {
        val normalized=goal.lowercase(Locale.ROOT)
        if(!normalized.contains("ödül") && !normalized.contains("reward") &&
            !(normalized.contains("ücretsiz") && normalized.contains("sandık"))) return null
        if(name !in setOf("tap","long_press","tap_sequence")) return null
        val nodes=screen.getJSONArray("nodes")
        val targets=if(name=="tap_sequence") {
            val ids=args.optJSONArray("ids") ?: return null
            (0 until ids.length()).mapNotNull {UiElements.find(nodes,ids.optString(it))}
        } else if(args.optString("id").isNotBlank()) listOfNotNull(UiElements.find(nodes,args.getString("id")))
        else {
            val x=args.optInt("x",-1);val y=args.optInt("y",-1)
            (0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {node->
                val b=node.optJSONArray("bounds")
                b!=null && x>=b.optInt(0) && x<=b.optInt(2) && y>=b.optInt(1) && y<=b.optInt(3)
            }
        }
        return if(targets.any {(it.optString("text")+" "+it.optString("description")).let {label->spending.containsMatchIn(label) || gameplay(label)}})
            "Free reward collection does not authorize purchases, exchanges or Play/Ranked/Start controls. No action executed. Find an actually free claim control; never spend currency or start gameplay, even if the visual model calls that button a claim."
        else null
    }
}
