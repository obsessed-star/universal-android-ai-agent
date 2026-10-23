package com.universal.agent.core

import com.universal.agent.control.UiElements
import org.json.JSONObject
import java.util.Locale

/** Reward collection never authorizes purchases, recharge prerequisites or priced checkout controls. */
object FreeRewardGuard {
    private fun canonical(value:String)=value.lowercase(Locale.ROOT).replace("\u0307","").replace('ı','i').replace('ü','u').replace('ö','o').replace('ş','s').replace('ç','c').replace('ğ','g')
    private val spending=Regex("satin\\s*al|takas|\\b(?:purchase|buy|exchange|redeem|spend|recharge|subscribe)\\b|\\btop[ -]?up\\b|\\byukle(?:me)?\\b|abone ol|elmas al|buy diamonds")
    private val money=Regex("[₺$€£¥₹₽]\\s*[0-9]|[0-9][0-9.,]*\\s*(?:tl|try|usd|eur|gbp)\\b",RegexOption.IGNORE_CASE)
    private val rechargePage=Regex("^(?:yukleme(?: yap)?|recharge|top[ -]?up|elmas satin al|buy diamonds|diamond shop|odeme|payment|checkout)$")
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
        val labels=(0 until nodes.length()).map {canonical(nodes.getJSONObject(it).optString("text")+" "+nodes.getJSONObject(it).optString("description")).trim()}
        if(labels.any {rechargePage.matches(it)}) return "Free reward task reached a recharge/payment page. No tap executed. Leave with press_back; recharge gifts require spending and are outside this task."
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
        return if(targets.any {(it.optString("text")+" "+it.optString("description")).let {label->
                spending.containsMatchIn(canonical(label)) || money.containsMatchIn(label) || gameplay(label) ||
                    (canonical(label).trim() in setOf("git","go","enter","continue") && labels.any {spending.containsMatchIn(it)})
            }})
            "Free reward collection does not authorize purchases, recharge/top-up gifts, subscriptions, exchanges, prices or Play/Ranked/Start controls. No action executed. Leave paid prerequisite pages with press_back. A gift/reward label never makes recharge free. Find a free claim elsewhere."
        else null
    }
}
