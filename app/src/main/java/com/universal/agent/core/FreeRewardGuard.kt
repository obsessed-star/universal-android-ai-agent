package com.universal.agent.core

import com.universal.agent.control.UiElements
import org.json.JSONObject
import java.util.Locale

/** Reward collection never authorizes an exchange or purchase. Restricts observed labels only. */
object FreeRewardGuard {
    private val spending=Regex("sat[ıi]n\\s*al|takas|\\b(?:purchase|buy|exchange|redeem|spend)\\b",RegexOption.IGNORE_CASE)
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
        return if(targets.any {spending.containsMatchIn(it.optString("text")+" "+it.optString("description"))})
            "Free reward collection does not authorize purchase/exchange controls, including exchange reminders. No action executed. Leave the shop or find an actually free claim control; do not spend currency or treat a trade as a claimed reward."
        else null
    }
}
