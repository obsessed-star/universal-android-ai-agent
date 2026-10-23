package com.universal.agent.security

import org.json.JSONObject

/** Checkout is not a capability of this agent. Exiting remains available. */
object CheckoutGuard {
    fun isCheckout(screen:JSONObject):Boolean {
        val pkg=screen.optString("package")
        val nodes=screen.optJSONArray("nodes") ?: return false
        val text=(0 until nodes.length()).joinToString("\n") {
            val node=nodes.getJSONObject(it)
            node.optString("text")+" "+node.optString("description")+" "+node.optString("viewId")
        }
        val store=pkg in setOf("com.android.vending","com.google.android.gms","com.google.android.apps.walletnfcrel")
        return store && Regex("sat[ıi]n\\s*al|satın alma|purchase|\\bbuy\\b|checkout|payment|ödeme|billing|gpay",RegexOption.IGNORE_CASE).containsMatchIn(text)
    }
    fun rejection(name:String,screen:JSONObject):String? =
        if(name !in setOf("press_back","press_home","stop_task","finish_task","get_device_info","get_task_status") && isCheckout(screen))
            "Ödeme/satın alma ekranında otomatik işlem ve görüntü aktarımı engellendi. Yalnız geri/ana ekran ile çıkılabilir."
        else null
}
