package com.universal.agent.core

import com.universal.agent.routine.fold
import com.universal.agent.routine.rows
import org.json.JSONObject

/** Mixed paid/free history overlay is never a reward receipt or a place to select an option. */
internal object RewardHistoryOverlay {
    private fun text(n:JSONObject)=fold(n.optString("text"))
    private fun local(s:JSONObject)=s.optString("package")=="com.mobile.legends" && s.optString("observationMode")=="on-device OCR"
    private fun has(s:JSONObject,x:ClosedFloatingPointRange<Double>,y:ClosedFloatingPointRange<Double>,f:(String)->Boolean):Boolean {
        val w=s.optInt("width"); val h=s.optInt("height")
        if(w<=0||h<=0) return false
        return s.rows().any {n ->
            val b=n.optJSONArray("bounds")
            n.optString("source")=="ocr" && !n.optBoolean("focusedLocalText") && b?.length()==4 &&
                (b.optInt(0)+b.optInt(2))/(2.0*w) in x &&
                (b.optInt(1)+b.optInt(3))/(2.0*h) in y && f(text(n))
        }
    }
    fun visible(s:JSONObject):Boolean = local(s) &&
        has(s,.44.. .55,.14.. .22){it=="gecmis"} &&
        has(s,.39.. .55,.23.. .35){it=="gecici depolama"} &&
        has(s,.23.. .32,.24.. .34){it=="kazan"} &&
        has(s,.33.. .43,.24.. .34){it=="maliyet"} &&
        has(s,.35.. .67,.77.. .90){it.contains("sure dolarsa otomatik") && it.contains("yildiz tozu kristalleri")}
    fun closed(before:JSONObject,after:JSONObject):Boolean=visible(before)&&local(after)&&!visible(after)&&
        has(after,.15.. .25,.02.. .08){it=="gunluk"} &&
        has(after,.47.. .58,.02.. .08){it=="gecmis"} &&
        has(after,.10.. .21,.15.. .25){it=="yildiz tozu kasasi"}
}
